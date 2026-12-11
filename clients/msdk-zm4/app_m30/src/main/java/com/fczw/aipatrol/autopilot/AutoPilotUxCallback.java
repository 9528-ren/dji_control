package com.fczw.aipatrol.autopilot;

public interface AutoPilotUxCallback {
    void onLineNameChanged(String lineName);

    void onTowerNameChanged(String towerName);

    void onStageChanged(String stageDes);

    void onTowerShootChanged(String shoot);

    void notifyWaitFoundTowerConfirm();
}
