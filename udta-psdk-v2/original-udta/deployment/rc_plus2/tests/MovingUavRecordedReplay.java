package org.udta.fieldvision;
import java.nio.file.*;
import java.util.*;
import java.io.*;

/** Open-loop command dry run only. Pose assumptions are explicit input columns. */
public final class MovingUavRecordedReplay {
    public static void main(String[] args) throws Exception {
        Path input=Paths.get(args[0]);boolean assume=Boolean.parseBoolean(args[2]);
        UavObliqueMission mission=null;double origin=-1;String currentId="";boolean started=false,ended=false;
        try(PrintWriter out=new PrintWriter(Files.newBufferedWriter(Paths.get(args[1])))) {
            out.println("source,time_s,frame,state,x,y,age_ms,pose_mode,resolved,angle_deg,bearing_deg,command_n,command_e,yaw_rate,decision,identity_stop");
            for(String line:Files.readAllLines(input)) {
                if(line.startsWith("source\t"))continue;
                String[] f=line.split("\t",-1);String source=f[0],id=f[8];
                double t=Double.parseDouble(f[1]),x=Double.parseDouble(f[4]),y=Double.parseDouble(f[5]);
                if(origin<0)origin=t;long now=1000+Math.round((t-origin)*1000),age=Math.round(Double.parseDouble(f[6]));
                boolean visible=Boolean.parseBoolean(f[3]),identityStop=false;
                if(mission==null) {mission=new UavObliqueMission(now,false);currentId=id;}
                if(!id.isEmpty() && !currentId.isEmpty() && !id.equals(currentId))identityStop=true;
                UavSight.Optics optics=UavSight.optics(f[7].equals("wide"),f[7].equals("3x"),f[7].equals("3x")?3.:1.,assume?4./3:Double.parseDouble(f[9]));
                long capture=now-age;
                UavSight.Direction direction=assume && visible?UavSight.project(x,y,optics,new UavSight.Pose(capture,-45,0,0),0):null;
                UavObliqueMission.Ray ray=visible?new UavObliqueMission.Ray(capture,x,y,optics,direction,Long.parseLong(f[10])):null;
                if(!started && !ended && ray!=null && UavObliqueMission.fresh(now,ray.time)
                        && ray.direction!=null && ray.direction.down>0) started=true;
                if (identityStop) ended=true;
                UavObliqueMission.Command c=mission.update(now,started && !ended ? ray : null,Double.NaN);
                out.printf(Locale.ROOT,"%s,%.6f,%s,%s,%.6f,%.6f,%d,%s,%s,%.6f,%.6f,%.6f,%.6f,%.6f,%s,%s%n",
                    source,t,f[2],visible?"locked":"missing",x,y,age,assume?"virtual4x3_fixed_-45_north0_NOT_flight_reconstruction":"pose_not_available",
                    direction!=null,direction==null?0:direction.angle,direction==null?0:direction.bearing,
                    c.north,c.east,0.,!started?"start_gate_rejects_missing_pose_or_geometry":age>450?"stale_external_hold":identityStop?"identity_hold":ended?"stopped":mission.decisionReason(),identityStop);
            }
        }
    }
}
