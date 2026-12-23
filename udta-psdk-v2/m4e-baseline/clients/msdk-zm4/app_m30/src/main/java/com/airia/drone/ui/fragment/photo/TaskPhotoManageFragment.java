package com.airia.drone.ui.fragment.photo;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.os.Handler;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.airia.drone.R;
import com.airia.drone.application.App;
import com.airia.drone.callback.TaskDataCallback;
import com.airia.drone.core.AiriaCamera;
import com.airia.drone.core.AiriaDroneController;
import com.airia.drone.core.AiriaMediaManager;
import com.airia.drone.databinding.FragmentTaskPhotoManageBinding;
import com.airia.drone.ui.adapter.SpinnerAdapter;
import com.airia.drone.ui.adapter.TaskPhotoTitleAdapter;
import com.airia.drone.ui.dialog.CustomOperationDialog;
import com.airia.drone.ui.dialog.LoadingDialog;
import com.airia.drone.ui.dialog.TaskPhotoProgressDialog;
import com.airia.drone.ui.fragment.BaseFragment;
import com.airia.photo.PRT;
import com.fczw.aipatrol.data.ImageFolderData;
import com.fczw.aipatrol.data.LineTowerPhotoInfo;
import com.fczw.aipatrol.data.PhotoFolderTaskInfo;
import com.fczw.aipatrol.data.TaskDataBean;
import com.fczw.aipatrol.data.status.SceneMode;
import com.fczw.aipatrol.data.status.TaskMode;
import com.fczw.aipatrol.db.DbRecordUtil;
import com.fczw.aipatrol.db.TaskFinishRecord;
import com.fczw.aipatrol.http.UserApiUtil;
import com.fczw.aipatrol.util.AiriaThreadPoolManager;
import com.fczw.aipatrol.util.DateOrTimeFormatUtil;
import com.fczw.aipatrol.util.FileUtil;
import com.fczw.aipatrol.util.GsonUtil;
import com.fczw.aipatrol.util.LineRuleUtils;
import com.fczw.aipatrol.util.NetworkUtil;
import com.fczw.aipatrol.util.ToastUtils;
import com.google.gson.reflect.TypeToken;
import com.tencent.mars.xlog.Log;
import dji.sdk.keyvalue.value.camera.DateTime;
import dji.v5.utils.common.JsonUtil;
import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

import java.io.File;
import java.io.FileFilter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Stream;

public class TaskPhotoManageFragment extends BaseFragment {

    private static final String TAG = "Patrol@TaskPhoto@ManageFragment";
    private FragmentTaskPhotoManageBinding binding;
    private TaskPhotoTitleAdapter photoListAdapter;
    private AtomicBoolean isUpdatingFile = new AtomicBoolean(false);
    private AtomicBoolean isResetFile = new AtomicBoolean(false);
    private LoadingDialog loadingDialog;
    private SpinnerAdapter spinnerAdapter;
    private List<ImageFolderData> list;
    private AlertDialog alert;
    private CustomOperationDialog deletePhotoDialog;
    private File mDCIMFile;

    private ExecutorService downloadExecutorService;
    private ExecutorService photoUploadFileService;
    private ExecutorService photoDeleteFileService;

    private boolean initCompress = false;
    private int compressFailCount = 0;
    private AtomicBoolean isUploading = new AtomicBoolean(false);
    List<TaskFinishRecord> allTaskFinishRecordList = DbRecordUtil.getAllTaskFinishRecord();
    public static final String EVENT_MSG_TYPE_UPDATE_PHOTO = "111";
    List<TaskFinishRecord> needRefreshTaskFinishRecordList = new ArrayList<>();

    private String insertSDCardRootPath = "";  //外置 SD 卡路径根目录
    private boolean isReadFromSDCard = false;
    private TaskPhotoProgressDialog progressDialog;
    private boolean isDownloadingFile = false;
    private int uploadCount = 0, uploadTotalCount = 0;

    //当前需要下载的照片队列
    List<TaskDataBean> taskDataBeanListWhichNeedDownload = new ArrayList<>();

    //当前需要上传的照片队列
    List<TaskDataBean> taskDataBeanListWhichNeedUploaded = new ArrayList<>();
    private AtomicBoolean isDownloading = new AtomicBoolean(false);
    private ImageFolderData currentDownloadFolder;
    private CustomOperationDialog resetPhotoDialog;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EventBus.getDefault().register(this);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = FragmentTaskPhotoManageBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        initData();
    }

    private void initData() {
        initSpinner();
        initRV();
        updatePhotoData();

        binding.etSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {

            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {

            }

            @Override
            public void afterTextChanged(Editable s) {
                String filterStr = s.toString();
                if (TextUtils.isEmpty(filterStr)) {
                    photoListAdapter.updateFolders(list);
                } else {
                    filterListData(filterStr);
                }
            }
        });
        binding.resetPhotoStatus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showResetCheckDialog();
            }
        });
    }

    private void getSdcardDCIMPath() {
        insertSDCardRootPath = FileUtil.getStoragePath(getContext(), true);  //获取 可以插拔的 sd 卡  路径
        if (insertSDCardRootPath != null && !insertSDCardRootPath.equals("/storage/emulated/0")) {
            File file = new File(insertSDCardRootPath);

            Log.i(TAG, " 插入的SD卡访问路径： " + insertSDCardRootPath + ",canRead=" + file.canRead() + ",canWrite=" + file.canWrite());
            File[] files = file.listFiles();
            if (files != null) {
                for (int i = 0; i < files.length; i++) {
                    Log.i(TAG, "插入的SD卡下子文件详情： 序号" + i + " ,name=" + files[i].getName() +
                            ",type=" + (files[i].isDirectory() ? "文件夹" + Arrays.toString(files[i].list()) : "文件"));
                    if (TextUtils.equals(files[i].getName(), "DCIM") && files[i].isDirectory()) {
                        mDCIMFile = files[i];
                    }
                }
            }
        }
    }

    private void filterListData(String filterStr) {
        if (list != null) {
            List<ImageFolderData> filterList = new ArrayList<>();
            for (ImageFolderData imageFolderData : list) {
                if (!TextUtils.isEmpty(imageFolderData.getTaskName()) && imageFolderData.getTaskName().contains(filterStr)) {
                    filterList.add(imageFolderData);
                }
            }

            photoListAdapter.updateFolders(filterList);

        }
    }

    private void initSpinner() {
//        spinnerAdapter = new SpinnerAdapter(getContext(), R.layout.spinner_checked_text, getResources().getStringArray(R.array.photo_task_status_list), binding.spinnerStatus);
//        SpinnerAdapter spinner_status_adapter = spinnerAdapter;
//        spinner_status_adapter.setDropDownViewResource(R.layout.spinner_item_layout);
//        binding.spinnerStatus.setAdapter(spinner_status_adapter);

        binding.spinnerStatus.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {


            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                Log.i(TAG, "onItemSelected=" + position);
                if (position == 0) {
                    photoListAdapter.updateFolders(list);
                } else {
                    filterListData(position);
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
                Log.i(TAG, "onNothingSelected=");
            }

        });
    }

    /**
     * 根据状态来筛选任务图片，将状态值与下拉框position相对应
     * 0 -- 全部
     * 1 -- 未下载
     * 2 -- 已下载
     * 3 -- 已上传
     *
     * @param position
     */
    private void filterListData(int position) {
        if (list != null) {
            List<ImageFolderData> filterList = new ArrayList<>();
            for (ImageFolderData imageFolderData : list) {
                Log.i(TAG, "filterListData getTaskStatus:" + imageFolderData.getTaskStatus());
                if (/*!TextUtils.isEmpty(imageFolderData.getTaskName()) &&*/ imageFolderData.getTaskStatus() == position) {
                    filterList.add(imageFolderData);
                }
            }
            photoListAdapter.updateFolders(filterList);

        }
    }

    private void updatePhotoData() {
        if (isUpdatingFile.compareAndSet(false, true)) {
            AiriaThreadPoolManager.execute(new Runnable() {
                @Override
                public void run() {
                    post(() -> {
                        if (loadingDialog != null && loadingDialog.isShowing()) {
                            loadingDialog.dismiss();
                        }
                        loadingDialog = new LoadingDialog.Builder(getContext())
                                .setMessage("加载照片中...")
                                .setCancelable(true)//返回键是否可点击
                                .setCancelOutside(false).create();
                        loadingDialog.show();
                    });
                    list = FileUtil
                            .getImageFolderDataList(App.getInstance().getPreviewMediaFolderPath());
                    for (ImageFolderData folderData : list) {
                        //解析预览照片文件夹下的photoInfo.json文件获取线路与杆塔信息
                        String folderName = folderData.folderName;
                        FileUtil.printLongText(TAG, "updatePhotoData " + folderName + " folderData:" + GsonUtil.getJsonString(folderData));
                        File file = new File(App.getInstance().getPreviewMediaFolderPath() + folderName + "/photoInfo.json");
                        if (file.exists()) {
                            String photoInfo = FileUtil.readContentFromFile(file);
                            FileUtil.printLongText(TAG, "updatePhotoData " + folderName + " photoInfo:" + photoInfo);
                            try {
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
                                Log.i(TAG, "updatePhotoData  " + folderName + " lineTowerName:" + folderData.lineTowerName);
                            } catch (Exception e) {
                                Log.printErrStackTrace(TAG, e, "photoInfo.json 解析失败");
                            }
                        } else {
                            Log.i(TAG, "updatePhotoData:" + folderName + " 目录下无照片数据");
                        }

                        //更新taskName,任务状态
                        File taskInfofile = new File(App.getInstance().getPreviewMediaFolderPath() + folderName + "/taskInfo.json");
                        if (taskInfofile.exists()) {
                            String taskInfo = FileUtil.readContentFromFile(taskInfofile);
                            Log.i(TAG, "updatePhotoData " + folderName + " taskInfo:" + taskInfo);
                            try {
                                PhotoFolderTaskInfo photoFolderTaskInfo = GsonUtil.fromJson(taskInfo, PhotoFolderTaskInfo.class);
                                if (photoFolderTaskInfo != null) {
                                    folderData.setTaskName(photoFolderTaskInfo.getTaskName());
                                    folderData.setTaskStatus(photoFolderTaskInfo.getTaskStatus());
                                    folderData.setTaskNo(photoFolderTaskInfo.getTaskNo());
                                    folderData.setTaskMode(photoFolderTaskInfo.getTaskMode());
                                }
                            } catch (Exception e) {
                                Log.printErrStackTrace(TAG, e, "PhotoFolderTaskInfo解析失败");
                            }
                        } else {
                            Log.i(TAG, "updatePhotoData:" + folderName + " 目录下无任务数据");
                        }
                    }
                    post(() -> {
                        if (loadingDialog != null) {
                            loadingDialog.dismiss();
                        }
                        //过滤无照片记录
                        if (list != null) {
                            List<ImageFolderData> filterList = new ArrayList<>();
                            for (ImageFolderData imageFolderData : list) {
                                if (imageFolderData != null && imageFolderData.getFileList().length > 0) {
                                    filterList.add(imageFolderData);
                                }
                            }
                            list.clear();
                            list.addAll(filterList);
                        }
                        photoListAdapter.updateFolders(list);
                    });
                    isUpdatingFile.set(false);
                }
            });
        }
    }

    private void showResetCheckDialog() {
        if (resetPhotoDialog == null) {
            resetPhotoDialog = new CustomOperationDialog(getContext(), (int) getResources().getDimension(R.dimen.dp_400), (int) getResources().getDimension(R.dimen.uxsdk_150_dp), "确定重置", "确定重置照片状态数据？", "确认", "取消", "", new CustomOperationDialog.onDialogButtonClickCallback() {
                @Override
                public void onPositiveClick() {
                    resetPhotoTaskData();
                }

                @Override
                public void onNeutralClick() {

                }

                @Override
                public void onNegativeClick() {

                }
            });
        }
        if (resetPhotoDialog.isShowing()) {
            resetPhotoDialog.dismiss();
        }
        resetPhotoDialog.show();
    }

    private void resetPhotoTaskData() {
        if (isResetFile.compareAndSet(false, true)) {
            AiriaThreadPoolManager.execute(new Runnable() {
                @Override
                public void run() {
                    post(() -> {
                        if (loadingDialog != null && loadingDialog.isShowing()) {
                            loadingDialog.dismiss();
                        }
                        loadingDialog = new LoadingDialog.Builder(getContext())
                                .setMessage("重置照片状态中...")
                                .setCancelable(true)//返回键是否可点击
                                .setCancelOutside(false).create();
                        loadingDialog.show();
                    });
                    DbRecordUtil.resetAllUploadRecord();
                    list = FileUtil.getImageFolderDataList(App.getInstance().getPreviewMediaFolderPath());
                    for (ImageFolderData folderData : list) {
                        //解析预览照片文件夹下的taskInfo.json文件获取任务的状态信息
                        String folderName = folderData.folderName;
                        FileUtil.printLongText(TAG, "resetPhotoTaskData " + folderName + " folderData:" + GsonUtil.getJsonString(folderData));
                        //更新taskName,任务状态
                        File taskInfoFile = new File(App.getInstance().getPreviewMediaFolderPath() + folderName + "/taskInfo.json");
                        if (taskInfoFile.exists()) {
                            String taskInfo = FileUtil.readContentFromFile(taskInfoFile);
                            Log.i(TAG, "resetPhotoTaskData " + folderName + " taskInfo:" + taskInfo);
                            try {
                                PhotoFolderTaskInfo photoFolderTaskInfo = GsonUtil.fromJson(taskInfo, PhotoFolderTaskInfo.class);
                                if (photoFolderTaskInfo != null) {
                                    photoFolderTaskInfo.setTaskStatus(1);
                                    FileUtil.writeToFileWithCreateDir(taskInfoFile.getPath(), JsonUtil.toJson(photoFolderTaskInfo));
                                    FileUtil.printLongText(TAG, "resetPhotoTaskData ,更新" + taskInfoFile.getPath() + "任务状态:" + JsonUtil.toJson(photoFolderTaskInfo));
                                }
                            } catch (Exception e) {
                                Log.printErrStackTrace(TAG, e, "PhotoFolderTaskInfo解析失败");
                            }
                        } else {
                            Log.i(TAG, "resetPhotoTaskData:" + folderName + " 目录下无任务数据");
                        }
                    }
                    ToastUtils.setResultToToast("重置数据结束，可以重新下载和上传数据了");
                    try {
                        Thread.sleep(2000);
                    } catch (InterruptedException e) {
                        e.printStackTrace();
                    }
                    updatePhotoData();
                    isResetFile.set(false);
                }
            });
        }
    }

    private void initRV() {
        binding.rcvTaskPhotoList.setLayoutManager(
                new LinearLayoutManager(getContext(), RecyclerView.VERTICAL, false));
        photoListAdapter = new TaskPhotoTitleAdapter(null, getContext());
        binding.rcvTaskPhotoList.setAdapter(photoListAdapter);

        photoListAdapter.setOnItemListener(new TaskPhotoTitleAdapter.onItemListener() {
            @Override
            public void selectChange(boolean b) {

            }

            @Override
            public void onClickMore(int position) {
                // 跳转页面
                Log.i(TAG, "position=" + position);
                TaskPhotoDetailFragment taskPhotoDetailFragment = TaskPhotoDetailFragment.newInstance(photoListAdapter.getFolders().get(position));
                getTaskParent().showCurrentFragment(taskPhotoDetailFragment);
            }

            @Override
            public void onClickDownload(int position) {
                Log.i(TAG, "onClickDownload=" + position);
                downloadPhoto(photoListAdapter.getFolders().get(position));
            }


            @Override
            public void onClickUpload(int position) {
                Log.i(TAG, "onClickUpload=" + position);
                uploadPhotoToBindTask(position);
            }

            @Override
            public void onClickDelete(int position) {
                Log.i(TAG, "onClickDelete=" + position);
                showDeleteCheckDialog(position);
            }
        });

    }

    private void showDeleteCheckDialog(int position) {
        // deletePhotoDialog复用会导致deletePhotoData(position)中的position无法更新
//        if (deletePhotoDialog == null) {
        deletePhotoDialog = new CustomOperationDialog(getContext(), (int) getResources().getDimension(R.dimen.dp_400), (int) getResources().getDimension(R.dimen.uxsdk_150_dp), "确定删除", "确定删除所选任务所包含的全部飞行照片？", "确认", "取消", "", new CustomOperationDialog.onDialogButtonClickCallback() {
            @Override
            public void onPositiveClick() {
                deletePhotoData(position);
            }

            @Override
            public void onNeutralClick() {

            }

            @Override
            public void onNegativeClick() {

            }
        });
//        }
        if (deletePhotoDialog.isShowing()) {
            deletePhotoDialog.dismiss();
        }
        deletePhotoDialog.show();
    }

    private void uploadPhotoToBindTask(int position) {
        if (!NetworkUtil.isNetworkAvailable(getContext())) {
            ToastUtils.setResultToToast("无网络");
            return;
        }
        if (isUploading.compareAndSet(false, true)) {

            showUploadDialog();
            ImageFolderData imageFolderData = photoListAdapter.getFolders().get(position);
            currentDownloadFolder = imageFolderData;
            AiriaThreadPoolManager.shutdownThreadPoolNow(photoUploadFileService);
            photoUploadFileService = AiriaThreadPoolManager.getExecutorService(1, "upload-selected-photo");
            try {
                photoUploadFileService.execute(new Runnable() {
                    @Override
                    public void run() {
                        PRT.initLib();
                        initCompress = PRT.getInstance().initCompress(FileUtil.copyAssertLic(requireContext()), 4) == 0;
                        compressFailCount = 0;
                        if (!initCompress) {
                            isUploading.set(false);
                            ToastUtils.setResultToToast("照片无法上传，图像压缩无法使用");
                            return;
                        }
                        boolean showUploadFail = false;
                        taskDataBeanListWhichNeedDownload = new ArrayList<>();
                        taskDataBeanListWhichNeedUploaded = new ArrayList<>();
                        needRefreshTaskFinishRecordList = new ArrayList<>();

                        String folderName = imageFolderData.folderName;
                        String taskName = imageFolderData.getTaskName();
                        Log.i(TAG, "uploadPhoto task name: " + taskName);
                        // 红外只上传热成像
                        boolean uploadIgnoreV = imageFolderData.getTaskMode() == TaskMode.TASK_MODE_WP_INFRA.mode;
                        List<File> folderFiles = Arrays.asList(imageFolderData.getFileList());
                        allTaskFinishRecordList = DbRecordUtil.getAllTaskFinishRecord();
                        FileUtil.printLongText(TAG, "uploadPhoto allTaskFinishRecordList:" + GsonUtil.getJsonString(allTaskFinishRecordList));
                        for (int i = 0; i < allTaskFinishRecordList.size(); i++) {
                            Log.i(TAG, "uploadPhoto taskFinishRecord getPreviewFolders:" + allTaskFinishRecordList.get(i).getPreviewFolders());
                            if (isUploading.get() && allTaskFinishRecordList.get(i).havePreviewFolder(folderName)) {
                                Log.i(TAG, "uploadPhoto taskFinishRecord havePreviewFolder:" + allTaskFinishRecordList.get(i).getPreviewFolders());
                                List<TaskDataBean> taskDataBeans = allTaskFinishRecordList.get(i).returnTaskDataBeanList();
                                for (File folderFile : folderFiles) {
                                    String fileName = folderFile.getName().replace(".jpg", "");
                                    String photoIndexString = fileName.substring(fileName.lastIndexOf(App.APPEND_STR) + App.APPEND_STR.length());
                                    Log.i(TAG, "uploadPhoto fileName:" + fileName + ";photoIndexString:" + photoIndexString);
                                    try {
                                        int index = Integer.parseInt(photoIndexString);
                                        if (0 <= index && index < taskDataBeans.size()) {
                                            Log.i(TAG, "uploadPhoto taskDataBean:" + GsonUtil.getJsonString(taskDataBeans.get(index)));
                                            if (!taskDataBeanListWhichNeedUploaded.contains(taskDataBeans.get(index)) &&
                                                    taskDataBeans.get(index).isShot() && !taskDataBeans.get(index).isUploaded()) {
                                                if (TextUtils.isEmpty(taskDataBeans.get(index).getTaskNO())) {
                                                    taskDataBeans.get(index).setTaskNO(allTaskFinishRecordList.get(i).getTaskNO());
                                                }
                                                if (taskDataBeans.get(index).getTaskId() == 0) {
                                                    taskDataBeans.get(index).setTaskId(allTaskFinishRecordList.get(i).getTaskId());
                                                }
                                                Log.i(TAG, "add uploadPhoto taskDataBean " + GsonUtil.getJsonString(taskDataBeans.get(index)));
                                                taskDataBeanListWhichNeedUploaded.add(taskDataBeans.get(index));
                                            }
                                        }
                                    } catch (NumberFormatException e) {
                                        Log.e(TAG, "uploadPhoto fileName:" + fileName + ";parseInt NumberFormatException:" + e.getMessage());
                                    }
                                }
                                needRefreshTaskFinishRecordList.add(allTaskFinishRecordList.get(i));
                                break;
                            }
                        }

                        if (taskDataBeanListWhichNeedUploaded.isEmpty()) {
                            if (taskDataCallback != null) {
                                taskDataCallback.uploadProgress(-1, -1);
                            }
                            ToastUtils.setResultToToast("数据关联错误：未找到关联的上传数据");
                            //更新按钮为删除
//                            currentDownloadFolder.setTaskStatus(PhotoFolderTaskInfo.TaskStatus.UPLOADED);
//                            post(() -> {
//                                int index = photoListAdapter.getFolders().indexOf(currentDownloadFolder);
//                                photoListAdapter.notifyItemChanged(index);
//                            });
//
//
//                            //更新任务状态
//                            updateRecordInDB();
//                            String taskInfoFilePath = App.getInstance().getPreviewMediaFolderPath() + currentDownloadFolder.folderName + "/taskInfo.json";
//                            PhotoFolderTaskInfo photoFolderTaskInfo = new PhotoFolderTaskInfo();
//                            photoFolderTaskInfo.setTaskName(currentDownloadFolder.getTaskName());
//                            photoFolderTaskInfo.setTaskNo(currentDownloadFolder.getTaskNo());
//                            photoFolderTaskInfo.setTaskStatus(PhotoFolderTaskInfo.TaskStatus.UPLOADED);
//
//                            FileUtil.writeToFileWithCreateDir(taskInfoFilePath, JsonUtil.toJson(photoFolderTaskInfo));
//                            FileUtil.printLongText(TAG, "全部上传完成 ,更新" + App.getInstance().getPreviewMediaFolderPath() + currentDownloadFolder.folderName + "任务状态:" + JsonUtil.toJson(photoFolderTaskInfo));
                        } else {
                            uploadTotalCount = taskDataBeanListWhichNeedUploaded.size() * (1 + taskDataBeanListWhichNeedUploaded.get(0).getRepeatedTimes() +
                                    (taskDataBeanListWhichNeedUploaded.get(0).getNeedThermal() ? 1 : 0));
                            uploadCount = 0;
                            int uploadFailCount = 0;
                            Log.i(TAG + "上传", "待上传taskDataBeanListWhichNeedUploaded size " + taskDataBeanListWhichNeedUploaded.size());
                            try {
                                HashSet<String> folderSet = getFlyTimeStrings();
                                Log.i(TAG + "上传", "选择了架次：" + folderSet);
                            } catch (Exception e) {
                                Log.printErrStackTrace(TAG, e, "统计架次信息");
                            }


                            for (int i = 0; i < taskDataBeanListWhichNeedUploaded.size(); i++) {
                                Log.i(TAG + "上传", "isUploading:" + isUploading.get() + "  i " + i + " uploadFailCount  " + uploadFailCount + " uploadCount  " + uploadCount + " uploadTotalCount  " + uploadTotalCount);
                                if (isUploading.get()) {
                                    TaskDataBean taskDataBean = taskDataBeanListWhichNeedUploaded.get(i);
                                    if (TextUtils.isEmpty(taskDataBean.getFolderPath())) {
                                        Log.e(TAG, taskDataBean.getMediaName() + "getFolderPath 为空，无需上传");
                                        taskDataCallback.uploadProgress(++uploadCount, uploadTotalCount);
                                    } else {
                                        String uploadVResult = "", uploadThermalResult = null;
                                        //压缩
                                        String compressFilePath = taskDataBean.getFolderPath() + (taskDataBean.getFolderPath().endsWith("/") ? "" : "/") +
                                                taskDataBean.getDownloadFileName().replace(".JPG", ".maicro").replace(".jpg", ".maicro");
                                        Log.e(TAG, "开始上传前压缩 " + compressFilePath);
                                        File compressFile = new File(compressFilePath);
                                        if (compressFile.exists()) {
                                            boolean b = compressFile.delete();
                                            Log.e(TAG, "压缩文件已存在，删除" + (b ? "成功" : "失败"));
                                        }
                                        String originalFilePath = taskDataBean.getFolderPath() + (taskDataBean.getFolderPath().endsWith("/") ? "" : "/") + taskDataBean.getDownloadFileName();
                                        if (taskDataBean.isDownloaded() && !new File(originalFilePath).exists()) {
                                            if (!showUploadFail) {
                                                showUploadFail = true;
                                                post(() -> {
                                                    if (taskDataCallback != null) {
                                                        taskDataCallback.uploadProgress(-3, -3);
                                                    }
                                                });
                                            }
                                            taskDataBean.setDownloaded(false);
                                            continue;
                                        }
                                        //非红外照片才压缩
                                        if (!taskDataBean.getDownloadFileName().contains(App.APPEND_STR + "T")) {
                                            String compressError = PRT.getInstance().doRz(originalFilePath, compressFilePath);
                                            if (compressError != null) {
                                                Log.e(TAG, "压缩失败 " + (++compressFailCount) + " 报错为" + compressError);
                                                if (compressFailCount > 2) {
                                                    post(() -> {
                                                        if (taskDataCallback != null) {
                                                            taskDataCallback.uploadProgress(-2, -2);
                                                        }
                                                    });
                                                    break;
                                                }
                                                try {
                                                    Thread.sleep(1000);
                                                } catch (InterruptedException e) {
                                                    Log.i(TAG, "upload interrupt");
                                                    isUploading.set(false);
                                                    releasePRT();
                                                    break;
                                                }
                                                continue;
                                            }
                                            Log.i(TAG, "压缩成功 " + DateOrTimeFormatUtil.getTimeNameTmp(compressFile.lastModified())
                                                    + "，" + compressFile.length());
                                        } else {
                                            compressFile = new File(originalFilePath);
                                        }
                                        //上传文件
                                        if (compressFile.exists()) {
                                            if (uploadIgnoreV) {
                                                uploadVResult = "非红外照片无需上传";
                                            } else {
                                                uploadVResult = uploadImageAndCheckRouteFile(taskDataBean, compressFile);
                                            }
                                            if (uploadVResult == null) {
                                                Log.i(TAG, taskName + " 上传" + taskDataBean.getDownloadFileName() + "成功");
//                                                taskDataCallback.uploadProgress(++uploadCount, uploadTotalCount);
                                            } else {
                                                if ("非红外照片无需上传".equals(uploadVResult)) {
                                                    Log.i(TAG, taskName + " 非红外照片无需上传，认定上传" + taskDataBean.getDownloadFileName() + "成功");
                                                    uploadVResult = null;
                                                } else if (imageConflictError(uploadVResult)) {
                                                    Log.i(TAG, taskName + " 该图片已经上传过了，认定上传" + taskDataBean.getDownloadFileName() + "成功");
                                                    uploadVResult = null;
//                                                    taskDataCallback.uploadProgress(++uploadCount, uploadTotalCount);
                                                } else {
                                                    Log.i(TAG, taskName + " 上传" + taskDataBean.getDownloadFileName() + "失败");
                                                }
                                            }
                                        } else {
                                            Log.e(TAG, "开始上传前压缩文件不存在 ");
                                        }
                                        if (taskDataBean.getNeedThermal()) {
                                            File[] files = new File(taskDataBean.getFolderPath()).listFiles();
                                            for (File file : files) {
                                                Log.i(TAG, "devicePartName:" + taskDataBean.getDevicePartName());
                                                if (file.getName().contains(taskDataBean.getDevicePartName()) && file.getName().contains(App.APPEND_STR + "T")) {
                                                    Log.i(TAG, "thermalFileName:" + file.getName());
                                                    uploadThermalResult = uploadImageAndCheckRouteFile(taskDataBean, file);
                                                    if (uploadThermalResult == null) {
                                                        Log.i(TAG, taskName + " 上传" + file.getName() + "红外照片成功");
//                                                        taskDataCallback.uploadProgress(++uploadCount, uploadTotalCount);
                                                    } else {
                                                        if (imageConflictError(uploadThermalResult)) {
                                                            Log.i(TAG, taskName + " 该图片已经上传过了，认定上传" + taskDataBean.getDownloadFileName() + "红外照片成功");
                                                            uploadThermalResult = null;
//                                                            taskDataCallback.uploadProgress(++uploadCount, uploadTotalCount);
                                                        } else {
                                                            Log.i(TAG, taskName + " 上传" + file.getName() + "红外照片失败");
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        if (uploadVResult == null && uploadThermalResult == null) {
                                            if (taskDataBean.getNeedThermal()) {
                                                uploadCount += 2;
                                            } else {
                                                uploadCount++;
                                            }
                                            taskDataCallback.uploadProgress(uploadCount, uploadTotalCount);
                                            taskDataBean.setUploaded(true);
                                            uploadFailCount = 0;
                                            updateRecordInDB();
                                            Log.i(TAG, "setUploaded:" + taskDataBean.isUploaded());
                                        } else {
                                            i--;
                                            if (++uploadFailCount > 3) {
                                                uploadFailCount = 0;
                                                i++;
                                                Log.i(TAG, "上传失败了3次，跳过这个图片,失败次数归0");
                                            } else {
                                                Log.i(TAG, "上传" + taskDataBean.getDownloadFileName() + "失败,设置重传机制");
                                            }
                                        }
                                        Log.i(TAG, "isUploaded:" + taskDataBean.isUploaded());
                                    }
                                } else {
                                    break;
                                }
                            }
                        }
                        updateRecordInDB();
                        releasePRT();
                        isUploading.set(false);
                    }
                });
            } catch (Exception e) {
                Log.printErrStackTrace(TAG, e, "上传线程出错");
                updateRecordInDB();
                isUploading.set(false);
                releasePRT();
            }
        }
    }

    private @NonNull HashSet<String> getFlyTimeStrings() {
        HashSet<String> folderSet = new HashSet<>();
        for (int iw = 0; taskDataBeanListWhichNeedUploaded != null && iw < taskDataBeanListWhichNeedUploaded.size(); iw++) {
            List<String> flyImages = taskDataBeanListWhichNeedUploaded.get(iw).getPreviewFileShortPath();
//         "previewFileShortPathList":["2024-06-24-17-03-00/2024-06-24-17-04-27_167.jpg"],
            if (flyImages != null) {
                for (int yi = 0; yi < flyImages.size(); yi++) {
                    String imagePath = flyImages.get(yi);
                    if (imagePath.contains("/")) {
                        folderSet.add(imagePath.substring(0, imagePath.indexOf("/")));
                    }
                }
            }
        }
        return folderSet;
    }

    private boolean imageConflictError(String response) {
        return (!TextUtils.isEmpty(response)) && (response.contains("该图片已经上传过了") || response.contains("照片名称重复") || response.contains("该图片已经被其他照片传过"));
    }

    private String uploadImageAndCheckRouteFile(TaskDataBean taskDataBean, File imgFile) {
        String uploadResult = UserApiUtil.uploadTaskImage(taskDataBean.getTaskId(), imgFile, null);
        // 杆塔航迹文件不存在，则先上传航迹文件
        if (uploadResult != null && (uploadResult.contains("杆塔不存在") || uploadResult.contains("未找到对应的杆塔"))) {
            String routeFileName = LineRuleUtils.buildRouteFileName(String.format("%s" + App.APPEND_STR + "%s", taskDataBean.getLineName(), taskDataBean.getTowerName()));
            String routeFilePath = String.format("%s%s%s%s", App.getInstance().getLoginUserDetailData().sceneId == SceneMode.SCENE_MODE_PD.sceneId ?
                    App.getInstance().getPdRecordPointFolderPath() : App.getInstance().getSdRecordPointFolderPath(), taskDataBean.getLineName(), File.separator, routeFileName);
            File routeFile = new File(routeFilePath);
            if (routeFile.exists() && routeFile.isFile()) {
                Log.i(TAG, "航迹文件未上传，开始上传航迹文件: " + routeFilePath);
                String uploadRouteFileResult = UserApiUtil.uploadRouteFile(taskDataBean.getTaskId(), routeFile);
                if (uploadRouteFileResult == null) {
                    uploadResult = UserApiUtil.uploadTaskImage(taskDataBean.getTaskId(), imgFile, null);
                    if (uploadResult != null) {
                        ToastUtils.setResultToToast(uploadResult);
                    }
                } else {
                    ToastUtils.setResultToToast(uploadRouteFileResult);
                }
            } else {
                Log.i(TAG, "航迹文件未上传，本地没有航迹文件，忽略本杆塔照片");
                // 本地航迹文件不存在，则忽略该杆塔图片
                uploadResult = null;
            }
        } else {
            if (uploadResult != null || !TextUtils.isEmpty(uploadResult)) {
                ToastUtils.setResultToToast(uploadResult);
            }
        }
        return uploadResult;
    }


    private void deletePhotoData(int position) {
        showDeleteDialog();

        ImageFolderData imageFolderData = photoListAdapter.getFolders().get(position);
        AiriaThreadPoolManager.shutdownThreadPoolNow(photoDeleteFileService);
        photoDeleteFileService = AiriaThreadPoolManager.getExecutorService(1, "delete-selected-photo");
        photoDeleteFileService.execute(new Runnable() {
            @Override
            public void run() {
                //1.删除预览文件夹
                String previewFolderPath = App.getInstance().getPreviewMediaFolderPath() + imageFolderData.folderName;
                FileUtil.deleteDirWithFile(new File(previewFolderPath));

                //2.删除大疆照片文件夹
                String djiFolderPath = null;
                if (TextUtils.isEmpty(imageFolderData.getTaskName())) {
                    djiFolderPath = App.getInstance().getMediaFolderPath() + imageFolderData.folderName;
                } else {
                    djiFolderPath = App.getInstance().getMediaFolderPath() + imageFolderData.getTaskNo();
                }
                FileUtil.deleteDirWithFile(new File(djiFolderPath));

                //3.删除数据库
                TaskFinishRecord taskFinishRecord = DbRecordUtil.queryTaskFinishRecord(imageFolderData.folderName);
                if (taskFinishRecord == null) {
                    allTaskFinishRecordList = DbRecordUtil.getAllTaskFinishRecord();
                    for (int i = 0; i < allTaskFinishRecordList.size(); i++) {
                        if (allTaskFinishRecordList.get(i).havePreviewFolder(imageFolderData.folderName)) {
                            taskFinishRecord = allTaskFinishRecordList.get(i);
                            break;
                        }
                    }
                }

                if (taskFinishRecord != null) {
                    boolean isNeedDelete = true;
                    for (TaskDataBean taskDataBean : taskFinishRecord.returnTaskDataBeanList()) {
                        if (!taskDataBean.isDownloaded() || !taskDataBean.isUploaded()) {
                            isNeedDelete = false;
                            break;
                        }
                    }

                    if (isNeedDelete) {
                        DbRecordUtil.removeTaskFinishRecord(taskFinishRecord);
                    }
                }

                post(() -> {
                    photoListAdapter.notifyItemRemoved(position);
                    photoListAdapter.getFolders().remove(position);
                    photoListAdapter.notifyItemRangeChanged(position, photoListAdapter.getFolders().size() - 1);

                    progressDialog.updateProgress(100);
                    progressDialog.dismiss();

                    ToastUtils.setResultToToast("删除成功");
                });
            }
        });
    }

    private void releasePRT() {
        if (initCompress) {
            initCompress = false;
            PRT.getInstance().releaseCompress();
        }
    }

    private void downloadPhoto(ImageFolderData imageFolderData) {
        FileUtil.printLongText(TAG, "downloadPhoto :" + GsonUtil.getJsonString(imageFolderData));
        getSdcardDCIMPath();

        if (mDCIMFile == null && !AiriaDroneController.isAircraftConnect()) {
            ToastUtils.setResultToToast("请插入sdcard或者连接飞机");
            return;
        }

        //显示下载对话框
        showDownloadDialog();

        currentDownloadFolder = imageFolderData;
        //获取taskDataBean数据
        taskDataBeanListWhichNeedDownload = new ArrayList<>();
        taskDataBeanListWhichNeedUploaded = new ArrayList<>();
        needRefreshTaskFinishRecordList = new ArrayList<>();

        String folderName = imageFolderData.folderName;
        Log.i(TAG, "downloadPhoto folderName:" + folderName + ";getTaskName:" + imageFolderData.getTaskName());
        List<File> folderFiles = Arrays.asList(imageFolderData.getFileList());
        TaskFinishRecord taskFinishRecord = DbRecordUtil.queryTaskFinishRecord(folderName);
        FileUtil.printLongText(TAG, "downloadPhoto taskFinishRecord:" + GsonUtil.getJsonString(taskFinishRecord));
        //1.通过文件夹名获取到taskFinishRecord,未绑定任务
        if (taskFinishRecord != null) {  //根据文件夹名获取的，没绑定任务，只下载不做上传
            List<TaskDataBean> taskDataBeans = taskFinishRecord.returnTaskDataBeanList();
            FileUtil.printLongText(TAG, "downloadPhoto taskDataBeans:" + GsonUtil.getJsonString(taskDataBeans));
            for (File folderFile : folderFiles) {
                String fileName = folderFile.getName().replace(".jpg", "");
                String photoIndexString = fileName.substring(fileName.lastIndexOf(App.APPEND_STR) + App.APPEND_STR.length());
                Log.i(TAG, "downloadPhoto fileName:" + fileName + ";photoIndexString:" + photoIndexString);
                try {
                    int index = Integer.parseInt(photoIndexString);
                    FileUtil.printLongText(TAG, "downloadPhoto taskDataBean:" + GsonUtil.getJsonString(taskDataBeans.get(index)));
                    if (0 <= index && index < taskDataBeans.size() && !taskDataBeanListWhichNeedDownload.contains(taskDataBeans.get(index)) &&
                            taskDataBeans.get(index).isShot() && !taskDataBeans.get(index).isDownloaded() && !taskDataBeans.get(index).isDeleted()) {
                        FileUtil.printLongText(TAG, "1 add download taskDataBean " + GsonUtil.getJsonString(taskDataBeans.get(index)));
                        taskDataBeanListWhichNeedDownload.add(taskDataBeans.get(index));
                    }

                } catch (NumberFormatException e) {
                    Log.e(TAG, "downloadPhoto fileName:" + fileName + ";parseInt NumberFormatException:" + e.getMessage());
                }
            }
            needRefreshTaskFinishRecordList.add(taskFinishRecord);
        } else {
            //2.绑定了任务的文件夹
            allTaskFinishRecordList = DbRecordUtil.getAllTaskFinishRecord();
            FileUtil.printLongText(TAG, "2 downloadPhoto allTaskFinishRecordList:" + GsonUtil.getJsonString(allTaskFinishRecordList));
            for (int i = 0; i < allTaskFinishRecordList.size(); i++) {
                Log.i(TAG, "2 downloadPhoto taskFinishRecord getPreviewFolders:" + allTaskFinishRecordList.get(i).getPreviewFolders());

                //找到任务对应的taskFinishRecord
                if (allTaskFinishRecordList.get(i).havePreviewFolder(folderName)) {
                    Log.i(TAG, "2 downloadPhoto taskFinishRecord havePreviewFolder:" + allTaskFinishRecordList.get(i).getPreviewFolders());
                    //当前任务下所有的taskDataBean
                    List<TaskDataBean> taskDataBeans = allTaskFinishRecordList.get(i).returnTaskDataBeanList();
                    //遍历图片
                    for (File folderFile : folderFiles) {
                        String fileName = folderFile.getName().replace(".jpg", "");
                        String photoIndexString = fileName.substring(fileName.lastIndexOf(App.APPEND_STR) + App.APPEND_STR.length());
                        Log.i(TAG, "2 downloadPhoto fileName:" + fileName + ";photoIndexString:" + photoIndexString);
                        try {
                            int index = Integer.parseInt(photoIndexString);
                            if (0 <= index && index < taskDataBeans.size()) {
                                Log.i(TAG, "2 downloadPhoto taskDataBean:" + GsonUtil.getJsonString(taskDataBeans.get(index)));
                                if (!taskDataBeanListWhichNeedDownload.contains(taskDataBeans.get(index)) &&
                                        taskDataBeans.get(index).isShot()) {
                                    if (TextUtils.isEmpty(taskDataBeans.get(index).getTaskNO())) {
                                        taskDataBeans.get(index).setTaskNO(allTaskFinishRecordList.get(i).getTaskNO());
                                    }
                                    if (taskDataBeans.get(index).getTaskId() == 0) {
                                        taskDataBeans.get(index).setTaskId(allTaskFinishRecordList.get(i).getTaskId());
                                    }
                                    //照片未下载,加入下载队列
                                    if (!taskDataBeans.get(index).isDownloaded() && !taskDataBeans.get(index).isDeleted()) {
                                        Log.i(TAG, "2 add download taskDataBean " + GsonUtil.getJsonString(taskDataBeans.get(index)));
                                        taskDataBeanListWhichNeedDownload.add(taskDataBeans.get(index));
                                    }
                                }
                            }
                        } catch (NumberFormatException e) {
                            Log.e(TAG, "2 downloadPhoto fileName:" + fileName + ";parseInt NumberFormatException:" + e.getMessage());
                        }
                    }
                    needRefreshTaskFinishRecordList.add(allTaskFinishRecordList.get(i));
                    break;
                }
            }
        }

        if (taskDataBeanListWhichNeedDownload == null || taskDataBeanListWhichNeedDownload.size() == 0) {
            Log.i(TAG, "数据关联出错：未找到关联的下载数据");
            if (taskDataCallback != null) {
                taskDataCallback.downloadProgress(-2, -2);
            }
//            ToastUtils.setResultToToast("所有照片都已下载完毕");
//
//            currentDownloadFolder.setTaskStatus(PhotoFolderTaskInfo.TaskStatus.DOWNLOADED);
//            post(() -> {
//                int index = photoListAdapter.getFolders().indexOf(currentDownloadFolder);
//                photoListAdapter.notifyItemChanged(index);
//            });
//
//
//            //更新任务状态
//            String taskInfoFilePath = App.getInstance().getPreviewMediaFolderPath() + currentDownloadFolder.folderName + "/taskInfo.json";
//            PhotoFolderTaskInfo photoFolderTaskInfo = new PhotoFolderTaskInfo();
//            photoFolderTaskInfo.setTaskName(currentDownloadFolder.getTaskName());
//            photoFolderTaskInfo.setTaskNo(currentDownloadFolder.getTaskNo());
//            photoFolderTaskInfo.setTaskStatus(PhotoFolderTaskInfo.TaskStatus.DOWNLOADED);
//
//            FileUtil.writeToFileWithCreateDir(taskInfoFilePath, JsonUtil.toJson(photoFolderTaskInfo));
//            FileUtil.printLongText(TAG, "全部下载完成 ,更新" + App.getInstance().getPreviewMediaFolderPath() + currentDownloadFolder.folderName + "任务状态:" + JsonUtil.toJson(photoFolderTaskInfo));
            return;
        }


        //弹框选择下载途径
        if (mDCIMFile != null && AiriaDroneController.isAircraftConnect()) {
            alert = new AlertDialog.Builder(getContext())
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
        } else if (!AiriaDroneController.isAircraftConnect()) {
            AiriaThreadPoolManager.execute(new Runnable() {
                @Override
                public void run() {
                    isReadFromSDCard = true;
                    downloadFromAircraft(true);
                }
            });
        } else {
            AiriaThreadPoolManager.execute(new Runnable() {
                @Override
                public void run() {
                    isReadFromSDCard = false;
                    downloadFromAircraft(false);
                }
            });
        }
    }

    private void showDownloadDialog() {
        if (progressDialog == null) {
            progressDialog = new TaskPhotoProgressDialog(getContext());
        }
        progressDialog.showDownloadDialog();
        progressDialog.setCanceledOnTouchOutside(false);
        progressDialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface dialog) {
                stopDownload();
            }
        });
    }

    private void showUploadDialog() {
        if (progressDialog == null) {
            progressDialog = new TaskPhotoProgressDialog(getContext());
        }
        progressDialog.showUploadDialog();
        progressDialog.setDialogListener(new TaskPhotoProgressDialog.DialogListener() {
            @Override
            public void onCancelClick() {
                AiriaThreadPoolManager.shutdownThreadPoolNow(photoUploadFileService);
                isUploading.set(false);
                Log.i(TAG, "showUploadDialog onCancelClick isUploading:" + isUploading.get());
                updateRecordInDB();
            }
        });
        progressDialog.setCanceledOnTouchOutside(false);
    }

    private void showDeleteDialog() {
        if (progressDialog == null) {
            progressDialog = new TaskPhotoProgressDialog(getContext());
            progressDialog.setDialogListener(new TaskPhotoProgressDialog.DialogListener() {
                @Override
                public void onCancelClick() {
                    AiriaThreadPoolManager.shutdownThreadPoolNow(photoDeleteFileService);
                }
            });
            progressDialog.setCanceledOnTouchOutside(false);
        }
        progressDialog.showDeleteDialog();
    }

    private void stopDownload() {
        updateRecordInDB();
        AiriaThreadPoolManager.shutdownThreadPoolNow(downloadExecutorService);
        if (!isReadFromSDCard) {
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
        } else {
            isDownloading.set(false);
        }
    }

    TaskDataCallback taskDataCallback = new TaskDataCallback() {
        @Override
        public void downloadProgress(final int downloadedCount, int totalCount) {
            Log.i(TAG, "TaskDataCallback downloadProgress " + downloadedCount + " " + totalCount);

            if (totalCount <= 0) {
                String errorMsg = "";
                if (totalCount == -4) {
                    errorMsg = ":图传暂不能下载";
                } else if (totalCount == -2) {
                    errorMsg = ":没有需要下载的照片";
                } else if (totalCount == -1) {
                    if (downloadedCount == 0) {
                        errorMsg = ":下载超时,请重试！";
                    } else {
                        /*errorMsg = ":未知错误1";*/
                        return;
                    }
                } else if (totalCount == 0) {
                    if (downloadedCount == 0) {
                        errorMsg = ":未读取到SD卡照片数据";
                    } else {
                        /*errorMsg = ":未知错误2";*/
                        return;
                    }
                }

                String finalErrorMsg = errorMsg;
                post(() -> {
                    new Handler().postDelayed(() -> progressDialog.dismiss(), 2000);
                    ToastUtils.setResultToToast("下载失败" + finalErrorMsg);
                });
                return;
            }


            post(() -> {
                if (progressDialog != null) {
                    progressDialog.updateProgress(downloadedCount * 100 / totalCount);
                }
            });

            if (downloadedCount == totalCount) {
                Log.i(TAG, "totalCount=" + totalCount + ",全部下载完成");


                currentDownloadFolder.setTaskStatus(PhotoFolderTaskInfo.TaskStatus.DOWNLOADED);
                post(() -> {
                    int index = photoListAdapter.getFolders().indexOf(currentDownloadFolder);
                    photoListAdapter.notifyItemChanged(index);
                });


                //更新任务状态
                String taskInfoFilePath = App.getInstance().getPreviewMediaFolderPath() + currentDownloadFolder.folderName + "/taskInfo.json";
                PhotoFolderTaskInfo photoFolderTaskInfo = new PhotoFolderTaskInfo();
                photoFolderTaskInfo.setTaskName(currentDownloadFolder.getTaskName());
                photoFolderTaskInfo.setTaskNo(currentDownloadFolder.getTaskNo());
                photoFolderTaskInfo.setTaskStatus(PhotoFolderTaskInfo.TaskStatus.DOWNLOADED);
                photoFolderTaskInfo.setTaskMode(currentDownloadFolder.getTaskMode());
                FileUtil.writeToFileWithCreateDir(taskInfoFilePath, JsonUtil.toJson(photoFolderTaskInfo));
                FileUtil.printLongText(TAG, "全部下载完成 ,更新" + App.getInstance().getPreviewMediaFolderPath() + currentDownloadFolder.folderName + "任务状态:" + JsonUtil.toJson(photoFolderTaskInfo));
                post(() -> {
                    progressDialog.dismiss();

                    ToastUtils.setResultToToast("下载成功");
                });
            }
        }

        @Override
        public void downloadSpeed(float size, float downloadSpeed) {
            Log.i(TAG, "downloadSpeed=" + downloadSpeed + ",size=" + size);
        }

        @Override
        public void uploadProgress(int uploadedCount, int totalCount) {
            Log.i(TAG, "TaskDataCallback uploadProgress " + uploadedCount + " " + totalCount);

            if (totalCount < 0) {
                post(() -> {
                    String errorMsg = "";
                    if (totalCount == -4) {
                        errorMsg = ":网络上传失败";
                    } else if (totalCount == -3) {
                        errorMsg = ":原图找不到";
                    } else if (totalCount == -2) {
                        errorMsg = ":压缩失败";
                    } else {
                        errorMsg = ":没有需要上传的图片";
                    }
                    progressDialog.dismiss();
                    ToastUtils.setResultToToast("上传失败" + errorMsg);
                });
                return;
            }

            post(() -> {
                if (progressDialog != null) {
                    progressDialog.updateProgress(uploadedCount * 100 / totalCount);
                }
            });


            if (uploadedCount == totalCount) {
                Log.i(TAG, "totalCount=" + totalCount + ",全部上传完成");
                currentDownloadFolder.setTaskStatus(PhotoFolderTaskInfo.TaskStatus.UPLOADED);
                post(() -> {
                    int index = photoListAdapter.getFolders().indexOf(currentDownloadFolder);
                    photoListAdapter.notifyItemChanged(index);
                });


                //更新任务状态
                updateRecordInDB();
                String taskInfoFilePath = App.getInstance().getPreviewMediaFolderPath() + currentDownloadFolder.folderName + "/taskInfo.json";
                PhotoFolderTaskInfo photoFolderTaskInfo = new PhotoFolderTaskInfo();
                photoFolderTaskInfo.setTaskName(currentDownloadFolder.getTaskName());
                photoFolderTaskInfo.setTaskNo(currentDownloadFolder.getTaskNo());
                photoFolderTaskInfo.setTaskStatus(PhotoFolderTaskInfo.TaskStatus.UPLOADED);
                photoFolderTaskInfo.setTaskMode(currentDownloadFolder.getTaskMode());
                FileUtil.writeToFileWithCreateDir(taskInfoFilePath, JsonUtil.toJson(photoFolderTaskInfo));
                FileUtil.printLongText(TAG, "全部上传完成 ,更新" + App.getInstance().getPreviewMediaFolderPath() + currentDownloadFolder.folderName + "任务状态:" + JsonUtil.toJson(photoFolderTaskInfo));
                post(() -> {
                    progressDialog.dismiss();
                    ToastUtils.setResultToToast("上传成功");
                });
            }
        }

        @Override
        public void onSingleFileDownload(String mediaName, String mediaFolderPath) {

        }

        @Override
        public void onSingleFileDownloadWithTaskData(String mediaName, String mediaFolderPath, @NonNull TaskDataBean taskDataBean) {
            Log.e(TAG, "下载" + mediaFolderPath + "文件夹下" + mediaName + "结束，更新文件名");
            taskDataBean.setDownloadFileName(mediaName);
        }
    };


    private void downloadFromAircraft(boolean isReadFromSDCard) {
        isDownloadingFile = AiriaMediaManager.isDownloadingFile();
        AiriaMediaManager.getInstance().pauseDownloadPhoto();
        AiriaThreadPoolManager.shutdownThreadPoolNow(downloadExecutorService);
        downloadExecutorService = AiriaThreadPoolManager
                .getExecutorService(1, "download-selected-photo");
        downloadExecutorService.execute(new Runnable() {
            @Override
            public void run() {
                uploadTotalCount = taskDataBeanListWhichNeedUploaded.size();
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


    private void handleDownloadFileFromSDCard
            (List<TaskDataBean> taskDataBeanListWhichNeedDownload, TaskDataCallback taskDataCallback) {
        long tmpearliestTime = 0L;
        long tmplatestTime = 0L;
        List<TaskPhotoManageFragment.PhotoInfo> photoInfoList = new ArrayList<>();
        for (TaskDataBean taskDataBean : taskDataBeanListWhichNeedDownload) {
            TaskPhotoManageFragment.PhotoInfo photoInfo = new TaskPhotoManageFragment.PhotoInfo();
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
                                    if (path.toString().endsWith(".JPG")) {
                                        if (path.toFile().getName().length() > 16) {
                                            tmp = DateOrTimeFormatUtil.getDateMinuteTime(path.toFile().getName().substring(4, 16));
                                        }
                                        if (earliestTime <= tmp && tmp <= latestTime) {
                                            long fileSize = path.toFile().length();
                                            for (TaskPhotoManageFragment.PhotoInfo photoInfo : photoInfoList) {
                                                if (path.toString().contains(photoInfo.dirNo)
                                                        && path.toString().contains(photoInfo.fileNo)
                                                    /*&& (fileSize == photoInfo.fileSize || path.toString().contains(App.APPEND_STR+"T"))*/) {
                                                    return true;
                                                }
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
                } catch (Exception e) {
                    Log.printErrStackTrace(TAG, e, "sdcard遍历异常");
                    addMatchedFiles(mDCIMFile, earliestTime, latestTime, tmp1Files);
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
        int totalSize = taskDataBeanListWhichNeedDownload.size() *
                (1 + taskDataBeanListWhichNeedDownload.get(0).getRepeatedTimes() + (taskDataBeanListWhichNeedDownload.get(0).getNeedThermal() ? 1 : 0));
        for (TaskDataBean taskDataBean : taskDataBeanListWhichNeedDownload) {
            tmp1Files.stream().filter(new Predicate<File>() {
                @Override
                public boolean test(File file) {
                    String recordTimeDate = DateOrTimeFormatUtil.getDateTmp(taskDataBean.getRecordTime());
                    //同一次拍照生成的红外、可见光的fileNo和dirNo是相同的，只是我们默认只记录可见光
                    //!!!文件夹名字可能会出现带后缀的情况，例如在pilot里登录云服务账号，文件夹会在后面加上项目或账号扩展，DJI_202309230924_001_test1
                    if (/*(file.length() == taskDataBean.getFileSize() || file.getName().contains(App.APPEND_STR+"T"))
                            &&*/ (file.getAbsolutePath().contains(String.format(Locale.CHINESE, "_%03d/DJI", taskDataBean.getDirNo())) || file.getAbsolutePath().contains(String.format(Locale.CHINESE, "_%03d_", taskDataBean.getDirNo())))
                            && file.getAbsolutePath().contains(String.format(Locale.CHINESE, "_%04d_", taskDataBean.getFileNo()))) {
                        Log.i(TAG, "匹配照片名称 >>>>>> " + file.getName());
                        //防止出现 DJI_202309230924_001/DJI_20230923093247_0017_T.JPG
                        //       DJI_202309220924_001/DJI_20230922093247_0017_V.JPG  fileNo dirNo相同，日期不同的情况
                        if (file.getParentFile().getName().length() > 12) {
                            String fileDate = file.getParentFile().getName().substring(4, 12);//DJI_202309220924_001  20230922
                            Log.i(TAG, "日期对比  " + recordTimeDate + " >>>>>> " + fileDate);
                            return TextUtils.equals(recordTimeDate, fileDate);
                        } else {
                            return false;
                        }
                    } else {
                        Log.i(TAG, "匹配照片名称 >>>>>> " + taskDataBean.getMediaName() + "时间为：" + recordTimeDate + "，未找到序号  " + taskDataBean.getDirNo() + "文件夹里的序号" + taskDataBean.getFileNo() + "文件");
                        return false;
                    }
                }
            }).forEach(new Consumer<File>() {
                @Override
                public void accept(File file) {
                    //大疆V5飞机在SD卡生成的照片命名格式有两种：
                    // 手动拍:     DJI_20221027143651_0005_T.JPG
                    // 航点任务拍照:DJI_20221220144702_0001_T_地线-直通塔.JPG
                    if (file.getName().length() > 25) {
                        Log.i(TAG, "筛选了照片: " + file.getName() + "，修改时间: " + DateOrTimeFormatUtil.getDateAndSecondTmp(file.lastModified()) + "，创建时间: " + file.getName().substring(4, 18));
                        FileUtil.createDir(taskDataBean.getFolderPath());
                        String taskDataBeanName = taskDataBean.getMediaName().replace(".JPG", "") + file.getName().substring(3, 25).replace("_", App.APPEND_STR) + ".JPG";

                        FileUtil.copyFile(file.getAbsolutePath(), taskDataBean.getFolderPath() + taskDataBeanName);
                        taskDataBean.setDownloaded(true);
                        if (taskDataBeanName.contains(App.APPEND_STR + "T")) {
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
                    } else {
                        Log.i(TAG, "筛选了错误照片: " + file.getName() + "，修改时间: " + DateOrTimeFormatUtil.getDateAndSecondTmp(file.lastModified()));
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
                long tmp = childFile.lastModified();
                if (childFile.getName().endsWith(".JPG")) {
                    if (childFile.getName().length() > 16) {
                        tmp = DateOrTimeFormatUtil.getDateMinuteTime(childFile.getName().substring(4, 16));
                    }
                    if (t1 <= tmp && tmp <= t2) {
                        tmp2Files.add(childFile);
                    }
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
                            long tmp = file2.lastModified();
                            if (file2.getName().endsWith(".JPG")) {
                                if (file2.getName().length() > 16) {
                                    tmp = DateOrTimeFormatUtil.getDateMinuteTime(file2.getName().substring(4, 16));
                                }
                                return t1 <= tmp && tmp <= t2;
                            }
                            return false;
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

    private void updateRecordInDB() {
        long startTIme = System.currentTimeMillis();
        try {
            for (TaskFinishRecord taskFinishRecord : needRefreshTaskFinishRecordList) {
                List<TaskDataBean> taskDataBeans = taskFinishRecord.returnTaskDataBeanList();
                Log.i(TAG, "updateRecordInDB taskDataBean:" + GsonUtil.getJsonString(taskDataBeans));
                for (int i = 0; i < taskDataBeanListWhichNeedDownload.size(); i++) {
                    for (TaskDataBean taskDataBean : taskDataBeans) {
                        if (taskDataBean.equals(taskDataBeanListWhichNeedDownload.get(i))) {
                            Log.i(TAG, "updateRecordInDB NeedDownload taskDataBean:" + GsonUtil.getJsonString(taskDataBean));
                            taskDataBean.setDownloaded(taskDataBeanListWhichNeedDownload.get(i).isDownloaded());
                            taskDataBean.setDownloadFileName(taskDataBeanListWhichNeedDownload.get(i).getDownloadFileName());
                            break;
                        }
                    }
                }
                for (int i = 0; i < taskDataBeanListWhichNeedUploaded.size(); i++) {
                    for (TaskDataBean taskDataBean : taskDataBeans) {
                        if (taskDataBean.equals(taskDataBeanListWhichNeedUploaded.get(i))) {
                            Log.i(TAG, "updateRecordInDB NeedUploaded taskDataBean:" + GsonUtil.getJsonString(taskDataBean));
                            taskDataBean.setUploaded(taskDataBeanListWhichNeedUploaded.get(i).isUploaded());
                            break;
                        }
                    }
                }
                Log.i(TAG, "updateRecordInDB updateTotalTaskDataList:" + GsonUtil.getJsonString(taskDataBeans));
                taskFinishRecord.updateTotalTaskDataList(taskDataBeans);
                DbRecordUtil.insertOrReplaceTaskFinishRecord(taskFinishRecord);
            }
        } catch (Exception e) {
            Log.printErrStackTrace("media", e, "更新下载上传进度到数据库出错");
        }
        Log.i(TAG, "更新数据库进度耗时" + (System.currentTimeMillis() - startTIme));
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onDataReceived(String msgType) {
        if (EVENT_MSG_TYPE_UPDATE_PHOTO.equals(msgType)) {
            updatePhotoData();
        }
    }

    @Override
    public void onStart() {
        super.onStart();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden) {
            updatePhotoData();
        }
    }

    @Override
    public void onStop() {
        super.onStop();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding.rcvTaskPhotoList.removeAllViews();
        binding = null;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        EventBus.getDefault().unregister(this);
        progressDialog = null;
        releasePRT();
    }

    private class PhotoInfo {
        public long fileSize;
        public String dirNo;
        public String fileNo;
    }
}
