package com.airia.drone.payload.data;

import com.airia.drone.payload.util.PlUtil;

public class PlReqPathSafety {
    private String point;
    private String path;
    private String radius;
    private String expand;
    private String ref;

    public PlReqPathSafety() {}

    public static PlReqPathSafety build(double[] pointArray, int[] pathArray,
                                        double radiusMin, double radiusMax,
                                        double expandOut, double expandIn,
                                        double[] refArray) {
        PlReqPathSafety reqPathSafety = new PlReqPathSafety();
        reqPathSafety.setPoint(addDot(pointArray, true));
        reqPathSafety.setPath(addDot(pathArray));
        reqPathSafety.setRadius(addDot(new double[]{radiusMin, radiusMax}, false));
        reqPathSafety.setExpand(addDot(new double[]{expandOut, expandIn}, false));
        reqPathSafety.setRef(addDot(refArray, true));
        return reqPathSafety;
    }

    private static String addDot(double[] rawArray, boolean isPos) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < rawArray.length; i++) {
            double item = rawArray[i];
            int keepXiaoshuCount;
            if (isPos) {
                boolean isAlt = ((i + 1) % 3 == 0);
                keepXiaoshuCount = isAlt ? 2 : 6;
            } else {
                keepXiaoshuCount = 2;
            }
            sb.append(PlUtil.keepXiaoshuLength(item, keepXiaoshuCount));
            if (i < rawArray.length - 1) {
                sb.append(",");
            }
        }
        return sb.toString();
    }

    private static String addDot(int[] pathArray) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < pathArray.length; i++) {
            int item = pathArray[i];
            sb.append(item);
            if (i < pathArray.length - 1) {
                sb.append(",");
            }
        }
        return sb.toString();
    }

    public String getPoint() {
        return point;
    }

    public void setPoint(String point) {
        this.point = point;
    }

    public String getPath() {
        return path;
    }

    public void setPath(String path) {
        this.path = path;
    }

    public String getRadius() {
        return radius;
    }

    public void setRadius(String radius) {
        this.radius = radius;
    }

    public String getExpand() {
        return expand;
    }

    public void setExpand(String expand) {
        this.expand = expand;
    }

    public String getRef() {
        return ref;
    }

    public void setRef(String ref) {
        this.ref = ref;
    }

    @Override
    public String toString() {
        return "PlReqPathSafety{" +
                "point='" + point + '\'' +
                ", path='" + path + '\'' +
                ", radius='" + radius + '\'' +
                ", expand='" + expand + '\'' +
                ", ref='" + ref + '\'' +
                '}';
    }
}
