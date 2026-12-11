package com.fczw.aipatrol.autopilot.peiwang.stage;

import com.airia.drone.core.AiriaFlightController;
import com.airia.drone.data.AiriaDroneStatus;
import com.fczw.aipatrol.autopilot.AiProvider;
import com.fczw.aipatrol.autopilot.peiwang.PeiWangNavHandler;
import com.fczw.aipatrol.autopilot.peiwang.data.PeiWangNavSetting;
import com.tencent.mars.xlog.Log;

import java.util.List;

import cn.maicro.type.MaicroVoice;
import cn.maicro.util.Result;

/**
 * 目标：
 * 1.未起飞的情况下，控制飞机起飞
 * 2.控制飞机飞往设定的安全高度
 */
public class PeiWangTakeoffStage extends BaseNavStage {

    private double safeRelativeAlt;

    public PeiWangTakeoffStage(int[] needed_labels, PeiWangNavSetting peiWangNavSetting) {
        super(needed_labels, peiWangNavSetting);
        this.safeRelativeAlt = peiWangNavSetting.getCurrentSafeRelativeAlt();
    }


    @Override
    public void update(List<Result> detectResults, int width, int height, long detectCostTime) {

    }

    @Override
    public void enter() throws InterruptedException {
        super.enter();
        PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged(getCurrentStagePrefix());
        // 如果下一级塔靠近当前塔，则无需上升到安全高度
        if (!peiWangNavHandler.isNextTowerNear()) {
            double currentRelativeAlt = AiriaDroneStatus.getDroneStatus().relativeAlt;
            Log.i(TAG, getCurrentStagePrefix() + "currentRelativeAlt：" + currentRelativeAlt + ";safeRelativeAlt:" + safeRelativeAlt);
            if (firstTower() && currentRelativeAlt < 0 && safeRelativeAlt > currentRelativeAlt && AiriaDroneStatus.getDroneStatus().onFlying) {
                Log.i(TAG, getCurrentStagePrefix() + "当前为飞行状态且相对高度为负数，并且是首塔说明场景为从山上往下飞，无需调整当前高度");
                checkSpeedControl();
            } else if (safeRelativeAlt < currentRelativeAlt) {
                Log.i(TAG, getCurrentStagePrefix() + "当前高度比安全高度高，无需调整");
                checkSpeedControl();
            } else {
                /*double diffHeight = Math.max(Math.round(safeRelativeAlt - AiriaDroneStatus.getDroneStatus().relativeAlt), 10);
                moveUpByVelocity(safeRelativeAlt - AiriaDroneStatus.getDroneStatus().relativeAlt,
                        1, Math.round(diffHeight * 1.5) * 1_000L + System.currentTimeMillis());*/
            }
        }
        AiProvider.isSpeedControlWorked = true;
        done();
    }

    @Override
    public void makeAiDetectReady() throws InterruptedException {
        if (!AiriaDroneStatus.getDroneStatus().onFlying) {
            PeiWangNavHandler.getInstance().callForAttention(MaicroVoice.notify_start_take_off_to_safe_alt);
            //Thread.sleep(2000);
            String takeoffError = AiriaFlightController.takeoff();
            if (takeoffError != null) {
                onError("起飞失败，" + takeoffError);
            }
        } else {
            if (Math.abs(safeRelativeAlt - AiriaDroneStatus.getDroneStatus().relativeAlt) >= 2) {
                //PeiWangNavHandler.getInstance().callForAttention(MaicroVoice.notify_fly_to_safe_alt);
                //Thread.sleep(1000);
            }
        }
    }

    @Override
    public void checkParams() {
        if (!AiriaDroneStatus.getDroneStatus().onFlying && safeRelativeAlt - AiriaDroneStatus.getDroneStatus().relativeAlt < 3) {
            onError("地面起飞高度太低,至少3米以上");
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
