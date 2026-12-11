package com.fczw.aipatrol.autopilot.manualhelp.data;


import com.airia.drone.core.AiriaFlightController;
import com.airia.drone.data.AiriaRcStickMoveData;

/**
 * 【本类返回速度值】
 *
 * 本类是遥控摇杆的拨动范围转化的控制数据封装
 * 用于在导航过程中，人工操作遥控摇杆来辅助AI导航
 * 请注意严格安全处理
 */
public class ManualHelpStickMoveData {

    private static ManualHelpStickMoveData instance = new ManualHelpStickMoveData();

    //拨杆辅助位移的最大水平速度系数，速度控制系数0.7的情况下，最大6米/秒
    private static double MAX_FLY_HORIZONTAL_SPEED_P = 6.0 * 1.4 / 660;

    //拨杆辅助位移的最大竖直速度系数 速度控制系数0.7的情况下，最大3米/秒
    private static double MAX_FLY_VERTICAL_SPEED_P = 3.0 * 1.4 / 660;

        private static double MAX_FLY_YAW_SPEED_P = 1/ 20;


//    //拨杆辅助位移的最大水平速度系数，最大16米/秒
//    private static double MAX_FLY_HORIZONTAL_SPEED_P = 16.0/ 308;
//
//    //拨杆辅助位移的最大竖直速度系数 速度控制系数0.7的情况下，最大3米/秒
//    private static double MAX_FLY_VERTICAL_SPEED_P = 4.1 / 330;
//    private static double MAX_FLY_YAW_SPEED_P = 100.0 / 336;


    private static void updateLatestManualHelpStickMoveData() {
        switch (AiriaRcStickMoveData.getInstance().getRcControlMode()) {
            case JP:
                instance.frontData = AiriaRcStickMoveData.getInstance().getLeftV() * MAX_FLY_HORIZONTAL_SPEED_P;
                // 转机头最大角速度：660/20*kp
                instance.headCLockWiseData = AiriaRcStickMoveData.getInstance().getLeftH() *MAX_FLY_YAW_SPEED_P;
                instance.upData = AiriaRcStickMoveData.getInstance().getRightV() * MAX_FLY_VERTICAL_SPEED_P;
                instance.rightData = AiriaRcStickMoveData.getInstance().getRightH() * MAX_FLY_HORIZONTAL_SPEED_P;
                break;
            case USA:
                instance.upData = AiriaRcStickMoveData.getInstance().getLeftV() * MAX_FLY_VERTICAL_SPEED_P;
                instance.headCLockWiseData = AiriaRcStickMoveData.getInstance().getLeftH() *MAX_FLY_YAW_SPEED_P;
                instance.frontData = AiriaRcStickMoveData.getInstance().getRightV() * MAX_FLY_HORIZONTAL_SPEED_P;
                instance.rightData = AiriaRcStickMoveData.getInstance().getRightH() * MAX_FLY_HORIZONTAL_SPEED_P;
                break;
            case CH:
                instance.frontData = AiriaRcStickMoveData.getInstance().getLeftV() * MAX_FLY_HORIZONTAL_SPEED_P;
                instance.rightData = AiriaRcStickMoveData.getInstance().getLeftH() * MAX_FLY_HORIZONTAL_SPEED_P;
                instance.upData = AiriaRcStickMoveData.getInstance().getRightV() * MAX_FLY_VERTICAL_SPEED_P;
                instance.headCLockWiseData = AiriaRcStickMoveData.getInstance().getRightH() *MAX_FLY_YAW_SPEED_P;
                break;

        }
    }

    public static ManualHelpStickMoveData getValidManualHelpStickMoveData() {
        updateLatestManualHelpStickMoveData();
        if (Math.abs(instance.headCLockWiseData) > 3
                || Math.abs(instance.upData) > 1
                || Math.abs(instance.rightData) > 1
                || Math.abs(instance.frontData) > 1) {
            return instance;
        } else {
            return null;
        }
    }



    /**
     * 竖向
     * 对应美国手的左摇杆的上、下
     * 对应日本手的右摇杆的上、下
     */
    private double upData;

    /**
     * 机头转向
     * 对应美国手的左摇杆的右、左
     * 对应日本手的右摇杆的右、左
     */
    private double headCLockWiseData;

    /**
     * 前向
     * 对应美国手的右摇杆的上、下
     * 对应日本手的左摇杆的上、下
     */
    private double frontData;

    /**
     * 右向
     * 对应美国手的右摇杆的右、左
     * 对应日本手的左摇杆的右、左
     */
    private double rightData;

    public double getUpData() {
        return upData;
    }

    public double getHeadCLockWiseData() {
        return headCLockWiseData;
    }

    public double getFrontData() {
        return frontData;
    }

    public double getRightData() {
        return rightData;
    }

    @Override
    public String toString() {
        return "ManualHelpStickMoveData{" +
                "upData=" + upData +
                ", headCLockWiseData=" + headCLockWiseData +
                ", frontData=" + frontData +
                ", rightData=" + rightData +
                '}';
    }
}
