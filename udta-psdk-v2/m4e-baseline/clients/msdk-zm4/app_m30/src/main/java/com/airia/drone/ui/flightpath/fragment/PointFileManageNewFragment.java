package com.airia.drone.ui.flightpath.fragment;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.airia.drone.R;
import com.airia.drone.application.App;
import com.airia.drone.databinding.FragmentPointFileManageNewBinding;
import com.airia.drone.ui.dialog.CustomOperationDialog;
import com.airia.drone.ui.dialog.DataDialogUtil;
import com.airia.drone.ui.dialog.EnterExitTowerHeightSettingDialog;
import com.airia.drone.ui.dialog.LoadingDataDialog;
import com.airia.drone.ui.dialog.TowerSelectDialog;
import com.airia.drone.ui.flightpath.activity.ChooseFileActivity;
import com.airia.drone.ui.flightpath.adapter.KmzFileManageAdapter;
import com.airia.drone.ui.flightpath.adapter.PointFileManageAdapter;
import com.airia.drone.ui.fragment.BaseFragment;
import com.fczw.aipatrol.data.FilePointData;
import com.fczw.aipatrol.data.FilePointFolderData;
import com.fczw.aipatrol.data.TowerPointData;
import com.fczw.aipatrol.util.AiriaThreadPoolManager;
import com.fczw.aipatrol.util.FileUtil;
import com.fczw.aipatrol.util.GsonUtil;
import com.fczw.aipatrol.util.ToastUtils;
import com.fczw.aipatrol.util.TowerFileParser;
import com.tencent.mars.xlog.Log;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * author: cheng
 */
public class PointFileManageNewFragment extends BaseFragment {
    private static final String TAG = "Patrol@PointFile@PointFileManageNewFragment";
    private PointFileManageAdapter pointFileManageAdapter;
    private KmzFileManageAdapter kmzFileManageAdapter;

    private AtomicBoolean isUpdatingFile = new AtomicBoolean(false);

    private List<FilePointFolderData> totalFilePointFolderData = new ArrayList<>();

    private List<File> kmzFile = new ArrayList<>();
    private List<FilePointData> totalFilePointData = new ArrayList<>();
    private List<TowerPointData> towerPointData = new ArrayList<>();
    private FragmentPointFileManageNewBinding binding;
    private LoadingDataDialog parseDataDialog = null, loadingDataDialog = null;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = FragmentPointFileManageNewBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        initData();
    }

    public void initData() {
        binding.ivPointFileManageBack.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                getTaskParent().showHomePage();
            }
        });
        pointFileManageAdapter = new PointFileManageAdapter(totalFilePointFolderData, getTaskParent(),
                new PointFileManageAdapter.PointFileManageAdapterCallback() {
                    @Override
                    public void onDetail(List<FilePointFolderData> filePointFolderDataList, int position) {
                        Log.i(getTAG(), "onDetail position=" + position);
                        PointFileDetailFragment pointFileDetailFragment = PointFileDetailFragment.newInstance(filePointFolderDataList.get(position));
                        getTaskParent().showCurrentFragment(pointFileDetailFragment);
                    }

                    @Override
                    public void showMap(List<FilePointFolderData> filePointFolderDataList, int position) {
                        Log.i(getTAG(), "showMap position=" + position);
                        showMapTowers(filePointFolderDataList, position);
                    }

                    @Override
                    public void modeChange(boolean b) {
                        Log.i(TAG, "modeChange :" + b);
                        binding.btnDeletePointFile.setVisibility(b ? View.VISIBLE : View.GONE);
//                        binding.btnLoadPointFile.setVisibility(b ? View.VISIBLE : View.GONE);
                    }
                });

        kmzFileManageAdapter = new KmzFileManageAdapter(kmzFile, getTaskParent(), new KmzFileManageAdapter.KmzFileCallback() {
            @Override
            public void showMap(List<TowerPointData> towerPointData) {
                if (towerPointData != null) {
                    showOnlyOneTower(towerPointData);
                }else {
                    getTaskParent().clearChosenTower();
                }
            }

            @Override
            public void modeChange(boolean b) {

            }
        });

        binding.rcvPointFileManage.setLayoutManager(new LinearLayoutManager(getContext(), RecyclerView.VERTICAL, false));
        binding.rcvPointFileManage.setAdapter(pointFileManageAdapter);
        binding.svPointFileFilter.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {

            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {

            }

            @Override
            public void afterTextChanged(Editable s) {
                String filterStr = s.toString();
                List<FilePointFolderData> searchedFilePointDatas = new ArrayList<>();
                for (FilePointFolderData filePointFolderData : totalFilePointFolderData) {
                    if (filePointFolderData.getLineName().contains(filterStr)) {
                        searchedFilePointDatas.add(filePointFolderData);
                    }
                }
                post(new Runnable() {
                    @Override
                    public void run() {
                        pointFileManageAdapter.updateDatas(searchedFilePointDatas);
                    }
                });
            }
        });
        binding.ivPointFileManageAdd.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (loadingDataDialog != null && loadingDataDialog.isShowing()) {
                    Log.i(TAG, "ivPointFileManageAdd 正在加载航迹中...");
                    return;
                }
                if (binding.normalLines.isSelected()) {
                    startActivityForResult(new Intent(getContext(), ChooseFileActivity.class), 3);
                } else if (binding.editLines.isSelected()) {
                    if (!isUpdatingFile.get()) {
                        showChoseTowerDialog();
                    }
                }

            }
        });
        binding.btnDeletePointFile.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showDeleteCheckDialog();
            }
        });
        binding.btnLoadPointFile.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                List<FilePointData> chosenFilePointDataList = pointFileManageAdapter.getChosenFilePointDataList();
                List<TowerPointData> towerPointDataList = new ArrayList<>();
                for (FilePointData chosedFilePointData : chosenFilePointDataList) {
                    if (chosedFilePointData.dataList != null) {
                        towerPointDataList.addAll(chosedFilePointData.dataList);
                    }
                }
                try {
                    Collections.sort(towerPointDataList, TowerPointData.TowerPointDataComparator);
                } catch (Exception e) {
                    e.printStackTrace();
                }
                App.getInstance().setBoundTaskInfo(null);
                App.getInstance().setChosenTowerPointData(towerPointDataList);
            }
        });
        binding.normalLines.setSelected(true);
        binding.normalLines.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                binding.normalLines.setSelected(true);
                binding.editLines.setSelected(false);
                binding.rcvPointFileManage.setAdapter(pointFileManageAdapter);
                updateData(false);
            }
        });
        binding.editLines.setOnClickListener(new View.OnClickListener() {

            @Override
            public void onClick(View v) {
                binding.normalLines.setSelected(false);
                binding.editLines.setSelected(true);
                binding.rcvPointFileManage.setAdapter(kmzFileManageAdapter);
                updateData(false);
            }
        });
        updateData(true);
    }


    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden) {
            Log.i(TAG, "onHiddenChanged initData");
            updateData(false);
        }
    }

    public void updateData(boolean hidden) {
        DataDialogUtil.dismissDataDialog();
        if (parseDataDialog != null && parseDataDialog.isShowing()) {
            Log.i(TAG, "updateData 正在导入航迹中...");
            return;
        }
        if (isUpdatingFile.compareAndSet(false, true)) {
            AiriaThreadPoolManager.execute(new Runnable() {
                @Override
                public void run() {
                    post(new Runnable() {
                        @Override
                        public void run() {
                            if (loadingDataDialog != null && loadingDataDialog.isShowing()) {
                                loadingDataDialog.dismiss();
                            }
                            loadingDataDialog = new LoadingDataDialog(getTaskParent());
                            loadingDataDialog.show();
                            loadingDataDialog.setContent("加载航迹文件中...");
                            Log.i(TAG, "加载航迹文件中 11");
                        }
                    });
                    updatePointFileDatas();

                    File file = new File(App.getInstance().getReeditPointFolderPath());
                    kmzFile = FileUtil.showAllFilesWithSuffix(file, ".kmz");

                    post(new Runnable() {
                        @Override
                        public void run() {
                            if (loadingDataDialog != null && loadingDataDialog.isShowing()) {
                                loadingDataDialog.dismiss();
                            }
							kmzFileManageAdapter.updateDatas(kmzFile);
                            pointFileManageAdapter.updateDatas(totalFilePointFolderData);
                            if (binding.normalLines.isSelected() && !hidden) {
                                showMapTowers(totalFilePointFolderData, 0);
                            } else if (binding.editLines.isSelected() && !hidden) {
                                getTaskParent().clearChosenTower();
                            }
                        }
                    });
                    isUpdatingFile.set(false);
                }
            });
        }
    }

    @Override
    public void onDestroy() {
        DataDialogUtil.dismissDataDialog();
        if (totalFilePointFolderData != null) {
            totalFilePointFolderData.clear();
        }
        if (totalFilePointData != null) {
            totalFilePointData.clear();
        }
        if (parseDataDialog != null && parseDataDialog.isShowing()) {
            parseDataDialog.dismiss();
        }
        if (loadingDataDialog != null && loadingDataDialog.isShowing()) {
            loadingDataDialog.dismiss();
        }
		if (kmzFileManageAdapter != null) {
            kmzFileManageAdapter.onDestroy();
        }
        if (pointFileManageAdapter != null) {
            pointFileManageAdapter.onDestroy();
        }
        super.onDestroy();
    }

    /**
     * 根据返回选择的文件，来进行上传操作
     **/
    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        switch (requestCode) {
            case 3:
                List<String> pathList = data.getStringArrayListExtra("SELECTPATH");
                Log.i(getClass().getSimpleName(), "选择的文件夹路经" + pathList);
                if (pathList != null && pathList.size() > 0) {
                    Log.i(TAG, "选择的文件夹路经 isUpdatingFile:" + isUpdatingFile.get());
                    if (isUpdatingFile.compareAndSet(false, true)) {
                        AiriaThreadPoolManager.execute(new Runnable() {
                            @Override
                            public void run() {
                                post(new Runnable() {
                                    @Override
                                    public void run() {
                                        DataDialogUtil.dismissDataDialog();
                                        if (parseDataDialog != null && parseDataDialog.isShowing()) {
                                            parseDataDialog.dismiss();
                                        }
                                        parseDataDialog = new LoadingDataDialog(getTaskParent());
                                        parseDataDialog.show();
                                        parseDataDialog.setContent("导入航迹文件中...");
                                    }
                                });
                                List<File> chosenFiles = new ArrayList<>();
                                for (String path : pathList) {
                                    chosenFiles.addAll(FileUtil.getChildFilesOfFile(path));
                                }
                                List<File> localFiles = FileUtil.getChildFilesOfFile(App.getInstance().getPointFolderPath());

                                List<TowerPointData> xlsTowerPointDataS = new ArrayList<>();

                                for (int i = 0; i < chosenFiles.size(); i++) {
                                    File chosenFile = chosenFiles.get(i);

                                    if (chosenFile.getName().toLowerCase().endsWith(".xls") || chosenFile.getName().toLowerCase().endsWith(".xlsx")) {
                                        TowerFileParser.checkExcel(chosenFile, xlsTowerPointDataS);
                                    }


                                    if (chosenFile.getName().contains(".trl") ||
                                            chosenFile.getName().contains(".kml") ||
                                            chosenFile.getName().contains(".json")) {
                                        for (File localFile : localFiles) {
                                            if (chosenFile.getName().equals(localFile.getName())) {
                                                chosenFiles.remove(i);
                                                i--;
                                                break;
                                            }
                                        }
                                    } else {
                                        chosenFiles.remove(i);
                                        i--;
                                    }
                                }

                                for (TowerPointData towerPointData1 : xlsTowerPointDataS) {
                                    String lineName = towerPointData1.getLineName();
                                    String name = towerPointData1.getName();
                                    String folderName = App.getInstance().getPdRecordPointFolderPath() + File.separator + lineName;
                                    new File(folderName).mkdirs();
                                    GsonUtil.writeObject2File(folderName + File.separator + name + ".json", towerPointData1);
                                }


                                for (int j = 0; j < chosenFiles.size(); j++) {
                                    File chosenFile = chosenFiles.get(j);
                                    File parentFile = chosenFile.getParentFile();
                                    String newFilePath = null;
                                    if (parentFile.getName().contains("线")) {
                                        File newParentFile = new File(App.getInstance().getPointFolderPath() + parentFile.getName());
                                        newParentFile.mkdirs();
                                        newFilePath = newParentFile.getAbsolutePath() + "/" + chosenFile.getName();
                                    } else {
                                        newFilePath = App.getInstance().getPointFolderPath() + chosenFile.getName();
                                    }
                                    FileUtil.copyFile(chosenFile.getAbsolutePath(), newFilePath);
                                }
                                updatePointFileDatas();
                                post(new Runnable() {
                                    @Override
                                    public void run() {
                                        if (parseDataDialog != null && parseDataDialog.isShowing()) {
                                            parseDataDialog.dismiss();
                                        }
                                        pointFileManageAdapter.updateDatas(totalFilePointFolderData);
                                    }
                                });
                                isUpdatingFile.set(false);
                            }
                        });
                    }
                }
                break;
            default:
                break;
        }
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
                    if (list != null && list.size() == 1) {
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
                    if (totalFilePointFolderData.get(i1).getLineName().equals(filePointData.getLineNamesDescription())) {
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

    private CustomOperationDialog deletePointDialog;

    private EnterExitTowerHeightSettingDialog enterExitTowerHeightSettingDialog;

    private void showDeleteCheckDialog() {
        if (deletePointDialog == null) {
            deletePointDialog = new CustomOperationDialog(getContext(), (int) getResources().getDimension(R.dimen.dp_400), (int) getResources().getDimension(R.dimen.uxsdk_150_dp), "确定删除", "确定删除所选线路所包含的全部航迹文件？", "确认", "取消", "", new CustomOperationDialog.onDialogButtonClickCallback() {
                @Override
                public void onPositiveClick() {
                    deletePointData();
                }

                @Override
                public void onNeutralClick() {

                }

                @Override
                public void onNegativeClick() {

                }
            });
        }
        if (deletePointDialog.isShowing()) {
            deletePointDialog.dismiss();
        }
        deletePointDialog.show();
    }

    private void showChoseTowerDialog() {
        FileUtil.printLongText(TAG, "showChoseTowerDialog" + GsonUtil.getJsonString(totalFilePointFolderData));

        if (totalFilePointFolderData.isEmpty()) {
            ToastUtils.setResultToToast("未找到航迹文件，请先导入");
            return;
        }

        TowerSelectDialog towerSelectDialog = new TowerSelectDialog(getContext(), (int) getResources().getDimension(R.dimen.uxsdk_800_dp), (int) getResources().getDimension(R.dimen.uxsdk_400_dp), totalFilePointFolderData, new TowerSelectDialog.TowerSelectCallBack() {
            @Override
            public void selectCallBack(List<TowerPointData> selectTowers, int choseMode) {
                //计算每个塔的航线最高点并设置每个塔的进出塔高度
                showWaypointSettingDialog(selectTowers, choseMode);
            }
        });
        towerSelectDialog.show();
    }

    private void deletePointData() {
        List<FilePointData> chosenFilePointDataList = pointFileManageAdapter.getChosenFilePointDataList();
        if (chosenFilePointDataList == null || chosenFilePointDataList.isEmpty()) {
            ToastUtils.setResultToToast("请先选择航迹文件");
        } else {
            try {
                for (FilePointData filePointData : chosenFilePointDataList) {
                    if (filePointData.pointFilePath != null) {
                        FileUtil.deletePath(filePointData.pointFilePath);
                    }
                    totalFilePointData.remove(filePointData);
                }
                updatePointFileFolderData();
            } catch (Exception e) {
                e.printStackTrace();
            }
            post(new Runnable() {
                @Override
                public void run() {
                    pointFileManageAdapter.updateDatas(totalFilePointFolderData);
                }
            });

        }
    }

    private void showMapTowers(List<FilePointFolderData> filePointFolderDataList, int position) {
        if (filePointFolderDataList.size() == 0 || (filePointFolderDataList.size() <= position)) {
            getTaskParent().clearChosenTower();
            return;
        }
        towerPointData.clear();
        List<FilePointData> filePointDataList = filePointFolderDataList.get(position).getDataList();
        for (int i = 0; i < filePointDataList.size(); i++) {
            towerPointData.addAll(filePointDataList.get(i).dataList);
        }
        if (!towerPointData.isEmpty()) {
            getTaskParent().showChosenTower(towerPointData);
        }
    }



    private void showOnlyOneTower(List<TowerPointData> towerPointData) {
        if (!towerPointData.isEmpty()) {
            getTaskParent().showChosenTower(towerPointData);
        }
    }

    private void showWaypointSettingDialog(List<TowerPointData> selectTowers, int mode) {
        FileUtil.printLongText(TAG, "showWaypointSettingDialog" + GsonUtil.getJsonString(selectTowers));
        if (enterExitTowerHeightSettingDialog == null) {
            enterExitTowerHeightSettingDialog = new EnterExitTowerHeightSettingDialog(getContext(), () -> {
                updateData(false);
                return null;
            });
        }
        if (!enterExitTowerHeightSettingDialog.isShowing()) {
            enterExitTowerHeightSettingDialog.initDataList(selectTowers, mode);
            enterExitTowerHeightSettingDialog.show();
        }
    }
}