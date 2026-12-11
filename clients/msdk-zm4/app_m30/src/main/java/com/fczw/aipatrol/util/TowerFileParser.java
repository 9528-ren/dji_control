package com.fczw.aipatrol.util;

import android.text.TextUtils;
import android.util.Xml;

import com.airia.drone.application.App;
import com.amap.api.maps.model.LatLng;
import com.fczw.aipatrol.data.ActionData;
import com.fczw.aipatrol.data.PointSimpleData;
import com.fczw.aipatrol.data.RecordPointJsonData;
import com.fczw.aipatrol.data.TowerPointData;
import com.fczw.aipatrol.data.status.SceneMode;
import com.fczw.aipatrol.wp.WayPointKit;
import com.tencent.mars.xlog.Log;

import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.xmlpull.v1.XmlPullParser;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import dji.sdk.keyvalue.value.camera.CameraVideoStreamSourceType;


public class TowerFileParser {

    private static String TAG = "XML";

    // 解决org.apache.poi.javax.xml.stream.FactoryConfigurationError: Providercom.bea.xml.stream.EventFactory
    static {
        System.setProperty(
                "org.apache.poi.javax.xml.stream.XMLInputFactory",
                "com.fasterxml.aalto.stax.InputFactoryImpl"
        );
        System.setProperty(
                "org.apache.poi.javax.xml.stream.XMLOutputFactory",
                "com.fasterxml.aalto.stax.OutputFactoryImpl"
        );
        System.setProperty(
                "org.apache.poi.javax.xml.stream.XMLEventFactory",
                "com.fasterxml.aalto.stax.EventFactoryImpl"
        );
    }

    public static boolean isValidTowerFile(File file) {
        if (file == null || !file.exists()) {
            return false;
        }
        String fileName = file.getName();
        return fileName.contains("trl") ||
                fileName.contains(".kml") ||
                fileName.contains(".json");
    }

    public static List<PointSimpleData> parseTowerFile(String filePath) {
        if (TextUtils.isEmpty(filePath)) {
            return new ArrayList<>();
        }
        List<PointSimpleData> pointSimpleDataList = new ArrayList<>();
        try {
            List<TowerPointData> towerPointDataList = new ArrayList<>();
            if (filePath.contains("trl")) {
                towerPointDataList.addAll(parseTrl(new File(filePath)));
            } else if (filePath.contains("kml")) {
                towerPointDataList.addAll(parseKml(new File(filePath)));
            } else if (filePath.contains(".json")) {
                towerPointDataList.addAll(parseRecordPointJson(new File(filePath)));
            }
            if (!towerPointDataList.isEmpty()) {
                for (int i = 0; i < towerPointDataList.size(); i++) {
                    if (towerPointDataList.get(i).getWayPointList() != null) {
                        pointSimpleDataList.addAll(towerPointDataList.get(i).getWayPointList());
                    }
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return pointSimpleDataList;
    }

    public static List<TowerPointData> loadLocalFileFromPointFolder(String pointFolderPath) {
        List<TowerPointData> towerPointDataArrayList = new ArrayList<>();
        try {
            towerPointDataArrayList.addAll(TowerFileParser.parseTrl(new File(pointFolderPath)));
        } catch (Exception e) {
            e.printStackTrace();
        }
        try {
            towerPointDataArrayList.addAll(TowerFileParser.parseKml(new File(pointFolderPath)));
        } catch (Exception e) {
            e.printStackTrace();
        }
        try {
            towerPointDataArrayList.addAll(TowerFileParser.parseRecordPointJson(new File(pointFolderPath)));
        } catch (Exception e) {
            e.printStackTrace();
        }
        for (TowerPointData towerPointData : towerPointDataArrayList) {
            towerPointData.fixDevicePartName();
            towerPointData.fixMediaName();
        }
        try {
            Collections.sort(towerPointDataArrayList, TowerPointData.TowerPointDataComparator);
        } catch (Exception e) {
            e.printStackTrace();
        }
        Log.i(TAG, "加载完本地航迹" + towerPointDataArrayList.size());
        for (int i = 0; i < towerPointDataArrayList.size(); i++) {
            Log.i(TAG, "本地航迹" + i + " a=" + towerPointDataArrayList.get(i).getName()
                    + " l=" + towerPointDataArrayList.get(i).getLineName() + ", t=" + towerPointDataArrayList.get(i).getTowerName());
            //当遍历到本地航迹文件解析出来的名称，线路名和杆塔名为null，则为无效航迹文件
            if (towerPointDataArrayList.get(i).getName() == null || towerPointDataArrayList.get(i).getLineName() == null || towerPointDataArrayList.get(i).getTowerName() == null) {
                Log.i(TAG, "本地航迹" + i + "不符合规范，名称为null，移除");
                towerPointDataArrayList.remove(i);
                i--;
            }
        }

        for (int i = 0; i < towerPointDataArrayList.size(); i++) {
            try {
                int kVNumber = LineRuleUtils.getKvFromLineName(towerPointDataArrayList.get(i).getLineName());
                if (App.getInstance().getLoginUserDetailData().sceneId == SceneMode.SCENE_MODE_PD.sceneId) {
                    if (kVNumber > 35) {
                        Log.i(TAG, "本地航迹" + i + "在配网模式下大于35kV为输电塔，移除");
                        towerPointDataArrayList.remove(i);
                        i--;
                    }
                } else {
                    if (kVNumber < 35) {
                        Log.i(TAG, "本地航迹" + i + "在输电模式下小于35kV为配电塔，移除");
                        towerPointDataArrayList.remove(i);
                        i--;
                    }
                }
            } catch (Exception exception) {
                Log.i(TAG, "本地航迹" + i + "不符合规范，千伏格式化错误");
//                towerPointDataArrayList.remove(i);
//                i--;
            }

        }

        return towerPointDataArrayList;
    }


    public static List<TowerPointData> parseTrl(File file) throws Exception {
        List<TowerPointData> list = new ArrayList<>();
        if (file == null || !file.exists()) {
            Log.e(TAG, "parseTrl: invalid file name  ");
            return list;
        }
        if (file.isDirectory()) {
            File[] childFiles = file.listFiles();
            for (File childFile : childFiles) {
                try {
                    list.addAll(parseTrl(childFile));
                } catch (Exception e) {
                    Log.printErrStackTrace(TAG, e, "解析" + childFile.getName() + "出错");
                }
            }
        }
        if (!file.getName().contains("trl")) {
            return list;
        }

        TowerPointData towerPointData = null;
        String fileName = file.getName();
        Log.i(TAG, "parse file name " + fileName);

        PointSimpleData pointSimpleData = null;
        //创建xmlPull解析器
        XmlPullParser parser = Xml.newPullParser();
        ///初始化xmlPull解析器
        FileInputStream fileInputStream = null;
        String lineName = "";
        String createdTime = "";
        try {
            fileInputStream = new FileInputStream(file);
        } catch (FileNotFoundException e) {
            e.printStackTrace();
        }
        if (fileInputStream == null) {
            return list;
        }
        parser.setInput(fileInputStream, "utf-8");
        //读取文件的类型
        int type = parser.getEventType();
        com.fczw.aipatrol.data.ActionData actionData = null;

        //无限判断文件类型进行读取
        while (type != XmlPullParser.END_DOCUMENT) {
            switch (type) {
                //开始标签
                case XmlPullParser.START_TAG:
                    if (("LineName").equals(parser.getName())) {
                        if (TextUtils.isEmpty(lineName)) {
                            lineName = parser.nextText();
                            if (lineName.contains("线")) {
                                Log.i(TAG, "加载航迹线路名-原始=" + lineName);
                                if (lineName.contains("线") && !lineName.endsWith("线")) {
                                    lineName = lineName.substring(0, lineName.lastIndexOf("线") + 1);
                                }
                                Log.i(TAG, "加载航迹线路名-修改后=" + lineName);
                                if (towerPointData != null && TextUtils.isEmpty(towerPointData.getLineName())) {
                                    towerPointData.setLineName(lineName);
                                }
                            }
                        }
                    } else if ("CreatedTime".equals(parser.getName())) {
                        createdTime = parser.nextText();
                    } else if ("Tower".equals(parser.getName())) {
                        String towerName = parser.getAttributeValue(0);
                        if (!towerName.startsWith("#")) {
                            towerName = "#" + towerName.replace("#", "");
                        }
                        towerPointData = new TowerPointData();
                        if (lineName.contains("线")) {
                            towerPointData.setLineName(lineName);
                            towerPointData.setName(lineName + App.APPEND_STR + towerName);
                        }
                        towerPointData.setTowerName(towerName);
                        towerPointData.setCreatedTime(createdTime);

                    } else if ("WayPointList".equals(parser.getName())) {
                        towerPointData.setWayPointList(new ArrayList<>());
                    } else if ("HoverPoint".equals(parser.getName())) {
                        pointSimpleData = new PointSimpleData();
                    } else if ("Number".equals(parser.getName())) {
                        String indexString = parser.nextText();
                        try {
                            int index = Integer.parseInt(indexString);
                            pointSimpleData.setIndex(index);
                        } catch (Exception e) {
                            Log.e(TAG, "pull2xml: index " + indexString);
                        }
                    } else if ("HoverLocation".equals(parser.getName())) {
                        String location = parser.nextText();
                        if (!TextUtils.isEmpty(location)) {
                            String[] strings = location.split(" ");
                            if (strings.length == 3) {
                                try {
                                    double lon = Double.parseDouble(strings[0]);
                                    double lat = Double.parseDouble(strings[1]);
                                    double alt = Double.parseDouble(strings[2]);
                                    pointSimpleData.setLat(lat);
                                    pointSimpleData.setLon(lon);
                                    pointSimpleData.setAlt(alt);
                                } catch (NumberFormatException e) {
                                    Log.e(TAG, "pull2xml: location " + location);
                                    e.printStackTrace();
                                }
                            }
                        }

                    } else if ("UAVHeading".equals(parser.getName())) {
                        String headString = parser.nextText();
                        try {
                            double head = Double.parseDouble(headString);
                            pointSimpleData.setHead(head);
                        } catch (Exception e) {
                            Log.e(TAG, "pull2xml: head " + headString);
                            e.printStackTrace();
                        }
                    } else if ("Type".equals(parser.getName())) {
                        actionData = new ActionData();
                        actionData.setType(parser.nextText());
                        if ("3".equals(actionData.getType())) {
                            pointSimpleData.setShoot(true);
                        }
                    } else if ("Param".equals(parser.getName())) {
                        if (actionData != null && "1".equals(actionData.getType())) {
                            String pitchString = parser.nextText();
                            double gimpitch = Double.parseDouble(pitchString);
                            pointSimpleData.setGimbalPitch(gimpitch);
                        }
                        if (actionData != null && "5".equals(actionData.getType())){
                            pointSimpleData.setFocalLength(Integer.valueOf(parser.nextText()));
                            pointSimpleData.setCameraSource(CameraVideoStreamSourceType.ZOOM_CAMERA.name());
                        }
                    } else if ("MediaName".equals(parser.getName())) {
                        pointSimpleData.setMediaName(parser.nextText());
                    } else if ("DisplayName".equals(parser.getName())) {
                        pointSimpleData.setDevicePartName(parser.nextText());
                    }
                    break;
                //结束标签
                case XmlPullParser.END_TAG:
                    if ("Tower".equals(parser.getName())) {
                        towerPointData.setFilled(true);
                        if (TextUtils.isEmpty(towerPointData.getLineName())) {
                            towerPointData.setLineName("未知kV未知线");
                            towerPointData.setName(towerPointData.getLineName() + App.APPEND_STR + towerPointData.getTowerName());
                        }
                        Log.i(TAG, "解析到了一个塔,全称=" + towerPointData.getName()
                                + " ,线路名=" + towerPointData.getLineName()
                                + " ，塔号=" + towerPointData.getTowerName()
                                + ",拍照航点数=" + towerPointData.getPhotoCount()
                                + ",总航点数=" + towerPointData.getPointCount());
                        list.add(towerPointData);
                    } else if ("HoverPoint".equals(parser.getName())) {
                        if (!pointSimpleData.getShoot()) {
                            pointSimpleData.setDevicePartName("安全点");
                        } else {
                            String mediaName = towerPointData.getLineName() + App.APPEND_STR +
                                    towerPointData.getTowerName() + App.APPEND_STR +
                                    pointSimpleData.getDevicePartName() + ".JPG";
                            pointSimpleData.setMediaName(mediaName);
                        }
                        towerPointData.getWayPointList().add(pointSimpleData);
                    }
                    break;
                default:
                    break;
            }
            //继续往下读取标签类型
            type = parser.next();
        }
        try {
            if (fileInputStream != null) {
                fileInputStream.close();
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
        return list;
    }

    public static List<TowerPointData> parseTowerPointDataJson(File file) throws Exception {
        List<TowerPointData> list = new ArrayList<>();
        if (file == null || !file.exists()) {
            Log.e(TAG, "parseTowerPointDataJson: invalid file name  ");
            return list;
        }
        if (file.isDirectory()) {
            File[] childFiles = file.listFiles();
            for (File childFile : childFiles) {
                try {
                    list.addAll(parseTowerPointDataJson(childFile));
                } catch (Exception e) {
                    Log.printErrStackTrace(TAG, e, "解析" + childFile.getName() + "出错");
                }
            }
        }
        if (!file.getName().contains("json")) {
            return list;
        }
        FileInputStream fileInputStream = new FileInputStream(file);
        byte[] datas = new byte[fileInputStream.available()];
        fileInputStream.read(datas);
        String towerPointDataJson = new String(datas);
        TowerPointData towerPointData = GsonUtil.fromJson(towerPointDataJson, TowerPointData.class);
        list.add(towerPointData);
        return list;
    }

    public static List<TowerPointData> parseRecordPointJson(File file) {
        List<TowerPointData> list = new ArrayList<>();
        if (file == null || !file.exists()) {
            Log.e(TAG, "parseRecordPointJson: invalid file name  ");
            return list;
        }
        if (file.isDirectory()) {
            File[] childFiles = file.listFiles();
            for (File childFile : childFiles) {
                try {
                    list.addAll(parseRecordPointJson(childFile));
                } catch (Exception e) {
                    Log.printErrStackTrace(TAG, e, "解析" + childFile.getName() + "出错");
                }
            }
        }
        if (!file.getName().contains("json")) {
            return list;
        }
        Log.i(TAG, "解析文件" + file.getName());
        String recordPointDataJson = "";
        try {
            FileInputStream fileInputStream = new FileInputStream(file);
            byte[] datas = new byte[fileInputStream.available()];
            fileInputStream.read(datas);
            recordPointDataJson = new String(datas);
            RecordPointJsonData recordPointJsonData = GsonUtil.fromJson(recordPointDataJson, RecordPointJsonData.class);
            if (recordPointJsonData == null || recordPointJsonData.getMRecordPointList() == null) {
                TowerPointData towerPointData = GsonUtil.fromJson(recordPointDataJson, TowerPointData.class);
                String temp = towerPointData.getLineName();
                if (!TextUtils.isEmpty(temp)) {
                    towerPointData.setLineName(temp.replace("/", "-"));
                }
                temp = towerPointData.getName();
                if (!TextUtils.isEmpty(temp)) {
                    towerPointData.setName(temp.replace("/", "-"));
                }
                if (towerPointData != null) {
                    if (towerPointData.getWayPointList() != null) {
                        for (PointSimpleData recordPoint : towerPointData.getWayPointList()) {
                            if (recordPoint.getShoot() && TextUtils.isEmpty(recordPoint.getMediaName())) {
                                recordPoint.setMediaName(towerPointData.getLineName()
                                        + App.APPEND_STR + towerPointData.getTowerName()
                                        + App.APPEND_STR + recordPoint.getDevicePartName() + ".JPG");
                            }
                        }
                    }
                    if (file.getAbsolutePath().contains("record")) {
                        towerPointData.setFolderPrefix("采集");
                    } else {
                        towerPointData.setFolderPrefix("非采集");
                    }
                    list.add(towerPointData);
                }
            } else {
                list.add(recordPointJsonData.getConvertedTowerPointData(file.getName()));
            }
        } catch (Exception e) {
            Log.printErrStackTrace(TAG, e, "解析复杂json失败");
            if (TextUtils.isEmpty(recordPointDataJson)) {
                TowerPointData towerPointData = GsonUtil.fromJson(recordPointDataJson, TowerPointData.class);
                try {
                    if (towerPointData != null) {
                        if (towerPointData.getWayPointList() != null) {
                            for (PointSimpleData recordPoint : towerPointData.getWayPointList()) {
                                if (recordPoint.getShoot() && TextUtils.isEmpty(recordPoint.getMediaName())) {
                                    recordPoint.setMediaName(towerPointData.getLineName()
                                            + App.APPEND_STR + towerPointData.getTowerName()
                                            + App.APPEND_STR + recordPoint.getDevicePartName() + ".JPG");
                                }
                            }
                        }
                        if (file.getAbsolutePath().contains("record")) {
                            towerPointData.setFolderPrefix("采集");
                        } else {
                            towerPointData.setFolderPrefix("非采集");
                        }
                        list.add(towerPointData);
                    }
                } catch (Exception exception) {
                    Log.printErrStackTrace(TAG, exception, "解析简单json失败");
                }
            }
        }
        return list;
    }

    public static List<TowerPointData> parsePwKml(File file) throws Exception {
        List<TowerPointData> list = new ArrayList<>();
        if (file == null || !file.exists()) {
            Log.e(TAG, "parsekml: invalid file name  ");
            return list;
        }
        if (file.isDirectory()) {
            File[] childFiles = file.listFiles();
            for (File childFile : childFiles) {
                try {
                    list.addAll(parseKml(childFile));
                } catch (Exception e) {
                    Log.printErrStackTrace(TAG, e, "解析" + childFile.getName() + "出错");
                }
            }
        }
        if (!file.getName().contains("kml")) {
            return list;
        }
        if (!FileUtil.readContentFromFile(file).contains("www.google.com/kml/ext")) {
            return list;
        }

        TowerPointData towerPointData = null;
        String lineName = null;
        String fileName = file.getName();
        Log.i(TAG, "parse file name " + fileName);

        PointSimpleData pointSimpleData = null;
        //创建xmlPull解析器
        XmlPullParser parser = Xml.newPullParser();
        FileInputStream fileInputStream = null;
        try {
            fileInputStream = new FileInputStream(file);
        } catch (FileNotFoundException e) {
            e.printStackTrace();
        }
        if (fileInputStream == null) {
            return list;
        }
        ///初始化xmlPull解析器
        parser.setInput(fileInputStream, "utf-8");
        //读取文件的类型
        int type = parser.getEventType();

        //无限判断文件类型进行读取
        while (type != XmlPullParser.END_DOCUMENT) {
            switch (type) {
                //开始标签
                case XmlPullParser.START_TAG:
                    String tagName = parser.getName();
                    if ("coordinates".equals(tagName)) {
                        String coordinates = parser.nextText();
                        try {
                            String[] strings = coordinates.split(",");
                            if (strings.length == 3) {
                                pointSimpleData = new PointSimpleData();
                                pointSimpleData.setLon(Double.parseDouble(strings[0]));
                                pointSimpleData.setLat(Double.parseDouble(strings[1]));
                                pointSimpleData.setAlt(Double.parseDouble(strings[2]));
                                if (towerPointData != null) {
                                    List<PointSimpleData> pointSimpleDataList
                                            = new ArrayList<>();
                                    pointSimpleDataList.add(pointSimpleData);
                                    towerPointData.setWayPointList(pointSimpleDataList);
                                    towerPointData.setPw(true);
                                }
                            }
                        } catch (Exception e) {
                            e.printStackTrace();
                        }
                    } else if ("name".equals(tagName)) {
                        if (lineName != null) {
                            towerPointData = new TowerPointData();
                            towerPointData.setLineName(lineName);
                            String tn = parser.nextText();
                            tn = "#" + tn.replace("#", "");
                            towerPointData.setTowerName(tn);
                            towerPointData.setName(towerPointData.getLineName() + App.APPEND_STR
                                    + towerPointData.getTowerName());
                            list.add(towerPointData);
                        } else {
                            String ol = parser.nextText();
                            lineName = ol.substring(0, ol.lastIndexOf("线") + 1);
                        }
                    }
                    break;
                //结束标签
                case XmlPullParser.END_TAG:
//                    if ("Folder".equals(parser.getName())) {
//                        if (towerPointData.getTowerName() == null || towerPointData.getLineName() == null) {
//                            towerPointData.setTowerName(fileName.replace(".kml", "").substring(file.getName().lastIndexOf("#")));
//                            towerPointData.setLineName(fileName.substring(0, fileName.lastIndexOf("#")));
//                            towerPointData.setName(towerPointData.getLineName() + App.APPEND_STR + towerPointData.getTowerName());
//                        }
//                        list.add(towerPointData);
//                    } else if ("Point".equals(parser.getName())) {
//                        if (pointSimpleData != null) {
//                            pointSimpleData.setIndex(towerPointData.getWayPointList().size());
//                            towerPointData.getWayPointList().add(pointSimpleData);
//                        }
//                        pointSimpleData = null;
//                    }
                    break;
                default:
                    break;
            }
            //继续往下读取标签类型
            type = parser.next();
        }
        try {
            if (fileInputStream != null) {
                fileInputStream.close();
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
        if (list.size() > 2) {
            for (int i = 0; i < list.size() - 1; i++) {
                LatLng latLng1 = list.get(i).getTowerLatLng();
                LatLng latLng2 = list.get(i + 1).getTowerLatLng();
                if (latLng1 != null && latLng2 != null) {
                    double angleToNext = WayPointKit.getA(latLng1.latitude, latLng1.longitude,
                            latLng2.latitude, latLng2.longitude);
                    fixPointHead(list, i, angleToNext);
                    fixPointHead(list, i + 1, angleToNext);
                }
            }
        }
        for (TowerPointData pointData : list) {
            if (pointData.getWayPointList() != null && !pointData.getWayPointList().isEmpty()) {
                pointData.getWayPointList().get(0).setAlt(
                        pointData.getWayPointList().get(0).getAlt() + 4);
            }
        }
        return list;
    }

    private static void fixPointHead(List<TowerPointData> list, int i, double angleToNext) {
        if (list.get(i).getWayPointList() != null && !list.get(i).getWayPointList().isEmpty()) {
            list.get(i).getWayPointList().get(0).setHead(angleToNext);
            list.get(i).getWayPointList().get(0).setGimbalPitch(-90d);
            list.get(i).getWayPointList().get(0).setShoot(true);
        }
    }

    public static List<TowerPointData> parseKml(File file) throws Exception {
        List<TowerPointData> list = new ArrayList<>();
        if (file == null || !file.exists()) {
            Log.e(TAG, "parsekml: invalid file name  ");
            return list;
        }
        if (file.isDirectory()) {
            File[] childFiles = file.listFiles();
            for (File childFile : childFiles) {
                try {
                    list.addAll(parseKml(childFile));
                } catch (Exception e) {
                    Log.printErrStackTrace(TAG, e, "解析" + childFile.getName() + "出错");
                }
            }
        }
        if (!file.getName().contains("kml")) {
            return list;
        }

        if (!FileUtil.readContentFromFile(file).contains("dji.com")) {
            return parsePwKml(file);
        }

        TowerPointData towerPointData = null;
        String fileName = file.getName();
        Log.i(TAG, "parse file name " + fileName);

        PointSimpleData pointSimpleData = null;
        //创建xmlPull解析器
        XmlPullParser parser = Xml.newPullParser();
        FileInputStream fileInputStream = null;
        try {
            fileInputStream = new FileInputStream(file);
        } catch (FileNotFoundException e) {
            e.printStackTrace();
        }
        if (fileInputStream == null) {
            return list;
        }
        ///初始化xmlPull解析器
        parser.setInput(fileInputStream, "utf-8");
        //读取文件的类型
        int type = parser.getEventType();

        String lineName = "未知kV未知线路";
        String towerName = "#001";

        //无限判断文件类型进行读取
        while (type != XmlPullParser.END_DOCUMENT) {
            switch (type) {
                //开始标签
                case XmlPullParser.START_TAG:
                    String tagName = parser.getName();
//                    Log.e(TAG, "pull2Kml: tagName " + tagName);
                    if ("Folder".equals(tagName)) {
                        if (towerPointData == null) {
                            towerPointData = new TowerPointData();
                            towerPointData.setWayPointList(new ArrayList<>());
                        }
                    } else if ("gimbalPitch".equals(tagName)) {
                        if (pointSimpleData == null) {
                            pointSimpleData = new PointSimpleData();
                        }
                        try {
                            pointSimpleData.setGimbalPitch(Double.parseDouble(parser.nextText()));
                        } catch (Exception e) {
                            Log.printErrStackTrace(TAG, e, "pull2Kml: ");
                        }

                    } else if ("heading".equals(tagName)) {
                        if (pointSimpleData == null) {
                            pointSimpleData = new PointSimpleData();
                        }
                        try {
                            pointSimpleData.setHead(Double.parseDouble(parser.nextText()));
                        } catch (Exception e) {
                            Log.printErrStackTrace(TAG, e, "pull2Kml: ");
                        }
                    } else if ("shootingPointName".equals(tagName)) {
                        if (pointSimpleData == null) {
                            pointSimpleData = new PointSimpleData();
                        }
                        pointSimpleData.setDevicePartName(parser.nextText());
                    } else if ("coordinates".equals(tagName)) {
                        String coordinates = parser.nextText();
                        try {
                            String[] strings = coordinates.split(",");
                            if (strings.length == 3) {
                                if (pointSimpleData != null) {
                                    pointSimpleData.setLon(Double.parseDouble(strings[0]));
                                    pointSimpleData.setLat(Double.parseDouble(strings[1]));
                                    pointSimpleData.setAlt(Double.parseDouble(strings[2]));
                                }
                            }
                        } catch (Exception e) {
                            e.printStackTrace();
                        }
                    } else if ("actions".equals(tagName)) {
                        if (pointSimpleData == null) {
                            pointSimpleData = new PointSimpleData();
                        }
                        if (TextUtils.isEmpty(pointSimpleData.getDevicePartName())) {
                            pointSimpleData.setDevicePartName("未定义");
                        }
                        pointSimpleData.setShoot(true);
                    } else if ("name".equals(tagName)) {
                        String name = parser.nextText();
                        if (name.contains("线#")) {
                            lineName = name.substring(0, name.lastIndexOf("线"));
                            towerName = name.substring(name.lastIndexOf("#"));
                            if (towerPointData == null) {
                                towerPointData = new TowerPointData();
                                towerPointData.setWayPointList(new ArrayList<>());
                            }
                            if (!TextUtils.isEmpty(lineName) && TextUtils.isEmpty(towerPointData.getTowerName())) {
                                towerPointData.setLineName(lineName);
                            }
                            if (!TextUtils.isEmpty(towerName) && TextUtils.isEmpty(towerPointData.getTowerName())) {
                                towerPointData.setTowerName(towerName);
                            }

                            if (TextUtils.isEmpty(towerPointData.getName()) &&
                                    !TextUtils.isEmpty(towerPointData.getTowerName()) && !TextUtils.isEmpty(towerPointData.getLineName())) {
                                towerPointData.setName(towerPointData.getLineName() + App.APPEND_STR + towerPointData.getTowerName());
                            }

                        } else {
                            if (pointSimpleData == null) {
                                pointSimpleData = new PointSimpleData();
                            }
                            pointSimpleData.setDevicePartName(name);
                        }
                    } else if ("LineName".equals(tagName)) {
                        lineName = parser.nextText();
                        if (!TextUtils.isEmpty(lineName)) {
                            if (towerPointData == null) {
                                towerPointData = new TowerPointData();
                                towerPointData.setWayPointList(new ArrayList<>());
                            }
                            towerPointData.setLineName(lineName);
                            if (!TextUtils.isEmpty(towerPointData.getTowerName())) {
                                towerPointData.setName(towerPointData.getLineName() + App.APPEND_STR + towerPointData.getTowerName());
                            }
                        }
                    } else if ("TowerName".equals(tagName)) {
                        towerName = parser.nextText();
                        if (!TextUtils.isEmpty(towerName)) {
                            if (towerPointData == null) {
                                towerPointData = new TowerPointData();
                                towerPointData.setWayPointList(new ArrayList<>());
                            }
                            towerPointData.setTowerName(towerName);
                            if (!TextUtils.isEmpty(towerPointData.getLineName())) {
                                towerPointData.setName(towerPointData.getLineName() + App.APPEND_STR + towerPointData.getTowerName());
                            }
                        }
                    }
                    break;
                //结束标签
                case XmlPullParser.END_TAG:
                    if ("Folder".equals(parser.getName())) {
                        if (towerPointData != null) {
                            if ((towerPointData.getTowerName() == null || towerPointData.getLineName() == null)) {
                                towerPointData.setTowerName(fileName.replace(".kml", "").substring(file.getName().lastIndexOf("#")));
                                if (fileName.contains("#") && fileName.lastIndexOf("#") > 0 && fileName.contains("线")) {
                                    towerPointData.setLineName(fileName.substring(0, fileName.lastIndexOf("#")));
                                }
                                if (TextUtils.isEmpty(towerPointData.getLineName())) {
                                    towerPointData.setLineName("未知kV未知线");
                                }
                                towerPointData.setName(towerPointData.getLineName() + App.APPEND_STR + towerPointData.getTowerName());
                            }
                            if (towerPointData.getWayPointList() != null && !towerPointData.getWayPointList().isEmpty()) {
                                towerPointData.setTowerLon(String.valueOf(towerPointData.getWayPointList().get(0).getLon()));
                                towerPointData.setTowerLat(String.valueOf(towerPointData.getWayPointList().get(0).getLat()));
                            }
                            towerPointData.setCreatedTime(DateOrTimeFormatUtil.getDateAndSecondTmp(System.currentTimeMillis()));
                        }
//                        FileUtil.writeToFileWithCreateDir("/sdcard/fczw/kml/"+towerPointData.getName()+".json",GsonUtil.toPrettyFormat(towerPointData));
                        list.add(towerPointData);
                    } else if ("Point".equals(parser.getName())) {
                        if (pointSimpleData != null && towerPointData != null) {
                            pointSimpleData.setIndex(towerPointData.getWayPointList().size());
                            towerPointData.getWayPointList().add(pointSimpleData);
                        }
                        pointSimpleData = null;
                    }
                    break;
                default:
                    break;
            }
            //继续往下读取标签类型
            type = parser.next();
        }
        try {
            if (fileInputStream != null) {
                fileInputStream.close();
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
        return list;
    }


    public static void checkExcel(File file, List<TowerPointData> dataList) {
        Log.i("XlsCellIndex", "checkExcel:" + file.getName());
        FileInputStream inStream = null;
        Workbook wb = null;
        try {
            inStream = new FileInputStream(file);
        } catch (FileNotFoundException e) {
            Log.e("XlsCellIndex", "FileInputStream Exception:" + e.getMessage());
        }
        if (inStream != null) {
            try {
                if (file.getName().toLowerCase().endsWith("xlsx")) {
                    wb = new XSSFWorkbook(inStream);
                } else {
                    wb = new HSSFWorkbook(inStream);
                }
            } catch (Exception e) {
                Log.e("XlsCellIndex", "HSSFWorkbook Exception:" + e.getMessage() + ";wb:" + wb);
                try {
                    inStream = new FileInputStream(file);
                    wb = new XSSFWorkbook(inStream);
                } catch (Exception ex) {
                    Log.e("XlsCellIndex", "XSSFWorkbook Exception:" + ex.getMessage());
                }
            }
        }
        if (wb != null) {
            try {
                Sheet sheet = wb.getSheetAt(0);
                //表格的第一行的下标
                int firstRowNum = sheet.getFirstRowNum();
                //表格的最后一行的下标(包含)
                int lastRowNum = sheet.getLastRowNum();
                Log.i("XlsCellIndex", "checkExcel firstRowNum:" + firstRowNum + ";lastRowNum:" + lastRowNum);
                //表格第一行的数据
                Row firstRow = sheet.getRow(firstRowNum);
                //表格第一行的第一列的下标
                int firstCellNum = firstRow.getFirstCellNum();
                //表格第一行的最后一列的下标(不包含)
                int lastCellNum = firstRow.getLastCellNum();
                Log.i("XlsCellIndex", "checkExcel firstCellNum:" + firstCellNum + ";lastCellNum:" + lastCellNum);
                boolean isShootData = false;
                //重置index
                XlsCellIndex.reSetCellIndex();

                for (int i = firstCellNum; i < lastCellNum; i++) {
                    String cellValue = firstRow.getCell(i).getStringCellValue();
                    XlsCellIndex.setCellIndex(cellValue, i);
                    if (cellValue.equals("拍照部位")) {
                        isShootData = true;
                    }
                }
                if (!XlsCellIndex.checkCellIndex(isShootData)) {
                    Log.i("XlsCellIndex", "checkExcel " + file.getName() + " 无法进行适配");
                    wb.close();
                    return;
                }

                for (int i = firstRowNum + 1; i <= lastRowNum; i++) {
                    Log.i("XlsCellIndex", "checkExcel i:" + i + ";lastRowNum:" + lastRowNum);
                    Row row = sheet.getRow(i);
                    TowerPointData thisTowerPointData = null;
                    Cell cellKV = row.getCell(XlsCellIndex.getCellIndex(XlsCellIndex.XLS_CELL_INDEX_KV.description));
                    if (cellKV != null) {
                        cellKV.setCellType(CellType.STRING);
                    }
                    String kv = cellKV == null ? "" : cellKV.getStringCellValue().trim();
                    Cell cellLINE = row.getCell(XlsCellIndex.getCellIndex(XlsCellIndex.XLS_CELL_INDEX_LINE.description));
                    if (cellLINE != null) {
                        cellLINE.setCellType(CellType.STRING);
                    }
                    String line = cellLINE == null ? "" : cellLINE.getStringCellValue().trim();
                    Cell cellZHIXIAN = row.getCell(XlsCellIndex.getCellIndex(XlsCellIndex.XLS_CELL_INDEX_ZHIXIAN.description));
                    if (cellZHIXIAN != null) {
                        cellZHIXIAN.setCellType(CellType.STRING);
                    }
                    String zhixian = cellZHIXIAN == null ? "" : cellZHIXIAN.getStringCellValue().trim();
                    Cell cellTOWER = row.getCell(XlsCellIndex.getCellIndex(XlsCellIndex.XLS_CELL_INDEX_TOWER.description));
                    if (cellTOWER != null) {
                        cellTOWER.setCellType(CellType.STRING);
                    }
                    String tower = cellTOWER == null ? "" : cellTOWER.getStringCellValue().trim();
                    if (zhixian.isEmpty() && tower.contains("线")) {
                        zhixian = tower.substring(0, tower.indexOf("线") + 1);
                        Log.i("XlsCellIndex", "checkExcel zhixian :" + zhixian + ";line:" + line);
                        zhixian = zhixian.replace(line, "");
                        Log.i("XlsCellIndex", "checkExcel zhixian after:" + zhixian);
                    }
                    String towerName = tower.replace(line, "").replace(zhixian, "");
                    String lineName = kv + line + zhixian;
                    String name = lineName + App.APPEND_STR + towerName;
                    Log.i("XlsCellIndex", "checkExcel lineName :" + lineName + "; towerName:" + towerName);


                    for (TowerPointData towerPointData : dataList) {
                        if (name.equals(towerPointData.getName())) {
                            thisTowerPointData = towerPointData;
                            break;
                        }
                    }

                    if (thisTowerPointData == null) {
                        thisTowerPointData = new TowerPointData();
                        thisTowerPointData.setName(name);
                        thisTowerPointData.setTowerName(towerName);
                        thisTowerPointData.setLineName(lineName);
                        thisTowerPointData.setCreatedTime(System.currentTimeMillis() + "");
                        dataList.add(thisTowerPointData);
                    }

                    if (isShootData) {
                        parseXLS_PointList(row, thisTowerPointData);
                    } else {
                        parseXLS_Tower(row, thisTowerPointData);
                    }
                }

                wb.close();
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }


    private static void parseXLS_Tower(Row row, TowerPointData towerPointData) {
        Cell cellALT = row.getCell(XlsCellIndex.getCellIndex(XlsCellIndex.XLS_CELL_INDEX_ALT.description));
        if (cellALT != null) {
            cellALT.setCellType(CellType.STRING);
            towerPointData.setTowerAbsoluteAltInMM((int) (Double.parseDouble(cellALT.getStringCellValue().trim()) * 1000));
        }
        Cell cellLAT = row.getCell(XlsCellIndex.getCellIndex(XlsCellIndex.XLS_CELL_INDEX_LAT.description));
        if (cellLAT != null) {
            cellLAT.setCellType(CellType.STRING);
            towerPointData.setTowerLat(cellLAT.getStringCellValue().trim());
        }
        Cell cellLON = row.getCell(XlsCellIndex.getCellIndex(XlsCellIndex.XLS_CELL_INDEX_LON.description));
        if (cellLON != null) {
            cellLON.setCellType(CellType.STRING);
            towerPointData.setTowerLon(cellLON.getStringCellValue().trim());
        }
        /*String towerTypeStr = row.getCell(4).getStringCellValue().trim();
        int towerType = towerTypeStr.equals("直线塔") ? 1 : towerTypeStr.equals("终端塔") ? 2 : 3;
        towerPointData.setTowerType(towerType);*/
    }

    private static void parseXLS_PointList(Row row, TowerPointData towerPointData) {
        PointSimpleData pointSimpleData = new PointSimpleData();
        pointSimpleData.setCameraSource(CameraVideoStreamSourceType.WIDE_CAMERA.name());
        Cell cellSHOOT = row.getCell(XlsCellIndex.getCellIndex(XlsCellIndex.XLS_CELL_INDEX_SHOOT.description));
        if (cellSHOOT != null) {
            cellSHOOT.setCellType(CellType.STRING);
        }
        String devicePart = cellSHOOT == null ? "辅助点" : cellSHOOT.getStringCellValue().trim();
        pointSimpleData.setDevicePartName(devicePart);
        pointSimpleData.setShoot(!devicePart.equals("辅助点"));
        Cell cellYAW = row.getCell(XlsCellIndex.getCellIndex(XlsCellIndex.XLS_CELL_INDEX_YAW.description));
        if (cellYAW != null) {
            cellYAW.setCellType(CellType.STRING);
        }
        pointSimpleData.setHead(cellYAW == null ? 0 : Double.parseDouble(cellYAW.getStringCellValue().trim()));
        Cell cellPITCH = row.getCell(XlsCellIndex.getCellIndex(XlsCellIndex.XLS_CELL_INDEX_PITCH.description));
        if (cellPITCH != null) {
            cellPITCH.setCellType(CellType.STRING);
        }
        double gimbal = cellPITCH == null ? 0 : Double.parseDouble(cellPITCH.getStringCellValue().trim());
        if (gimbal >= 0) {
            gimbal = gimbal - 90;
        }
        pointSimpleData.setGimbalPitch(gimbal);
        Cell cellLON = row.getCell(XlsCellIndex.getCellIndex(XlsCellIndex.XLS_CELL_INDEX_LON.description));
        if (cellLON != null) {
            cellLON.setCellType(CellType.STRING);
        }
        pointSimpleData.setLon(cellLON == null ? 0 : Double.parseDouble(cellLON.getStringCellValue().trim()));
        Cell cellLAT = row.getCell(XlsCellIndex.getCellIndex(XlsCellIndex.XLS_CELL_INDEX_LAT.description));
        if (cellLAT != null) {
            cellLAT.setCellType(CellType.STRING);
        }
        pointSimpleData.setLat(cellLAT == null ? 0 : Double.parseDouble(cellLAT.getStringCellValue().trim()));
        Cell cellALT = row.getCell(XlsCellIndex.getCellIndex(XlsCellIndex.XLS_CELL_INDEX_ALT.description));
        if (cellALT != null) {
            cellALT.setCellType(CellType.STRING);
        }
        pointSimpleData.setAlt(cellALT == null ? 0 : Double.parseDouble(cellALT.getStringCellValue().trim()));
        towerPointData.addOnePointSimpleData(pointSimpleData);
        if (towerPointData.getTowerLat() == null && gimbal == -90 && pointSimpleData.getShoot()) {
            towerPointData.setTowerAbsoluteAltInMM((int) (pointSimpleData.getAlt() * 1000));
            towerPointData.setTowerLat(String.valueOf(pointSimpleData.getLat()));
            towerPointData.setTowerLon(String.valueOf(pointSimpleData.getLon()));
        }
    }

}
