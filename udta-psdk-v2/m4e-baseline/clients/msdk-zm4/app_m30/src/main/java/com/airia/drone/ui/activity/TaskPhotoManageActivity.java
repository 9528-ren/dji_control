package com.airia.drone.ui.activity;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.airia.drone.R;
import com.airia.drone.application.App;
import com.airia.drone.callback.TaskDataCallback;
import com.airia.drone.core.AiriaCamera;
import com.airia.drone.core.AiriaMediaManager;
import com.airia.drone.ui.adapter.PhotoListAdapter;
import com.airia.drone.ui.dialog.LoadingDialog;
import com.airia.drone.ui.dialog.PhotoDownloadDialog;
import com.airia.photo.PRT;
import com.fczw.aipatrol.data.ImageFolderData;
import com.fczw.aipatrol.data.LineTowerPhotoInfo;
import com.fczw.aipatrol.data.TaskDataBean;
import com.fczw.aipatrol.data.UploadDataPack;
import com.fczw.aipatrol.db.DbRecordUtil;
import com.fczw.aipatrol.db.TaskFinishRecord;
import com.fczw.aipatrol.http.UserApiUtil;
import com.fczw.aipatrol.util.AiriaThreadPoolManager;
import com.fczw.aipatrol.util.DateOrTimeFormatUtil;
import com.fczw.aipatrol.util.FileUtil;
import com.fczw.aipatrol.util.GsonUtil;
import com.fczw.aipatrol.util.ToastUtils;
import com.google.gson.reflect.TypeToken;
import com.tencent.mars.xlog.Log;

import java.io.File;
import java.io.FileFilter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Stream;

import dji.sdk.keyvalue.value.camera.DateTime;

public class TaskPhotoManageActivity extends BaseActivity {

    private LoadingDialog loadingDialog;
    private AtomicBoolean isUpdatingFile = new AtomicBoolean(false);
    private TextView tv_task_photo_manage_back;
    private boolean initCompress = false;
    private int compressFailCount = 0;

    private String insertSDCardRootPath = "";  //外置 SD 卡路径根目录
    private File mDCIMFile;
    private AlertDialog alert;
    private boolean isReadFromSDCard = false;

    private Button btn_select;
    private RecyclerView rcv_photo_list;
    private PhotoListAdapter photoListAdapter;
    private PhotoDownloadDialog photoDownloadDialog;

    private ExecutorService executorService;
    private ExecutorService photoUploadFileService = Executors.newSingleThreadExecutor();

    private boolean isDownloadingFile = false;
    private AtomicBoolean isDownloading = new AtomicBoolean(false);

    private int uploadCount = 0, uploadTotalCount = 0, fileUploadTryCount = 0;
    List<TaskDataBean> taskDataBeanListWhichNeedDownload = new ArrayList<>();
    List<TaskDataBean> taskDataBeanListWhichNeedUploaded = new ArrayList<>();
    List<TaskFinishRecord> allTaskFinishRecordList = DbRecordUtil.getAllTaskFinishRecord();
    List<TaskFinishRecord> needRefreshTaskFinishRecordList = new ArrayList<>();
    BlockingQueue<UploadDataPack> uploadDataPacks = new LinkedBlockingQueue<>();

    TaskDataCallback taskDataCallback = new TaskDataCallback() {
        @Override
        public void downloadProgress(final int downloadedCount, int totalCount) {
            Log.i(TAG, "TaskDataCallback downloadProgress " + downloadedCount + " " + totalCount);
            TaskPhotoManageActivity.this.runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (photoDownloadDialog != null) {
                        photoDownloadDialog.updateDownloadProgress(downloadedCount, totalCount);
                    }
                }
            });
        }

        @Override
        public void downloadSpeed(float size, float downloadSpeed) {
            TaskPhotoManageActivity.this.runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (photoDownloadDialog != null) {
                        photoDownloadDialog.updateDownloadSpeed(size, downloadSpeed);
                    }
                }
            });
        }

        @Override
        public void uploadProgress(int uploadedCount, int totalCount) {
            Log.i(TAG, "TaskDataCallback uploadProgress " + uploadedCount + " " + totalCount);

            TaskPhotoManageActivity.this.runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (photoDownloadDialog != null) {
                        photoDownloadDialog.updateUploadProgress(uploadedCount, totalCount);
                    }
                }
            });
        }

        @Override
        public void onSingleFileDownload(String mediaName, String mediaFolderPath) {

        }

        @Override
        public void onSingleFileDownloadWithTaskData(String mediaName, String mediaFolderPath, @NonNull TaskDataBean taskDataBean) {
            Log.e(TAG, "下载" + mediaName + "结束，开始压缩上传");
            fileUploadTryCount++;
            uploadDataPacks.offer(new UploadDataPack(mediaName, mediaFolderPath, taskDataBean));
            if (photoDownloadDialog != null) {
                photoDownloadDialog.addPhotoPath(mediaFolderPath);
            }
        }
    };

    private AtomicBoolean isUploading = new AtomicBoolean(false);

    private void startUpload() {
        if (isUploading.compareAndSet(false, true)) {
            try {
                photoUploadFileService.execute(new Runnable() {
                    @Override
                    public void run() {
                        PRT.initLib();
                        initCompress = PRT.getInstance().initCompress(FileUtil.copyAssertLic(getApplicationContext()), 4) == 0;
                        compressFailCount = 0;
                        if (!initCompress) {
                            isUploading.set(false);
                            ToastUtils.setResultToToast("照片无法上传，图像压缩无法使用");
                            return;
                        }
                        boolean showUploadFail = false;

                        while (isUploading.get() && !isFinishing() && !isDestroyed()) {
                            UploadDataPack tmp = uploadDataPacks.peek();
                            if (tmp == null) {
                                try {
                                    Thread.sleep(1000);
                                } catch (InterruptedException e) {
                                    break;
                                }
                                continue;
                            }
                            try {
                                if (tmp.taskDataBean.isUploaded() || TextUtils.isEmpty(tmp.taskDataBean.getMediaBucket())) {
                                    Log.e(TAG, tmp.mediaName + "无需上传");
                                    uploadDataPacks.poll();
                                    taskDataCallback.uploadProgress(++uploadCount, uploadTotalCount);
                                    continue;
                                } else {
                                    String compressFilePath = tmp.mediaFolderPath + (tmp.mediaFolderPath.endsWith("/") ? "" : "/") +
                                            tmp.mediaName.replace(".JPG", ".maicro").replace(".jpg", ".maicro");
                                    Log.e(TAG, "开始上传前压缩 " + compressFilePath);
                                    File compressFile = new File(compressFilePath);
                                    String originalFilePath = tmp.mediaFolderPath + (tmp.mediaFolderPath.endsWith("/") ? "" : "/") + tmp.mediaName;
                                    if (tmp.taskDataBean.isDownloaded() && !new File(originalFilePath).exists()) {
                                        if (!showUploadFail) {
                                            showUploadFail = true;
                                            runOnUiThread(new Runnable() {
                                                @Override
                                                public void run() {
                                                    if (photoDownloadDialog != null && photoDownloadDialog.isShowing()) {
                                                        photoDownloadDialog.updateUploadProgress(-3, -3);
                                                    }
                                                }
                                            });
                                        }
                                        tmp.taskDataBean.setDownloaded(false);
                                        uploadDataPacks.poll();
                                        continue;
                                    }
                                    //非红外照片才压缩
                                    if (!tmp.mediaName.contains(App.APPEND_STR + "T")) {
//                                    compressFile.deleteOnExit();
                                        boolean compressResult = compressFile.exists() || PRT.getInstance().doRz(originalFilePath, compressFilePath) == null;
                                        if (!compressResult) {
                                            Log.e(TAG, "压缩失败 " + (++compressFailCount));
                                            if (compressFailCount > 2) {
                                                TaskPhotoManageActivity.this.runOnUiThread(new Runnable() {
                                                    @Override
                                                    public void run() {
                                                        if (photoDownloadDialog != null && photoDownloadDialog.isShowing()) {
                                                            photoDownloadDialog.updateUploadProgress(-2, -2);
                                                        }
                                                    }
                                                });
                                                break;
                                            }
                                            try {
                                                Thread.sleep(1000);
                                            } catch (InterruptedException e) {
                                                break;
                                            }
                                            uploadDataPacks.poll();
                                            continue;
                                        }
                                        Log.i(TAG, "压缩成功 " + DateOrTimeFormatUtil.getTimeNameTmp(compressFile.lastModified())
                                                + "，" + compressFile.length());
                                    } else {
                                        compressFile = new File(originalFilePath);
                                    }
                                    if (compressFile.exists()) {
                                        String result = UserApiUtil.uploadTaskImage(tmp.taskDataBean.getTaskId(), new File(compressFilePath), null);
                                        if (result == null) {
                                            Log.i(TAG, "上传" + tmp.mediaName + "成功");
                                            taskDataCallback.uploadProgress(++uploadCount, uploadTotalCount);
                                            tmp.taskDataBean.setUploaded(true);
                                            uploadDataPacks.poll();
                                        } else {
                                            Log.i(TAG, "上传" + tmp.mediaName + "失败");
                                        }
                                    } else {
                                        Log.e(TAG, "开始上传前压缩文件不存在 ");
                                    }
                                }
                            } catch (Exception e) {
                                Log.printErrStackTrace("media", e, "上传出错");
                            }
                        }

                        updateRecordInDB();
                        if (showUploadFail) {
                            runOnUiThread(new Runnable() {
                                @Override
                                public void run() {
                                    if (photoDownloadDialog != null && photoDownloadDialog.isShowing()) {
                                        photoDownloadDialog.updateUploadProgress(-4, -4);
                                    }
                                }
                            });
                        }
                        isUploading.set(false);
                        releasePRT();
                    }
                });
            } catch (Exception e) {
                Log.printErrStackTrace("media", e, "上传线程出错");
                isUploading.set(false);
                releasePRT();
            }
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_task_photo_manage);
        tv_task_photo_manage_back = findViewById(R.id.tv_task_photo_manage_back);
        tv_task_photo_manage_back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onBackPressed();
            }
        });

        startUpload();

        insertSDCardRootPath = FileUtil.getStoragePath(this, true);  //获取 可以插拔的 sd 卡  路径
        if (insertSDCardRootPath != null && !insertSDCardRootPath.equals("/storage/emulated/0")) {
            File file = new File(insertSDCardRootPath);

            Log.i(TAG, " 插入的SD卡访问路径： " + insertSDCardRootPath + ",canRead=" + file.canRead() + ",canWrite=" + file.canWrite());
            File[] files = file.listFiles();
            if (files != null) {
                for (int i = 0; i < files.length; i++) {
                    Log.i(TAG, "插入的SD卡下子文件详情： 序号" + i + " ,name=" + files[i].getName() +
                            ",type=" + (files[i].isDirectory() ? "文件夹" + Arrays.toString(files[i].list()) : "文件"));
                    if (files[i].getName().contains("DCIM")) {
                        mDCIMFile = files[i];
                    }
                }
            }
        }

        btn_select = findViewById(R.id.btn_task_photo_manage_select);
        btn_select.setOnClickListener(v -> {
            if (isDownloading.compareAndSet(false, true)) {
                AiriaThreadPoolManager.execute(new Runnable() {
                    @Override
                    public void run() {
                        if (photoListAdapter != null && !photoListAdapter.isNoneSelect()) {
                            List<ImageFolderData> imageFolderDataList = photoListAdapter.getSelectedImageFolderDataList();
                            int count = 0;
                            for (ImageFolderData imageFolderData : imageFolderDataList) {
                                count += imageFolderData.getChooseCount();
                            }
                            final int totalCount = count;
                            allTaskFinishRecordList = DbRecordUtil.getAllTaskFinishRecord();
                            runOnUiThread(new Runnable() {
                                @Override
                                public void run() {
                                    if (photoDownloadDialog != null && photoDownloadDialog.isShowing()) {
                                        photoDownloadDialog.dismiss();
                                    }
                                    photoDownloadDialog = new PhotoDownloadDialog(TaskPhotoManageActivity.this,
                                            -1, true);
                                    photoDownloadDialog.updateDownloadMax(totalCount);
                                    photoDownloadDialog.setCanceledOnTouchOutside(false);
                                    photoDownloadDialog.show();
                                    photoDownloadDialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
                                        @Override
                                        public void onDismiss(DialogInterface dialog) {
                                            AiriaThreadPoolManager.shutdownThreadPoolNow(executorService);
                                            AiriaThreadPoolManager.execute(new Runnable() {
                                                @Override
                                                public void run() {
                                                    try {
                                                        Thread.sleep(3000);
                                                    } catch (InterruptedException e) {
                                                        e.printStackTrace();
                                                    }
                                                    AiriaCamera.resetFromDownload();
                                                    isDownloading.set(false);
                                                }
                                            });
                                        }
                                    });
                                    taskDataBeanListWhichNeedDownload = new ArrayList<>();
                                    taskDataBeanListWhichNeedUploaded = new ArrayList<>();
                                    needRefreshTaskFinishRecordList = new ArrayList<>();
                                    if (!imageFolderDataList.isEmpty()) {
                                        for (ImageFolderData imageFolderData : imageFolderDataList) {
                                            String folderName = imageFolderData.folderName;
                                            List<File> folderFiles = imageFolderData.getSelectedFiles();
                                            TaskFinishRecord taskFinishRecord = DbRecordUtil.queryTaskFinishRecord(folderName);
                                            if (taskFinishRecord != null) {
                                                List<TaskDataBean> taskDataBeans = taskFinishRecord.returnTaskDataBeanList();
                                                for (TaskDataBean taskDataBean : taskDataBeans) {
                                                    if (photoDownloadDialog != null) {
                                                        photoDownloadDialog.addPhotoPath(taskDataBean.getFolderPath());
                                                    }
                                                }
                                                for (File folderFile : folderFiles) {
                                                    String fileName = folderFile.getName().replace(".jpg", "");
                                                    String photoIndexString = fileName.substring(fileName.lastIndexOf(App.APPEND_STR) + App.APPEND_STR.length());
                                                    try {
                                                        int index = Integer.parseInt(photoIndexString);
                                                        if (0 <= index && index < taskDataBeans.size() && !taskDataBeanListWhichNeedDownload.contains(taskDataBeans.get(index)) &&
                                                                taskDataBeans.get(index).isShot() && !taskDataBeans.get(index).isDownloaded()) {
                                                            Log.i(TAG, "1 add download taskDataBean " + GsonUtil.getJsonString(taskDataBeans.get(index)));
                                                            taskDataBeanListWhichNeedDownload.add(taskDataBeans.get(index));
                                                        }

                                                    } catch (NumberFormatException e) {
                                                        e.printStackTrace();
                                                    }
                                                }
                                                needRefreshTaskFinishRecordList.add(taskFinishRecord);
                                            } else {
                                                for (int i = 0; i < allTaskFinishRecordList.size(); i++) {
                                                    if (allTaskFinishRecordList.get(i).havePreviewFolder(folderName)) {
                                                        List<TaskDataBean> taskDataBeans = allTaskFinishRecordList.get(i).returnTaskDataBeanList();
                                                        for (TaskDataBean taskDataBean : taskDataBeans) {
                                                            if (photoDownloadDialog != null) {
                                                                photoDownloadDialog.addPhotoPath(taskDataBean.getFolderPath());
                                                            }
                                                        }
                                                        for (File folderFile : folderFiles) {
                                                            String fileName = folderFile.getName().replace(".jpg", "");
                                                            String photoIndexString = fileName.substring(fileName.lastIndexOf(App.APPEND_STR) + App.APPEND_STR.length());
                                                            try {
                                                                int index = Integer.parseInt(photoIndexString);
                                                                if (0 <= index && index < taskDataBeans.size()) {
                                                                    if (!taskDataBeanListWhichNeedDownload.contains(taskDataBeans.get(index)) &&
                                                                            taskDataBeans.get(index).isShot()) {
                                                                        if (TextUtils.isEmpty(taskDataBeans.get(index).getTaskNO())) {
                                                                            taskDataBeans.get(index).setTaskNO(allTaskFinishRecordList.get(i).getTaskNO());
                                                                        }
                                                                        if (taskDataBeans.get(index).getTaskId() == 0) {
                                                                            taskDataBeans.get(index).setTaskId(allTaskFinishRecordList.get(i).getTaskId());
                                                                        }
                                                                        if (!taskDataBeans.get(index).isDownloaded()) {
                                                                            Log.i(TAG, "2 add download taskDataBean " + GsonUtil.getJsonString(taskDataBeans.get(index)));
                                                                            taskDataBeanListWhichNeedDownload.add(taskDataBeans.get(index));
                                                                        }
                                                                        if (!taskDataBeans.get(index).isUploaded()) {
                                                                            Log.i(TAG, "2 add upload taskDataBean " + GsonUtil.getJsonString(taskDataBeans.get(index)));
                                                                            taskDataBeanListWhichNeedUploaded.add(taskDataBeans.get(index));
                                                                            if (taskDataBeans.get(index).isDownloaded()) {
                                                                                taskDataCallback.onSingleFileDownloadWithTaskData(taskDataBeans.get(index).getMediaName(),
                                                                                        taskDataBeans.get(index).getFolderPath(),
                                                                                        taskDataBeans.get(index));
                                                                            }
                                                                        }
                                                                    }
                                                                }
                                                            } catch (NumberFormatException e) {
                                                                e.printStackTrace();
                                                            }
                                                        }
                                                        needRefreshTaskFinishRecordList.add(allTaskFinishRecordList.get(i));
                                                        break;
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    if (taskDataBeanListWhichNeedDownload.isEmpty()) {
//                                runOnUiThread(new Runnable() {
//                                    @Override
//                                    public void run() {
                                        photoDownloadDialog.updateDownloadProgress(-3, -3);
//                                    }
//                                });
                                        isDownloading.set(false);
                                        if (!taskDataBeanListWhichNeedUploaded.isEmpty()) {
                                            uploadTotalCount = taskDataBeanListWhichNeedUploaded.size();
                                            if (taskDataBeanListWhichNeedUploaded.get(0).getRepeatedTimes() > 0) {
                                                uploadTotalCount += uploadTotalCount * taskDataBeanListWhichNeedUploaded.get(0).getRepeatedTimes();
                                            }
                                            uploadCount = 0;
                                            fileUploadTryCount = 0;

//                                    runOnUiThread(new Runnable() {
//                                        @Override
//                                        public void run() {
                                            photoDownloadDialog.updateUploadMax(uploadTotalCount);
//                                        }
//                                    });
                                        } else {
//                                    runOnUiThread(new Runnable() {
//                                        @Override
//                                        public void run() {
                                            photoDownloadDialog.updateUploadProgress(0, -1);
//                                        }
//                                    });
                                        }
                                    } else {
//                                runOnUiThread(new Runnable() {
//                                    @Override
//                                    public void run() {
                                        photoDownloadDialog.updateDownloadMax(taskDataBeanListWhichNeedDownload.size() *
                                                (1 + taskDataBeanListWhichNeedDownload.get(0).getRepeatedTimes() + (taskDataBeanListWhichNeedDownload.get(0).getNeedThermal() ? 1 : 0)));
                                        if (!taskDataBeanListWhichNeedUploaded.isEmpty()) {
                                            photoDownloadDialog.updateUploadMax(taskDataBeanListWhichNeedUploaded.size() * (1 + taskDataBeanListWhichNeedUploaded.get(0).getRepeatedTimes() +
                                                    (taskDataBeanListWhichNeedUploaded.get(0).getNeedThermal() ? 1 : 0)));
                                        }
//                                    }
//                                });
                                        if (mDCIMFile != null) {
                                            alert = new AlertDialog.Builder(TaskPhotoManageActivity.this)
                                                    .setTitle("请选择")
                                                    .setCancelable(false)
                                                    .setSingleChoiceItems(new String[]{"SD卡读取", "媒体文件下载"},
                                                            -1, (dialog, which) -> {
                                                                alert.dismiss();
                                                                if (which == 0) {
                                                                    isReadFromSDCard = true;
                                                                } else if (which == 1) {
                                                                    isReadFromSDCard = false;
                                                                }
                                                                AiriaThreadPoolManager.execute(new Runnable() {
                                                                    @Override
                                                                    public void run() {
                                                                        downloadFromAircraft(isReadFromSDCard);
                                                                    }
                                                                });
                                                            }).show();
                                        } else {
                                            AiriaThreadPoolManager.execute(new Runnable() {
                                                @Override
                                                public void run() {
                                                    downloadFromAircraft(false);
                                                }
                                            });
                                        }
//                                        executorService = AiriaThreadPoolManager
//                                                .getExecutorService(1, "download-selected-photo");
//                                        executorService.execute(new Runnable() {
//                                            @Override
//                                            public void run() {
//                                                isDownloadingFile = AiriaMediaManager.isDownloadingFile();
//                                                AiriaMediaManager.getInstance().pauseDownloadPhoto();
//                                                AiriaThreadPoolManager.shutdownThreadPoolNow(executorService);
//                                                uploadTotalCount = taskDataBeanListWhichNeedUploaded.size();
//                                                uploadCount = 0;
//                                                AiriaCamera.download(taskDataBeanListWhichNeedDownload, taskDataCallback);
//                                                updateRecordInDB();
//                                                isDownloading.set(false);
//                                            }
//                                        });
                                    }
                                }
                            });
                        }
                    }
                });
            } else {

            }
        });


        rcv_photo_list = findViewById(R.id.rcv_task_photo_photo_list);
        rcv_photo_list.setLayoutManager(
                new LinearLayoutManager(this, RecyclerView.VERTICAL, false));
        photoListAdapter = new PhotoListAdapter(null, this);
        rcv_photo_list.setAdapter(photoListAdapter);

        photoListAdapter.setOnItemSelectedListener(new PhotoListAdapter.onItemSelectedListener() {
            @Override
            public void selectChange(boolean b) {
                if (b) {
                    btn_select.setEnabled(false);
                    btn_select.setSelected(false);
                    btn_select.setText("选择");
                } else {
                    btn_select.setEnabled(true);
                    btn_select.setSelected(true);
                    btn_select.setText("完成");
                }
            }
        });
    }

    private void downloadFromAircraft(boolean isReadFromSDCard) {
        isDownloadingFile = AiriaMediaManager.isDownloadingFile();
        AiriaMediaManager.getInstance().pauseDownloadPhoto();
        AiriaThreadPoolManager.shutdownThreadPoolNow(executorService);
        executorService = AiriaThreadPoolManager
                .getExecutorService(1, "download-selected-photo");
        executorService.execute(new Runnable() {
            @Override
            public void run() {
                uploadTotalCount = 0;
                uploadCount = 0;
                if (isReadFromSDCard) {
                    handleDownloadFileFromSDCard(taskDataBeanListWhichNeedDownload, taskDataCallback);
                } else {
                    AiriaCamera.download(taskDataBeanListWhichNeedDownload, taskDataCallback);
                    updateRecordInDB();
                }
                isDownloading.set(false);
            }
        });
    }

    private class PhotoInfo {
        public long fileSize;
        public String dirNo;
        public String fileNo;
    }

    private void handleDownloadFileFromSDCard
            (List<TaskDataBean> taskDataBeanListWhichNeedDownload, TaskDataCallback taskDataCallback) {
        long tmpearliestTime = 0L;
        long tmplatestTime = 0L;
        List<PhotoInfo> photoInfoList = new ArrayList<>();
        for (TaskDataBean taskDataBean : taskDataBeanListWhichNeedDownload) {
            PhotoInfo photoInfo = new PhotoInfo();
            photoInfo.fileSize = taskDataBean.getFileSize();
            photoInfo.dirNo = String.format(Locale.CHINESE, "_%03d", taskDataBean.getDirNo());
            photoInfo.fileNo = String.format(Locale.CHINESE, "_%04d", taskDataBean.getFileNo());
            Log.d(TAG, "dirNo:" + photoInfo.dirNo + " fileNo:" + photoInfo.fileNo);
            photoInfoList.add(photoInfo);
            DateTime createTime = DateTime.fromJson(taskDataBean.getCreateTime());
            Calendar calendar = Calendar.getInstance();
            calendar.set(createTime.getYear(), createTime.getMonth() - 1, createTime.getDay(), 0, 0, 0);
            long taskDataBeanTime = calendar.getTimeInMillis();
            if (taskDataBeanTime < tmpearliestTime || tmpearliestTime == 0) {
                tmpearliestTime = taskDataBeanTime;
            }
            if (taskDataBeanTime > tmplatestTime || tmplatestTime == 0) {
                tmplatestTime = taskDataBeanTime;
            }
        }

        final long earliestTime = tmpearliestTime - 24 * 60 * 60 * 1000;
        final long latestTime = tmplatestTime + 24 * 60 * 60 * 1000;
        Log.i(TAG, "照片对应的任务时间段:" + DateOrTimeFormatUtil.getDateAndSecondTmp(earliestTime) + "至" + DateOrTimeFormatUtil.getDateAndSecondTmp(latestTime));
        List<File> tmp1Files = new ArrayList<>();
        if (mDCIMFile != null) {
            long startTime2 = 0;
            Log.i(TAG, "开始扫描DCIM");
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                try (Stream<Path> paths = Files.walk(Paths.get(mDCIMFile.getAbsolutePath()))) {
                    paths.filter(new Predicate<Path>() {
                                @Override
                                public boolean test(Path path) {
                                    long tmp = path.toFile().lastModified();
                                    if (path.toString().contains(".JPG") && earliestTime <= tmp && tmp <= latestTime) {
                                        long fileSize = path.toFile().length();
                                        for (PhotoInfo photoInfo : photoInfoList) {
                                            if (path.toString().contains(photoInfo.dirNo)
                                                    && path.toString().contains(photoInfo.fileNo)
                                                    && (fileSize == photoInfo.fileSize || path.toString().contains("_T"))) {
                                                return true;
                                            }
                                        }
                                    }
                                    return false;
                                }
                            }).sorted(new Comparator<Path>() {
                                @Override
                                public int compare(Path o1, Path o2) {
                                    long l1 = o1.toFile().lastModified();
                                    long l2 = o2.toFile().lastModified();
                                    if (l1 < l2) {
                                        return -1;
                                    } else if (l1 == l2) {
                                        return 0;
                                    } else {
                                        return 1;
                                    }
                                }
                            })
                            .forEach(path -> {
                                tmp1Files.add(path.toFile());
                                System.out.println(path);
                            });
                } catch (IOException e) {
                    e.printStackTrace();
                }
            } else {
                addMatchedFiles(mDCIMFile, earliestTime, latestTime, tmp1Files);
            }
            Log.i(TAG, "结束扫描DCIM文件1共有" + tmp1Files.size() + "耗时" + (System.currentTimeMillis() - startTime2));

            for (int h = 0; h < tmp1Files.size(); h++) {
                Log.i(TAG, "扫描到第" + h + "张DCIM" + "大小" + tmp1Files.get(h).length() + "时间:" + tmp1Files.get(h).lastModified()
                        + ",格式化：" + DateOrTimeFormatUtil.getDateAndSecondTmp(tmp1Files.get(h).lastModified()));
            }
        }

        AtomicInteger photoCount = new AtomicInteger(0);
        int totalSize = taskDataBeanListWhichNeedDownload.size();
        for (TaskDataBean taskDataBean : taskDataBeanListWhichNeedDownload) {
            tmp1Files.stream().filter(new Predicate<File>() {
                @Override
                public boolean test(File file) {
                    //同一次拍照生成的红外、可见光的fileNo和dirNo是相同的，只是我们默认只记录可见光
                    return (file.length() == taskDataBean.getFileSize() || file.getName().contains("_T"))
                            && file.getAbsolutePath().contains(String.format(Locale.CHINESE, "_%03d/DJI", taskDataBean.getDirNo()))
                            && file.getAbsolutePath().contains(String.format(Locale.CHINESE, "_%04d_", taskDataBean.getFileNo()));
                }
            }).forEach(new Consumer<File>() {
                @Override
                public void accept(File file) {
                    //大疆V5飞机在SD卡生成的照片命名格式有两种：
                    // 手动拍:     DJI_20221027143651_0005_T.JPG
                    // 航点任务拍照:DJI_20221220144702_0001_T_地线-直通塔.JPG
                    Log.i(TAG, "筛选了照片: " + file.getName() + "，创建时间: " + DateOrTimeFormatUtil.getDateAndSecondTmp(file.lastModified()));
                    FileUtil.createDir(taskDataBean.getFolderPath());
                    String taskDataBeanName = taskDataBean.getMediaName().replace(".JPG", "") + file.getName().substring(3, 25) + ".JPG";
                    FileUtil.copyFile(file.getAbsolutePath(),
                            taskDataBean.getFolderPath() + taskDataBeanName);
                    taskDataBean.setDownloaded(true);
                    if (taskDataBeanName.contains("_T")) {
                        if (taskDataBean.getNeedThermal() || taskDataBean.getOnlyThermal()) {
                            taskDataCallback.onSingleFileDownloadWithTaskData(taskDataBeanName, taskDataBean.getFolderPath(), taskDataBean.getSimpleCopy("2"));
                        }
                    } else {
                        taskDataCallback.onSingleFileDownloadWithTaskData(taskDataBeanName, taskDataBean.getFolderPath(), taskDataBean);
                    }
                    if (taskDataCallback != null) {
                        Log.i(TAG, taskDataBean.getMediaName() + "处理完成，从" + file.getName() + "复制完成，进度" + (photoCount.addAndGet(1)) + "/" + totalSize);
                        taskDataCallback.downloadProgress(photoCount.get(), totalSize);
                    }
                }
            });
        }
        updateRecordInDB();
    }

    private void addMatchedFiles(File file, long t1, long t2, List<File> tmp2Files) {
        File[] childFiles = file.listFiles();
        if (childFiles != null) {
            for (File childFile : childFiles) {
                if (childFile.getName().contains(".JPG") && t1 <= childFile.lastModified() &&
                        childFile.lastModified() <= t2) {
                    tmp2Files.add(childFile);
                } else if (childFile.isDirectory() && childFile.list() != null) {
                    Arrays.stream(childFile.listFiles(new FileFilter() {
                        @Override
                        public boolean accept(File pathname) {
                            return pathname.isDirectory();
                        }
                    })).forEach(file1 -> {
                        addMatchedFiles(file1, t1, t2, tmp2Files);
                    });
                    Arrays.stream(childFile.listFiles(new FileFilter() {
                        @Override
                        public boolean accept(File pathname1) {
                            return pathname1.isFile();
                        }
                    })).filter(new Predicate<File>() {
                        @Override
                        public boolean test(File file2) {
                            return file2.getName().contains(".JPG") && t1 <= file2.lastModified() &&
                                    file2.lastModified() <= t2;
                        }
                    }).sorted(new Comparator<File>() {
                        @Override
                        public int compare(File o1, File o2) {
                            long l1 = o1.lastModified();
                            long l2 = o2.lastModified();
                            if (l1 < l2) {
                                return -1;
                            } else if (l1 == l2) {
                                return 0;
                            } else {
                                return 1;
                            }
                        }
                    }).forEach(file3 -> {
                        tmp2Files.add(file3);
                    });
                }
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (isUpdatingFile.compareAndSet(false, true)) {
            AiriaThreadPoolManager.execute(new Runnable() {
                @Override
                public void run() {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (loadingDialog != null && loadingDialog.isShowing()) {
                                loadingDialog.dismiss();
                            }
                            loadingDialog = new LoadingDialog.Builder(TaskPhotoManageActivity.this)
                                    .setMessage("加载照片中...")
                                    .setCancelable(true)//返回键是否可点击
                                    .setCancelOutside(false).create();
                            loadingDialog.show();
                        }
                    });
                    List<ImageFolderData> list = FileUtil
                            .getImageFolderDataList(App.getInstance().getPreviewMediaFolderPath());
                    for (ImageFolderData folderData : list) {
                        //解析预览照片文件夹下的photoInfo.json文件获取线路与杆塔信息
                        String folderName = folderData.folderName;
                        File file = new File(App.getInstance().getPreviewMediaFolderPath() + folderName + "/photoInfo.json");
                        if (file.exists()) {
                            String photoInfo = FileUtil.readContentFromFile(file);
                            List<LineTowerPhotoInfo> lineTowerPhotoInfoList = GsonUtil.fromJson(photoInfo,
                                    new TypeToken<List<LineTowerPhotoInfo>>() {
                                    }.getType());
                            StringBuilder builder = new StringBuilder();
                            for (LineTowerPhotoInfo lineTowerPhotoInfo : lineTowerPhotoInfoList) {
                                builder.append(lineTowerPhotoInfo.getLineName()).append("-");
                                for (String towerId : lineTowerPhotoInfo.getTowerIds()) {
                                    builder.append(towerId).append(" ");
                                }
                            }
                            folderData.lineTowerName = builder.toString();
                        }
                    }
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (loadingDialog != null) {
                                loadingDialog.dismiss();
                            }
                            photoListAdapter.updateFolders(list);
                        }
                    });
                    isUpdatingFile.set(false);
                }
            });
        }
    }

    private void releasePRT() {
        if (initCompress) {
            initCompress = false;
            PRT.getInstance().releaseCompress();
        }
    }

    private void updateRecordInDB() {
        long startTIme = System.currentTimeMillis();
        try {
            for (TaskFinishRecord taskFinishRecord : needRefreshTaskFinishRecordList) {
                List<TaskDataBean> taskDataBeans = taskFinishRecord.returnTaskDataBeanList();
                for (int i = 0; i < taskDataBeanListWhichNeedDownload.size(); i++) {
                    for (TaskDataBean taskDataBean : taskDataBeans) {
                        if (taskDataBean.equals(taskDataBeanListWhichNeedDownload.get(i))) {
                            taskDataBean.setDownloaded(taskDataBeanListWhichNeedDownload.get(i).isDownloaded());
                            break;
                        }
                    }
                }
                for (int i = 0; i < taskDataBeanListWhichNeedUploaded.size(); i++) {
                    for (TaskDataBean taskDataBean : taskDataBeans) {
                        if (taskDataBean.equals(taskDataBeanListWhichNeedUploaded.get(i))) {
                            taskDataBean.setUploaded(taskDataBeanListWhichNeedUploaded.get(i).isUploaded());
                            break;
                        }
                    }
                }
                taskFinishRecord.updateTotalTaskDataList(taskDataBeans);
                boolean dbUpdateSuccess = DbRecordUtil.insertOrReplaceTaskFinishRecord(taskFinishRecord);
                // 数据库更新成功后：清除临时存储的待上传或待下载拍照点位执行记录
                if(dbUpdateSuccess) {
                    taskDataBeanListWhichNeedDownload.clear();
                    taskDataBeanListWhichNeedUploaded.clear();
                } else {
                    Log.w(TAG, "updateRecordInDB failed");
                }
            }
        } catch (Exception e) {
            Log.printErrStackTrace("media", e, "更新下载上传进度到数据库出错");
        }
        Log.i(TAG, "更新数据库进度耗时" + (System.currentTimeMillis() - startTIme));
    }

    @Override
    protected void onDestroy() {
        AiriaThreadPoolManager.shutdownThreadPoolNow(executorService);
        executorService = null;
        uploadDataPacks.clear();
        AiriaThreadPoolManager.shutdownThreadPoolNow(photoUploadFileService);
        photoUploadFileService = null;
        if (loadingDialog != null && loadingDialog.isShowing()) {
            loadingDialog.dismiss();
        }
        if (photoDownloadDialog != null && photoDownloadDialog.isShowing()) {
            photoDownloadDialog.dismiss();
        }
        loadingDialog = null;
        rcv_photo_list.removeAllViews();
        releasePRT();
        super.onDestroy();
    }

}