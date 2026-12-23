package com.fczw.aipatrol.wp;

public interface FLyCallback {

    void onFinish();

    //未开始执行发生错误，飞机还未移动，可利用速度位移
    void onStartError(String error);

    //执行后发生错误,飞机位置未知，不再利用速度位移
    void onExecuteError(String error);
}
