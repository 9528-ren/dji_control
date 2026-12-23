package com.airia.drone.callback;

/**
 * 路点任务进度回调
 */
public interface WaypointMissionCallback {
    void uploadProgressChange(int progress, int total);

    void onMissionStart();

    void onRectifyTimeOn(int targetWaypointIndex, boolean fastModeEnable, boolean rectifyEnable, int pointHoverTime);


    void onMissionFinish(String des);

    void onCommandFail(String error);

    void onLoadSucceed();
    void onUploadSucceed(String missionId);
    void onReadyForStart();
    void onStartSucceed();
    void onPauseSucceed();
    void onResumeSucceed();
    void onStopSucceed();
}
