package org.udta.fieldvision;

import android.os.Handler;
import android.os.SystemClock;
import dji.sdk.keyvalue.value.common.Attitude;
import dji.sdk.keyvalue.value.common.LocationCoordinate2D;
import dji.v5.manager.aircraft.virtualstick.*;
import java.lang.reflect.Field;

/** Actual SDK-facing coordinator with deterministic SDK doubles; never a real SDK connection. */
public final class MovingUavFlightReplay {
    static final class Fixture {
        final Handler handler=new Handler();
        final VirtualStickManager sdk=new VirtualStickManager();
        final MannequinFlight flight=new MannequinFlight(handler,()->null,()->true,()->0.,()->{});
        final UavSight.Optics optics=UavSight.optics(true,false,1.,4./3);
        Fixture() throws Exception {
            SystemClock.now=5000;VirtualStickManager.instance=sdk;sdk.handler=handler;
            set("monitoring",true);set("airborne",true);set("gps",true);set("homeSet",true);
            set("lowBattery",false);set("failsafe",false);set("height",8.);set("gimbal",new Attitude(-45.,0.,0.));
            set("position",new LocationCoordinate2D(30.,120.));set("authority",new VirtualStickState(false));
            java.util.Arrays.fill((Integer[])get("sticks"),0);
            sdk.listener=(VirtualStickStateListener)get("authorityListener");
            Runnable telemetry=new Runnable() { public void run() {
                try { for(String k:new String[]{"altitudeAt","locationAt","attitudeAt"}) set(k,SystemClock.now); }
                catch(Exception e) {throw new IllegalStateException(e);}
                handler.postDelayed(this,100);
            }};
            handler.post(telemetry);handler.advance(5000);
        }
        Object get(String name) throws Exception {Field f=MannequinFlight.class.getDeclaredField(name);f.setAccessible(true);return f.get(flight);}
        void set(String name,Object v) throws Exception {Field f=MannequinFlight.class.getDeclaredField(name);f.setAccessible(true);f.set(flight,v);}
        void frame(long t,double age,double x,double y,boolean pose,String id) {
            handler.advance(5000+t);long captured=5000+t-(long)age;
            UavSight.Direction d=pose?UavSight.project(x,y,optics,new UavSight.Pose(captured,-45,0,0),0):null;
            flight.observeUav(new UavObliqueMission.Ray(captured,x,y,optics,d),id,captured,SystemClock.now);
        }
        void begin() {flight.beginUav();handler.advance(SystemClock.now+80);}
        void personFrame(long t,double age,double range,boolean clipped,String id) {
            handler.advance(5000+t);
            long captured=5000+t-(long)age;
            double height;
            try { height=(Double)get("height"); } catch (Exception failure) { throw new AssertionError(failure); }
            double stature=1.7;
            double pitch=-Math.toDegrees((Math.atan2(height,range)+Math.atan2(height-stature,range))/2);
            UavSight.Pose pose=new UavSight.Pose(captured,pitch,0,0);
            double headY=UavSight.cameraErrors(new UavSight.Direction(range,0,height-stature,0,0),optics,pose)[1];
            double feetY=UavSight.cameraErrors(new UavSight.Direction(range,0,height,0,0),optics,pose)[1];
            if (clipped) feetY=.50;
            UavSight.PoseHistory history=new UavSight.PoseHistory();
            history.add(captured,pitch,0,0);
            UavObliqueMission.Ray raw=UavObliqueMission.Ray.person(captured,0,(headY+feetY)/2,
                optics,captured,(feetY-headY)/2);
            UavObliqueMission.Ray resolved=history.resolve(raw,SystemClock.now);
            if (!clipped && age<=450) check(resolved!=null && Math.abs(resolved.personRange(height)-range)<1e-6,
                "person range uses the feet at the corresponding pose");
            flight.observeUav(resolved!=null?resolved:raw,id,captured,SystemClock.now);
        }
    }
    static void check(boolean b,String s) {if(!b)throw new AssertionError(s);}
    public static void main(String[] args) throws Exception {
        Fixture live=new Fixture();live.frame(0,100,.20,-.12,true,"uav-A");live.begin();
        for(int t=150;t<=1200;t+=150) live.frame(t,100,.20,-.12,true,"uav-A");
        check(live.sdk.enableRequests==1 && live.sdk.movementCommands>0 && live.sdk.lastSpeed>0,
            "off-center UAV can enter actual authority callback and send coordinated bounded velocity");
        check(live.sdk.lastSpeed<=1.,"selected speed cap");
        live.frame(1350,100,.20,-.12,false,"uav-A");
        check(live.sdk.lastSpeed==0 && live.sdk.lastYaw==0,"missing capture pose must immediately hold without scanning");
        live.frame(1500,100,.20,-.12,true,"uav-A");
        check(live.sdk.lastSpeed<=.061,"pose recovery restarts with acceleration limit");
        live.frame(1650,100,.43,-.12,true,"uav-A");
        check(live.sdk.lastSpeed>0,"off-center target can continue following");
        live.frame(1800,100,.20,-.12,true,"uav-B");check(live.sdk.releases==1,"different identity releases authority");
        Fixture missing=new Fixture();missing.frame(0,100,.2,0,false,"uav-A");missing.begin();
        check(missing.sdk.enableRequests==0,"missing world pose cannot obtain authority");
        Fixture stale=new Fixture();stale.frame(0,550,.2,0,true,"uav-A");stale.begin();
        check(stale.sdk.enableRequests==0,"stale resolved sight cannot obtain authority");
        Fixture shallow=new Fixture();
        long observed=SystemClock.now-100;
        UavSight.Direction sight=UavSight.project(0,0,shallow.optics,new UavSight.Pose(observed,-14.5,0,0),0);
        shallow.flight.observeUav(new UavObliqueMission.Ray(observed,0,0,shallow.optics,sight),"uav-A",observed,SystemClock.now);
        shallow.begin();
        shallow.handler.advance(5200);
        check(shallow.sdk.enableRequests==1 && shallow.sdk.lastNorth>0,"recorded 14.5 degree sight starts continuous 45 degree mode");
        shallow.handler.advance(6200);
        check(shallow.sdk.releases==1,"sustained link loss returns authority");
        Fixture latePreview=new Fixture();
        latePreview.frame(0,100,.20,-.12,true,"uav-A");latePreview.begin();
        latePreview.frame(200,100,.20,-.12,true,"uav-A");
        for (int now=350;now<=1550;now+=150) latePreview.frame(now,520,.20,-.12,true,"uav-A");
        check(latePreview.sdk.releases==0 && latePreview.sdk.lastSpeed==0,
            "late packets keep link alive while control holds");
        latePreview.frame(1700,100,.20,-.12,true,"uav-A");
        check(latePreview.sdk.releases==0 && latePreview.sdk.lastSpeed>0,"fresh original observation resumes");
        for (int now=1850;now<=3650;now+=150) latePreview.frame(now,100,.20,-.12,false,"uav-A");
        check(latePreview.sdk.releases==1 && latePreview.flight.uavStatus().contains("原无人机"),
            "long target loss requires renewed authorization on an otherwise healthy link");
        Fixture person=new Fixture();person.personFrame(0,100,3.,false,"person-A");
        person.flight.beginUav();person.handler.advance(5080);
        for(int t=150;t<=1200;t+=150) person.personFrame(t,100,3.,false,"person-A");
        check(person.sdk.enableRequests==1 && person.sdk.lastNorth>0 && person.sdk.lastSpeed<=.35,
            "person approach uses limited translation after valid observations");
        person.personFrame(1350,100,2.,false,"person-A");
        check(person.sdk.lastSpeed==0 && person.sdk.lastYaw==0,"estimated two-meter distance holds");
        person.personFrame(1500,100,1.6,false,"person-A");
        person.personFrame(1560,100,1.6,false,"person-A");
        person.personFrame(1610,100,1.6,false,"person-A");
        check(person.sdk.lastNorth<0 && person.sdk.lastSpeed<=.6,"closer than the band backs away within cap");
        person.personFrame(1650,100,3.,true,"person-A");
        check(person.sdk.lastSpeed==0 && person.sdk.lastYaw==0,"clipped feet stop person translation");
        person.personFrame(1800,100,3.,false,"person-A");
        check(person.sdk.lastSpeed>0 && person.sdk.lastSpeed<=.06+1e-9,"fresh range resumes immediately with bounded acceleration");
        person.personFrame(1950,100,3.,false,"person-B");
        check(person.sdk.releases==1,"person identity change releases control");
        Fixture personStale=new Fixture();personStale.personFrame(0,550,3.,false,"person-A");
        personStale.flight.beginUav();
        check(personStale.sdk.enableRequests==0,"stale person range cannot obtain authority");
        Fixture lower=new Fixture();lower.set("height",3.);
        lower.personFrame(0,100,3.,false,"person-A");lower.begin();
        lower.handler.advance(5200);
        check(lower.sdk.enableRequests==1 && lower.sdk.lastNorth>0,"person mode works below the old four-meter threshold");
        System.out.println("Person distance replay passed: typed entry, bounded motion, two-meter hold, clipped feet, stale frame and identity release");
        System.out.println("MovingUavFlightReplay passed: off-center start, callback, pose loss, recovery, edge, identity and stale start guards; SDK doubles only");
    }
}
