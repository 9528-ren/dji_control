package com.airia.drone.payload.gl;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class PointCloudParser {
    private static final String PARAM_SPLIT_CHAR = " ";
    public static class Point {
        public float x, y, z;
        public float r, g, b;
    }

    public static List<Point> parse(String filePath) throws IOException {
        List<Point> points = new ArrayList<>();
        BufferedReader reader = new BufferedReader(new InputStreamReader(new FileInputStream(filePath), "gb2312"));

        String line;
        while ((line = reader.readLine()) != null) {
            String[] tokens = line.split(PARAM_SPLIT_CHAR);
            if (tokens.length < 3) continue;

            try {
                float x = Float.parseFloat(tokens[0]);
                float y = Float.parseFloat(tokens[1]);
                float z = Float.parseFloat(tokens[2]);
                if (!xyzValid(x) || !xyzValid(y) || !xyzValid(z)) {
                    continue;
                }
                Point point = new Point();
                point.x = x;
                point.y = y;
                point.z = z;
                if (tokens.length < 6) {
                    point.r = 0.0f;
                    point.g = 0.0f;
                    point.b = 0.0f;
                } else {
                    point.r = Float.parseFloat(tokens[3]) / 255.0f;
                    point.g = Float.parseFloat(tokens[4]) / 255.0f;
                    point.b = Float.parseFloat(tokens[5]) / 255.0f;
                }
                points.add(point);
            } catch (NumberFormatException e) {
                // 跳过格式错误行
            }
        }
        reader.close();

        float voxelSize;
        long fileSize = new File(filePath).length();
        if (fileSize < 1024 * 1024 * 100) {
            voxelSize = 0.01F;
        } else if (fileSize < 1024 * 1024 * 200) {
            voxelSize = 0.1F;
        } else {
            voxelSize = 0.3F;
        }
        return executeVoxelGridDownsample(points, voxelSize);
    }

    /**
     * 体素网格降采样
     * @param points 原始点云
     * @param voxelSize 体素边长（单位与点云一致，建议0.01~0.1）
     * @return 降采样后的点云
     */
    public static List<PointCloudParser.Point> executeVoxelGridDownsample(
            List<PointCloudParser.Point> points, float voxelSize) {
        Map<String, PointCloudParser.Point> voxelMap = new HashMap<>();
        for (PointCloudParser.Point point : points) {
            int ix = (int) Math.floor(point.x / voxelSize);
            int iy = (int) Math.floor(point.y / voxelSize);
            int iz = (int) Math.floor(point.z / voxelSize);
            String key = ix + "_" + iy + "_" + iz;
            // 只保留每个体素的第一个点（可改为中心点/平均点）
            if (!voxelMap.containsKey(key)) {
                voxelMap.put(key, point);
            }
        }
        return new ArrayList<>(voxelMap.values());
    }

    private static boolean xyzValid(float raw) {
        return Math.abs(raw) > 0.1;
    }
}