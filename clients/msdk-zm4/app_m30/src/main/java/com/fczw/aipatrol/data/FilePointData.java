package com.fczw.aipatrol.data;

import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.airia.drone.application.App;
import com.amap.api.maps.model.LatLng;
import com.amap.api.services.core.LatLonPoint;
import com.amap.api.services.geocoder.RegeocodeResult;
import com.fczw.aipatrol.util.TowerFileParser;
import com.fczw.aipatrol.util.WeatherAndGeocodeSearcher;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class FilePointData {
    //航迹文件路径
    public String pointFilePath;
    //航迹文件包含的杆塔经纬度列表
    public List<LatLng> towerLatLngs;
    //航迹文件包含的名称列表（线路名_杆塔名）
    public List<String> names;
    //航迹文件包含的不重复的线路名称列表
    public List<String> lineNames;
    //航迹文件包含的杆塔名列表
    public List<String> towerNames;
    //航迹文件第一个杆塔的创建时间
    public String createdTime;
    //航迹文件的第一个杆塔地址
    public String towerLocation;
    //航迹文件里包含的杆塔点位信息列表
    public List<TowerPointData> dataList;


    /**
     * do not instance in main thread
     *
     * @param pointFilePath
     */
    public FilePointData(String pointFilePath) {
        this.pointFilePath = pointFilePath;
        if (pointFilePath != null) {
            File file = new File(pointFilePath);
            if (file.exists() && !file.isDirectory()) {
                dataList = new ArrayList<>();
                try {
                    if (file.getName().contains("trl")) {
                        dataList.addAll(TowerFileParser.parseTrl(file));
                    } else if (file.getName().contains(".kml")) {
                        dataList.addAll(TowerFileParser.parseKml(file));
                    } else if (file.getName().contains(".json")) {
                        dataList.addAll(TowerFileParser.parseRecordPointJson(file));
                    }
                } catch (Exception e) {
                    e.printStackTrace();
                    return;
                }
                if (!dataList.isEmpty()) {
                    for (TowerPointData towerPointData : dataList) {
                        towerPointData.fixDevicePartName();
                        towerPointData.fixMediaName();
                    }
                    try {
                        Collections.sort(dataList, TowerPointData.TowerPointDataComparator);
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                    towerLatLngs = new ArrayList<>();
                    names = new ArrayList<>();
                    lineNames = new ArrayList<>();
                    towerNames = new ArrayList<>();
                    for (TowerPointData pointData : dataList) {
                        towerLatLngs.add(pointData.getTowerLatLng());
                        names.add(pointData.getName());
                        if (!lineNames.contains(pointData.getLineName())) {
                            if (pointData.getLineName() != null) {
                                lineNames.add(pointData.getLineName());
                            }
                        }
                        if (pointData.getTowerName() != null) {
                            towerNames.add(pointData.getTowerName());
                        }
                    }
                    if (!towerLatLngs.isEmpty() && towerLatLngs.get(0) != null) {
                        RegeocodeResult regeocode = WeatherAndGeocodeSearcher.getInstance()
                                .fetchRegeocode(new LatLonPoint(towerLatLngs.get(0).latitude,
                                        towerLatLngs.get(0).longitude));
                        if (regeocode != null && regeocode.getRegeocodeAddress() != null) {
                            towerLocation = regeocode.getRegeocodeAddress().getFormatAddress();
                        }
                    }
                    createdTime = dataList.get(0).getCreatedTime();
                }
            }
        }
    }

    public String getNamesDescription() {
        if (names != null && !names.isEmpty()) {
            if (names.size() == 1) {
                return names.get(0);
            }
            String spilt = names.get(0).contains(App.APPEND_STR) ? App.APPEND_STR : "-";
            String[] line_towerName = names.get(0).split(spilt);
            String line = line_towerName[0];
            return names.get(0) + "到" + names.get(names.size() - 1).replace(line, "");
        }
        return "";
    }

    public String getLineNamesDescription() {
        if (lineNames != null && !lineNames.isEmpty()) {
            if (lineNames.size() == 1) {
                return lineNames.get(0);
            }
            StringBuilder stringBuilder = new StringBuilder();
            for (int i = 0; i < lineNames.size(); i++) {
                stringBuilder.append(lineNames.get(i));
                if (i < lineNames.size() - 1) {
                    stringBuilder.append(",");
                }
            }
            return stringBuilder.toString();
        }
        return "";
    }

    public String getMainLineNameDescription() {
        if (lineNames != null && !lineNames.isEmpty()) {
            if (lineNames.size() == 1) {
                return lineNames.get(0);
            }
            for (int i = 0; i < lineNames.size(); i++) {
                if (lineNames.get(i).split("线").length == 1) {
                    return lineNames.get(i);
                }
            }
        }
        return "";
    }

    public String getTowerNamesDescription() {
        if (towerNames != null && !towerNames.isEmpty()) {
            if (towerNames.size() == 1) {
                return towerNames.get(0);
            }
            return towerNames.get(0) + "到" + towerNames.get(towerNames.size() - 1);
        }
        return "";
    }

    public int getPointCount() {
        int count = 0;
        if (dataList != null && !dataList.isEmpty()) {
            for (int i = 0; i < dataList.size(); i++) {
                count += dataList.get(i).getPointCount();
            }
        }
        return count;
    }

    public int getPhotoCount() {
        int count = 0;
        if (dataList != null && !dataList.isEmpty()) {
            for (int i = 0; i < dataList.size(); i++) {
                count += dataList.get(i).getPhotoCount();
            }
        }
        return count;
    }

    public boolean fit(String filter) {
        if (TextUtils.isEmpty(filter)) {
            return false;
        }
        if (names != null) {
            for (String name : names) {
                if (name.toLowerCase().contains(filter.toLowerCase())) {
                    return true;
                }
            }
        }
        if (towerLocation != null && towerLocation.contains(filter)) {
            return true;
        }
        return false;
    }

    public List<String> getNames() {
        return names;
    }

     public List<TowerPointData> getDataList() {
        return dataList;
    }

    @Override
    public boolean equals(@Nullable Object obj) {
        return obj instanceof FilePointData && pointFilePath != null && pointFilePath.equals(((FilePointData) obj).pointFilePath);
    }

    @NonNull
    @Override
    public String toString() {
        return "FilePointData{" +
                "pointFilePath='" + pointFilePath + '\'' +
                ", towerLatLngs=" + towerLatLngs +
                ", names=" + names +
                ", lineNames=" + lineNames +
                ", towerNames=" + towerNames +
                ", createdTime='" + createdTime + '\'' +
                ", towerLocation='" + towerLocation + '\'' +
                ", dataList=" + dataList +
                '}';
    }
}
