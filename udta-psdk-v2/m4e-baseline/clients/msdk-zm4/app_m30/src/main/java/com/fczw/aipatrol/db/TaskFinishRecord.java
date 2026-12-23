package com.fczw.aipatrol.db;

import android.text.TextUtils;

import androidx.annotation.NonNull;

import com.airia.drone.BuildConfig;
import com.fczw.aipatrol.data.PreviewImageTimeAndIndexData;
import com.fczw.aipatrol.data.TaskDataBean;
import com.fczw.aipatrol.util.FileUtil;
import com.fczw.aipatrol.util.GsonUtil;
import com.google.gson.reflect.TypeToken;
import com.tencent.mars.xlog.Log;

import org.greenrobot.greendao.annotation.Entity;
import org.greenrobot.greendao.annotation.Generated;
import org.greenrobot.greendao.annotation.Id;
import org.greenrobot.greendao.annotation.Index;
import org.greenrobot.greendao.annotation.NotNull;
import org.greenrobot.greendao.annotation.Transient;

import java.util.ArrayList;
import java.util.List;


@Entity
public class TaskFinishRecord {
    @Id(autoincrement = true)
    private Long id;

    private Long taskId;

    @Index(unique = true)
    @NotNull
    private String taskNO;

    private boolean finished = false;

    private boolean fileDownload = false;

    private boolean cloudTask = true;

    private String notifyUrl;

    private String totalTaskDataList;

    private String previewFolders;

    private boolean needUpload = true;

    private boolean needDownload = true;

    @Transient
    public boolean needUpdateTaskDataList = true;

    @Transient
    public boolean needUpdateUpload = true;

    @Transient
    public boolean needUpdateDownload = true;

    @Transient
    public List<TaskDataBean> taskDataBeanList = new ArrayList<>();

    private boolean notWayPointMission = false;

    private String lineTowerTaskDataInJsonString;

    @Generated(hash = 295569664)
    public TaskFinishRecord(Long id, Long taskId, @NotNull String taskNO, boolean finished, boolean fileDownload,
                            boolean cloudTask, String notifyUrl, String totalTaskDataList, String previewFolders,
                            boolean needUpload, boolean needDownload, boolean notWayPointMission,
                            String lineTowerTaskDataInJsonString) {
        this.id = id;
        this.taskId = taskId;
        this.taskNO = taskNO;
        this.finished = finished;
        this.fileDownload = fileDownload;
        this.cloudTask = cloudTask;
        this.notifyUrl = notifyUrl;
        this.totalTaskDataList = totalTaskDataList;
        this.previewFolders = previewFolders;
        this.needUpload = needUpload;
        this.needDownload = needDownload;
        this.notWayPointMission = notWayPointMission;
        this.lineTowerTaskDataInJsonString = lineTowerTaskDataInJsonString;
    }

    @Generated(hash = 183554587)
    public TaskFinishRecord() {
    }

    public Long getId() {
        return this.id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getTaskId() {
        return taskId;
    }

    public void setTaskId(Long taskId) {
        this.taskId = taskId;
    }

    public String getTaskNO() {
        return this.taskNO;
    }

    public void setTaskNO(String taskNO) {
        this.taskNO = taskNO;
    }

    public boolean getFinished() {
        return this.finished;
    }

    public void setFinished(boolean finished) {
        this.finished = finished;
    }

    public String getTotalTaskDataList() {
        return totalTaskDataList;
    }

    public void updateTotalTaskDataList(List<TaskDataBean> taskDataBeans) {
        if (taskDataBeans == null) {
            return;
        }
        needUpdateUpload = false;
        needUpdateDownload = false;
        int needDownloadCount = 0;
        int needUploadCount = 0;
        for (TaskDataBean taskDataBean : taskDataBeans) {
            if (taskDataBean.isShot()) {
                if (!taskDataBean.isDownloaded()) {
                    needDownloadCount++;
                } else if (!taskDataBean.isUploaded()) {
                    needUploadCount++;
                }
            }
        }
        if (needDownloadCount == 0) {
            this.needDownload = false;
        }
        if (needUploadCount == 0) {
            this.needUpload = false;
        }
        setTotalTaskDataList(GsonUtil.getJsonString(taskDataBeans));
    }


    public synchronized void setTotalTaskDataList(String totalTaskDataList) {
        if (!TextUtils.isEmpty(totalTaskDataList)) {
            if (!totalTaskDataList.equals(this.totalTaskDataList)) {
                needUpdateTaskDataList = true;
                needUpdateUpload = true;
                needUpdateDownload = true;
                Log.i("T-R", "update TaskDataList source");
            } else {
                Log.i("T-R", "update TaskDataList without change anything 1 ");
            }
        } else {
            if (taskDataBeanList != null && !taskDataBeanList.isEmpty()) {
                Log.i("T-R", "clear TaskDataList");
                taskDataBeanList.clear();
            } else {
                Log.i("T-R", "update TaskDataList without change anything 2");
            }
        }
        this.totalTaskDataList = totalTaskDataList;
    }

    public synchronized List<TaskDataBean> returnTaskDataBeanList() {
        Log.i("T-R", hashCode() + " returnTaskDataBeanList totalTaskDataList:" + totalTaskDataList + ";needUpdateTaskDataList:" + needUpdateTaskDataList);
        if (TextUtils.isEmpty(totalTaskDataList) || !needUpdateTaskDataList) {
            Log.i("T-R", hashCode() + " just return TaskDataList without refresh ");
            return taskDataBeanList;
        }
        List<TaskDataBean> dataBeanList =
                GsonUtil.fromJson(totalTaskDataList
                        , new TypeToken<List<TaskDataBean>>() {
                        }.getType());
        FileUtil.printLongText("T-R", hashCode() + " 当前taskDataList size = " +
                (dataBeanList == null ? 0 : dataBeanList.size()) +
                " , original jsonString= " + totalTaskDataList);
        needUpdateTaskDataList = false;
        taskDataBeanList = dataBeanList == null ? new ArrayList<>() : dataBeanList;
        return taskDataBeanList;
    }

    public boolean getCloudTask() {
        return this.cloudTask;
    }

    public void setCloudTask(boolean cloudTask) {
        this.cloudTask = cloudTask;
    }

    public void setFileDownload(boolean fileDownload) {
        this.fileDownload = fileDownload;
    }


    public boolean needRemovePreviewFolder() {
        List<PreviewImageTimeAndIndexData> previewImageTimeAndIndexDataList = returnPreviewFolderList();
        for (PreviewImageTimeAndIndexData previewImageTimeAndIndexData : previewImageTimeAndIndexDataList) {
            if (FileUtil.isValidFolder(previewImageTimeAndIndexData.getFolder())) {
                return false;
            }
        }
        return true;
    }

    public boolean needDownload() {
        if (finished) {
            if (debug()) {
                Log.i("T-R", "already finish, not need download");
            }
            return false;
        }
        if (!needUpdateDownload) {
            if (debug()) {
                Log.i("T-R", "record is fresh , return cache record for download ");
            }
            return needDownload;
        }

        needDownload = false;
        List<TaskDataBean> taskDataBeans = returnTaskDataBeanList();
        for (TaskDataBean taskDataBean : taskDataBeans) {
            if (taskDataBean.isShot() && !taskDataBean.isDownloaded()) {
                needDownload = true;
            }
        }
        needUpdateDownload = false;
        return needDownload;
    }


    public boolean debug() {
        return BuildConfig.DEBUG;
    }

    public boolean needUpload() {
        if (finished) {
            if (debug()) {
                Log.i("T-R", "already finish or not cloud, not need to upload");
            }
            return false;
        }
        if (!cloudTask) {
            if (debug()) {
                Log.i("T-R", " not cloud, not need to upload");
            }
            return false;
        }
        if (!needUpdateUpload) {
            if (debug()) {
                Log.i("T-R", "record is fresh , return cache record for upload ");
            }
            return needUpload;
        }
        needUpload = false;
        List<TaskDataBean> taskDataBeans = returnTaskDataBeanList();
        for (TaskDataBean taskDataBean : taskDataBeans) {
            if (taskDataBean.isShot() && taskDataBean.isDownloaded() && !taskDataBean.isUploaded()) {
                needUpload = true;
                break;
            }
        }
        needUpdateUpload = false;
        return needUpload;
    }


    public boolean getFileDownload() {
        return this.fileDownload;
    }

    public String getNotifyUrl() {
        return this.notifyUrl;
    }

    public void setNotifyUrl(String notifyUrl) {
        this.notifyUrl = notifyUrl;
    }

    public String getPreviewFolders() {
        return this.previewFolders;
    }

    public void setPreviewFolders(String previewFolders) {
        this.previewFolders = previewFolders;
    }

    public List<PreviewImageTimeAndIndexData> returnPreviewFolderList() {
        if (TextUtils.isEmpty(previewFolders)) {
            return new ArrayList<>();
        }
        List<PreviewImageTimeAndIndexData> previewFolderList =
                GsonUtil.fromJson(previewFolders,
                        new TypeToken<List<PreviewImageTimeAndIndexData>>() {
                        }.getType());
        FileUtil.printLongText("T-R", "当前previewFolderList size = " +
                (previewFolderList == null ? 0 : previewFolderList.size()) +
                " , original jsonString= " + previewFolders);
        return previewFolderList == null ? new ArrayList<>() : previewFolderList;
    }

    public boolean havePreviewFolder(@NonNull String folderName) {
        return previewFolders != null && previewFolders.contains(folderName);
    }

//    public boolean isNeedUpload() {
//        return needUpload;
//    }

    public void setNeedUpload(boolean needUpload) {
        this.needUpload = needUpload;
    }


    public void setNeedDownload(boolean needDownload) {
        this.needDownload = needDownload;
    }


    /**
     * do not use this method , use needUpload() instead
     *
     * @return
     */
    public boolean getNeedUpload() {
        return this.needUpload;
    }

    /**
     * do not use this method , use needDownload() instead
     *
     * @return
     */
    public boolean getNeedDownload() {
        return this.needDownload;
    }

    public boolean getNotWayPointMission() {
        return this.notWayPointMission;
    }

    public void setNotWayPointMission(boolean notWayPointMission) {
        this.notWayPointMission = notWayPointMission;
    }

    public String getLineTowerTaskDataInJsonString() {
        return this.lineTowerTaskDataInJsonString;
    }

    public void setLineTowerTaskDataInJsonString(String lineTowerTaskDataInJsonString) {
        this.lineTowerTaskDataInJsonString = lineTowerTaskDataInJsonString;
    }

}
