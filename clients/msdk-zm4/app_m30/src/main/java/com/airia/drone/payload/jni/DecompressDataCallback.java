package com.airia.drone.payload.jni;

public interface DecompressDataCallback {
    public void onDecompressData(float[] xyz, float[] rgb);
}
