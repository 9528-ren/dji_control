package com.fczw.aipatrol.data;

import com.tencent.mars.xlog.Log;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * @author chengzhen
 */
public class TaskDataBean {
    public static final String TAG = "TaskDataBean";
    private int pointIndexInTower = -1;
    private int pointIndexInTask = -1;
    private int photoIndexInTask = -1;
    private int mediaIndexInDJI = -1;
    private Integer thermalMediaIndexInDJI;
    private int towerIndexInTask = -1;
    private long fileSize = 0;
    private String createTime = "";
    private String mediaName = null;
    private String towerName;
    private String lineName;
    private String devicePartName = null;
    private String folderPath = null;
    private String mediaBucket = null;

    private long taskId = 0;
    private String taskNO = null;
    private List<String> previewFileShortPathList = new ArrayList<>();
    private boolean downloaded = false;
    private boolean uploaded = false;
    private boolean deleted = false;
    private boolean shot = false;
    private int repeatedTimes = 0;
    private int dirNo = 0;
    private int fileNo = 0;
    //额外需要红外照片，也就是一个航点会生成一张可见光照片和一张红外照片
    private Boolean needThermal = false;

    //仅需红外照片，也就是一个航点只会有一张红外照片生成
    private Boolean onlyThermal = false;

    //原图下载后的文件名
    private String downloadFileName;

    //回调发生时记录的app时间，粗筛用
    public long recordTime;

    public String getDownloadFileName() {
        return downloadFileName == null ? "" : downloadFileName;
    }

    public void setDownloadFileName(String downloadFileName) {
        this.downloadFileName = downloadFileName == null ? "" : downloadFileName;
    }

    public boolean getNeedThermal() {
        return needThermal == null ? false : needThermal;
    }

    public void setNeedThermal(Boolean needThermal) {
        this.needThermal = needThermal;
    }

    public boolean getOnlyThermal() {
        return onlyThermal == null ? false : onlyThermal;
    }

    public void setOnlyThermal(Boolean onlyThermal) {
        this.onlyThermal = onlyThermal;
    }

    public TaskDataBean getSimpleCopy(String timeTag) {
        TaskDataBean v = new TaskDataBean();
        v.setTaskNO(taskNO);
        v.setTaskId(taskId);
        v.setLineName(lineName);
        v.setTowerName(towerName);
        v.setMediaBucket(mediaBucket);
        v.setCreateTime(timeTag);
        v.setRecordTime(recordTime);
        v.setFolderPath(folderPath);
        return v;
    }

    public TaskDataBean getFullCopy() {
        TaskDataBean taskDataBean = new TaskDataBean();
        taskDataBean.setCreateTime(createTime);
        taskDataBean.setDirNo(dirNo);
        taskDataBean.setDownloaded(downloaded);
        taskDataBean.setFileNo(fileNo);
        taskDataBean.setFileSize(fileSize);
        taskDataBean.setFolderPath(folderPath);
        taskDataBean.setLineName(lineName);
        taskDataBean.setMediaBucket(mediaBucket);
        taskDataBean.setMediaIndexInDJI(mediaIndexInDJI);
        taskDataBean.setMediaName(mediaName);
        taskDataBean.setDevicePartName(devicePartName);
        taskDataBean.setNeedThermal(needThermal);
        taskDataBean.setOnlyThermal(onlyThermal);
        taskDataBean.setPhotoIndexInTask(photoIndexInTask);
        taskDataBean.setPointIndexInTask(pointIndexInTask);
        taskDataBean.setPointIndexInTower(pointIndexInTower);
        taskDataBean.getPreviewFileShortPath().addAll(previewFileShortPathList);
        taskDataBean.setRepeatedTimes(repeatedTimes);
        taskDataBean.setShot(shot);
        taskDataBean.setTaskNO(taskNO);
        taskDataBean.setTaskId(taskId);
        taskDataBean.setTowerName(towerName);
        taskDataBean.setTowerIndexInTask(towerIndexInTask);
        taskDataBean.setUploaded(uploaded);
        taskDataBean.setRecordTime(recordTime);
        return taskDataBean;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        if (mediaName == null) return false;
        TaskDataBean that = (TaskDataBean) o;
        return mediaIndexInDJI == that.mediaIndexInDJI && mediaName.equals(that.mediaName);
    }

    @Override
    public int hashCode() {
        return Objects.hash(mediaIndexInDJI, mediaName);
    }

    public int getPointIndexInTask() {
        return pointIndexInTask;
    }

    public void setPointIndexInTask(int pointIndexInTask) {
        this.pointIndexInTask = pointIndexInTask;
    }

    public int getPhotoIndexInTask() {
        return photoIndexInTask;
    }

    public void setPhotoIndexInTask(int photoIndexInTask) {
        this.photoIndexInTask = photoIndexInTask;
    }

    public int getMediaIndexInDJI() {
        return mediaIndexInDJI;
    }

    public void setMediaIndexInDJI(int mediaIndexInDJI) {
        this.mediaIndexInDJI = mediaIndexInDJI;
    }

    public String getDevicePartName() {
        return devicePartName;
    }

    public void setDevicePartName(String devicePartName) {
        this.devicePartName = devicePartName;
    }

    public String getMediaName() {
        return mediaName;
    }

    public void setMediaName(String mediaName) {
        this.mediaName = mediaName;
    }

    public boolean isDownloaded() {
        return downloaded;
    }

    public void setDownloaded(boolean downloaded) {
        this.downloaded = downloaded;
    }

    public boolean isUploaded() {
        return uploaded;
    }

    public void setUploaded(boolean uploaded) {
        this.uploaded = uploaded;
    }

    public int getTowerIndexInTask() {
        return towerIndexInTask;
    }

    public void setTowerIndexInTask(int towerIndexInTask) {
        this.towerIndexInTask = towerIndexInTask;
    }

    public long getFileSize() {
        return fileSize;
    }

    public void setFileSize(long fileSize) {
        this.fileSize = fileSize;
    }

    public String getCreateTime() {
        return createTime;
    }

    public void setCreateTime(String createTime) {
        this.createTime = createTime;
    }

    public boolean isShot() {
        return shot;
    }

    public void setShot(boolean shot) {
        this.shot = shot;
    }

    public String getFolderPath() {
        return folderPath;
    }

    public void setFolderPath(String folderPath) {
        this.folderPath = folderPath;
    }

    public void updateShot(int mediaIndex, String timeCreated, long fileSize) {
        Log.i(TAG, "updateShot: " + getMediaName() + "" + this);
        setShot(true);
        setMediaIndexInDJI(mediaIndex);
        setCreateTime(timeCreated);
        setRecordTime(System.currentTimeMillis());
        setFileSize(fileSize);
    }

    public int getPointIndexInTower() {
        return pointIndexInTower;
    }

    public void setPointIndexInTower(int pointIndexInTower) {
        this.pointIndexInTower = pointIndexInTower;
    }

    public List<String> getPreviewFileShortPath() {
        return previewFileShortPathList;
    }

    public void clearPreviewFileShortPath() {
        if (previewFileShortPathList != null && !previewFileShortPathList.isEmpty()) {
            for (int i = 1; i < previewFileShortPathList.size(); i++) {
                previewFileShortPathList.remove(i);
            }
        }
    }

    public void addPreviewFileShortPath(String previewFileShortPath) {
        if (previewFileShortPathList == null) {
            previewFileShortPathList = new ArrayList<>();
        }
        this.previewFileShortPathList.add(previewFileShortPath);
    }

    public int getRepeatedTimes() {
        return repeatedTimes;
    }

    public void setRepeatedTimes(int repeatedTimes) {
        this.repeatedTimes = repeatedTimes;
    }


    public String getMediaBucket() {
        return mediaBucket;
    }

    public void setMediaBucket(String mediaBucket) {
        this.mediaBucket = mediaBucket;
    }

    public long getTaskId() {
        return taskId;
    }

    public void setTaskId(long taskId) {
        this.taskId = taskId;
    }

    public String getTaskNO() {
        return taskNO;
    }

    public void setTaskNO(String taskNO) {
        this.taskNO = taskNO;
    }

    public int getDirNo() {
        return dirNo;
    }

    public void setDirNo(int dirNo) {
        this.dirNo = dirNo;
    }

    public int getFileNo() {
        return fileNo;
    }

    public void setFileNo(int fileNo) {
        this.fileNo = fileNo;
    }

    public Integer getThermalMediaIndexInDJI() {
        return thermalMediaIndexInDJI;
    }

    public void setThermalMediaIndexInDJI(Integer thermalMediaIndexInDJI) {
        this.thermalMediaIndexInDJI = thermalMediaIndexInDJI;
    }

    public String getTowerName() {
        return towerName;
    }

    public void setTowerName(String towerName) {
        this.towerName = towerName;
    }

    public String getLineName() {
        return lineName;
    }

    public void setLineName(String lineName) {
        this.lineName = lineName;
    }

    public long getRecordTime() {
        return recordTime;
    }

    public void setRecordTime(long recordTime) {
        this.recordTime = recordTime;
    }

    public boolean isDeleted() {
        return deleted;
    }

    public void setDeleted(boolean deleted) {
        this.deleted = deleted;
    }
}
