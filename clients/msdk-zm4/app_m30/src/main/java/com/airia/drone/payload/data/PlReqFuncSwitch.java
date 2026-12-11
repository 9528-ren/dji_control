package com.airia.drone.payload.data;

import com.airia.drone.payload.util.PlUtil;

public class PlReqFuncSwitch {
    /**
     * 1、杆头检测
     * 2、包络线
     * 3、路径搜索
     * 4、slam算法
     * 5、导线检测
     * 6、bag录制
     */
    public static final byte FUNC_INVALID = (byte) 0xFF;
    public static final byte FUNC_TOWER_DETECT = 0x01;
    public static final byte FUNC_OBS = 0x02;
    public static final byte FUNC_PATH_SAFETY = 0x04;
    public static final byte FUNC_SLAM = 0x08;
    public static final byte FUNC_CHANNEL_DETECT = 0x10;
    public static final byte FUNC_BAG_RECORD = 0x20;


    private byte data;
    
    public PlReqFuncSwitch() {
        data = 0x00;
    }

    public static boolean hasFunItem(byte data, byte func) {
        return (data & func) != 0;
    }

    public void updateFunItem(byte func, boolean add) {
        if (add) {
            addFunItem(func);
        } else {
            removeFunItem(func);
        }
    }

    public void addFunItem(byte func) {
        this.data |= func;
    }

    public void removeFunItem(byte func) {
        this.data &= ~func;
    }

    public boolean hasFunItem(byte func) {
        return (this.data & func) != 0;
    }

    public void setData(byte data) {
        this.data = data;
    }

    public byte getData() {
        return data;
    }

    @Override
    public String toString() {
        return "PlReqFuncSwitch{" +
                "data=" + PlUtil.byteToBinaryString(data) +
                '}';
    }
}
