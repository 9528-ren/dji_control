package com.fczw.aipatrol.data;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class LineTowerDataPack {
    public String lineName;
    public boolean showOnlyUnCheckedTowers = false;
    public boolean haveUnCheckTowers = true;
    public boolean haveExportData = false;
    public long totalFileSize = 0L;


    public String getSizeDescription() {
        long countOfK = totalFileSize / 1024;
        double countOfM = countOfK / 1024f;
        double countOfG = countOfM / 1024f;
        return countOfG > 0.5 ?
                String.format(Locale.CHINESE, "%.1fGB", countOfG) :
                (countOfM > 0.5 ? String.format(Locale.CHINESE, "%.1fMB", countOfM) : "");
    }

    public String getTowersDescription() {
        int totalTowerCount = 0;
        int unCheckTowerCount = 0;
        for (TowerPointData towerPointData : towerPointDataList) {
            if (!towerPointData.areChecked()) {
                unCheckTowerCount++;
            }
            totalTowerCount++;
        }
        return "共" + totalTowerCount + "基塔，未确认" + unCheckTowerCount + "基";
    }

    public List<TowerPointData> towerPointDataList = new ArrayList<>();
    public List<TowerPointData> unCheckedTowerPointDataList = new ArrayList<>();

    public int getPointFileCount(List<TowerPointData> towerPointDataList) {
        return towerPointDataList.size();
    }

    public int getPhotoFileCount(List<TowerPointData> towerPointDataList) {
        int totalPhotoCount = 0;
        for (TowerPointData towerPointData : towerPointDataList) {
            totalPhotoCount += towerPointData.getPhotoCount();
        }
        return totalPhotoCount;
    }

    public List<TowerPointData> getChosenTowerPointDataList() {
        return showOnlyUnCheckedTowers ? unCheckedTowerPointDataList : towerPointDataList;
    }

    public void refresh() {
        haveUnCheckTowers = false;
        long totalSize = 0L;
        for (TowerPointData towerPointData : towerPointDataList) {
            if (!towerPointData.areChecked()) {
                haveUnCheckTowers = true;
            }
            if (towerPointData.getWayPointList() != null && !towerPointData.getWayPointList().isEmpty()) {
                for (int i = 0; i < towerPointData.getWayPointList().size(); i++) {
                    PointSimpleData pointSimpleData = towerPointData.getWayPointList().get(i);
                    if (pointSimpleData.getShotPointPack() != null &&
                            pointSimpleData.getShotPointPack().fileSize > 0 && towerPointData.areChecked()) {
                        totalSize += pointSimpleData.getShotPointPack().fileSize;
                    }
                }
            }
        }
        totalFileSize = totalSize;
    }


    public LineTowerDataPack(String lineName) {
        this.lineName = lineName;
    }

    public void setShowOnlyUnCheckedTowers(boolean showOnlyUnCheckedTowers) {
        this.showOnlyUnCheckedTowers = showOnlyUnCheckedTowers;
        if (showOnlyUnCheckedTowers) {
            unCheckedTowerPointDataList.clear();
            for (TowerPointData towerPointData : towerPointDataList) {
                if (towerPointData.getLastCheck() == null || !towerPointData.getLastCheck()) {
                    unCheckedTowerPointDataList.add(towerPointData);
                }
            }
        }
    }

    public void removeChild(TowerPointData towerPointData) {

        towerPointDataList.remove(towerPointData);
        unCheckedTowerPointDataList.remove(towerPointData);

    }
}
