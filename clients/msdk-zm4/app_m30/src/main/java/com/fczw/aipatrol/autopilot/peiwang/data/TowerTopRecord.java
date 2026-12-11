package com.fczw.aipatrol.autopilot.peiwang.data;

import androidx.annotation.NonNull;

import java.util.Locale;

public class TowerTopRecord {
    private double currentRelativeHeight;
    private Double currentAbsoluteHeight;
    private double currentTowerTopRectWidth;
    private double yawAngle;
    private Double realDistanceToTopInM;
    private Double topRealWidthInM;

    public double getCurrentRelativeHeight() {
        return currentRelativeHeight;
    }

    public Double getCurrentAbsoluteHeight() {
        return currentAbsoluteHeight;
    }

    public double getCurrentTowerTopRectWidth() {
        return currentTowerTopRectWidth;
    }

    public Double getRealDistanceToTopInM() {
        return realDistanceToTopInM;
    }

    public String getHeightToTowerTopInM() {
        if (realDistanceToTopInM != null && realDistanceToTopInM < 5) {
            return String.format(Locale.CHINESE, "离塔高度:%.1f", realDistanceToTopInM.floatValue());
        } else {
            return "目标大小合适，离塔高度位置合格";
        }
    }

    public Double getTopRealWidthInM() {
        return topRealWidthInM;
    }

    public TowerTopRecord(double currentRelativeHeight, Double currentAbsoluteHeight,
                          double currentTowerTopRectWidth, double currentTowerTopRectHeight,
                          double yawAngle) {
        this.currentRelativeHeight = currentRelativeHeight;
        this.currentAbsoluteHeight = currentAbsoluteHeight;
        this.currentTowerTopRectWidth = currentTowerTopRectWidth;
        this.yawAngle = yawAngle;
    }

    public double getAlt() {
        return currentAbsoluteHeight != null ? currentAbsoluteHeight : currentRelativeHeight;
    }

    public boolean isReliable(@NonNull TowerTopRecord towerTopRecord) {
        return (getAlt() - towerTopRecord.getAlt()) *
                (currentTowerTopRectWidth - towerTopRecord.currentTowerTopRectWidth) < 0 &&
                Math.abs(getAlt() - towerTopRecord.getAlt()) > 0.3;
    }

    public boolean calculateHeight(TowerTopRecord towerTopRecord, int width) {
        if (isReliable(towerTopRecord)) {
            double deltaH = towerTopRecord.getAlt() - getAlt();
            double tan = Math.tan(Math.toRadians(yawAngle / 2));
            topRealWidthInM = deltaH /
                    ((((currentTowerTopRectWidth - towerTopRecord.currentTowerTopRectWidth) /
                            (currentTowerTopRectWidth * towerTopRecord.currentTowerTopRectWidth))
                            * (width / 2)) / tan);
            realDistanceToTopInM = (topRealWidthInM * (width / 2)) / (currentTowerTopRectWidth * tan);
            return true;
        } else {
            return false;
        }
    }

    @Override
    public String toString() {
        return "TowerTopRecord{" +
                "currentRelativeHeight=" + currentRelativeHeight +
                ", currentAbsoluteHeight=" + (currentAbsoluteHeight == null ? 0 : currentAbsoluteHeight) +
                ", currentTowerTopRectWidth=" + currentTowerTopRectWidth +
                ", yawAngle=" + yawAngle +
                ", realDistanceToTopInM=" + (realDistanceToTopInM == null ? 0 : realDistanceToTopInM) +
                ", topRealWidthInM=" + (topRealWidthInM == null ? 0 : topRealWidthInM) +
                '}';
    }
}
