package com.fczw.aipatrol.data;

public class STData {
    public boolean fs = false;
    public float kY = 0.55f;

    public STData(boolean fs, float ky) {
        this.fs = fs;
        this.kY = ky;
    }

    public boolean closeTo(boolean _fs, float _ky) {
        if (fs == _fs && Math.abs(kY - _ky) < 0.05) {
            return true;
        }
        return false;
    }

    @Override
    public String toString() {
        return "STData{" +
                "fs=" + fs +
                ", kY=" + kY +
                '}';
    }
}
