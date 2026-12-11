package com.fczw.aipatrol.autopilot.peiwang.data;

/**
 * @ClassName TowerAttrBean
 * @Description 杆塔属性（根据识别结果检测出来的gatn
 * @Date 2024/9/19 17:33
 */
public class TowerAttrBean {
    private boolean isStraightTower;
    private boolean isCornerTower;
    private boolean isTransformer;

    private boolean isNaiZhang;

    private boolean isFirstTower;
    private boolean isLastTower;

    private boolean isZhiChuTower;

    private boolean firstConfirm;

    private boolean isNearTower=false;

    private boolean hasDevices;


    public boolean isNearTower() {
        return isNearTower;
    }

    public void setNearTower(boolean nearTower) {
        isNearTower = nearTower;
    }

    public boolean isFirstTower() {
        return isFirstTower;
    }

    public void setFirstTower(boolean firstTower) {
        isFirstTower = firstTower;
    }

    public boolean isLastTower() {
        return isLastTower;
    }

    public void setLastTower(boolean lastTower) {
        isLastTower = lastTower;
    }

    public boolean isFirstConfirm() {
        return firstConfirm;
    }

    public void setFirstConfirm(boolean firstConfirm) {
        this.firstConfirm = firstConfirm;
    }

    public boolean isHasDevices() {
        return hasDevices;
    }

    public void setHasDevices(boolean hasDevices) {
        this.hasDevices = hasDevices;
    }

    public TowerAttrBean(boolean isStraightTower, boolean isCornerTower, boolean isNaiZhang) {
        this.isStraightTower = isStraightTower;
        this.isCornerTower = isCornerTower;
        this.isNaiZhang = isNaiZhang;
    }

    public boolean isStraightTower() {
        return isStraightTower;
    }

    public void setStraightTower(boolean straightTower) {
        isStraightTower = straightTower;
    }

    public boolean isCornerTower() {
        return isCornerTower;
    }

    public void setCornerTower(boolean cornerTower) {
        isCornerTower = cornerTower;
    }

    public boolean isTransformer() {
        return isTransformer;
    }

    public void setTransformer(boolean transformer) {
        isTransformer = transformer;
    }

    public boolean isNaiZhang() {
        return isNaiZhang;
    }

    public void setNaiZhang(boolean naiZhang) {
        isNaiZhang = naiZhang;
    }

    public boolean isZhiChuTower() {
        return isZhiChuTower;
    }

    public void setZhiChuTower(boolean zhiChuTower) {
        isZhiChuTower = zhiChuTower;
    }


    @Override
    public String toString() {
        return "TowerAttrBean{" +
                "isStraightTower=" + isStraightTower +
                ", isCornerTower=" + isCornerTower +
                ", isTransformer=" + isTransformer +
                ", isNaiZhang=" + isNaiZhang +
                ", isFirstTower=" + isFirstTower +
                ", isLastTower=" + isLastTower +
                ", isZhiChuTower=" + isZhiChuTower +
                ", firstConfirm=" + firstConfirm +
                ", isNearTower=" + isNearTower +
                ", hasDevices=" + hasDevices +
                '}';
    }
}
