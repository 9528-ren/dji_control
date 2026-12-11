package com.airia.drone.payload.jni;

public class PointXYZRGB {
    public float x;
    public float y;
    public float z;
    public char r;
    public char g;
    public char b;

    public PointXYZRGB() {
        this(0, 0, 0, (char) 255, (char) 255, (char) 255);
    }

    public PointXYZRGB(float x, float y, float z) {
        this(x, y, z, (char) 255, (char) 255, (char) 255);
    }

    public PointXYZRGB(float x, float y, float z, char r, char g, char b) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.r = r;
        this.g = g;
        this.b = b;
    }

    @Override
    public String toString() {
        return String.format("PointXYZRGB(x=%.6f, y=%.6f, z=%.6f, r=%d, g=%d, b=%d)",
                x, y, z,
                (int) r & 0xFF,
                (int) g & 0xFF,
                (int) b & 0xFF);
    }
}