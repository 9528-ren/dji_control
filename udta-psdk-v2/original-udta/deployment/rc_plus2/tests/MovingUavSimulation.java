package org.udta.fieldvision;

import java.nio.file.*;
import java.io.*;
import java.util.*;

/** Independent 3D kinematics + camera/gimbal/transport plant, no Android or DJI. */
public final class MovingUavSimulation {
    static final double DT=.05,H=6.;
    static final class Frame {
        final long time,arrival;final double x,y;final boolean visible;
        Frame(long t,long delay,double x,double y,boolean visible) {
            time=t;arrival=t+delay;this.x=x;this.y=y;this.visible=visible;
        }
    }
    static double[] target(String scene,double t) {
        double moving=Math.min(t,8);
        if(scene.equals("forward_stop")) return new double[]{6+.45*moving,0};
        if(scene.equals("diagonal")) return new double[]{6+.30*moving,.30*moving};
        if(scene.equals("reverse")) return new double[]{6+.15*moving,.4*(t<4?t:t<8?8-t:0)};
        if(scene.equals("camera_only") || scene.equals("pixel_noise")) return new double[]{6,0};
        return new double[]{6,.45*moving};
    }
    // Plant camera implemented from explicit optical basis vectors, independent
    // from UavSight.project; world down is +H and gimbal pitch is negative down.
    static double[] image(double n,double e,double pitch,double yaw,boolean zoom) {
        double p=Math.toRadians(pitch),a=Math.toRadians(yaw);
        double forward=n*Math.cos(p)*Math.cos(a)+e*Math.cos(p)*Math.sin(a)-H*Math.sin(p);
        double right=-n*Math.sin(a)+e*Math.cos(a);
        double down=n*Math.sin(p)*Math.cos(a)+e*Math.sin(p)*Math.sin(a)+H*Math.cos(p);
        double th=Math.tan(Math.toRadians((zoom?35:84)/2.))*4/5.,tv=th*3/4.;
        return forward<=0?new double[]{9,9}:new double[]{right/forward/(2*th),down/forward/(2*tv)};
    }
    static void run(Path out,String scene,boolean zoom,int latency) throws Exception {
        String id=scene+"_"+(zoom?"3x":"wide")+"_"+latency;
        UavObliqueMission mission=new UavObliqueMission(1000,false);
        Random random=new Random(42);
        SimRayFactory optics=new SimRayFactory(zoom);
        PriorityQueue<Frame> pending=new PriorityQueue<>(Comparator.comparingLong(f->f.arrival));
        Frame last=null;long lastGimbal=-1000;
        double north=0,east=0,vn=0,ve=0,pitch=-45,yaw=0,body=0;
        double prevN=0,prevE=0,maxSpeed=0,maxSlew=0,maxTravel=0,commandDistance=0;
        int valid=0,band=0,offcenter=0,coordinated=0,unsafe=0,staleMotion=0,gapMotion=0,poseMotion=0;
        int locked=0;double tailSpeed=0;
        try(PrintWriter csv=new PrintWriter(Files.newBufferedWriter(out.resolve(id+".csv")))) {
            csv.println("time_s,target_n,target_e,own_n,own_e,true_angle_deg,pitch_deg,yaw_deg,source_x,source_y,age_ms,command_n,command_e,speed_mps,pose_resolved,visible,decision");
            for(int i=0;i<=480;i++) {
                double t=i*DT;long now=1000+Math.round(t*1000);
                double[] target=target(scene,t);
                if(scene.equals("camera_only")) { pitch=-45+5*Math.sin(t*1.2);yaw=4*Math.sin(t*.8); }
                boolean poseGap=scene.equals("pose_gap") && t>=4 && t<6;
                if(!poseGap) optics.pose(now,pitch,yaw,0);
                if(i%3==0) {
                    double[] xy=image(target[0]-north,target[1]-east,pitch,yaw,zoom);
                    if(scene.equals("pixel_noise")) { xy[0]+=random.nextGaussian()*.0015;xy[1]+=random.nextGaussian()*.0015; }
                    boolean present=!(scene.equals("loss") && t>=4 && t<6) && Math.abs(xy[0])<.5 && Math.abs(xy[1])<.5;
                    pending.add(new Frame(now,latency,xy[0],xy[1],present));
                }
                while(!pending.isEmpty() && pending.peek().arrival<=now) last=pending.remove();
                UavObliqueMission.Ray ray=last!=null && last.visible?optics.ray(last.time,last.x,last.y,now):null;
                double age=last==null?9999:now-last.time;
                UavObliqueMission.Command command=mission.update(now,ray,Double.NaN);
                double speed=Math.hypot(command.north,command.east);
                maxSpeed=Math.max(maxSpeed,speed);maxTravel=Math.max(maxTravel,Math.hypot(north,east));
                if(mission.decisionReason().equals("tracking"))
                    maxSlew=Math.max(maxSlew,Math.hypot(command.north-prevN,command.east-prevE)/DT);
                prevN=command.north;prevE=command.east;
                double[] truthPixels=image(target[0]-north,target[1]-east,pitch,yaw,zoom);
                double trueAngle=Math.toDegrees(Math.atan2(H,Math.hypot(target[0]-north,target[1]-east)));
                if(t>=1 && t<=18) {
                    valid++;if(Math.abs(trueAngle-45)<=2)band++;
                    if(last!=null && last.visible)locked++;
                    if(last!=null && last.visible && (Math.abs(last.x)>.1 || Math.abs(last.y)>.1)) {
                        offcenter++;if(speed>.02)coordinated++;
                    }
                    if(age>450 && speed>1e-8)staleMotion++;
                    if(last!=null && !last.visible && speed>1e-8)gapMotion++;
                    if(poseGap && optics.unresolved(ray) && speed>1e-8)poseMotion++;
                }
                if(speed>UavObliqueMission.UAV_MAX_SPEED_MPS+1e-6)unsafe++;
                commandDistance+=speed*DT;
                if(t>=22) tailSpeed=Math.max(tailSpeed,speed);
                if(!scene.equals("camera_only") && last!=null && last.visible && age<=320 && now-lastGimbal>=275) {
                    double[] errors=optics.gimbal(ray,now,last.x,last.y);
                    if(errors!=null) {
                        double gain=zoom?Math.tan(Math.toRadians(17.5))/Math.tan(Math.toRadians(42)):1;
                        double dp=GimbalFollow.pitchStep(.49+errors[1],.51+errors[1],1,0,1,age)*gain;
                        double dy=GimbalFollow.yawStep(errors[0],age,yaw-body)*gain;
                        // Slow-gimbal stress is deliberately below the real API cap.
                        double cap=scene.equals("slow_gimbal")?.30:3.;
                        pitch+=Math.max(-cap,Math.min(cap,dp));yaw+=Math.max(-cap,Math.min(cap,dy));
                        pitch=Math.max(-80,Math.min(-10,pitch));lastGimbal=now;
                    }
                }
                // First-order aircraft response, distinct from command slew limit.
                double requestedN=command.north,requestedE=command.east;
                vn+=(requestedN-vn)*Math.min(1,DT/.25);ve+=(requestedE-ve)*Math.min(1,DT/.25);
                north+=vn*DT;east+=ve*DT;
                csv.printf(Locale.ROOT,"%.3f,%.6f,%.6f,%.6f,%.6f,%.6f,%.6f,%.6f,%.6f,%.6f,%.0f,%.6f,%.6f,%.6f,%s,%s,%s%n",
                    t,target[0],target[1],north,east,trueAngle,pitch,yaw,last==null?0:last.x,last==null?0:last.y,age,
                    command.north,command.east,speed,!optics.unresolved(ray),last!=null && last.visible,mission.decisionReason());
            }
        }
        System.out.printf(Locale.ROOT,"RESULT,%s,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%.6f,%.6f,%.6f,%.6f,%.6f%n",
            id,valid,band,locked,offcenter,coordinated,unsafe,staleMotion,gapMotion,poseMotion,latency,maxSpeed,maxSlew,maxTravel,commandDistance,tailSpeed);
    }
    public static void main(String[] args) throws Exception {
        Locale.setDefault(Locale.ROOT);Path out=Paths.get(args[0]);Files.createDirectories(out);
        System.out.println("type,case,frames,within_two_degrees_frames,visible_frames,offcenter_frames,coordinated_frames,unsafe,stale_motion,lost_motion,pose_motion,latency_ms,max_speed,max_regular_slew,max_travel,command_distance,tail_speed");
        for(String scene:new String[]{"camera_only","pixel_noise","forward_stop","lateral","slow_gimbal","diagonal","reverse","pose_gap","loss"})
            for(boolean zoom:new boolean[]{false,true}) for(int latency:new int[]{100,300,500}) run(out,scene,zoom,latency);
    }
}
