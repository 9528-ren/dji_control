package com.airia.drone.payload.jni;

import java.util.List;

public class PCDParser {
    private long nativeHandle;

    static {
        System.loadLibrary("pcd_parser");
    }

    public PCDParser() {
        nativeHandle = createNativeObject();
    }

    public boolean loadFromFile(String filePath, List<PointXYZRGB> points) {
        return nativeLoadFromFile(nativeHandle, filePath, points);
    }

    public boolean loadFromFileWithTransform(String filePath, List<PointXYZRGB> points) {
        return nativeLoadFromFileWithTransform(nativeHandle, filePath, points);
    }

    @Override
    protected void finalize() throws Throwable {
        try {
            if (nativeHandle != 0) {
                destroyNativeObject(nativeHandle);
                nativeHandle = 0;
            }
        } finally {
            super.finalize();
        }
    }

    // Native methods
    private native long createNativeObject();
    private native void destroyNativeObject(long handle);
    private native boolean nativeLoadFromFile(long handle, String filePath, List<PointXYZRGB> points);
    private native boolean nativeLoadFromFileWithTransform(long handle, String filePath, List<PointXYZRGB> points);
}