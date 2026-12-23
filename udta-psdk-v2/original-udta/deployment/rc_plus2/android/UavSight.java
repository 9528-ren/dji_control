package org.udta.fieldvision;

import java.util.ArrayDeque;

/** Pinhole projection into north/east/down; no range or target-height estimate. */
final class UavSight {
    static final long MAX_POSE_NEAREST_MS = 80, MAX_POSE_GAP_MS = 200;

    static final class Optics {
        final double tanHorizontal, tanVertical;
        final String profile;
        Optics(double diagonalDegrees, double aspect, String profile) {
            double diagonal = Math.tan(Math.toRadians(diagonalDegrees/2));
            tanHorizontal = diagonal*aspect/Math.sqrt(aspect*aspect+1);
            tanVertical = diagonal/Math.sqrt(aspect*aspect+1);
            this.profile = profile;
        }
    }

    static Optics optics(boolean wide, boolean zoom, Double ratio, double aspect) {
        // Only the actual 4:3 active geometry checked on this project is supported.
        // These are nominal sensor FOVs, not a completed camera calibration.
        if (wide && zoom || !Double.isFinite(aspect) || Math.abs(aspect-4./3) > .02) return null;
        if (wide) return new Optics(84,aspect,"m4e-wide-4x3-nominal");
        return CameraControl.threeX(zoom,ratio)
            ? new Optics(35,aspect,"m4e-3x-4x3-nominal") : null;
    }

    static final class Pose {
        final long time;
        final double pitch, yaw, roll;
        Pose(long time,double pitch,double yaw,double roll) {
            this.time=time;this.pitch=pitch;this.yaw=yaw;this.roll=roll;
        }
    }

    static final class Direction {
        final double north,east,down,bearing,angle,roll;
        final long poseErrorMs;
        Direction(double north,double east,double down,double roll,long error) {
            double norm=Math.sqrt(north*north+east*east+down*down);
            this.north=north/norm;this.east=east/norm;this.down=down/norm;
            bearing=Math.toDegrees(Math.atan2(east,north));
            angle=Math.toDegrees(Math.atan2(down,Math.hypot(north,east)));
            this.roll=roll;poseErrorMs=error;
        }
    }

    static Direction project(double x,double y,Optics optics,Pose pose,long error) {
        if (optics==null || pose==null || !Double.isFinite(x) || !Double.isFinite(y)
                || Math.abs(x)>.5 || Math.abs(y)>.5) return null;
        double right=2*x*optics.tanHorizontal,down=2*y*optics.tanVertical;
        double r=Math.toRadians(pose.roll),p=Math.toRadians(pose.pitch),a=Math.toRadians(pose.yaw);
        // Rz(yaw) Ry(pitch) Rx(roll), camera axes forward/right/down.
        double rolledRight=Math.cos(r)*right-Math.sin(r)*down;
        double rolledDown=Math.sin(r)*right+Math.cos(r)*down;
        double forward=Math.cos(p)+Math.sin(p)*rolledDown;
        double vertical=-Math.sin(p)+Math.cos(p)*rolledDown;
        return new Direction(Math.cos(a)*forward-Math.sin(a)*rolledRight,
                             Math.sin(a)*forward+Math.cos(a)*rolledRight,vertical,pose.roll,error);
    }

    static double[] cameraErrors(Direction world,Optics optics,Pose pose) {
        if (world==null || optics==null || pose==null) return null;
        double a=Math.toRadians(pose.yaw),p=Math.toRadians(pose.pitch),r=Math.toRadians(pose.roll);
        double horizontal=Math.cos(a)*world.north+Math.sin(a)*world.east;
        double right=-Math.sin(a)*world.north+Math.cos(a)*world.east;
        double forward=Math.cos(p)*horizontal-Math.sin(p)*world.down;
        double down=Math.sin(p)*horizontal+Math.cos(p)*world.down;
        double originalRight=Math.cos(r)*right+Math.sin(r)*down;
        double originalDown=-Math.sin(r)*right+Math.cos(r)*down;
        if (!(forward>0)) return null;
        return new double[]{originalRight/forward/(2*optics.tanHorizontal),
                            originalDown/forward/(2*optics.tanVertical)};
    }

    static final class PoseHistory {
        private final ArrayDeque<Pose> samples=new ArrayDeque<>();
        synchronized void clear() { samples.clear(); }
        synchronized void add(long time,double pitch,double yaw,double roll) {
            if (time<0 || !Double.isFinite(pitch) || !Double.isFinite(yaw) || !Double.isFinite(roll)) return;
            if (!samples.isEmpty() && time<samples.getLast().time) return;
            if (!samples.isEmpty() && time==samples.getLast().time) samples.removeLast();
            samples.addLast(new Pose(time,pitch,yaw,roll));
            while (samples.size()>128 || (!samples.isEmpty() && time-samples.getFirst().time>2500))
                samples.removeFirst();
        }
        synchronized UavObliqueMission.Ray resolve(UavObliqueMission.Ray ray,long now) {
            if (ray==null || ray.optics==null || !UavObliqueMission.fresh(now,ray.time)) return null;
            Pose before=null,after=null;
            for (Pose p:samples) {
                if (p.time>now) break;
                if (p.time<=ray.time) before=p;
                if (p.time>=ray.time) { after=p;break; }
            }
            Pose pose;long error;
            if (before!=null && after!=null && after.time-before.time<=MAX_POSE_GAP_MS) {
                double t=after.time==before.time?0:(ray.time-before.time)/(double)(after.time-before.time);
                pose=new Pose(ray.time,before.pitch+t*(after.pitch-before.pitch),
                    before.yaw+t*Math.IEEEremainder(after.yaw-before.yaw,360.),
                    before.roll+t*Math.IEEEremainder(after.roll-before.roll,360.));
                error=Math.max(ray.time-before.time,after.time-ray.time);
            } else {
                pose=before==null?after:after==null?before:
                    ray.time-before.time<=after.time-ray.time?before:after;
                if (pose==null || Math.abs(ray.time-pose.time)>MAX_POSE_NEAREST_MS) return null;
                error=Math.abs(ray.time-pose.time);
            }
            Direction direction=project(ray.x,ray.y,ray.optics,pose,error);
            if (direction==null) return null;
            if (!ray.isPerson()) return ray.withProjection(direction,null);
            double feet=ray.y+ray.personHalfHeight;
            Direction ground=feet<.496 ? project(ray.x,feet,ray.optics,pose,error) : null;
            return ray.withProjection(direction,ground);
        }
        synchronized double[] currentErrors(UavObliqueMission.Ray ray,long now) {
            if (ray==null || !UavObliqueMission.fresh(now,ray.time) || samples.isEmpty()) return null;
            Pose last=samples.getLast();
            if (now<last.time || now-last.time>150) return null;
            return cameraErrors(ray.direction,ray.optics,last);
        }
    }
}
