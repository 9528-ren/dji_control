package com.airia.drone.payload.jni;

public class ZtGeographyCoordinateTransform {
    // Load native library
    static {
        System.loadLibrary("ztgeography");
    }

    // Native method declarations
    private native long createNativeObject(char type);
    private native void destroyNativeObject(long nativePtr);
    private native boolean xy2bl(long nativePtr, double x, double y, double[] result);
    private native boolean bl2xy(long nativePtr, double lat, double lon, double[] result);
    private native boolean xyz2blh(long nativePtr, double x, double y, double z, double[] result);
    private native boolean blh2xyz(long nativePtr, double lat, double lon, double ht, double[] result);

    // Native object pointer
    private long nativePtr;

    public ZtGeographyCoordinateTransform(char type) {
        nativePtr = createNativeObject(type);
    }

    @Override
    protected void finalize() throws Throwable {
        try {
            if (nativePtr != 0) {
                destroyNativeObject(nativePtr);
                nativePtr = 0;
            }
        } finally {
            super.finalize();
        }
    }

    public boolean xy2bl(double x, double y, double[] result) {
        if (result == null || result.length < 2) {
            throw new IllegalArgumentException("Result array must have at least 2 elements");
        }
        return xy2bl(nativePtr, x, y, result);
    }

    public boolean bl2xy(double lat, double lon, double[] result) {
        if (result == null || result.length < 2) {
            throw new IllegalArgumentException("Result array must have at least 2 elements");
        }
        return bl2xy(nativePtr, lat, lon, result);
    }

    public boolean xyz2blh(double x, double y, double z, double[] result) {
        if (result == null || result.length < 3) {
            throw new IllegalArgumentException("Result array must have at least 3 elements");
        }
        return xyz2blh(nativePtr, x, y, z, result);
    }

    public boolean blh2xyz(double lat, double lon, double ht, double[] result) {
        if (result == null || result.length < 3) {
            throw new IllegalArgumentException("Result array must have at least 3 elements");
        }
        return blh2xyz(nativePtr, lat, lon, ht, result);
    }
}