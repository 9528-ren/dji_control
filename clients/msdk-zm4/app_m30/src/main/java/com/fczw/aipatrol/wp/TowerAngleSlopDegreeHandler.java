package com.fczw.aipatrol.wp;

import com.airia.drone.data.AiriaDroneStatus;
import com.fczw.aipatrol.data.LineTowerTaskData;
import com.fczw.aipatrol.util.GsonUtil;
import com.tencent.mars.xlog.Log;

import java.util.ArrayList;
import java.util.List;

import cn.maicro.util.Result;

public class TowerAngleSlopDegreeHandler {
    private static final String TAG = "Patrol@TowerAngleSlopDegreeHandler";
    private final double Key_Point_Angle_Tolerance = 10;
    private ArrayList<Double> nextTowerDirectionSlopDegreeList = new ArrayList<>();
    protected String stagePrefix = "识别计算塔前后方向阶段 ";
    private double fixedTowerFaceDirectionAngle = -200, fixedNextTowerDirectionAngle = -200, fixedPreTowerDirectionAngle = -200;
    private static TowerAngleSlopDegreeHandler instance = new TowerAngleSlopDegreeHandler();

    public static TowerAngleSlopDegreeHandler getInstance() {
        return instance;
    }

    private TowerAngleSlopDegreeHandler() {
    }

    public void resetParams(LineTowerTaskData lineTowerTaskData) {
        Log.i(TAG, "resetParams");
        fixedTowerFaceDirectionAngle = -200;
        fixedNextTowerDirectionAngle = -200;
        fixedPreTowerDirectionAngle = -200;
        lineTowerTaskData.setPreTowerDirectionAngle(-200);
    }

    public void fixNextTowerDirection(LineTowerTaskData lineTowerTaskData, List<Result> detectResults) {
        Log.i(TAG, "fixNextTowerDirection:" + detectResults.toString());
        fixedTowerFaceDirectionAngle = AiriaDroneStatus.getDroneStatus().aircraftYaw;
        List<Result> result_keyPoints = null;
        //筛选出关键点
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
            for (int y = 0; y < result_keyPoints.size(); y++) {
                if (getCloseAngleCount(result_keyPoints.get(y).slopeDegree, Key_Point_Angle_Tolerance, result_keyPoints) < 2) {
                    Log.i(TAG, stagePrefix + "移除孤点方向" + result_keyPoints.get(y));
                    result_keyPoints.remove(y);
                    y--;
                }
            }
        }
        Double outAngle = getOutAngle(result_keyPoints);
        //识别出悬式绝缘子，并且未设置过上一基杆塔方向
        if (outAngle != null && fixedPreTowerDirectionAngle < -199) {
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
            fixedPreTowerDirectionAngle = getDirectionFromSlopAngle(preTmpAngle);
            Log.i(TAG, stagePrefix + "关键点方向得出的上一基塔方向：" + fixedPreTowerDirectionAngle + "，依据角度" + preTmpAngle);
            lineTowerTaskData.setPreTowerDirectionAngle(fixedPreTowerDirectionAngle);
        }
        if (outAngle == null) {
            Log.i(TAG, stagePrefix + "未能识别到关键点,判定为直线塔");
            Log.w(TAG, stagePrefix + " 未能识别到关键点，使用当前机头方向为下一基塔方向 " + fixedTowerFaceDirectionAngle);
            lineTowerTaskData.setNextTowerDirectionAngle(fixedTowerFaceDirectionAngle);
            if (fixedTowerFaceDirectionAngle >= 0) {
                lineTowerTaskData.setPreTowerDirectionAngle(fixedTowerFaceDirectionAngle - 180);
            } else {
                lineTowerTaskData.setPreTowerDirectionAngle(fixedTowerFaceDirectionAngle + 180);
            }
            Log.w(TAG, stagePrefix + " 未能识别到关键点，使用当前机头反方向为上一基塔方向 " + lineTowerTaskData.getPreTowerDirectionAngle());
        } else {
            if (fixedNextTowerDirectionAngle < -199) {
                Log.i(TAG, stagePrefix + "关键点方向与当前机头夹角有：" + nextTowerDirectionSlopDegreeList.toString());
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
                lineTowerTaskData.setNextTowerDirectionAngle(fixedNextTowerDirectionAngle);
                //当识别出绝缘子但是并没有检测出朝下方向的绝缘子时
                if (fixedPreTowerDirectionAngle < -199) {
                    //首塔情况
                    if (lineTowerTaskData.getNextTowerDirectionAngle() < -199) {
                        //如果有悬式绝缘子（outAngle != null）但是并没有得出上一基塔方向，则认为入线为直线塔，
                        // 没有悬式绝缘子也认定为直线塔，所以用塔面向方向反方向作为上一基塔方向
                        if (fixedTowerFaceDirectionAngle >= 0) {
                            lineTowerTaskData.setPreTowerDirectionAngle(fixedTowerFaceDirectionAngle - 180);
                        } else {
                            lineTowerTaskData.setPreTowerDirectionAngle(fixedTowerFaceDirectionAngle + 180);
                        }
                        Log.i(TAG, stagePrefix + "塔面向得出的上一基塔方向：" + lineTowerTaskData.getPreTowerDirectionAngle());
                    } else {
                        //非首塔情况使用上一基塔的下基塔方向的反方向作为上一基塔方向
                        if (lineTowerTaskData.getNextTowerDirectionAngle() >= 0) {
                            lineTowerTaskData.setPreTowerDirectionAngle(lineTowerTaskData.getNextTowerDirectionAngle() - 180);
                        } else {
                            lineTowerTaskData.setPreTowerDirectionAngle(lineTowerTaskData.getNextTowerDirectionAngle() + 180);
                        }
                        Log.i(TAG, stagePrefix + " 非首塔设定上一基塔方向3：" + lineTowerTaskData.getPreTowerDirectionAngle());
                    }
                }
            }
        }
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
        if (angleList.size() > 1) {
            for (int i = 0; i < angleList.size(); i++) {
                if (!containsSameAngle(angleList.get(i), nextTowerDirectionSlopDegreeList)) {
                    if (getCloseAngleCount(angleList.get(i), Key_Point_Angle_Tolerance, keypointResults) > 1) {
                        double betterAngle = getBestAngle(angleList.get(i), Key_Point_Angle_Tolerance, keypointResults);
                        if (!containsSameAngle(betterAngle, nextTowerDirectionSlopDegreeList)) {
                            nextTowerDirectionSlopDegreeList.add(betterAngle);
                            Log.i(TAG, stagePrefix + "角度" + betterAngle + "加入归集");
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

    private boolean containsSameAngle(double angle, List<Double> angleList) {
        if (angleList == null || angleList.isEmpty()) {
            return false;
        }
        for (Double a : angleList) {
            if (Math.abs(getFixedIncludedAngle(a - angle)) < 10) {
                return true;
            }
        }
        return false;
    }


    protected int getCloseAngleCount(double a1, double offset, List<Result> results) {
        if (results == null || results.isEmpty()) {
            return 0;
        }
        int count = 0;
        for (int i = 0; i < results.size(); i++) {
            Result result = results.get(i);
            if (result.iskeyPoint) {
                try {
                    Log.i(TAG, "目标角度" + a1 + ",角度差" + Math.abs(getFixedIncludedAngle(a1 - result.slopeDegree)) + "，容忍值" + offset);
                    if (Math.abs(getFixedIncludedAngle(a1 - result.slopeDegree)) < offset) {
                        count++;
                    }
                } catch (Exception e) {
                    Log.printErrStackTrace(TAG, e, "相近角度计算");
                }
            }
        }
        Log.i(TAG, "目标角度" + a1 + ",相近角度个数" + count);
        return count;
    }

    /**
     * 将角度转换到[-180，180]
     *
     * @param angle
     * @return
     */
    public double getFixedIncludedAngle(double angle) {
        if (angle > 180) {
            return (float) (angle - 360);
        } else if (angle < -180) {
            return (float) (angle + 360);
        }
        return angle;
    }

    /**
     * 返回a1和a2与direct方向更接近的角度值
     *
     * @param a1
     * @param a2
     * @param direct
     * @return
     */
    protected double getCloserAngle(double a1, double a2, double direct) {
        double offset1 = Math.abs(a1 - direct);
        double offset2 = Math.abs(a2 - direct);
        if (offset1 > 180) {
            offset1 = 360 - offset1;
        }
        if (offset2 > 180) {
            offset2 = 360 - offset2;
        }
        if (offset1 >= offset2) {
            return a2;
        } else {
            return a1;
        }
    }

    protected double getBestAngle(double a1, double offset, List<Result> results) {
        if (results == null || results.isEmpty()) {
            return a1;
        }

        List<Double> closeErrorAngleList = new ArrayList<>();
        for (int i = 0; i < results.size(); i++) {
            Result result = results.get(i);
            if (result.iskeyPoint) {
                try {
                    double angelError = getFixedIncludedAngle(result.slopeDegree - a1);
                    if (Math.abs(angelError) < offset) {
                        closeErrorAngleList.add(angelError);
                    }
                } catch (Exception e) {
                    Log.printErrStackTrace(TAG, e, "相近角度计算");
                }
            }
        }
        if (!closeErrorAngleList.isEmpty()) {
            double sum = 0;
            for (Double tmpAngle : closeErrorAngleList) {
                sum += tmpAngle;
            }
            double average = sum / closeErrorAngleList.size();
            double result = getFixedIncludedAngle(average + a1);
            Log.i(TAG, "目标角度" + a1 + "，容忍值" + offset +
                    ",相近角度误差集平均值" + average + ",最后值" + result);
            return result;
        }
        return a1;
    }

    protected double getDirectionFromSlopAngle(double slopAngle) {
        double fixedAircraftHead = AiriaDroneStatus.getDroneStatus().aircraftYaw + AiriaDroneStatus.getDroneStatus().gimbalYawRelative;
        if (fixedAircraftHead > 180) {
            fixedAircraftHead = (fixedAircraftHead - 360);
        } else if (fixedAircraftHead < -180) {
            fixedAircraftHead = fixedAircraftHead + 360;
        }
        double direction = fixedAircraftHead + (90 - slopAngle);
        if (direction > 180) {
            direction = direction - 360;
        } else if (direction < -180) {
            direction = direction + 360;
        }
        return direction;
    }

    public double getSlopeAngleFromHeadAndDirection(double head, double direction) {
        double offset = direction - head;
        double targetSlopeAngle = 90 - offset;
        if (targetSlopeAngle > 180) {
            targetSlopeAngle = targetSlopeAngle - 360;
        }
        return targetSlopeAngle;
    }
}
