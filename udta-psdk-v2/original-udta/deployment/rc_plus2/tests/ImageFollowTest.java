package org.udta.fieldvision;

import java.io.BufferedReader;
import java.io.InputStreamReader;

public final class ImageFollowTest {
    private static void check(boolean pass,String message) {
        if (!pass) throw new AssertionError(message);
    }
    private static ImageFollow.Box uav(double x,double w) {
        return ImageFollow.Box.from(1000,1,false,true,15,x-w/2,.47,x+w/2,.53,1280,960,0,0,1280,960);
    }
    private static ImageFollow.Box vehicleAt(long stamp, double size, double x) {
        return ImageFollow.Box.from(stamp,stamp*1000000,"car",false,20,
                x-size/2,.5-size*.325,x+size/2,.5+size*.325,1280,960,0,0,1280,960);
    }
    private static void adaptiveRetreat() {
        ImageFollow.Box seed=vehicleAt(1000,.109,.5);
        ImageFollow mission=new ImageFollow(1000,seed);
        double last=0;
        for(int i=1;i<=7;i++) {
            long now=1000+i*100;
            double speed=mission.update(now,vehicleAt(now,.109*Math.exp(-i*.055),.5),0,-20).north;
            check(speed-last<=.080001, "bounded acceleration");
            last=speed;
        }
        check(mission.requestedNorth()>2.9, "sustained shrink raises requested speed");
        ImageFollow.Box lastBox=vehicleAt(1700,.109*Math.exp(-7*.055),.5);
        mission.update(1810,lastBox,0,-20);
        check(mission.requestedNorth()>2.9, "repeat does not alter evidence");
        mission.update(2120,lastBox,0,-20);
        check(mission.activeBoost()==0, "old sample cannot keep boost");
        mission.update(2200,vehicleAt(2200,.052,.5),0,-20);
        check(mission.activeBoost()==0, "gap resets trend");
        mission.update(2300,vehicleAt(2300,.060,.5),0,-20);
        check(mission.activeBoost()==0, "expanding target does not boost");
        check(mission.update(2400,null,0,-20).north==0, "lost target holds");
        check(mission.update(2500,vehicleAt(2500,.202,.5),0,-20).north==0, "stop remains active");
        ImageFollow sustained = new ImageFollow(1000, seed);
        double sustainedSpeed = 0;
        for (int i=1;i<=45;i++) {
            long now=1000+i*100;
            sustainedSpeed=sustained.update(now,vehicleAt(now,.109*Math.exp(-i*.03),.5),0,-20).north;
        }
        check(Math.abs(sustainedSpeed-3.0)<1e-6, "sustained clear retreat reaches vehicle limit");
        double near = sustained.update(5600,vehicleAt(5600,.182,.5),0,-20).north;
        check(near > 0 && Math.abs(sustained.requestedNorth()-1.2)<1e-9,
                "approach removes retreat boost without threshold taper");
        check(sustained.update(5700,vehicleAt(5700,.20,.5),0,-20).north==0,
                "at the threshold, command zero");
        check(sustained.update(5800,null,0,-20).north==0, "loss stops on this tick");
        ImageFollow nearThreshold = new ImageFollow(1000, vehicleAt(1000,.198,.5));
        nearThreshold.update(1100,vehicleAt(1100,.199,.5),0,-20);
        check(Math.abs(nearThreshold.requestedNorth()-1.2)<1e-9, "no taper just below threshold");
    }
    public static void main(String[] args) throws Exception {
        check(ImageFollow.groundSpeed("person", 1)==3.2, "person maximum");
        check(ImageFollow.groundSpeed("truck", 1)==3.0, "vehicle maximum");
        check(ImageFollow.groundSpeed("truck", 0)==1.2, "no boost without motion");
        check(ImageFollow.maxSpeed("uav")==.8, "UAV unchanged");
        adaptiveRetreat();
        ImageFollow.Box small=uav(.5,.08);
        ImageFollow m=new ImageFollow(900,small);
        check(!small.reached() && uav(.5,.15).reached(),"inclusive UAV width");
        check(m.update(1000,small,90,-20).east>0,"ground direction");
        check(m.update(1100,uav(.75,.08),90,-20).east==0,"wait for center");
        check(m.update(1200,small,0,-89).north==0,"nadir");
        check(m.update(1500,small,0,-20).north==0,"stale");
        check(m.termination(uav(.5,.15),-30)!=null,"box");
        check(m.termination(small,-89)!=null,"overhead");
        check(m.termination(uav(.6,.08),-89)==null,"off center is not overhead");
        check(uav(.04,.08).reached(),"clipped");
        check(uav(.5,Double.NaN)==null,"invalid");
        ImageFollow.Box padded=ImageFollow.Box.from(1000,1,true,false,15,.45,.44,.55,.56,1280,1000,0,100,1280,900);
        check(padded.reached() && padded.error()<1e-6,"padding");
        check(m.termination(padded,-30)!=null,"profile change");
        if (args.length==0) { System.out.println("ImageFollowTest passed"); return; }
        // Replay measured metadata through the production box conversion and stop predicate.
        BufferedReader input=new BufferedReader(new InputStreamReader(System.in));
        for (String line;(line=input.readLine())!=null;) {
            String[] fields=line.split(" ");
            boolean person=fields[0].equals("person"),zoom=fields[1].equals("3");
            double[] b=new double[10];
            for(int i=0;i<10;i++) b[i]=Double.parseDouble(fields[i+2]);
            ImageFollow.Box box=ImageFollow.Box.from(1000,1,person,zoom,ImageFollow.defaultPercent(person,zoom),
                b[0],b[1],b[2],b[3],b[4],b[5],b[6],b[7],b[8],b[9]);
            check(box!=null,"recorded geometry");
            System.out.println(box.limit+" "+box.size+" "+box.reached());
        }
    }
}
