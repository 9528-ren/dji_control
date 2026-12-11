package com.airia.drone.core;

import java.util.ArrayList;
import java.util.List;

import dji.sdk.keyvalue.value.remotecontroller.RcButtonAction;

public class AiriaRcButtonActionData {
    private static final AiriaRcButtonActionData instance = new AiriaRcButtonActionData();
    private List<ActionData> cameraActionDataList;
    private List<ActionData> gimbalActionDataList;
    private List<ActionData> flightControlActionDataList;
    private List<ActionData> appActionDataList;
    private List<ActionData> allActionDataList;

    public static AiriaRcButtonActionData getInstance() {
        return instance;
    }

    public List<ActionData> getCameraActionDataList() {
        if (cameraActionDataList == null) {
            cameraActionDataList = new ArrayList<>();
        }
        cameraActionDataList.clear();
        cameraActionDataList.add(updateActionData(RcButtonAction.CUSTOM100, "放大"));
        cameraActionDataList.add(updateActionData(RcButtonAction.CUSTOM101, "缩小"));
        cameraActionDataList.add(updateActionData(RcButtonAction.EVADD, "增加EV值"));
        cameraActionDataList.add(updateActionData(RcButtonAction.EVMINUS, "减小EV值"));
        cameraActionDataList.add(updateActionData(RcButtonAction.IR_CUT, "夜景模式"));
        cameraActionDataList.add(updateActionData(RcButtonAction.CENTERMETERING, "相机中央测光"));
        cameraActionDataList.add(updateActionData(RcButtonAction.CENTERFOCUS, "中央点对焦"));
        cameraActionDataList.add(updateActionData(RcButtonAction.AELOCK, "相机AE lock"));
        cameraActionDataList.add(updateActionData(RcButtonAction.AFMF, "AF/MF"));
        cameraActionDataList.add(updateActionData(RcButtonAction.CUSTOM103, "切换红外显示模式"));
        cameraActionDataList.add(updateActionData(RcButtonAction.SWITCHWIDEZOOM, "广角/变焦画面切换"));
        cameraActionDataList.add(updateActionData(RcButtonAction.SWITCHIRANDVL, "红外/可见光画面切换"));
        cameraActionDataList.add(updateActionData(RcButtonAction.PALETTE_SWITCH, "切换调色盘"));
        cameraActionDataList.add(updateActionData(RcButtonAction.FFC, "触发FFC"));
        cameraActionDataList.add(updateActionData(RcButtonAction.TEMPERATUREALERT, "开启/关闭高温警报"));
        cameraActionDataList.add(updateActionData(RcButtonAction.CAMERASETTING, "相机高级设置"));
        cameraActionDataList.add(updateActionData(RcButtonAction.PLAYBACK, "回放"));
        cameraActionDataList.add(updateActionData(RcButtonAction.UNKNOWN, "未定义"));
        return cameraActionDataList;
    }

    public List<ActionData> getGimbalActionDataList() {
        if (gimbalActionDataList == null) {
            gimbalActionDataList = new ArrayList<>();
        }
        gimbalActionDataList.clear();
        gimbalActionDataList.add(updateActionData(RcButtonAction.GIMBALCENTER, "云台回中"));
        gimbalActionDataList.add(updateActionData(RcButtonAction.GIMBALDOWN, "云台向下"));
        gimbalActionDataList.add(updateActionData(RcButtonAction.GIMBALDOWNCENTER, "云台回中/向下"));
        gimbalActionDataList.add(updateActionData(RcButtonAction.GIMBALPITCH, "云台俯仰回中"));
        gimbalActionDataList.add(updateActionData(RcButtonAction.GIMBALPITCHDOWM, "云台俯仰向下"));
        gimbalActionDataList.add(updateActionData(RcButtonAction.GIMBALPITCHCENTERDOWN, "云台俯仰回中/向下"));
        gimbalActionDataList.add(updateActionData(RcButtonAction.GIMBALMODE, "云台跟随/自由模式切换"));
        gimbalActionDataList.add(updateActionData(RcButtonAction.GIMBAL_YAW_RECENTER, "云台偏航回中"));
        gimbalActionDataList.add(updateActionData(RcButtonAction.UNKNOWN, "未定义"));
        return gimbalActionDataList;
    }

    public List<ActionData> getFlightControlActionDataList() {
        if (flightControlActionDataList == null) {
            flightControlActionDataList = new ArrayList<>();
        }
        flightControlActionDataList.clear();
        flightControlActionDataList.add(updateActionData(RcButtonAction.BEACONON, "夜航灯开启/关闭"));
        flightControlActionDataList.add(updateActionData(RcButtonAction.FOREARM, "隐蔽模式开启/关闭"));
        flightControlActionDataList.add(updateActionData(RcButtonAction.UPDATEHOMEDRONE, "更新HOME点（当前飞行器位置）"));
        flightControlActionDataList.add(updateActionData(RcButtonAction.UPDATEHOMERC, "更新HOME点（当前遥控器位置）"));
        flightControlActionDataList.add(updateActionData(RcButtonAction.UNKNOWN, "未定义"));
        return flightControlActionDataList;
    }

    public List<ActionData> getAppActionDataList() {
        if (appActionDataList == null) {
            appActionDataList = new ArrayList<>();
        }
        appActionDataList.clear();
        appActionDataList.add(updateActionData(RcButtonAction.LIVEVIEWEXPAND, "主辅画面切换"));
        appActionDataList.add(updateActionData(RcButtonAction.SWITCHGIMBALFPV, "辅画面视频源切换"));
        appActionDataList.add(updateActionData(RcButtonAction.MAPSWITCH, "地图/图传画面切换"));
        appActionDataList.add(updateActionData(RcButtonAction.CLOSEDOWNVPS, "启用/禁用视觉定位"));
        appActionDataList.add(updateActionData(RcButtonAction.FULLSCREEN, "全屏模式"));
        appActionDataList.add(updateActionData(RcButtonAction.PINPOINTADD, "新增目标点"));
        appActionDataList.add(updateActionData(RcButtonAction.PINPOINTDELETE, "删除选中目标点"));
        appActionDataList.add(updateActionData(RcButtonAction.PINPOINT_NEXT, "选中下一个目标点"));
        appActionDataList.add(updateActionData(RcButtonAction.PINPOINT_PREVIOUS, "选中上一个目标点"));
        appActionDataList.add(updateActionData(RcButtonAction.LOOK_AT, "看向目标"));
        appActionDataList.add(updateActionData(RcButtonAction.UNKNOWN, "未定义"));
        return appActionDataList;
    }

    public List<ActionData> getAllActionDataList() {
        if (allActionDataList == null) {
            allActionDataList = new ArrayList<>();
        }
        allActionDataList.clear();
        allActionDataList.addAll(getCameraActionDataList());
        allActionDataList.addAll(getGimbalActionDataList());
        allActionDataList.addAll(getFlightControlActionDataList());
        allActionDataList.addAll(getAppActionDataList());
        return allActionDataList;
    }

    public ActionData updateActionData(RcButtonAction rcButtonAction, String actionDescribe) {
        ActionData actionData = new ActionData();
        actionData.setRcButtonAction(rcButtonAction);
        actionData.setActionDescribe(actionDescribe);
        return actionData;
    }

    public static class ActionData {
        private String actionDescribe;
        private RcButtonAction rcButtonAction;

        public RcButtonAction getRcButtonAction() {
            return rcButtonAction;
        }

        public void setRcButtonAction(RcButtonAction rcButtonAction) {
            this.rcButtonAction = rcButtonAction;
        }

        public String getActionDescribe() {
            return actionDescribe;
        }

        public void setActionDescribe(String actionDescribe) {
            this.actionDescribe = actionDescribe;
        }
    }
}
