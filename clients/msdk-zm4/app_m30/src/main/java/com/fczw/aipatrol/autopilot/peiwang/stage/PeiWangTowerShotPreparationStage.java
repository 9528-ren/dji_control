package com.fczw.aipatrol.autopilot.peiwang.stage;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import cn.maicro.type.MaicroVoice;
import cn.maicro.util.Result;
import cn.maicro.util.ResultConvertUtil;
import com.airia.drone.application.App;
import com.airia.drone.core.AiriaFlightController;
import com.airia.drone.data.AiriaDroneStatus;
import com.fczw.aipatrol.autopilot.AiProvider;
import com.fczw.aipatrol.autopilot.LineParamData;
import com.fczw.aipatrol.autopilot.manualhelp.data.ManualHelpStickData;
import com.fczw.aipatrol.autopilot.peiwang.PeiWangNavHandler;
import com.fczw.aipatrol.autopilot.peiwang.data.PeiWangNavSetting;
import com.fczw.aipatrol.autopilot.peiwang.data.TowerAttrBean;
import com.fczw.aipatrol.autopilot.peiwang.data.TowerShotStrategy;
import com.fczw.aipatrol.autopilot.peiwang.wp.WpUtil;
import com.fczw.aipatrol.data.LineTowerTaskData;
import com.fczw.aipatrol.data.PointSimpleData;
import com.fczw.aipatrol.data.TowerPointData;
import com.fczw.aipatrol.data.status.TaskMode;
import com.fczw.aipatrol.util.AiriaThreadPoolManager;
import com.fczw.aipatrol.util.DegreeConvertUtil;
import com.fczw.aipatrol.util.GsonUtil;
import com.fczw.aipatrol.wp.WayPointKit;
import com.tencent.mars.xlog.Log;
import dji.sdk.keyvalue.value.common.LocationCoordinate2D;
import dji.v5.ux.cameracore.widget.fpvinteraction.ManualHelpType;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;

/**
 * 本阶段目标：在塔上方
 * 1.下降到合适的高度
 * 2.转到合适的面向角度
 * 3.计算好下一个杆塔的方位角度
 * 4.传递和上报杆塔信息
 * 可能的辅助手段：粗略划出塔头框(DrawRect)，划出方向(DrawDirection)
 */
public class PeiWangTowerShotPreparationStage extends BaseNavStage {

    /**
     * 首塔使用,值范围为[-180,180],因为不确定前进方向。
     * 后续塔的值皆为-200；
     */
    private double chosenLineMoveDirectionAngle = -200;
    private double yawAngle;

    private final double Key_Point_Angle_Tolerance = 10;
    private final double Radius_Tolerance = 45;

    private boolean isHeightEnoughForDetect = false, isTowerFaceFixed = false, isTowerShotStrategyOK = false, isHeightEnoughForShot = false, isNextDirectionFixed = false, isNextTowerLineDirectionFixed = false;
    private double fixedTowerPreDirectionAngle = -200;
    private long lastDetectTime = 0;
    private long flyDownToLowerHeightStageStartTime = 0;
    private long fixTowerFaceDirectionStartTime = 0;
    private boolean fixTowerFaceKeyPointValid = false;
    private long flyDownToShotHeightStageStartTime = 0;
    private long fixNextTowerDirectionStageStartTime = 0;
    private boolean fixNextTowerDirectionKeyPointValid = false;
    private double fixedTowerFaceDirectionAngle = -200;

    private AiriaDroneStatus pointInfoOfTowerTop;
    private ArrayList<Double> nextTowerDirectionSlopDegreeList = new ArrayList<>();
    private double relativeAltToTower = 3;
    private boolean needManualChooseDirection = false;
    private double lastFlyDownRectMaxScale = -1;
    private double MIN_RECT_SCALE_FOR_SHOT = 0.45;
    private double MIN_RECT_SCALE_FOR_TAIQU_SHOT = 0.8;
    private final double MIN_RELATIVE_TO_HEIGHT_TOWER_TOP_FOR_SHOT = 3;
    private final int TIME_FOR_NOTIFY_HELP = 3000;

    private double lastAngle = -1;
    private double minAngle = -1;
    private int changeWise = 0;
    private int aircraftHeadTurnMode = 1;
    private boolean isCrossMinAngle = false;
    private double angleOffset = 0;// 0表示未动，1表示增大，-1表示减小
    private double lastAngleOffset = -1.0; // 0表示未动，1表示增大，-1表示减小
    private boolean needArrows = false; //是否需要绘制箭头，注意开启的话，为了让箭头持续一段时间，控制会停顿400ms，所以在得出方向后，开始控制前应关掉箭头绘制
    private long lastTurnHeadTime = 0L;

    //下避障容忍值
    private double downObstacleTolerate = 2.0;
    //杆头最大容忍值
    private double poleHeadMaxWidth = 55.0;

    private int nextVoiceTime = 0;

    //本次下降记录的导线框宽度最大值
    private float daoxianLastMaxWidth = 0;

    private TowerAttrBean towerAttrBean;

    private boolean USE_NO_CONFIRM_DIRECTION_MODE = false;
    private List<Result> fixNextTowerDirectionList = new ArrayList<>();

    public PeiWangTowerShotPreparationStage(int[] needed_labels, PeiWangNavSetting peiWangNavSetting, LineTowerTaskData lineTowerTaskData) {
        super(needed_labels, peiWangNavSetting);
        currentLineTowerTaskData = lineTowerTaskData;
        MIN_RECT_SCALE_FOR_SHOT = peiWangNavSetting.getPeiwangShotMinRectScale();
    }

    @Override
    public void enter() throws InterruptedException {
        super.enter();
        stagePrefix = stageDescription();
        this.chosenLineMoveDirectionAngle = peiWangNavSetting.getDirectionFromFirstTowerToNext();
        PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged(getCurrentStagePrefix());

        poleHeadMaxWidth = peiWangNavSetting.getPoleHeadMaxWidth();
        downObstacleTolerate = peiWangNavSetting.getDownObstacleDistance();
        Log.d(TAG, stagePrefix + " poleHeadMaxWidth=" + poleHeadMaxWidth + ",downObstacleTolerate=" + downObstacleTolerate);

    }

    @Override
    public boolean needArrow() {
        return needArrows;
    }

    @Override
    public void update(List<Result> detectResults, int width, int height, long detectCostTime) throws InterruptedException {
        if (isThreadInterrupt()) {
            throw new InterruptedException("被中断");
        }

        // 检查云台角度是否异常
        double currentGimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;
        if (currentGimbalPitch > -85) {
            String errorMsg = "云台角度异常：当前角度 " + currentGimbalPitch + " 度。请在塔顶上方将云台调整至 -90 度。";
            Log.e(TAG, stagePrefix + " " + errorMsg);
            // 停止自适应流程
            AiProvider.getINSTANCE().stopAiNavPatrol(errorMsg);
            throw new InterruptedException(errorMsg);
        }

        this.width = width;
        this.height = height;

        synchronized (tmpResultList) {
            tmpResultList.clear();
            if (detectResults != null) {
                tmpResultList.addAll(detectResults);
            }
        }

        ManualHelpStickData manualHelpStickData =
                ManualHelpStickData.getValidManualHelpStickMoveData();
        // 如果手动拨杆了，那么拨杆控制优先生效，一般可用于人为辅助高度调整、位置调整
        if (manualHelpStickData != null) {
            Log.i(TAG, stagePrefix + " 辅助拨杆" + manualHelpStickData);
            ManualHelpStickData.updateVirtualStick();
        } else {
            if (detectCostTime >= 400) {
                AiriaFlightController.setSpeedLevel(kp * 400f / detectCostTime);
            } else {
                AiriaFlightController.setSpeedLevel(kp);
            }
            flyDownToLowerHeight(detectResults, width, height);
            choseStrategy();
            fixTowerFaceDirection(detectResults, width);
            if (isTowerFaceFixed) {
                if (peiWangNavHandler.getCurrentTowerShotStrategy() != null) {
                    if (!peiWangNavHandler.getCurrentTowerShotStrategy().jump) {
                        if (peiWangNavHandler.getCurrentTowerShotStrategy().flyDown) {
                            flyDownToShotHeight(detectResults, width, height);
                        } else {
                            Log.i(TAG, stagePrefix + "根据拍照策略无需下降");
                            isHeightEnoughForShot = true;
                        }
                    } else {
                        Log.i(TAG, stagePrefix + "根据拍照策略跳过此塔，无需下降");
                        isHeightEnoughForShot = true;
                    }
                }
            }
            if (currentLineTowerTaskData.isWayPointFlyToTower()) {
                if (currentLineTowerTaskData.getMode() == TaskMode.TASK_MODE_TREE_OBSTACLE_INSPECTION.mode) {
                    fixTowerHeadFromeTowerPointData();
                } else {
                    fixParamTowerHead();
                }
            } else {
                fixNextTowerDirection(detectResults);
                stagePrefix = stageDescription() + " 识别筛选下基塔的导线方向 ";
                fixNextTowerLineDirectionStep(detectResults, width, height);
            }
            if (isNextTowerLineDirectionFixed) {
                //关闭塔头阴影过滤
                peiWangNavSetting.setFilterHeadShadow(false);
                peiWangNavSetting.setDetectFlag(0);
                peiWangNavHandler.judgeNearTower((int) currentLineTowerTaskData.getNextTowerDirectionAngle());
                setNextTowerDirectionSlopDegreeList();
                done();
            }
        }
    }

    LocationCoordinate2D locationTowerTop;

    private void fixNextTowerLineDirectionStep(List<Result> detectResults, int width, int height) throws InterruptedException {
        if (!isNextDirectionFixed || isNextTowerLineDirectionFixed) {
            return;
        }
        if (lastTower(towerAttrBean)) {
            Log.i(TAG, stagePrefix + " 大号侧终端塔或小号侧起始塔，无需识别下基塔的导线方向");
            isNextTowerLineDirectionFixed = true;
            return;
        }
        if (locationTowerTop == null) {
            locationTowerTop = new LocationCoordinate2D(AiriaDroneStatus.getDroneStatus().latitude, AiriaDroneStatus.getDroneStatus().longitude);
        }
        isNextTowerLineDirectionFixed = fixNextTowerLineDirection(detectResults, width, height, locationTowerTop, false);
    }

    private boolean shouldFlyDownToShotHeight() {
        TowerShotStrategy shotStrategy = peiWangNavHandler.getCurrentTowerShotStrategy();
        return (shotStrategy != null && !shotStrategy.jump && shotStrategy.flyDown);
    }

    private void choseStrategy() throws InterruptedException {
        if (!isHeightEnoughForDetect) {
            return;
        }
        if (isTowerShotStrategyOK) {
            return;
        }
        stagePrefix = stageDescription() + " 拍照策略确认阶段 ";
        PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged("拍照策略确认阶段");
        peiWangNavHandler.setCurrentTowerShotStrategy(null);
        peiWangNavHandler.resetNextTowerTopShootPointInfo();
        peiWangNavHandler.resetCrtTowerTopShootPointInfo();
        hover();
        if (App.isPdNoPopDemo || currentLineTowerTaskData.getMode() == TaskMode.TASK_MODE_TREE_OBSTACLE_INSPECTION.mode) {
            AiProvider.getINSTANCE().setCurrentTowerShotStrategy(TowerShotStrategy.get6pTowerShotStrategy(
                    currentLineTowerTaskData.getTmpNavTpd().getTowerName(),
                    currentLineTowerTaskData.getLineName(),
                    1,
                    false,
                    true,
                    true,
                    true,
                    true,
                    true,
                    false,
                    false,
                    true,
                    -27,
                    new int[]{0},
                    1, -1, null, currentLineTowerTaskData.getTmpNavTpd().getChannelTowerName())
            );
        } else {
            boolean hasTransformer = hasTransformer();
            boolean isTowerNoOrderIncreasing = currentLineTowerTaskData.isTowerNoOrderIncreasing();
            towerAttrBean = detectTowerAttr(tmpResultList, isTowerNoOrderIncreasing);
            towerAttrBean.setTransformer(hasTransformer || peiWangNavSetting.isHavaBianYaQi());
            towerAttrBean.setHasDevices(hasDevices() || peiWangNavSetting.isHaveDevice());
            towerAttrBean.setFirstConfirm(firstTower());
            Log.i(TAG, stagePrefix + "choose strategy, original towerAttrBean=" + towerAttrBean + " cache hasDevice=" + peiWangNavSetting.isHaveDevice() + " havaBianYaQi=" + peiWangNavSetting.isHavaBianYaQi());
            PeiWangNavHandler.getInstance().handleClearTrackingView();
            PeiWangNavHandler.getInstance().handleTowerNameConfirm(towerAttrBean);

        }
        //记录当前经纬度，弹出等待过程中锁定位置
        double lockLocLat = lat();
        double lockLocLon = lng();

        //给杆塔名称修改和拍照策略确认过程预留120秒时间
        int count = 120;
        while (PeiWangNavHandler.getInstance().getCurrentTowerShotStrategy() == null && count-- > 0) {
            sleep(1000, "杆塔拍照策略确认等待中断");
            if (isFixedRtk()) {
                moveTargetPointByVelocity(lockLocLat, lockLocLon, AiriaDroneStatus.getDroneStatus().relativeAlt,
                        new TargetMoveConfig.Builder()
                                .rotateUavYawBeforeMove(false)
                                .build());
            }
        }
        if (PeiWangNavHandler.getInstance().getCurrentTowerShotStrategy() != null) {
            int[] attribute_types = PeiWangNavHandler.getInstance().getCurrentTowerShotStrategy().attribute_types;
            //0:默认，1：起始塔，2：终端塔，3：支出塔，4：交跨塔，5：台区塔
            if (attribute_types != null && attribute_types.length > 0) {
                boolean havaBianYaQi = false;
                for (int i = 0; i < attribute_types.length; i++) {
                    if (attribute_types[i] == 3) {
                        towerAttrBean.setZhiChuTower(true);
                    }
                    if (attribute_types[i] == 2) {
                        towerAttrBean.setLastTower(true);
                    }
                    if (attribute_types[i] == 1) {
                        towerAttrBean.setFirstTower(true);
                    }
                    if (attribute_types[i] == 5) {
                        havaBianYaQi = true;
                    }
                }
                peiWangNavSetting.setHavaBianYaQi(havaBianYaQi);
            }
            int towerType = PeiWangNavHandler.getInstance().getCurrentTowerShotStrategy().towerType;
            if (towerType == 1) {
                towerAttrBean.setStraightTower(true);
            } else if (towerType == 2) {
                towerAttrBean.setNaiZhang(true);
            } else if (towerType == 3) {
                towerAttrBean.setCornerTower(true);
            }
            loadDataFromWpFile();

            if (!PeiWangNavHandler.getInstance().getCurrentTowerShotStrategy().lineName.equals(currentLineTowerTaskData.getLineName())) {
                Log.i(TAG, stagePrefix + "塔上拍照策略已确定，切换线路");
                peiWangNavHandler.callForHelp(MaicroVoice.peiwang_change_branch_notify, "请等待切换线路");
                peiWangNavHandler.handleChangeToFatherChildLine(PeiWangNavHandler.getInstance().getCurrentTowerShotStrategy().lineName);
                PeiWangNavHandler.getInstance().autoPilotUxUpdateLineName(PeiWangNavHandler.getInstance().getCurrentTowerShotStrategy().lineName);
            }
            PeiWangNavHandler.getInstance().autoPilotUxUpdateTowerName(PeiWangNavHandler.getInstance().getCurrentTowerShotStrategy().towerName);
            refreshShootCount();
            PeiWangNavHandler.getInstance().autoPilotUxUpdateTowerShoot("0/" + shootCount);
            Log.i(TAG, stagePrefix + "塔上拍照策略已确定，开始后续处理");
            isTowerShotStrategyOK = true;
            currentLineTowerTaskData.getTmpNavTpd()
                    .setTowerName("#" + PeiWangNavHandler.getInstance().getCurrentTowerShotStrategy().towerName.replaceFirst("#", ""));
            currentLineTowerTaskData.getTmpNavTpd()
                    .setNextTowerName("#" + PeiWangNavHandler.getInstance().getCurrentTowerShotStrategy().nextTowerName.replaceFirst("#", ""));
            if (!firstTower()) {
                TowerPointData preTowerPointData = currentLineTowerTaskData.getPreTowerPointData() == null ? currentLineTowerTaskData.getTmpNavTpd() : currentLineTowerTaskData.getPreTowerPointData();
                LineTowerTaskData.setChannelName(preTowerPointData, currentLineTowerTaskData.getTmpNavTpd());
            }
//            if (peiWangNavHandler.getCurrentTowerShotStrategy().towerType > 1) {
//                if (peiWangNavSetting.getPeiwangShotMinRectScale() < 0.4) {
//                    MIN_RECT_SCALE_FOR_SHOT = 0.4;
//                }
//            }
        } else {
            PeiWangNavHandler.getInstance().handleDismissDialog();
            throw new InterruptedException("未能确认当前杆塔拍照策略，无法继续！！");
        }
    }

    private void loadDataFromWpFile() {
        TowerShotStrategy towerShotStrategy = peiWangNavHandler.getCurrentTowerShotStrategy();
        if (towerShotStrategy.wpFilePathList != null && towerShotStrategy.wpFilePathList.size() > 0) {
            int nextWpFileIndex = towerShotStrategy.wpFilePathList.size() - 1;
            String nextWpFilePath = towerShotStrategy.wpFilePathList.get(nextWpFileIndex);
            PointSimpleData nextPointData = WpUtil.loadTowerTopShootPointFromWpFile(new File(nextWpFilePath));
            // TODO 校验RTK FIXED
            if (nextPointData != null) {
                peiWangNavHandler.setNextTowerTopShootPointInfo(nextPointData.getLat(), nextPointData.getLon(), nextPointData.getAlt());
            }

            String crtWpFilePath = towerShotStrategy.wpFilePathList.get(0);
            PointSimpleData crtPointData = WpUtil.loadTowerTopShootPointFromWpFile(new File(crtWpFilePath));
            // TODO 校验RTK FIXED
            if (crtPointData != null) {
                peiWangNavHandler.setCrtTowerTopShootPointInfo(crtPointData.getLat(), crtPointData.getLon(), crtPointData.getAlt());
            }
        }
    }

    //检查导线，如果只有两个导线结果，角度差值接近180是直线塔，角度差值在90~150之间是转角塔
    private TowerAttrBean detectTowerAttr(List<Result> resultList, boolean isTowerNoOrderIncreasing) {
        boolean isStraightTower = false;
        boolean isCornerTower = false;
        boolean isNaiZhang = false;
        boolean isFirstTower = false;
        boolean isLastTower = false;
        boolean isZhiChuTower = false;
        boolean isNearTower = false;
        List<Result> lineList = new ArrayList<>();
        Result closeTowerHead = null;
        Result closeGanTouResult = null;
        Result transformaerResult = null;
        int xuanShiCount = 0;
        if (resultList != null && resultList.size() > 0) {
            for (int i = 0; i < resultList.size(); i++) {
                Result cacheResult = resultList.get(i);
                if (cacheResult.label == 60) {
                    lineList.add(cacheResult);
                } else if (cacheResult.label == 6) {
                    if (closeTowerHead == null) {
                        closeTowerHead = cacheResult;
                    } else if (cacheResult.isCenterCloseToScreenCenter(closeTowerHead, width, height)) {
                        closeTowerHead = cacheResult;
                    }
                } else if (cacheResult.label == 61) {
                    xuanShiCount++;
                } else if (cacheResult.label == 15 || cacheResult.label == 16) {
                    if (closeGanTouResult == null) {
                        closeGanTouResult = cacheResult;
                    } else if (cacheResult.isCenterCloseToScreenCenter(closeGanTouResult, width, height)) {
                        closeGanTouResult = cacheResult;
                    }
                }
            }
        }

        if (closeTowerHead == null) {
            closeTowerHead = closeGanTouResult;
        }
        if (closeTowerHead != null) {
            for (int i = 0; i < resultList.size(); i++) {
                Result cacheResult = resultList.get(i);
                if (cacheResult != null && ResultConvertUtil.isBianYaQi(cacheResult.label) && cacheResult.getWidth() > 30 && cacheResult.getHeight() > 30) {
                    if (transformaerResult == null) {
                        transformaerResult = cacheResult;
                    } else if (cacheResult.getCenterDistanceToResultCenter(closeTowerHead) < transformaerResult.getCenterDistanceToResultCenter(closeTowerHead)) {
                        transformaerResult = cacheResult;
                    }
                }
            }

            if (transformaerResult != null) {
                if (closeTowerHead.getCenterY() > transformaerResult.getCenterY()) {
                    isNearTower = true;
                }
            }
        }

        if (lineList.size() == 1) {
            if (isTowerNoOrderIncreasing) {
                if (firstTower()) {
                    isFirstTower = true;
                } else {
                    isLastTower = true;
                }
            } else {
                if (firstTower()) {
                    isLastTower = true;
                } else {
                    isFirstTower = true;
                }
            }
            if (xuanShiCount >= 2) {
                isNaiZhang = true;
            } else {
                isStraightTower = true;
            }
        }

        if (lineList.size() == 2 && closeTowerHead != null) {
            double angel1 = Math.toDegrees(Math.atan2(closeTowerHead.getCenterY() - lineList.get(0).getCenterY(), closeTowerHead.getCenterX() - lineList.get(0).getCenterX()));
            double angel2 = Math.toDegrees(Math.atan2(closeTowerHead.getCenterY() - lineList.get(1).getCenterY(), closeTowerHead.getCenterX() - lineList.get(1).getCenterX()));
            double angelDiff = Math.abs(angel1 - angel2);
            if (angelDiff > 180) {
                angelDiff = 360 - angelDiff;  //转换到0~180
            }
            if (angelDiff >= 170) {
                if (xuanShiCount > 1) {
                    isNaiZhang = true;
                } else {
                    isStraightTower = true;
                }
            } else {
                isNaiZhang = true;
            }
        }

        if (lineList.size() > 2 && closeTowerHead != null) {
            List<Double> angleList = new ArrayList<>();
            for (int i = 0; i < lineList.size(); i++) {
                double angel = Math.toDegrees(Math.atan2(closeTowerHead.getCenterY() - lineList.get(i).getCenterY(), closeTowerHead.getCenterX() - lineList.get(i).getCenterX()));
                angleList.add(angel);
            }
            List<Double> diffAngles = new ArrayList<>();
            for (int i = 0; i < angleList.size(); i++) {
                for (int j = i + 1; j < angleList.size(); j++) {
                    double angelDiff = Math.abs(angleList.get(i) - angleList.get(j));
                    if (angelDiff > 180) {
                        angelDiff = 360 - angelDiff;  //转换到0~180
                    }
                    diffAngles.add(angelDiff);
                }
            }
            diffAngles.sort(Comparator.naturalOrder());

            double maxAngle = diffAngles.get(diffAngles.size() - 1);

            if (maxAngle < 170) {
                isNaiZhang = true;
            } else {
                if (xuanShiCount > 1) {
                    isNaiZhang = true;
                } else {
                    isStraightTower = true;
                }
            }
            //导线框有时候识别错误有两个相同的导线框重叠，所以个数大于2不能判定为支出塔
            /*isZhiChuTower = true;*/
        }


        if (xuanShiCount > 2) {
            isNaiZhang = true;
        } else {
            isStraightTower = true;
        }

        if (closeTowerHead != null) {
            if (zhixianTowerByView(closeTowerHead)) {
                isStraightTower = true;
                isNaiZhang = false;
            } else {
                isStraightTower = false;
                isNaiZhang = true;
            }
        }
        //如果根据宽高比判定了耐张塔，但是并没有检测到悬式绝缘子，则将耐张塔改为直线塔
        if (isNaiZhang && xuanShiCount == 0) {
            isStraightTower = true;
            isNaiZhang = false;
        }
        TowerAttrBean tmp = new TowerAttrBean(isStraightTower, isCornerTower, isNaiZhang);
        tmp.setFirstTower(isFirstTower);
        tmp.setLastTower(isLastTower);
        tmp.setZhiChuTower(isZhiChuTower);
        tmp.setNearTower(isNearTower);
        Log.i(TAG, "detectTowerAttr: " + " ;isStraightTower : " + isStraightTower + " ;isCornerTower: " + isCornerTower + " ;isNaiZhang:" + isNaiZhang);
        Log.i(TAG, "detectTowerAttr: " + " ;isFirstTower : " + isFirstTower + " ;isLastTower: " + isLastTower + " ;isZhiChuTower:" + isZhiChuTower + " ;isNearTower:" + isNearTower);
        return tmp;
    }


    private void flyDownToShotHeight(List<Result> detectResults, int width, int height) {
        if (!isTowerFaceFixed) {
            return;
        }
        if (isHeightEnoughForShot) {
            return;
        }
        stagePrefix = stageDescription() + " 下降到适合拍照的高度阶段";
        PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged("下降到适合拍照的高度阶段");
        boolean shouldPlayTipSound = false;
        if (flyDownToShotHeightStageStartTime == 0) {
            peiWangNavSetting.setDetectFlag(0);
            PeiWangNavHandler.getInstance().handleManualHelpTypeSet(getManualType());
            flyDownToShotHeightStageStartTime = System.currentTimeMillis();
            shouldPlayTipSound = true;
            hitcenterJueYuanZiCount = 0;
        }
        Result closedTowerHeadResult = null;
        Result closedTowerDaoXianResult = null;
        int towerHeadNum = 0;
        if (detectResults != null && !detectResults.isEmpty()) {
            boolean preferBottomResult = (peiWangNavHandler.getFilterTowerStrategy() == 0);
            filterResult(detectResults, width, height, preferBottomResult);
            for (Result result : tempList) {
                if (result.label == 6) {
                    if (closedTowerHeadResult == null) {
                        closedTowerHeadResult = result;
                    } else if (preferBottomResult ? result.notOnEdgeAndCloserToBottomThan(closedTowerHeadResult, width) : result.notOnEdgeAndCloserToTopThan(closedTowerHeadResult, width)) {
                        closedTowerHeadResult = result;
                    }
                    towerHeadNum++;
                }
                if (result.label == 60) {
                    if (Math.abs(result.getCenterX() - width / 2f) > 100) {
                        Log.i(TAG, stagePrefix + " flyDownToShotHeight 导线框中心与画面中心点偏移过大考虑到是转角或支线导线框，不做参考");
                        continue;
                    }
                    if (closedTowerDaoXianResult == null) {
                        closedTowerDaoXianResult = result;
                    } else if (result.getWidth() > closedTowerDaoXianResult.getWidth()) {
                        closedTowerDaoXianResult = result;
                    }
                }
            }
        }
        if (manualTargetRectData != null && manualTargetRectData.endTime > System.currentTimeMillis()) {
            boolean needAdd = false;
            if (closedTowerHeadResult == null) {
                closedTowerHeadResult = new Result();
                needAdd = true;
            }
            closedTowerHeadResult.x1 = (int) (manualTargetRectData.sxp * width);
            closedTowerHeadResult.y1 = (int) (manualTargetRectData.syp * height);
            closedTowerHeadResult.x2 = (int) (manualTargetRectData.exp * width);
            closedTowerHeadResult.y2 = (int) (manualTargetRectData.eyp * height);
            closedTowerHeadResult.label = 6;
            closedTowerHeadResult.score = 0.7f;
            if (needAdd && detectResults != null) {
                towerHeadNum++;
                detectResults.add(closedTowerHeadResult);
            }
            manualTargetRectData.endTime = 0;
        }
        if (closedTowerHeadResult == null) {
            Log.i(TAG, stagePrefix + " 未识别到塔头");
            hover();
            if ((lastDetectTime == 0 && System.currentTimeMillis() - flyDownToShotHeightStageStartTime > TIME_FOR_NOTIFY_HELP) ||
                    System.currentTimeMillis() - lastDetectTime > TIME_FOR_NOTIFY_HELP) {
                PeiWangNavHandler.getInstance().callForHelp(MaicroVoice.help_rect_tower_head, "未识别到塔头，请手动协助从塔顶中心拉框来框选出塔头");
            }
            return;
        }
        lastDetectTime = System.currentTimeMillis();
        PeiWangNavHandler.getInstance().handleNotifyUpdateTargetTowerView(closedTowerHeadResult);
        Result result4FlyDown = filterResult4FlyDown(detectResults, width, height);
        float maxScale = getMaxRatio(
                result4FlyDown,
                width,
                height);  // 使用宽度和高度与屏幕宽度的最大占比值来判断（避免机头平行横担下降时，下降过低） bydml20241206

        if (closedTowerDaoXianResult != null) {
            daoxianLastMaxWidth = Math.max(daoxianLastMaxWidth, closedTowerDaoXianResult.getWidth());
        }
        float maxDaoXianScale = daoxianLastMaxWidth / width;
        Log.i(TAG, String.format("%s 识别到塔头: %s, %s, 塔头框占比: %s, 导线框占比: %s", stagePrefix, closedTowerHeadResult, result4FlyDown, maxScale, maxDaoXianScale));

        if (lastFlyDownRectMaxScale < 0) {
            lastFlyDownRectMaxScale = maxScale;
        } else {
            double scaleDiff = maxScale - lastFlyDownRectMaxScale;

            if (scaleDiff <= 0.02 || scaleDiff > 0.15) {
                hover();
                Log.i(TAG, stagePrefix + " 识别到塔头,判断非法，前一次maxScale" + lastFlyDownRectMaxScale + "，当前maxScale" + maxScale);
//                return;
            }
            lastFlyDownRectMaxScale = maxScale;
        }
        float xD = closedTowerHeadResult.getCenterX() - (width / 2f);
        float yD = towerHeadNum == 1 ? ((height / 2f) - closedTowerHeadResult.getCenterY()) : 0;
        float speedRight = 0;
        float speedForward = 0;

        //台区塔不水平位移，因为经常存在导线下方塔
        if (Math.sqrt(xD * xD + yD * yD) < Radius_Tolerance || Arrays.toString(peiWangNavHandler.getCurrentTowerShotStrategy().attribute_types).contains("5")) {
            Log.i(TAG, stagePrefix + "依据塔头判断塔顶中心位置未偏移");
            hover();
            /*ToastUtils.setResultToToast("塔中心位置已到达");*/
        } else {
            speedRight = xD / width * 2;
            speedForward = yD / height * 1.5f;
        }

        Result gantouResult = filterGantouResult(closedTowerHeadResult, detectResults);
        Result centerJueYuanZiResult = filterCenterJueYuanZiResult(closedTowerHeadResult, detectResults);

        boolean isDaoXianLimit = maxDaoXianScale >= MIN_RECT_SCALE_FOR_SHOT;
        boolean isTowerLimit = maxScale >= MIN_RECT_SCALE_FOR_SHOT;
        if (!isDaoXianLimit && !isTowerLimit && !reachGantouLimit(gantouResult) && !reachCenterJueYuanZiLimit(centerJueYuanZiResult)  && !reachDownObstLimit() ) {
            if (shouldPlayTipSound) {
                PeiWangNavHandler.getInstance().callForAttention(MaicroVoice.notify_short_fly_down);
            }
            if (maxScale < 0.28) {
                setControlSpeed(speedRight * 0.7f, towerHeadNum == 1 ? (speedForward / 0.7f) : 0, 0, -0.7);
            } else if (maxScale < 0.5) {
                setControlSpeed(speedRight * 0.3f, speedForward * 0.3f, 0, -0.3);
            } else if (maxScale < 0.65) {
                setControlSpeed(speedRight * 0.15f, speedForward * 0.15f, 0, -0.15);
            }
        } else {
            if (isDaoXianLimit) {
                Log.i(TAG, stagePrefix + " 已到达导线限值，无法继续下降");
                //ToastUtils.setResultToToast("已到达导线限值，无法继续下降");
            } else if (isTowerLimit) {
                Log.i(TAG, stagePrefix + " 已到达塔头限值，无法继续下降");
                //ToastUtils.setResultToToast("已到达塔头限值，无法继续下降");
            }
            if (speedRight != 0f || speedForward != 0f) {
                //平移到塔顶中心,提高塔顶中心的准确性 bydml20240918
                setControlSpeed(
                        (speedRight / 0.7f),
                        towerHeadNum == 1 ? (speedForward / 0.7f) : 0,
                        0.0,
                        0.0
                );
            } else {
                hover();
                PeiWangNavHandler.getInstance().cancelPlayVoice(MaicroVoice.notify_short_fly_down);
                isHeightEnoughForShot = true;
                pointInfoOfTowerTop = AiriaDroneStatus.getCopyDroneStatus();
                Log.i(TAG, stagePrefix + "塔顶中心最终打点信息" + pointInfoOfTowerTop);
            }
        }
    }


    private void flyDownToLowerHeight(List<Result> detectResults, int width, int height) {
        if (isHeightEnoughForDetect) {
            return;
        }
        stagePrefix = stageDescription() + " 下降到适合识别的高度阶段 ";
        PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged("下降到合适高度阶段");
        boolean shouldPlayTipSound = false;
        if (flyDownToLowerHeightStageStartTime == 0) {
            peiWangNavSetting.setDetectFlag(0);
            PeiWangNavHandler.getInstance().handleManualHelpTypeSet(getManualType());
            flyDownToLowerHeightStageStartTime = System.currentTimeMillis();
            shouldPlayTipSound = true;
            //开启塔头阴影过滤
            peiWangNavSetting.setFilterHeadShadow(true);
        }
        Result closedTowerHeadResult = null;
        Result closedTowerDaoXianResult = null;
        int towerHeadNum = 0;
        if (detectResults != null && !detectResults.isEmpty()) {
            boolean preferBottomResult = (peiWangNavHandler.getFilterTowerStrategy() == 0);
            filterResult(detectResults, width, height, preferBottomResult);
            for (Result result : tmpResultList) {
                if (result.label == 6) {
                    if (closedTowerHeadResult == null) {
                        closedTowerHeadResult = result;
                    } else if (preferBottomResult ? result.notOnEdgeAndCloserToBottomThan(closedTowerHeadResult, width) : result.notOnEdgeAndCloserToTopThan(closedTowerHeadResult, width)) {
                        closedTowerHeadResult = result;
                    }
                    towerHeadNum++;
                }
                if (result.label == 60) {
                    if (Math.abs(result.getCenterX() - width / 2f) > 100) {
                        Log.i(TAG, stagePrefix + " flyDownToLowerHeight 导线框中心与画面中心点偏移过大考虑到是转角或支线导线框，不做参考");
                        continue;
                    }
                    if (closedTowerDaoXianResult == null) {
                        closedTowerDaoXianResult = result;
                    } else if (result.getWidth() > closedTowerDaoXianResult.getWidth()) {
                        closedTowerDaoXianResult = result;
                    }
                }
            }
        }
        if (manualTargetRectData != null && manualTargetRectData.endTime > System.currentTimeMillis()) {
            boolean needAdd = false;
            if (closedTowerHeadResult == null) {
                closedTowerHeadResult = new Result();
                needAdd = true;
            }
            closedTowerHeadResult.score = 0.9f;
            closedTowerHeadResult.label = 6;
            closedTowerHeadResult.isManualSet = true;
            closedTowerHeadResult.x1 = (int) (manualTargetRectData.sxp * width);
            closedTowerHeadResult.y1 = (int) (manualTargetRectData.syp * height);
            closedTowerHeadResult.x2 = (int) (manualTargetRectData.exp * width);
            closedTowerHeadResult.y2 = (int) (manualTargetRectData.eyp * height);
            if (needAdd && detectResults != null) {
                towerHeadNum++;
                detectResults.add(closedTowerHeadResult);
            }
            manualTargetRectData.endTime = 0;
        }
        if (closedTowerHeadResult == null) {
            Log.i(TAG, stagePrefix + " 未识别到塔头");
            hover();
            if ((lastDetectTime == 0 && System.currentTimeMillis() - flyDownToLowerHeightStageStartTime > TIME_FOR_NOTIFY_HELP) || System.currentTimeMillis() - lastDetectTime > TIME_FOR_NOTIFY_HELP) {
                PeiWangNavHandler.getInstance().callForHelp(MaicroVoice.help_rect_tower_head, "未识别到塔头，请手动协助从塔顶中心拉框来框选出塔头");
            }
            return;
        }
        PeiWangNavHandler.getInstance().handleNotifyUpdateTargetTowerView(closedTowerHeadResult);
        //塔顶上方受风力影响，会出现偏移，下降过程中需校正 bydml20240918
        float xD = closedTowerHeadResult.getCenterX() - (width / 2f);
        float yD = towerHeadNum == 1 ? ((height / 2f) - closedTowerHeadResult.getCenterY()) : 0;
        float speedRight = 0;
        float speedForward = 0;
        if (Math.sqrt(xD * xD + yD * yD) < Radius_Tolerance) {
            Log.i(TAG, stagePrefix + "依据塔头判断塔顶中心位置已到达");
        } else {
            speedRight = xD / width * 2;
            speedForward = yD / height * 1.5f;
        }

        lastDetectTime = System.currentTimeMillis();
        Result result4FlyDown = filterResult4FlyDown(detectResults, width, height);
        Result gantouResult = filterGantouResult(closedTowerHeadResult, detectResults);
        Result centerJueYuanZiResult = filterCenterJueYuanZiResult(closedTowerHeadResult, detectResults);
        float maxScale = getMaxRatio(
                result4FlyDown,
                width,
                height);  // 使用宽度和高度与屏幕宽度的最大占比值来判断（避免机头平行横担下降时，下降过低） bydml20241206

        if (closedTowerDaoXianResult != null) {
            daoxianLastMaxWidth = Math.max(daoxianLastMaxWidth, closedTowerDaoXianResult.getWidth());
        }
        float maxDaoXianScale = daoxianLastMaxWidth / width;

        double minRect = 0.22;
        if (currentLineTowerTaskData.getMode() == TaskMode.TASK_MODE_TREE_OBSTACLE_INSPECTION.mode) {
            minRect = 0.15;
        }

        //大于2个一般是台区塔,需要再下降一些
//        if (towerHeadNum > 2) {
//            minRect = 0.45;
//        } else {
//            minRect = 0.22;
//        }
        boolean isDaoXianLimit = maxDaoXianScale >= minRect;
        boolean isTowerLimit = maxScale >= minRect;
        if (!isDaoXianLimit && !isTowerLimit && !reachGantouLimit(gantouResult) && !reachCenterJueYuanZiLimit(centerJueYuanZiResult) && !reachDownObstLimit()) {
            if (shouldPlayTipSound) {
                PeiWangNavHandler.getInstance().callForAttention(MaicroVoice.notify_short_fly_down);
            }
            float speedUpward = -0.7F;
            if (maxScale < 0.1F) {
                speedUpward = -2F;
            } else if (maxScale < 0.2F) {
                speedUpward = -1F;
            }
            setControlSpeed((speedRight / 0.7f),
                    towerHeadNum == 1 ? (speedForward / 0.7f) : 0, 0, speedUpward);

        } else {
            if (isDaoXianLimit) {
                Log.i(TAG, stagePrefix + " 已到达导线限值，无法继续下降");
                //ToastUtils.setResultToToast("已到达导线限值，无法继续下降");
            } else if (isTowerLimit) {
                Log.i(TAG, stagePrefix + " 已到达塔头限值，无法继续下降");
                //ToastUtils.setResultToToast("已到达塔头限值，无法继续下降");
            }
            if (speedRight != 0f || speedForward != 0f) {
                //平移到塔顶中心
                setControlSpeed(
                        (speedRight / 0.7f),
                        towerHeadNum == 1 ? (speedForward / 0.7f) : 0,
                        0.0,
                        0.0
                );
            } else {
                hover();
                peiWangNavHandler.setLstTowerPos(lat(), lng());
                PeiWangNavHandler.getInstance().cancelPlayVoice(MaicroVoice.notify_short_fly_down);
                if (Math.abs(peiWangNavSetting.getCurrentSafeRelativeAlt() - AiriaDroneStatus.getDroneStatus().relativeAlt) > 1.5) {
                    Log.i(TAG, stagePrefix + " 修改安全高度" + peiWangNavSetting.getCurrentSafeRelativeAlt() + " -> " + AiriaDroneStatus.getDroneStatus().relativeAlt);
                    peiWangNavSetting.setCurrentSafeRelativeAlt((float) AiriaDroneStatus.getDroneStatus().relativeAlt);
                }
                isHeightEnoughForDetect = true;
            }
        }
    }

    private void fixTowerFaceDirection(List<Result> detectResults, int width) {
        if (!isTowerShotStrategyOK) {
            return;
        }
        if (!firstTower() && !lastTower(towerAttrBean)) {
            fixedTowerFaceDirectionAngle = AiriaDroneStatus.getDroneStatus().aircraftYaw;
            isTowerFaceFixed = true;
        }
        if (isTowerFaceFixed) {
            return;
        }

        stagePrefix = stageDescription() + " 识别计算塔面向阶段 ";
        PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged("识别计算塔面向阶段");
        if (fixedTowerFaceDirectionAngle < -199) {
            Double temp = peiWangNavHandler.calNextDirectionAngleFromWp();
            if (temp != null) {
                fixedTowerFaceDirectionAngle = temp;
                needArrows = false;
                Log.i(TAG, "cal tower face(from wp): %s", fixedTowerFaceDirectionAngle);
            }
        }

        if (!firstTower()) {
            stagePrefix = stageDescription() + " 非首塔定塔面向阶段 ";
            fixedTowerFaceDirectionAngle = getPreToTowerDirection();
            Log.i(TAG, stagePrefix + " 根据入线方向计算定塔面向：" + fixedTowerFaceDirectionAngle);
            if (fixedTowerFaceDirectionAngle < -199) {
                fixedTowerFaceDirectionAngle = AiriaDroneStatus.getDroneStatus().aircraftYaw;
                Log.i(TAG, stagePrefix + " 入线方向异常，以当前机头方向为塔面向：" + fixedTowerFaceDirectionAngle);
            }
            isTowerFaceFixed = true;
            return;
        }
        if (fixTowerFaceDirectionStartTime == 0) {
            peiWangNavSetting.setDetectFlag(3);//只对悬式绝缘子做关键点分析
            needArrows = true;
            AiriaThreadPoolManager.execute(new Runnable() {
                @Override
                public void run() {
                    try {
                        Thread.sleep(2000);
                    } catch (InterruptedException e) {
                        e.printStackTrace();
                    }
                    PeiWangNavHandler.getInstance().handleManualHelpTypeSet(getManualType());
                }
            });
            Log.i(TAG, stagePrefix + " 当前指导的前进方向" + chosenLineMoveDirectionAngle);
            fixTowerFaceDirectionStartTime = System.currentTimeMillis();
        }
        List<Result> result_keyPoints = null;
        hover();
        TowerShotStrategy strategy = peiWangNavHandler.getCurrentTowerShotStrategy();
        boolean zhixianTower = (strategy.towerType == 1);
        if (!zhixianTower) {
            //筛选出关键点
            for (Result result : detectResults) {
                if (result.label == 22 && result.iskeyPoint) {
                    if (result_keyPoints == null) {
                        result_keyPoints = new ArrayList<>();
                    }
                    result_keyPoints.add(result);
                }
            }
        }
        //过滤掉没有平行方向的关键点方向
        if (result_keyPoints != null && result_keyPoints.size() > 1) {
            fixTowerFaceKeyPointValid = true;
            for (int y = 0; y < result_keyPoints.size(); y++) {
                if (getCloseAngleCount(result_keyPoints.get(y).slopeDegree, Key_Point_Angle_Tolerance, result_keyPoints) < 2) {
                    Log.i(TAG, stagePrefix + "移除孤点方向" + result_keyPoints.get(y));
                    result_keyPoints.remove(y);
                    y--;
                }
            }
        }
        double closedAngleToTopDirection = -200;
        double closedAngleToTAntiTopDirection = -200;
        //如果有人工辅助划出方向
        if (fixedTowerFaceDirectionAngle < -199 && manualTargetDirectionData != null && manualTargetDirectionData.endTime > System.currentTimeMillis()) {
            fixedTowerFaceDirectionAngle = getDirectionFromSlopAngle(manualTargetDirectionData.slopDegree);
            needArrows = false;
            Log.i(TAG, stagePrefix + " 得到了人工指引方向 " + fixedTowerFaceDirectionAngle + "，夹角" + manualTargetDirectionData.slopDegree);
            manualTargetDirectionData.endTime = 0;
        }
        //首塔，根据人工选定的线路前进方向角，找出最接近的导线方向（实际是绝缘子关键点所确定的方向）
        if (firstTower()) {
            stagePrefix = stageDescription() + " 首塔关键点定塔面向阶段 ";

            if (fixedTowerFaceDirectionAngle < -199) {
                stagePrefix = stageDescription() + " 首塔关键点定塔朝向阶段 ";
                double directionSlopAngel = getSlopeAngleFromHeadAndDirection(
                        AiriaDroneStatus.getDroneStatus().aircraftYaw,
                        chosenLineMoveDirectionAngle);
                double antiDirectionSlopAngel = (directionSlopAngel >= 0 ? directionSlopAngel - 180 : directionSlopAngel + 180);
                if (result_keyPoints != null && result_keyPoints.size() > 1) {
                    for (int k = 0; k < result_keyPoints.size(); k++) {
                        Result result = result_keyPoints.get(k);
                        if (closedAngleToTopDirection < -181) {
                            closedAngleToTopDirection = result.slopeDegree;
                        } else {
                            closedAngleToTopDirection = getCloserAngle(result.slopeDegree, closedAngleToTopDirection, directionSlopAngel);
                        }

                        if (closedAngleToTAntiTopDirection < -181) {
                            closedAngleToTAntiTopDirection = result.slopeDegree;
                        } else {
                            closedAngleToTAntiTopDirection = getCloserAngle(result.slopeDegree, closedAngleToTAntiTopDirection, antiDirectionSlopAngel);
                        }
                    }
                    Log.i(TAG, stagePrefix + "最接近指定方向的角度" + closedAngleToTopDirection + "，指定角度为" + directionSlopAngel
                            + ",当前机头为" + AiriaDroneStatus.getDroneStatus().aircraftYaw + ",指定方向为" + chosenLineMoveDirectionAngle);
                    Log.i(TAG, stagePrefix + "最接近指定方向逆向的角度" + closedAngleToTAntiTopDirection + "，指定角度逆向为" + antiDirectionSlopAngel);
                    int closerCount = getCloseAngleCount(directionSlopAngel, 44, result_keyPoints);
                    int antiCloserCount = getCloseAngleCount(antiDirectionSlopAngel, 44, result_keyPoints);
                    if (closerCount >= 2) {
                        fixedTowerFaceDirectionAngle = getDirectionFromSlopAngle(closedAngleToTopDirection);
                        if (Math.abs(getFixedIncludedAngle(fixedTowerFaceDirectionAngle - chosenLineMoveDirectionAngle)) > 60) {
                            Log.i(TAG, stagePrefix + "使用正向角度" + closedAngleToTopDirection + ",测算得到非法方向为" + fixedTowerFaceDirectionAngle);
                            fixedTowerFaceDirectionAngle = -200;
                        } else {
                            Log.i(TAG, stagePrefix + "使用正向角度" + closedAngleToTopDirection + ",方向为" + fixedTowerFaceDirectionAngle + "，建议方向为" + chosenLineMoveDirectionAngle + " 夹角" + getFixedIncludedAngle(fixedTowerFaceDirectionAngle - chosenLineMoveDirectionAngle));
                            Log.i(TAG, stagePrefix + "找到了塔朝向位置" + fixedTowerFaceDirectionAngle);
                            needArrows = false;
                        }
                    } else if (antiCloserCount >= 2) {
                        fixedTowerFaceDirectionAngle = getDirectionFromSlopAngle(closedAngleToTAntiTopDirection);
                        if (fixedTowerFaceDirectionAngle >= 0) {
                            fixedTowerFaceDirectionAngle = fixedTowerFaceDirectionAngle - 180;
                        } else {
                            fixedTowerFaceDirectionAngle = fixedTowerFaceDirectionAngle + 180;
                        }
                        if (Math.abs((getFixedIncludedAngle(fixedTowerFaceDirectionAngle - chosenLineMoveDirectionAngle))) > 60) {
                            Log.i(TAG, stagePrefix + "使用反向角度" + closedAngleToTAntiTopDirection + ",测算得到非法方向为" + fixedTowerFaceDirectionAngle);
                            fixedTowerFaceDirectionAngle = -200;
                        } else {
                            Log.i(TAG, stagePrefix + "使用反向角度" + closedAngleToTAntiTopDirection + ",方向为" + fixedTowerFaceDirectionAngle + "，建议方向为" + chosenLineMoveDirectionAngle);
                            Log.i(TAG, stagePrefix + "找到了塔朝向位置" + fixedTowerFaceDirectionAngle);
                            needArrows = false;
                        }
                    } else {
                        Log.i(TAG, stagePrefix + "尚未确定方向" + closedAngleToTopDirection);
                        hover();
                    }
                } else {
                    Log.i(TAG, stagePrefix + "关键点数量过低，无法确认朝向");

                    // 这里的修改是因为后续的算法只能输出转角或耐张塔的绝缘子关键点方向，支撑性的绝缘子不再输出方向
                    // 而在无人机到首塔上方时，可能只有支撑绝缘子，无法确定方向。所以在首塔加上依赖塔头框来搜寻横担面向

                    // 等待绝缘子识别出杆塔面向时间
                    long waitKeypoint2FindTowerFace = (zhixianTower ? 0 : 1500);
                    if (!fixTowerFaceKeyPointValid && System.currentTimeMillis() - fixTowerFaceDirectionStartTime > waitKeypoint2FindTowerFace) {
                        boolean tryRotateUav2FindTowerFace = false;
                        // 尝试根据塔头框和导线框连线来大概确定塔头方向
                        long waitDaoxian2FindTowerFace = waitKeypoint2FindTowerFace + 1000;
                        if (System.currentTimeMillis() - fixTowerFaceDirectionStartTime < waitDaoxian2FindTowerFace) {
                            Result towerHeadResult = null;
                            for (Result item : detectResults) {
                                if (item.getLabel() == 6 &&
                                        (towerHeadResult == null || item.notOnEdgeAndCloserToBottomThan(towerHeadResult, width))) {
                                    towerHeadResult = item;
                                }
                            }
                            if (towerHeadResult != null) {
                                Log.i(TAG, stagePrefix + "根据塔头框和导线框计算杆塔面向,塔头框:" + towerHeadResult);
                                Result bottomDaoxianResult = null;
                                Result topDaoxianResult = null;
                                for (Result item : detectResults) {
                                    if (item.getLabel() == 60 && daoxianValid(towerHeadResult, item)) {
                                        //入线导线识别框在塔头的下方并且偏下方的导线框即入线框
                                        if (item.getCenterY() >= towerHeadResult.getCenterY() && (bottomDaoxianResult == null || item.getCenterY() > bottomDaoxianResult.getCenterY())) {
                                            if (item.y2 > height - 20) {
                                                Log.i(TAG, stagePrefix + "入线导线框需要包含最下方:" + item);
                                                bottomDaoxianResult = item;
                                            }
                                        }
                                        //出线导线识别框以偏上方的导线框为出线框
                                        if (topDaoxianResult == null || item.getCenterY() < topDaoxianResult.getCenterY()) {
                                            topDaoxianResult = item;
                                        }
                                    }
                                }
                                if (bottomDaoxianResult != null) {
                                    Log.i(TAG, stagePrefix + "根据塔头框和入线导线框计算杆塔面向,入线导线框:" + bottomDaoxianResult);
                                    // 根据塔头框和导线框计算杆塔面向
                                    double angle = Math.toDegrees(Math.atan2(towerHeadResult.getCenterY() - bottomDaoxianResult.getCenterY(),
                                            bottomDaoxianResult.getCenterX() - towerHeadResult.getCenterX()));
                                    double temp = DegreeConvertUtil.slopDegree2UavDegree(angle);
                                    Log.i(TAG, String.format("%s 入线导线框定面向, angle：%s, temp：%s", stagePrefix, angle, temp));
                                    double currentYaw = AiriaDroneStatus.getDroneStatus().aircraftYaw;
                                    Log.i(TAG, String.format("%s 入线导线框定面向, currentYaw：%s", stagePrefix, currentYaw));
                                    //得出的角度为塔头框中心指向导线框中心的机头方向的反方向
                                    fixedTowerFaceDirectionAngle = DegreeConvertUtil.antiYaw(DegreeConvertUtil.toMinus180To0To180(currentYaw + temp));
                                    needArrows = false;
                                    Log.i(TAG, String.format("%s 入线导线框定面向, 方向：%s, 选中塔头：%s, 导线：%s", stagePrefix, fixedTowerFaceDirectionAngle, towerHeadResult, bottomDaoxianResult));
                                } else if (topDaoxianResult != null) {
                                    Log.i(TAG, stagePrefix + "根据塔头框和出线导线框计算杆塔面向,出线导线框:" + topDaoxianResult);
                                    // 根据塔头框和导线框计算杆塔面向
                                    double angle = Math.toDegrees(Math.atan2(towerHeadResult.getCenterY() - topDaoxianResult.getCenterY(),
                                            topDaoxianResult.getCenterX() - towerHeadResult.getCenterX()));
                                    double temp = DegreeConvertUtil.slopDegree2UavDegree(angle);
                                    Log.i(TAG, String.format("%s 出线导线框定面向, angle：%s, temp：%s", stagePrefix, angle, temp));
                                    double currentYaw = AiriaDroneStatus.getDroneStatus().aircraftYaw;
                                    Log.i(TAG, String.format("%s 出线导线框定面向, currentYaw：%s", stagePrefix, currentYaw));
                                    //得出的角度为塔头框中心指向导线框中心的机头方向
                                    fixedTowerFaceDirectionAngle = DegreeConvertUtil.toMinus180To0To180(currentYaw + temp);
                                    needArrows = false;
                                    Log.i(TAG, String.format("%s 出线导线框定面向, 方向：%s, 选中塔头：%s, 导线：%s", stagePrefix, fixedTowerFaceDirectionAngle, towerHeadResult, topDaoxianResult));
                                }
                            }
                        } else {
                            tryRotateUav2FindTowerFace = true;
                        }

                        if (tryRotateUav2FindTowerFace) {
                            Log.i(TAG, stagePrefix + " 塔头框定面向：关键点未曾识别到，无法确认朝向,开始使用塔头框来调整方向");
                            long waitRotate2FindTowerFace = waitDaoxian2FindTowerFace + 1500;
                            needArrows = false;
                            Result result_top = null;
                            if (detectResults != null && !detectResults.isEmpty()) {
                                for (Result result : detectResults) {
                                    if (result.label == 6) {
                                        if (result_top == null) {
                                            result_top = result;
                                        } else if (result.notOnEdgeAndCloserToBottomThan(result_top, width)) {
                                            result_top = result;
                                        }
                                    }
                                }
                            }
                            if (result_top != null) {
                                if (lastAngle < 0) {//第一次进，设置角度最小值和补偿值
                                    lastAngle =
                                            Math.toDegrees(Math.atan(result_top.getHeight() / result_top.getWidth()));
                                    minAngle = lastAngle;
                                    angleOffset = 0.0;
                                    Log.i(TAG, stagePrefix + " 塔头框定面向：开始角度 " + minAngle);
                                } else {
                                    double tmpAngle =
                                            Math.toDegrees(Math.atan(result_top.getHeight() / result_top.getWidth()));
                                    minAngle = Math.min(tmpAngle, minAngle);//角度越小，塔头框越扁，越精确？
                                    angleOffset = tmpAngle - minAngle;//当前塔头框的角度补偿
                                    Log.i(TAG, stagePrefix + " 塔头框定面向： " + minAngle + "，" + angleOffset);
                                    /**
                                     * tmpAngle: 塔头框对角线角度
                                     * minAngle:动态值，摆动过程中的最小角度值
                                     * angleOffset：动态值，与最小角度值之差
                                     * lastAngleOffset：换向前角度差，0表示未动，1表示增大，-1表示减小
                                     *
                                     */
                                    //需要当前塔头框的角度比最小值大
                                    if (angleOffset > 8 && lastAngleOffset < 0 && minAngle < 25 ||
                                            (angleOffset > 7 && lastAngleOffset < 0 && minAngle < 31)) //某些窄塔头最小角度较大
                                    {
                                        Log.i(TAG, stagePrefix + " 塔头框定面向：" + stagePrefix + " 调整机头换向" + lastAngle + " " + tmpAngle);
                                        aircraftHeadTurnMode = -aircraftHeadTurnMode;
                                        changeWise++;
                                        lastAngleOffset = angleOffset;
                                        if (changeWise > 1) {
                                            isCrossMinAngle = true;//慢慢接近最小角度
                                            Log.i(TAG, stagePrefix + " 塔头框定面向：找到最小角 changeWise > 1  最小角度:" + minAngle);

                                            //转头优化场景：从右半边开始转，其实换向一次就已经找到最小角度
                                        } else if (minAngle < 20) {
                                            isCrossMinAngle = true;
                                            Log.i(TAG, stagePrefix + " 塔头框定面向：找到最小角 minAngle < 20  最小角度:" + minAngle);
                                        }

                                        // 算法返回的塔头框偶尔有误差，此处限定转头频率
                                        lastTurnHeadTime = System.currentTimeMillis();

                                        //起始右半边，误差问题导致换向，暂用angleOffset>4减少误差概率
                                    } else if (tmpAngle > 35 && tmpAngle - lastAngle > 0 && angleOffset > 4) {  //有时候机头与杆塔面向夹角比较大，会出现掉头情况
                                        if (lastTurnHeadTime == 0L || System.currentTimeMillis() - lastTurnHeadTime > 3000) {
                                            lastTurnHeadTime = System.currentTimeMillis();
                                            aircraftHeadTurnMode = -aircraftHeadTurnMode;
                                            changeWise++;
                                            Log.i(TAG, stagePrefix + " 塔头框定面向：过大角度  调整机头换向 $aircraftHeadTurnMode ,tmpAngle=" + tmpAngle);
                                        }
                                    }


                                    //确认换向成功
                                    if (lastAngleOffset > 0 && lastAngleOffset > angleOffset + 3 && angleOffset < 8) {
                                        Log.i(TAG, stagePrefix + " 塔头框定面向： 调整机头换向成功");
                                        lastAngleOffset = -1.0;
                                    }
                                    lastAngle = tmpAngle;
                                }


                                Log.i(TAG, stagePrefix + " 塔头框定面向： " + stagePrefix + " 调整机头当前角度" + lastAngle + ",最小角度" + minAngle + ",夹角" + angleOffset + ",换向前夹角" + lastAngleOffset);
                                if (!isCrossMinAngle) {
                                    Log.i(TAG, stagePrefix + " 塔头框定面向：  转头1  " + (-aircraftHeadTurnMode * (lastAngle - 2) * 0.5) + " ,转向=" + aircraftHeadTurnMode);
                                    setControlSpeed(0.0, 0.0, -aircraftHeadTurnMode * (lastAngle - 2) * 0.5, 0.0);
                                } else {
                                    if (lastAngle - minAngle > 2) {
                                        Log.i(TAG, stagePrefix + " 塔头框定面向：  转头2  " + (-aircraftHeadTurnMode * (lastAngle - minAngle) * 0.5) + ",转向=" + aircraftHeadTurnMode);
                                        setControlSpeed(0.0, 0.0, -aircraftHeadTurnMode * (lastAngle - minAngle) * 0.5, 0.0);
                                    } else {
                                        hover();
                                        fixedTowerFaceDirectionAngle = AiriaDroneStatus.getDroneStatus().aircraftYaw;
                                        Log.i(TAG, stagePrefix + "找到了塔朝向位置" + fixedTowerFaceDirectionAngle);
                                        Log.i(TAG, stagePrefix + " 塔头框定面向：调整机头完毕,机头角度" + AiriaDroneStatus.getDroneStatus().aircraftYaw + ",最小角度差" + minAngle + ",当前角度 " + lastAngle);
                                    }
                                }
                            } else {
                                hover();
                                if (System.currentTimeMillis() - fixTowerFaceDirectionStartTime > waitRotate2FindTowerFace) {
                                    Log.i(TAG, stagePrefix + " 提示需要协助划出杆塔面向");
                                    PeiWangNavHandler.getInstance().callForHelp(MaicroVoice.tower_face_direction, "无法确定杆塔面向，请手动协助划出杆塔面向");
                                }
                            }
                        }
                    } else {
                        hover();
                        if (System.currentTimeMillis() - fixTowerFaceDirectionStartTime > TIME_FOR_NOTIFY_HELP) {
                            Log.i(TAG, stagePrefix + " 提示需要协助划出杆塔面向");
                            PeiWangNavHandler.getInstance().callForHelp(MaicroVoice.tower_face_direction, "无法确定杆塔面向，请手动协助划出杆塔面向");
                        }
                    }
                }
            }
            if (fixedTowerFaceDirectionAngle > -199) {
                if (Math.abs(getFixedIncludedAngle(fixedTowerFaceDirectionAngle - AiriaDroneStatus.getDroneStatus().aircraftYaw)) < 2) {
                    Log.i(TAG, stagePrefix + " 调整机头完毕,到达了杆塔面向角度，此时机头角度" + AiriaDroneStatus.getDroneStatus().aircraftYaw + ",最靠近机尾关键点角度" + closedAngleToTopDirection);
                    peiWangNavSetting.setDetectFlag(0);
                    isTowerFaceFixed = true;
                    hover();
                } else {
                    setControlSpeed(0, 0, getFixedIncludedAngle(fixedTowerFaceDirectionAngle - AiriaDroneStatus.getDroneStatus().aircraftYaw), 0);
                }
            } else {
                if (!fixTowerFaceKeyPointValid && System.currentTimeMillis() - fixTowerFaceDirectionStartTime > 2000) {
                    Log.i(TAG, stagePrefix + " 正在转动机头到合适方向");
                } else {
                    hover();
                    if (System.currentTimeMillis() - fixTowerFaceDirectionStartTime > TIME_FOR_NOTIFY_HELP) {
                        Log.i(TAG, stagePrefix + " 提示需要协助划出杆塔面向");
                        PeiWangNavHandler.getInstance().callForHelp(MaicroVoice.tower_face_direction, "无法确定杆塔面向，请手动协助划出杆塔面向");
                    }
                }
            }
        } else {
            stagePrefix = stageDescription() + " 非首塔关键点定塔面向阶段 ";
            if (fixedTowerFaceDirectionAngle < -199) {
                //如果有接近竖直向下的导线方向，可认为当前飞机机头方向已经与塔面向一致
                if (getCloseAngleCount(-90, Key_Point_Angle_Tolerance, result_keyPoints) > 1) {
                    Log.i(TAG, stagePrefix + "找到了塔面向位置");
                    Log.i(TAG, stagePrefix + "调整机头完毕,机头角度" + AiriaDroneStatus.getDroneStatus().aircraftYaw);
                    fixedTowerFaceDirectionAngle = AiriaDroneStatus.getDroneStatus().aircraftYaw;
                    //ToastUtils.setResultToToast("机头调整完毕");
                    peiWangNavSetting.setDetectFlag(0);
                    isTowerFaceFixed = true;
                    needArrows = false;
                    hover();
                    return;
                } else {
                    if (result_keyPoints != null && result_keyPoints.size() > 1) {
                        for (int k = 0; k < result_keyPoints.size(); k++) {
                            Result result = result_keyPoints.get(k);
                            if (closedAngleToTopDirection < -180) {
                                closedAngleToTopDirection = result.slopeDegree;
                            } else {
                                closedAngleToTopDirection = getCloserAngle(result.slopeDegree, closedAngleToTopDirection, -90);
                            }
                        }
                        Log.i(TAG, stagePrefix + "最接近竖直向下的角度" + closedAngleToTopDirection);

                        if (getCloseAngleCount(closedAngleToTopDirection, Key_Point_Angle_Tolerance, result_keyPoints) > 1 && Math.abs(closedAngleToTopDirection + 90) < 30) {
                            if (closedAngleToTopDirection < 0) {
                                closedAngleToTopDirection += 180;
                            }
                            fixedTowerFaceDirectionAngle = getDirectionFromSlopAngle(closedAngleToTopDirection);
                            Log.i(TAG, stagePrefix + "得到了塔面向角度" + fixedTowerFaceDirectionAngle);
                            needArrows = false;
                        }
                        hover();
                    } else {
                        hover();
                        if (!fixTowerFaceKeyPointValid && System.currentTimeMillis() - fixTowerFaceDirectionStartTime > (zhixianTower ? 0 : 2000)) {
                            fixedTowerFaceDirectionAngle = getPreToTowerDirection();
                            needArrows = false;
                            Log.i(TAG, stagePrefix + "没有识别到任何绝缘子方向，默认为直线塔，使用上一塔到本塔的经纬度方向为杆塔面向" + fixedTowerFaceDirectionAngle);
                        } else {
                            Log.i(TAG, stagePrefix + "关键点数量过低，无法确认朝向");
                        }
                    }
                }
            }
            if (fixedTowerFaceDirectionAngle > -199) {
                Log.i(TAG, stagePrefix + "调整机头,机头角度" + AiriaDroneStatus.getDroneStatus().aircraftYaw + ",关键点确定的角度" + fixedTowerFaceDirectionAngle);
                if (Math.abs(getFixedIncludedAngle(fixedTowerFaceDirectionAngle - AiriaDroneStatus.getDroneStatus().aircraftYaw)) < 2) {
                    Log.i(TAG, stagePrefix + "找到了塔朝向位置");
                    Log.i(TAG, stagePrefix + "调整机头完毕,机头角度" + AiriaDroneStatus.getDroneStatus().aircraftYaw + ",关键点确定的角度" + fixedTowerFaceDirectionAngle);
                    fixedTowerFaceDirectionAngle = AiriaDroneStatus.getDroneStatus().aircraftYaw;
                    isTowerFaceFixed = true;
                    peiWangNavSetting.setDetectFlag(0);
                    hover();
                    //ToastUtils.setResultToToast("机头调整完毕");
                } else {
                    setControlSpeed(0, 0, getFixedIncludedAngle(fixedTowerFaceDirectionAngle - AiriaDroneStatus.getDroneStatus().aircraftYaw), 0);
                }
            } else {
                if (System.currentTimeMillis() - fixTowerFaceDirectionStartTime > TIME_FOR_NOTIFY_HELP) {
                    Log.i(TAG, stagePrefix + "提示需要协助划出杆塔面向");
                    PeiWangNavHandler.getInstance().callForHelp(MaicroVoice.tower_face_direction, "无法确定杆塔面向，请手动协助划出杆塔面向");
                }
            }
        }
    }

    private boolean daoxianValid(@NonNull Result towerHeadResult, @NonNull Result daoxianResult) {
        // 包含
        //塔头框包含导线框
        boolean temp4 = (towerHeadResult.x1 < daoxianResult.x1 && towerHeadResult.x2 > daoxianResult.x2 && towerHeadResult.y1 < daoxianResult.y1 && towerHeadResult.y2 > daoxianResult.y2);
        //导线框包含塔头框
        boolean temp5 = (towerHeadResult.x1 > daoxianResult.x1 && towerHeadResult.x2 < daoxianResult.x2 && towerHeadResult.y1 > daoxianResult.y1 && towerHeadResult.y2 < daoxianResult.y2);
        boolean baohan = (temp4 || temp5);
        if (baohan) {
            return false;
        }

        // 交错
        //塔头框的上部份与导线框的下部分在x轴上重叠，即塔头的y1在导线中，y2不在
        boolean y1Inner = (towerHeadResult.y1 >= daoxianResult.y1 && towerHeadResult.y1 <= daoxianResult.y2);
        //塔头框的下部分与导线框的上部份在x轴上重叠，即塔头的y2在导线中，y1不在
        boolean y2Inner = (towerHeadResult.y2 >= daoxianResult.y1 && towerHeadResult.y2 <= daoxianResult.y2);
        //塔头框的左部分与导线框的右部份在y轴上重叠，即塔头的x1在导线中，x2不在
        boolean x1Inner = (towerHeadResult.x1 >= daoxianResult.x1 && towerHeadResult.x1 <= daoxianResult.x2);
        //塔头框的右部分与导线框的左部份在y轴上重叠，即塔头的x2在导线中，x1不在
        boolean x2Inner = (towerHeadResult.x2 >= daoxianResult.x1 && towerHeadResult.x2 <= daoxianResult.x2);
        //塔头框在y轴上包含整个导线框的宽度
        boolean xContain = (towerHeadResult.x1 < daoxianResult.x1 && towerHeadResult.x2 > daoxianResult.x2);
        //塔头框在x轴上包含整个导线框的高度
        boolean yContain = (towerHeadResult.y1 < daoxianResult.y1 && towerHeadResult.y2 > daoxianResult.y2);
        /*boolean jiaocha = ((y1Inner || y2Inner) && (xContain || x1Inner || x2Inner)) ||
                ((x1Inner || x2Inner) && (yContain || y1Inner || y2Inner));*/
        boolean jiaocha = (y1Inner || y2Inner || yContain) && (xContain || x1Inner || x2Inner);

        if (jiaocha) {
            return true;
        }

        // 不交错，但是距离很近
        float maxDisInX = Math.max(Math.abs(daoxianResult.x1 - towerHeadResult.x2), Math.abs(daoxianResult.x2 - towerHeadResult.x1));
        float maxDesInY = Math.max(Math.abs(daoxianResult.y1 - towerHeadResult.y2), Math.abs(daoxianResult.y2 - towerHeadResult.y1));
        float maxDis = Math.min(maxDisInX, maxDesInY);
        return (maxDis < 150);
    }

    /**
     * 根据当前位置和上一基杆塔位置计算，小号侧通道方向
     *
     * @return
     */
    private Double getTowerToPreDirection() {
        if (currentLineTowerTaskData.getPreTowerPointData() != null && currentLineTowerTaskData.getPreTowerPointData().getTowerLat() != null && lat() != 0.0) {
            double preTowerLat = Double.parseDouble(currentLineTowerTaskData.getPreTowerPointData().getTowerLat());
            double preTowerLon = Double.parseDouble(currentLineTowerTaskData.getPreTowerPointData().getTowerLon());
            double towerLat = lat();
            double towerLon = lng();
            if (preTowerLat != 0.0 && towerLat != 0.0) {
                double slopeAngle = getSlopeAngleFromHeadAndDirection(AiriaDroneStatus.getDroneStatus().aircraftYaw, WayPointKit.getA(towerLat, towerLon, preTowerLat, preTowerLon));
                return (getFixedIncludedAngle(getDirectionFromSlopAngle(slopeAngle)));
            } else {
                return -200.0;
            }
        } else {
            return -200.0;
        }
    }

    /**
     * 根据上一基杆塔位置和当前位置计算塔面向
     *
     * @return
     */
    private Double getPreToTowerDirection() {
        if (currentLineTowerTaskData.getPreTowerPointData() != null && currentLineTowerTaskData.getPreTowerPointData().getTowerLat() != null && lat() != 0.0) {
            double preTowerLat = Double.parseDouble(currentLineTowerTaskData.getPreTowerPointData().getTowerLat());
            double preTowerLon = Double.parseDouble(currentLineTowerTaskData.getPreTowerPointData().getTowerLon());
            double towerLat = lat();
            double towerLon = lng();
            if (preTowerLat != 0.0 && towerLat != 0.0) {
                double slopeAngle = getSlopeAngleFromHeadAndDirection(AiriaDroneStatus.getDroneStatus().aircraftYaw, WayPointKit.getA(preTowerLat, preTowerLon, towerLat, towerLon));
                return (getFixedIncludedAngle(getDirectionFromSlopAngle(slopeAngle)));
            } else {
                return -200.0;
            }
        } else {
            return -200.0;
        }
    }

    private boolean lstWaitingNextDirectionConfirm;
    private boolean waitingNextDirectionConfirm;
    private long waitingNextDirectionConfirmTime;

    private void fixNextTowerDirection(List<Result> detectResults) {
        if (!isHeightEnoughForShot) {
            return;
        }
        /*double temp1 = AiriaDroneStatus.getDroneStatus().aircraftYaw;
        currentLineTowerTaskData.setNextTowerDirectionAngle(temp1);
        Log.i(TAG, "cal next tower direction(from wp): %s", temp1);
        //配置直线塔计算上一基塔方向并赋值
        if (temp1 >= 0) {
            currentLineTowerTaskData.setPreTowerDirectionAngle(temp1 - 180);
        } else {
            currentLineTowerTaskData.setPreTowerDirectionAngle(temp1 + 180);
        }
        isNextDirectionFixed = true;*/

        if (isNextDirectionFixed) {
            return;
        }

        stagePrefix = stageDescription() + " 识别计算前进方向阶段 ";
        PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged("识别计算前进方向阶段");
        /* if (fixedNextTowerDirectionAngle < -199) {
            Double temp = peiWangNavHandler.calNextDirectionAngleFromWp();
            if (temp != null) {
                fixedNextTowerDirectionAngle = temp;
                currentLineTowerTaskData.setNextTowerDirectionAngle(fixedNextTowerDirectionAngle);
                Log.i(TAG, "cal next tower direction(from wp): %s", fixedTowerFaceDirectionAngle);
                //配置直线塔计算上一基塔方向并赋值
                if (fixedNextTowerDirectionAngle >= 0) {
                    currentLineTowerTaskData.setPreTowerDirectionAngle(fixedNextTowerDirectionAngle - 180);
                } else {
                    currentLineTowerTaskData.setPreTowerDirectionAngle(fixedNextTowerDirectionAngle + 180);
                }
                Log.i(TAG, stagePrefix + "配置直线塔指引得出的上一基塔方向：" + currentLineTowerTaskData.getPreTowerDirectionAngle());
                isNextDirectionFixed = true;
                return;
            }
        } */

        if (fixNextTowerDirectionStageStartTime == 0) {
            peiWangNavSetting.setDetectFlag(3);
            needArrows = true;
            AiriaThreadPoolManager.execute(new Runnable() {
                @Override
                public void run() {
                    try {
                        // TODO: 2023/10/24 临时从 2000改为 500
                        Thread.sleep(500);
                    } catch (InterruptedException e) {
                        e.printStackTrace();
                    }
                    PeiWangNavHandler.getInstance().handleManualHelpTypeSet(getManualType());
                }
            });
            fixNextTowerDirectionStageStartTime = System.currentTimeMillis();
            //识别下基塔进程初始化，默认添加当前识别的所有识别结果，后续则只添加导线结果
            fixNextTowerDirectionList = new ArrayList<>();
            fixNextTowerDirectionList.addAll(detectResults);
        }

        TowerShotStrategy strategy = peiWangNavHandler.getCurrentTowerShotStrategy();
        if (strategy != null && strategy.towerType == 1) {
            fixedNextTowerDirectionAngle = AiriaDroneStatus.getCopyDroneStatus().aircraftYaw;
            currentLineTowerTaskData.setNextTowerDirectionAngle(fixedNextTowerDirectionAngle);
            Log.i(TAG, stagePrefix + " 配置直线塔指引下一基塔方向 " + fixedNextTowerDirectionAngle);
            //配置直线塔计算上一基塔方向并赋值
            if (fixedNextTowerDirectionAngle >= 0) {
                currentLineTowerTaskData.setPreTowerDirectionAngle(fixedNextTowerDirectionAngle - 180);
            } else {
                currentLineTowerTaskData.setPreTowerDirectionAngle(fixedNextTowerDirectionAngle + 180);
            }
            Log.i(TAG, stagePrefix + "配置直线塔指引得出的上一基塔方向：" + currentLineTowerTaskData.getPreTowerDirectionAngle());
            isNextDirectionFixed = true;
            return;
        }

        //终端塔直接以当前塔方向作为下基塔方向，不再继续识别了
        if (lastTower(towerAttrBean)) {
            fixedNextTowerDirectionAngle = AiriaDroneStatus.getCopyDroneStatus().aircraftYaw;
            currentLineTowerTaskData.setNextTowerDirectionAngle(fixedNextTowerDirectionAngle);
            Log.i(TAG, stagePrefix + " 配置终端塔指引下一基塔方向 " + fixedNextTowerDirectionAngle);
            //配置终端塔计算上一基塔方向并赋值
            if (fixedNextTowerDirectionAngle >= 0) {
                currentLineTowerTaskData.setPreTowerDirectionAngle(fixedNextTowerDirectionAngle - 180);
            } else {
                currentLineTowerTaskData.setPreTowerDirectionAngle(fixedNextTowerDirectionAngle + 180);
            }
            Log.i(TAG, stagePrefix + "配置终端塔指引得出的上一基塔方向：" + currentLineTowerTaskData.getPreTowerDirectionAngle());
            isNextDirectionFixed = true;
            return;
        }
        List<Result> result_keyPoints = null;
        hover();
        //筛选出关键点
        if (strategy != null && strategy.towerType > 1) {
            for (Result result : detectResults) {
                if (result.label == 22 && result.iskeyPoint) {
                    if (result_keyPoints == null) {
                        result_keyPoints = new ArrayList<>();
                    }
                    result_keyPoints.add(result);
                }
            }
            //过滤掉没有平行方向的关键点方向
            if (result_keyPoints != null && result_keyPoints.size() > 1) {
                fixNextTowerDirectionKeyPointValid = true;
                for (int y = 0; y < result_keyPoints.size(); y++) {
                    if (getCloseAngleCount(result_keyPoints.get(y).slopeDegree, Key_Point_Angle_Tolerance, result_keyPoints) < 2) {
                        Log.i(TAG, stagePrefix + "移除孤点方向" + result_keyPoints.get(y));
                        result_keyPoints.remove(y);
                        y--;
                    }
                }
            }
        }
        stagePrefix = stageDescription() + " 关键点定下塔朝向阶段 ";
        //非首塔情况直接根据两点计算上一基塔方向并赋值
        if (currentLineTowerTaskData.getPreTowerDirectionAngle() < -199 && !firstTower()) {
            currentLineTowerTaskData.setPreTowerDirectionAngle(getTowerToPreDirection());
            Log.i(TAG, stagePrefix + " 非首塔设定上一基塔方向0：" + currentLineTowerTaskData.getPreTowerDirectionAngle());
        }
        Double outAngle = getOutAngle(result_keyPoints);
        //识别出悬式绝缘子，并且未设置过上一基杆塔方向,通过识别设置上一基杆塔方向
        if (outAngle != null && currentLineTowerTaskData.getPreTowerDirectionAngle() < -199) {
            double preTmpAngle = -200;
            for (int i = 0; i < nextTowerDirectionSlopDegreeList.size(); i++) {
                if (preTmpAngle < -199) {
                    preTmpAngle = nextTowerDirectionSlopDegreeList.get(i);
                } else {
                    preTmpAngle = getCloserAngle(preTmpAngle, nextTowerDirectionSlopDegreeList.get(i), -90);
                }
            }
            if (preTmpAngle > 0) {
                preTmpAngle = preTmpAngle - 180;
            }
            Log.i(TAG, stagePrefix + "关键点方向得出的上一基塔方向：" + getDirectionFromSlopAngle(preTmpAngle) + "，依据角度" + preTmpAngle);
            currentLineTowerTaskData.setPreTowerDirectionAngle(getDirectionFromSlopAngle(preTmpAngle));
        }
        //人工指引下一基杆塔方向，有两种情况：一是非直线塔无绝缘子导向，二是存在分叉线需要画出即将要飞的方向
        if (manualTargetDirectionData != null && manualTargetDirectionData.endTime > System.currentTimeMillis()) {
            fixedNextTowerDirectionAngle = getDirectionFromSlopAngle(manualTargetDirectionData.slopDegree);
            Log.i(TAG, stagePrefix + " 得到了人工指引下一基塔方向 " + fixedNextTowerDirectionAngle + "，夹角" + manualTargetDirectionData.slopDegree);
            currentLineTowerTaskData.setNextTowerDirectionAngle(fixedNextTowerDirectionAngle);
            if (currentLineTowerTaskData.getPreTowerDirectionAngle() < -199) {
                //首塔情况
                if (firstTower() || getTowerToPreDirection() == -200) {
                    //如果有悬式绝缘子（outAngle != null）但是并没有得出上一基塔方向，则认为入线为直线塔，
                    // 没有悬式绝缘子也认定为直线塔，所以用塔面向方向反方向作为上一基塔方向
                    if (fixedTowerFaceDirectionAngle >= 0) {
                        currentLineTowerTaskData.setPreTowerDirectionAngle(fixedTowerFaceDirectionAngle - 180);
                    } else {
                        currentLineTowerTaskData.setPreTowerDirectionAngle(fixedTowerFaceDirectionAngle + 180);
                    }
                    Log.i(TAG, stagePrefix + "人工指引得出的上一基塔方向：" + currentLineTowerTaskData.getPreTowerDirectionAngle());
                } else {
                    //非首塔情况直接根据两点计算出方向
                    currentLineTowerTaskData.setPreTowerDirectionAngle(getTowerToPreDirection());
                    Log.i(TAG, stagePrefix + " 非首塔设定上一基塔方向1：" + currentLineTowerTaskData.getPreTowerDirectionAngle());
                }
            }
            isNextDirectionFixed = true;
            peiWangNavSetting.setDetectFlag(0);
            peiWangNavHandler.uxNotifyClearTowerDirection();
            return;
        }
        if (needManualChooseDirection && !waitingNextDirectionConfirm) {
            hover();
            Log.i(TAG, stagePrefix + "提示需要手动选择前进方向");
            if (!USE_NO_CONFIRM_DIRECTION_MODE) {
                PeiWangNavHandler.getInstance().callForAlert(MaicroVoice.select_next_direction, "请确认或者划出飞行方向");
            }
            nextVoiceTime++;
            Log.i(TAG, stagePrefix + "请确认或者划出飞行方向,语音提示" + nextVoiceTime);
            return;
        }
        if (waitingNextDirectionConfirm) {
            // 预留4秒时间让用户确认
            if (System.currentTimeMillis() - waitingNextDirectionConfirmTime < 4_000) {
                Log.i(TAG, stagePrefix + "下一级塔方向等待确认：等待中");
            } else {
                waitingNextDirectionConfirm = false;
                Log.i(TAG, stagePrefix + "下一级塔方向等待确认：等待到时");
            }
            return;
        } else if (lstWaitingNextDirectionConfirm) {
            Log.i(TAG, stagePrefix + "下一级塔方向等待确认：已确认");
            lstWaitingNextDirectionConfirm = false;
            waitingNextDirectionConfirm = false;
            isNextDirectionFixed = true;
            peiWangNavHandler.uxNotifyClearTowerDirection();
            return;
        }
        //筛选导线框计算角度前，先预留500ms检测时间，然后提取在此期间识别到的导线框加入识别结果，避免因为一次结果导致导线框漏识别引起的通道方向错误
        if (System.currentTimeMillis() - fixNextTowerDirectionStageStartTime < 500) {
            boolean isContainsHead = false;
            for (int i = 0; i < fixNextTowerDirectionList.size(); i++) {
                if (fixNextTowerDirectionList.get(i).label == 6) {
                    isContainsHead = true;
                    break;
                }
            }
            for (int i = 0; i < detectResults.size(); i++) {
                //识别到导线添加
                if (detectResults.get(i).label == 60) {
                    fixNextTowerDirectionList.add(detectResults.get(i));
                }
                //若归集的识别结果里没有塔头则添加上
                if (!isContainsHead && detectResults.get(i).label == 6) {
                    fixNextTowerDirectionList.add(detectResults.get(i));
                }
            }
            return;
        }
        if (outAngle == null) {
            Log.i(TAG, stagePrefix + "上方关键点出口方向不确定,获取导线方向");
            outAngle = getOutDaoXianAngle(fixNextTowerDirectionList);
        }
        if (outAngle == null) {
            Log.i(TAG, stagePrefix + "上方关键点出口方向不确定");
            hover();
            //未得到过有效的方向并且也超过识别也了2s
            if (!fixNextTowerDirectionKeyPointValid && System.currentTimeMillis() - fixNextTowerDirectionStageStartTime > 2000) {
                fixedNextTowerDirectionAngle = AiriaDroneStatus.getDroneStatus().aircraftYaw;
                Log.w(TAG, stagePrefix + " 未能识别到关键点，使用当前机头方向为下一基塔方向 " + fixedNextTowerDirectionAngle);
                currentLineTowerTaskData.setNextTowerDirectionAngle(fixedNextTowerDirectionAngle);
                if (currentLineTowerTaskData.getPreTowerDirectionAngle() < -199) {
                    //首塔情况
                    if (firstTower() || getTowerToPreDirection() == -200) {
                        if (fixedNextTowerDirectionAngle >= 0) {
                            currentLineTowerTaskData.setPreTowerDirectionAngle(fixedNextTowerDirectionAngle - 180);
                        } else {
                            currentLineTowerTaskData.setPreTowerDirectionAngle(fixedNextTowerDirectionAngle + 180);
                        }
                        Log.i(TAG, stagePrefix + "未能识别到关键点，机头反方向得出的上一基塔方向：" + currentLineTowerTaskData.getPreTowerDirectionAngle());
                    } else {
                        //非首塔情况直接根据两点计算出方向
                        currentLineTowerTaskData.setPreTowerDirectionAngle(getTowerToPreDirection());
                        Log.i(TAG, stagePrefix + " 非首塔设定上一基塔方向2：" + currentLineTowerTaskData.getPreTowerDirectionAngle());
                    }
                }
                peiWangNavHandler.uxNotifyGetTowerDirection(Arrays.asList(90.0));
                proWaitingNextDirection();
                peiWangNavSetting.setDetectFlag(0);
            } else {
                //识别时间超过3s，提示语音
                if (System.currentTimeMillis() - fixNextTowerDirectionStageStartTime > TIME_FOR_NOTIFY_HELP) {
                    if (!USE_NO_CONFIRM_DIRECTION_MODE) {
                        PeiWangNavHandler.getInstance().callForAlert(MaicroVoice.select_next_direction, "请确认或者划出飞行方向");
                    }
                    nextVoiceTime++;
                    Log.i(TAG, stagePrefix + "请确认或者划出飞行方向,语音提示" + nextVoiceTime);
                    needManualChooseDirection = true;
                }
            }
        } else {
            if (fixedNextTowerDirectionAngle < -199) {
                Log.i(TAG, stagePrefix + "关键点方向与当前机头夹角有：" + nextTowerDirectionSlopDegreeList.toString());
                //远程模式直接得出最上方的角度为下基塔方向
                if (USE_NO_CONFIRM_DIRECTION_MODE) {
                    double tmpAngle = -200;
                    for (int i = 0; i < nextTowerDirectionSlopDegreeList.size(); i++) {
                        if (tmpAngle < -199) {
                            tmpAngle = nextTowerDirectionSlopDegreeList.get(i);
                        } else {
                            tmpAngle = getCloserAngle(tmpAngle, nextTowerDirectionSlopDegreeList.get(i), 90);
                        }
                    }
                    fixedNextTowerDirectionAngle = getDirectionFromSlopAngle(tmpAngle);
                    Log.i(TAG, stagePrefix + "关键点方向得出的下一基塔方向有：" + fixedNextTowerDirectionAngle + "，依据角度" + tmpAngle);
                    currentLineTowerTaskData.setNextTowerDirectionAngle(fixedNextTowerDirectionAngle);
                    if (currentLineTowerTaskData.getPreTowerDirectionAngle() < -199) {
                        //首塔情况
                        if (firstTower() || getTowerToPreDirection() == -200) {
                            //如果有悬式绝缘子（outAngle != null）但是并没有得出上一基塔方向，则认为入线为直线塔，
                            // 没有悬式绝缘子也认定为直线塔，所以用塔面向方向反方向作为上一基塔方向
                            if (fixedTowerFaceDirectionAngle >= 0) {
                                currentLineTowerTaskData.setPreTowerDirectionAngle(fixedTowerFaceDirectionAngle - 180);
                            } else {
                                currentLineTowerTaskData.setPreTowerDirectionAngle(fixedTowerFaceDirectionAngle + 180);
                            }
                            Log.i(TAG, stagePrefix + "塔面向得出的上一基塔方向：" + currentLineTowerTaskData.getPreTowerDirectionAngle());
                        } else {
                            //非首塔情况直接根据两点计算出方向
                            currentLineTowerTaskData.setPreTowerDirectionAngle(getTowerToPreDirection());
                            Log.i(TAG, stagePrefix + " 非首塔设定上一基塔方向3：" + currentLineTowerTaskData.getPreTowerDirectionAngle());
                        }
                    }
                    peiWangNavHandler.uxNotifyGetTowerDirection(Arrays.asList(tmpAngle));
                    peiWangNavSetting.setDetectFlag(0);
                    hover();
                    Log.i(TAG, stagePrefix + "下一级塔方向无需确认");
                    isNextDirectionFixed = true;
                    peiWangNavHandler.uxNotifyClearTowerDirection();
                    return;
                }
                if (nextTowerDirectionSlopDegreeList.size() > 2) {
                    hover();

                    if (!needManualChooseDirection) {
                        needManualChooseDirection = true;
                        Log.i(TAG, stagePrefix + "显示识别出的通道方向");
                        peiWangNavHandler.uxNotifyGetTowerDirection(nextTowerDirectionSlopDegreeList);
                    }
                } else {
                    //如果是支出塔并且非直线塔只识别出了一个方向，则需要人工辅助划出方向
                    if (!needManualChooseDirection) {
                        if (strategy != null && Arrays.toString(strategy.attribute_types).contains("3")) {
                            needManualChooseDirection = true;
                            Log.i(TAG, stagePrefix + "显示识别出的通道方向");
                            peiWangNavHandler.uxNotifyGetTowerDirection(nextTowerDirectionSlopDegreeList);
                            return;
                        }
                    }
                    double tmpAngle = -200;
                    for (int i = 0; i < nextTowerDirectionSlopDegreeList.size(); i++) {
                        if (tmpAngle < -199) {
                            tmpAngle = nextTowerDirectionSlopDegreeList.get(i);
                        } else {
                            tmpAngle = getCloserAngle(tmpAngle, nextTowerDirectionSlopDegreeList.get(i), 90);
                        }
                    }
                    if (tmpAngle < 0) {
                        tmpAngle = tmpAngle + 180;
                    }
                    fixedNextTowerDirectionAngle = getDirectionFromSlopAngle(tmpAngle);
                    Log.i(TAG, stagePrefix + "关键点方向得出的下一基塔方向有：" + fixedNextTowerDirectionAngle + "，依据角度" + tmpAngle);
                    currentLineTowerTaskData.setNextTowerDirectionAngle(fixedNextTowerDirectionAngle);
                    if (currentLineTowerTaskData.getPreTowerDirectionAngle() < -199) {
                        //首塔情况
                        if (firstTower() || getTowerToPreDirection() == -200) {
                            //如果有悬式绝缘子（outAngle != null）但是并没有得出上一基塔方向，则认为入线为直线塔，
                            // 没有悬式绝缘子也认定为直线塔，所以用塔面向方向反方向作为上一基塔方向
                            if (fixedTowerFaceDirectionAngle >= 0) {
                                currentLineTowerTaskData.setPreTowerDirectionAngle(fixedTowerFaceDirectionAngle - 180);
                            } else {
                                currentLineTowerTaskData.setPreTowerDirectionAngle(fixedTowerFaceDirectionAngle + 180);
                            }
                            Log.i(TAG, stagePrefix + "塔面向得出的上一基塔方向：" + currentLineTowerTaskData.getPreTowerDirectionAngle());
                        } else {
                            //非首塔情况直接根据两点计算出方向
                            currentLineTowerTaskData.setPreTowerDirectionAngle(getTowerToPreDirection());
                            Log.i(TAG, stagePrefix + " 非首塔设定上一基塔方向3：" + currentLineTowerTaskData.getPreTowerDirectionAngle());
                        }
                    }
                    peiWangNavHandler.uxNotifyGetTowerDirection(Arrays.asList(tmpAngle));
                    proWaitingNextDirection();
                    peiWangNavSetting.setDetectFlag(0);
                    hover();
                }
            }
        }
    }

    private void fixParamTowerHead() {
        if (!isHeightEnoughForShot || isNextDirectionFixed) {
            return;
        }
        PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged("识别计算前进方向阶段");
        int currentIndex = currentLineTowerTaskData.getParamLineTowerDataList().get(currentLineTowerTaskData.getCurrentTowerIndex()).getIndex();
        int nextIndex = currentIndex + 1; // 默认升序
        if (currentLineTowerTaskData.getCurrentTowerIndex() < currentLineTowerTaskData.getParamLineTowerDataList().size() - 1) {
            nextIndex = currentLineTowerTaskData.getParamLineTowerDataList().get(currentLineTowerTaskData.getCurrentTowerIndex() + 1).getIndex();
        }
        boolean isTowerIncrease = nextIndex > currentIndex;
        double targetLat = Double.parseDouble(currentLineTowerTaskData.getParamLineTowerDataList().get(currentLineTowerTaskData.getCurrentTowerIndex()).getTowerLat());
        double targetLon = Double.parseDouble(currentLineTowerTaskData.getParamLineTowerDataList().get(currentLineTowerTaskData.getCurrentTowerIndex()).getTowerLon());
        if (currentIndex == 0) {
            if (isTowerIncrease) {
                double nextTargetLat = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(currentIndex + 1).getTowerLat());
                double nextTargetLon = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(currentIndex + 1).getTowerLon());
                double forwardDirectionAngle = WayPointKit.getA(targetLat, targetLon, nextTargetLat, nextTargetLon);
                currentLineTowerTaskData.setNextTowerDirectionAngle(forwardDirectionAngle);
                Log.i(TAG, stagePrefix + " 飞机前侧导线机头角度：" + currentLineTowerTaskData.getNextTowerDirectionAngle());
                double backwardDirectionAngle = currentLineTowerTaskData.getNextTowerDirectionAngle() >= 0 ? currentLineTowerTaskData.getNextTowerDirectionAngle() - 180 : currentLineTowerTaskData.getNextTowerDirectionAngle() + 180;
                currentLineTowerTaskData.setPreTowerDirectionAngle(backwardDirectionAngle);
                Log.i(TAG, stagePrefix + " 飞机后侧导线机头角度：" + currentLineTowerTaskData.getPreTowerDirectionAngle());
            } else {
                double preTargetLat = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(currentIndex + 1).getTowerLat());
                double preTargetLon = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(currentIndex + 1).getTowerLon());
                double backwardDirectionAngle = WayPointKit.getA(targetLat, targetLon, preTargetLat, preTargetLon);
                currentLineTowerTaskData.setPreTowerDirectionAngle(backwardDirectionAngle);
                Log.i(TAG, stagePrefix + " 飞机后侧导线机头角度：" + currentLineTowerTaskData.getPreTowerDirectionAngle());

                double forwardDirectionAngle = currentLineTowerTaskData.getPreTowerDirectionAngle() >= 0 ? currentLineTowerTaskData.getPreTowerDirectionAngle() - 180 : currentLineTowerTaskData.getPreTowerDirectionAngle() + 180;
                currentLineTowerTaskData.setNextTowerDirectionAngle(forwardDirectionAngle);
                Log.i(TAG, stagePrefix + " 飞机前侧导线机头角度：" + currentLineTowerTaskData.getNextTowerDirectionAngle());
            }
        } else if (currentIndex == LineParamData.getInstance().getLineTowerDataList().size() - 1) {
            if (isTowerIncrease) {
                double preTargetLat = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(currentIndex - 1).getTowerLat());
                double preTargetLon = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(currentIndex - 1).getTowerLon());
                double backwardDirectionAngle = WayPointKit.getA(targetLat, targetLon, preTargetLat, preTargetLon);
                currentLineTowerTaskData.setPreTowerDirectionAngle(backwardDirectionAngle);
                Log.i(TAG, stagePrefix + " 飞机后侧导线机头角度：" + currentLineTowerTaskData.getPreTowerDirectionAngle());
                double forwardDirectionAngle = currentLineTowerTaskData.getPreTowerDirectionAngle() >= 0 ? currentLineTowerTaskData.getPreTowerDirectionAngle() - 180 : currentLineTowerTaskData.getPreTowerDirectionAngle() + 180;
                currentLineTowerTaskData.setNextTowerDirectionAngle(forwardDirectionAngle);
                Log.i(TAG, stagePrefix + " 飞机前侧导线机头角度：" + currentLineTowerTaskData.getNextTowerDirectionAngle());
            } else {
                double nextTargetLat = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(currentIndex - 1).getTowerLat());
                double nextTargetLon = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(currentIndex - 1).getTowerLon());
                double forwardDirectionAngle = WayPointKit.getA(targetLat, targetLon, nextTargetLat, nextTargetLon);
                currentLineTowerTaskData.setNextTowerDirectionAngle(forwardDirectionAngle);
                Log.i(TAG, stagePrefix + " 飞机前侧导线机头角度：" + currentLineTowerTaskData.getNextTowerDirectionAngle());
                double backwardDirectionAngle = currentLineTowerTaskData.getNextTowerDirectionAngle() >= 0 ? currentLineTowerTaskData.getNextTowerDirectionAngle() - 180 : currentLineTowerTaskData.getNextTowerDirectionAngle() + 180;
                currentLineTowerTaskData.setPreTowerDirectionAngle(backwardDirectionAngle);
                Log.i(TAG, stagePrefix + " 飞机后侧导线机头角度：" + currentLineTowerTaskData.getPreTowerDirectionAngle());
            }
        } else {
            double preTargetLat = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(isTowerIncrease ? currentIndex - 1 : currentIndex + 1).getTowerLat());
            double preTargetLon = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(isTowerIncrease ? currentIndex - 1 : currentIndex + 1).getTowerLon());
            double nextTargetLat = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(isTowerIncrease ? currentIndex + 1 : currentIndex - 1).getTowerLat());
            double nextTargetLon = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(isTowerIncrease ? currentIndex + 1 : currentIndex - 1).getTowerLon());
            Log.i(TAG, stagePrefix + " preTargetLat:" + preTargetLat + " preTargetLon:" + preTargetLon);
            Log.i(TAG, stagePrefix + " targetLat:" + targetLat + " targetLon:" + targetLon);
            Log.i(TAG, stagePrefix + " nextTargetLat" + nextTargetLat + "nextTargetLon:" + nextTargetLon);
            double forwardDirectionAngle = WayPointKit.getA(targetLat, targetLon, nextTargetLat, nextTargetLon);
            currentLineTowerTaskData.setNextTowerDirectionAngle(forwardDirectionAngle);
            Log.i(TAG, stagePrefix + " 飞机前侧导线机头角度：" + currentLineTowerTaskData.getNextTowerDirectionAngle());
            double backwardDirectionAngle = WayPointKit.getA(targetLat, targetLon, preTargetLat, preTargetLon);
            currentLineTowerTaskData.setPreTowerDirectionAngle(backwardDirectionAngle);
            Log.i(TAG, stagePrefix + " 飞机后侧导线机头角度：" + currentLineTowerTaskData.getPreTowerDirectionAngle());
        }
        isNextDirectionFixed = true;
        isNextTowerLineDirectionFixed = true;
    }

    private void fixTowerHeadFromeTowerPointData() {
        if (!isHeightEnoughForShot || isNextDirectionFixed) {
            return;
        }
        PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged("识别计算前进方向阶段");
        int currentIndex = currentLineTowerTaskData.getCurrentTaskTowerIndex();
        int nextIndex = currentIndex + 1; // 默认升序
        boolean isTowerIncrease = nextIndex > currentIndex;
        double targetLat = Double.parseDouble(currentLineTowerTaskData.getTotalTaskTowerPointDataList().get(currentIndex).getTowerLat());
        double targetLon = Double.parseDouble(currentLineTowerTaskData.getTotalTaskTowerPointDataList().get(currentIndex).getTowerLon());
        if (currentIndex == 0) {
            if (isTowerIncrease) {
                double nextTargetLat = Double.parseDouble(currentLineTowerTaskData.getTotalTaskTowerPointDataList().get(currentIndex + 1).getTowerLat());
                double nextTargetLon = Double.parseDouble(currentLineTowerTaskData.getTotalTaskTowerPointDataList().get(currentIndex + 1).getTowerLon());
                double forwardDirectionAngle = WayPointKit.getA(targetLat, targetLon, nextTargetLat, nextTargetLon);
                currentLineTowerTaskData.setNextTowerDirectionAngle(forwardDirectionAngle);
                Log.i(TAG, stagePrefix + " 飞机前侧导线机头角度：" + currentLineTowerTaskData.getNextTowerDirectionAngle());
                double backwardDirectionAngle = currentLineTowerTaskData.getNextTowerDirectionAngle() >= 0 ? currentLineTowerTaskData.getNextTowerDirectionAngle() - 180 : currentLineTowerTaskData.getNextTowerDirectionAngle() + 180;
                currentLineTowerTaskData.setPreTowerDirectionAngle(backwardDirectionAngle);
                Log.i(TAG, stagePrefix + " 飞机后侧导线机头角度：" + currentLineTowerTaskData.getPreTowerDirectionAngle());
            }
        } else if (currentIndex > 0 && currentIndex < currentLineTowerTaskData.getTotalTaskTowerPointDataList().size() - 1) {
            double preTargetLat = Double.parseDouble(currentLineTowerTaskData.getTotalTaskTowerPointDataList().get(isTowerIncrease ? currentIndex - 1 : currentIndex + 1).getTowerLat());
            double preTargetLon = Double.parseDouble(currentLineTowerTaskData.getTotalTaskTowerPointDataList().get(isTowerIncrease ? currentIndex - 1 : currentIndex + 1).getTowerLon());
            double nextTargetLat = Double.parseDouble(currentLineTowerTaskData.getTotalTaskTowerPointDataList().get(isTowerIncrease ? currentIndex + 1 : currentIndex - 1).getTowerLat());
            double nextTargetLon = Double.parseDouble(currentLineTowerTaskData.getTotalTaskTowerPointDataList().get(isTowerIncrease ? currentIndex + 1 : currentIndex - 1).getTowerLon());
            Log.i(TAG, stagePrefix + " preTargetLat:" + preTargetLat + " preTargetLon:" + preTargetLon);
            Log.i(TAG, stagePrefix + " targetLat:" + targetLat + " targetLon:" + targetLon);
            Log.i(TAG, stagePrefix + " nextTargetLat" + nextTargetLat + "nextTargetLon:" + nextTargetLon);
            double forwardDirectionAngle = WayPointKit.getA(targetLat, targetLon, nextTargetLat, nextTargetLon);
            currentLineTowerTaskData.setNextTowerDirectionAngle(forwardDirectionAngle);
            Log.i(TAG, stagePrefix + " 飞机前侧导线机头角度：" + currentLineTowerTaskData.getNextTowerDirectionAngle());
            double backwardDirectionAngle = WayPointKit.getA(targetLat, targetLon, preTargetLat, preTargetLon);
            currentLineTowerTaskData.setPreTowerDirectionAngle(backwardDirectionAngle);
            Log.i(TAG, stagePrefix + " 飞机后侧导线机头角度：" + currentLineTowerTaskData.getPreTowerDirectionAngle());
        }
        isNextDirectionFixed = true;
        isNextTowerLineDirectionFixed = true;
    }

    private void setNextTowerDirectionSlopDegreeList() {
        Log.i(TAG, stagePrefix + "nextTowerDirectionSlopDegreeList:" + GsonUtil.getJsonString(nextTowerDirectionSlopDegreeList));
        for (int i = 0; i < nextTowerDirectionSlopDegreeList.size(); i++) {
            if (nextTowerDirectionSlopDegreeList.get(i) < 0) {
                nextTowerDirectionSlopDegreeList.remove(i);
                i--;
            }
        }
        List<Double> nextTowerDirectionAngleList = new ArrayList<>();
        for (int i = 0; i < nextTowerDirectionSlopDegreeList.size(); i++) {
            Log.i(TAG, stagePrefix + "下一基塔方向的机头航向角度 " + i + " :" + getDirectionFromSlopAngle(nextTowerDirectionSlopDegreeList.get(i)) + "依据角度：" + nextTowerDirectionSlopDegreeList.get(i));
            nextTowerDirectionAngleList.add(getDirectionFromSlopAngle(nextTowerDirectionSlopDegreeList.get(i)));
        }
        Log.i(TAG, stagePrefix + "nextTowerDirectionAngleList:" + GsonUtil.getJsonString(nextTowerDirectionAngleList));
        currentLineTowerTaskData.setNextTowerDirectionAngleList(nextTowerDirectionAngleList);
    }

    private void proWaitingNextDirection() {
        Log.i(TAG, stagePrefix + "下一级塔方向等待确认：开始等待");
        waitingNextDirectionConfirm = true;
        lstWaitingNextDirectionConfirm = true;
        if (!USE_NO_CONFIRM_DIRECTION_MODE) {
            PeiWangNavHandler.getInstance().callForAlert(MaicroVoice.select_next_direction, "请确认或者划出飞行方向");
        }
        waitingNextDirectionConfirmTime = System.currentTimeMillis();
        nextVoiceTime++;
        Log.i(TAG, stagePrefix + "请确认或者划出飞行方向,语音提示" + nextVoiceTime);
    }

    private Double getOutAngle(List<Result> keypointResults) {
        if (keypointResults == null || keypointResults.size() < 2) {
            return null;
        }
        List<Double> angleList = new ArrayList<>();
        for (int i = 0; i < keypointResults.size(); i++) {
            Result keypointResult = keypointResults.get(i);
            if (keypointResult.iskeyPoint) {
                angleList.add(keypointResult.slopeDegree);
            }
        }
        nextTowerDirectionSlopDegreeList.clear();
        int tolerance = 40;
        if (angleList.size() > 1) {
            for (int i = 0; i < angleList.size(); i++) {
                if (!containsSameAngle(angleList.get(i), nextTowerDirectionSlopDegreeList)) {
                    if (getCloseAngleCount(angleList.get(i), Key_Point_Angle_Tolerance, keypointResults) > 1) {
                        double betterAngle = getBestAngle(angleList.get(i), Key_Point_Angle_Tolerance, keypointResults);
                        if (!containsSameAngle(betterAngle, nextTowerDirectionSlopDegreeList)) {
                            if (firstTower() || (betterAngle > -tolerance || betterAngle < (-180 + tolerance))) {
                                nextTowerDirectionSlopDegreeList.add(betterAngle);
                                Log.i(TAG, stagePrefix + "角度" + betterAngle + "加入归集");
                            } else {
                                Log.i(TAG, stagePrefix + "角度" + betterAngle + "过滤来向");
                            }
                        } else {
                            Log.i(TAG, stagePrefix + "平均后角度" + betterAngle + "已归集过");
                        }
                    }
                } else {
                    Log.i(TAG, stagePrefix + "角度" + angleList.get(i) + "已归集过");
                }
            }
        }
        if (!nextTowerDirectionSlopDegreeList.isEmpty()) {
            Log.i(TAG, stagePrefix + "角度归集：" + GsonUtil.getJsonString(nextTowerDirectionSlopDegreeList));
            return nextTowerDirectionSlopDegreeList.get(0);
        }
        return null;
    }

    /**
     * 获取导线方向
     *
     * @param detectResults 导线识别结果
     * @return
     */
    private Double getOutDaoXianAngle(List<Result> detectResults) {
        List<Result> daoxianResultList = new ArrayList<>();
        nextTowerDirectionSlopDegreeList.clear();
        Result towerHeadResult = null;
        for (Result item : detectResults) {
            if (item.getLabel() == 6 &&
                    (towerHeadResult == null || item.notOnEdgeAndCloserToBottomThan(towerHeadResult, width))) {
                towerHeadResult = item;
            }
        }
        Log.i(TAG, stagePrefix + " getOutDaoXianAngle " + (towerHeadResult == null ? "未识别到塔头，" : ("识别到塔头:" + towerHeadResult)));
        if (towerHeadResult != null) {
            Result preDaoxianResult = null;
            for (Result item : detectResults) {
                if (item.getLabel() == 60 && daoxianValid(towerHeadResult, item)) {
                    daoxianResultList.add(item);
                    //入线导线识别框在塔头的下方并且偏下方的导线框即入线框
                    if (item.getCenterY() >= towerHeadResult.getCenterY() && (preDaoxianResult == null || item.getCenterY() > preDaoxianResult.getCenterY())) {
                        preDaoxianResult = item;
                    }
                }
            }
            if (preDaoxianResult != null) {
                // 根据塔头框和导线框计算上基塔方向
                double angle = Math.toDegrees(Math.atan2(towerHeadResult.getCenterY() - preDaoxianResult.getCenterY(),
                        preDaoxianResult.getCenterX() - towerHeadResult.getCenterX()));
                double temp = DegreeConvertUtil.slopDegree2UavDegree(angle);
                Log.i(TAG, String.format("%s 导线框定上基塔方向, angle：%s, temp：%s", stagePrefix, angle, temp));
                double currentYaw = AiriaDroneStatus.getDroneStatus().aircraftYaw;
                Log.i(TAG, String.format("%s 导线框定上基塔方向, currentYaw：%s", stagePrefix, currentYaw));
                fixedTowerPreDirectionAngle = DegreeConvertUtil.toMinus180To0To180(currentYaw + temp);
                Log.i(TAG, String.format("%s 导线框定上基塔方向, 方向：%s, 选中塔头：%s, 导线：%s", stagePrefix, fixedTowerPreDirectionAngle, towerHeadResult, preDaoxianResult));
                if (currentLineTowerTaskData.getPreTowerDirectionAngle() < -199) {
                    currentLineTowerTaskData.setPreTowerDirectionAngle(fixedTowerPreDirectionAngle);
                    Log.i(TAG, String.format("%s 导线框定上基塔方向, 设定方向：%s", stagePrefix, fixedTowerPreDirectionAngle));
                }
                //移除入线导线识别框
                daoxianResultList.remove(preDaoxianResult);
            }
            if (daoxianResultList.size() > 1) {
                for (int i = 0; i < daoxianResultList.size(); i++) {
                    Result daoxianResult = daoxianResultList.get(i);
                    if (isInnerResult(daoxianResult, daoxianResultList)) {
                        Log.i(TAG, stagePrefix + "导线框定下基塔方向 移除包含导线框：" + daoxianResultList.get(i));
                        daoxianResultList.remove(i);
                        i--;
                    }
                }
            }
            if (!daoxianResultList.isEmpty()) {
                int tolerance = 40;
                for (int i = 0; i < daoxianResultList.size(); i++) {
                    Result daoxianResult = daoxianResultList.get(i);
                    //angle角度值为右侧为0°，逆时针旋转一圈，x轴正方向0，y轴正方向90，x轴负方向180，y轴负方向-90
                    double angle = Math.toDegrees(Math.atan2(towerHeadResult.getCenterY() - daoxianResult.getCenterY(),
                            daoxianResult.getCenterX() - towerHeadResult.getCenterX()));
                    double temp = DegreeConvertUtil.slopDegree2UavDegree(angle);
                    Log.i(TAG, String.format("%s 导线框定下基塔方向, angle：%s, temp：%s", stagePrefix, angle, temp));
                    double currentYaw = AiriaDroneStatus.getDroneStatus().aircraftYaw;
                    double nextDirectionAngle = DegreeConvertUtil.toMinus180To0To180(currentYaw + temp);
                    Log.i(TAG, String.format("%s 导线框定下基塔方向, 方向：%s, 当前机头方向：%s, 选中塔头：%s, 导线：%s", stagePrefix, nextDirectionAngle, currentYaw, towerHeadResult, daoxianResult));
                    if (!containsSameAngle(angle, nextTowerDirectionSlopDegreeList)) {
                        if (firstTower() || (angle > -tolerance || angle < (-180 + tolerance))) {
                            nextTowerDirectionSlopDegreeList.add(angle);
                            Log.i(TAG, stagePrefix + "角度" + angle + "加入归集");
                        } else {
                            Log.i(TAG, stagePrefix + "角度" + angle + "过滤来向");
                        }
                    } else {
                        Log.i(TAG, stagePrefix + "平均后角度" + angle + "已归集过");
                    }
                }
            }
        }
        if (!nextTowerDirectionSlopDegreeList.isEmpty()) {
            Log.i(TAG, stagePrefix + " 导线框定下基塔方向 角度归集：" + GsonUtil.getJsonString(nextTowerDirectionSlopDegreeList));
            return nextTowerDirectionSlopDegreeList.get(0);
        }
        return null;
    }

    /**
     * 列表中是否包含该识别结果
     *
     * @param result  识别目标
     * @param results 识别列表
     * @return
     */
    private boolean isInnerResult(Result result, List<Result> results) {
        if (results == null || results.isEmpty()) {
            return false;
        }
        for (int i = 0; i < results.size(); i++) {
            Result result1 = results.get(i);
            if (result1.x1 <= result.x1 && result1.x2 >= result.x2 &&
                    result1.y1 <= result.y1 && result1.y2 >= result.y2 &&
                    (result1.getWidth() > result.getWidth() || result1.getHeight() > result.getHeight())) {
                return true;
            }
        }

        return false;
    }

    private boolean containsSameAngle(double angle, List<Double> angleList) {
        if (angleList == null || angleList.isEmpty()) {
            return false;
        }
        for (Double a : angleList) {
            if (Math.abs(getFixedIncludedAngle(a - angle)) < Key_Point_Angle_Tolerance) {
                return true;
            }
        }
        return false;
    }


    private long lstHitcenterJueYuanZiTime = -1L;
    private int hitcenterJueYuanZiCount = 0;

    /**
     * 是否到达中间绝缘子最大值（部分杆塔，杆子会超出横担许多，此时需要用中间绝缘子来进行判断以降低风险）
     *
     * @return
     */
    private boolean reachCenterJueYuanZiLimit(@Nullable Result centerJueYuanZiTarget) {
        if (centerJueYuanZiTarget == null || hitcenterJueYuanZiCount > 2) {
            return false;
        }
        float centerJueYuanZiSize = Math.max(centerJueYuanZiTarget.getWidth(), centerJueYuanZiTarget.getHeight());
        Log.i(TAG, "reach centerJueYuanZi limit: " + centerJueYuanZiSize);
        int maxSize = 30;
        if (centerJueYuanZiTarget.label == 2) {
            maxSize = 40;
        }
        maxSize = 100;
        if (centerJueYuanZiSize > maxSize) {
            long crtTime = System.currentTimeMillis();
            if (crtTime - lstHitcenterJueYuanZiTime > 1000L) {
                hitcenterJueYuanZiCount = 0;
                Log.i(TAG, "reach centerJueYuanZi limit, reset hit count");
            }
            lstHitcenterJueYuanZiTime = crtTime;
            hitcenterJueYuanZiCount++;
            if (hitcenterJueYuanZiCount > 2) {
                Log.i(TAG, "reach centerJueYuanZi limit, ok: " + centerJueYuanZiSize);
                Log.i(TAG, stagePrefix + " 已到达绝缘子限值，无法继续下降");
                //ToastUtils.setResultToToast("已到达绝缘子限值，无法继续下降");
                return true;
            }
        }
        return false;
    }

    private @Nullable Result filterCenterJueYuanZiResult(@NonNull Result towerHeadResult, @NonNull List<Result> detectResults) {
        Result centerJueYuanZiResult = null;
        for (Result item : detectResults) {
            if (item == null) continue;
            if (item.label == 2 || item.label == 42) {
                if (Math.abs(item.getCenterX() - towerHeadResult.getCenterX()) < 0.25 * towerHeadResult.getWidth() && Math.abs(item.getCenterY() - towerHeadResult.getCenterY()) < 0.7 * towerHeadResult.getHeight()) {
                    if (centerJueYuanZiResult == null) {
                        centerJueYuanZiResult = item;
                    } else if (Math.max(centerJueYuanZiResult.getWidth(), centerJueYuanZiResult.getHeight()) <
                            (Math.max(item.getWidth(), item.getHeight()))) {
                        centerJueYuanZiResult = item;
                    }
                }
            }
        }
        return centerJueYuanZiResult;
    }

    private @Nullable Result filterGantouResult(@NonNull Result towerHeadResult, @NonNull List<Result> detectResults) {
        Result gantouResult = null;
        for (Result item : detectResults) {
            if (item.label == 15 || item.label == 16) {
                //24-6-14 移除杆头与塔头的范围限制
                if (/*gantouInTatou(item, towerHeadResult) &&*/
                        (gantouResult == null || getGantouSize(item) > getGantouSize(gantouResult))) {
                    gantouResult = item;
                }
            }
        }
        return gantouResult;
    }

    private long lstHitGantouTime = -1L;
    private int hitGantouCount = 0;

    /**
     * 是否到达杆头限度（部分杆塔，杆子会超出横担许多，此时需要用杆头来进行判断以降低风险）
     *
     * @return
     */
    private boolean reachGantouLimit(@Nullable Result gantouTarget) {
        if (gantouTarget == null) {
            return false;
        }
        float gantouSize = getGantouSize(gantouTarget);
        Log.i(TAG, stagePrefix + "reach gantou limit: " + gantouSize);
        if (gantouSize > poleHeadMaxWidth) {
            long crtTime = System.currentTimeMillis();
            if (crtTime - lstHitGantouTime > 1000L) {
                hitGantouCount = 0;
                Log.i(TAG, stagePrefix + "reach gantou limit, reset hit count");
            }
            lstHitGantouTime = crtTime;
            hitGantouCount++;
            if (hitGantouCount > 2) {
                Log.i(TAG, stagePrefix + "reach gantou limit, ok: " + gantouSize);
                Log.i(TAG, stagePrefix + " 已到达杆头限值，无法继续下降");
                //ToastUtils.setResultToToast("已到达杆头限值，无法继续下降");
                return true;
            }
        }
        return false;
    }

    private long lstHitObstacleTime = 0l;
    private int hitObstacleCount = 0;

    /**
     * 是否到达下避障限度（保证下降过程的安全）
     */
    private boolean reachDownObstLimit() {
        float downwardObstacleDistance = peiWangNavHandler.getObstacleDistance(PeiWangNavHandler.OBSTACLE_DIRECTION_DOWNWARD);
        Log.i(TAG, "reachDownObstLimit downwardObstacleDistance:" + downwardObstacleDistance);
        if (downwardObstacleDistance < 0) {
            return false;
        }
        double downwardBreakDistance = 0;
        if (AiriaDroneStatus.getDroneStatus().perceptionInfo.isDownwardObstacleAvoidanceEnabled()) {
            downwardBreakDistance = AiriaDroneStatus.getDroneStatus().perceptionInfo.getDownwardObstacleAvoidanceBrakingDistance();
        }
        Log.i(TAG, "reachDownObstLimit downwardBreakDistance:" + downwardBreakDistance + ";downObstacleTolerate:" + downObstacleTolerate);
        //下视避障距离+1是由于超过刹停距离1米内（刹停2米，大约2.8米）就飞不动了,下视刹停距离范围0.5-2
        downObstacleTolerate = Math.max(downwardBreakDistance + 1, downObstacleTolerate);
        if (downwardObstacleDistance < downObstacleTolerate) {
            long crtTime = System.currentTimeMillis();
            if (crtTime - lstHitObstacleTime > 1000L) {
                hitObstacleCount = 0;
                Log.i(TAG, stagePrefix + "reach downObstacle limit, reset hit count");
            }
            lstHitObstacleTime = crtTime;
            hitObstacleCount++;
            Log.i(TAG, stagePrefix + "reach downObstacle limit, hit count:" + hitObstacleCount);
            if (hitObstacleCount > 5) {
                Log.i(TAG, stagePrefix + "reach downObstacle limit, ok:  limit=" + downObstacleTolerate + ", detectDistance=" + downwardObstacleDistance);
                Log.i(TAG, stagePrefix + " 已到达避障限值，无法继续下降");
                //ToastUtils.setResultToToast("已到达避障限值，无法继续下降");
                return true;
            }
        }
        return false;
    }

    /**
     * 杆头是否在塔头框内
     *
     * @return
     */
    private boolean gantouInTatou(@NonNull Result gantou, @NonNull Result tatou) {
        return (gantou.x1 > tatou.x1 && gantou.x2 < tatou.x2 &&
                gantou.y1 > tatou.y1 && gantou.y2 < tatou.y2);
    }

    private float getGantouSize(@NonNull Result target) {
        return Math.max(target.getWidth(), target.getHeight());
    }

    private HashMap<Integer, Result> tempMap = new HashMap<>();
    private List<Result> tempList = new ArrayList<>();

    private void filterResult(List<Result> results, int width, int height, boolean preferBottomResult) {
        Log.d(TAG, stagePrefix + String.format(" 过滤result, 是否偏向于底部的result: %s, 开始: %s", preferBottomResult, results));
        tempMap.clear();
        Result manualSetResult = null;
        for (Result item : results) {
            boolean towerHead = (item.label == 6);
            if (towerHead) {
                // [  0,  1,   2,   3]
                // [0, 60, 120, 180, 220]
                int dang = (int) ((item.getCenterX() - (width / 2F)) / 100);
                // 专注于前进方向上的塔，另可找不到塔也不找错塔
                /*if (Math.abs(dang) > 3 && !item.isManualSet) {
                    Log.d(TAG, String.format("filter dang: far away from center y, ignore"));
                    continue;
                }*/
                if (dang > 3) {
                    dang = 4;
                } else if (dang < -3) {
                    dang = -4;
                }
                //Log.d(TAG, String.format("filter dang: %s, tower head: %s", dang, towerHead));
                if (item.isManualSet) {
                    manualSetResult = item;
                }
                Result lst = tempMap.get(dang);
                if (lst == null ||
                        (preferBottomResult ? lst.getCenterY() < item.getCenterY() : lst.getCenterY() > item.getCenterY())
                ) {
                    tempMap.put(dang, item);
                }
            }
        }
        tempList.clear();
        if (manualSetResult != null) {
            tempList.add(manualSetResult);
        } else {
            for (int i = 0; i < 5; i++) {
                Result item = tempMap.get(i);
                if (item != null) {
                    tempList.add(item);
                }
                if (i != 0) {
                    item = tempMap.get(-i);
                    if (item != null) {
                        tempList.add(item);
                    }
                }
            }
        }
        Log.d(TAG, stagePrefix + "过滤result, 结束: " + tempList);
    }

    private @NonNull
    Result filterResult4FlyDown(@NonNull List<Result> list, int width, int height) {
        float maxRatio = 0;
        Result res = null;
        for (Result item : list) {
            if (item.label == 6) {
                // 手动辅助结果直接返回
                if (item.isManualSet) {
                    res = item;
                    break;
                }
                float crtRatio = getMaxRatio(item, width, height);
                if (crtRatio > maxRatio) {
                    maxRatio = crtRatio;
                    res = item;
                }
            }
        }
        return res;
    }

    private float getMaxRatio(Result item, int width, int height) {
        // 保证耐张/直线杆，下降的高度尽可能一致（不考虑横担不在杆顶等其他因素）
        //return Math.max(item.getWidth() / width, item.getHeight() / width);
        float widthRatio = item.getWidth() / width;
        /*float heightRatio = item.getHeight() / height;
        float ratio = ((float) width) / height;
        if (ratio < 0.8F) {
            return heightRatio;
        }*/
        return widthRatio;
    }

    @Override
    public void makeAiDetectReady() throws InterruptedException {
        PeiWangNavHandler.getInstance().callForAttention(MaicroVoice.notify_enter_peiwang_shot_preparation_stage);
        AiProvider.getINSTANCE().makeReadyTargetDetectModel(AiProvider.ModelType.Pei_Dian_Nav_go, true);
        if (isThreadInterrupt()) {
            throw new InterruptedException("被中断");
        }
        if (!AiProvider.getINSTANCE().isInited()) {
            onError(AiProvider.ModelType.Pei_Dian_Nav_go + "初始化失败");
            return;
        }
        /*AiriaRcButtonController.gimbalYawCenter();
        Thread.sleep(2000);
        AiriaCamera.forceRotateGimbal(-90f);*/


    }

    @Override
    public void checkParams() {

    }

    @Override
    public String stageDescription() {
        return "杆塔拍照准备阶段";
    }

    @Override
    public void manualTouchStart() {
        Log.i(TAG, stagePrefix + "manualTouchStart");
        if (isHeightEnoughForShot && !isNextDirectionFixed) {
            waitingNextDirectionConfirmTime = System.currentTimeMillis() + 4_000;
            PeiWangNavHandler.getInstance().clearVoiceInLstStage();
            Log.i(TAG, stagePrefix + "重置下基杆塔确认时间，并清除本阶段所有未播放的语音");
        }
    }

    @Override
    public ManualHelpType getManualType() {
        if (!isHeightEnoughForDetect) {
            return ManualHelpType.DrawRect;
        } else if (!isTowerFaceFixed) {
            return ManualHelpType.DrawDirection;
        } else if (shouldFlyDownToShotHeight() && !isHeightEnoughForShot) {
            return ManualHelpType.DrawRect;
        } else {
            return ManualHelpType.DrawDirection;
        }
    }

    public void handleShooting() {

    }
}
