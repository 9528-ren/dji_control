package com.fczw.aipatrol.util;

import com.tencent.mars.xlog.Log;

import java.util.HashMap;
import java.util.Map;

public enum XlsCellIndex {
    XLS_CELL_INDEX_KV("电压等级", 1),
    XLS_CELL_INDEX_LINE("线路名称", 2),
    XLS_CELL_INDEX_ZHIXIAN("支线名称", 3),
    XLS_CELL_INDEX_TOWER("巡检点名称", 4),
    XLS_CELL_INDEX_LAT("巡检点B/纬度", 5),
    XLS_CELL_INDEX_LON("巡检点A/经度", 6),
    XLS_CELL_INDEX_ALT("巡检点海拔高度/航点海拔高度", 7),
    XLS_CELL_INDEX_SHOOT("拍照部位", 8),
    XLS_CELL_INDEX_YAW("偏航角", 9),
    XLS_CELL_INDEX_PITCH("云台角度", 10),
    ;

    public int index;
    public String description;

    XlsCellIndex(String description, int index) {
        this.index = index;
        this.description = description;
    }

    private static HashMap<String, Integer> cellIndex = new HashMap<>();

    static {
        cellIndex.put(XLS_CELL_INDEX_KV.description, XLS_CELL_INDEX_KV.index);
        cellIndex.put(XLS_CELL_INDEX_LINE.description, XLS_CELL_INDEX_LINE.index);
        cellIndex.put(XLS_CELL_INDEX_ZHIXIAN.description, XLS_CELL_INDEX_ZHIXIAN.index);
        cellIndex.put(XLS_CELL_INDEX_TOWER.description, XLS_CELL_INDEX_TOWER.index);
        cellIndex.put(XLS_CELL_INDEX_LAT.description, XLS_CELL_INDEX_LAT.index);
        cellIndex.put(XLS_CELL_INDEX_LON.description, XLS_CELL_INDEX_LON.index);
        cellIndex.put(XLS_CELL_INDEX_ALT.description, XLS_CELL_INDEX_ALT.index);
        cellIndex.put(XLS_CELL_INDEX_SHOOT.description, XLS_CELL_INDEX_SHOOT.index);
        cellIndex.put(XLS_CELL_INDEX_YAW.description, XLS_CELL_INDEX_YAW.index);
        cellIndex.put(XLS_CELL_INDEX_PITCH.description, XLS_CELL_INDEX_PITCH.index);
    }

    //重置所有条目的index
    public static void reSetCellIndex() {
        for (Map.Entry<String, Integer> item : cellIndex.entrySet()) {
            item.setValue(-1);
        }
    }

    //设置匹配到的index
    public static void setCellIndex(String description, int index) {
        for (Map.Entry<String, Integer> item : cellIndex.entrySet()) {
            if (item.getKey().contains(description)) {
                Log.i("XlsCellIndex", "setCellIndex description:" + description + ";index:" + index);
                item.setValue(index);
                return;
            }
        }
    }

    //获取对应的index
    public static int getCellIndex(String description) {
        for (Map.Entry<String, Integer> item : cellIndex.entrySet()) {
            if (item.getKey().contains(description)) {
                Log.i("XlsCellIndex", "getCellIndex description:" + description + ";index:" + item.getValue());
                return item.getValue();
            }
        }
        Log.i("XlsCellIndex", "getCellIndex 无匹配 description:" + description);
        return -1;
    }

    //检查index，当必备的没有则不做解析
    public static boolean checkCellIndex(boolean isShootData) {
        for (Map.Entry<String, Integer> item : cellIndex.entrySet()) {
            if (item.getValue() == -1) {
                String key = item.getKey();
                Log.i("XlsCellIndex", "checkCellIndex description:" + key + ";index:" + item.getValue());
                if (XLS_CELL_INDEX_KV.description.equals(key)) {
                    return false;
                }
                if (XLS_CELL_INDEX_LINE.description.equals(key)) {
                    return false;
                }
                if (XLS_CELL_INDEX_TOWER.description.equals(key)) {
                    return false;
                }
                if (XLS_CELL_INDEX_LAT.description.equals(key)) {
                    return false;
                }
                if (XLS_CELL_INDEX_LON.description.equals(key)) {
                    return false;
                }
                if (XLS_CELL_INDEX_ALT.description.equals(key)) {
                    return false;
                }
                if (isShootData) {
                    if (XLS_CELL_INDEX_SHOOT.description.equals(key)) {
                        return false;
                    }
                    if (XLS_CELL_INDEX_YAW.description.equals(key)) {
                        return false;
                    }
                    if (XLS_CELL_INDEX_PITCH.description.equals(key)) {
                        return false;
                    }
                }
            }
        }
        Log.i("XlsCellIndex", "checkCellIndex 必须条目均已适配");
        return true;
    }
}
