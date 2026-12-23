package com.airia.drone.core;

import androidx.annotation.NonNull;

import com.airia.drone.callback.DroneActionCallback;
import com.airia.drone.callback.TaskDataCallback;
import com.airia.photo.PRT;
import com.fczw.aipatrol.data.LineTowerTaskData;
import com.fczw.aipatrol.data.TaskDataBean;
import com.fczw.aipatrol.db.DbRecordUtil;
import com.fczw.aipatrol.db.TaskFinishRecord;
import com.fczw.aipatrol.http.UserApiUtil;
import com.fczw.aipatrol.util.AiriaThreadPoolManager;
import com.fczw.aipatrol.util.GsonUtil;
import com.fczw.aipatrol.util.ToastUtils;
import com.tencent.mars.xlog.Log;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;


public class AiriaMediaManager {

    private static AiriaMediaManager INSTANCE = new AiriaMediaManager();
    public static final String TAG = "AiriaMediaManager";
    public static final String TAG_JIJIAN = "Patrol@JiJian@AiriaMediaManager";

    public static AiriaMediaManager getInstance() {
        return INSTANCE;
    }

    private AtomicBoolean isDoingDownload = new AtomicBoolean(false);

    private AtomicBoolean uploading = new AtomicBoolean(false);
    private ScheduledExecutorService downloadFileService;

    public boolean getIsDownloadingFile() {
        return isDownloadingFile.get();
    }

    private AtomicBoolean isDownloadingFile = new AtomicBoolean(false);
    private ScheduledExecutorService uploadFileService;
    private ExecutorService gridPhotoUploadFileService;
    private AtomicBoolean isUploadingFile = new AtomicBoolean(false);
    private TaskDataCallback taskDataCallback = null;
//    private SparseArray<TaskDataCallback> taskDataCallbackSparseArray = new SparseArray<>();

    public void pauseDownloadPhoto() {
        if (isDoingDownload.compareAndSet(true, false)) {
            Log.i(TAG + "|DJI-Camera ", "暂停下载");
            try {
                AiriaThreadPoolManager.shutdownThreadPoolNow(downloadFileService);
                downloadFileService = null;
                try {
                    Thread.sleep(3000);
                } catch (InterruptedException e) {
                    e.printStackTrace();
                }
                AiriaCamera.resetFromDownload();
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }

    public static void init(TaskDataCallback taskDataCallback) {
        INSTANCE.taskDataCallback = taskDataCallback;
//        INSTANCE.resumeDownloadPhoto();

        AiriaDroneController.setDroneActionCallback(2, new DroneActionCallback() {
            @Override
            public void motorStart() {
                Log.i(TAG, "飞机电机启动");
                if (isDownloadingFile()) {
                    AiriaThreadPoolManager.execute(new Runnable() {
                        @Override
                        public void run() {
                            INSTANCE.pauseDownloadPhoto();
                        }
                    });
                }
            }

            @Override
            public void motorOff() {
                Log.i(TAG, "飞机电机停止");
//                if (!isDownloadingFile()) {
//                    AiriaThreadPoolManager.execute(new Runnable() {
//                        @Override
//                        public void run() {
//                            INSTANCE.resumeDownloadPhoto();
//                        }
//                    });
//                }
            }

            @Override
            public void onCB1Down() {

            }

            @Override
            public void onCB2Down() {
                //ignore
            }

            @Override
            public void onCB3Down() {

            }

            @Override
            public void onPhotoVideoSwitch() {

            }
        });
    }


    public static void destroy() {
        INSTANCE.taskDataCallback = null;
        AiriaDroneController.setDroneActionCallback(2, null);
        INSTANCE.pauseDownloadPhoto();
        INSTANCE.stopUploadPhoto();


    }


    public String downloadMediaFileSync(String taskNO) {
        if (isDoingDownload.compareAndSet(false, true)) {
            TaskFinishRecord taskFinishRecord = DbRecordUtil.queryTaskFinishRecord(taskNO);
            if (taskFinishRecord == null || !taskFinishRecord.needDownload()) {
                return " 没有需要下载的数据记录 ";
            }
            if (!AiriaDroneController.INSTANCE.isOKForDownload()) {
                Log.d(TAG, "");
                return "当前情况下不允许下载";
            }
            String error = downloadTaskDatas(taskFinishRecord);
            if (!isDownloadingFile.get()) {
                isDoingDownload.set(false);
            }
            return error;
        } else {
            String desc = "已在任务下载中，请稍后再试";
            ToastUtils.setResultToToast(desc);
            return desc;
        }
    }

    @NonNull
    private String downloadTaskDatas(TaskFinishRecord taskFinishRecord) {
        if (isDownloadingFile.compareAndSet(false, true)) {
            try {
                List<TaskDataBean> aTaskDataBeanList =
                        taskFinishRecord.returnTaskDataBeanList();
                List<TaskDataBean> needDownloadTaskDataBeans = new ArrayList<>();
                for (int i = 0; i < aTaskDataBeanList.size(); i++) {
                    if (aTaskDataBeanList.get(i).isShot() &&
                            !aTaskDataBeanList.get(i).isDownloaded()) {
                        needDownloadTaskDataBeans.add(aTaskDataBeanList.get(i));
                    }
                }
                boolean haveRepeat = false;
                for (TaskDataBean taskDataBean : needDownloadTaskDataBeans) {
                    if (taskDataBean.getRepeatedTimes() > 0) {
                        haveRepeat = true;
                    }
                }
                if (needDownloadTaskDataBeans.isEmpty()) {
                    taskFinishRecord.setFinished(true);
                    DbRecordUtil
                            .insertOrReplaceTaskFinishRecord(taskFinishRecord);
                    isDownloadingFile.set(false);
                    return "待下载照片列表为空，将记录置为已完成";
                }
                AiriaCamera.download(needDownloadTaskDataBeans,
                        new TaskDataCallback() {


                            @Override
                            public void downloadProgress(int downloadedCount, int totalCount) {
                                if (INSTANCE.taskDataCallback != null) {
                                    INSTANCE.taskDataCallback
                                            .downloadProgress(downloadedCount, totalCount);
                                }
                            }

                            @Override
                            public void downloadSpeed(float size, float downloadSpeed) {

                            }

                            @Override
                            public void uploadProgress(int uploadedCount, int totalCount) {

                            }

                            @Override
                            public void onSingleFileDownload(String mediaName, String mediaFolderPath) {

                            }

                            @Override
                            public void onSingleFileDownloadWithTaskData(String mediaName, String mediaFolderPath, TaskDataBean taskDataBean) {

                            }
                        });
                taskFinishRecord
                        .updateTotalTaskDataList(aTaskDataBeanList);
                DbRecordUtil.insertOrReplaceTaskFinishRecord(taskFinishRecord);
                AiriaCamera.resetFromDownload();
                isDownloadingFile.set(false);
                return "下载顺利结束";
            } catch (Exception e) {
                Log.printErrStackTrace(TAG, e, "下载失败");
                isDownloadingFile.set(false);
                return "下载异常结束";
            }
        } else {
            String desc = "正在下载数据中";
            Log.i(TAG, desc);
            return desc;
        }
    }

    public void resumeDownloadPhoto() {
        if (isDoingDownload.compareAndSet(false, true)) {
            Log.i(TAG + "|DJI-Camera ", "继续下载");
            try {
                downloadFileService = AiriaThreadPoolManager
                        .getScheduledExecutorService(1, "download-file");
                downloadFileService.scheduleWithFixedDelay(new Runnable() {
                    @Override
                    public void run() {
                        if (!AiriaDroneController.INSTANCE.isOKForDownload()) {
                            Log.d(TAG, "当前不能下载");
                            return;
                        }
                        TaskFinishRecord nextUnFinishTaskFinishRecord =
                                DbRecordUtil.getNextUnFinishTaskFinishRecord(true);
                        if (nextUnFinishTaskFinishRecord == null) {
                            Log.d(TAG, "当前无需下载");
                            handleGridLinePhoto(null, null);
                            return;
                        }
                        if (isDownloadingFile.compareAndSet(false, true)) {
                            try {
                                List<TaskDataBean> aTaskDataBeanList =
                                        nextUnFinishTaskFinishRecord.returnTaskDataBeanList();
                                List<TaskDataBean> needDownloadTaskDataBeans = new ArrayList<>();
                                for (int i = 0; i < aTaskDataBeanList.size(); i++) {
                                    if (aTaskDataBeanList.get(i).isShot() &&
                                            !aTaskDataBeanList.get(i).isDownloaded()) {
                                        needDownloadTaskDataBeans.add(aTaskDataBeanList.get(i));
                                    }
                                }
                                boolean downloadFromStartToEnd = false;
                                for (TaskDataBean taskDataBean : needDownloadTaskDataBeans) {
                                    if (taskDataBean.getRepeatedTimes() > 0) {
                                        downloadFromStartToEnd = true;
                                    }
                                }
                                if (needDownloadTaskDataBeans.isEmpty()) {
                                    nextUnFinishTaskFinishRecord.setFinished(true);
                                    DbRecordUtil
                                            .insertOrReplaceTaskFinishRecord(nextUnFinishTaskFinishRecord);
                                    isDownloadingFile.set(false);
                                    return;
                                }
                                AiriaCamera.download(needDownloadTaskDataBeans,
                                        new TaskDataCallback() {

                                            @Override
                                            public void onSingleFileDownload(String mediaName, String mediaFolderPath) {

                                            }

                                            @Override
                                            public void onSingleFileDownloadWithTaskData(String mediaName, String mediaFolderPath, TaskDataBean taskDataBean) {

                                            }

                                            @Override
                                            public void downloadProgress(int downloadedCount, int totalCount) {
                                                if (INSTANCE.taskDataCallback != null) {
                                                    INSTANCE.taskDataCallback
                                                            .downloadProgress(downloadedCount, totalCount);
                                                }
                                            }

                                            @Override
                                            public void downloadSpeed(float size, float downloadSpeed) {

                                            }

                                            @Override
                                            public void uploadProgress(int uploadedCount, int totalCount) {

                                            }
                                        });
                                nextUnFinishTaskFinishRecord
                                        .updateTotalTaskDataList(aTaskDataBeanList);
                                DbRecordUtil.insertOrReplaceTaskFinishRecord(nextUnFinishTaskFinishRecord);
                                AiriaCamera.resetFromDownload();
                            } catch (Exception e) {
                                Log.printErrStackTrace(TAG, e, "下载失败");
                            }
                            isDownloadingFile.set(false);
                        }
                    }
                }, 6, 3, TimeUnit.SECONDS);
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }

    public synchronized ExecutorService getGridPhotoUploadFileService() {
        if (gridPhotoUploadFileService == null || gridPhotoUploadFileService.isShutdown()) {
            gridPhotoUploadFileService = AiriaThreadPoolManager.getExecutorService(1, "grid—photo-upload");
        }
        return gridPhotoUploadFileService;
    }

    public void handleGridLinePhoto(TaskFinishRecord gridLineTaskFinishRecord, TaskDataCallback tdcb) {

        TaskFinishRecord nextGridLineTaskFinishRecord = gridLineTaskFinishRecord == null ?
                DbRecordUtil.getNextGridLineTaskFinishRecord() : gridLineTaskFinishRecord;
        if (nextGridLineTaskFinishRecord == null) {
            Log.i(TAG_JIJIAN, "未查询到需要下载的基建任务数据");
            return;
        }
        Log.i(TAG_JIJIAN, "查询到需要下载的基建任务数据记录" + nextGridLineTaskFinishRecord.getLineTowerTaskDataInJsonString());
        LineTowerTaskData lineTowerTaskData = GsonUtil.fromJson(nextGridLineTaskFinishRecord.getLineTowerTaskDataInJsonString(), LineTowerTaskData.class);
        if (lineTowerTaskData != null) {
            if (lineTowerTaskData.getStartMediaIndex() == -1 || lineTowerTaskData.getEndMediaIndex() == -1) {
                Log.e(TAG_JIJIAN, "任务记录异常，尝试清除");
                return;
            }

            AiriaCamera.download(lineTowerTaskData.getStartMediaIndex(), lineTowerTaskData.getEndMediaIndex(),
                    lineTowerTaskData.getPhotoCount(), lineTowerTaskData.getPhotoFolderPath(), new TaskDataCallback() {
                        int uploadCount = 0;

                        @Override
                        public void downloadProgress(int downloadedCount, int totalCount) {
                            if (downloadedCount > 0) {
                                lineTowerTaskData.setDownloadPhotoCount(downloadedCount);
                            }
                            if (INSTANCE.taskDataCallback != null) {
                                INSTANCE.taskDataCallback
                                        .downloadProgress(downloadedCount, totalCount);
                            }
                            if (tdcb != null) {
                                tdcb.downloadProgress(downloadedCount, totalCount);
                            }
                        }

                        @Override
                        public void onSingleFileDownload(String mediaName, String mediaFolderPath) {
                            getGridPhotoUploadFileService().execute(new Runnable() {
                                @Override
                                public void run() {

                                    if (lineTowerTaskData.getUploadFileName() == null) {
                                        lineTowerTaskData.setUploadFileName("");
                                    } else {
                                        if (lineTowerTaskData.getUploadFileName().contains(mediaName)) {
                                            Log.e(TAG_JIJIAN, "上传" + mediaName + "跳过，已上传成功");
                                            if (INSTANCE.taskDataCallback != null) {
                                                INSTANCE.taskDataCallback
                                                        .uploadProgress(++uploadCount, lineTowerTaskData.getPhotoCount());
                                                if (tdcb != null) {
                                                    tdcb.uploadProgress(uploadCount, lineTowerTaskData.getPhotoCount());
                                                }
                                            } else {
                                                if (tdcb != null) {
                                                    tdcb.uploadProgress(++uploadCount, lineTowerTaskData.getPhotoCount());
                                                }
                                            }
                                            return;
                                        }
                                    }
                                    Log.e(TAG_JIJIAN, "下载" + mediaName + "结束，开始压缩上传");
                                    String compressFilePath = mediaFolderPath + "/" +
                                            mediaName.replace(".JPG", ".maicro").replace(".jpg", ".maicro");
                                    if (new File(compressFilePath).exists() ||
                                            PRT.getInstance().doRz(mediaFolderPath + "/" + mediaName, compressFilePath) == null) {
                                        String result = UserApiUtil.uploadTaskImage(lineTowerTaskData.getTask_id(), new File(compressFilePath), lineTowerTaskData.getPhotoInfoList().get(uploadCount));
                                        if (result == null) {
                                            Log.i(TAG_JIJIAN, "上传" + mediaName + "成功");
                                            if (INSTANCE.taskDataCallback != null) {
                                                INSTANCE.taskDataCallback
                                                        .uploadProgress(++uploadCount, lineTowerTaskData.getPhotoCount());
                                                if (tdcb != null) {
                                                    tdcb.uploadProgress(uploadCount, lineTowerTaskData.getPhotoCount());
                                                }
                                            } else {
                                                if (tdcb != null) {
                                                    tdcb.uploadProgress(++uploadCount, lineTowerTaskData.getPhotoCount());
                                                }
                                            }

                                            lineTowerTaskData
                                                    .setUploadPhotoCount(lineTowerTaskData.getUploadPhotoCount() + 1);
                                            lineTowerTaskData
                                                    .setUploadFileName(lineTowerTaskData.getUploadFileName() + mediaName);
                                            nextGridLineTaskFinishRecord.setLineTowerTaskDataInJsonString(GsonUtil
                                                    .getJsonString(lineTowerTaskData));
                                            DbRecordUtil.insertOrReplaceTaskFinishRecord(nextGridLineTaskFinishRecord);
                                            if (lineTowerTaskData.getUploadPhotoCount() >=
                                                    lineTowerTaskData.getPhotoCount() &&
                                                    lineTowerTaskData.getPhotoCount() > 0) {
                                                Log.e(TAG_JIJIAN, "上传" + lineTowerTaskData.getTask_no() + "数据结束,清除记录");
                                                nextGridLineTaskFinishRecord.setLineTowerTaskDataInJsonString("");
                                                DbRecordUtil.insertOrReplaceTaskFinishRecord(nextGridLineTaskFinishRecord);
                                            } else {
                                                Log.e(TAG_JIJIAN, "上传" + lineTowerTaskData.getTask_no() + "继续");
                                            }
                                        } else {
                                            Log.e(TAG_JIJIAN, "上传" + mediaName + "失败");
                                        }
                                    } else {
                                        Log.e(TAG_JIJIAN, "上传" + mediaName + "失败，压缩失败");
                                    }
                                }
                            });
                        }

                        @Override
                        public void onSingleFileDownloadWithTaskData(String mediaName, String mediaFolderPath, TaskDataBean taskDataBean) {

                        }


                        @Override
                        public void downloadSpeed(float size, float downloadSpeed) {
                            Log.e(TAG_JIJIAN, "下载速度" + downloadSpeed);
                        }

                        @Override
                        public void uploadProgress(int uploadedCount, int totalCount) {
                            if (INSTANCE.taskDataCallback != null) {
                                INSTANCE.taskDataCallback
                                        .uploadProgress(uploadedCount, totalCount);
                            }
                            if (tdcb != null) {
                                tdcb.uploadProgress(uploadedCount, totalCount);
                            }
                        }
                    }, lineTowerTaskData.getOtherTypeImageArray());
        }
    }

    public void handleGridLineSDPhoto(File dCIMFile, TaskFinishRecord gridLineTaskFinishRecord, TaskDataCallback tdcb) {

        TaskFinishRecord nextGridLineTaskFinishRecord = gridLineTaskFinishRecord == null ?
                DbRecordUtil.getNextGridLineTaskFinishRecord() : gridLineTaskFinishRecord;
        if (nextGridLineTaskFinishRecord == null) {
            Log.i(TAG_JIJIAN, "handleGridLineSDPhoto 未查询到SD卡需要下载的基建任务数据");
            return;
        }
        Log.i(TAG_JIJIAN, "handleGridLineSDPhoto 查询到SD卡需要下载的基建任务数据记录" + nextGridLineTaskFinishRecord.getLineTowerTaskDataInJsonString());
        LineTowerTaskData lineTowerTaskData = GsonUtil.fromJson(nextGridLineTaskFinishRecord.getLineTowerTaskDataInJsonString(), LineTowerTaskData.class);
        if (lineTowerTaskData != null) {
            if (lineTowerTaskData.getStartMediaIndex() == -1 || lineTowerTaskData.getEndMediaIndex() == -1) {
                Log.e(TAG_JIJIAN, "handleGridLineSDPhoto 任务记录异常，尝试清除");
                return;
            }

            AiriaCamera.downloadSD(dCIMFile, lineTowerTaskData.getPhotoInfoList(), lineTowerTaskData.getPhotoCount(), lineTowerTaskData.getPhotoFolderPath(), new TaskDataCallback() {
                int uploadCount = 0;

                @Override
                public void downloadProgress(int downloadedCount, int totalCount) {
                    if (downloadedCount > 0) {
                        lineTowerTaskData.setDownloadPhotoCount(downloadedCount);
                    }
                    if (INSTANCE.taskDataCallback != null) {
                        INSTANCE.taskDataCallback
                                .downloadProgress(downloadedCount, totalCount);
                    }
                    if (tdcb != null) {
                        tdcb.downloadProgress(downloadedCount, totalCount);
                    }
                }

                @Override
                public void onSingleFileDownload(String mediaName, String mediaFolderPath) {
                    getGridPhotoUploadFileService().execute(new Runnable() {
                        @Override
                        public void run() {
                            if (lineTowerTaskData.getUploadFileName() == null) {
                                lineTowerTaskData.setUploadFileName("");
                            } else {
                                if (lineTowerTaskData.getUploadFileName().contains(mediaName)) {
                                    Log.e(TAG_JIJIAN, "上传" + mediaName + "跳过，已上传成功");
                                    if (INSTANCE.taskDataCallback != null) {
                                        INSTANCE.taskDataCallback
                                                .uploadProgress(++uploadCount, lineTowerTaskData.getPhotoCount());
                                        if (tdcb != null) {
                                            tdcb.uploadProgress(uploadCount, lineTowerTaskData.getPhotoCount());
                                        }
                                    } else {
                                        if (tdcb != null) {
                                            tdcb.uploadProgress(++uploadCount, lineTowerTaskData.getPhotoCount());
                                        }
                                    }
                                    return;
                                }
                            }
                            Log.e(TAG_JIJIAN, "下载" + mediaName + "结束，开始压缩上传");
                            String compressFilePath = mediaFolderPath + "/" +
                                    mediaName.replace(".JPG", ".maicro").replace(".jpg", ".maicro");
                            if (new File(compressFilePath).exists() ||
                                    PRT.getInstance().doRz(mediaFolderPath + "/" + mediaName, compressFilePath) == null) {
                                String result = UserApiUtil.uploadTaskImage(lineTowerTaskData.getTask_id(), new File(compressFilePath), lineTowerTaskData.getPhotoInfoList().get(uploadCount));
                                if (result == null) {
                                    Log.i(TAG_JIJIAN, "上传" + mediaName + "成功");
                                    if (INSTANCE.taskDataCallback != null) {
                                        INSTANCE.taskDataCallback
                                                .uploadProgress(++uploadCount, lineTowerTaskData.getPhotoCount());
                                        if (tdcb != null) {
                                            tdcb.uploadProgress(uploadCount, lineTowerTaskData.getPhotoCount());
                                        }
                                    } else {
                                        if (tdcb != null) {
                                            tdcb.uploadProgress(++uploadCount, lineTowerTaskData.getPhotoCount());
                                        }
                                    }

                                    lineTowerTaskData
                                            .setUploadPhotoCount(lineTowerTaskData.getUploadPhotoCount() + 1);
                                    lineTowerTaskData
                                            .setUploadFileName(lineTowerTaskData.getUploadFileName() + mediaName);
                                    nextGridLineTaskFinishRecord.setLineTowerTaskDataInJsonString(GsonUtil
                                            .getJsonString(lineTowerTaskData));
                                    DbRecordUtil.insertOrReplaceTaskFinishRecord(nextGridLineTaskFinishRecord);
                                    if (lineTowerTaskData.getUploadPhotoCount() >=
                                            lineTowerTaskData.getPhotoCount() &&
                                            lineTowerTaskData.getPhotoCount() > 0) {
                                        Log.e(TAG_JIJIAN, "上传" + lineTowerTaskData.getTask_no() + "数据结束,清除记录");
                                        nextGridLineTaskFinishRecord.setLineTowerTaskDataInJsonString("");
                                        DbRecordUtil.insertOrReplaceTaskFinishRecord(nextGridLineTaskFinishRecord);
                                    } else {
                                        Log.e(TAG_JIJIAN, "上传" + lineTowerTaskData.getTask_no() + "继续");
                                    }
                                } else {
                                    Log.e(TAG_JIJIAN, "上传" + mediaName + "失败");
                                }
                            } else {
                                Log.e(TAG_JIJIAN, "上传" + mediaName + "失败，压缩失败");
                            }
                        }
                    });
                }

                @Override
                public void onSingleFileDownloadWithTaskData(String mediaName, String mediaFolderPath, TaskDataBean taskDataBean) {

                }


                @Override
                public void downloadSpeed(float size, float downloadSpeed) {
                    Log.e(TAG_JIJIAN, "下载速度" + downloadSpeed);
                }

                @Override
                public void uploadProgress(int uploadedCount, int totalCount) {
                    if (INSTANCE.taskDataCallback != null) {
                        INSTANCE.taskDataCallback
                                .uploadProgress(uploadedCount, totalCount);
                    }
                    if (tdcb != null) {
                        tdcb.uploadProgress(uploadedCount, totalCount);
                    }
                }
            });
        }
    }

    public static void setDownload(boolean b) {
        INSTANCE.isDownloadingFile.set(b);
    }

    public static boolean isDownloading() {
        return INSTANCE.isDoingDownload.get();
    }

    public static boolean isUploadingFile() {
        return INSTANCE.isUploadingFile.get();
    }

    public static boolean isDownloadingFile() {
        return INSTANCE.isDownloadingFile.get();
    }

    public void stopUploadPhoto() {
        if (uploading.compareAndSet(true, false)) {
            AiriaThreadPoolManager.shutdownThreadPoolNow(uploadFileService);
            uploadFileService = null;
        }
        AiriaThreadPoolManager.shutdownThreadPoolNow(gridPhotoUploadFileService);
        gridPhotoUploadFileService = null;
    }


//    public void startUploadPhoto(@Nullable TaskDataCallback dataCallback) {
//        if (uploading.compareAndSet(false, true)) {
//            uploadFileService = AiriaThreadPoolManager.getScheduledExecutorService(1,
//                    "upload-file");
//            uploadFileService.scheduleWithFixedDelay(new Runnable() {
//                @Override
//                public void run() {
//                    if (!PRT.getInstance().isAvailableForRz()) {
//                        Log.e(TAG, "无法处理照片1");
//                        if (dataCallback != null) {
//                            dataCallback.uploadProgress(-1, -2);
//                        }
//                        return;
//                    }
//                    TaskFinishRecord nextUnFinishTaskFinishRecord =
//                            DbRecordUtil.getNextUnFinishTaskFinishRecord(false);
//                    if (nextUnFinishTaskFinishRecord == null) {
//                        Log.d(TAG, "当前无需上传");
//                        if (isDownloadingFile.get()) {
//                            return;
//                        }
//                        if (dataCallback != null) {
//                            dataCallback.uploadProgress(0, -1);
//                        }
//                        return;
//                    }
//                    if (isUploadingFile.compareAndSet(false, true)) {
//
//                        File file = new File(
//                                App.getInstance().getMediaFolderPath() + nextUnFinishTaskFinishRecord.getTaskNO());
//                        if (!file.exists() || !file.isDirectory() ||
//                                file.list() == null || file.list().length == 0) {
//                            nextUnFinishTaskFinishRecord.setFinished(true);
//                            Log.e(TAG, "照片文件夹" + file.getAbsolutePath() + "不存在或者内部为空，任务置为已完成");
//                            DbRecordUtil.insertOrReplaceTaskFinishRecord(nextUnFinishTaskFinishRecord);
//                            if (dataCallback != null) {
//                                dataCallback.uploadProgress(-1, -1);
//                            }
//                            isUploadingFile.set(false);
//                            return;
//                        }
//                        List<TaskDataBean> taskDataBeans = nextUnFinishTaskFinishRecord.returnTaskDataBeanList();
//                        List<TaskDataBean> needUploadTaskDataBeans = new ArrayList<>();
//                        List<Integer> photoIndexList = new ArrayList<>();
//                        for (TaskDataBean taskDataBean : taskDataBeans) {
//                            if (taskDataBean.isShot() && taskDataBean.isDownloaded() && !taskDataBean.isUploaded()) {
//                                needUploadTaskDataBeans.add(taskDataBean);
//                                photoIndexList.add(taskDataBean.getPhotoIndexInTask());
//                            }
//                        }
//                        Boolean uploadOriginal = SharedPreferencesUtil
//                                .getSpUploadOriginal(App.getInstance().getApplication());
//
////                        List<String> originalFileMediaIds = new ArrayList<>();
////                        List<String> zipFileMediaIds = new ArrayList<>();
//
//                        if (dataCallback != null) {
//                            dataCallback.uploadProgress(0, needUploadTaskDataBeans.size());
//                        }
//                        for (int i = 0; i < needUploadTaskDataBeans.size(); i++) {
//                            final TaskDataBean taskDataBean = needUploadTaskDataBeans.get(i);
//                            File mediaFile = new File(needUploadTaskDataBeans.get(i).getFolderPath()
//                                    + needUploadTaskDataBeans.get(i).getMediaName());
//                            String cloudImgId = null;
//                            if (uploadOriginal == null || !uploadOriginal) {
//                                if (!PRT.getInstance().doRz(mediaFile.getAbsolutePath(),
//                                        mediaFile.getAbsolutePath().replace(".JPG", ".airia"))) {
//                                    Log.e(TAG, "无法处理照片2");
//                                    isUploadingFile.set(false);
//                                    return;
//                                }
//
//                                File zipFile = new File(mediaFile.getAbsolutePath()
//                                        .replace(".JPG", ".airia"));
//                                cloudImgId = ImageApiUtil.uploadMediaFile(zipFile);
//                            } else {
//                                cloudImgId = ImageApiUtil.uploadMediaFile(mediaFile);
//                            }
//                            if (!TextUtils.isEmpty(cloudImgId) && UserApiUtil.
//                                    reportTaskData(nextUnFinishTaskFinishRecord.getTaskNO(),
//                                            taskDataBean.getTowerId(),
//                                            mediaFile.getName(),
//                                            cloudImgId, AiriaDroneStatus.getDroneStatus().sn, null)) {
//                                Log.i(TAG, "上传" + mediaFile.getName() + "数据成功");
//                                taskDataBean.setUploaded(true);
//                                if (INSTANCE.taskDataCallback != null) {
//                                    INSTANCE.taskDataCallback
//                                            .uploadProgress(i + 1, needUploadTaskDataBeans.size());
//                                }
//                                if (dataCallback != null) {
//                                    dataCallback.uploadProgress(i + 1, needUploadTaskDataBeans.size());
//                                }
//                            } else {
//                                i--;
//                            }
//                            try {
//                                Thread.sleep(3000);
//                            } catch (InterruptedException e) {
//                                Thread.currentThread().interrupt();
//                                Log.w(TAG, "上传数据被中断");
//                                AiriaThreadPoolManager.execute(new Runnable() {
//                                    @Override
//                                    public void run() {
//                                        Log.d(TAG, "更新已上传数据记录");
//                                        nextUnFinishTaskFinishRecord.updateTotalTaskDataList(taskDataBeans);
//                                        DbRecordUtil.insertOrReplaceTaskFinishRecord(nextUnFinishTaskFinishRecord);
//                                    }
//                                });
//                                isUploadingFile.set(false);
//                                return;
//                            }
//                        }
//
//                        nextUnFinishTaskFinishRecord.updateTotalTaskDataList(taskDataBeans);
//                        DbRecordUtil.insertOrReplaceTaskFinishRecord(nextUnFinishTaskFinishRecord);
//                        isUploadingFile.set(false);
//                    }
//                }
//            }, 3, 8, TimeUnit.SECONDS);
//        }
//    }
}
