package com.fczw.aipatrol.autopilot;

public class AutoPilotUxManager {
    private AutoPilotUxCallback mUxCallback;

    public void setUxCallback(AutoPilotUxCallback callback) {
        mUxCallback = callback;
    }

    public void notifyLineNameChanged(String lineName) {
        if (mUxCallback != null) {
            mUxCallback.onLineNameChanged(lineName);
        }
    }

    public void notifyStageChanged(String stageDes) {
        if (mUxCallback != null) {
            mUxCallback.onStageChanged(stageDes);
        }
    }

    public void updateTowerName(String towerName) {
        if (mUxCallback != null) {
            mUxCallback.onTowerNameChanged(towerName);
        }
    }

    public void updateTowerShoot(String towerShoot) {
        if (mUxCallback != null) {
            mUxCallback.onTowerShootChanged(towerShoot);
        }
    }

    public void notifyWaitFoundTowerConfirm() {
        if (mUxCallback != null) {
            mUxCallback.notifyWaitFoundTowerConfirm();
        }
    }
}
