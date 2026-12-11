package com.airia.drone.ui.directflight.data.flightmodel;

import com.airia.drone.application.App;
import com.fczw.aipatrol.data.FilePointData;
import com.fczw.aipatrol.data.FilePointFolderData;
import com.fczw.aipatrol.data.TowerPointData;
import com.fczw.aipatrol.data.status.SceneMode;
import com.fczw.aipatrol.util.FileUtil;
import com.fczw.aipatrol.util.GsonUtil;
import com.fczw.aipatrol.util.TowerFileParser;
import com.tencent.mars.xlog.Log;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

public class FlightPathData {
    private final String TAG = "Patrol@FlightPathData";
    private static FlightPathData instance = new FlightPathData();

    public static FlightPathData getInstance() {
        return instance;
    }

    public List<FirstFlightModel> getFirstFlightDataList() {
        List<FirstFlightModel> flightModelList = new ArrayList<>();
        List<String> groupDirectoryNames = new ArrayList<>();
        refreshGroupNames(groupDirectoryNames);
        for (int i = 0; i < groupDirectoryNames.size(); i++) {
            FirstFlightModel firstModel = new FirstFlightModel();
            List<SecondFlightModel> listSecondModel = new ArrayList<>();
            firstModel.setCheck(false);
            firstModel.setTitle(groupDirectoryNames.get(i));
            firstModel.setListSecondModel(listSecondModel);
            flightModelList.add(firstModel);
            List<String> currentRoutes = getCurrentRoutes(groupDirectoryNames.get(i));
            for (int j = 0; j < currentRoutes.size(); j++) {
                SecondFlightModel secondModel = new SecondFlightModel();
                List<ThirdFlightModel> thirdModelList = new ArrayList<>();
                secondModel.setCheck(false);
                secondModel.setTitle(currentRoutes.get(j));
                secondModel.setListThirdModel(thirdModelList);
                listSecondModel.add(secondModel);
                List<FilePointData> filePointDataList = getCurrentPointFileDatas(groupDirectoryNames.get(i), currentRoutes.get(j));
                for (int k = 0; k < filePointDataList.size(); k++) {
                    ThirdFlightModel thirdModel = new ThirdFlightModel();
                    thirdModel.setCheck(false);
                    thirdModel.setFilePointData(filePointDataList.get(k));
                    thirdModelList.add(thirdModel);
                }
            }
        }
        return flightModelList;
    }

    private void refreshGroupNames(List<String> groupDirectoryNames) {
        File pointFile = new File(App.getInstance().getPointFolderPath());
        File[] groupFiles = pointFile.listFiles();
        FileUtil.printLongText(TAG, "refreshGroupNames All:" + Arrays.toString(groupFiles));
        groupDirectoryNames.clear();
        if (groupFiles != null) {
            for (File groupFile : groupFiles) {
                if (groupFile.isDirectory() && !groupFile.getName().contains("线")) {
                    groupDirectoryNames.add(groupFile.getName());
                }
            }
        }
        FileUtil.printLongText(TAG, "refreshGroupNames:" + groupDirectoryNames);
    }

    private List<String> getCurrentRoutes(String currentGroupName) {
        Log.i(TAG, "getCurrentRoutes currentGroupName:" + currentGroupName);
        File groupFile = null;
        List<String> routeDirectoryNames = new ArrayList<>();
        if ("record".equals(currentGroupName)) {
            if (App.getInstance().getLoginUserDetailData().sceneId == SceneMode.SCENE_MODE_SD.sceneId) {
                groupFile = new File(App.getInstance().getPointFolderPath() + currentGroupName + "/输电/");

            } else if (App.getInstance().getLoginUserDetailData().sceneId == SceneMode.SCENE_MODE_PD.sceneId) {
                groupFile = new File(App.getInstance().getPointFolderPath() + currentGroupName + "/配电/");

            }
        } else {
            groupFile = new File(App.getInstance().getPointFolderPath() + currentGroupName + "/");
        }
        Log.i(TAG, "getCurrentRoutes groupFile:" + groupFile);
        if (groupFile != null) {
            File[] routeFiles = groupFile.listFiles();
            FileUtil.printLongText(TAG, "getCurrentRoutes :" + Arrays.toString(routeFiles));
            if (routeFiles != null) {
                for (File routeFile : routeFiles) {
                    if (routeFile.isDirectory() && routeFile.getName().endsWith("线")) {
                        routeDirectoryNames.add(routeFile.getName());
                    }
                }
            }
        }
        FileUtil.printLongText(TAG, "getCurrentRoutes:" + routeDirectoryNames);
        return routeDirectoryNames;
    }

    private List<FilePointData> getCurrentPointFileDatas(String currentGroupName, String currentRouteName) {
        List<FilePointData> totalFilePointData = new ArrayList<>();
        String currentParentPath = App.getInstance().getPointFolderPath() + currentGroupName + "/" + currentRouteName + "/";
        if ("record".equals(currentGroupName)) {
            if (App.getInstance().getLoginUserDetailData().sceneId == SceneMode.SCENE_MODE_SD.sceneId) {
                currentParentPath = App.getInstance().getPointFolderPath() + currentGroupName + "/输电/" + currentRouteName + "/";

            } else if (App.getInstance().getLoginUserDetailData().sceneId == SceneMode.SCENE_MODE_PD.sceneId) {
                currentParentPath = App.getInstance().getPointFolderPath() + currentGroupName + "/配电/" + currentRouteName + "/";
            }
        } else {
            currentParentPath = App.getInstance().getPointFolderPath() + currentGroupName + "/" + currentRouteName + "/";
        }
        Log.i(TAG, "getCurrentPointFileDatas currentParentPath:" + currentParentPath);
        List<File> localFiles = FileUtil.getChildFilesOfFile(currentParentPath);
        for (File file : localFiles) {
            if (file.getName().contains(".trl")) {
                try {
                    String parentPath = file.getParentFile().getAbsolutePath();
                    if (!parentPath.endsWith("/")) {
                        parentPath = parentPath + "/";
                    }
                    List<TowerPointData> list = TowerFileParser.parseTrl(file);
                    if (list.size() == 1) {
                        for (int i = 0; i < list.size(); i++) {
                            TowerPointData tpd = list.get(i);
                            tpd.setTowerLon(String.valueOf(tpd.getWayPointList().get(0).getLon()));
                            tpd.setTowerLat(String.valueOf(tpd.getWayPointList().get(0).getLat()));
                            FileUtil.writeToFileWithCreateDir(parentPath + tpd.getName() + ".json", GsonUtil.toPrettyFormat(tpd));
                        }
                    }
                } catch (Exception e) {
                    e.printStackTrace();
                }

            }
            if (TowerFileParser.isValidTowerFile(file)) {
                totalFilePointData.add(new FilePointData(file.getAbsolutePath()));
            }
        }
        try {
            totalFilePointData.sort((o1, o2) -> {
                if (o1.pointFilePath == null && o2.pointFilePath != null) {
                    return -1;
                } else if (o1.pointFilePath == null) {
                    return 0;
                } else if (o2.pointFilePath == null) {
                    return 1;
                }
                return o1.pointFilePath.compareTo(o2.pointFilePath);
            });
        } catch (Exception e) {
            e.printStackTrace();
        }
        FileUtil.printLongText(TAG, "getCurrentPointFileDatas totalFilePointData:" + totalFilePointData);
        return totalFilePointData;
    }

    public List<SecondFlightModel> getFlightDataList() {
        List<SecondFlightModel> listSecondModel = new ArrayList<>();
        List<String> lineDirectoryNames = new ArrayList<>();
        updatePointFileDatas();
        refreshLineNames(lineDirectoryNames);
        for (int i = 0; i < lineDirectoryNames.size(); i++) {
            SecondFlightModel secondModel = new SecondFlightModel();
            List<ThirdFlightModel> thirdModelList = new ArrayList<>();
            secondModel.setCheck(false);
            secondModel.setTitle(lineDirectoryNames.get(i));
            secondModel.setListThirdModel(thirdModelList);
            listSecondModel.add(secondModel);
            List<FilePointData> filePointDataList = getCurrentPointFileData(lineDirectoryNames.get(i));
            for (int k = 0; k < filePointDataList.size(); k++) {
                ThirdFlightModel thirdModel = new ThirdFlightModel();
                thirdModel.setCheck(false);
                thirdModel.setFilePointData(filePointDataList.get(k));
                thirdModelList.add(thirdModel);
            }
        }
        return listSecondModel;
    }

    private List<FilePointFolderData> totalFilePointFolderData = new ArrayList<>();

    private List<FilePointData> totalFilePointData = new ArrayList<>();

    private void refreshLineNames(List<String> lineDirectoryNames) {
        lineDirectoryNames.clear();
        if (totalFilePointFolderData != null) {
            for (FilePointFolderData filePointFolderData : totalFilePointFolderData) {
                lineDirectoryNames.add(filePointFolderData.getLineName());
            }
        }
        FileUtil.printLongText(TAG, "refreshLineNames:" + lineDirectoryNames);
    }

    private List<FilePointData> getCurrentPointFileData(String currentLineName) {
        List<FilePointData> totalFilePointData = new ArrayList<>();
        for (int i = 0; i < totalFilePointFolderData.size(); i++) {
            if (currentLineName.equals(totalFilePointFolderData.get(i).getLineName())) {
                totalFilePointData.addAll(totalFilePointFolderData.get(i).getDataList());
            }
        }
        FileUtil.printLongText(TAG, "getCurrentPointFileData totalFilePointData:" + totalFilePointData);
        return totalFilePointData;
    }

    private void updatePointFileDatas() {
        totalFilePointData.clear();
        List<File> localFiles = FileUtil.getChildFilesOfFile(App.getInstance().getPointFolderPath());
        for (File file : localFiles) {
            if (file.getName().contains(".trl")) {
                try {
                    String parentPath = file.getParentFile().getAbsolutePath();
                    if (!parentPath.endsWith("/")) {
                        parentPath = parentPath + "/";
                    }
                    List<TowerPointData> list = TowerFileParser.parseTrl(file);
                    if (list.size() == 1) {
                        for (int i = 0; i < list.size(); i++) {
                            TowerPointData tpd = list.get(i);
                            tpd.setTowerLon(String.valueOf(tpd.getWayPointList().get(0).getLon()));
                            tpd.setTowerLat(String.valueOf(tpd.getWayPointList().get(0).getLat()));
                            FileUtil.writeToFileWithCreateDir(parentPath + tpd.getName() + ".json", GsonUtil.toPrettyFormat(tpd));
                        }
                    }
                } catch (Exception e) {
                    e.printStackTrace();
                }

            }
            if (TowerFileParser.isValidTowerFile(file)) {
                totalFilePointData.add(new FilePointData(file.getAbsolutePath()));
            }
        }
        try {
            Collections.sort(totalFilePointData, new Comparator<FilePointData>() {
                @Override
                public int compare(FilePointData o1, FilePointData o2) {
                    if (o1.pointFilePath == null && o2.pointFilePath != null) {
                        return -1;
                    } else if (o1.pointFilePath == null && o2.pointFilePath == null) {
                        return 0;
                    } else if (o1.pointFilePath != null && o2.pointFilePath == null) {
                        return 1;
                    }
                    return o1.pointFilePath.compareTo(o2.pointFilePath);
                }
            });
        } catch (Exception e) {
            e.printStackTrace();
        }
        updatePointFileFolderData();
    }

    private void updatePointFileFolderData() {
        totalFilePointFolderData.clear();
        for (int i = 0; i < totalFilePointData.size(); i++) {
            FilePointData filePointData = totalFilePointData.get(i);
            FilePointFolderData filePointFolderData = new FilePointFolderData();
            if (!totalFilePointFolderData.isEmpty()) {
                for (int i1 = 0; i1 < totalFilePointFolderData.size(); i1++) {
                    if (filePointData.getLineNamesDescription().equals(totalFilePointFolderData.get(i1).getLineName())) {
                        filePointFolderData = totalFilePointFolderData.get(i1);
                        totalFilePointFolderData.get(i1).getDataList().add(filePointData);
                    }
                }
            }
            if (filePointFolderData.getLineName() == null) {
                filePointFolderData.setLineName(filePointData.getLineNamesDescription());
                filePointFolderData.getDataList().add(filePointData);
                totalFilePointFolderData.add(filePointFolderData);
            }
        }
    }

}
