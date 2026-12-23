package com.fczw.aipatrol.autopilot.peiwang.data;

import dji.sdk.keyvalue.value.camera.CameraVideoStreamSourceType;

/**
 * @ClassName DronePosture
 * @Description 飞机姿态
 * @Date 2024/4/28 18:42
 */
public class DronePosture {
    public double aircraftYaw;
    public double gimbalPitch;
    public CameraVideoStreamSourceType streamSourceType;
    //变焦倍数
    public double zoomRation;

}
