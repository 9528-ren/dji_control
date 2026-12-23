package org.udta.fieldvision;

import java.util.Arrays;

public class AutoLockTest {
    static AutoLock.Hit hit(String kind,int id,double x) {
        return new AutoLock.Hit(kind,id,.84,x,.4,x+.08,.5);
    }
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    static ImageFollow.Box box(String k,double w) {
        return ImageFollow.Box.from(1000,1,k,false,12,.5-w/2,.47,.5+w/2,.53,1280,960,0,0,1280,960);
    }
    public static void main(String[] args) {
        for (String car:new String[]{"car","truck","bus"}) {
            for(boolean vehicle:new boolean[]{false,true}) for(int direction:new int[]{1,-1}) {
                AutoLock a=new AutoLock(vehicle,0);
                for(int i=0;i<3;i++) {
                    AutoLock.Hit p=hit("person",i%2,.2+i*.01);
                    AutoLock.Hit v=hit(car,1-i%2,.65+direction*i*.01);
                    AutoLock.Hit result=a.accept(i*100,"board",i,210,
                            i%2==0?Arrays.asList(p,v):Arrays.asList(v,p));
                    check(result==(i<2?null:vehicle?v:p));
                }
            }
            ImageFollow.Box small=box(car,.08);
            ImageFollow m=new ImageFollow(900,small);
            check(m.update(1000,small,0,-20).north>0 && m.requestedNorth()<=ImageFollow.maxSpeed(car));
            check(m.termination(box(car,.12),-20)!=null);
            check(m.termination(small,-89)!=null && m.termination(box("person",.08),-20)!=null);
            check(m.update(1600,small,0,-20).north==0);
        }
        AutoLock rollingClass = new AutoLock(true, 0);
        AutoLock.Hit firstLabel = hit("car", 0, .3);
        AutoLock.Hit secondLabel = hit("car", 0, .31);
        AutoLock.Hit thirdLabel = hit("bus", 0, .315);
        check(rollingClass.accept(0, "board", 0, 180, Arrays.asList(firstLabel)) == null);
        check(rollingClass.accept(125, "board", 1, 180, Arrays.asList(secondLabel)) == null);
        check(rollingClass.accept(250, "board", 2, 180, Arrays.asList(thirdLabel)) == thirdLabel);
        check(rollingClass.accept(375, "board", 3, 180,
            Arrays.asList(thirdLabel, hit("car", 1, .8))) == null && rollingClass.ambiguous);
        AutoLock a=new AutoLock(false,0);
        AutoLock.Hit p=hit("person",0,.3);
        check(a.accept(0,"a",0,180,Arrays.asList(p,p))==null && a.ambiguous);
        int i=0;
        for(int seq:new int[]{1,2,2,3,4,5,6,7})
            check(a.accept(++i*100,i<=6?"a":"b",seq,seq==3?400:190,Arrays.asList(p))==null);
        check(a.accept(10000,"b",8,185,Arrays.asList(p))==null);
        System.out.println("AutoLockTest PASS");
    }
}
