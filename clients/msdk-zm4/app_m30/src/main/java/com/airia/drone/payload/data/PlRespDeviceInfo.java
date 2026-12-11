package com.airia.drone.payload.data;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class PlRespDeviceInfo {
    /* {"sn": 4002,                      // 设备sn码
    "total":12,                      // 设备总存储空间,单位：M
    "residue"5                      // 设备剩余存储空间,单位：M
    "device": 2025.6.4,                      // 设备版本
    "algorithm":2025.5.2,                    // 算法版本
    "time": 1761548451106,                    // 设备时间
    "sensor: [1,1,1,1,1,1]             //传感器话题  雷达话题，imu话题，图像话题，gps话题，大疆imu话题，rtk话题    0 - 正常  1 - 异常
    } */
    private String sn;
    private Integer total;
    private Integer residue;
    private String version;
    private String algorithm;
    private Long time;
    private int[] sensor;

    public static final String SENSOR_RADAR = "radar";
    public static final String SENSOR_IMU = "imu";
    public static final String SENSOR_IMAGE = "image";
    public static final String SENSOR_GPS = "gps";
    public static final String SENSOR_DJI_IMU = "dji_imu";
    public static final String SENSOR_RTK = "rtk";

    private static final Map<Integer, String> SENSOR_INDEX_MAP = new HashMap<>();

    static {
        SENSOR_INDEX_MAP.put(0, SENSOR_RADAR);
        SENSOR_INDEX_MAP.put(1, SENSOR_IMU);
        SENSOR_INDEX_MAP.put(2, SENSOR_IMAGE);
        SENSOR_INDEX_MAP.put(3, SENSOR_GPS);
        SENSOR_INDEX_MAP.put(4, SENSOR_DJI_IMU);
        SENSOR_INDEX_MAP.put(5, SENSOR_RTK);
    }

    public PlRespDeviceInfo() {
    }

    public boolean empty() {
        return sn == null;
    }

    public void update(PlRespDeviceInfo plRespDeviceInfo) {
        if (plRespDeviceInfo != null) {
            this.sn = plRespDeviceInfo.sn;
            this.total = plRespDeviceInfo.total;
            this.residue = plRespDeviceInfo.residue;
            this.version = plRespDeviceInfo.version;
            this.algorithm = plRespDeviceInfo.algorithm;
            this.time = plRespDeviceInfo.time;
            this.sensor = plRespDeviceInfo.sensor != null ? plRespDeviceInfo.sensor.clone() : null;
        } else {
            this.sn = null;
            this.total = null;
            this.residue = null;
            this.version = null;
            this.algorithm = null;
            this.time = null;
            this.sensor = null;
        }
    }

    public Long getTime() {
        return time;
    }

    public void setTime(Long time) {
        this.time = time;
    }

    public String getSn() {
        return sn;
    }

    public void setSn(String sn) {
        this.sn = sn;
    }

    public Integer getTotal() {
        return total;
    }

    public void setTotal(Integer total) {
        this.total = total;
    }

    public Integer getResidue() {
        return residue;
    }

    public void setResidue(Integer residue) {
        this.residue = residue;
    }

    public String getVersion() {
        return version;
    }

    public void setVersion(String version) {
        this.version = version;
    }

    public String getAlgorithm() {
        return algorithm;
    }

    public void setAlgorithm(String algorithm) {
        this.algorithm = algorithm;
    }

    public int[] getSensor() {
        return sensor;
    }

    public void setSensor(int[] sensor) {
        this.sensor = sensor != null ? sensor.clone() : null;
    }

    public Map<String, Boolean> parseSensorStatus() {
        Map<String, Boolean> statusMap = new HashMap<>();

        if (sensor == null || sensor.length == 0) {
            return statusMap;
        }

        for (int i = 0; i < sensor.length && i < 6; i++) {
            String sensorName = SENSOR_INDEX_MAP.get(i);
            if (sensorName != null) {
                statusMap.put(sensorName, sensor[i] == 1);
            }
        }

        return statusMap;
    }

    public List<String> getAbnormalSensors() {
        List<String> abnormalList = new ArrayList<>();
        Map<String, Boolean> statusMap = parseSensorStatus();

        for (Map.Entry<String, Boolean> entry : statusMap.entrySet()) {
            if (entry.getValue()) {
                abnormalList.add(entry.getKey());
            }
        }

        return abnormalList;
    }

    @Override
    public String toString() {
        return "PlRespDeviceInfo{" +
                "sn='" + sn + '\'' +
                ", total=" + total +
                ", residue=" + residue +
                ", version='" + version + '\'' +
                ", algorithm='" + algorithm + '\'' +
                ", time=" + time +
                ", sensor='" + Arrays.toString(sensor) + '\'' +
                '}';
    }
}
