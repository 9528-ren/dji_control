package com.airia.drone.ui.activity;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.StatFs;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.airia.drone.application.App;
import com.airia.drone.databinding.ActivityManualRecordTowerDataManageBinding;
import com.airia.drone.ui.adapter.ManualRecordTowerDataExplandAdapter;
import com.airia.drone.ui.dialog.LoadingDialog;
import com.airia.drone.ui.dialog.OfflineUploadDialog;
import com.airia.drone.ui.dialog.SelectTowerToUploadDialog;
import com.airia.drone.ui.fragment.BaseFragment;
import com.airia.photo.PRT;
import com.fczw.aipatrol.autopilot.peiwang.PeiwangTaskManager;
import com.fczw.aipatrol.data.ImageFolderData;
import com.fczw.aipatrol.data.LineTowerDataPack;
import com.fczw.aipatrol.data.LineTowerTaskData;
import com.fczw.aipatrol.data.PointSimpleData;
import com.fczw.aipatrol.data.ResponseResult;
import com.fczw.aipatrol.data.ShotPointPack;
import com.fczw.aipatrol.data.TowerPointData;
import com.fczw.aipatrol.data.status.SceneMode;
import com.fczw.aipatrol.data.status.TaskMode;
import com.fczw.aipatrol.http.UserApiUtil;
import com.fczw.aipatrol.util.AiriaThreadPoolManager;
import com.fczw.aipatrol.util.AudioPlayer;
import com.fczw.aipatrol.util.DateOrTimeFormatUtil;
import com.fczw.aipatrol.util.DocumentsUtils;
import com.fczw.aipatrol.util.FileUtil;
import com.fczw.aipatrol.util.GsonUtil;
import com.fczw.aipatrol.util.ToastUtils;
import com.fczw.aipatrol.util.TowerFileParser;
import com.tencent.mars.xlog.Log;

import java.io.File;
import java.io.FileFilter;
import java.io.FilenameFilter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Stream;

import cn.maicro.type.MaicroVoice;

public class ManualRecordTowerDataManageFragment extends BaseFragment {
    private static final String TAG = "ManualRecordTowerDataManageFragment";
    private ActivityManualRecordTowerDataManageBinding binding;
    private AtomicBoolean isUpdatingFile = new AtomicBoolean(false);
    private LoadingDialog loadingDialog;
    private LineTowerTaskData bindLineTowerTaskData = new LineTowerTaskData();
    private OfflineUploadDialog offlineUploadDialog;
    private String insertSDCardRootPath = "";  //外置 SD 卡路径根目录
    private File mDCIMFile;
    private AlertDialog alert;
    private ExecutorService executorService;
    private ExecutorService uploadExecutorService;
    private long[] localAvailableStorage;
    private long[] sdcardAvailableStorage;
    private String rootPath;
    private boolean canWriteToSD = false;
    private static long refreshTime = 0;
    private static final long OVER_TIME = 7L * 24L * 3_600L * 1_000L;
    private static final String BACKUP_PATH = "/sdcard/fczw/aipatrol/point-备份/";
    private static final String ROOT_PATH_SD = "/sdcard/fczw/aipatrol/point/record/输电/";
    private static String ROOT_PATH = "/sdcard/fczw/aipatrol/point/record/配电/";

    private boolean initCompress = false;
    /*private List<LineTowerDataPack> lineTowerDataPackList = null;
    private ManualRecordTowerDataAdapter adapter;*/
    private int pointFiletUploadCount = 0;
    private int photoUploadCount = 0;
    private Map<String, List<LineTowerDataPack>> dateLineMap = new LinkedHashMap<>();
    private ManualRecordTowerDataExplandAdapter adapter;

    public long[] queryStorage(String path) {
        StatFs statFs = new StatFs(path == null ? Environment.getExternalStorageDirectory().getPath() : path);

        //存储块总数量
        long blockCount = statFs.getBlockCountLong();
        //块大小
        long blockSize = statFs.getBlockSizeLong();
        //可用块数量
        long availableCount = statFs.getAvailableBlocksLong();
        //剩余块数量，注：这个包含保留块（including reserved blocks）即应用无法使用的空间
        long freeBlocks = statFs.getFreeBlocksLong();
        //这两个方法是直接输出总内存和可用空间，也有getFreeBytes
        //API level 18（JELLY_BEAN_MR2）引入
        long totalSize = statFs.getTotalBytes();
        long availableSize = statFs.getAvailableBytes();

        Log.i(getTAG(), "total = " + getUnit(totalSize));
        Log.i(getTAG(), "availableSize = " + getUnit(availableSize));

        //这里可以看出 available 是小于 free ,free 包括保留块。
        Log.i(getTAG(), "total = " + getUnit(blockSize * blockCount));
        Log.i(getTAG(), "available = " + getUnit(blockSize * availableCount));
        Log.i(getTAG(), "free = " + getUnit(blockSize * freeBlocks));
        return new long[]{totalSize, availableSize};
    }

    private String[] units = {"B", "KB", "MB", "GB", "TB"};

    /**
     * 单位转换
     */
    private String getUnit(float size) {
        int index = 0;
        while (size > 1024 && index < 4) {
            size = size / 1024;
            index++;
        }
        return String.format(Locale.getDefault(), " %.2f %s", size, units[index]);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        initView();
        initData();
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = ActivityManualRecordTowerDataManageBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getTaskParent().getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        PRT.initLib();
        initCompress = PRT.getInstance().initCompress(FileUtil.copyAssertLic(requireContext()), 4) == 0;
    }

    private void initView() {
//        binding.rvLineTowerManage.setLayoutManager(new LinearLayoutManager(requireContext(), LinearLayoutManager.VERTICAL, false));
        binding.tvManualDataManageBack.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
            }
        });
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden) {
            Log.i(TAG, "onHiddenChanged initData");
            initData();
        }
    }

    public void initData() {
        if (App.getInstance().getLoginUserDetailData().sceneId != SceneMode.SCENE_MODE_PD.sceneId) {
            ROOT_PATH = ROOT_PATH_SD;
        }
        loadingDialog = new LoadingDialog.Builder(requireContext())
                .setMessage("加载航迹文件中...")
                .setCancelable(true)
                .setCancelOutside(false).create();
        loadingDialog.show();
        insertSDCardRootPath = FileUtil.getStoragePath(requireContext(), true);  //获取 可以插拔的 sd 卡  路径
        Log.i(TAG, "insertSDCardRootPath:" + insertSDCardRootPath);
        if (!TextUtils.equals(insertSDCardRootPath, "/storage/emulated/0")) {
            File file = new File(insertSDCardRootPath);
            boolean test = DocumentsUtils.mkdirs(requireContext(), new File(insertSDCardRootPath + "/fczw/导出数据/"));
            canWriteToSD = file.canWrite() && test;
            Log.i(TAG, " 插入的SD卡访问路径： " + insertSDCardRootPath + ",canRead=" + file.canRead() + ",canWriDou" + file.canWrite() + " 读写测试=" + test);
            File[] files = file.listFiles();
            if (files != null) {
                for (int i = 0; i < files.length; i++) {
                    Log.i(TAG, "插入的SD卡下子文件详情： 序号" + i + " ,name=" + files[i].getName() +
                            ",type=" + (files[i].isDirectory() ? "文件夹" + Arrays.toString(files[i].list()) : "文件"));
                    if (TextUtils.equals(files[i].getName(), "DCIM") && files[i].isDirectory()) {
                        mDCIMFile = files[i];
                        if (System.currentTimeMillis() - refreshTime > 60_000L) {
                            refreshTime = System.currentTimeMillis();
                            Log.i(TAG, "距离上一次刷新超过60秒，开始刷新一次DCIM下的照片：------------------------------------");
                            AiriaThreadPoolManager.execute(new Runnable() {
                                @Override
                                public void run() {
                                    List<ImageFolderData> list = FileUtil.getImageFolderDataList(mDCIMFile.getAbsolutePath());
                                    for (ImageFolderData folderData : list) {
                                        Log.i(TAG, "+插入的SD卡DCIM下子文件详情：------------------------------------");
                                        Log.i(TAG, "+++子文件" + folderData.folderName + "：开始------------------------------");
                                        if (folderData.fileList != null) {
                                            for (int j = 0; j < folderData.fileList.length; j++) {
                                                File file1 = folderData.fileList[j];
                                                if (file1.getName().length() > 16) {
                                                    Log.i(TAG, "+++++照片" + file1.getName() + "，格式化修改时间：" + DateOrTimeFormatUtil.getDateAndSecondTmp(file1.lastModified())
                                                            + " ,修改时间戳= " + file1.lastModified() + " ,大小=" + file1.length()
                                                            + " ,创建时间= " + file1.getName().substring(4, 16) + " ,格式化创建时间戳=" + DateOrTimeFormatUtil.getDateMinuteTime(file1.getName().substring(4, 16)));
                                                } else {
                                                    Log.i(TAG, "+++++照片" + file1.getName() + "，格式化修改时间：" + DateOrTimeFormatUtil.getDateAndSecondTmp(file1.lastModified())
                                                            + " ,修改时间戳= " + file1.lastModified() + " ,大小=" + file1.length());
                                                }
                                            }
                                        }
                                        Log.i(TAG, "+++子文件" + folderData.folderName + "：结束------------------------------");
                                    }
                                    list.clear();
                                }
                            });
                        }
                    }
                }
            }
        }
        if (isUpdatingFile.compareAndSet(false, true)) {
            AiriaThreadPoolManager.execute(new Runnable() {
                @Override
                public void run() {
                    File rootFile = new File(ROOT_PATH);
                    File[] lineFolders = rootFile.listFiles(new FileFilter() {
                        @Override
                        public boolean accept(File pathname) {
                            return pathname.isDirectory();
                        }
                    });
                    if (lineFolders != null && lineFolders.length > 7) {
                        dismissDialogs(alert);
                        int type = 1;
                        CompletableFuture<Integer> completableFuture = new CompletableFuture<>();
                        post(new Runnable() {
                            @Override
                            public void run() {
                                alert = new AlertDialog.Builder(requireContext())
                                        .setTitle("待处理的线路数据过多")
                                        .setMessage("是否自动备份转移 fczw/aipatrol/point/record/配电 文件夹下的闲置的线路文件夹到fczw/aipatrol/point-备份 目录下？")
                                        .setCancelable(false).setPositiveButton("开始备份", new DialogInterface.OnClickListener() {
                                            @Override
                                            public void onClick(DialogInterface dialog, int which) {
                                                dialog.dismiss();
                                                completableFuture.complete(1);
                                                ToastUtils.setResultToToast("开始备份转移线路文件夹");
                                            }
                                        }).setNegativeButton("下次再说", new DialogInterface.OnClickListener() {
                                            @Override
                                            public void onClick(DialogInterface dialog, int which) {
                                                dialog.dismiss();
                                                completableFuture.complete(2);
                                            }
                                        }).show();
                            }
                        });
                        try {
                            type = completableFuture.get(15, TimeUnit.SECONDS);
                        } catch (ExecutionException e) {
                            Log.printErrStackTrace(TAG, e, "等待备份转移线路文件夹执行失败");
                            dismissDialogs(alert);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            ToastUtils.setResultToToast("等待备份转移线路文件夹被中断,退出");
                            dismissDialogs(alert);
                            isUpdatingFile.set(false);
                            return;
                        } catch (TimeoutException e) {
                            dismissDialogs(alert);
                        }
                        if (type == 1) {
                            List<String> pathList = new ArrayList<>();
                            for (int i = 0; i < lineFolders.length; i++) {
                                File lineFile = lineFolders[i];
                                long lastModifyTime = lineFile.lastModified();
                                File[] tmps = lineFile.listFiles();
                                if (tmps != null && tmps.length > 0) {
                                    for (File tmp : tmps) {
                                        lastModifyTime = Math.max(lastModifyTime, tmp.lastModified());
                                    }
                                }
                                if (System.currentTimeMillis() - lastModifyTime > OVER_TIME) {
                                    Log.i(TAG, "开始备份线路文件夹: " + lineFile.getAbsolutePath());
                                    if (FileUtil.copyFolder(lineFile.getAbsolutePath(), BACKUP_PATH + "/" + lineFile.getName())) {
                                        pathList.add(lineFile.getAbsolutePath());
                                    }
                                }
                            }
                            for (String folderPath : pathList) {
                                FileUtil.deletePath(folderPath);
                            }
                            Intent intent = new Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE);
                            Uri uri = Uri.fromFile(new File(ROOT_PATH));
                            intent.setData(uri);
                            requireContext().sendBroadcast(intent);
                            try {
                                Thread.sleep(3_000);
                            } catch (InterruptedException e) {
                                dismissDialogs(alert);
                                isUpdatingFile.set(false);
                            }
                        }
                    }

                    List<TowerPointData> tmp = TowerFileParser.loadLocalFileFromPointFolder(ROOT_PATH);

                    List<LineTowerDataPack> lineTowerDataPackList = new ArrayList<>();
                    for (int j = 0; j < tmp.size(); j++) {
                        LineTowerDataPack lineTowerDataPack = null;
                        for (int i = 0; i < lineTowerDataPackList.size(); i++) {
                            if (TextUtils.equals(lineTowerDataPackList.get(i).lineName, tmp.get(j).getLineName())) {
                                List<TowerPointData> towerPointDataList = new ArrayList<>();
                                towerPointDataList.add(tmp.get(j));
                                String recordTowerDate = extractRecordDate(towerPointDataList);
                                String recordLineDate = extractRecordDate(lineTowerDataPackList.get(i).towerPointDataList);
                                Log.i(TAG, "线路: " + lineTowerDataPackList.get(i).lineName + " 时间: " + recordLineDate + " 当前杆塔: " + tmp.get(j).getName() + " 时间: " + recordTowerDate);
                                if (TextUtils.equals(recordTowerDate, recordLineDate)) {
                                    lineTowerDataPack = lineTowerDataPackList.get(i);
                                    break;
                                }
                            }
                        }
                        if (lineTowerDataPack == null) {
                            lineTowerDataPack = new LineTowerDataPack(tmp.get(j).getLineName());
                            lineTowerDataPackList.add(lineTowerDataPack);
                        }
                        lineTowerDataPack.towerPointDataList.add(tmp.get(j));
                    }

                    lineTowerDataPackList.forEach(new Consumer<LineTowerDataPack>() {
                        @Override
                        public void accept(LineTowerDataPack lineTowerDataPack) {
                            lineTowerDataPack.refresh();
                        }
                    });
                    try {
                        Collections.sort(lineTowerDataPackList, new Comparator<LineTowerDataPack>() {
                            @Override
                            public int compare(LineTowerDataPack o1, LineTowerDataPack o2) {
                                if ((o1.haveUnCheckTowers && o2.haveUnCheckTowers) || (!o1.haveUnCheckTowers && !o2.haveUnCheckTowers)) {
                                    return o1.lineName.compareTo(o2.lineName);
                                } else if (o1.haveUnCheckTowers && !o2.haveUnCheckTowers) {
                                    return -1;
                                } else {
                                    return 1;
                                }
                            }
                        });
                    } catch (Exception e) {
                        e.printStackTrace();
                    }

                    //按日期对线路数据进行分组
                    Map<String, List<LineTowerDataPack>> dateLineMapList = new HashMap<>();

                    for (LineTowerDataPack pack : lineTowerDataPackList) {
                        String dateKey = extractRecordDate(pack.towerPointDataList);
                        dateLineMapList.computeIfAbsent(dateKey, k -> new ArrayList<>()).add(pack);

                    }

                    // 对每个日期内的线路按名称排序
                    for (List<LineTowerDataPack> packs : dateLineMapList.values()) {
                        Collections.sort(packs, (o1, o2) -> {
                            if ((o1.haveUnCheckTowers && o2.haveUnCheckTowers) || (!o1.haveUnCheckTowers && !o2.haveUnCheckTowers)) {
                                return o1.lineName.compareTo(o2.lineName);
                            } else if (o1.haveUnCheckTowers && !o2.haveUnCheckTowers) {
                                return -1;
                            } else {
                                return 1;
                            }
                        });
                    }
                    //对日期进行排序（最新日期在前）
                    List<String> sortedDates = new ArrayList<>(dateLineMapList.keySet());
                    sortedDates.sort(Collections.reverseOrder());

                    //创建新的 dateLineMap 以保持排序后的顺序
                    dateLineMap = new LinkedHashMap<>();
                    for (String date : sortedDates) {
                        dateLineMap.put(date, dateLineMapList.get(date));
                    }

                    post(() -> {
                        adapter = new ManualRecordTowerDataExplandAdapter(dateLineMap,
                                requireContext(),
                                new ManualRecordTowerDataExplandAdapter.LineOperation() {
                                    @Override
                                    public void export(String date, LineTowerDataPack dataPack) {
                                        List<LineTowerDataPack> list = new ArrayList<>();
                                        list.add(dataPack);
                                        if (dataPack.haveUnCheckTowers) {
                                            dismissDialogs(alert);
                                            alert = new AlertDialog.Builder(requireContext()).setCancelable(false)
                                                    .setMessage("存在未确认杆塔，确定导出所有数据")
                                                    .setPositiveButton("确认", (dialog, which) -> {

                                                        exportLineData(date, list);
                                                        dialog.dismiss();
                                                    })
                                                    .setNegativeButton("取消", new DialogInterface.OnClickListener() {
                                                        @Override
                                                        public void onClick(DialogInterface dialog, int which) {
                                                            dialog.dismiss();
                                                        }
                                                    })
                                                    .setCancelable(false)
                                                    .show();
                                        } else {
                                            exportLineData(date, list);
                                        }
                                    }

                                    @Override
                                    public void uploadData(String date, LineTowerDataPack dataPack) {
                                        Log.i(TAG, "uploadData 开始上传" + date + " " + dataPack.lineName + " 图片数据");
                                        if (rootPath == null) {
                                            Log.i(TAG, "uploadData rootPath == null");
                                            ToastUtils.setResultToToast("请先正确导出再进行上传!");
                                            return;
                                        }
                                        List<LineTowerDataPack> dataPacks = new ArrayList<>();
                                        dataPacks.add(dataPack);
                                        SelectTowerToUploadDialog dialog = new SelectTowerToUploadDialog(getContext(), list -> {
                                            List<TowerPointData> uploadList = new ArrayList<>(list);
                                            collectAndUploadPhotoData(dataPacks, uploadList, date);
                                        }, dataPack.towerPointDataList);
                                        dialog.show();

                                    }

                                    @Override
                                    public void exportAllLinesInDate(String date) {
                                        Log.i(TAG, "exportAllLinesInDate 开始导出" + date + " 所有线路数据");
                                        exportLineData(date, dateLineMap.get(date));
                                    }

                                    @Override
                                    public void uploadAllLinesInDate(String date) {
                                        Log.i(TAG, "uploadAllLinesInDate 开始上传" + date + " 图片数据");
                                        if (rootPath == null) {
                                            Log.i(TAG, "uploadAllLinesInDate rootPath == null");
                                            ToastUtils.setResultToToast("请先正确导出再进行上传!");
                                            return;
                                        }
                                        List<LineTowerDataPack> lines = dateLineMap.get(date);
                                        List<TowerPointData> towerPointDataList = new ArrayList<>();
                                        if (lines != null && !lines.isEmpty()) {
                                            for (LineTowerDataPack line : lines) {
                                                towerPointDataList.addAll(line.towerPointDataList);
                                            }
                                        }
                                        SelectTowerToUploadDialog dialog = new SelectTowerToUploadDialog(getContext(), list -> {
                                            List<TowerPointData> uploadList = new ArrayList<>(list);
                                            collectAndUploadPhotoData(lines, uploadList, date);
                                        }, towerPointDataList);
                                        dialog.show();
                                    }
                                }
                        );
                        binding.rvLineTowerManage.setAdapter(adapter);
                        dismissDialogs(loadingDialog);
                    });
                    isUpdatingFile.set(false);
                }
            });
        }
    }

    //提取记录日期的方法
    private String extractRecordDate(List<TowerPointData> towerPointDataList) {
        long earliestTime = Long.MAX_VALUE;
        for (TowerPointData towerData : towerPointDataList) {
            if (towerData.getCreatedTime() != null) {
                earliestTime = Math.min(earliestTime, DateOrTimeFormatUtil.getDateAndSecond(towerData.getCreatedTime()));
            } else {
                for (PointSimpleData pointSimpleData : towerData.getWayPointList()) {
                    if (pointSimpleData.getShotPointPack() != null && pointSimpleData.getShotPointPack().recordTime > 0) {
                        earliestTime = Math.min(earliestTime, pointSimpleData.getShotPointPack().recordTime);
                    }
                }
            }
        }
        String result = earliestTime != Long.MAX_VALUE ?
                DateOrTimeFormatUtil.getDateCHTmp(earliestTime) :
                DateOrTimeFormatUtil.getDateCHTmp(System.currentTimeMillis());
        Log.i(TAG, "提取记录日期：" + result);
        return result;
    }


    private AtomicBoolean isUploading = new AtomicBoolean(false);
    int totalUploadCount = 0;
    int totalUploadPhotoCount = 0;

    /**
     * 上传离线数据
     *
     * @param dataPack
     */
    private void collectAndUploadPhotoData(List<LineTowerDataPack> dataPack, List<TowerPointData> uploadList, String date) {
        if (isUploading.compareAndSet(false, true)) {
            Log.i(TAG, "上传航迹和图片到平台");
            AiriaThreadPoolManager.execute(() -> {
                for (int i = 0; i < dataPack.size(); i++) {
                    String lineTowersPhotoFolderPath = rootPath + "/fczw/导出照片/" + date + "/" + dataPack.get(i).lineName + "/";
                    Log.i(TAG, lineTowersPhotoFolderPath + "  离线上传前");
                    FileUtil.listAllFiles(TAG, lineTowersPhotoFolderPath);
                }
            });
            AiriaThreadPoolManager.shutdownThreadPoolNow(uploadExecutorService);
            uploadExecutorService = Executors.newSingleThreadExecutor();
            uploadExecutorService.execute(new Runnable() {
                @Override
                public void run() {
                    try {
                        Log.i(TAG, "开始上传航迹和图片到平台");
                        totalUploadCount = 0;
                        totalUploadPhotoCount = 0;
                        for (int j = 0; j < dataPack.size(); j++) {
                            String lineTowersPhotoFolderPath = rootPath + "/fczw/导出照片/" + date + "/" + dataPack.get(j).lineName + "/";
                            File photoFileFolder = new File(lineTowersPhotoFolderPath);
                            File[] towerPhotoFolder = photoFileFolder.listFiles();
                            int photoTotalCount = 0;
                            for (File file : towerPhotoFolder) {
                                boolean isFolder = file.isDirectory();
                                if (isFolder) {
                                    File[] tmpFiles = file.listFiles(new FilenameFilter() {
                                        @Override
                                        public boolean accept(File dir, String name) {
                                            return name.toLowerCase(Locale.CHINESE).contains(".jpg");
                                        }
                                    });
                                    if (tmpFiles != null) {
                                        for (int i = 0; i < tmpFiles.length; i++) {
                                            for (int i1 = 0; i1 < uploadList.size(); i1++) {
                                                if (tmpFiles[i].getName().startsWith(uploadList.get(i1).getName())) {
                                                    photoTotalCount++;
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            totalUploadCount += dataPack.get(j).getPointFileCount(uploadList);
                            totalUploadPhotoCount += photoTotalCount;
                        }
                        post(new Runnable() {
                            @Override
                            public void run() {

                                offlineUploadDialog = new OfflineUploadDialog(requireContext(), /*dataPack.getPointFileCount(uploadList)*/totalUploadCount,
                                        /**
                                         * 这里是所有要上传的照片数量
                                         */
                                        /*photoTotalCount*/totalUploadPhotoCount);
                                offlineUploadDialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
                                    @Override
                                    public void onDismiss(DialogInterface dialog) {
                                        AiriaThreadPoolManager.shutdownThreadPoolNow(uploadExecutorService);
                                        isUploading.set(false);
                                    }
                                });
                                offlineUploadDialog.show();
                            }
                        });
                        for (int j = 0; j < dataPack.size(); j++) {
                            String lineTowersPointFileFolderPath = rootPath + "/fczw/导出航迹/" + date + "/" + dataPack.get(j).lineName + "/";
                            File pointFileFolder = new File(lineTowersPointFileFolderPath);
                            File[] towerFiles = pointFileFolder.listFiles(new FileFilter() {
                                @Override
                                public boolean accept(File pathname) {
                                    return pathname.isDirectory();
                                }
                            });
                            if (towerFiles != null) {
                                Log.i(TAG, "run: 扫描到杆塔航迹数量" + towerFiles.length);
                                pointFiletUploadCount = 0;
                                List<String> lineList = new ArrayList<>();
                                lineList.add(dataPack.get(j).lineName);
                                PeiwangTaskManager.initTaskLineInfo(bindLineTowerTaskData, lineList);
                                bindLineTowerTaskData.setTaskName("离线采塔任务" + DateOrTimeFormatUtil.getTimeNameTmp(System.currentTimeMillis()));
                                bindLineTowerTaskData.setMode(TaskMode.TASK_MODE_POINT_RECORDER.mode);
                                ResponseResult.TaskInfoBean tmpTask = UserApiUtil.createOfflineTask(bindLineTowerTaskData);
                                FileUtil.printLongText(TAG, "createOfflineTask:" + GsonUtil.getJsonString(tmpTask));
                                if (tmpTask == null || TextUtils.isEmpty(tmpTask.getTask_no())) {
                                    ToastUtils.setResultToToast("创建任务失败，无法上传数据");
                                    loadingDialog.dismiss();
                                    isUploading.set(false);
                                    return;
                                }
                                bindLineTowerTaskData.setTask_id(tmpTask.getTask_id());
                                bindLineTowerTaskData.setTask_no(tmpTask.getTask_no());
                                for (File towerFolder : towerFiles) {
                                    if (isUploading.get()) {
                                        File[] pointFile = towerFolder.listFiles(new FilenameFilter() {
                                            @Override
                                            public boolean accept(File dir, String name) {
                                                return name.contains(".json");
                                            }
                                        });
                                        if (pointFile != null) {
                                            List<File> pointFileList = new ArrayList<>();
                                            for (int i = 0; i < pointFile.length; i++) {
                                                for (int i1 = 0; i1 < uploadList.size(); i1++) {
                                                    if (uploadList.get(i1).getName().equals(pointFile[i].getName().replace(".json", ""))) {
                                                        pointFileList.add(pointFile[i]);
                                                    }
                                                }
                                            }
                                            if (!pointFileList.isEmpty()) {
                                                for (int i = 0; i < pointFileList.size(); i++) {
                                                    if (isUploading.get()) {
                                                        File towerFile = pointFileList.get(i);
                                                        try {
                                                            List<TowerPointData> towerPointDatas = TowerFileParser.parseTowerPointDataJson(towerFile);
                                                            if (!towerPointDatas.isEmpty()) {
                                                                String result = UserApiUtil.uploadRouteFile(bindLineTowerTaskData.getTask_id(), towerFile);
                                                                if (result == null) {
                                                                    AudioPlayer.playMaicroVoice(requireContext(), MaicroVoice.point_file_upload_succeed, false);
                                                                    post(new Runnable() {
                                                                        @Override
                                                                        public void run() {
                                                                            offlineUploadDialog.updateDownloadProgress(++pointFiletUploadCount, 0);
                                                                        }
                                                                    });
                                                                    Log.w(TAG, "上传航迹文件成功 ");
                                                                } else {
                                                                    AudioPlayer.playMaicroVoice(requireContext(), MaicroVoice.point_file_upload_fail, false);
                                                                    Log.w(TAG, "上传航迹文件失败:" + result);
                                                                    pointFileList.remove(i);
                                                                    i--;
                                                                    pointFileList.add(towerFile);
                                                                }
                                                            }
                                                        } catch (Exception e) {
                                                            e.printStackTrace();
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            } else {
                                Log.i(TAG, "run: 扫描到杆塔航迹数量为空");
                                loadingDialog.dismiss();
                                isUploading.set(false);
                                return;
                            }

                            photoUploadCount = 0;
                            String lineTowersPhotoFolderPath = rootPath + "/fczw/导出照片/" + date + "/" + dataPack.get(j).lineName + "/";
                            File photoFileFolder = new File(lineTowersPhotoFolderPath);
                            File[] towerPhotoFolder = photoFileFolder.listFiles();
                            for (File file : towerPhotoFolder) {
                                if (isUploading.get()) {
                                    boolean isFolder = file.isDirectory();
                                    if (isFolder) {
                                        File[] tmpFiles = file.listFiles(new FilenameFilter() {
                                            @Override
                                            public boolean accept(File dir, String name) {
                                                return name.toLowerCase(Locale.CHINESE).contains(".jpg");
                                            }
                                        });
                                        if (tmpFiles != null) {
                                            List<File> tmpFileList = new ArrayList<>();
                                            for (int i = 0; i < tmpFiles.length; i++) {
                                                for (int i1 = 0; i1 < uploadList.size(); i1++) {
                                                    if (tmpFiles[i].getName().startsWith(uploadList.get(i1).getName())) {
                                                        tmpFileList.add(tmpFiles[i]);
                                                    }
                                                }
                                            }
                                            if (!tmpFileList.isEmpty()) {
                                                for (int i = 0; i < tmpFileList.size(); i++) {
                                                    if (isUploading.get()) {
                                                        File photoFile = tmpFileList.get(i);
                                                        File compressFile = photoFile;
                                                        if (!photoFile.getName().contains("_T") && initCompress) {
                                                            String compressFilePath = photoFile.getAbsolutePath().replace(".JPG", ".maicro").replace(".jpg", ".maicro");
                                                            File tmp = new File(compressFilePath);
                                                            if (tmp.exists()) {
                                                                boolean b = tmp.delete();
                                                                Log.e(TAG, "压缩文件已存在，删除" + (b ? "成功" : "失败"));
                                                            }
                                                            String compressError = PRT.getInstance().doRz(photoFile.getAbsolutePath(), compressFilePath);
                                                            if (compressError == null) {
                                                                Log.i(TAG, "压缩" + photoFile.getName() + "成功 ");
                                                                compressFile = tmp;
                                                            } else {
                                                                Log.i(TAG, "压缩" + photoFile.getName() + "失败 " + compressError);
                                                            }
                                                        }
                                                        String result = UserApiUtil.uploadTaskImage(bindLineTowerTaskData.getTask_id(), compressFile, null);
                                                        if (result == null || result.contains("该图片已经上传过了")) {
                                                            post(new Runnable() {
                                                                @Override
                                                                public void run() {
                                                                    offlineUploadDialog.updateUploadProgress(++photoUploadCount, 0);
                                                                }
                                                            });
                                                            Log.i(TAG, "上传" + photoFile.getName() + "成功");
                                                        } else {
                                                            tmpFileList.remove(i);
                                                            i--;
                                                            tmpFileList.add(photoFile);
                                                            Log.i(TAG, "上传" + photoFile.getName() + "失败");
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        AudioPlayer.playMaicroVoice(requireContext(), MaicroVoice.upload_line_data_succeed);
                        ToastUtils.setResultToToast("上传数据完成");
                        isUploading.set(false);
                        loadingDialog.dismiss();
                    } catch (Exception e) {
                        Log.printErrStackTrace(TAG, e, "上传离线线路数据发生异常");
                    } finally {
                        AiriaThreadPoolManager.execute(() -> {
                            for (int i = 0; i < dataPack.size(); i++) {
                                String lineTowersPhotoFolderPath = rootPath + "/fczw/导出照片/" + date + "/" + dataPack.get(i).lineName + "/";
                                Log.i(TAG, lineTowersPhotoFolderPath + "  离线上传后");
                                FileUtil.listAllFiles(TAG, lineTowersPhotoFolderPath);
                            }
                        });
                    }
                }
            });
        } else {
            ToastUtils.setResultToToast("正在处理上传中。。。，请稍后再试");
        }
    }

    @Nullable
    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding.rvLineTowerManage.removeAllViews();
        binding = null;
        dismissDialogs(loadingDialog, alert, offlineUploadDialog);
        if (isExportingData.get()) {
            AiriaThreadPoolManager.shutdownThreadPoolNow(executorService);
            isExportingData.set(false);
        }
        if (isUploading.get()) {
            AiriaThreadPoolManager.shutdownThreadPoolNow(uploadExecutorService);
            isUploading.set(false);
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (initCompress) {
            PRT.getInstance().releaseCompress();
            initCompress = false;
        }
    }

    private AtomicBoolean isExportingData = new AtomicBoolean(false);
    private String recordTimeDate, fileDate;//记录的拍照日期 文件生成的日期
    private int exportPhotoCount = 0;//导出的图片数量
    private HashMap<String, Integer> hashMap = new HashMap<>();//存储杆塔以及其对应的拍照数量
    private String exportCurrentLineName = "";

    private void exportLineData(String dateKey, List<LineTowerDataPack> lineTowerDataPack) {
        Log.i(TAG, "执行 离线导出操作");
        exportPhotoCount = 0;
        hashMap.clear();
        try {
            if (isExportingData.compareAndSet(false, true)) {
                localAvailableStorage = queryStorage(null);
                sdcardAvailableStorage = queryStorage(insertSDCardRootPath);
                if (executorService != null) {
                    executorService.shutdownNow();
                }
                dismissDialogs(loadingDialog);
                executorService = Executors.newSingleThreadExecutor();
                executorService.execute(new Runnable() {
                    @Override
                    public void run() {
                        if (mDCIMFile == null) {
                            ToastUtils.setResultToToast("未读取到SD卡，线路数据无法导出！！");
                            dismissDialogs(loadingDialog);
                            isExportingData.set(false);
                            return;
                        }
                        File[] tmpFiles = mDCIMFile.listFiles(new FileFilter() {
                            @Override
                            public boolean accept(File pathname) {
                                return pathname.isDirectory();
                            }
                        });
//                        boolean hasInvaildFolder = false;
//                        if (tmpFiles != null) {
//                            for (File tf : tmpFiles) {
//                                if (!tf.getName().startsWith("DJI") || !tf.getName().contains("_") || tf.getName().length() < 18) {
//                                    hasInvaildFolder = true;
//                                }
//                            }
//                        }
                        if (false) {
                            ToastUtils.setResultToToast("SD卡DCIM目录下有非原生数据，请清理后再试");
                            dismissDialogs(loadingDialog);
                            isExportingData.set(false);
                            return;
                        }
                        long totalSize = 0L;
                        List<ShotPointPack> allShotPointPackList = new ArrayList<>();
                        //遍历线路数据
                        for (int i = 0; i < lineTowerDataPack.size(); i++) {
                            //遍历线路里的杆塔数据
                            long lineTotalSize = 0;
                            for (TowerPointData towerPointData : lineTowerDataPack.get(i).towerPointDataList) {
                                //遍历杆塔里的拍照数据
                                for (int i1 = 0; i1 < towerPointData.getWayPointList().size(); i1++) {
                                    PointSimpleData pointSimpleData = towerPointData.getWayPointList().get(i1);
                                    if (pointSimpleData.getShotPointPack() != null && pointSimpleData.getShotPointPack().recordTime > 0) {
                                        allShotPointPackList.add(pointSimpleData.getShotPointPack());
                                        lineTotalSize += pointSimpleData.getShotPointPack().fileSize;
                                    } else {
                                        Log.i(TAG, "未找到" + towerPointData.getName() + "记录的第" + i1 + "拍照信息");
                                    }
                                }
                            }
                            lineTowerDataPack.get(i).totalFileSize = lineTotalSize;
                            totalSize += lineTotalSize;
                        }

                        Log.i(TAG, "共找到 " + allShotPointPackList.size() + " 个拍照点");
                        /*lineTowerDataPack.totalFileSize = totalSize;*/
                        if (allShotPointPackList.isEmpty()) {
                            ToastUtils.setResultToToast("所有线路未记录拍照对应信息，照片数据无法导出！！");
//                            dismissDialogs(loadingDialog);
//                            isExportingData.set(false);
//                            return;
                        }
                        long leastStorageSize = /*lineTowerDataPack.totalFileSize*/totalSize + 1024L * 1024L * 1024L;
                        if (localAvailableStorage[1] < leastStorageSize && (!canWriteToSD || sdcardAvailableStorage[1] < leastStorageSize)) {
                            ToastUtils.setResultToToast("可用存储空间不足，线路数据无法导出！！请清理本地存储或者SD卡存储空间后再试");
                            isExportingData.set(false);
                            return;
                        }

                        if (canWriteToSD && sdcardAvailableStorage[1] >= leastStorageSize && localAvailableStorage[1] < leastStorageSize) {
                            rootPath = insertSDCardRootPath;
                            ToastUtils.setResultToToast("外接SD卡存储空间满足要求，导入SD卡");
                            post(new Runnable() {
                                @Override
                                public void run() {
                                    loadingDialog = new LoadingDialog.Builder(requireContext())
                                            .setMessage("数据导出中...")
                                            .setCancelable(true)
                                            .setCancelOutside(false).create();
                                    loadingDialog.setOnCancelListener(new DialogInterface.OnCancelListener() {
                                        @Override
                                        public void onCancel(DialogInterface dialog) {
                                            isExportingData.set(false);
                                            if (executorService != null) {
                                                executorService.shutdownNow();
                                            }
                                        }
                                    });
                                    loadingDialog.show();
                                }
                            });
                        } else if (localAvailableStorage[1] >= leastStorageSize && (!canWriteToSD || sdcardAvailableStorage[1] < leastStorageSize)) {
                            rootPath = Environment.getExternalStorageDirectory().getAbsolutePath();
                            ToastUtils.setResultToToast("外接SD卡存储空间满足要求，导入本地存储");
                            post(new Runnable() {
                                @Override
                                public void run() {
                                    loadingDialog = new LoadingDialog.Builder(requireContext())
                                            .setMessage("数据导出中...")
                                            .setCancelable(true)
                                            .setCancelOutside(false).create();
                                    loadingDialog.setOnCancelListener(new DialogInterface.OnCancelListener() {
                                        @Override
                                        public void onCancel(DialogInterface dialog) {
                                            isExportingData.set(false);
                                            if (executorService != null) {
                                                executorService.shutdownNow();
                                            }
                                        }
                                    });
                                    loadingDialog.show();
                                }
                            });
                        } else if (localAvailableStorage[1] >= leastStorageSize &&
                                (canWriteToSD && sdcardAvailableStorage[1] >= leastStorageSize)) {
                            CompletableFuture<String> stringCompletableFuture = new CompletableFuture<>();
                            post(new Runnable() {
                                @Override
                                public void run() {
                                    dismissDialogs(alert);
                                    alert = new AlertDialog.Builder(requireContext())
                                            .setTitle("选择导出根目录")
                                            .setCancelable(false)
                                            .setSingleChoiceItems(new String[]{"内部存储，可用" + getUnit(localAvailableStorage[1]), "外接SD卡，可用" + getUnit(sdcardAvailableStorage[1])}, 0, new DialogInterface.OnClickListener() {
                                                @Override
                                                public void onClick(DialogInterface dialog, int which) {
                                                    rootPath = which == 0 ?
                                                            Environment.getExternalStorageDirectory().getAbsolutePath() :
                                                            insertSDCardRootPath;
                                                    alert.dismiss();
                                                    loadingDialog = new LoadingDialog.Builder(requireContext())
                                                            .setMessage("数据导出中...")
                                                            .setCancelable(true)
                                                            .setCancelOutside(false).create();
                                                    loadingDialog.setOnCancelListener(new DialogInterface.OnCancelListener() {
                                                        @Override
                                                        public void onCancel(DialogInterface dialog) {
                                                            isExportingData.set(false);
                                                            if (executorService != null) {
                                                                executorService.shutdownNow();
                                                            }
                                                        }
                                                    });
                                                    stringCompletableFuture.complete(rootPath);
                                                    loadingDialog.show();
                                                }
                                            })
                                            .show();
                                }
                            });
                            try {
                                stringCompletableFuture.get(15, TimeUnit.SECONDS);
                            } catch (ExecutionException e) {
                                ToastUtils.setResultToToast("发生异常，线路数据无法导出！！");
                                dismissDialogsForFail();
                                isExportingData.set(false);
                                return;
                            } catch (InterruptedException e) {
                                Thread.currentThread().interrupt();
                                dismissDialogsForFail();
                                isExportingData.set(false);
                                return;
                            } catch (TimeoutException e) {
                                ToastUtils.setResultToToast("超时未选择导出路径，线路数据无法导出！！");
                                dismissDialogsForFail();
                                isExportingData.set(false);
                                return;
                            }
                        }
                        long startTime0 = System.currentTimeMillis();
                        for (int i = 0; i < lineTowerDataPack.size(); i++) {
                            Log.i(TAG, "开始=》导出线路数据：" + lineTowerDataPack.get(i).lineName);
                            exportCurrentLineName = lineTowerDataPack.get(i).lineName;
                            List<ShotPointPack> shotPointPackList = new ArrayList<>();
                            for (TowerPointData towerPointData : lineTowerDataPack.get(i).towerPointDataList) {
                                for (int i1 = 0; i1 < towerPointData.getWayPointList().size(); i1++) {
                                    PointSimpleData pointSimpleData = towerPointData.getWayPointList().get(i1);
                                    if (pointSimpleData.getShotPointPack() != null && pointSimpleData.getShotPointPack().recordTime > 0) {
                                        shotPointPackList.add(pointSimpleData.getShotPointPack());
                                    } else {
                                        Log.i(TAG, "未找到" + towerPointData.getName() + "记录的第" + i1 + "拍照信息");
                                    }
                                }
                            }

                            Log.i(TAG, "共找到 " + shotPointPackList.size() + " 个拍照点");
                            if (shotPointPackList.isEmpty()) {
                                ToastUtils.setResultToToast("该线路未记录拍照对应信息，照片数据无法导出！！");
                            }
                            if (!shotPointPackList.isEmpty()) {
                                File linePhotoRootFolder = new File(rootPath + "/fczw/导出照片/" + dateKey + "/" + lineTowerDataPack.get(i).lineName + "/");
                                if (!linePhotoRootFolder.exists() || !linePhotoRootFolder.isDirectory()) {
                                    linePhotoRootFolder.mkdirs();
                                }
                                try {
                                    Collections.sort(shotPointPackList, new Comparator<ShotPointPack>() {
                                        @Override
                                        public int compare(ShotPointPack o1, ShotPointPack o2) {
                                            long diff = o1.recordTime - o2.recordTime;
                                            if (diff > 0) {
                                                return 1;
                                            } else if (diff == 0) {
                                                return 0;
                                            } else {
                                                return -1;
                                            }
                                        }
                                    });
                                } catch (Exception e) {
                                    e.printStackTrace();
                                }
                                long earliestTime = shotPointPackList.get(0).recordTime - 7L * 24L * 3_600L * 1_000L;
                                long latestTime = shotPointPackList.get(shotPointPackList.size() - 1).recordTime + 7L * 24L * 3_600L * 1_000L;
                                List<ShotPointPack> matchedShotPointPackList = new ArrayList<>();
                                List<File> tmp1Files = new ArrayList<>();
                                if (mDCIMFile != null) {
                                    long startTime2 = System.currentTimeMillis();
                                    Log.i(TAG, "开始扫描DCIM " + mDCIMFile.getAbsolutePath());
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
                                                                Log.i(TAG, path.toString() + " 时间对比  " + (earliestTime <= tmp && tmp <= latestTime));
                                                                if (earliestTime <= tmp && tmp <= latestTime) {
                                                                    long fileSize = path.toFile().length();
                                                                    for (ShotPointPack shotPointPack : shotPointPackList) {
                                                                        if (path.toString().contains(shotPointPack.dirNo.toString())
                                                                                && path.toString().contains(shotPointPack.fileNo.toString())
                                                                            /*&& (fileSize == shotPointPack.fileSize || path.toString().contains(App.APPEND_STR+"T"))*/) {
                                                                            if (!matchedShotPointPackList.contains(shotPointPack)) {
                                                                                matchedShotPointPackList.add(shotPointPack);
                                                                            }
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
                                        if (tmp1Files.get(h).getName().length() > 18) {
                                            Log.i(TAG, "扫描到第" + h + "张DCIM" + tmp1Files.get(h).getName() + "大小" + tmp1Files.get(h).length() + "修改时间:" + tmp1Files.get(h).lastModified() + ",格式化：" + DateOrTimeFormatUtil.getDateAndSecondTmp(tmp1Files.get(h).lastModified()) + "；文件名时间：" + tmp1Files.get(h).getName().substring(4, 18));
                                        } else {
                                            Log.i(TAG, "扫描到第" + h + "张DCIM" + tmp1Files.get(h).getName() + "大小" + tmp1Files.get(h).length() + "修改时间:" + tmp1Files.get(h).lastModified() + ",格式化：" + DateOrTimeFormatUtil.getDateAndSecondTmp(tmp1Files.get(h).lastModified()));
                                        }
                                    }
                                    Log.i(TAG, lineTowerDataPack.get(i).lineName + "   需要遍历的杆塔数量为 " + lineTowerDataPack.get(i).towerPointDataList.size());
                                    for (TowerPointData towerPointData : lineTowerDataPack.get(i).towerPointDataList) {
                                        Log.i(TAG, "   开始搜寻  " + towerPointData.getLineName() + "   " + towerPointData.getTowerName());
                                        for (PointSimpleData pointSimpleData : towerPointData.getWayPointList()) {
                                            if (pointSimpleData.getShotPointPack() != null && pointSimpleData.getShotPointPack().recordTime > 0) {
                                                tmp1Files.stream().filter(new Predicate<File>() {
                                                    @Override
                                                    public boolean test(File file) {
                                                        recordTimeDate = DateOrTimeFormatUtil.getDateTmp(pointSimpleData.getShotPointPack().recordTime);
                                                        //同一次拍照生成的红外、可见光的fileNo和dirNo是相同的，只是我们默认只记录可见光
                                                        //!!!文件夹名字可能会出现带后缀的情况，例如在pilot里登录云服务账号，文件夹会在后面加上项目或账号扩展，DJI_202309230924_001_test1
                                                        if (/*(file.length() == pointSimpleData.getShotPointPack().fileSize || file.getName().contains(App.APPEND_STR+"T"))
                                                        &&*/ (file.getAbsolutePath().contains(String.format(Locale.CHINESE, "_%03d/DJI", pointSimpleData.getShotPointPack().dirNo)) || file.getAbsolutePath().contains(String.format(Locale.CHINESE, "_%03d_", pointSimpleData.getShotPointPack().dirNo)))
                                                                && file.getAbsolutePath().contains(String.format(Locale.CHINESE, "_%04d_", pointSimpleData.getShotPointPack().fileNo))) {
                                                            Log.i(TAG, "匹配照片名称 >>>>>> " + file.getName());
                                                            //防止出现 DJI_202309230924_001/DJI_20230923093247_0017_T.JPG
                                                            //        DJI_202309220924_001/DJI_20230922093247_0017_V.JPG  fileNo dirNo相同，日期不同的情况
                                                            if (file.getParentFile().getName().length() > 12) {
                                                                String fileDate = file.getParentFile().getName().substring(4, 12);//DJI_202309220924_001  20230922
                                                                Log.i(TAG, "日期对比  " + recordTimeDate + " >>>>>> " + fileDate);
                                                                return TextUtils.equals(recordTimeDate, fileDate);
                                                            } else {
                                                                return false;
                                                            }
                                                        } else {
                                                            Log.i(TAG, "匹配照片名称 >>>>>> " + pointSimpleData.getMediaName() + "时间为：" + recordTimeDate + "，未找到序号  " + pointSimpleData.getShotPointPack().dirNo + "文件夹里的序号" + pointSimpleData.getShotPointPack().fileNo + "文件");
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
                                                            String folderPath = linePhotoRootFolder.getAbsolutePath() + "/" + towerPointData.getLineName() + towerPointData.getTowerName() + "/";
                                                            String mediaName = towerPointData.getLineName() + App.APPEND_STR + towerPointData.getTowerName() + App.APPEND_STR + pointSimpleData.getDevicePartName() + ".JPG";
                                                            Log.i(TAG, "筛选了照片: " + file.getName() + "，修改时间: " + DateOrTimeFormatUtil.getDateAndSecondTmp(file.lastModified()) + "，创建时间: " + file.getName().substring(4, 18));
                                                            FileUtil.createDir(folderPath);
                                                            String taskDataBeanName = mediaName.replace(".JPG", "") + file.getName().substring(3, 25).replace("_", App.APPEND_STR) + ".JPG";
                                                            FileUtil.copyFile(file.getAbsolutePath(),
                                                                    folderPath + taskDataBeanName);
                                                            Log.i(TAG, "照片" + mediaName + "  处理完成，从 " + file.getAbsolutePath() + " 复制到 " + (folderPath + taskDataBeanName));
                                                            exportPhotoCount++;
                                                            String key = towerPointData.getLineName() + App.APPEND_STR + towerPointData.getTowerName();
                                                            if (hashMap.containsKey(key)) {
                                                                Integer count = hashMap.get(key);
                                                                if (count != null) {
                                                                    count++;
                                                                    hashMap.put(key, count);
                                                                }
                                                            } else {
                                                                hashMap.put(key, 1);
                                                            }
                                                        } else {
                                                            Log.i(TAG, "筛选了错误照片: " + file.getName() + "，修改时间: " + DateOrTimeFormatUtil.getDateAndSecondTmp(file.lastModified()));
                                                        }
                                                    }
                                                });
                                            }
                                        }

                                        Log.i(TAG, "   搜寻结果  " + towerPointData.getLineName() + "   " + towerPointData.getTowerName());
                                        String folderPath = linePhotoRootFolder.getAbsolutePath() + "/" + towerPointData.getLineName() + towerPointData.getTowerName() + "/";
                                        File file = new File(folderPath);
                                        if (!file.exists()) {
                                            Log.i(TAG, folderPath + "  不存在");
                                        } else {
                                            if (file.isDirectory()) {
                                                File[] files = file.listFiles();
                                                if (files.length == 0) {
                                                    Log.i(TAG, folderPath + "  没有文件");
                                                } else {
                                                    Log.i(TAG, folderPath + "  存在以下文件");
                                                    for (File file1 : files) {
                                                        Log.i(TAG, "----" + file1.getAbsolutePath());
                                                    }
                                                }
                                            } else {
                                                Log.i(TAG, folderPath + "  不是文件夹");
                                            }
                                        }
                                    }
                                    Log.i(TAG, "导出的图片总数量为 " + exportPhotoCount);

                                    if (hashMap.keySet().size() != 0) {
                                        Iterator<String> iterator = hashMap.keySet().iterator();
                                        while (iterator.hasNext()) {
                                            String key = iterator.next();
                                            Log.i(TAG, key + "  对应  " + hashMap.get(key));
                                        }
                                    }
                                }
                            }
                            File linePointFileRootFolder = new File(rootPath + "/fczw/导出航迹/" + dateKey + "/" + lineTowerDataPack.get(i).lineName + "/");
                            if (!linePointFileRootFolder.exists() || !linePointFileRootFolder.isDirectory()) {
                                linePointFileRootFolder.mkdirs();
                            }
                            for (TowerPointData towerPointData : lineTowerDataPack.get(i).towerPointDataList) {
                                String folderPath = linePointFileRootFolder.getAbsolutePath() + "/" + towerPointData.getLineName() + towerPointData.getTowerName() + "/";
//                            FileUtil.createDir(folderPath);
                                String newFileName = towerPointData.getLineName() + App.APPEND_STR + towerPointData.getTowerName() + ".json";
//                            FileUtil.copyFile(towerPointData.getTowerFile(), folderPath + newFileName);
                                FileUtil.writeToFileWithCreateDir(folderPath + newFileName, GsonUtil.getJsonString(towerPointData));
                                Log.i(TAG, newFileName + "处理完成");
                            }
                            Log.i(TAG, "共导出了  " + (lineTowerDataPack.get(i).towerPointDataList.size()) + " 个json文件");
                            dismissDialogs(loadingDialog);
                            AudioPlayer.playMaicroVoice(requireContext(), MaicroVoice.line_data_export_succeed, true);
                            ToastUtils.setResultToToast("已导出完成");
                            Log.i(TAG, "结束《=导出线路数据：" + lineTowerDataPack.get(i).lineName + " 用时" + (System.currentTimeMillis() - startTime0) / 1000.0f + "秒");
                            lineTowerDataPack.get(i).haveExportData = true;
                            post(new Runnable() {
                                @Override
                                public void run() {
                                    adapter.notifyDataSetChanged();
                                    //adapter.notifyItemChanged(lineTowerDataPackList.indexOf(lineTowerDataPack));
                                }
                            });
                        }

                        isExportingData.set(false);
                    }
                });
            }
        } catch (Exception e) {
            Log.printErrStackTrace(TAG, e, "导出" + exportCurrentLineName + "数据失败");
            isExportingData.set(false);
            dismissDialogs(loadingDialog);
        }
    }

    private void dismissDialogsForFail() {
        AudioPlayer.playMaicroVoice(requireContext(), MaicroVoice.export_line_data_fail, false);
        dismissDialogs(alert, loadingDialog);
    }

    private void dismissDialogs(Dialog... dialogs) {
        if (dialogs != null) {
            for (Dialog dialog : dialogs) {
                if (dialog != null && dialog.isShowing()) {
                    dialog.dismiss();
                }
            }
        }
    }

    private void addMatchedFiles(File file, long t1, long t2, List<File> tmp2Files) {
        Log.i(TAG, "addMatchedFiles begin");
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

        Log.i(TAG, "addMatchedFiles end");
    }
}