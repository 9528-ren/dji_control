package com.fczw.aipatrol.data;

import android.os.Parcel;
import android.os.Parcelable;
import android.text.TextUtils;

import java.util.List;

import dji.v5.common.utils.GpsUtils;


public class PointSimpleData implements Parcelable {
    // 树障所需
    private Float speed = null;
    // 单位：秒
    private float hoverTime;
    // 单位：米
    private float lateralOffset;
    private float forwardOffset;
    // 默认：true
    private boolean treeObstacleAnalysis;

    public PointSimpleData autoFillTreeObstacleAnalysisInfo(boolean daoxian, boolean start) {
        mediaName = "安全点";
        treeObstacleAnalysis = true;

        if (daoxian) {
            if (start) {
                this.lateralOffset = -1.6F;
                this.forwardOffset = -3.6F;
                this.speed = 1.5F;
                this.hoverTime = 3.0F;
            } else {
                this.lateralOffset = 1.6F;
                this.forwardOffset = -3.6F;
                this.speed = 2.0F;
                this.hoverTime = 15.0F;
            }
        } else {
            if (start) {
                this.lateralOffset = 0;
                this.forwardOffset = 0;
                this.speed = 2.0F;
                this.hoverTime = 3.0F;
            } else {
                this.lateralOffset = 0;
                this.forwardOffset = 0;
                this.speed = 2.0F;
                this.hoverTime = 3.0F;
            }
        }
        return this;
    }

    private double lat;
    private double lon;
    private double alt;
    private Double head;
    private Double relativeAlt = null;

    public Double getRelativeAlt() {
        return relativeAlt;
    }

    public void setRelativeAlt(Double relativeAlt) {
        this.relativeAlt = relativeAlt;
    }

    public Double getAdjustedHead() {
        return adjustedHead;
    }

    public void setAdjustedHead(Double adjustedHead) {
        this.adjustedHead = adjustedHead;
    }

    private boolean useOriginalGimbalPitch = false;
    private boolean useOriginalHead = false;
    private Double adjustedHead;
    private Double gimbalPitch;
    private boolean shoot = false;
    private String devicePartName;
    private String mediaName = "";
    private String savePath;

    private String aircraftModel;

    private String recordPhotoPreviewPath;
    private int index = -1;
    private Integer focalLength;
    private String rtkPositionSolution = "";
    private boolean clockWise = true; //转头方向
    private int waitTimeBeforeShoot = 1000;  //拍照前AI处理时间

    private Boolean isMerged = false;
    private Integer photoCountOfThisPoint = 1;
    private Integer shotCount = 0;

    private String cameraSource = "";
    private boolean isManualAdd = false;

    public boolean isManualAdd() {
        return isManualAdd;
    }

    public void setManualAdd(boolean manualAdd) {
        isManualAdd = manualAdd;
    }

    public String getCameraSource() {
        return cameraSource;
    }

    public void setCameraSource(String cameraSource) {
        this.cameraSource = cameraSource;
    }

    //单点多拍使用，存放该点位第二、三、四。。。的点位拍照信息
    private List<PointSimpleData> subPointList;

    private ShotPointPack shotPointPack;

    public ShotPointPack getShotPointPack() {
        return shotPointPack;
    }

    public void setShotPointPack(ShotPointPack shotPointPack) {
        this.shotPointPack = shotPointPack;
    }

    public List<PointSimpleData> getSubPointList() {
        return subPointList;
    }

    public void setSubPointList(List<PointSimpleData> subPointList) {
        this.subPointList = subPointList;
    }

    public Boolean getMerged() {
        return isMerged;
    }

    public void setMerged(Boolean merged) {
        isMerged = merged;
    }

    public Integer getPhotoCountOfThisPoint() {
        return photoCountOfThisPoint;
    }

    public void setPhotoCountOfThisPoint(Integer photoCountOfThisPoint) {
        this.photoCountOfThisPoint = photoCountOfThisPoint;
    }

    public Integer getShotCount() {
        return shotCount;
    }

    public void setShotCount(Integer shotCount) {
        this.shotCount = shotCount;
    }

    /**
     * 1=startRecordVideo
     * 2=stopRecordVideo
     */
    private Integer actionType = null;

    public Integer getActionType() {
        return actionType;
    }

    public void setActionType(Integer actionType) {
        this.actionType = actionType;
    }

    public Boolean getTowerTail() {
        return isTowerTail;
    }

    public void setTowerTail(Boolean towerTail) {
        isTowerTail = towerTail;
    }

    private Boolean isTowerTail = null;

    public boolean isClockWise() {
        return clockWise;
    }

    public void setClockWise(boolean clockWise) {
        this.clockWise = clockWise;
    }

    public int getWaitTimeBeforeShoot() {
        return waitTimeBeforeShoot;
    }

    public void setWaitTimeBeforeShoot(int waitTimeBeforeShoot) {
        this.waitTimeBeforeShoot = waitTimeBeforeShoot;
    }

    public PointSimpleData getCopy() {
        return new PointSimpleData(lat, lon, alt, head, gimbalPitch, shoot,
                devicePartName, mediaName, recordPhotoPreviewPath,
                focalLength, cameraSource, shotPointPack, rtkPositionSolution, relativeAlt, isManualAdd);
    }


    public PointSimpleData getSimpleCopy() {
        PointSimpleData simpleData = new PointSimpleData();
        simpleData.setLat(lat);
        simpleData.setLon(lon);
        simpleData.setAlt(alt);
        simpleData.setHead(head);
        return simpleData;
    }


    public boolean isTooCloseTo(PointSimpleData other) {
        if (other == null) {
            return false;
        }
        return GpsUtils.distance(lat, lon,
                other.lat, other.lon) <= 0.5
                && Math.abs(alt - other.alt) <= 0.5;
    }

    public boolean isTooFarTo(PointSimpleData other, double distance) {
        if (other == null) {
            return false;
        }
        return GpsUtils.distance(lat, lon,
                other.lat, other.lon) > distance;
    }


    public String getRecordPhotoPreviewPath() {
        return recordPhotoPreviewPath;
    }

    public void setRecordPhotoPreviewPath(String recordPhotoPreviewPath) {
        this.recordPhotoPreviewPath = recordPhotoPreviewPath;
    }

    public PointSimpleData(double lat, double lon, double alt, Double head, Double gimbalPitch) {
        this.lat = lat;
        this.lon = lon;
        this.relativeAlt = alt;
        this.head = head;
        this.gimbalPitch = gimbalPitch;
    }

    public PointSimpleData(double lat, double lon, double alt, Double head, Double gimbalPitch,
                           boolean shoot, String devicePartName, String mediaName, String recordPhotoPreviewPath,
                           Integer focalLength, String cameraSource, ShotPointPack shotPointPack, String rtkPositionSolution, Double relativeAlt, boolean isManualAdd) {
        this.lat = lat;
        this.lon = lon;
        this.alt = alt;
        this.head = head;
        this.gimbalPitch = gimbalPitch;
        this.shoot = shoot;
        this.devicePartName = devicePartName;
        this.mediaName = mediaName;
        this.recordPhotoPreviewPath = recordPhotoPreviewPath;
        this.focalLength = focalLength;
        this.cameraSource = cameraSource;
        this.shotPointPack = shotPointPack;
        this.rtkPositionSolution = rtkPositionSolution;
        this.relativeAlt = relativeAlt;
        this.isManualAdd = isManualAdd;
    }

    public String getRtkPositionSolution() {
        return rtkPositionSolution;
    }

    public void setRtkPositionSolution(String rtkPositionSolution) {
        this.rtkPositionSolution = rtkPositionSolution;
    }

    public String getMediaName() {
        return mediaName;
    }

    public void setMediaName(String mediaName) {
        this.mediaName = mediaName;
    }

    public boolean getShoot() {
        return shoot;
    }

    public void setShoot(boolean shoot) {
        this.shoot = shoot;
    }

    public int getIndex() {
        return index;
    }

    public void setIndex(int index) {
        this.index = index;
    }

    public double getLat() {
        return lat;
    }

    public void setLat(double lat) {
        this.lat = lat;
    }

    public double getLon() {
        return lon;
    }

    public void setLon(double lon) {
        this.lon = lon;
    }

    public double getAlt() {
        return alt;
    }

    public void setAlt(double alt) {
        this.alt = alt;
    }

    public Double getHead() {
        return head;
    }

    public void setHead(double head) {
        this.head = head;
    }

    public double getGimbalPitch() {
        return gimbalPitch == null ? 0 : gimbalPitch;
    }

    public void setGimbalPitch(Double gimbalPitch) {
        this.gimbalPitch = gimbalPitch;
    }

    public String getDevicePartName() {
        return devicePartName;
    }

    public void setDevicePartName(String devicePartName) {
        this.devicePartName = devicePartName;
    }


    public String getSavePath() {
        return savePath;
    }

    public void setSavePath(String savePath) {
        this.savePath = savePath;
    }

    @Override
    public int describeContents() {
        return 0;
    }

    @Override
    public void writeToParcel(Parcel dest, int flags) {
        dest.writeDouble(this.lat);
        dest.writeDouble(this.lon);
        dest.writeDouble(this.alt);
        dest.writeValue(this.head);
        dest.writeValue(this.gimbalPitch);
        dest.writeByte(this.shoot ? (byte) 1 : (byte) 0);
        dest.writeString(this.devicePartName);
        dest.writeString(this.rtkPositionSolution);
        dest.writeString(this.mediaName);
        dest.writeInt(this.index);
    }

    public void readFromParcel(Parcel source) {
        this.lat = source.readDouble();
        this.lon = source.readDouble();
        this.alt = source.readDouble();
        this.head = (Double) source.readValue(Double.class.getClassLoader());
        this.gimbalPitch = (Double) source.readValue(Double.class.getClassLoader());
        this.shoot = source.readByte() != 0;
        this.devicePartName = source.readString();
        this.rtkPositionSolution = source.readString();
        this.mediaName = source.readString();
        this.index = source.readInt();
    }


    public PointSimpleData() {
    }

    protected PointSimpleData(Parcel in) {
        this.lat = in.readDouble();
        this.lon = in.readDouble();
        this.alt = in.readDouble();
        this.head = (Double) in.readValue(Double.class.getClassLoader());
        this.gimbalPitch = (Double) in.readValue(Double.class.getClassLoader());
        this.shoot = in.readByte() != 0;
        this.devicePartName = in.readString();
        this.rtkPositionSolution = in.readString();
        this.mediaName = in.readString();
        this.index = in.readInt();
    }

    public static final Creator<PointSimpleData> CREATOR = new Creator<PointSimpleData>() {
        @Override
        public PointSimpleData createFromParcel(Parcel source) {
            return new PointSimpleData(source);
        }

        @Override
        public PointSimpleData[] newArray(int size) {
            return new PointSimpleData[size];
        }
    };

    public Integer getFocalLength() {
        return focalLength;
    }

    public void setFocalLength(Integer focalLength) {
        this.focalLength = focalLength;
    }


    public Float getSpeed() {
        return speed;
    }

    public void setSpeed(Float speed) {
        this.speed = speed;
    }

    public void setUseOriginalHead(boolean useOriginalHead) {
        this.useOriginalHead = useOriginalHead;
    }

    public boolean getUseOriginalHead() {
        return useOriginalHead;
    }

    public boolean getUseOriginalGimbalPitch() {
        return useOriginalGimbalPitch;
    }

    public void setUseOriginalGimbalPitch(boolean useOriginalGimbalPitch) {
        this.useOriginalGimbalPitch = useOriginalGimbalPitch;
    }

    public String getAircraftModel() {
        return aircraftModel;
    }

    public void setAircraftModel(String aircraftModel) {
        this.aircraftModel = aircraftModel;
    }

    public boolean isTongdaoPoint() {
        return getShoot() && getDevicePartName().contains("通道");
    }

    public boolean isTowerUpPoint() {
        return getShoot() && (TextUtils.equals("塔头上侧", getDevicePartName()) || TextUtils.equals("塔顶位置", getDevicePartName()));
    }

}
