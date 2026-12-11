package com.airia.drone.data;


import com.tencent.mars.xlog.Log;

import dji.sdk.keyvalue.value.remotecontroller.ControlMode;

public class AiriaRcStickMoveData {
    private static AiriaRcStickMoveData instance = new AiriaRcStickMoveData();

    public static AiriaRcStickMoveData getInstance() {
        return instance;
    }

    /**
     * 摇杆从左到右是-660到660，从下到上是-660到660
     */
    private float leftH, leftV, rightH, rightV;
    private ControlMode rcControlMode = ControlMode.UNKNOWN;


    public ControlMode getRcControlMode() {
        return rcControlMode;
    }

    public void setRcControlMode(ControlMode rcControlMode) {
        this.rcControlMode = rcControlMode;
    }

    public float getLeftH() {
        return leftH;
    }

    public void setLeftH(float leftH) {
        this.leftH = leftH;
    }

    public float getLeftV() {
        return leftV;
    }

    public void setLeftV(float leftV) {
        this.leftV = leftV;
    }

    public float getRightH() {
        return rightH;
    }

    public void setRightH(float rightH) {
        this.rightH = rightH;
    }

    public float getRightV() {
        return rightV;
    }

    public void setRightV(float rightV) {
        this.rightV = rightV;
    }

    @Override
    public String toString() {
        return "AiriaRcStickMoveData{" +
                "rcControlMode=" + rcControlMode +
                ", leftH=" + leftH +
                ", leftV=" + leftV +
                ", rightH=" + rightH +
                ", rightV=" + rightV +
                '}';
    }

    public void checkManual() {
        if (Math.abs(leftH) + Math.abs(leftV) +
                Math.abs(rightH) + Math.abs(rightV) > 30) {
            Log.i("拨杆", "动杆中 " + this);
        }
    }
}
