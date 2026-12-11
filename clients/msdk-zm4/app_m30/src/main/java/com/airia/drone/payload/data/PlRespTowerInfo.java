package com.airia.drone.payload.data;

import java.util.ArrayList;
import java.util.List;
import com.tencent.mars.xlog.Log;

public class PlRespTowerInfo {
    private static final String TAG = "PlRespTowerInfo";

    private Integer num;
    private String head;

    public PlRespTowerInfo() {}

    /* public String getFormatString() {
        if (head == null) {
            return "";
        }
        if (num == null || num < 1) {
            return "";
        }
        String[] tempArray = head.trim().split(",");
        if (tempArray == null) {
            return "";
        }
        int actualNum = Math.min(num, tempArray.length / 3);

        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < actualNum; i++) {
            try {
                sb.append(String.format("[%.6f, %.6f, %.2f]", Double.parseDouble(tempArray[i * 3]), Double.parseDouble(tempArray[i * 3 + 1]), Double.parseDouble(tempArray[i * 3 + 2])));   
                if (i < actualNum - 1) {
                    sb.append("\n");
                }
            } catch (Exception e) {
                Log.i(TAG, "parseTower error: " + e.getMessage());
            }
        }
        return sb.toString();
    } */

    public static String format(List<double[]> towerArray) {
        if (towerArray == null || towerArray.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < towerArray.size(); i++) {
            try {
                sb.append(String.format("[%.6f, %.6f, %.2f]", towerArray.get(i)[0], towerArray.get(i)[1], towerArray.get(i)[2]));   
                if (i < towerArray.size() - 1) {
                    sb.append("\n");
                }
            } catch (Exception e) {
                Log.i(TAG, "parseTower error: " + e.getMessage());
            }
        }
        return sb.toString();
    }

    public List<double[]> parseTowerArray() {
        if (head == null) {
            return null;
        }
        if (num == null || num < 1) {
            return null;
        }
        String[] tempArray = head.trim().split(",");
        if (tempArray == null) {
            return null;
        }
        int actualNum = Math.min(num, tempArray.length / 3);
        List<double[]> towerArray = new ArrayList<>(actualNum);
        for (int i = 0; i < actualNum; i++) {
            try {
                towerArray.add(new double[]{Double.parseDouble(tempArray[i * 3]), Double.parseDouble(tempArray[i * 3 + 1]), Double.parseDouble(tempArray[i * 3 + 2])});
            } catch (Exception e) {
                Log.i(TAG, "parseTower error: " + e.getMessage());
            }
        }
        return towerArray;
    }

    public static boolean towerItemInfoValid(double[] towerItem) {
        if (towerItem == null || towerItem.length != 3) {
            return false;
        }
        return (Math.abs(towerItem[0]) < 181 && Math.abs(towerItem[1]) < 181);
    }
   
    public Integer getNum() {
        return num;
    }

    public void setNum(Integer num) {
        this.num = num;
    }

    public String getHead() {
        return head;
    }

    public void setHead(String head) {
        this.head = head;
    }

    public String toString() {
        return "PlRespTowerInfo{" +
                "num=" + num +
                ", head='" + head + '\'' +
                '}';
    }
}
