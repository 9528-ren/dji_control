package com.fczw.aipatrol.autopilot.peiwang;

import com.fczw.aipatrol.autopilot.peiwang.data.TowerAttrBean;
import com.fczw.aipatrol.autopilot.peiwang.data.TowerShotStrategy;

import cn.maicro.util.Result;
import dji.v5.ux.cameracore.widget.fpvinteraction.ManualHelpType;

public interface PeiWangNavEventNotifier {
    void onStart();

    void onEnterNextStage();

    void onDone();

    void onFail(Exception e);

    /**
     * @param relativeAltToTowerTop 飞机当前高度距离塔顶高度差
     */
    void onTowerInfoFixed(double relativeAltToTowerTop, TowerShotStrategy towerShotStrategy);

    /**
     * 识别目标后拍照前清除目标框
     */
    void clearTrackingView();


    void changeManualType(ManualHelpType manualHelpType);

    /**
     * 当前巡的塔的杆塔名称和线路名称确认
     */
    void notifyTowerNameConfirmed(TowerAttrBean towerAttrBean);

    /**
     * 如未操作消除对话框
     */
    void dismissDialog();

    /**
     * 基于当前交叉塔切换到新分支(主分支或者新分支)
     *
     * @param lineName
     */
    void changeToFatherOrChildLine(String lineName);

    /**
     * 当前巡的杆塔的塔上设备拍摄是否下降确认
     */
    void notifyDownShootConfirmed();

    void notifyNavPause();

    //塔号牌是否下降拍摄
    void notifyDownShootNoConfirm(double downHeight);

    void notifyConfirmTerrainType();

    //是否手动补拍
    void notifyManualAddPointConfirm();

    //是否显示人工采塔
    void notifyManualCollectTowerShow(boolean show);

    /**
     * 根据筛选的目标框进行更改颜色
     */
    void notifyUpdateTargetTowerView(Result result);
}
