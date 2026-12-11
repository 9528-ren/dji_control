package com.fczw.aipatrol.autopilot.peiwang.wp;

import androidx.annotation.Nullable;

import com.fczw.aipatrol.data.TowerPointData;
import com.fczw.aipatrol.data.PointSimpleData;
import com.fczw.aipatrol.util.FileUtil;
import com.fczw.aipatrol.util.GsonUtil;

import java.io.File;
import java.util.List;

public class WpUtil {
    public static PointSimpleData loadTowerTopShootPointFromWpFile(File wpFile) {
        String wpJson = FileUtil.readContentFromFile(wpFile);
        if (wpJson != null) {
            TowerPointData towerPointData = GsonUtil.fromJson(wpJson, TowerPointData.class);
            if (towerPointData != null) {
                List<PointSimpleData> wayPointList = towerPointData.getWayPointList();
                PointSimpleData targetPointData = findTowerTopShootPoint(wayPointList);
                return targetPointData;
            }
        }
        return null;
    }

    public static @Nullable PointSimpleData findTowerTopShootPoint(@Nullable List<PointSimpleData> list) {
        if (list == null || list.size() < 1) {
            return null;
        }
        String targetDevicePartName6 = "塔头上侧";
        String targetDevicePartName7 = "塔顶位置";
        for (PointSimpleData item : list) {
            if (targetDevicePartName6.equals(item.getDevicePartName()) || targetDevicePartName7.equals(item.getDevicePartName())) {
                return item;
            }
        }
        return null;
    }
}
