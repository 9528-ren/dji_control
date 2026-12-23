package org.udta.fieldvision;

public final class CameraControlTest {
    public static void main(String[] args) {
        check(CameraControl.gain(true,false,1.)==1.,"wide gain unchanged");
        double gain=CameraControl.gain(false,true,3.);
        check(gain>.34 && gain<.36,"3x optical gain reduced using field of view");
        check(CameraControl.gain(false,true,7.)==0.,"unsupported 7x cannot issue a step");
        check(CameraControl.pairedUav(true,3.,true,true,true,true,true,200),"paired 3x UAV supported");
        check(!CameraControl.pairedUav(true,3.,true,true,true,true,true,451),"late image withheld");
        check(!CameraControl.pairedUav(true,3.,true,true,true,true,true,Double.NaN),"unknown age withheld");
        check(!CameraControl.pairedUav(true,3.,true,true,true,true,true,-1),"future image withheld");
        check(!CameraControl.pairedUav(true,3.,false,true,true,true,true,200),"native 3x not used as paired evidence");
        check(!CameraControl.pairedUav(true,3.,true,false,true,true,true,200),"geometry mismatch withheld");
        check(!CameraControl.pairedUav(true,3.,true,true,false,true,true,200),"inspection and replay cannot control");
        check(!CameraControl.pairedUav(true,3.,true,true,true,false,true,200),"slow acquisition not a fast control source");
        check(!CameraControl.pairedUav(true,3.,true,true,true,true,false,200),"3x person control not implicitly enabled");
        System.out.println("12 camera control checks passed");
    }
    private static void check(boolean value,String message) { if(!value) throw new AssertionError(message); }
}
