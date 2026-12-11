package com.fczw.aipatrol.autopilot.shudian.kuaixun.stage;

import com.airia.drone.core.AiriaCamera;
import com.airia.drone.data.AiriaDroneStatus;
import com.fczw.aipatrol.autopilot.AiProvider;
import com.fczw.aipatrol.autopilot.LineParamData;
import com.fczw.aipatrol.autopilot.TowerType;
import com.fczw.aipatrol.autopilot.shudian.kuaixun.TongDaoRecordData;
import com.fczw.aipatrol.autopilot.shudian.kuaixun.data.KuaiXunNavSetting;
import com.fczw.aipatrol.data.LineTowerTaskData;
import com.fczw.aipatrol.data.PointSimpleData;
import com.fczw.aipatrol.util.FileUtil;
import com.fczw.aipatrol.util.GsonUtil;
import com.fczw.aipatrol.wp.WayPointKit;
import com.tencent.mars.xlog.Log;

import java.util.ArrayList;
import java.util.List;

import cn.maicro.util.Result;

/**
 * 第一步：起飞阶段控制类
 */
public class KuaiXunTongDaoRecordStage extends KuaiXunBaseNavStage {

    public KuaiXunTongDaoRecordStage(int[] needed_labels, KuaiXunNavSetting kuaiXunNavSetting, LineTowerTaskData lineTowerTaskData) {
        super(needed_labels, kuaiXunNavSetting);
        this.currentLineTowerTaskData = lineTowerTaskData;
    }


    @Override
    public void update(List<Result> detectResults, int width, int height, long detectCostTime) throws InterruptedException {
    }


    @Override
    public void enter() throws InterruptedException {
        super.enter();
        //飞向杆塔
        Log.i(TAG, stagePrefix + " 飞向杆塔,当前机头：" + AiriaDroneStatus.getDroneStatus().aircraftYaw);
        try {
            AiriaCamera.Companion.forceRotateGimbal(-10);
            String result;
            AiProvider.isSpeedControlWorked = false;
            result = tongDaoRecordInspectionByWp(15, kuaiXunNavSetting.getTakeoffSafeRelativeAlt(), getWpPoints());
            if (result != null) {
                onError(result);
            } else {
                if (AiriaDroneStatus.getDroneStatus().isRecording) {
                    AiriaCamera.stopRecordAsync();
                    sleep(2000, "等待结束录像被中断");
                }
                currentLineTowerTaskData.setCurrentTowerIndex(currentLineTowerTaskData.getParamLineTowerDataList().size() - 1);
                AiriaCamera.setShootModeAsync();
                done();
            }
        } catch (InterruptedException e) {
            onError("航点飞行被中断");
        }
    }

    /**
     * 计算从距离起飞位置最近的一个塔开始至通道巡检结束的最后一个塔
     * 1. 从距离起飞位置最近的塔至第一个巡检的塔:只需要平滑过点即可
     * 2. 巡检的杆塔里面：
     * 每个塔的沿巡检方向倒退30米，设置云台-45的角度的点位；
     * 塔上方设置-90的点位并悬停10s，
     * 塔前进方向40米设置云台-10°的平滑过点；
     * 塔前进方向70米设置云台-45的平滑过点。
     * 巡检的第一个杆塔的前面一个点位增加开始录像的动作
     */

    private List<TongDaoRecordData> getWpPoints() throws InterruptedException {
        FileUtil.printLongText(TAG, "getWpPoints getNearestTowerIndex:" + currentLineTowerTaskData.getNearestTowerIndex() + " ;getKuaiXunLineTowerDatas :" + GsonUtil.getJsonString(currentLineTowerTaskData.getParamLineTowerDataList()));
        List<TongDaoRecordData> tongDaoRecordDataList = new ArrayList<>();
        /*if (currentLineTowerTaskData.getNearestTowerIndex() > 0) {
            for (int i = currentLineTowerTaskData.getNearestTowerIndex(); i > 0; i--) {
                TongDaoRecordData tongDaoRecordData = new TongDaoRecordData();
                PointSimpleData pointSimpleData = new PointSimpleData();
                pointSimpleData.setRelativeAlt(Double.parseDouble(currentLineTowerTaskData.getParamLineTowerDataList().get(i).getTowerAbsolutAlt()) - kuaiXunNavSetting.getGroundAlt() + kuaiXunNavSetting.getDis2Top());
                pointSimpleData.setLat(Double.parseDouble(currentLineTowerTaskData.getParamLineTowerDataList().get(i).getTowerLat()));
                pointSimpleData.setLon(Double.parseDouble(currentLineTowerTaskData.getParamLineTowerDataList().get(i).getTowerLon()));
                pointSimpleData.setHead(WayPointKit.getA(
                        Double.parseDouble(currentLineTowerTaskData.getParamLineTowerDataList().get(i).getTowerLat()),
                        Double.parseDouble(currentLineTowerTaskData.getParamLineTowerDataList().get(i).getTowerLon()),
                        Double.parseDouble(currentLineTowerTaskData.getParamLineTowerDataList().get(i - 1).getTowerLat()),
                        Double.parseDouble(currentLineTowerTaskData.getParamLineTowerDataList().get(i - 1).getTowerLon())
                ));
                pointSimpleData.setGimbalPitch(kuaiXunNavSetting.getTongdaoGimbal());
                tongDaoRecordData.setPointSimpleData(pointSimpleData);
                tongDaoRecordDataList.add(tongDaoRecordData);
            }
        }*/
        for (int i = 0; i < currentLineTowerTaskData.getParamLineTowerDataList().size(); i++) {
            LineParamData.LineTowerData currentLineTowerData = currentLineTowerTaskData.getParamLineTowerDataList().get(i);
            if (i < currentLineTowerTaskData.getParamLineTowerDataList().size() - 1) {
                LineParamData.LineTowerData nextLineTowerData = currentLineTowerTaskData.getParamLineTowerDataList().get(i + 1);
                double aircraftYaw = WayPointKit.getA(Double.parseDouble(currentLineTowerData.getTowerLat()),
                        Double.parseDouble(currentLineTowerData.getTowerLon()),
                        Double.parseDouble(nextLineTowerData.getTowerLat()),
                        Double.parseDouble(nextLineTowerData.getTowerLon()));
                TongDaoRecordData tongDaoRecordData = new TongDaoRecordData();
                PointSimpleData pointSimpleData = new PointSimpleData();
                pointSimpleData.setRelativeAlt(Double.parseDouble(currentLineTowerData.getTowerAbsolutAlt()) - kuaiXunNavSetting.getGroundAlt() + kuaiXunNavSetting.getDis2Top());
                pointSimpleData.setLat(Double.parseDouble(currentLineTowerData.getTowerLat()));
                pointSimpleData.setLon(Double.parseDouble(currentLineTowerData.getTowerLon()));
                pointSimpleData.setGimbalPitch(kuaiXunNavSetting.getTongdaoGimbal());
                pointSimpleData.setHead(aircraftYaw);
                pointSimpleData.setSpeed(10f);
                tongDaoRecordData.setPointSimpleData(pointSimpleData);
                tongDaoRecordData.setHoverPoint(true);
                if (currentLineTowerData.getTowerType() == TowerType.zhi_xian_jiao_gang_ta) {
                    tongDaoRecordData.setHoverTime(5);
                } else {
                    tongDaoRecordData.setHoverTime(7);
                }
                /*PointSimpleData nextPoint1 = WayPointKit.Companion.getP(pointSimpleData, null, aircraftYaw, -10, aircraftYaw, 1);
                nextPoint1.setRelativeAlt(pointSimpleData.getRelativeAlt());
                nextPoint1.setSpeed(10f);
                TongDaoRecordData nextTongDaoData1 = new TongDaoRecordData();
                nextTongDaoData1.setPointSimpleData(nextPoint1);
                nextTongDaoData1.setHoverPoint(true);
                nextTongDaoData1.setHoverTime(3);
                PointSimpleData nextPoint2 = WayPointKit.Companion.getP(nextPoint1, null, aircraftYaw, kuaiXunNavSetting.getTongdaoGimbal(), aircraftYaw, 1);
                nextPoint2.setRelativeAlt(nextPoint1.getRelativeAlt());
                TongDaoRecordData nextTongDaoData2 = new TongDaoRecordData();
                nextTongDaoData2.setPointSimpleData(nextPoint2);
                nextTongDaoData2.setHoverPoint(true);
                nextTongDaoData2.setHoverTime(3);*/
                if (i > 0) {
                    LineParamData.LineTowerData lastLineTowerData = currentLineTowerTaskData.getParamLineTowerDataList().get(i - 1);
                    double lastAircraftYaw = WayPointKit.getA(Double.parseDouble(lastLineTowerData.getTowerLat()),
                            Double.parseDouble(lastLineTowerData.getTowerLon()),
                            Double.parseDouble(currentLineTowerData.getTowerLat()),
                            Double.parseDouble(currentLineTowerData.getTowerLon()));
                    double antiYaw = lastAircraftYaw >= 0 ? lastAircraftYaw - 180 : lastAircraftYaw + 180;
                    PointSimpleData prePoint = WayPointKit.Companion.getP(pointSimpleData, null, antiYaw, kuaiXunNavSetting.getTongdaoGimbal(), lastAircraftYaw, 20);
                    prePoint.setRelativeAlt(pointSimpleData.getRelativeAlt());
                    prePoint.setSpeed(10f);
                    TongDaoRecordData preTongDaoData = new TongDaoRecordData();
                    preTongDaoData.setPointSimpleData(prePoint);
                    tongDaoRecordDataList.add(preTongDaoData);
                }
                tongDaoRecordDataList.add(tongDaoRecordData);
                /*tongDaoRecordDataList.add(nextTongDaoData1);
                tongDaoRecordDataList.add(nextTongDaoData2);*/
            } else {
                LineParamData.LineTowerData lastLineTowerData = currentLineTowerTaskData.getParamLineTowerDataList().get(i - 1);
                double aircraftYaw = WayPointKit.getA(Double.parseDouble(lastLineTowerData.getTowerLat()),
                        Double.parseDouble(lastLineTowerData.getTowerLon()),
                        Double.parseDouble(currentLineTowerData.getTowerLat()),
                        Double.parseDouble(currentLineTowerData.getTowerLon()));
                double antiYaw = aircraftYaw >= 0 ? aircraftYaw - 180 : aircraftYaw + 180;
                TongDaoRecordData tongDaoRecordData = new TongDaoRecordData();
                PointSimpleData pointSimpleData = new PointSimpleData();
                pointSimpleData.setRelativeAlt(Double.parseDouble(currentLineTowerData.getTowerAbsolutAlt()) - kuaiXunNavSetting.getGroundAlt() + kuaiXunNavSetting.getDis2Top());
                pointSimpleData.setLat(Double.parseDouble(currentLineTowerData.getTowerLat()));
                pointSimpleData.setLon(Double.parseDouble(currentLineTowerData.getTowerLon()));
                pointSimpleData.setGimbalPitch(kuaiXunNavSetting.getTongdaoGimbal());
                pointSimpleData.setHead(aircraftYaw);
                pointSimpleData.setSpeed(10f);
                pointSimpleData.setDevicePartName("结束录像");
                tongDaoRecordData.setPointSimpleData(pointSimpleData);
                tongDaoRecordData.setHoverPoint(true);
                if (currentLineTowerData.getTowerType() == TowerType.zhi_xian_jiao_gang_ta) {
                    tongDaoRecordData.setHoverTime(5);
                } else {
                    tongDaoRecordData.setHoverTime(7);
                }
                tongDaoRecordData.setEndHoverPoint(true);
                tongDaoRecordData.setStopRecord(true);
                PointSimpleData prePoint = WayPointKit.Companion.getP(pointSimpleData, null, antiYaw, kuaiXunNavSetting.getTongdaoGimbal(), aircraftYaw, 20);
                prePoint.setRelativeAlt(pointSimpleData.getRelativeAlt());
                prePoint.setSpeed(10f);
                TongDaoRecordData preTongDaoData = new TongDaoRecordData();
                preTongDaoData.setPointSimpleData(prePoint);
                tongDaoRecordDataList.add(preTongDaoData);
                tongDaoRecordDataList.add(tongDaoRecordData);
            }
        }
        //巡检完直接返航
        int endIndex = currentLineTowerTaskData.getParamLineTowerDataList().size() - 1;
        int nearestIndex = currentLineTowerTaskData.getNearestTowerIndex();
        for (int i = endIndex - 1; i > nearestIndex; i--) {
            LineParamData.LineTowerData currentLineTowerData = currentLineTowerTaskData.getParamLineTowerDataList().get(i);
            LineParamData.LineTowerData nextLineTowerData = currentLineTowerTaskData.getParamLineTowerDataList().get(i - 1);
            double aircraftYaw = WayPointKit.getA(Double.parseDouble(currentLineTowerData.getTowerLat()),
                    Double.parseDouble(currentLineTowerData.getTowerLon()),
                    Double.parseDouble(nextLineTowerData.getTowerLat()),
                    Double.parseDouble(nextLineTowerData.getTowerLon()));
            TongDaoRecordData tongDaoRecordData = new TongDaoRecordData();
            PointSimpleData pointSimpleData = new PointSimpleData();
            pointSimpleData.setRelativeAlt(Double.parseDouble(currentLineTowerData.getTowerAbsolutAlt()) - kuaiXunNavSetting.getGroundAlt() + kuaiXunNavSetting.getDis2Top());
            pointSimpleData.setLat(Double.parseDouble(currentLineTowerData.getTowerLat()));
            pointSimpleData.setLon(Double.parseDouble(currentLineTowerData.getTowerLon()));
            pointSimpleData.setGimbalPitch(kuaiXunNavSetting.getTongdaoGimbal());
            pointSimpleData.setHead(getFixedIncludedAngle(aircraftYaw));
            pointSimpleData.setSpeed(15f);
            tongDaoRecordData.setPointSimpleData(pointSimpleData);
            tongDaoRecordDataList.add(tongDaoRecordData);
        }
        LineParamData.LineTowerData nearestLineTowerData = currentLineTowerTaskData.getParamLineTowerDataList().get(nearestIndex);
        double aircraftYaw = WayPointKit.getA(Double.parseDouble(nearestLineTowerData.getTowerLat()),
                Double.parseDouble(nearestLineTowerData.getTowerLon()),
                AiriaDroneStatus.getDroneStatus().homeLocation.getLatitude(),
                AiriaDroneStatus.getDroneStatus().homeLocation.getLongitude());
        TongDaoRecordData tongDaoRecordData = new TongDaoRecordData();
        PointSimpleData pointSimpleData = new PointSimpleData();
        pointSimpleData.setRelativeAlt(Double.parseDouble(nearestLineTowerData.getTowerAbsolutAlt()) - kuaiXunNavSetting.getGroundAlt() + kuaiXunNavSetting.getDis2Top());
        pointSimpleData.setLat(Double.parseDouble(nearestLineTowerData.getTowerLat()));
        pointSimpleData.setLon(Double.parseDouble(nearestLineTowerData.getTowerLon()));
        pointSimpleData.setGimbalPitch(kuaiXunNavSetting.getTongdaoGimbal());
        pointSimpleData.setHead(aircraftYaw);
        pointSimpleData.setSpeed(15f);
        tongDaoRecordData.setPointSimpleData(pointSimpleData);
        tongDaoRecordDataList.add(tongDaoRecordData);
        FileUtil.printLongText(TAG, "getWpPoints tongDaoRecordDataList:" + GsonUtil.getJsonString(tongDaoRecordDataList));
        return tongDaoRecordDataList;
    }

    @Override
    public void makeAiDetectReady() throws InterruptedException {

    }

    @Override
    public void checkParams() {
    }

    @Override
    public String stageDescription() {
        return "通道录像巡检阶段";
    }

    @Override
    public void manualTouchStart() {

    }

}
