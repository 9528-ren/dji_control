package com.fczw.aipatrol.autopilot.shudian.jijian.stage;

import com.airia.drone.core.AiriaRcButtonController;
import com.fczw.aipatrol.autopilot.AiProvider;
import com.fczw.aipatrol.autopilot.TowerType;
import com.fczw.aipatrol.autopilot.shudian.jijian.JiJianNavHandler;
import com.fczw.aipatrol.autopilot.shudian.jijian.data.JiJianNavSetting;
import com.fczw.aipatrol.data.LineTowerTaskData;
import com.fczw.aipatrol.util.ToastUtils;
import com.tencent.mars.xlog.Log;

import java.util.ArrayList;
import java.util.List;

import cn.maicro.type.MaicroVoice;
import cn.maicro.util.Result;

/**
 * 转角塔线路角度计算阶段
 */
public class JiJianTowerWireDirectionAngleFixStage extends JiJianBaseNavStage {

    private boolean isTowerCornerOK = false;
    private LineTowerTaskData currentLineTowerTaskData;
    private TowerType towerType;
    private boolean forwardDirectionFixed = false,
            backwardDirectionFixed = false;
    private double forwardShotDistance = 25, backwardShotDistance = 25;
    private double leftShotDistance = 15, rightShotDistance = 15;

    public JiJianTowerWireDirectionAngleFixStage(int[] needed_labels, JiJianNavSetting jiJianNavSetting,
                                                 LineTowerTaskData lineTowerTaskData) {
        super(needed_labels, jiJianNavSetting);
        currentLineTowerTaskData = lineTowerTaskData;
        this.towerType = jiJianNavSetting.getTowerType();
        this.yawAngleW = jiJianNavSetting.getYawAngleW();
        this.pitchAngleW = jiJianNavSetting.getPitchAngleW();
        this.forwardShotDistance = jiJianNavSetting.getForwardAndBackwardTowerPartShootSetting().horizontalDistanceToTowerCenter;
        this.backwardShotDistance = jiJianNavSetting.getForwardAndBackwardTowerPartShootSetting().horizontalDistanceToTowerCenter;
        this.leftShotDistance = jiJianNavSetting.getLeftAndRightTowerPartShootSetting().horizontalDistanceToTowerCenter;
        this.rightShotDistance = jiJianNavSetting.getLeftAndRightTowerPartShootSetting().horizontalDistanceToTowerCenter;
    }

    @Override
    public void makeAiDetectReady() throws InterruptedException {
        JiJianNavHandler.getInstance().callForAttention(MaicroVoice.find_the_safe_shot_location_jijian);
        if (towerType == TowerType.nai_zhang_jiao_gang_ta) {
            AiProvider.getINSTANCE().makeReadyTargetDetectModel(AiProvider.ModelType.Shu_Dian_AI_Rectify, true);
            if (isThreadInterrupt()) {
                throw new InterruptedException("被中断");
            }
            if (!AiProvider.getINSTANCE().isInited()) {
                onError(AiProvider.ModelType.Shu_Dian_AI_Rectify + "初始化失败");
            }
            AiriaRcButtonController.gimbalDown();
            sleep(1000, stagePrefix + " 云台down");
        }

    }

    @Override
    public boolean needArrow() {
        return true;
    }

    @Override
    public void enter() throws InterruptedException {
        super.enter();
        if (towerType == TowerType.zhi_xian_jiao_gang_ta) {
            fixTowerSideLocationAndHeadAndDone();
        }
    }

    /**
     * 筛选角度相近的识别结果
     *
     * @param a1
     * @param offset
     * @param results
     * @return
     */
    private int getCloseAngleCount(double a1, double offset, List<Result> results) {
        if (results == null || results.isEmpty()) {
            return 0;
        }
        int count = 0;
        for (int i = 0; i < results.size(); i++) {
            Result result = results.get(i);
            if (result.iskeyPoint) {
                Log.i(TAG, stagePrefix + " 目标角度" + a1 + ",角度差" + Math.abs(a1 - result.slopeDegree) + "，容忍值" + offset);
                try {
                    if (Math.abs(a1 - result.slopeDegree) < offset) {
                        count++;
                    }
                } catch (Exception e) {
                    Log.printErrStackTrace(TAG, e, "相近角度计算");
                }
            }
        }
        Log.i(TAG, stagePrefix + " 目标角度" + a1 + ",相近角度个数" + count);
        return count;
    }


    @Override
    public void update(List<Result> results, int width, int height, long detectCostTime) throws InterruptedException {
        if (isThreadInterrupt()) {
            throw new InterruptedException("被中断");
        }
        if (!isTowerCornerOK) {
            stagePrefix = "计算转角阶段";
            jiJianNavSetting.setDetectFlag(6);
            hover();
            if (results == null || results.isEmpty()) {
                Log.i(TAG, stagePrefix + " 未识别到 ");
            } else {
                ArrayList<Result> insulatorsTopResult = new ArrayList<>();
                ArrayList<Result> insulatorsBottomResult = new ArrayList<>();
                ArrayList<Result> insulatorsValidResult = new ArrayList<>();
                Result towerTopResult = null;
                /**
                 * 筛选有效结果：
                 * 1. 绝缘子的位置不能在塔顶框的横向往外延伸50，竖向往外延伸80的框以外
                 * 2. 上侧绝缘子的centerY要比塔顶关键点框的上方或塔顶框的上1/4，下侧同理
                 */
                for (Result result : results) {
                    if (result.label == 11) {
                        towerTopResult = result;
                    }
                }
                if (towerTopResult != null) {
                    currentLineTowerTaskData.setTowerTopCenterResult(towerTopResult);
                }
                for (Result result : results) {
                    if ((currentLineTowerTaskData.getTowerTopCenterResult().x1 - result.getCenterX() < 50 || result.getCenterX() - currentLineTowerTaskData.getTowerTopCenterResult().x2 < 50)
                            && (currentLineTowerTaskData.getTowerTopCenterResult().y1 - result.getCenterY() < 70 || result.getCenterY() - currentLineTowerTaskData.getTowerTopCenterResult().y2 < 70)) {
                        insulatorsValidResult.add(result);
                    }
                }
                for (Result result : insulatorsValidResult) {
                    if (result.label == 1102 && result.getSlopeDegree() != null)
                        if (currentLineTowerTaskData.getTowerTopCenterResult() != null) {
                            if (result.getCenterY() < currentLineTowerTaskData.getTowerTopCenterResult().y1 || (result.getCenterY() <
                                    ((currentLineTowerTaskData.getTowerTopCenterResult().y1 + currentLineTowerTaskData.getTowerTopCenterResult().getCenterY()) / 2))) {
                                insulatorsTopResult.add(result);
                            }
                            if (result.getCenterY() > currentLineTowerTaskData.getTowerTopCenterResult().y2 || (result.getCenterY() >
                                    ((currentLineTowerTaskData.getTowerTopCenterResult().y2 + currentLineTowerTaskData.getTowerTopCenterResult().getCenterY()) / 2))) {
                                insulatorsBottomResult.add(result);
                            }
                        }
                }
                if (insulatorsTopResult.isEmpty() && insulatorsBottomResult.isEmpty()) {
                    Log.i(TAG, stagePrefix + " 未识别到绝缘子 ");
                } else {
                    if (!forwardDirectionFixed) {
                        if (!insulatorsTopResult.isEmpty()) {
                            Log.i(TAG, stagePrefix + " 识别到上绝缘子数量 " + insulatorsTopResult.size());

                            if (!insulatorsTopResult.isEmpty()) {
                                //上侧的箭头方向统一纠正为一、二象限的正角度
                                for (Result result : insulatorsTopResult) {
                                    if (result.getSlopeDegree() < 0) {
                                        result.slopeDegree = getAntiAngle(result.slopeDegree);
                                    }
                                }
                                for (int y = 0; y < insulatorsTopResult.size(); y++) {
                                    if (getCloseAngleCount(insulatorsTopResult.get(y).slopeDegree, 4, insulatorsTopResult) < 2) {
                                        Log.d(TAG, stagePrefix + " 上绝缘子 移除孤点方向" + insulatorsTopResult.get(y));
                                        insulatorsTopResult.remove(y);
                                        y--;
                                    }
                                }
                                for (int i = 0; i < insulatorsTopResult.size(); i++) {
                                    Log.d(TAG, stagePrefix + " 上绝缘子 筛选后的上侧方向" + insulatorsTopResult.get(i));
                                }
                            }
                            if (insulatorsTopResult.isEmpty()) {
                                Log.i(TAG, stagePrefix + " 上绝缘子 平行方向参数数量过少，继续等待");
                                hover();
                            } else {
                                double total = 0;
                                for (Result result : insulatorsTopResult) {
                                    if (result.slopeDegree >= 0) {
                                        total += result.slopeDegree;
                                    }
                                }
                                double upwardAverageAngle = (total / insulatorsTopResult.size());
                                currentLineTowerTaskData.setUpwardAverageAngle(upwardAverageAngle);
                                currentLineTowerTaskData.setForwardMoveDirectionAngle(
                                        getDirectionFromSlopAngle(getFixedHead(), upwardAverageAngle));
                                currentLineTowerTaskData.setForwardTowerSideLocationAndHead(
                                        getTowerSideLocationAndHead(currentLineTowerTaskData.getForwardMoveDirectionAngle(),
                                                forwardShotDistance,
                                                getTargetPoint(
                                                        currentLineTowerTaskData.getCurrentTowerDroneLocation().latitude,
                                                        currentLineTowerTaskData.getCurrentTowerDroneLocation().longitude,
                                                        forwardShotDistance,
                                                        currentLineTowerTaskData.getForwardMoveDirectionAngle())));
                                Log.i(TAG, stagePrefix + " 计算电线前进方向坐标角度为" + upwardAverageAngle +
                                        "，对应机头角度为" + currentLineTowerTaskData.getForwardMoveDirectionAngle() +
                                        ",得到的前方位置为" + currentLineTowerTaskData.getForwardTowerSideLocationAndHead());
                                forwardDirectionFixed = true;
                            }
                        }
                    }
                    if (!backwardDirectionFixed) {
                        if (!insulatorsBottomResult.isEmpty()) {
                            Log.i(TAG, stagePrefix + " 识别到下绝缘子数量 " + insulatorsBottomResult.size());
                            if (!insulatorsBottomResult.isEmpty()) {

                                //下侧的箭头方向统一纠正为为三、四象限的负角度
                                for (Result result : insulatorsBottomResult) {
                                    Log.d(TAG, stagePrefix + result.toString());
                                    if (result.getSlopeDegree() > 0) {
                                        result.slopeDegree = getAntiAngle(result.slopeDegree);
                                    }
                                }
                                for (int y = 0; y < insulatorsBottomResult.size(); y++) {
                                    if (getCloseAngleCount(insulatorsBottomResult.get(y).slopeDegree, 4, insulatorsBottomResult) < 2) {
                                        Log.d(TAG, stagePrefix + " 下绝缘子 移除孤点方向" + insulatorsBottomResult.get(y));
                                        insulatorsBottomResult.remove(y);
                                        y--;
                                    }
                                }
                                for (int i = 0; i < insulatorsBottomResult.size(); i++) {
                                    Log.d(TAG, stagePrefix + " 下绝缘子 筛选后的下侧方向" + insulatorsBottomResult.get(i));
                                }
                            }
                            if (insulatorsBottomResult.isEmpty()) {
                                Log.i(TAG, stagePrefix + " 下绝缘子 平行方向参数数量过少，继续等待");
                                hover();
                            } else {
                                double total = 0;
                                for (Result result : insulatorsBottomResult) {
                                    if (result.slopeDegree <= 0) {
                                        total += result.slopeDegree;
                                    }
                                }
                                double downwardAverageAngle = (total / insulatorsBottomResult.size());
                                currentLineTowerTaskData.setDownwardAverageAngle(downwardAverageAngle);
                                currentLineTowerTaskData.setBackwardMoveDirectionAngle(
                                        getDirectionFromSlopAngle(getFixedHead(),
                                                downwardAverageAngle));
                                currentLineTowerTaskData.setBackwardTowerSideLocationAndHead(
                                        getTowerSideLocationAndHead(currentLineTowerTaskData.getBackwardMoveDirectionAngle(),
                                                backwardShotDistance,
                                                getTargetPoint(
                                                        currentLineTowerTaskData.getCurrentTowerDroneLocation().latitude,
                                                        currentLineTowerTaskData.getCurrentTowerDroneLocation().longitude,
                                                        backwardShotDistance,
                                                        currentLineTowerTaskData.getBackwardMoveDirectionAngle())));
                                Log.i(TAG, stagePrefix + " 计算电线后退方向坐标角度为" + downwardAverageAngle +
                                        "，对应机头角度为" + currentLineTowerTaskData.getBackwardMoveDirectionAngle() +
                                        ",得到的后方位置为" + currentLineTowerTaskData.getBackwardTowerSideLocationAndHead());
                                backwardDirectionFixed = true;
                            }
                        }
                    }
                    isTowerCornerOK = backwardDirectionFixed && forwardDirectionFixed;
                    if (isTowerCornerOK) {
                        fixTowerSideLocationAndHeadAndDone();
                    }
                }
            }
        }
    }

    /**
     * 处理塔四侧的拍摄点位和角度：以飞机的机头为正方向，上（前）下（后）左右；
     */
    private void fixTowerSideLocationAndHeadAndDone() throws InterruptedException {
        if (currentLineTowerTaskData.getForwardTowerSideLocationAndHead() == null) {
            currentLineTowerTaskData.setForwardMoveDirectionAngle(
                    getDirectionFromSlopAngle(currentLineTowerTaskData.getCurrentTowerDroneLocation().aircraftYaw, 90));
            currentLineTowerTaskData.setForwardTowerSideLocationAndHead(
                    getTowerSideLocationAndHead(currentLineTowerTaskData.getForwardMoveDirectionAngle(),
                            forwardShotDistance,
                            getTargetPoint(
                                    currentLineTowerTaskData.getCurrentTowerDroneLocation().latitude,
                                    currentLineTowerTaskData.getCurrentTowerDroneLocation().longitude,
                                    forwardShotDistance,
                                    currentLineTowerTaskData.getForwardMoveDirectionAngle())));
        }
        Log.i(TAG, stagePrefix + " 飞机前侧点位：" + currentLineTowerTaskData.getForwardTowerSideLocationAndHead());

        if (currentLineTowerTaskData.getBackwardTowerSideLocationAndHead() == null) {
            currentLineTowerTaskData.setBackwardMoveDirectionAngle(
                    getDirectionFromSlopAngle(currentLineTowerTaskData.getCurrentTowerDroneLocation().aircraftYaw, -90));
            currentLineTowerTaskData.setBackwardTowerSideLocationAndHead(
                    getTowerSideLocationAndHead(currentLineTowerTaskData.getBackwardMoveDirectionAngle(),
                            backwardShotDistance,
                            getTargetPoint(
                                    currentLineTowerTaskData.getCurrentTowerDroneLocation().latitude,
                                    currentLineTowerTaskData.getCurrentTowerDroneLocation().longitude,
                                    backwardShotDistance,
                                    currentLineTowerTaskData.getBackwardMoveDirectionAngle())));
        }
        Log.i(TAG, stagePrefix + " 飞机后侧点位：" + currentLineTowerTaskData.getBackwardTowerSideLocationAndHead());

        if (currentLineTowerTaskData.getLeftTowerSideLocationAndHead() == null) {
            double leftDirectionAngle = getDirectionFromSlopAngle(currentLineTowerTaskData.getCurrentTowerDroneLocation().aircraftYaw, 180);
            currentLineTowerTaskData.setLeftTowerSideLocationAndHead(
                    getTowerSideLocationAndHead(leftDirectionAngle,
                            leftShotDistance,
                            getTargetPoint(
                                    currentLineTowerTaskData.getCurrentTowerDroneLocation().latitude,
                                    currentLineTowerTaskData.getCurrentTowerDroneLocation().longitude,
                                    leftShotDistance,
                                    leftDirectionAngle)));
        }
        Log.i(TAG, stagePrefix + " 飞机左侧点位：" + currentLineTowerTaskData.getLeftTowerSideLocationAndHead());

        if (currentLineTowerTaskData.getRightTowerSideLocationAndHead() == null) {
            double rightDirectionAngle = getDirectionFromSlopAngle(currentLineTowerTaskData.getCurrentTowerDroneLocation().aircraftYaw, 0);
            currentLineTowerTaskData.setRightTowerSideLocationAndHead(
                    getTowerSideLocationAndHead(rightDirectionAngle,
                            rightShotDistance,
                            getTargetPoint(
                                    currentLineTowerTaskData.getCurrentTowerDroneLocation().latitude,
                                    currentLineTowerTaskData.getCurrentTowerDroneLocation().longitude,
                                    rightShotDistance,
                                    rightDirectionAngle)));
        }
        Log.i(TAG, stagePrefix + " 飞机右侧点位：" + currentLineTowerTaskData.getRightTowerSideLocationAndHead());
        ToastUtils.setResultToToast("四面拍照方向和安全点位计算完毕！");
        done();
    }

    @Override
    public void checkParams() {

    }

    @Override
    public String stageDescription() {
        return "导线方向计算阶段";
    }


}
