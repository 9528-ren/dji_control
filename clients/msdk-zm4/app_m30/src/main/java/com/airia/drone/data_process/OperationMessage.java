package com.airia.drone.data_process;

import androidx.annotation.NonNull;

import com.airia.drone.core.AiriaCamera;
import com.airia.drone.data.AiriaDroneStatus;
import com.airia.drone.data.AiriaRcStickMoveData;

import java.io.Serializable;

import dji.sdk.keyvalue.value.camera.CameraVideoStreamSourceType;

//记录一些信息
public class OperationMessage implements Serializable {
    /**
     * 摇杆从左到右是-660到660，从下到上是-660到660  视角 焦距 机头yaw
     *
     * 算法坐标 宽高
     */
    public float leftH, leftV, rightH, rightV;
    //云台
    public double gimbalPitch;
    public double gimbalYaw;
    public double gimbalYawRelative;
    //飞机
    public double drone_yaw,zoom;
    public CameraVideoStreamSourceType sourceType;

    public void initData() {
        leftH = AiriaRcStickMoveData.getInstance().getLeftH();
        leftV = AiriaRcStickMoveData.getInstance().getLeftV();
        rightH = AiriaRcStickMoveData.getInstance().getRightH();
        rightV = AiriaRcStickMoveData.getInstance().getRightV();

        gimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;
        gimbalYaw = AiriaDroneStatus.getDroneStatus().gimbalYaw;
        gimbalYawRelative = AiriaDroneStatus.getDroneStatus().gimbalYawRelative;
        drone_yaw = AiriaDroneStatus.getCopyDroneStatus().aircraftYaw;
        zoom = AiriaCamera.Companion.getZoomRatio();
        sourceType = AiriaDroneStatus.getCopyDroneStatus().cameraVideoStreamSourceType;
    }

    @NonNull
    @Override
    public String toString() {
        return leftH+","+leftV+","+rightH+","+rightV+","+gimbalPitch+","+gimbalYaw+","+gimbalYawRelative+","+drone_yaw+","+zoom+","+sourceType.value();
    }
}
