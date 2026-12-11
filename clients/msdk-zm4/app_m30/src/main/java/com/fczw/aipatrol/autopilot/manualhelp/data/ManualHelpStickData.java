package com.fczw.aipatrol.autopilot.manualhelp.data;


import com.airia.drone.core.AiriaFlightController;
import com.airia.drone.data.AiriaRcStickMoveData;

/**
 * 【本类返回摇杆值】
 * <p>
 * 本类是遥控摇杆的拨动范围转化的控制数据封装
 * 用于在导航过程中，人工操作遥控摇杆来辅助AI导航
 * 请注意严格安全处理
 */
public class ManualHelpStickData {

    private static ManualHelpStickData instance = new ManualHelpStickData();

    //水平限速0.4,最大速度6m/s
    //垂直不限速，最大速度4.2m/s （纯摇杆控制最大速度是6.0 m/s）
    private static final double SpeedLevel = 0.4;

    //机头转速限制
    private static double MAX_FLY_YAW_SPEED_P = 1.0 / 20.0;


    private static void updateLatestManualHelpStickMoveData() {
        switch (AiriaRcStickMoveData.getInstance().getRcControlMode()) {
            case JP:
                instance.frontData = AiriaRcStickMoveData.getInstance().getLeftV() * SpeedLevel;
                // 转机头最大角速度：660/20*kp
                instance.headCLockWiseData = AiriaRcStickMoveData.getInstance().getLeftH() * MAX_FLY_YAW_SPEED_P;
                instance.upData = AiriaRcStickMoveData.getInstance().getRightV();
                instance.rightData = AiriaRcStickMoveData.getInstance().getRightH() * SpeedLevel;
                break;
            case USA:
                instance.upData = AiriaRcStickMoveData.getInstance().getLeftV();
                instance.headCLockWiseData = AiriaRcStickMoveData.getInstance().getLeftH() * MAX_FLY_YAW_SPEED_P;
                instance.frontData = AiriaRcStickMoveData.getInstance().getRightV() * SpeedLevel;
                instance.rightData = AiriaRcStickMoveData.getInstance().getRightH() * SpeedLevel;
                break;
            case CH:
                instance.frontData = AiriaRcStickMoveData.getInstance().getLeftV() * SpeedLevel;
                instance.rightData = AiriaRcStickMoveData.getInstance().getLeftH() * SpeedLevel;
                instance.upData = AiriaRcStickMoveData.getInstance().getRightV();
                instance.headCLockWiseData = AiriaRcStickMoveData.getInstance().getRightH() * MAX_FLY_YAW_SPEED_P;
                break;
        }
    }

    //御三测试
    //左摇杆垂直方向范围[330,-330]  上到下
    //左摇杆水平方向范围[-336,336]  左到右
    //右摇杆垂直方向范围[308,-308]  上到下
    //右摇杆水平方向范围[-308,308]   左到右

    public static ManualHelpStickData getValidManualHelpStickMoveData() {
        updateLatestManualHelpStickMoveData();
        //摇杆监听再发送虚拟摇杆反应较慢,通过限速和提高悬停阀值优化体验
        if (Math.abs(instance.headCLockWiseData) > 3
                || Math.abs(instance.upData) > 50
                || Math.abs(instance.rightData) > 50
                || Math.abs(instance.frontData) > 50) {
            return instance;
        } else {
            return null;
        }
    }

    public static void updateVirtualStick() {
        ManualHelpStickData manualHelpStickData =
                ManualHelpStickData.getValidManualHelpStickMoveData();
        if (manualHelpStickData != null) {
            AiriaFlightController.INSTANCE.setRightPosition(
                    (int) manualHelpStickData.getRightData(),
                    (int) manualHelpStickData.getFrontData()
            );
            AiriaFlightController.INSTANCE.setLeftPosition(
                    (int) manualHelpStickData.getHeadCLockWiseData(),
                    (int) manualHelpStickData.getUpData()
            );
        } else {
            AiriaFlightController.hover();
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
        return "ManualHelpStickData{" +
                "upData=" + upData +
                ", headCLockWiseData=" + headCLockWiseData +
                ", frontData=" + frontData +
                ", rightData=" + rightData +
                '}';
    }
}
