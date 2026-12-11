package com.airia.drone.payload.data;

import java.util.ArrayList;
import java.util.List;
import java.lang.Math;

import javax.annotation.Nullable;

public class PlRespDaoxianInfo {
    private Integer num;
    private String head;

    public PlRespDaoxianInfo() {}

    public @Nullable List<PlRespDaoxianItemInfo> getParsedLineItem() {
        if (head == null || head.trim().isEmpty()) {
            return null;
        }
        
        // 移除字符串中的引号和空格
        String cleanHead = head.replaceAll("\"", "").trim();
        if (cleanHead.isEmpty()) {
            return null;
        }
        
        // 按逗号分割字符串
        String[] parts = cleanHead.split(",");
        int itemCount = parts.length / 6; // 每6个值组成一个对象
        if (num != null) {
            itemCount = Math.min(itemCount, num);
        }
        if (itemCount < 1) {
            return null;
        }

        List<PlRespDaoxianItemInfo> result = new ArrayList<>();

        // 每6个值组成一个PlRespDaoxianItemInfo对象：nearOffsetX, nearOffsetY, nearOffsetZ, remoteOffsetX, remoteOffsetY, remoteOffsetZ
        for (int i = 0; i < itemCount; i++) {
            try {
                PlRespDaoxianItemInfo item = new PlRespDaoxianItemInfo();
                int baseIndex = i * 6;
                    
                // 解析nearOffsetX
                item.setNearOffsetX(Double.parseDouble(parts[baseIndex].trim()));
                
                // 解析nearOffsetY
                item.setNearOffsetY(Double.parseDouble(parts[baseIndex + 1].trim()));
                
                // 解析nearOffsetZ
                item.setNearOffsetZ(Double.parseDouble(parts[baseIndex + 2].trim()));
                
                // 解析remoteOffsetX
                item.setRemoteOffsetX(Double.parseDouble(parts[baseIndex + 3].trim()));
                
                // 解析remoteOffsetY
                item.setRemoteOffsetY(Double.parseDouble(parts[baseIndex + 4].trim()));
                
                // 解析remoteOffsetZ
                item.setRemoteOffsetZ(Double.parseDouble(parts[baseIndex + 5].trim()));
                
                result.add(item);
            } catch (NumberFormatException e) {
                e.printStackTrace();
            }
        }
        
        return result;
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

    @Override
    public String toString() {
        return "PlRespDaoxianInfo{" +
                "num=" + num +
                ", head=" + head +
                '}';
    }

    public static class PlRespDaoxianItemInfo {
        /**
         * 坐标系：前(x+)右(y+)下(z+)
         */
        private double nearOffsetX;
        private double nearOffsetY;
        private double nearOffsetZ;
        private double remoteOffsetX;
        private double remoteOffsetY;
        private double remoteOffsetZ;

        public PlRespDaoxianItemInfo() {}
        
        public double getNearOffsetX() {
            return nearOffsetX;
        }
        
        public void setNearOffsetX(double nearOffsetX) {
            this.nearOffsetX = nearOffsetX;
        }
        
        public double getNearOffsetY() {
            return nearOffsetY;
        }
        
        public void setNearOffsetY(double nearOffsetY) {
            this.nearOffsetY = nearOffsetY;
        }
        
        public double getRemoteOffsetX() {
            return remoteOffsetX;
        }
        
        public void setRemoteOffsetX(double remoteOffsetX) {
            this.remoteOffsetX = remoteOffsetX;
        }
        
        public double getRemoteOffsetY() {
            return remoteOffsetY;
        }
        
        public void setRemoteOffsetY(double remoteOffsetY) {
            this.remoteOffsetY = remoteOffsetY;
        }
        
        public double getNearOffsetZ() {
            return nearOffsetZ;
        }
        
        public void setNearOffsetZ(double nearOffsetZ) {
            this.nearOffsetZ = nearOffsetZ;
        }
        
        public double getRemoteOffsetZ() {
            return remoteOffsetZ;
        }
        
        public void setRemoteOffsetZ(double remoteOffsetZ) {
            this.remoteOffsetZ = remoteOffsetZ;
        }
        
        @Override
        public String toString() {
            return "PlRespDaoxianItemInfo{" +
                    "nearOffsetX=" + nearOffsetX +
                    ", nearOffsetY=" + nearOffsetY +
                    ", nearOffsetZ=" + nearOffsetZ +
                    ", remoteOffsetX=" + remoteOffsetX +
                    ", remoteOffsetY=" + remoteOffsetY +
                    ", remoteOffsetZ=" + remoteOffsetZ +
                    '}';
        }
    }
}
