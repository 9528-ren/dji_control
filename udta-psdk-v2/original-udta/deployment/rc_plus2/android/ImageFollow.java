package org.udta.fieldvision;

/** Fixed-altitude approach. The gimbal owns framing. Only a new authorization can restart. */
final class ImageFollow {
    static boolean vehicle(String kind) {
        return "car".equals(kind) || "truck".equals(kind) || "bus".equals(kind);
    }
    static final int VEHICLE_PERCENT=12;

    static double maxSpeed(String kind) {
        if (vehicle(kind)) return 3.0;
        if ("person".equals(kind)) return 3.2;
        return UavObliqueMission.UAV_MAX_SPEED_MPS;
    }

    private static double unit(double value) {
        return Math.max(0, Math.min(1, value));
    }

    static double groundSpeed(String kind, double retreat) {
        double cruise = vehicle(kind) ? 1.20 : .90;
        return cruise + (maxSpeed(kind)-cruise) * unit(retreat);
    }

    static int defaultPercent(boolean person, boolean zoom) {
        return person ? (zoom ? 45 : 15) : (zoom ? 15 : 5);
    }

    static final class Box {
        final long time, sampleTime;
        final boolean person, zoom;
        final String kind;
        final double x, y, size;
        final int limit;
        private Box(long time,long sampleTime,String kind,boolean zoom,
                    double x,double y,double size,int limit) {
            this.time=time; this.sampleTime=sampleTime; this.kind=kind; this.person="person".equals(kind); this.zoom=zoom;
            this.x=x; this.y=y; this.size=size; this.limit=limit;
        }

        static Box from(long time,long sampleTime,boolean person,boolean zoom,int limit,
                        double left,double top,double right,double bottom,double width,double height,
                        double x0,double y0,double x1,double y1) {
            return from(time,sampleTime,person?"person":"uav",zoom,limit,left,top,right,bottom,width,height,x0,y0,x1,y1);
        }
        static Box from(long time,long sampleTime,String kind,boolean zoom,int limit,
                        double left,double top,double right,double bottom,double width,double height,
                        double x0,double y0,double x1,double y1) {
            boolean person="person".equals(kind);
            if (!person && !"uav".equals(kind) && !(vehicle(kind) && !zoom)) return null;
            if (time<=0 || sampleTime<=0 || limit<1 || limit>90) return null;
            double x=OverheadCheck.axisError(left,right,width,x0,x1);
            double y=OverheadCheck.axisError(top,bottom,height,y0,y1);
            if (!Double.isFinite(x) || !Double.isFinite(y)) return null;
            double w=(right-left)*width/(x1-x0), h=(bottom-top)*height/(y1-y0);
            // Treat clipping as a stop, never interpret a partial target as a smaller one.
            boolean clipped=left*width<=x0 || top*height<=y0 || right*width>=x1 || bottom*height>=y1;
            double size=person ? h : vehicle(kind) ? Math.max(w,h) : (w*(x1-x0)>=h*(y1-y0) ? w : h);
            return new Box(time,sampleTime,kind,zoom,x,y,clipped?Double.POSITIVE_INFINITY:size,limit);
        }

        boolean reached() { return size+1e-9>=limit*.01; }
        boolean fresh(long now) { return UavObliqueMission.fresh(now,time); }
        double error() { return Math.max(Math.abs(x),Math.abs(y)); }
        String stopReason(double pitch) {
            if (!Double.isFinite(size)) return "目标框触边";
            if (reached()) return "目标框已达停止阈值";
            if (pitch<=-87 && error()<=OverheadCheck.CENTER_LIMIT) return "目标居中且镜头近垂直";
            return null;
        }
    }

    private final boolean person,zoom;
    private final String kind;
    private final int limit;
    private long lastAt,lastSample;
    private long motionSample, motionObservedAt;
    private double motionSize, motionPitch, retreatRate;
    private int retreatHits;
    private double activeSlew = UavObliqueMission.COMMAND_ACCEL_MPS2, activeBoost;
    private double north,east,requestedNorth,requestedEast;
    private String decision="initializing";
    ImageFollow(long now,Box initial) {
        kind=initial.kind; person=initial.person; zoom=initial.zoom; limit=initial.limit;
        lastAt=now; lastSample=initial.sampleTime;
    }

    String termination(Box box,double pitch) {
        if (box==null) return null;
        if (!kind.equals(box.kind) || box.zoom!=zoom || box.limit!=limit) return "目标类型、镜头或阈值变化";
        if (box.sampleTime<lastSample) return "观测序号回退";
        return box.stopReason(pitch);
    }

    UavObliqueMission.Command update(long now,Box box,double yaw,double pitch) {
        double dt=Math.max(0,Math.min(200,now-lastAt))/1000.;
        lastAt=now;
        if (box==null || !box.fresh(now) || !Double.isFinite(yaw) || !Double.isFinite(pitch)
                || termination(box,pitch)!=null) return hold("observation_unavailable");
        lastSample=box.sampleTime;
        if (pitch<=-87 || box.error()>=.20) return hold("centering");
        double stopFraction = box.size / (limit * .01);
        double framing = Math.min(1, (.20-box.error())/.15);
        double approach = Math.max(.2, Math.min(1, (1-stopFraction)/.25));
        boolean ground = person || vehicle(kind);
        double boost = ground ? motionBoost(now, box, pitch) : 0;
        activeBoost = boost;
        double speed = framing * (ground ? groundSpeed(kind, boost) : maxSpeed(kind) * approach);
        // Yaw only rotates the horizontal velocity into the SDK ground frame.
        double heading=Math.toRadians(yaw);
        requestedNorth=speed*Math.cos(heading);
        requestedEast=speed*Math.sin(heading);
        double dn=requestedNorth-north, de=requestedEast-east;
        double delta=Math.hypot(dn,de);
        double slew = UavObliqueMission.COMMAND_ACCEL_MPS2;
        if (ground && Math.hypot(north, east) > speed) slew = 1.0;
        else if (ground && boost > 0) slew = .80;
        activeSlew = slew;
        double gain=delta==0?0:Math.min(1,slew*dt/delta);
        north+=gain*dn; east+=gain*de;
        decision="tracking";
        return new UavObliqueMission.Command(north,east);
    }

    private double motionBoost(long now, Box box, double pitch) {
        if (now-box.time > 400 || box.error() > .10 || pitch < -65 || box.size < .025) {
            clearMotion();
            return 0;
        }
        if (box.sampleTime != motionSample) {
            // sampleTime is the monotonic source-frame clock in nanoseconds.
            double seconds = (box.sampleTime-motionSample)*1e-9;
            boolean continuous = motionSample > 0 && seconds >= .04 && seconds <= .35
                && motionObservedAt > 0 && now-motionObservedAt <= 450
                && Math.abs(pitch-motionPitch) <= 2.5;
            double relativeChange = continuous ? Math.log(motionSize/box.size) : 0;
            if (!continuous || Math.abs(relativeChange) > .18 || relativeChange < -.018) {
                retreatRate = 0;
                retreatHits = 0;
            } else {
                double rate = relativeChange/seconds;
                retreatRate = .65*retreatRate + .35*Math.max(0, rate);
                retreatHits = rate >= .045 ? Math.min(3, retreatHits+1) : 0;
            }
            motionSample = box.sampleTime;
            motionObservedAt = now;
            motionSize = box.size;
            motionPitch = pitch;
        }
        return retreatHits >= 3 ? unit((retreatRate-.045)/.215) : 0;
    }

    private void clearMotion() {
        motionSample = 0;
        motionObservedAt = 0;
        retreatRate = 0;
        retreatHits = 0;
    }

    private UavObliqueMission.Command hold(String reason) {
        clearMotion();
        activeBoost = 0;
        activeSlew = 0;
        north=east=requestedNorth=requestedEast=0;
        decision=reason;
        return new UavObliqueMission.Command(0,0);
    }

    double activeSlew(){ return activeSlew; }
    double activeBoost(){ return activeBoost; }
    double requestedNorth(){ return requestedNorth; }
    double requestedEast(){ return requestedEast; }
    String decisionReason(){ return decision; }
    boolean followsVehicle(){ return vehicle(kind); }
    boolean followsPerson(){ return person; }
}
