package com.fczw.aipatrol.autopilot.shudian.kuaixun.stage;

import com.airia.drone.core.AiriaFlightController;
import com.airia.drone.data.AiriaDroneStatus;
import com.fczw.aipatrol.autopilot.AiProvider;
import com.fczw.aipatrol.autopilot.shudian.kuaixun.KuaiXunNavHandler;
import com.fczw.aipatrol.autopilot.shudian.kuaixun.data.KuaiXunNavSetting;

import java.util.List;

import cn.maicro.type.MaicroVoice;
import cn.maicro.util.Result;

/**
 * 第一步：起飞阶段控制类
 */
public class KuaiXunTakeoffStage extends KuaiXunBaseNavStage {

    private double safeRelativeAlt;

    public KuaiXunTakeoffStage(int[] needed_labels, KuaiXunNavSetting kuaiXunNavSetting) {
        super(needed_labels, kuaiXunNavSetting);
        this.safeRelativeAlt = kuaiXunNavSetting.getTakeoffSafeRelativeAlt();
    }


    @Override
    public void update(List<Result> detectResults, int width, int height, long detectCostTime) throws InterruptedException {
        double currentPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;
        moveUpByVelocity(safeRelativeAlt - AiriaDroneStatus.getDroneStatus().relativeAlt,
                1, Math.round(Math.abs(safeRelativeAlt) * 1.5) * 1_000L + System.currentTimeMillis());
        rotateGimbalPitch((float) currentPitch);
        AiProvider.isSpeedControlWorked = true;
        done();
    }

    @Override
    public void enter() throws InterruptedException {
        super.enter();
        KuaiXunNavHandler.getInstance().autoPilotUxNotifyStageChanged(getCurrentStagePrefix());
    }

    @Override
    public void makeAiDetectReady() throws InterruptedException {
        if (!AiriaDroneStatus.getDroneStatus().onFlying) {
            KuaiXunNavHandler.getInstance().callForAttention(MaicroVoice.notify_start_take_off_to_safe_alt);
            sleep(2000, stagePrefix + " 起飞前等待");
            String takeoffError = AiriaFlightController.takeoff();
            if (takeoffError != null) {
                onError("起飞失败，" + takeoffError);
            }
        } else {
            KuaiXunNavHandler.getInstance().callForAttention(MaicroVoice.notify_fly_to_safe_alt);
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

    @Override
    public void manualTouchStart() {

    }

}
