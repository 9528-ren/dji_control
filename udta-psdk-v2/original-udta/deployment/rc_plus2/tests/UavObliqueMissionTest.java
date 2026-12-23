package org.udta.fieldvision;

public final class UavObliqueMissionTest {
    private static final UavSight.Optics WIDE=UavSight.optics(true,false,1.,4./3);

    public static void main(String[] args) {
        testContinuous45Degrees();
        testPersonDistance();
        System.out.println("UavObliqueMissionTest passed");
    }

    private static void testContinuous45Degrees() {
        UavObliqueMission flight=new UavObliqueMission(1000,false);
        // The previous release denied a 14.5-degree sight during the field flight.
        UavObliqueMission.Command approaching=flight.update(1100,uav(1100,14.5141888,0,.43),Double.NaN);
        check(approaching.north>0 && approaching.north<=.04+1e-9,"shallow, off-center UAV starts approaching");
        check(flight.update(1200,uav(1200,44,0,.43),Double.NaN).north>0,"44 degrees still corrects");
        check(stopped(flight.update(1300,uav(1300,45,0,.15),Double.NaN)),"45 degrees holds");
        check(flight.update(1400,uav(1400,46,0,.15),Double.NaN).north<0,"motion resumes on the far side of 45");
        check(flight.update(1500,uav(1500,45,10,.43),Double.NaN).east>0,"world bearing change gives lateral correction");
        check(stopped(flight.update(1600,uav(1600,0,0,0),Double.NaN)),"horizontal line cannot achieve downward 45 at fixed altitude");
        check(stopped(flight.update(1700,null,Double.NaN)),"missing target holds without search");
        check(stopped(flight.update(2300,uav(1800,35,0,0),Double.NaN)),"stale target holds");
        for (long now=2400;now<=5400;now+=100) {
            UavObliqueMission.Command command=flight.update(now,uav(now,5,20,.1),Double.NaN);
            check(Math.hypot(command.north,command.east)<=.8+1e-9,"speed is bounded");
        }
    }

    private static void testPersonDistance() {
        UavObliqueMission flight=new UavObliqueMission(1000,true);
        // 15:09:30.576, seq 1470, failed the previous implied-height constraint.
        UavObliqueMission.Ray logged=person(1100,26.76485865285396);
        check(Math.abs(logged.personRange(12.7)-25.179)<.05,"logged foot ray yields finite range");
        check(flight.update(1100,logged,12.7).north>0,"logged foot ray can start approach");
        check(stopped(flight.update(1200,null,3.)),"missing person frame holds");
        check(flight.update(1300,person(1300,Math.toDegrees(Math.atan2(3,4))),3.).north>0,"three-meter altitude works");
        check(stopped(flight.update(1400,person(1400,Math.toDegrees(Math.atan2(3,2))),3.)),"estimated two meters holds");
        check(stopped(flight.update(1500,person(1500,20),Double.NaN)),"unknown height holds");
        check(flight.update(1600,person(1600,Math.toDegrees(Math.atan2(3,1.5))),3.).north<0,"too close commands retreat");
        UavObliqueMission approach=new UavObliqueMission(0,true);
        UavObliqueMission.Command command=null;
        for (int now=100;now<=2000;now+=100)
            command=approach.update(now,person(now,Math.toDegrees(Math.atan2(7,14))),7.);
        check(command.north>.35 && command.north<=.6,"far approach uses the staged speed envelope");
        long now=2100;
        check(stopped(approach.update(now,person(now,Math.toDegrees(Math.atan2(7,2))),7.)),
            "a new near-range sample overrides a coarse far setpoint immediately");
    }

    private static UavObliqueMission.Ray person(long now,double angle) {
        return UavObliqueMission.Ray.person(now,0,0,WIDE,now,.1)
            .withProjection(direction(angle,0),direction(angle,0));
    }

    private static UavObliqueMission.Ray uav(long now,double angle,double bearing,double x) {
        return new UavObliqueMission.Ray(now,x,0,WIDE,direction(angle,bearing));
    }

    private static UavSight.Direction direction(double angle,double bearing) {
        double a=Math.toRadians(angle),b=Math.toRadians(bearing);
        return new UavSight.Direction(Math.cos(a)*Math.cos(b),Math.cos(a)*Math.sin(b),Math.sin(a),0,0);
    }

    private static boolean stopped(UavObliqueMission.Command command) {
        return command.north==0 && command.east==0;
    }

    private static void check(boolean value,String message) {
        if (!value) throw new AssertionError(message);
    }
}
