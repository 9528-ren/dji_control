package org.udta.fieldvision;

/** Continuous, fixed-altitude visual following with no automatic search motion. */
final class UavObliqueMission {
    static final long FRAME_LIMIT_MS = 450;
    static final long LINK_LIMIT_MS = 1100;
    static final double COMMAND_ACCEL_MPS2 = .4;
    static final double PERSON_TARGET_M = 2.0;
    static final double PERSON_MAX_SPEED_MPS = .6;
    static final double UAV_TARGET_ANGLE_DEG = 45.0;
    static final double UAV_MAX_SPEED_MPS = .8;
    private static final long COARSE_UPDATE_MS = 220;

    static final class Ray {
        final long time;
        final long sampleTime;
        final double x, y;
        final UavSight.Optics optics;
        final UavSight.Direction direction;
        final double personHalfHeight;
        final UavSight.Direction feet;
        Ray(long time,double x,double y,UavSight.Optics optics,UavSight.Direction direction) {
            this(time,x,y,optics,direction,time);
        }
        Ray(long time,double x,double y,UavSight.Optics optics,UavSight.Direction direction,long sampleTime) {
            this(time,x,y,optics,direction,sampleTime,Double.NaN,null);
        }
        private Ray(long time,double x,double y,UavSight.Optics optics,UavSight.Direction direction,
                    long sampleTime,double personHalfHeight,UavSight.Direction feet) {
            this.time=time;this.x=x;this.y=y;this.optics=optics;this.direction=direction;
            this.sampleTime=sampleTime;
            this.personHalfHeight=personHalfHeight;this.feet=feet;
        }
        static Ray person(long time,double x,double y,UavSight.Optics optics,long sampleTime,double halfHeight) {
            return new Ray(time,x,y,optics,null,sampleTime,halfHeight,null);
        }
        boolean isPerson() { return Double.isFinite(personHalfHeight); }
        Ray withProjection(UavSight.Direction center,UavSight.Direction feet) {
            return new Ray(time,x,y,optics,center,sampleTime,personHalfHeight,feet);
        }
        double personRange(double height) {
            if (!isPerson() || feet == null || !Double.isFinite(height) || height <= 0 || feet.down <= 0)
                return Double.NaN;
            return height * Math.hypot(feet.north, feet.east) / feet.down;
        }
    }

    static final class Command {
        final double north, east;
        Command(double north, double east) { this.north=north; this.east=east; }
    }

    private final boolean person;
    private final double maxSpeed;
    private long velocityAt, lastSample = -1, setpointAt = -1;
    private long lastRangeAt = -1;
    private double north, east, requestedNorth, requestedEast;
    private long trendAt = -1;
    private double trendError, filteredRate;
    private double lastError = Double.NaN;
    private double bearingReference = Double.NaN;
    private double filteredRange = Double.NaN;
    private double measuredRange = Double.NaN;
    private double personRangeM = Double.NaN;
    private String decisionReason = "initializing";

    UavObliqueMission(long now, boolean person) {
        this.person=person;
        maxSpeed=person ? PERSON_MAX_SPEED_MPS : UAV_MAX_SPEED_MPS;
        velocityAt=now;
    }

    Command update(long now, Ray ray, double height) {
        personRangeM=Double.NaN;
        if (ray==null || !fresh(now,ray.time) || ray.direction==null || ray.isPerson()!=person
                || ray.sampleTime<lastSample) return hold(now,"observation_unavailable");
        UavSight.Direction sight=person ? ray.feet : ray.direction;
        if (sight==null || !Double.isFinite(sight.angle) || !Double.isFinite(sight.bearing))
            return hold(now,"projection_unavailable");
        if (!(sight.down>0)) {
            // At constant altitude there is no downward 45-degree intercept
            // with an object on or above our horizontal plane.
            return hold(now,person?"person_range_unavailable":"target_not_below_aircraft");
        }
        boolean newSample=ray.sampleTime>lastSample;
        if (person) {
            if (newSample || !Double.isFinite(measuredRange)) {
                measuredRange=ray.personRange(height);
                if (Double.isFinite(measuredRange)) lastRangeAt=ray.time;
            }
            if (!Double.isFinite(measuredRange)) return hold(now,"person_range_unavailable");
            if (!Double.isFinite(filteredRange)) filteredRange=measuredRange;
            else if (newSample) filteredRange+=.45*(measuredRange-filteredRange);
            personRangeM=filteredRange;
        }
        if (newSample) lastSample=ray.sampleTime;
        if (!Double.isFinite(bearingReference)) bearingReference=sight.bearing;
        double forward;
        double error;
        boolean fine;
        double right=0.;
        if (person) {
            error=personRangeM-PERSON_TARGET_M;
            // A fresh observation inside the acceptance band removes pursuit
            // immediately even if the previous filtered estimate lagged.
            double currentError=measuredRange-PERSON_TARGET_M;
            if (Math.abs(currentError)<=.25) {
                filteredRange=personRangeM=measuredRange;
                return hold(now,"person_distance_in_band");
            }
            if (Math.abs(error)<=.25 || error*currentError<=0)
                return hold(now,"person_distance_in_band");
            fine=measuredRange<=4. || currentError<0;
            double cap=Math.min(maxSpeed,.35+.25*Math.max(0,Math.min(1,(measuredRange-4.)/4.)));
            forward=Math.max(-maxSpeed,Math.min(cap,.45*deadband(error,.25)));
        } else {
            error=UAV_TARGET_ANGLE_DEG-sight.angle;
            fine=Math.abs(error)<=8.;
            // Estimate angular drift once per distinct, fresh observation.
            // A reversal, hold or discontinuity discards the estimate.
            if (newSample) {
                long dt=ray.sampleTime-trendAt;
                if (trendAt<0 || dt<40 || dt>FRAME_LIMIT_MS || error*trendError<=0 || Math.abs(error-trendError)>5.) {
                    filteredRate=0;
                } else {
                    double rate=Math.max(-5.,Math.min(5.,1000.*(error-trendError)/dt));
                    filteredRate+=.45*(rate-filteredRate);
                }
                trendAt=ray.sampleTime;
                trendError=error;
            }
            double residual=deadband(error,.75);
            // Bound the trend term below the residual to prevent command reversal.
            double correction=Math.min(.80*Math.abs(residual),Math.abs(filteredRate)*.60);
            double predicted=residual+Math.copySign(correction,filteredRate);
            forward=.19*predicted;
            right=.055*deadband(Math.IEEEremainder(sight.bearing-bearingReference,360.),3.);
        }
        if (forward==0 && right==0) return hold(now,"angle_in_band");
        // Reuse the setpoint between new images. In the far zone rate-limit
        // refinement, but react immediately to approach, reversal or a hold.
        if (setpointAt<0 || newSample && (fine || lastError*error<=0 || now-setpointAt>=COARSE_UPDATE_MS)) {
            double bearing=Math.toRadians(sight.bearing);
            double scale=Math.min(1.,maxSpeed/Math.hypot(forward,right));
            requestedNorth=scale*(forward*Math.cos(bearing)-right*Math.sin(bearing));
            requestedEast=scale*(forward*Math.sin(bearing)+right*Math.cos(bearing));
            setpointAt=now;
            lastError=error;
        }
        long elapsed=now-velocityAt;
        if (elapsed<0 || elapsed>FRAME_LIMIT_MS) return hold(now,"control_tick_late");
        double dn=requestedNorth-north, de=requestedEast-east;
        double delta=Math.hypot(dn,de);
        double budget=COMMAND_ACCEL_MPS2*Math.min(elapsed,200)/1000.;
        double slew=delta>budget ? budget/delta : 1.;
        north+=dn*slew;
        east+=de*slew;
        velocityAt=now;
        decisionReason="tracking";
        return new Command(north,east);
    }

    private Command hold(long now,String reason) {
        trendAt=-1;
        filteredRate=0;
        velocityAt=now;
        north=east=requestedNorth=requestedEast=0.;
        setpointAt=-1;
        if (!reason.equals("person_distance_in_band") && !reason.equals("angle_in_band")) {
            measuredRange=Double.NaN;
            if (!reason.equals("observation_unavailable") || now-lastRangeAt>650) filteredRange=Double.NaN;
            bearingReference=Double.NaN;
        }
        decisionReason=reason;
        return new Command(0,0);
    }

    private static double deadband(double value,double threshold) {
        return Math.copySign(Math.max(0.,Math.abs(value)-threshold),value);
    }

    double requestedNorth() { return requestedNorth; }
    double requestedEast() { return requestedEast; }
    String decisionReason() { return decisionReason; }
    boolean followsPerson() { return person; }
    double personRangeM() { return personRangeM; }

    static boolean fresh(long now,long capturedAt) {
        return capturedAt>=0 && now>=capturedAt && now-capturedAt<=FRAME_LIMIT_MS;
    }

    static boolean linkExpired(long now,long capturedAt) {
        return capturedAt<=0 || now<capturedAt || now-capturedAt>LINK_LIMIT_MS;
    }
}
