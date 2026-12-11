package com.fczw.aipatrol.autopilot.shudian.jijian.data;

/**
 * 拍塔部位时的飞机相对高度和云台俯仰角
 *
 * @author AimeeWang
 */
public class JiJianTowerPartShootSetting {

    /**
     * 拍照前的相对高度
     */
    public double shootRelativeAlt;

    //拍照前的云台俯仰角
    public float shootGimbalPitch;

    public JiJianTowerPartShootSetting(double shootRelativeAlt, float shootGimbalPitch) {
        this.shootRelativeAlt = shootRelativeAlt;
        this.shootGimbalPitch = shootGimbalPitch;
    }

    public double getShootRelativeAlt() {
        return shootRelativeAlt;
    }

    public void setShootRelativeAlt(double shootRelativeAlt) {
        this.shootRelativeAlt = shootRelativeAlt;
    }

    public float getShootGimbalPitch() {
        return shootGimbalPitch;
    }

    public void setShootGimbalPitch(float shootGimbalPitch) {
        this.shootGimbalPitch = shootGimbalPitch;
    }

    @Override
    public String toString() {
        return "TowerPartShootSetting{" +
                "shootRelativeAlt=" + shootRelativeAlt +
                ", shootGimbalPitch=" + shootGimbalPitch +
                '}';
    }
}
