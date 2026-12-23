package com.fczw.aipatrol.autopilot.shudian.jijian.stage;

import com.airia.drone.core.AiriaFlightController;
import com.airia.drone.data.AiriaDroneStatus;
import com.fczw.aipatrol.autopilot.shudian.jijian.JiJianNavHandler;
import com.fczw.aipatrol.autopilot.shudian.jijian.data.JiJianNavSetting;

import java.util.List;

import cn.maicro.type.MaicroVoice;
import cn.maicro.util.Result;

/**
 * 第一步：起飞阶段控制类
 */
public class JiJianTakeoffStage extends JiJianBaseNavStage {

    private double safeRelativeAlt;

    public JiJianTakeoffStage(int[] needed_labels, JiJianNavSetting jiJianNavSetting) {
        super(needed_labels, jiJianNavSetting);
        this.safeRelativeAlt = jiJianNavSetting.getSafeRelativeAlt();
    }


    @Override
    public void update(List<Result> detectResults, int width, int height, long detectCostTime) {

    }

    @Override
    public void enter() throws InterruptedException {
        super.enter();
        double currentPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;
        moveUpByVelocity(safeRelativeAlt - AiriaDroneStatus.getDroneStatus().relativeAlt,
                1, Math.round(safeRelativeAlt * 1.5) * 1_000L + System.currentTimeMillis());
        rotateGimbalPitch((float) currentPitch, 1000);
        done();
    }

    @Override
    public void makeAiDetectReady() throws InterruptedException {
        if (!AiriaDroneStatus.getDroneStatus().onFlying) {
            JiJianNavHandler.getInstance().callForAttention(MaicroVoice.notify_start_take_off_to_safe_alt);
            sleep(2000, stagePrefix + " 起飞前等待");
            String takeoffError = AiriaFlightController.takeoff();
            if (takeoffError != null) {
                onError("起飞失败，" + takeoffError);
                return;
            }
        } else {
            JiJianNavHandler.getInstance().callForAttention(MaicroVoice.notify_fly_to_safe_alt);
            sleep(1000, stagePrefix + " 飞行中等待");
        }
    }

    @Override
    public void checkParams() {
        if (safeRelativeAlt < 10) {
            onError("起飞高度太低");
        }
    }

    @Override
    public String stageDescription() {
        return !AiriaDroneStatus.getDroneStatus().onFlying ? "起飞阶段" : "安全高度调整阶段";
    }

}
