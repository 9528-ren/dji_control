package com.fczw.aipatrol.autopilot.peiwang;

import com.airia.drone.data.AiriaDroneStatus;
import com.airia.drone.payload.data.PlRespDaoxianInfo;
import com.fczw.aipatrol.autopilot.peiwang.control.FlyControlUtil;
import com.fczw.aipatrol.autopilot.peiwang.stage.SpeedSmoother;
import com.tencent.mars.xlog.Log;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

class PlYYawControlCalculator {
    private static final String TAG = "PlYYawControlCalculator";

    private static final long SIMPLE_LINE_TARGET_HOLD_TIMEOUT = 1200L;
    private static final double SIMPLE_LINE_TARGET_BLEND_RATIO_DROP = 0.35;
    private static final double SIMPLE_LINE_TARGET_BLEND_RATIO_NORMAL = 0.7;
    private static final double Y_CONTROL_KP = 0.50;
    private static final double Y_CONTROL_DEADZONE = 0.08;
    private static final double Y_CONTROL_MIN_EFFECTIVE_SPEED = 0.05;
    private static final double YAW_CONTROL_KP = 0.55;
    private static final double YAW_CONTROL_DEADZONE = 0.5;
    private static final double YAW_CONTROL_MIN_EFFECTIVE_SPEED = 0.08;
    private static final double SIMPLE_LINE_YAW_MAX_NORMAL = 12.0;
    private static final double SIMPLE_LINE_YAW_MAX_SINGLE_LINE = 6.0;
    private static final double SIMPLE_LINE_YAW_SINGLE_LINE_GAIN = 0.7;
    private static final double SIMPLE_LINE_YAW_REVERSE_SUPPRESS_ANGLE = 1.0;
    private static final int SIMPLE_LINE_YAW_HOLD_MIN_LINE_COUNT = 2;
    private static final long SIMPLE_LINE_YAW_HOLD_FULL_MS = 200L;
    private static final long SIMPLE_LINE_YAW_HOLD_DECAY_MS = 600L;
    private static final double SIMPLE_LINE_Y_HOLD_BASE_GAIN = 0.5;
    private static final double SIMPLE_LINE_Y_HOLD_SINGLE_LINE_GAIN = 0.6;
    private static final long SIMPLE_LINE_Y_HOLD_FULL_MS = 120L;
    private static final long SIMPLE_LINE_Y_HOLD_DECAY_MS = 280L;
    private static final double SIMPLE_LINE_Y_DEADZONE = 0.12;
    private static final double SIMPLE_LINE_Y_REVERSE_SUPPRESS_OFFSET = 0.35;
    private static final double SIMPLE_LINE_Y_SINGLE_LINE_GAIN = 0.6;
    private static final long DYNAMIC_Y_FILTER_LEARNING_PERIOD_MS = 1000L;
    private static final double DEFAULT_DYNAMIC_Y_FILTER_BUFFER = 0.5;
    private static final double DEFAULT_DYNAMIC_Y_FILTER_MIN = 1.2;
    private static final double DEFAULT_DYNAMIC_Y_FILTER_MAX = 2.2;
    private static final double LEARNING_STAGE_Y_FILTER_LIMIT = 1.7;
    private static final double DEFAULT_DYNAMIC_Y_FILTER_LIMIT = 1.6;
    private static final long TWO_LINE_PREFER_MS = 1500L;
    private static final double TWO_LINE_STRUCTURE_MIN_SIGN_Y = 0.10;
    private static final double TWO_LINE_STRUCTURE_MIN_SEPARATION_Y = 0.8;
    private static final double TWO_LINE_RECOVERY_Y_FILTER_LIMIT = DEFAULT_DYNAMIC_Y_FILTER_MAX * 0.8;

    private final SpeedSmoother mSpeedSmoother;
    private final double[] mSuggestedControlSpeed = new double[]{0.0, 0.0, 0.0};

    private Double mLastSimplePlLineAngle = null;
    private Double mSimpleStableOffsetY = null;
    private Double mSimpleStableAngle = null;
    private Double mLastSimpleDesiredVy = null;
    private Double mLastSimpleDesiredVyaw = null;
    private long mSimpleStableTargetUpdateTime = 0L;
    private int mSimpleLastLineCount = 0;
    private Double mDynamicYFilterLimit = null;
    private long mDynamicYFilterLimitInitTime = 0L;
    private boolean mDynamicYFilterLimitFromCluster = false;
    private Double mLastTwoLineCenterY = null;
    private long mLastTwoLineCenterUpdateTime = 0L;

    PlYYawControlCalculator(SpeedSmoother speedSmoother) {
        this.mSpeedSmoother = speedSmoother;
    }

    double[] calculate(boolean uavReachTowerTopCenter,
                       List<PlRespDaoxianInfo.PlRespDaoxianItemInfo> lineSnapshot,
                       long lastUpdateTime) {
        if (!uavReachTowerTopCenter) {
            return setSuggestedControlSpeed(-1.0, 0.0, 0.0);
        }

        final double crtUavYaw = AiriaDroneStatus.getDroneStatus().aircraftYaw;
        final long currentTime = System.currentTimeMillis();
        if (lineSnapshot.isEmpty()) {
            return buildSimpleLineHoldOrZero(currentTime, crtUavYaw, "no line data");
        }

        final List<PlRespDaoxianInfo.PlRespDaoxianItemInfo> validLines = filterInvalidZeroLines(lineSnapshot);
        if (validLines.isEmpty()) {
            return buildSimpleLineHoldOrZero(currentTime, crtUavYaw, "all lines are invalid zero-lines");
        }

        final long lineAgeMs = lastUpdateTime > 0 ? currentTime - lastUpdateTime : -1L;
        final boolean isLineInfoStale = lastUpdateTime > 0 && lineAgeMs > SIMPLE_LINE_TARGET_HOLD_TIMEOUT;
        if (isLineInfoStale) {
            return buildSimpleLineHoldOrZero(currentTime, crtUavYaw,
                    String.format("stale line data age=%dms", lineAgeMs));
        }

        Log.i(TAG, "pl y/yaw: start raw=%d valid=%d age=%dms ref=%s",
                lineSnapshot.size(), validLines.size(), lineAgeMs, mLastSimplePlLineAngle);

        final List<PlRespDaoxianInfo.PlRespDaoxianItemInfo> directionFilteredLines = filterLinesByDirection(validLines);
        if (directionFilteredLines.isEmpty()) {
            return buildSimpleLineHoldOrZero(currentTime, crtUavYaw, "all lines filtered by direction");
        }

        final ValueFilterContext valueFilterContext = buildValueFilterContext(directionFilteredLines, currentTime);
        if (isInDynamicYFilterLearningPeriod(currentTime)) {
            return buildLearningStageControl(directionFilteredLines, valueFilterContext, currentTime);
        }

        List<PlRespDaoxianInfo.PlRespDaoxianItemInfo> valueFilteredLines = filterLinesByValue(directionFilteredLines, valueFilterContext);
        valueFilteredLines = trimToNearestLines(valueFilteredLines);
        if (valueFilteredLines.isEmpty()) {
            return buildSimpleLineHoldOrZero(currentTime, crtUavYaw, "all lines filtered out");
        }

        return buildNormalStageControl(buildLineTarget(valueFilteredLines, currentTime));
    }

    void reset() {
        mSimpleStableOffsetY = null;
        mSimpleStableAngle = null;
        mLastSimpleDesiredVy = null;
        mLastSimpleDesiredVyaw = null;
        mSimpleStableTargetUpdateTime = 0L;
        mSimpleLastLineCount = 0;
        mDynamicYFilterLimit = null;
        mDynamicYFilterLimitInitTime = 0L;
        mDynamicYFilterLimitFromCluster = false;
        mLastSimplePlLineAngle = null;
        mLastTwoLineCenterY = null;
        mLastTwoLineCenterUpdateTime = 0L;
        setSuggestedControlSpeed(0.0, 0.0, 0.0);
    }

    private double[] setSuggestedControlSpeed(double validFlag, double speedY, double speedYaw) {
        mSuggestedControlSpeed[0] = validFlag;
        mSuggestedControlSpeed[1] = speedY;
        mSuggestedControlSpeed[2] = speedYaw;
        return mSuggestedControlSpeed;
    }

    private List<PlRespDaoxianInfo.PlRespDaoxianItemInfo> filterInvalidZeroLines(List<PlRespDaoxianInfo.PlRespDaoxianItemInfo> sourceLines) {
        final List<PlRespDaoxianInfo.PlRespDaoxianItemInfo> validLines = new ArrayList<>();
        int droppedCount = 0;
        for (PlRespDaoxianInfo.PlRespDaoxianItemInfo line : sourceLines) {
            final boolean isNearZero = Math.abs(line.getNearOffsetX()) < 1e-6
                    && Math.abs(line.getNearOffsetY()) < 1e-6
                    && Math.abs(line.getNearOffsetZ()) < 1e-6;
            final boolean isFarZero = Math.abs(line.getRemoteOffsetX()) < 1e-6
                    && Math.abs(line.getRemoteOffsetY()) < 1e-6
                    && Math.abs(line.getRemoteOffsetZ()) < 1e-6;
            if (isNearZero && isFarZero) {
                droppedCount++;
                continue;
            }
            validLines.add(line);
        }
        if (droppedCount > 0) {
            Log.w(TAG, "pl y/yaw: drop zero-lines=%d", droppedCount);
        }
        return validLines;
    }

    private List<PlRespDaoxianInfo.PlRespDaoxianItemInfo> filterLinesByDirection(List<PlRespDaoxianInfo.PlRespDaoxianItemInfo> validLines) {
        final List<Double> lineAngles = new ArrayList<>(validLines.size());
        for (PlRespDaoxianInfo.PlRespDaoxianItemInfo line : validLines) {
            lineAngles.add(getLineAngle(line));
        }

        final double majorityAngle = calcCircularMean(lineAngles);
        double refAngle = majorityAngle;
        if (mLastSimplePlLineAngle != null) {
            final double majorityDiff = getAbsAngleDiff(majorityAngle, mLastSimplePlLineAngle);
            if (majorityDiff <= 20.0) {
                final List<Double> refAngles = new ArrayList<>(2);
                refAngles.add(majorityAngle);
                refAngles.add(mLastSimplePlLineAngle);
                refAngle = calcCircularMean(refAngles);
            }
        }

        final List<PlRespDaoxianInfo.PlRespDaoxianItemInfo> filteredLines = new ArrayList<>();
        int removedCount = 0;
        for (int i = 0; i < validLines.size(); i++) {
            final double angle = lineAngles.get(i);
            final double diffToMajority = getAbsAngleDiff(angle, majorityAngle);
            final double diffToLast = mLastSimplePlLineAngle == null ? 0.0
                    : getAbsAngleDiff(angle, mLastSimplePlLineAngle);
            final boolean passMajority = diffToMajority <= 25.0;
            final boolean passLast = mLastSimplePlLineAngle == null || diffToLast <= 35.0;
            if (passMajority && passLast) {
                filteredLines.add(validLines.get(i));
            } else {
                removedCount++;
            }
        }

        Log.i(TAG, "pl y/yaw: direction keep=%d/%d removed=%d majority=%.2f ref=%.2f",
                filteredLines.size(), validLines.size(), removedCount, majorityAngle, refAngle);
        return filteredLines;
    }

    private ValueFilterContext buildValueFilterContext(List<PlRespDaoxianInfo.PlRespDaoxianItemInfo> directionFilteredLines, long currentTime) {
        final List<Double> midYs = new ArrayList<>(directionFilteredLines.size());
        final List<Double> midZs = new ArrayList<>(directionFilteredLines.size());
        final List<Double> lengths = new ArrayList<>(directionFilteredLines.size());
        for (PlRespDaoxianInfo.PlRespDaoxianItemInfo line : directionFilteredLines) {
            midYs.add(getLineMidY(line));
            midZs.add(getLineMidZ(line));
            lengths.add(getLineLength(line));
        }

        final Double twoLineCenterY = calcTwoLineCenterIfValid(midYs);
        if (twoLineCenterY != null) {
            mLastTwoLineCenterY = twoLineCenterY;
            mLastTwoLineCenterUpdateTime = currentTime;
        }

        final double medianY = calcMedian(midYs);
        final double medianZ = calcMedian(midZs);
        final double medianLength = calcMedian(lengths);
        final double dynamicYOffset = medianAbsDeviation(midYs, medianY) * 3.0;
        final double maxYOffset = Math.min(Math.max(1.5, dynamicYOffset), 2.5);
        final double dynamicZOffset = medianAbsDeviation(midZs, medianZ) * 3.0;
        final double maxZOffset = Math.min(Math.max(1.5, dynamicZOffset), 2.0);
        final double minLength = Math.max(0.8, medianLength * 0.35);
        final boolean canHoldTarget = mSimpleStableOffsetY != null && mSimpleStableAngle != null
                && currentTime - mSimpleStableTargetUpdateTime <= SIMPLE_LINE_TARGET_HOLD_TIMEOUT;
        final double currentYFilterLimit = mDynamicYFilterLimit != null ? mDynamicYFilterLimit : DEFAULT_DYNAMIC_Y_FILTER_LIMIT;
        final boolean isTwoLinePreferActive = isTwoLinePreferActive(currentTime);
        final double yFilterCenter;
        double yFilterLimit = currentYFilterLimit;
        if (isTwoLinePreferActive && mLastTwoLineCenterY != null) {
            yFilterCenter = mLastTwoLineCenterY;
            yFilterLimit = Math.max(yFilterLimit, TWO_LINE_RECOVERY_Y_FILTER_LIMIT);
        } else {
//            yFilterCenter = canHoldTarget ? mSimpleStableOffsetY : 0.0;
            yFilterCenter = 0.0;
        }
        yFilterLimit = Math.min(Math.max(DEFAULT_DYNAMIC_Y_FILTER_MIN, yFilterLimit), DEFAULT_DYNAMIC_Y_FILTER_MAX);

        Log.i(TAG, "pl y/yaw: baseline y=%.2f z=%.2f len=%.2f yCenter=%.2f yLimit=%.2f",
                medianY, medianZ, medianLength, yFilterCenter, yFilterLimit);
        return new ValueFilterContext(medianY, medianZ, maxYOffset, maxZOffset,
                minLength, yFilterCenter, yFilterLimit);
    }

    private boolean isInDynamicYFilterLearningPeriod(long currentTime) {
        return mDynamicYFilterLimitInitTime == 0L
                || currentTime - mDynamicYFilterLimitInitTime <= DYNAMIC_Y_FILTER_LEARNING_PERIOD_MS;
    }

    private double[] buildLearningStageControl(
            List<PlRespDaoxianInfo.PlRespDaoxianItemInfo> directionFilteredLines,
            ValueFilterContext valueFilterContext,
            long currentTime) {
        updateDynamicYFilterLimit(directionFilteredLines, currentTime);

        final List<Double> learningFilteredAngles = new ArrayList<>();
        for (PlRespDaoxianInfo.PlRespDaoxianItemInfo line : directionFilteredLines) {
            final double midY = getLineMidY(line);
            final double midZ = getLineMidZ(line);
            final double length = getLineLength(line);
            if (Math.abs(midY) > LEARNING_STAGE_Y_FILTER_LIMIT) {
                continue;
            }
            if (Math.abs(midZ - valueFilterContext.medianZ) > valueFilterContext.maxZOffset) {
                continue;
            }
            if (length < valueFilterContext.minLength) {
                continue;
            }
            learningFilteredAngles.add(getLineAngle(line));
        }
        if (learningFilteredAngles.isEmpty()) {
            for (PlRespDaoxianInfo.PlRespDaoxianItemInfo line : directionFilteredLines) {
                learningFilteredAngles.add(getLineAngle(line));
            }
        }

        final double currentDaoxianAngle = calcCircularMean(learningFilteredAngles);
        final int learningLineCount = Math.max(1, learningFilteredAngles.size());
        final double desiredVyaw = stabilizeSimpleLineDesiredVyaw(
                getDesiredVyawNew(currentDaoxianAngle, learningLineCount),
                currentDaoxianAngle, learningLineCount);
        final double newVy = 0.0;
        final double newVyaw = mSpeedSmoother.smoothAndPeekVyaw(desiredVyaw);

        final long learningAgeMs = mDynamicYFilterLimitInitTime > 0
                ? currentTime - mDynamicYFilterLimitInitTime : 0L;
        Log.i(TAG, "pl y/yaw: learning age=%dms lines=%d limit=%.2f yaw=%.2f",
                learningAgeMs, learningLineCount,
                mDynamicYFilterLimit != null ? mDynamicYFilterLimit : DEFAULT_DYNAMIC_Y_FILTER_LIMIT, newVyaw);
        return setSuggestedControlSpeed(1.0, newVy, newVyaw);
    }

    private List<PlRespDaoxianInfo.PlRespDaoxianItemInfo> filterLinesByValue(
            List<PlRespDaoxianInfo.PlRespDaoxianItemInfo> directionFilteredLines,
            ValueFilterContext valueFilterContext) {
        final List<PlRespDaoxianInfo.PlRespDaoxianItemInfo> filteredLines = new ArrayList<>();
        int removedByCenterY = 0;
        int removedByMedianY = 0;
        int removedByZ = 0;
        int removedByLength = 0;

        for (PlRespDaoxianInfo.PlRespDaoxianItemInfo line : directionFilteredLines) {
            final double midY = getLineMidY(line);
            final double midZ = getLineMidZ(line);
            final double length = getLineLength(line);
            if (Math.abs(midY - valueFilterContext.yFilterCenter) > valueFilterContext.currentYFilterLimit) {
                removedByCenterY++;
                continue;
            }
            if (Math.abs(midY - valueFilterContext.medianY) > valueFilterContext.maxYOffset) {
                removedByMedianY++;
                continue;
            }
            if (Math.abs(midZ - valueFilterContext.medianZ) > valueFilterContext.maxZOffset) {
                removedByZ++;
                continue;
            }
            if (length < valueFilterContext.minLength) {
                removedByLength++;
                continue;
            }
            filteredLines.add(line);
        }

        Log.i(TAG, "pl y/yaw: value keep=%d/%d center=%d medianY=%d z=%d len=%d",
                filteredLines.size(), directionFilteredLines.size(),
                removedByCenterY, removedByMedianY, removedByZ, removedByLength);
        return filteredLines;
    }

    private List<PlRespDaoxianInfo.PlRespDaoxianItemInfo> trimToNearestLines(
            List<PlRespDaoxianInfo.PlRespDaoxianItemInfo> lines) {
        if (lines.size() <= 4) {
            return lines;
        }

        final List<PlRespDaoxianInfo.PlRespDaoxianItemInfo> trimmedLines = new ArrayList<>(lines);
        Collections.sort(trimmedLines, (o1, o2) -> {
            final double midY1 = Math.abs(getLineMidY(o1));
            final double midY2 = Math.abs(getLineMidY(o2));
            return Double.compare(midY1, midY2);
        });
        Log.i(TAG, "pl y/yaw: trim lines %d -> 4", lines.size());
        return new ArrayList<>(trimmedLines.subList(0, 4));
    }

    private LineTargetResult buildLineTarget(
            List<PlRespDaoxianInfo.PlRespDaoxianItemInfo> valueFilteredLines, long currentTime) {
        final List<Double> finalMidYs = new ArrayList<>(valueFilteredLines.size());
        final List<Double> finalAngles = new ArrayList<>(valueFilteredLines.size());
        for (PlRespDaoxianInfo.PlRespDaoxianItemInfo line : valueFilteredLines) {
            finalMidYs.add(getLineMidY(line));
            finalAngles.add(getLineAngle(line));
        }

        final boolean lineCountDropped = mSimpleLastLineCount > 0
                && valueFilteredLines.size() < mSimpleLastLineCount;
        final boolean canHoldTarget = mSimpleStableOffsetY != null && mSimpleStableAngle != null
                && currentTime - mSimpleStableTargetUpdateTime <= SIMPLE_LINE_TARGET_HOLD_TIMEOUT;
        final double currentOffsetY = calcMedian(finalMidYs);
        final double currentDaoxianAngle = calcCircularMean(finalAngles);

        final double resOffsetY;
        final double resDaoxianAngle;
        final boolean blended;
        if (valueFilteredLines.size() == 1 && isTwoLinePreferActive(currentTime) && mLastTwoLineCenterY != null) {
            resOffsetY = mLastTwoLineCenterY;
            resDaoxianAngle = mSimpleStableAngle != null ? mSimpleStableAngle : currentDaoxianAngle;
            blended = true;
        } else if (canHoldTarget) {
            final double blendRatio = lineCountDropped
                    ? SIMPLE_LINE_TARGET_BLEND_RATIO_DROP : SIMPLE_LINE_TARGET_BLEND_RATIO_NORMAL;
            resOffsetY = blendValue(mSimpleStableOffsetY, currentOffsetY, blendRatio);
            resDaoxianAngle = blendAngle(mSimpleStableAngle, currentDaoxianAngle, blendRatio);
            blended = true;
        } else {
            resOffsetY = currentOffsetY;
            resDaoxianAngle = currentDaoxianAngle;
            blended = false;
        }

        mSimpleStableOffsetY = resOffsetY;
        mSimpleStableAngle = resDaoxianAngle;
        mSimpleStableTargetUpdateTime = currentTime;
        mSimpleLastLineCount = valueFilteredLines.size();
        mLastSimplePlLineAngle = resDaoxianAngle;

        Log.i(TAG, "pl y/yaw: target mode=%s lines=%d offset=%.2f angle=%.2f",
                blended ? "blend" : "direct",
                valueFilteredLines.size(), resOffsetY, resDaoxianAngle);
        return new LineTargetResult(resOffsetY, resDaoxianAngle, valueFilteredLines.size());
    }

    private double[] buildNormalStageControl(LineTargetResult lineTargetResult) {
        final double desiredVy = stabilizeSimpleLineDesiredVy(
                getDesiredVyNew(lineTargetResult.offsetY),
                lineTargetResult.offsetY,
                lineTargetResult.lineCount);
        final double desiredVyaw = stabilizeSimpleLineDesiredVyaw(
                getDesiredVyawNew(lineTargetResult.daoxianAngle, lineTargetResult.lineCount),
                lineTargetResult.daoxianAngle,
                lineTargetResult.lineCount);
        final double newVy = mSpeedSmoother.smoothAndPeekVy(desiredVy);
        final double newVyaw = mSpeedSmoother.smoothAndPeekVyaw(desiredVyaw);

        Log.i(TAG, "pl y/yaw: output vy=%.2f->%.2f vyaw=%.2f->%.2f",
                desiredVy, newVy, desiredVyaw, newVyaw);
        return setSuggestedControlSpeed(1.0, newVy, newVyaw);
    }

    private double[] buildSimpleLineHoldOrZero(long currentTime, double crtUavYaw, String reason) {
        final boolean canHoldTarget = mSimpleStableOffsetY != null && mSimpleStableAngle != null
                && currentTime - mSimpleStableTargetUpdateTime <= SIMPLE_LINE_TARGET_HOLD_TIMEOUT;
        if (canHoldTarget) {
            final long holdAge = currentTime - mSimpleStableTargetUpdateTime;
            final int lineCount = Math.max(1, mSimpleLastLineCount);
            final double yHoldScale = getSimpleLineYHoldScale(holdAge, lineCount);
            final double yawHoldScale = getSimpleLineYawHoldScale(holdAge, lineCount);
            final double desiredVy = stabilizeSimpleLineDesiredVy(
                    getDesiredVyNew(mSimpleStableOffsetY) * SIMPLE_LINE_Y_HOLD_BASE_GAIN * yHoldScale,
                    mSimpleStableOffsetY, lineCount);
            final double desiredVyaw = stabilizeSimpleLineDesiredVyaw(
                    getDesiredVyawNew(mSimpleStableAngle, lineCount) * yawHoldScale,
                    mSimpleStableAngle, lineCount);
            final double newVy = mSpeedSmoother.smoothAndPeekVy(desiredVy);
            final double newVyaw = mSpeedSmoother.smoothAndPeekVyaw(desiredVyaw);
            Log.w(TAG, "pl y/yaw: hold reason=%s age=%dms lines=%d vy=%.2f vyaw=%.2f",
                    reason, holdAge, lineCount, newVy, newVyaw);
            return setSuggestedControlSpeed(1.0, newVy, newVyaw);
        }

        mSimpleLastLineCount = 0;
        Log.w(TAG, "pl y/yaw: zero reason=%s yaw=%.2f", reason, crtUavYaw);
        return setSuggestedControlSpeed(-1.0, 0.0, 0.0);
    }

    private void updateDynamicYFilterLimit(List<PlRespDaoxianInfo.PlRespDaoxianItemInfo> lines, long currentTime) {
        if (lines == null || lines.isEmpty()) {
            return;
        }

        List<Double> sortedYs = new ArrayList<>();
        for (PlRespDaoxianInfo.PlRespDaoxianItemInfo line : lines) {
            sortedYs.add(getLineMidY(line));
        }
        Collections.sort(sortedYs);

        int anchorIndex = 0;
        double minAbsY = Double.MAX_VALUE;
        for (int i = 0; i < sortedYs.size(); i++) {
            double absY = Math.abs(sortedYs.get(i));
            if (absY < minAbsY) {
                minAbsY = absY;
                anchorIndex = i;
            }
        }

        List<Double> cluster = new ArrayList<>();
        cluster.add(sortedYs.get(anchorIndex));

        int rightAnchor = anchorIndex;
        int leftAnchor = anchorIndex;

        if (anchorIndex + 1 < sortedYs.size()) {
            double rightY = sortedYs.get(anchorIndex + 1);
            if ((rightY * sortedYs.get(anchorIndex) <= 0)
                    && Math.abs(rightY - sortedYs.get(anchorIndex)) <= 2.5) {
                cluster.add(rightY);
                rightAnchor = anchorIndex + 1;
            }
        }

        if (rightAnchor == anchorIndex && anchorIndex - 1 >= 0) {
            double leftY = sortedYs.get(anchorIndex - 1);
            if ((leftY * sortedYs.get(anchorIndex) <= 0)
                    && Math.abs(sortedYs.get(anchorIndex) - leftY) <= 2.5) {
                cluster.add(leftY);
                leftAnchor = anchorIndex - 1;
            }
        }

        for (int i = rightAnchor + 1; i < sortedYs.size(); i++) {
            double currentY = sortedYs.get(i);
            double prevY = sortedYs.get(i - 1);
            if (Math.abs(currentY - prevY) <= 1.7) {
                cluster.add(currentY);
            } else {
                break;
            }
        }

        for (int i = leftAnchor - 1; i >= 0; i--) {
            double currentY = sortedYs.get(i);
            double nextY = sortedYs.get(i + 1);
            if (Math.abs(nextY - currentY) <= 1.7) {
                cluster.add(currentY);
            } else {
                break;
            }
        }

        if (cluster.size() > 4) {
            Collections.sort(cluster, Comparator.comparingDouble(Math::abs));
            cluster = cluster.subList(0, 4);
        }

        double calculatedLimit = -1.0;
        if (cluster.size() >= 2) {
            final double maxY = Collections.max(cluster);
            final double minY = Collections.min(cluster);
            final double span = maxY - minY;
            calculatedLimit = Math.min(
                    Math.max(DEFAULT_DYNAMIC_Y_FILTER_MIN, span / 2.0 + DEFAULT_DYNAMIC_Y_FILTER_BUFFER),
                    DEFAULT_DYNAMIC_Y_FILTER_MAX);
        }

        if (mDynamicYFilterLimit == null) {
            mDynamicYFilterLimitInitTime = currentTime;
            if (calculatedLimit > 0) {
                mDynamicYFilterLimit = calculatedLimit;
                mDynamicYFilterLimitFromCluster = true;
                Log.i(TAG, "pl y/yaw: dyn-limit init=%.2f cluster=%d",
                        mDynamicYFilterLimit, cluster.size());
            } else {
                mDynamicYFilterLimit = DEFAULT_DYNAMIC_Y_FILTER_LIMIT;
                mDynamicYFilterLimitFromCluster = false;
                Log.i(TAG, "pl y/yaw: dyn-limit fallback=%.2f", mDynamicYFilterLimit);
            }
        } else if (currentTime - mDynamicYFilterLimitInitTime <= DYNAMIC_Y_FILTER_LEARNING_PERIOD_MS) {
            if (calculatedLimit > mDynamicYFilterLimit) {
                Log.i(TAG, "pl y/yaw: dyn-limit expand %.2f->%.2f cluster=%d",
                        mDynamicYFilterLimit, calculatedLimit, cluster.size());
                mDynamicYFilterLimit = calculatedLimit;
                mDynamicYFilterLimitFromCluster = true;
            }
        }
    }

    private double getLineMidY(PlRespDaoxianInfo.PlRespDaoxianItemInfo line) {
        return (line.getNearOffsetY() + line.getRemoteOffsetY()) / 2.0;
    }

    private double getLineMidZ(PlRespDaoxianInfo.PlRespDaoxianItemInfo line) {
        return (line.getNearOffsetZ() + line.getRemoteOffsetZ()) / 2.0;
    }

    private double getLineAngle(PlRespDaoxianInfo.PlRespDaoxianItemInfo line) {
        final double dirX = line.getRemoteOffsetX() - line.getNearOffsetX();
        final double dirY = line.getRemoteOffsetY() - line.getNearOffsetY();
        return normalizeAngle180(Math.toDegrees(Math.atan2(dirY, dirX)));
    }

    private double getLineLength(PlRespDaoxianInfo.PlRespDaoxianItemInfo line) {
        final double dx = line.getRemoteOffsetX() - line.getNearOffsetX();
        final double dy = line.getRemoteOffsetY() - line.getNearOffsetY();
        final double dz = line.getRemoteOffsetZ() - line.getNearOffsetZ();
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private double normalizeAngle180(double angle) {
        while (angle > 180.0) {
            angle -= 360.0;
        }
        while (angle < -180.0) {
            angle += 360.0;
        }
        return angle;
    }

    private double getAbsAngleDiff(double angle1, double angle2) {
        return Math.abs(normalizeAngle180(angle1 - angle2));
    }

    private double calcMedian(List<Double> values) {
        final List<Double> sortedValues = new ArrayList<>(values);
        Collections.sort(sortedValues);
        final int size = sortedValues.size();
        if (size % 2 == 0) {
            return (sortedValues.get(size / 2 - 1) + sortedValues.get(size / 2)) / 2.0;
        }
        return sortedValues.get(size / 2);
    }

    private double medianAbsDeviation(List<Double> values, double median) {
        final List<Double> deviations = new ArrayList<>();
        for (Double value : values) {
            deviations.add(Math.abs(value - median));
        }
        return calcMedian(deviations);
    }

    private double calcCircularMean(List<Double> angles) {
        if (angles.isEmpty()) {
            return 0.0;
        }
        double sinSum = 0.0;
        double cosSum = 0.0;
        for (double angle : angles) {
            final double angleRad = Math.toRadians(angle);
            sinSum += Math.sin(angleRad);
            cosSum += Math.cos(angleRad);
        }
        return normalizeAngle180(Math.toDegrees(Math.atan2(sinSum, cosSum)));
    }

    private double blendValue(double stableValue, double currentValue, double currentWeight) {
        return stableValue + (currentValue - stableValue) * currentWeight;
    }

    private double blendAngle(double stableAngle, double currentAngle, double currentWeight) {
        final double diff = normalizeAngle180(currentAngle - stableAngle);
        return normalizeAngle180(stableAngle + diff * currentWeight);
    }

    private double stabilizeSimpleLineDesiredVy(double desiredVy, double offsetY, int lineCount) {
        double adjustedVy = desiredVy;
        if (lineCount <= 1) {
            adjustedVy *= SIMPLE_LINE_Y_SINGLE_LINE_GAIN;
        }

        if (Math.abs(offsetY) < SIMPLE_LINE_Y_DEADZONE) {
            adjustedVy = 0.0;
        } else if (mLastSimpleDesiredVy != null
                && adjustedVy * mLastSimpleDesiredVy < 0.0
                && Math.abs(offsetY) < SIMPLE_LINE_Y_REVERSE_SUPPRESS_OFFSET) {
            adjustedVy = 0.0;
        }

        Log.i(TAG, "pl y/yaw: stabilize vy raw=%.2f adjusted=%.2f offset=%.2f lines=%d",
                desiredVy, adjustedVy, offsetY, lineCount);
        mLastSimpleDesiredVy = adjustedVy;
        return adjustedVy;
    }

    private boolean shouldZeroDesiredVy(double desiredVy) {
        return Math.abs(desiredVy) < Y_CONTROL_MIN_EFFECTIVE_SPEED;
    }

    private double stabilizeSimpleLineDesiredVyaw(double desiredVyaw, double angleError, int lineCount) {
        double adjustedVyaw = desiredVyaw;
        if (lineCount <= 1) {
            adjustedVyaw *= SIMPLE_LINE_YAW_SINGLE_LINE_GAIN;
        }

        if (Math.abs(angleError) < YAW_CONTROL_DEADZONE) {
            adjustedVyaw = 0.0;
        } else if (mLastSimpleDesiredVyaw != null
                && adjustedVyaw * mLastSimpleDesiredVyaw < 0.0
                && Math.abs(angleError) < SIMPLE_LINE_YAW_REVERSE_SUPPRESS_ANGLE) {
            adjustedVyaw = 0.0;
        }

        final double maxYawSpeed = lineCount <= 1 ? SIMPLE_LINE_YAW_MAX_SINGLE_LINE : SIMPLE_LINE_YAW_MAX_NORMAL;
        adjustedVyaw = Math.copySign(Math.min(Math.abs(adjustedVyaw), maxYawSpeed), adjustedVyaw);
        if (shouldZeroDesiredVyaw(adjustedVyaw)) {
            adjustedVyaw = 0.0;
        }

        Log.i(TAG, "pl y/yaw: stabilize vyaw raw=%.2f adjusted=%.2f angle=%.2f lines=%d",
                desiredVyaw, adjustedVyaw, angleError, lineCount);
        mLastSimpleDesiredVyaw = adjustedVyaw;
        return adjustedVyaw;
    }

    private boolean shouldZeroDesiredVyaw(double desiredVyaw) {
        return Math.abs(desiredVyaw) < YAW_CONTROL_MIN_EFFECTIVE_SPEED;
    }

    private double getSimpleLineDecayScale(long holdAgeMs, long fullMs, long decayMs) {
        if (holdAgeMs <= fullMs) {
            return 1.0;
        }
        final long decayAge = holdAgeMs - fullMs;
        if (decayAge >= decayMs) {
            return 0.0;
        }
        return 1.0 - (double) decayAge / decayMs;
    }

    private double getSimpleLineYHoldScale(long holdAgeMs, int lineCount) {
        double holdScale = getSimpleLineDecayScale(holdAgeMs, SIMPLE_LINE_Y_HOLD_FULL_MS, SIMPLE_LINE_Y_HOLD_DECAY_MS);
        if (lineCount <= 1) {
            holdScale *= SIMPLE_LINE_Y_HOLD_SINGLE_LINE_GAIN;
        }
        return holdScale;
    }

    private double getSimpleLineYawHoldScale(long holdAgeMs, int lineCount) {
        if (lineCount < SIMPLE_LINE_YAW_HOLD_MIN_LINE_COUNT) {
            return 0.0;
        }
        return getSimpleLineDecayScale(holdAgeMs, SIMPLE_LINE_YAW_HOLD_FULL_MS, SIMPLE_LINE_YAW_HOLD_DECAY_MS);
    }

    private double getDesiredVyNew(double offsetY) {
        final double absOffsetY = Math.abs(offsetY);
        if (absOffsetY < Y_CONTROL_DEADZONE) {
            return 0.0;
        }

        final double desiredVyByP = Y_CONTROL_KP * offsetY;
        final double desiredVyByBrake = calMaxSpeedThatCanStopY(absOffsetY);
        double desiredVyLimit = Math.min(Math.abs(desiredVyByP), desiredVyByBrake);
        desiredVyLimit = Math.min(desiredVyLimit, mSpeedSmoother.getFlyControlParam().getMaxSpeedY());

        double desiredVy = Math.copySign(desiredVyLimit, offsetY);
        if (shouldZeroDesiredVy(desiredVy)) {
            desiredVy = 0.0;
        }
        return desiredVy;
    }

    private double getDesiredVyawNew(double angleError, double size) {
        final double resAngleError = normalizeAngle180(angleError);
        final double absAngleError = Math.abs(resAngleError);
        if (absAngleError < YAW_CONTROL_DEADZONE) {
            return 0.0;
        }

        final double desiredVyawByP = YAW_CONTROL_KP * resAngleError;
        final double rawMaxYawSpeed = size <= 1.0
                ? SIMPLE_LINE_YAW_MAX_SINGLE_LINE / Math.max(SIMPLE_LINE_YAW_SINGLE_LINE_GAIN, 1e-6)
                : SIMPLE_LINE_YAW_MAX_NORMAL;
        final double desiredVyawLimit = Math.min(Math.abs(desiredVyawByP), rawMaxYawSpeed);
        double desiredVyaw = Math.copySign(desiredVyawLimit, resAngleError);
        if (shouldZeroDesiredVyaw(desiredVyaw)) {
            desiredVyaw = 0.0;
        }
        return desiredVyaw;
    }

    private double calMaxSpeedThatCanStopY(double distance) {
        final double deceleration = mSpeedSmoother.getFlyControlParam().getMaxDecelerationY();
        final double reactionTime = mSpeedSmoother.getFlyControlParam().getReactionTimeH();
        return FlyControlUtil.computeSafeVxByBraking(distance, deceleration, reactionTime);
    }

    private Double calcTwoLineCenterIfValid(List<Double> midYs) {
        if (midYs == null || midYs.size() < 2) {
            return null;
        }
        if (!mDynamicYFilterLimitFromCluster || mDynamicYFilterLimit == null) {
            return null;
        }
        final double inferredSpan = (mDynamicYFilterLimit - DEFAULT_DYNAMIC_Y_FILTER_BUFFER) * 2.0;
        if (inferredSpan <= 0.0) {
            return null;
        }
        Double closestNegative = null;
        Double closestPositive = null;
        for (double y : midYs) {
            if (y <= -TWO_LINE_STRUCTURE_MIN_SIGN_Y) {
                if (closestNegative == null || y > closestNegative) {
                    closestNegative = y;
                }
            } else if (y >= TWO_LINE_STRUCTURE_MIN_SIGN_Y) {
                if (closestPositive == null || y < closestPositive) {
                    closestPositive = y;
                }
            }
        }
        if (closestNegative == null || closestPositive == null) {
            return null;
        }
        final double span = closestPositive - closestNegative;
        if (span < TWO_LINE_STRUCTURE_MIN_SEPARATION_Y) {
            return null;
        }
        if (span > inferredSpan * 1.1) {
            return null;
        }
        return (closestNegative + closestPositive) / 2.0;
    }

    private boolean isTwoLinePreferActive(long currentTime) {
        return mLastTwoLineCenterUpdateTime > 0L
                && currentTime - mLastTwoLineCenterUpdateTime <= TWO_LINE_PREFER_MS;
    }

    private static final class ValueFilterContext {
        private final double medianY;
        private final double medianZ;
        private final double maxYOffset;
        private final double maxZOffset;
        private final double minLength;
        private final double yFilterCenter;
        private final double currentYFilterLimit;

        private ValueFilterContext(double medianY,
                                   double medianZ,
                                   double maxYOffset,
                                   double maxZOffset,
                                   double minLength,
                                   double yFilterCenter,
                                   double currentYFilterLimit) {
            this.medianY = medianY;
            this.medianZ = medianZ;
            this.maxYOffset = maxYOffset;
            this.maxZOffset = maxZOffset;
            this.minLength = minLength;
            this.yFilterCenter = yFilterCenter;
            this.currentYFilterLimit = currentYFilterLimit;
        }
    }

    private static final class LineTargetResult {
        private final double offsetY;
        private final double daoxianAngle;
        private final int lineCount;

        private LineTargetResult(double offsetY, double daoxianAngle, int lineCount) {
            this.offsetY = offsetY;
            this.daoxianAngle = daoxianAngle;
            this.lineCount = lineCount;
        }
    }
}
