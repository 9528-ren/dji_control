package org.udta.fieldvision;

public final class UavSightTest {
    private static final UavSight.Optics W=UavSight.optics(true,false,1.,4./3);
    private static void check(boolean b,String s) { if(!b) throw new AssertionError(s); }
    private static void near(double a,double b,String s) { check(Math.abs(a-b)<1e-7,s+" "+a+" != "+b); }
    private static UavObliqueMission.Ray camera(long t,double x,double y) {
        return new UavObliqueMission.Ray(t,x,y,W,null);
    }
    private static UavObliqueMission.Ray direction(long t,double angle,double bearing,double x) {
        double a=Math.toRadians(angle),b=Math.toRadians(bearing);
        return new UavObliqueMission.Ray(t,x,0,W,new UavSight.Direction(
            Math.cos(a)*Math.cos(b),Math.cos(a)*Math.sin(b),Math.sin(a),0,0));
    }
    public static void main(String[] args) {
        UavSight.Direction east=UavSight.project(0,0,W,new UavSight.Pose(100,-45,90,0),0);
        near(east.north,0,"north");near(east.east,Math.sqrt(.5),"east");near(east.down,Math.sqrt(.5),"down");
        near(east.angle,45,"pitch is down angle");near(east.bearing,90,"true north azimuth");
        check(GimbalFollow.pitchErrorStep(-.1,100)>0,"upward camera error commands pitch up");
        near(GimbalFollow.pitchErrorStep(.1,100),GimbalFollow.pitchStep(.59,.61,1,0,1,100),"pixel and LOS pitch-error APIs agree");
        UavSight.Direction right=UavSight.project(.15,0,W,new UavSight.Pose(0,-45,0,0),0);
        check(right.bearing>0,"right of optical axis rotates toward east");
        UavSight.Direction down=UavSight.project(0,.15,W,new UavSight.Pose(0,-45,0,0),0);
        check(down.angle>45,"lower image pixel sees steeper down angle");
        UavSight.Pose rotated=new UavSight.Pose(0,-32,178,2.);
        UavSight.Direction d=UavSight.project(.21,-.17,W,rotated,0);
        double[] pixels=UavSight.cameraErrors(d,W,rotated);
        near(pixels[0],.21,"3D inverse x including roll");near(pixels[1],-.17,"3D inverse y");
        // A moving camera must not change the world LOS of a stationary target.
        UavSight.Direction fixed=new UavSight.Direction(1,0,1,0,0);
        for (double yaw:new double[]{-8,0,8}) for (double pitch:new double[]{-50,-45,-40}) {
            UavSight.Pose pose=new UavSight.Pose(0,pitch,yaw,1);
            double[] xy=UavSight.cameraErrors(fixed,W,pose);
            UavSight.Direction observed=UavSight.project(xy[0],xy[1],W,pose,0);
            near(observed.bearing,0,"camera motion is not target motion");near(observed.angle,45,"ego pitch compensation");
        }
        UavSight.PoseHistory history=new UavSight.PoseHistory();
        history.add(100,-45,179,0);history.add(200,-45,-179,0);
        UavObliqueMission.Ray wrapped=history.resolve(camera(150,0,0),250);
        check(wrapped!=null,"bracketed capture pose");near(Math.abs(wrapped.direction.bearing),180,"yaw interpolation wraps at north");
        check(history.resolve(camera(0,0,0),300)==null,"first known pose cannot stand in for distant old frame");
        check(history.resolve(camera(150,0,0),601)==null,"old frame cannot resolve");
        history.clear();history.add(100,-45,0,0);history.add(500,-45,30,0);
        check(history.resolve(camera(300,0,0),500)==null,"do not interpolate across telemetry gap");
        history.clear();history.add(400,-45,0,0);
        check(history.resolve(camera(100,0,0),400)==null,"current pose with old image is rejected");
        check(history.resolve(camera(350,0,0),400)!=null,"bounded nearest pose");
        check(history.currentErrors(direction(350,45,0,0),600)==null,"old current pose cannot steer gimbal");
        check(UavSight.optics(false,true,7.,4./3)==null,"unknown optics rejected");
        check(UavSight.optics(true,false,1.,16./9)==null,"uncalibrated crop geometry rejected");
        check(UavSight.optics(true,true,3.,4./3)==null,"conflicting lens readback rejected");
        System.out.println("UavSightTest passed: projection, frame alignment, and optics validation");
    }
}
