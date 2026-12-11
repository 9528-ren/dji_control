package com.fczw.aipatrol.autopilot.shudian.jijian;

import android.graphics.RectF;

import dji.v5.ux.cameracore.widget.fpvinteraction.ManualHelpType;

public interface JiJianNavEventNotifier {
    void onStart();

    void onEnterNextStage();

    void onDone();

    void onFail(Exception e);

    /**
     * @param towerLat         塔中心纬度
     * @param towerLon         塔中心经度
     * @param towerAbsoluteAlt 塔顶海拔高度
     */
    void onTowerInfoFixed(double towerLat, double towerLon, double towerAbsoluteAlt);

    /***
     *  拍照stage里完成了某一部分拍照后回调通知外部
     * @param stageIndex 当前拍照的stage在stageList中的Index
     * @param partIndex 当前拍照部分在该stage里的序号，当前是0、1、2，对应上、中、下
     * @param towerPanoramaRect  塔全貌框
     * @param towerPartRect  拍照部分框
     * @param photoCount  拍照计划数
     */
    void onSideStagePartShotOver(int stageIndex, int partIndex, RectF towerPanoramaRect,
                                 RectF towerPartRect, int photoCount);

    /**
     * 识别目标后拍照前清除目标框
     */
    void clearTrackingView();

    /**
     * 刷新照片flag: WIDE，ZOOM，INFRARED,SUPER_RESOLUTION;
     */
    void refreshPhotoFlag(boolean isWide);

    void changeManualType(ManualHelpType manualHelpType);
}
