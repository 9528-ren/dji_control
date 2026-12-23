package com.airia.drone.payload.data;

public class PlRespPathSafety extends PlBaseResp {
    private String path;

    public PlRespPathSafety() {}

    public int[] parsePath() {
        if (ok()) {
            return null;
        }
        if (path == null || path.isEmpty()) {
            return null;
        }
        String[] pathArray = path.trim().split(",");
        if (pathArray == null || pathArray.length < 2) {
            return null;
        }
        int[] pathInt = new int[pathArray.length / 2 * 2];
        for (int i = 0; i < pathArray.length; i++) {
            try {
                pathInt[i] = Integer.parseInt(pathArray[i]);
            } catch (NumberFormatException e) {
                pathInt[i] = -1;
            }
        }
        return pathInt;
    }

    public String getPath() {
        return path;
    }

    public void setPath(String path) {
        this.path = path;
    }

    @Override
    public String toString() {
        return "PlRespPathSafety{" +
                "ret=" + ret +
                ", path='" + path + '\'' +
                '}';
    }
}
