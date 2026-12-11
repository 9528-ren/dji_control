package com.fczw.aipatrol.util;

import java.util.ArrayList;
import java.util.List;

import cn.maicro.util.Result;

/**
 * @ClassName PointClustering
 * @Description 实现过滤散点并只保留集中在一块的点
 * @Date 2023/11/30 13:59
 */
public class PointClustering {
    private static final double RADIUS = 360.0;
    private static final int MIN_POINTS = 2;

    public static List<Result> filterScatterPoints(List<Result> points) {
        List<Result> filteredPoints = new ArrayList<>();
        for (Result point : points) {
            int neighborCount = countNeighbors(point, points);
            if (neighborCount >= MIN_POINTS) {
                filteredPoints.add(point);
            }
        }
        return filteredPoints;
    }


    /**
     * 找出y轴临近的点个数（跌落时熔断器一般都是横向成排）
     * @param point
     * @param points
     * @return
     */
    private static int countNeighbors(Result point, List<Result> points) {
        int neighborCount = 0;
        for (Result otherPoint : points) {
            if (point.yDistanceTo(otherPoint) <= RADIUS) {
                neighborCount++;
            }
        }
        return neighborCount;
    }
}
