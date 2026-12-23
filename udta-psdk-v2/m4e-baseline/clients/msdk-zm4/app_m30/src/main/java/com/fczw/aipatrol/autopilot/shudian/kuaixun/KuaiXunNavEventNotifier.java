package com.fczw.aipatrol.autopilot.shudian.kuaixun;

import com.fczw.aipatrol.autopilot.shudian.kuaixun.data.KuaiXunTowerSideShootStrategy;

import dji.v5.ux.cameracore.widget.fpvinteraction.ManualHelpType;

public interface KuaiXunNavEventNotifier {
    void onStart();

    void onEnterNextStage();

    void onDone();

    void onFail(Exception e);

    void onTowerInfoFixed(KuaiXunTowerSideShootStrategy towerShotStrategy);

    /**
     * 识别目标后拍照前清除目标框
     */
    void clearTrackingView();

    void changeManualType(ManualHelpType manualHelpType);

    void notifyTowerNameConfirmed(String towerName);

    /**
     * 如未操作消除对话框
     */
    void dismissDialog();

}
