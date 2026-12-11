package com.airia.drone.payload.data;

import androidx.annotation.NonNull;

import com.airia.drone.payload.core.DynamicFloatArray;

import java.util.ArrayList;
import java.util.List;

public class PlPointCloudInfo {
    // minX, minY, minZ, maxX, maxY, maxZ
    private float[] bound = new float[]{Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE,
            -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
    private DynamicFloatArray xyz = new DynamicFloatArray();
    private DynamicFloatArray rgb = new DynamicFloatArray();

    private PlPointCloudInfo() {}

    public static PlPointCloudInfo buildEmpty() {
        PlPointCloudInfo item = new PlPointCloudInfo();
        return item;
    }

    public void clear() {
        bound[0] = Float.MAX_VALUE;
        bound[1] = Float.MAX_VALUE;
        bound[2] = Float.MAX_VALUE;
        bound[3] = -Float.MAX_VALUE;
        bound[4] = -Float.MAX_VALUE;
        bound[5] = -Float.MAX_VALUE;

        xyz.clear();
        rgb.clear();
    }

    public int addSegment(@NonNull List<Float> xyz, @NonNull List<Float> rgb) {
        for (int i = 0; i < xyz.size(); i++) {
            this.xyz.append(xyz.get(i));
            this.rgb.append(rgb.get(i));
        }

        // update bound
        for (int i = 0; i < xyz.size(); i++) {
            Float item = xyz.get(i);
            bound[i % 3] = compareAndReturn(bound[i % 3], item, false);
            bound[(i % 3) + 3] = compareAndReturn(bound[(i % 3) + 3], item, true);
        }

        return Math.max(this.xyz.size(), this.rgb.size());
    }

    public int addSegment(@NonNull DynamicFloatArray xyz, @NonNull DynamicFloatArray rgb) {
        this.xyz.append(xyz.get(), xyz.size());
        this.rgb.append(rgb.get(), rgb.size());

        // update bound
        for (int i = 0; i < xyz.size(); i++) {
            Float item = xyz.get()[i];
            bound[i % 3] = compareAndReturn(bound[i % 3], item, false);
            bound[(i % 3) + 3] = compareAndReturn(bound[(i % 3) + 3], item, true);
        }

        return Math.max(this.xyz.size(), this.rgb.size());
    }

    public void addSegment(@NonNull float[] xyz, @NonNull float[] rgb) {
        this.xyz.append(xyz);
        this.rgb.append(rgb);

        // update bound
        for (int i = 0; i < xyz.length; i++) {
            Float item = xyz[i];
            bound[i % 3] = compareAndReturn(bound[i % 3], item, false);
            bound[(i % 3) + 3] = compareAndReturn(bound[(i % 3) + 3], item, true);
        }
    }

    private float compareAndReturn(float crt, float candidate, boolean preferMax) {
        if (preferMax) {
            return Math.max(crt, candidate);
        }
        return Math.min(crt, candidate);
    }

    public int getXyzCount() {
        return xyz.size();
    }

    public int getRgbCount() {
        return rgb.size();
    }

    public @NonNull float[] getBound() {
        return bound;
    }

    public @NonNull float[] getXyz() {
        return xyz.get();
    }

    public @NonNull float[] getRgb() {
        return rgb.get();
    }

    public int getXyzLength() {
        return xyz.size();
    }

    public int getRgbLength() {
        return rgb.size();
    }
}
