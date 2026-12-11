package com.fczw.aipatrol.util.kmz.data;

import java.util.List;

/**
 * 输电塔巡检数据（整合为单个类，包含内部类和完整的get/set方法）
 */
public class JiBeiWpInfo {
    // 顶级属性
    private String UTM;
    private String lineid;
    private List<Tower> towers;
    private String vLevel;
    private String FlyType;
    private String version;
    private String linename;
    private String tasktype;
    private String uavmodel;
    private String pms_lineid;
    private Integer towercount;
    private String sCameraType;
    private String CoordinateSystem;

    // ==================== 顶级属性 get/set 方法 ====================
    public String getUTM() {
        return UTM;
    }

    public void setUTM(String UTM) {
        this.UTM = UTM;
    }

    public String getLineid() {
        return lineid;
    }

    public void setLineid(String lineid) {
        this.lineid = lineid;
    }

    public List<Tower> getTowers() {
        return towers;
    }

    public void setTowers(List<Tower> towers) {
        this.towers = towers;
    }

    public String getvLevel() {
        return vLevel;
    }

    public void setvLevel(String vLevel) {
        this.vLevel = vLevel;
    }

    public String getFlyType() {
        return FlyType;
    }

    public void setFlyType(String flyType) {
        FlyType = flyType;
    }

    public String getVersion() {
        return version;
    }

    public void setVersion(String version) {
        this.version = version;
    }

    public String getLinename() {
        return linename;
    }

    public void setLinename(String linename) {
        this.linename = linename;
    }

    public String getTasktype() {
        return tasktype;
    }

    public void setTasktype(String tasktype) {
        this.tasktype = tasktype;
    }

    public String getUavmodel() {
        return uavmodel;
    }

    public void setUavmodel(String uavmodel) {
        this.uavmodel = uavmodel;
    }

    public String getPms_lineid() {
        return pms_lineid;
    }

    public void setPms_lineid(String pms_lineid) {
        this.pms_lineid = pms_lineid;
    }

    public Integer getTowercount() {
        return towercount;
    }

    public void setTowercount(Integer towercount) {
        this.towercount = towercount;
    }

    public String getsCameraType() {
        return sCameraType;
    }

    public void setsCameraType(String sCameraType) {
        this.sCameraType = sCameraType;
    }

    public String getCoordinateSystem() {
        return CoordinateSystem;
    }

    public void setCoordinateSystem(String coordinateSystem) {
        CoordinateSystem = coordinateSystem;
    }

    // ==================== 内部类：Tower（塔信息） ====================
    public static class Tower {
        private String towerid;
        private String towername;
        private String physical_id;
        private String running_tower_id;
        private List<Point> points;

        // Tower类 get/set 方法
        public String getTowerid() {
            return towerid;
        }

        public void setTowerid(String towerid) {
            this.towerid = towerid;
        }

        public String getTowername() {
            return towername;
        }

        public void setTowername(String towername) {
            this.towername = towername;
        }

        public String getPhysical_id() {
            return physical_id;
        }

        public void setPhysical_id(String physical_id) {
            this.physical_id = physical_id;
        }

        public String getRunning_tower_id() {
            return running_tower_id;
        }

        public void setRunning_tower_id(String running_tower_id) {
            this.running_tower_id = running_tower_id;
        }

        public List<Point> getPoints() {
            return points;
        }

        public void setPoints(List<Point> points) {
            this.points = points;
        }
    }

    // ==================== 内部类：Point（点位信息） ====================
    public static class Point {
        private Integer pitch;
        private String AimType;
        private Integer heading;
        private Integer Distance;
        private Double altitude;
        private Double latitude;
        private String linename;
        private Double longitude;
        private String actionName;
        private String SerialNumber;
        private Integer altitude_Aim;
        private Integer latitude_Aim;
        private Integer longitude_Aim;

        // Point类 get/set 方法
        public Integer getPitch() {
            return pitch;
        }

        public void setPitch(Integer pitch) {
            this.pitch = pitch;
        }

        public String getAimType() {
            return AimType;
        }

        public void setAimType(String aimType) {
            AimType = aimType;
        }

        public Integer getHeading() {
            return heading;
        }

        public void setHeading(Integer heading) {
            this.heading = heading;
        }

        public Integer getDistance() {
            return Distance;
        }

        public void setDistance(Integer distance) {
            Distance = distance;
        }

        public Double getAltitude() {
            return altitude;
        }

        public void setAltitude(Double altitude) {
            this.altitude = altitude;
        }

        public Double getLatitude() {
            return latitude;
        }

        public void setLatitude(Double latitude) {
            this.latitude = latitude;
        }

        public String getLinename() {
            return linename;
        }

        public void setLinename(String linename) {
            this.linename = linename;
        }

        public Double getLongitude() {
            return longitude;
        }

        public void setLongitude(Double longitude) {
            this.longitude = longitude;
        }

        public String getActionName() {
            return actionName;
        }

        public void setActionName(String actionName) {
            this.actionName = actionName;
        }

        public String getSerialNumber() {
            return SerialNumber;
        }

        public void setSerialNumber(String serialNumber) {
            SerialNumber = serialNumber;
        }

        public Integer getAltitude_Aim() {
            return altitude_Aim;
        }

        public void setAltitude_Aim(Integer altitude_Aim) {
            this.altitude_Aim = altitude_Aim;
        }

        public Integer getLatitude_Aim() {
            return latitude_Aim;
        }

        public void setLatitude_Aim(Integer latitude_Aim) {
            this.latitude_Aim = latitude_Aim;
        }

        public Integer getLongitude_Aim() {
            return longitude_Aim;
        }

        public void setLongitude_Aim(Integer longitude_Aim) {
            this.longitude_Aim = longitude_Aim;
        }
    }
}
