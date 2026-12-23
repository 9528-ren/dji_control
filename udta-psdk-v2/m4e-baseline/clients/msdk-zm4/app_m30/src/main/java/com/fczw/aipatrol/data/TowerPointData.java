package com.fczw.aipatrol.data;

import android.text.TextUtils;
import androidx.annotation.NonNull;
import com.airia.drone.application.App;
import com.airia.drone.data.AiriaDroneStatus;
import com.amap.api.maps.model.LatLng;
import com.fczw.aipatrol.util.GsonUtil;
import com.fczw.aipatrol.util.LocationUtils;
import com.fczw.aipatrol.wp.WayPointKit;
import com.tencent.mars.xlog.Log;
import dji.v5.utils.common.LocationUtil;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;


public class TowerPointData {
    /**
     * 杆塔名称
     */
    private String towerName;
    private String lineName;
    private String towerFileName;
    private String towerFile;
    private String createdTime;
    private String towerLat;
    private String towerLon;
    //杆塔属性: 0:默认，1：起始塔，2：终端塔，3：支出塔 从本杆塔转出支线或者与别的线路共用本杆塔，4：交跨塔 与上一基或下一基之间有跨线 ，5：台区塔
    private int[] attribute_types;
    //杆塔类型：1 直线 2 耐张 塔顶用悬挂绝缘子来拉住入线和出线 3 转角
    private int towerType;
    //通道杆塔名称，当前塔_下基塔
    private String channelTowerName;

    public String getChannelTowerName() {
        return channelTowerName;
    }

    public void setChannelTowerName(String channelTowerName) {
        this.channelTowerName = channelTowerName;
    }

    private String nextTowerName;

    public String getNextTowerName() {
        return nextTowerName;
    }

    public void setNextTowerName(String nextTowerName) {
        this.nextTowerName = nextTowerName;
    }

    public int[] getAttribute_types() {
        return attribute_types;
    }

    public void setAttribute_types(int[] attribute_types) {
        this.attribute_types = attribute_types;
    }

    public int getTowerType() {
        return towerType;
    }

    public void setTowerType(int towerType) {
        this.towerType = towerType;
    }

    public static final Comparator<TowerPointData> TowerPointDataComparator = new Comparator<TowerPointData>() {
        @Override
        public int compare(TowerPointData o1, TowerPointData o2) {
            int result = 0;
            if (o1.getLineName() == null) {
                o1.setLineName("");
            }
            if (o2.getLineName() == null) {
                o2.setLineName("");
            }
            int lineCompare = o1.getLineName().compareTo(o2.getLineName());
            if (lineCompare > 0) {
                result += 15;
            } else if (lineCompare < 0) {
                result -= 15;
            }

            if (o1.getTowerName() == null) {
                o1.setTowerName("#001");
            }
            if (o2.getTowerName() == null) {
                o2.setTowerName("#001");
            }

            String tmpTower1Name = o1.towerName.replace("#", "")
                    .replaceAll("^(0+)", "").replace("_", "-").replace("+", "-")
                    .replaceAll("^(-+)", "");
            String tmpTower2Name = o2.towerName.replace("#", "")
                    .replaceAll("^(0+)", "").replace("_", "-").replace("+", "-")
                    .replaceAll("^(-+)", "");

            try {
                Log.i("Check_tower", "compare tower: " + tmpTower1Name + " ," + tmpTower2Name);
                double tmpTower1Num = getNumOfTowerName(tmpTower1Name);
                double tmpTower2Num = getNumOfTowerName(tmpTower2Name);
                Log.i("Check_tower", "compare tower: " + tmpTower1Num + " ," + tmpTower2Num);
                if (tmpTower1Num > tmpTower2Num) {
                    result += 7;
                } else if (tmpTower1Num < tmpTower2Num) {
                    result -= 7;
                }
                return result;
            } catch (NumberFormatException e) {
                e.printStackTrace();
            }

            int lengthCompare = o1.getTowerName().length() - o2.getTowerName().length();
            if (lengthCompare > 0) {
                result += 7;
            } else if (lengthCompare < 0) {
                result -= 7;
            }

            int towerCompare = o1.getTowerName().compareTo(o2.getTowerName());
            if (towerCompare > 0) {
                result += 3;
            } else if (towerCompare < 0) {
                result -= 3;
            }
            return result;
        }
    };

    //根据towerName进行排序
    public static final Comparator<String> TowerPointDataComparatorName = new Comparator<String>() {
        @Override
        public int compare(String o1, String o2) {
            int result = 0;

            if (TextUtils.isEmpty(o1)) {
                o1 = "#001";
            }
            if (TextUtils.isEmpty(o2)) {
                o2 = "#001";
            }

            String tmpTower1Name = o1.replace("#", "")
                    .replaceAll("^(0+)", "").replace("_", "-").replace("+", "-")
                    .replaceAll("^(-+)", "");
            String tmpTower2Name = o2.replace("#", "")
                    .replaceAll("^(0+)", "").replace("_", "-").replace("+", "-")
                    .replaceAll("^(-+)", "");

            try {
                Log.i("Check_tower", "compare tower: " + tmpTower1Name + " ," + tmpTower2Name);
                double tmpTower1Num = getNumOfTowerName(tmpTower1Name);
                double tmpTower2Num = getNumOfTowerName(tmpTower2Name);
                Log.i("Check_tower", "compare tower: " + tmpTower1Num + " ," + tmpTower2Num);
                if (tmpTower1Num > tmpTower2Num) {
                    result += 7;
                } else if (tmpTower1Num < tmpTower2Num) {
                    result -= 7;
                }
                return result;
            } catch (NumberFormatException e) {
                e.printStackTrace();
            }

            int lengthCompare = o1.length() - o2.length();
            if (lengthCompare > 0) {
                result += 7;
            } else if (lengthCompare < 0) {
                result -= 7;
            }

            int towerCompare = o1.compareTo(o2);
            if (towerCompare > 0) {
                result += 3;
            } else if (towerCompare < 0) {
                result -= 3;
            }
            return result;
        }
    };


    /**
     * @param towerName 杆塔号，如1-1，1-1-1
     * @return 根据杆塔号计算数值，用于排序，1-1计算得1.01，1-1-1计算得1.0101
     */
    private static double getNumOfTowerName(String towerName) {
        double towerNum = 0.0;
        double param = 1.0;
        String fixTowerName =
                towerName.replace("+", "-").replace(App.APPEND_STR, "-")
                        .replace("—", "-").replace(" ", "-")
                        .replace(".", "-");
        while (fixTowerName.indexOf("-") > 0) {
            long currentTowerPartNum = Long.parseLong(fixTowerName.substring(0, fixTowerName.indexOf("-")));
            towerNum += currentTowerPartNum * param;
            fixTowerName = fixTowerName.substring(fixTowerName.indexOf("-") + 1);
            param = param / 100;
        }
        //没有“-”的塔名以及结尾的塔数字加上
        towerNum += Long.parseLong(fixTowerName.replaceAll("[^0-9]", "")) * param;
        return towerNum;
    }


    public int getTowerAbsoluteAltInMM() {
        return towerAbsoluteAltInMM;
    }

    public void setTowerAbsoluteAltInMM(int towerAbsoluteAltInMM) {
        this.towerAbsoluteAltInMM = towerAbsoluteAltInMM;
    }

    private int towerAbsoluteAltInMM = 0;
    private Boolean needCollection = false;
    private Boolean collected = false;

    /**
     * 线路名+杆塔名
     */
    private String name;
    /**
     * 上传航迹文件的bucket <= line_media_bucket
     */
    private String fileBucket;
    private String photoBucket;
    private List<PointSimpleData> wayPointList;
    private int photoCount;
    private boolean haveDevicePoint;
    private String folderPrefix = "";

    /**
     * 这是为航线拼接用的数据
     */
    private transient List<PointSimpleData> jointPoints;

    //最高拍摄点高度
    double allPhotoAlt = 0;

    private Boolean filled = false;

    private Boolean finished = false;

    public boolean isFixed() {
        return isFixed;
    }

    public void setFixed(boolean fixed) {
        isFixed = fixed;
    }

    private boolean isFixed = false;

    public String getFileBucket() {
        return fileBucket;
    }

    public void setFileBucket(String fileBucket) {
        this.fileBucket = fileBucket;
    }

    public String getPhotoBucket() {
        return photoBucket;
    }

    public void setPhotoBucket(String photoBucket) {
        this.photoBucket = photoBucket;
    }
    private Double preTowerDirection;
    private Double nextTowerDirection;

    public Double getPreTowerDirection() {
        return preTowerDirection;
    }
    public void setPreTowerDirection(Double preTowerDirection) {
        this.preTowerDirection = preTowerDirection;
    }

    public Double getNextTowerDirection() {
        return nextTowerDirection;
    }
    public void setNextTowerDirection(Double nextTowerDirection) {
        this.nextTowerDirection = nextTowerDirection;
    }

    private Boolean pw = false;


    public boolean bePw() {
        return pw != null && pw;
    }

    public Boolean getPw() {
        return pw;
    }

    public void setPw(Boolean pw) {
        this.pw = pw;
    }

    public String getCreatedTime() {
        return createdTime;
    }

    public void setCreatedTime(String createdTime) {
        this.createdTime = createdTime;
    }

    public String getFolderPrefix() {
        return folderPrefix;
    }

    public void setFolderPrefix(String folderPrefix) {
        this.folderPrefix = folderPrefix;
    }

    public String distanceFromDrone() {
        LatLng towerLatLng = getTowerLatLng();
        double droneLat = AiriaDroneStatus.getDroneStatus().latitude;
        double droneLon = AiriaDroneStatus.getDroneStatus().longitude;
        if (towerLatLng == null || droneLat < 1 || droneLon < 1) {
            return "";
        }
        if (Math.abs(droneLat - towerLatLng.latitude) > 0.05 || Math.abs(droneLon - towerLatLng.longitude) > 0.05) {
            return "\n  杆塔距离过远";

        }
        return String.format(Locale.CHINESE, "\n  杆塔距离:%.0f米", LocationUtil.distanceBetween(droneLat, droneLon, towerLatLng.latitude, towerLatLng.longitude));
    }


    @Override
    public boolean equals(Object t) {
        if (t instanceof TowerPointData) {
            TowerPointData towerPointData = (TowerPointData) t;
            if (TextUtils.isEmpty(towerFile) || TextUtils.isEmpty(towerPointData.towerFile)) {
                //适配没有towerFile的情况
                if (lineName != null && towerName != null) {
                    return lineName.equals(towerPointData.lineName) && towerName.equals(towerPointData.towerName);
                }
            } else {
                return towerFile.equals(((TowerPointData) t).towerFile);
            }
        }

        return false;
    }

    public TowerPointData getClone() {
        TowerPointData tpd = new TowerPointData(towerName,
                lineName, towerLat, towerLon, towerFileName, isFixed, towerFile, fileBucket, photoBucket, towerAbsoluteAltInMM);
        tpd.setWayPointList(new ArrayList<>());
        if (wayPointList != null) {
            for (int i = 0; i < wayPointList.size(); i++) {
                PointSimpleData data = wayPointList.get(i);
                tpd.getWayPointList().add(data.getCopy());
            }
        }
        tpd.setNeedCollection(needCollection);
        tpd.setFolderPrefix(folderPrefix);
        tpd.setFilled(filled);
        tpd.setFinished(finished);
        tpd.setCreatedTime(createdTime);
        tpd.setTowerType(towerType);
        tpd.setChannelTowerName(channelTowerName);
        tpd.setNextTowerName(nextTowerName);
        return tpd;
    }

    public TowerPointData getCloneForPointRecord() {
        TowerPointData tpd = new TowerPointData(towerName,
                lineName, towerLat, towerLon, towerFileName, isFixed, towerFile, fileBucket, photoBucket, towerAbsoluteAltInMM);
        tpd.setWayPointList(new ArrayList<>());
        if (wayPointList != null) {
            for (int i = 0; i < wayPointList.size(); i++) {
                PointSimpleData data = wayPointList.get(i);
                tpd.getWayPointList().add(data.getCopy());
            }
        }
        tpd.setNeedCollection(needCollection);
        tpd.setFolderPrefix(folderPrefix);
        tpd.setFilled(filled);
        tpd.setFinished(finished);
        tpd.setPw(pw);
        tpd.setCreatedTime(createdTime);
        tpd.setTowerType(towerType);
        tpd.setChannelTowerName(channelTowerName);
        tpd.setNextTowerName(nextTowerName);
        return tpd;
    }

    public TowerPointData(String towerName, String lineName, String towerLat, String towerLon,
                          String towerFileName, boolean isFixed, String towerFile, String fileBucket, String photoBucket,
                          int towerAbsoluteAltInMM) {
        this.towerName = towerName;
        this.lineName = lineName;
        this.towerFileName = towerFileName;
        if (TextUtils.isEmpty(towerFileName)) {
            needCollection = true;
        }
        this.towerFile = towerFile;
        this.towerLat = towerLat;
        this.towerLon = towerLon;
        this.isFixed = isFixed;
        this.name = lineName + App.APPEND_STR + towerName;
        this.fileBucket = fileBucket;
        this.photoBucket = photoBucket;
        this.towerAbsoluteAltInMM = towerAbsoluteAltInMM;

    }

    public TowerPointData() {

    }

    public LatLng getTowerLatLng() {
        if (wayPointList == null || wayPointList.isEmpty()) {
            if (TextUtils.isEmpty(towerLon) || TextUtils.isEmpty(towerLat)) {
                return null;
            } else {
                try {
                    double lon = Double.parseDouble(towerLon);
                    double lat = Double.parseDouble(towerLat);
                    return new LatLng(lat, lon);
                } catch (NumberFormatException e) {
                    return null;
                }
            }
        }
        return new LatLng(wayPointList.get(0).getLat(),
                wayPointList.get(0).getLon());
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public int getPhotoCount() {
        if (photoCount > 0) {
            return photoCount;
        }
        if (wayPointList == null || wayPointList.isEmpty()) {
            return 0;
        }
        int photoCount = 0;
        for (PointSimpleData pointSimpleData : wayPointList) {
            if (pointSimpleData.getShoot()) {
                photoCount++;
            }
        }
        return photoCount;
    }

    public int getPointCount() {
        return wayPointList == null || wayPointList.isEmpty() ? 0 : wayPointList.size();
    }

    public List<PointSimpleData> getWayPointList() {
        return wayPointList;
    }

    public double getHighestAlt() {
        if (wayPointList == null || wayPointList.isEmpty()) {
            return -1;
        }
        double result = wayPointList.get(0).getAlt();
        for (int i = 1; i < wayPointList.size(); i++) {
            result = Math.max(result, wayPointList.get(i).getAlt());
        }
        return result;
    }

    public void createShotPointHighestAlt(int mode) {
        jointPoints = null;
        allPhotoAlt = 0;

        if (wayPointList == null || wayPointList.isEmpty()) {
            Log.e("Check_tower", "createShotPointHighestAlt: wayPointList is empty");
            return;
        }

        boolean changeAlt = false;
        for (int i = 0; i < wayPointList.size(); i++) {
            PointSimpleData pointSimpleData = wayPointList.get(i);
            if (checkMode(pointSimpleData, mode)) {
                if (jointPoints == null) {
                    jointPoints = new ArrayList<>();
                    //进入点安全点
                    if (pointSimpleData.getShoot()) {
                        jointPoints.add(pointSimpleData.getSimpleCopy());
                        changeAlt = true;
                    }
                }
                jointPoints.add(pointSimpleData);
                allPhotoAlt = Math.max(allPhotoAlt, pointSimpleData.getAlt());
            }
        }

        if (jointPoints != null) {
            //进入安全点调整高度至全局最高点高度+0.5
            if (changeAlt) {
                PointSimpleData first = jointPoints.get(0);
                first.setAlt(allPhotoAlt + 0.5);
            }

            //新增退出安全点，调整高度至全局最高点高度+0.5
            if (jointPoints.get(jointPoints.size() - 1).getShoot()) {
                PointSimpleData last = jointPoints.get(jointPoints.size() - 1).getSimpleCopy();
                last.setAlt(allPhotoAlt + 0.5);
                //退出安全点
                jointPoints.add(last);
            }
        }
    }

    public double getShotPointHighestAlt() {
        return allPhotoAlt;
    }

    public double getSafeAlt() {
        if (jointPoints != null) {
            return jointPoints.get(0).getAlt();
        }
        return 0;
    }


    public void setSafeAlt(double alt) {
        if (jointPoints != null) {
            jointPoints.get(0).setAlt(alt);
            jointPoints.get(jointPoints.size() - 1).setAlt(alt);
        }
    }


    public List<PointSimpleData> getJointPoints() {
        return jointPoints;
    }

    private static boolean checkMode(PointSimpleData data, int mode) {
        switch (mode) {
            case 1:
                return data.getDevicePartName() != null && data.getDevicePartName().contains("通道");
            case 2:
                return data.getDevicePartName() != null && (data.getDevicePartName().contains("塔头上侧") || data.getDevicePartName().contains("塔顶"));
        }
        return true;
    }


    public double getNoShotPointHighestAlt() {
        if (wayPointList == null || wayPointList.isEmpty()) {
            return 0;
        }
        double result = 0;
        for (int i = 0; i < wayPointList.size(); i++) {
            if (!wayPointList.get(i).getShoot()) {
                result = Math.max(result, wayPointList.get(i).getAlt());
            }
        }
        return result;
    }

    public void fixDevicePartName() {
        if (wayPointList == null || wayPointList.isEmpty()) {
            return;
        }
//        if (getPhotoCount() == getPointCount() || bePw()) {
//            List<PointSimpleData> pointSimpleDataList = getWayPointList();
//            if (pointSimpleDataList != null && pointSimpleDataList.size() == 1) {
//                PointSimpleData pointSimpleData = pointSimpleDataList.get(0);
//                pointSimpleDataList.clear();
//                pointSimpleDataList.addAll(WayPointKit.getClosePwPoints(pointSimpleData));
//            }
//        }
        for (int i = 0; i < wayPointList.size(); i++) {
            if (wayPointList.get(i).getShoot() && !TextUtils.isEmpty(wayPointList.get(i).getDevicePartName())) {
                String devicePartName1 = wayPointList.get(i).getDevicePartName();
                int count = 1;
                for (int j = i + 1; j < wayPointList.size(); j++) {
                    String devicePartName2 = wayPointList.get(j).getDevicePartName();
                    if (devicePartName1.equals(devicePartName2)) {
                        count++;
                        wayPointList.get(j).setDevicePartName(devicePartName1/* + "_"*/ + count);
                        Log.i("WP", "rename point " + j + " dp " + i + " to " + wayPointList.get(j).getDevicePartName());
                    }
                }
                if (count > 1) {
                    wayPointList.get(i).setDevicePartName(devicePartName1 + "1");
                    Log.i("WP", "rename point " + i + " dp " + i + " to " + wayPointList.get(i).getDevicePartName());
                }
            }
        }
    }


    public void fixMediaName() {
        if (wayPointList == null || wayPointList.isEmpty()) {
            return;
        }

        for (int i = 0; i < wayPointList.size(); i++) {
            if (wayPointList.get(i).getShoot() && !TextUtils.isEmpty(wayPointList.get(i).getDevicePartName())) {
                wayPointList.get(i).setMediaName(lineName + App.APPEND_STR + towerName + App.APPEND_STR + wayPointList.get(i).getDevicePartName() + ".JPG");
            }
        }
    }

    public double getPointPathLength() {
        if (wayPointList == null || wayPointList.size() <= 1) {
            return 0;
        }
        double length = 0;
        for (int i = 0; i < wayPointList.size(); i++) {
            if (i < wayPointList.size() - 1) {
                length += com.fczw.aipatrol.util.LocationUtils.distance3d(
                        wayPointList.get(i).getLat(), wayPointList.get(i).getLon(),
                        wayPointList.get(i).getAlt(),
                        wayPointList.get(i + 1).getLat(), wayPointList.get(i + 1).getLon(),
                        wayPointList.get(i + 1).getAlt());
            }
        }
        return length;
    }

    public Double getAngleToNextTower(TowerPointData towerPointData) {
        if (this.wayPointList == null || this.wayPointList.isEmpty() || towerPointData == null ||
                towerPointData.wayPointList == null || towerPointData.wayPointList.isEmpty()) {
            return null;
        }

        PointSimpleData start = this.wayPointList.get(this.wayPointList.size() - 1);
        PointSimpleData end = towerPointData.wayPointList.get(0);
        return WayPointKit.getA(start.getLat(), start.getLon(), end.getLat(), end.getLon());
    }

    public double getDistanceToAnotherTower(TowerPointData towerPointData) {
        if (this.wayPointList == null || this.wayPointList.isEmpty() || towerPointData == null ||
                towerPointData.wayPointList == null || towerPointData.wayPointList.isEmpty()) {
            return 0;
        }
        PointSimpleData start = this.wayPointList.get(this.wayPointList.size() - 1);
        PointSimpleData end = towerPointData.wayPointList.get(towerPointData.wayPointList.size() - 1);
        return LocationUtils.distance3d(start.getLat(), start.getLon(), start.getAlt(),
                end.getLat(), end.getLon(), end.getAlt());
    }

    public void setWayPointList(List<PointSimpleData> WayPointList) {
        this.wayPointList = new ArrayList<>(WayPointList);
        if (!wayPointList.isEmpty()) {
            int photoCountTmp = 0;
            for (int i = 0; i < wayPointList.size(); i++) {
                PointSimpleData pointSimpleData = wayPointList.get(i);
                pointSimpleData.setIndex(i);
                if (pointSimpleData.getShoot()) {
                    photoCountTmp++;
                }
            }
            photoCount = photoCountTmp;
        } else {
            photoCount = 0;
        }
    }

    public void addOnePointSimpleData(PointSimpleData pointSimpleData) {
        if (wayPointList == null) {
            wayPointList = new ArrayList<>();
        }

        pointSimpleData.setIndex(wayPointList.size());
        wayPointList.add(pointSimpleData);
        photoCount = pointSimpleData.getShoot() ? photoCount + 1 : photoCount;
    }

    public String getTowerName() {
        return towerName;
    }

    public void setTowerName(String towerName) {
        this.towerName = towerName;
        this.name = lineName + App.APPEND_STR + towerName;
    }

    public String getLineName() {
        return lineName;
    }

    public void setLineName(String lineName) {
        this.lineName = lineName;
        this.name = lineName + App.APPEND_STR + towerName;
    }

    public String getTowerFileName() {
        return towerFileName;
    }

    public void setTowerFileName(String towerFileName) {
        this.towerFileName = towerFileName;
        if (TextUtils.isEmpty(towerFileName)) {
            needCollection = true;
        }
    }

    public String getTowerFile() {
        return towerFile;
    }

    public void setTowerFile(String towerFile) {
        this.towerFile = towerFile;
    }

    public boolean isFilled() {
        return filled == null ? false : filled;
    }

    public void setFilled(boolean filled) {
        this.filled = filled;
    }

    public boolean isFinished() {
        return finished == null ? false : finished;
    }

    public void setFinished(boolean finished) {
        this.finished = finished;
    }


    public boolean getNeedCollection() {
        return needCollection == null ? false : needCollection;
    }

    public void setNeedCollection(Boolean needCollection) {
        this.needCollection = needCollection;
    }

    public boolean getCollected() {
        return collected == null ? false : collected;
    }

    public void setCollected(Boolean collected) {
        this.collected = collected;
    }

    public String getTowerLat() {
        return towerLat;
    }

    public void setTowerLat(String towerLat) {
        this.towerLat = towerLat;
    }

    public String getTowerLon() {
        return towerLon;
    }

    public void setTowerLon(String towerLon) {
        this.towerLon = towerLon;
    }

    private String aircraftModel;

    public String getAircraftModel() {
        return aircraftModel;
    }

    public void setAircraftModel(String aircraftModel) {
        this.aircraftModel = aircraftModel;
    }

    public Boolean getLastCheck() {
        return lastCheck;
    }

    public void setLastCheck(Boolean lastCheck) {
        this.lastCheck = lastCheck;
    }

    //检查确认过，用于手动采点后续的点位确认
    private Boolean lastCheck;

    public boolean areChecked() {
        return lastCheck != null && lastCheck;
    }

    @NonNull
    @Override
    public String toString() {
        return "TowerPointData{" +
                "towerName='" + towerName + '\'' +
                ", lineName='" + lineName + '\'' +
                ", towerFileName='" + towerFileName + '\'' +
                ", towerFile='" + towerFile + '\'' +
                ", createdTime='" + createdTime + '\'' +
                ", towerLat='" + towerLat + '\'' +
                ", towerLon='" + towerLon + '\'' +
                ", towerAbsoluteAltInMM=" + towerAbsoluteAltInMM +
                ", needCollection=" + needCollection +
                ", collected=" + collected +
                ", name='" + name + '\'' +
                ", fileBucket='" + fileBucket + '\'' +
                ", photoBucket='" + photoBucket + '\'' +
                ", wayPointList=" + GsonUtil.getJsonString(wayPointList) +
                ", photoCount=" + photoCount +
                ", folderPrefix='" + folderPrefix + '\'' +
                ", filled=" + filled +
                ", finished=" + finished +
                ", isFixed=" + isFixed +
                ", pw=" + pw +
                '}';
    }
}
