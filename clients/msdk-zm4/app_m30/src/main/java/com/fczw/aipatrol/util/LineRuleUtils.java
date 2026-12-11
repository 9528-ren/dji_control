package com.fczw.aipatrol.util;

import android.text.TextUtils;

import androidx.annotation.Nullable;

import com.airia.drone.application.App;
import com.fczw.aipatrol.data.status.SceneMode;
import com.fczw.aipatrol.wp.PointRecorder;
import com.tencent.mars.xlog.Log;

import java.io.File;
import java.io.FilenameFilter;
import java.util.Arrays;

public class LineRuleUtils {
    private static final String TAG = "Patrol@LineRuleUtils";
    public static final String LABEL_KV = "kV";
    public static final String LABEL_LINE = "线";

    public static String buildRouteFileName(String name) {
        return String.format("%s.json", name);
    }

    public static @Nullable String buildAndCheckLineName(String kv, String next) {
        String lineName = String.format("%s%s%s%s", kv, LABEL_KV, next, LABEL_LINE);
        if (checkLineNameError(lineName)) {
            return null;
        }
        return lineName;
    }

    public static @Nullable Integer getKvOrNullFromLineName(String lineName) {
        int index = indexOfKv(lineName);
        if (index > 0) {
            try {
                return Integer.parseInt(lineName.substring(0, index));
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }

    public static int getKvFromLineName(String lineName) {
        int indexOfKv = indexOfKv(lineName);
        int kVNumber = -1;
        String kvNumberStr;
        if (indexOfKv > 0) {
            kvNumberStr = lineName.substring(0, indexOfKv);
            try {
                kVNumber = Integer.parseInt(kvNumberStr);
            } catch (Exception e) {
                Log.i(TAG, kvNumberStr + " kvNumberStr parseInt error");
            }
        }
        if (kVNumber == -1) {
            kVNumber = App.getInstance().getLoginUserDetailData().sceneId == 2 ? 10 : 220;
        }
        return kVNumber;
    }

    public static boolean checkLineNameError(String lineName) {
        Log.i(TAG, "checkLineName:" + lineName);
        if (TextUtils.isEmpty(lineName)) {
            ToastUtils.setResultToToast("请填写线路名称");
            return true;
        }
        int indexOfKv = indexOfKv(lineName);
        String kvDes = null;
        if (indexOfKv > 0) {
            kvDes = lineName.substring(indexOfKv, indexOfKv + 2);
        }
        Log.i(TAG, "kv des: " + kvDes);
        if (indexOfKv <= 0 || !lineName.endsWith("线") || lineName.split(kvDes).length > 2) {
            ToastUtils.setResultToToast("请按照 多少kV什么线 的格式填写线路名称");
            return true;
        }
        if (lineName.contains("/")) {
            ToastUtils.setResultToToast("线路名称不能包含/");
            return true;
        }
        String kvNumberStr = lineName.split(kvDes)[0];
        int kVNumber = -1;
        try {
            kVNumber = Integer.parseInt(kvNumberStr);
        } catch (Exception e) {
            Log.i(TAG, kvNumberStr + " kvNumberStr parseInt error");
        }
        if (kVNumber == -1) {
            ToastUtils.setResultToToast("线路名称kV前必须为数字");
            return true;
        }
        if (App.getInstance().getLoginUserDetailData().sceneId == SceneMode.SCENE_MODE_PD.sceneId) {
            if (kVNumber > 35) {
                Log.i(TAG, "在配网模式下大于35kV为输电塔");
                ToastUtils.setResultToToast("线路必须为配电线路");
                return true;
            }
        } else {
            if (kVNumber < 35) {
                Log.i(TAG, "在输电模式下小于35kV为配电塔");
                ToastUtils.setResultToToast("线路必须为输电线路");
                return true;
            }
        }
        if (lineName.trim().contains(" ")) {
            ToastUtils.setResultToToast("线路名称里不能有空格");
            return true;
        }
        String[] line = lineName.split("线", -1);
        //split("线", -1) 不忽略任何一个分隔符，所以最后一位是空
        //例：10kV测试线 -->[10kV测试, ]
        Log.i(TAG, "line:" + Arrays.toString(line));
        for (int i = 0; i < line.length - 1; i++) {
            if (line[i].isEmpty()) {
                ToastUtils.setResultToToast("线路名称里不能有连续的“线”字！");
                return true;
            }
        }
        return false;
    }

    public static boolean checkTowerNameError(String towerName) {
        Log.i(TAG, "checkTowerName:" + towerName);
        if (TextUtils.isEmpty(towerName)) {
            ToastUtils.setResultToToast("请填写杆塔名称");
            return true;
        }
        if (towerName.contains("/")) {
            ToastUtils.setResultToToast("杆塔名称不能包含/");
            return true;
        }
//        if (towerName.contains(" ")) {
//            ToastUtils.setResultToToast("杆塔名称里不能有空格");
//            return true;
//        }
        if (towerName.contains(",") || towerName.contains("，")) {
            ToastUtils.setResultToToast("杆塔名称里不能有逗号");
            return true;
        }
        if (towerName.contains("。")) {
            ToastUtils.setResultToToast("杆塔名称里不能有句号");
            return true;
        }
        return false;
    }

    public static int indexOfKv(String lineName) {
        return lineName.toLowerCase().indexOf("kv");
    }

    public static boolean isTowerExist(String lineName, String towerName) {
        File file = new File((PointRecorder.getInstance().isPeiWangRecord() ? App.getInstance().getPdRecordPointFolderPath() : App.getInstance().getSdRecordPointFolderPath()) + lineName + "/");
        String[] towerNames = file.list(new FilenameFilter() {
            @Override
            public boolean accept(File dir, String name) {
                return name.contains(towerName);
            }
        });
        if (towerNames != null && towerNames.length > 0) {
            ToastUtils.setResultToToast(lineName + towerName + "当前杆塔已经采过了，如果确认覆盖旧航迹的话，请长按按钮");
            return true;
        }
        return false;
    }
}
