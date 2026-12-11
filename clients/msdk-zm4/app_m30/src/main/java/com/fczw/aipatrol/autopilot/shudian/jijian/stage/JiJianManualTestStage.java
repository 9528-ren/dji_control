package com.fczw.aipatrol.autopilot.shudian.jijian.stage;

import com.airia.drone.core.AiriaCamera;
import com.airia.drone.core.AiriaFlightController;
import com.airia.drone.core.AiriaGridLinePhotoController;
import com.airia.drone.core.AiriaRcButtonController;
import com.airia.drone.data.AiriaDroneStatus;
import com.fczw.aipatrol.autopilot.AiProvider;
import com.fczw.aipatrol.autopilot.shudian.jijian.data.JiJianKeyPointData;
import com.fczw.aipatrol.autopilot.shudian.jijian.data.JiJianNavSetting;
import com.fczw.aipatrol.autopilot.shudian.jijian.data.JiJianTowerSideLocationAndHead;
import com.fczw.aipatrol.data.LineTowerTaskData;
import com.fczw.aipatrol.util.GsonUtil;
import com.fczw.aipatrol.util.ToastUtils;
import com.tencent.mars.xlog.Log;

import java.util.ArrayList;
import java.util.List;

import cn.maicro.type.MaicroVoice;
import cn.maicro.util.Result;
import dji.sdk.keyvalue.value.camera.CameraFocusMode;
import dji.sdk.keyvalue.value.camera.CameraVideoStreamSourceType;
import dji.v5.ux.cameracore.widget.fpvinteraction.ManualHelpType;

public class JiJianManualTestStage extends JiJianBaseNavStage {

    private double keypointRatios;
    private boolean isKeyShotChecked = false;
    private long keyShotCheckStartTime = 0;
    private boolean isTestKeyShot = true;
    private boolean isTestKeyShotDetect = true;
    private boolean isTestPhotoSettings = false;
    private JiJianTowerSideLocationAndHead towerSideLocationAndHead;
    private double safeAlt;
    private boolean isTowerPanoramaGimbalPitchSet = false;
    private long testPhotoSettingsStartTime = 0;
    private boolean isForwardTest = false;
    private boolean isKeyPointShot = false;
    private long keyShotDetectStartTime = 0;
    private float currentGimbalPitch;
    private float currentGimbalYawRelative;
    private List<JiJianKeyPointData> mKeyPointDataList;

    public JiJianManualTestStage(int[] needed_labels, JiJianNavSetting jiJianNavSetting, LineTowerTaskData lineTowerTaskData) {
        super(needed_labels, jiJianNavSetting);
        currentLineTowerTaskData = lineTowerTaskData;
        keypointRatios = jiJianNavSetting.getForwardAndBackwardTowerPartShootSetting().keypointZoomRatios;
        safeAlt = jiJianNavSetting.getSafeRelativeAlt();
        this.yawAngleW = jiJianNavSetting.getYawAngleW();
        this.pitchAngleW = jiJianNavSetting.getPitchAngleW();

    }

    @Override
    public void makeAiDetectReady() throws InterruptedException {
        if (isTestPhotoSettings) {
            AiProvider.getINSTANCE().makeReadyTargetDetectModel(AiProvider.ModelType.Shu_Dian_AI_Rectify, true);
            if (isThreadInterrupt()) {
                throw new InterruptedException("被中断");
            }
            if (!AiProvider.getINSTANCE().isInited()) {
                onError(AiProvider.ModelType.Shu_Dian_AI_Rectify + "初始化失败");
                return;
            }
            Log.i(TAG, "起始位置信息" + AiriaDroneStatus.getDroneStatus().toString());
            AiriaCamera.setCameraVideoStreamSource(CameraVideoStreamSourceType.WIDE_CAMERA);
        }
        if (isTestKeyShotDetect) {
            AiProvider.getINSTANCE().makeReadyTargetDetectModel(AiProvider.ModelType.Shu_Dian_AI_Rectify, true);
            if (!AiProvider.getINSTANCE().isInited()) {
                onError(AiProvider.ModelType.Shu_Dian_AI_Rectify + "初始化失败");
                return;
            }
            Log.i(TAG, "起始位置信息" + AiriaDroneStatus.getDroneStatus().toString());
            AiriaCamera.setCameraVideoStreamSource(CameraVideoStreamSourceType.WIDE_CAMERA);
        }
    }

    @Override
    public void checkParams() {
        if (currentLineTowerTaskData == null) {
            onError("数据为空");
        }
    }

    @Override
    public String stageDescription() {
        return "人工辅助测试阶段";
    }

    @Override
    public ManualHelpType getManualType() {
        if (isTestPhotoSettings) {
            return ManualHelpType.NONE;
        }
        if (isTestKeyShot) {
            return isKeyShotChecked ? ManualHelpType.NONE : ManualHelpType.DragTarget;
        }
        return ManualHelpType.NONE;
    }

    @Override
    public void enter() throws InterruptedException {
        super.enter();
        if (isTestKeyShot) {
            currentGimbalPitch = (float) AiriaDroneStatus.getDroneStatus().gimbalPitch;
            currentGimbalYawRelative = (float) AiriaDroneStatus.getDroneStatus().gimbalYawRelative;
            if (isTestKeyShotDetect) {
                makeKeyShotReady();
            } else {
                AiriaCamera.setCameraVideoStreamSource(CameraVideoStreamSourceType.WIDE_CAMERA);
                makeKeyShotCheckReady();
            }
        }
        if (isTestPhotoSettings) {
            towerSideLocationAndHead = currentLineTowerTaskData.getBackwardTowerSideLocationAndHead();
            moveToTargetPointByWp(
                    towerSideLocationAndHead.getLocationCoordinate2D().getLatitude(),
                    towerSideLocationAndHead.getLocationCoordinate2D().getLongitude(),
                    safeAlt, towerSideLocationAndHead.getHead(),
                    -90, 3, safeAlt, 50_000L + System.currentTimeMillis());
            if (isThreadInterrupt()) {
                throw new InterruptedException("被中断");
            }
            testPhotoSettingsStartTime = System.currentTimeMillis();
        }
    }

    @Override
    public void update(List<Result> detectResults, int width, int height, long detectCostTime) throws InterruptedException {
        if (isThreadInterrupt()) {
            throw new InterruptedException("被中断");
        }
        if (detectCostTime >= 400) {
            AiriaFlightController.setSpeedLevel(kp * 400f / detectCostTime);
        } else {
            AiriaFlightController.setSpeedLevel(kp);
        }
        if (isTestKeyShot) {
            if (isTestKeyShotDetect) {
                takeKeyPointPhoto(detectResults, width, height);
            } else {
                waitKeyLocationFixed(width, height);
            }
        }

        if (isTestPhotoSettings) {
            testPhotoSettings(detectResults);
        }
    }

    /**
     * 关键点位补拍阶段，识别加辅助调整拍照
     *
     * @param results
     * @param width
     * @param height
     */
    private void takeKeyPointPhoto(List<Result> results, int width, int height) throws InterruptedException {
        if (isKeyPointShot) {
            return;
        }
        stagePrefix = "关键点位补拍阶段";
        if (System.currentTimeMillis() - keyShotDetectStartTime > 1500) {
            if (results == null || results.isEmpty()) {
                Log.i(TAG, stagePrefix + " 未识别出关键点位，进入下一步操作");
                mKeyPointDataList = null;
            } else {
                List<JiJianKeyPointData> keyPointDatas = new ArrayList<>();
                for (Result result : results) {
                    if (result.label == 30) {
                        if (keyPointDatas.size() < 4) {
                            keyPointDatas.add(handleKeyPointData(result, width, height));
                        }
                    }
                }
                if (keyPointDatas.isEmpty()) {
                    mKeyPointDataList = null;
                } else {
                    mKeyPointDataList = keyPointDatas;
                }
            }
            isKeyPointShot = true;
        }
        if (isKeyPointShot) {
            handleKeyPointShot(width, height);
        }
    }

    /**
     * 存储每个关键点的具体数据，云台俯仰角，偏航角和在塔全貌的占比
     *
     * @param result
     * @param width
     * @param height
     * @return
     */
    private JiJianKeyPointData handleKeyPointData(Result result, int width, int height) {
        JiJianKeyPointData keyPointData = new JiJianKeyPointData();
        double targetXToCenterX = result.getCenterX() / width - 0.5;
        double targetYToCenterY = 0.5 - result.getCenterY() / height;
        float rotatePitch = (float) (targetYToCenterY * pitchAngleW);
        float rotateYaw = (float) (targetXToCenterX * yawAngleW);
        float targetPitch = currentGimbalPitch + rotatePitch + offsetPitch_w2z;
        float targetYaw = currentGimbalYawRelative + rotateYaw + offsetYaw_w2z;
        keyPointData.setPointGimbalPitch(targetPitch);
        keyPointData.setPointGimbalYawRelative(targetYaw);
        keyPointData.setResult(result);
        Log.i(TAG, stagePrefix + " handleKeyPointData :" + keyPointData.toString());
        return keyPointData;
    }

    /**
     * 每个点位变焦纠偏并拍照
     *
     * @param width
     * @param height
     */
    private void handleKeyPointShot(int width, int height) throws InterruptedException {
        if (mKeyPointDataList == null) {
            done();
            return;
        } else {
            Log.i(TAG, stagePrefix + " 关键点位Result:" + GsonUtil.toPrettyFormat(mKeyPointDataList));
        }
        jiJianNavHandler.handleClearTrackingView();
        AiriaCamera.setShootModeSync();
        sleep(2500, stagePrefix + " 等待关键点位拍照模式到位");
        AiriaCamera.setCameraVideoStreamSource(CameraVideoStreamSourceType.ZOOM_CAMERA);
        AiriaGridLinePhotoController.setTargetRatiosZoomSource(keypointRatios);
        AiriaRcButtonController.setFocusMode(CameraFocusMode.AFC);
        sleep(500, stagePrefix + " 等待关键点位对焦到位");
        for (JiJianKeyPointData keyPointData : mKeyPointDataList) {
            Log.i(TAG, stagePrefix + " keyPointData:" + keyPointData);
            if (AiriaCamera.rotateGimbalSync(keyPointData.getPointGimbalPitch(), keyPointData.getPointGimbalYawRelative(), false) == null) {
                sleep(500, stagePrefix + " 等待关键点位角度到位");
                makeKeyShotCheckReady();
                while (!isKeyShotChecked) {
                    waitKeyLocationFixed(width, height);
                    sleep(20, stagePrefix + " 等待关键点位到位");
                }
            }
        }
        AiriaCamera.setCameraVideoStreamSource(CameraVideoStreamSourceType.WIDE_CAMERA);
        //需要旋转云台角度到对应初始位置
        AiriaCamera.rotateGimbal(currentGimbalPitch, currentGimbalYawRelative, false);
        done();
    }

    /**
     * 关键点位参数复位
     */
    private void makeKeyShotReady() throws InterruptedException {
        if (keyShotDetectStartTime == 0) {
            jiJianNavHandler.callForAttention(MaicroVoice.notify_help_touch_key_point_for_detail_shot);
        }
        isKeyPointShot = false;
        mKeyPointDataList = null;
        makeKeyShotCheckReady();
        ToastUtils.setResultToToast("连接件等关键点位补拍阶段");
        makeAiDetectReady();
        keyShotDetectStartTime = System.currentTimeMillis();
        Log.i(TAG, stagePrefix + " 准备等待关键点位识别");
    }


    /**
     * 关键点位辅助参数复位
     */
    private void makeKeyShotCheckReady() {
        if (keyShotCheckStartTime == 0 && !isTestKeyShotDetect) {
            jiJianNavHandler.callForAttention(MaicroVoice.notify_help_touch_key_point_for_detail_shot);
        }
        keyShotCheckStartTime = System.currentTimeMillis();
        manualTargetPointData = null;
        isKeyShotChecked = false;
        jiJianNavHandler.handleManualHelpTypeSet(getManualType());
        ToastUtils.setResultToToast("请协助调整关键点位位置，如无需调整可以忽略");
        Log.i(TAG, stagePrefix + " 准备等待关键点位位置纠正");
    }

    /**
     * 通过人工辅助手段选中关键点位进行补拍
     *
     * @param width
     * @param height
     */
    private void waitKeyLocationFixed(int width, int height) throws InterruptedException {
        if (isKeyShotChecked) {
            return;
        }
        if (manualTargetPointData == null || manualTargetPointData.endTime < keyShotCheckStartTime) {
            if (System.currentTimeMillis() - keyShotCheckStartTime > 5000) {
                Log.i(TAG, stagePrefix + " 超过5秒一直未操作，判定无需补拍");
                isKeyShotChecked = true;
            }
        }
        if (manualTargetPointData != null && manualTargetPointData.endTime > keyShotCheckStartTime) {
            if (System.currentTimeMillis() - manualTargetPointData.endTime > 3000) {
                Log.i(TAG, stagePrefix + " 超过3秒未继续操作，判定补拍位置到位");
                isKeyShotChecked = true;
            }
        }
        if (isKeyShotChecked) {
            Log.i(TAG, stagePrefix + " 补拍位置到位,无需再辅助");
            jiJianNavHandler.handleManualHelpTypeSet(getManualType());
            shootTargetKeyPoint();
            return;
        }

        rotateToTargetPoint(width, height);
    }

    /**
     * 启用速度模式旋转云台，角度为当前点按的坐标与中心点的差值
     *
     * @param width
     * @param height
     */
    public void rotateToTargetPoint(int width, int height) {
        if (manualTargetPointData == null) {
            return;
        } else {
            Log.i(TAG, stagePrefix + " 位置纠正data" + GsonUtil.toPrettyFormat(manualTargetPointData));
        }
        if (System.currentTimeMillis() < manualTargetPointData.endTime) {
            Float centerOffsetX = (float) (manualTargetPointData.xp - 0.5) * width;
            Float centerOffsetY = (float) (0.5 - manualTargetPointData.yp) * height;
            AiriaCamera.rotateGimbalBySpeed(centerOffsetY, centerOffsetX, false);
        } else {
            Log.i(TAG, stagePrefix + " 当前时间大于manualTargetPointData有效期");
        }
    }

    /**
     * 关键点位确认后拍照
     */
    public void shootTargetKeyPoint() throws InterruptedException {
        if (!isTestKeyShotDetect) {
            if (manualTargetPointData == null) {
                done();
                return;
            } else {
                Log.i(TAG, "等待拍关键点位data" + GsonUtil.toPrettyFormat(manualTargetPointData));
            }
            AiriaCamera.setShootModeSync();
            sleep(2000, stagePrefix + " 等待拍关键点位");
            AiriaCamera.setCameraVideoStreamSource(CameraVideoStreamSourceType.ZOOM_CAMERA);
            AiriaGridLinePhotoController.setTargetRatiosZoomSource(keypointRatios);
            AiriaRcButtonController.setFocusMode(CameraFocusMode.AFC);
        }
        if (null != AiriaCamera.shootPhotoSync()) {
            jiJianNavHandler.handleClearTrackingView();
            onError("拍照失败");
            return;
        }
        if (!isTestKeyShotDetect) {
            AiriaCamera.setCameraVideoStreamSource(CameraVideoStreamSourceType.WIDE_CAMERA);
            //需要旋转云台角度到对应初始位置
            AiriaCamera.rotateGimbal(currentGimbalPitch, currentGimbalYawRelative, false);
            makeKeyShotCheckReady();
        }
    }


    private void testPhotoSettings(List<Result> detectResults) throws InterruptedException {
        checkSpeedControl();
        stagePrefix = "测试塔距识别阶段";
        if (!isTowerPanoramaGimbalPitchSet) {
            rotateGimbalPitch(-50f, 1000);
            Log.i(TAG, stagePrefix + " 初始调整云台位置，丢弃前一帧 ");
            isTowerPanoramaGimbalPitchSet = true;
            return;
        }
        hover();
        if (System.currentTimeMillis() - testPhotoSettingsStartTime > 5000) {
            if (System.currentTimeMillis() - testPhotoSettingsStartTime > 8000) {
                if (!isForwardTest) {
                    isForwardTest = true;
                    towerSideLocationAndHead = currentLineTowerTaskData.getRightTowerSideLocationAndHead();
                    moveToTargetPointByWp(
                            towerSideLocationAndHead.getLocationCoordinate2D().getLatitude(),
                            towerSideLocationAndHead.getLocationCoordinate2D().getLongitude(),
                            safeAlt, towerSideLocationAndHead.getHead(),
                            -90, 3, safeAlt, 50_000L + System.currentTimeMillis());
                    if (isThreadInterrupt()) {
                        throw new InterruptedException("被中断");
                    }
                    testPhotoSettingsStartTime = System.currentTimeMillis();
                    isTowerPanoramaGimbalPitchSet = false;
                } else {
                    done();
                }
            } else {
                if (detectResults == null || detectResults.isEmpty()) {
                    Log.i(TAG, stagePrefix + " 未识别到");
                    ToastUtils.setResultToToast("为识别到目标，可尝试转动云台");
                }
            }

        } else {
            if (detectResults == null || detectResults.isEmpty()) {
                Log.i(TAG, stagePrefix + " 未识别到");
                return;
            }
            for (int i = 0; i < detectResults.size(); i++) {
                Log.i(TAG, stagePrefix + " detectResults :" + detectResults.get(i));
            }
        }
    }
}
