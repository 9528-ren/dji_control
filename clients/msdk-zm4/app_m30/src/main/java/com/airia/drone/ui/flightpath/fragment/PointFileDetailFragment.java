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
import com.airia.drone.databinding.FragmentPointFileDetailBinding;
import com.airia.drone.ui.dialog.CustomOperationDialog;
import com.airia.drone.ui.dialog.DataDialogUtil;
import com.airia.drone.ui.flightpath.activity.ChooseFileActivity;
import com.airia.drone.ui.flightpath.adapter.PointFileDetailAdapter;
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


public class PointFileDetailFragment extends BaseFragment {
    private static final String TAG = "Patrol@PointFile@PointFileDetailFragment";
    private PointFileDetailAdapter pointFileDetailAdapter;
    private AtomicBoolean isUpdatingFile = new AtomicBoolean(false);
    private FilePointFolderData filePointFolderData;
    private List<FilePointData> totalFilePointData = new ArrayList<>();
    private List<TowerPointData> towerPointData = new ArrayList<>();
    private FragmentPointFileDetailBinding binding;

    public static PointFileDetailFragment newInstance(FilePointFolderData data) {
        PointFileDetailFragment fragment = new PointFileDetailFragment();
        fragment.setFilePointFolderData(data);
        return fragment;
    }

    public void setFilePointFolderData(FilePointFolderData filePointFolderData) {
        this.filePointFolderData = filePointFolderData;
        if (filePointFolderData != null) {
            totalFilePointData = filePointFolderData.dataList;
        }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = FragmentPointFileDetailBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        initData();
    }

    public void initData() {
        binding.ivPointFileDetailBack.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                getTaskParent().showPointFileManageFragment();
            }
        });
        String name = filePointFolderData.lineName + "(" + totalFilePointData.size() + ")";
        binding.tvPointFileDetailName.setText(name);
        pointFileDetailAdapter = new PointFileDetailAdapter(totalFilePointData, getTaskParent(),
                new PointFileDetailAdapter.PointFileDetailAdapterCallback() {
                    @Override
                    public void onAdd() {
                        startActivityForResult(new Intent(getContext(), ChooseFileActivity.class), 3);
                    }

                    @Override
                    public void modeChange(boolean b) {
                        binding.btnDeletePointFile.setVisibility(b ? View.VISIBLE : View.GONE);
//                        binding.btnLoadPointFile.setVisibility(b ? View.VISIBLE : View.GONE);
                    }
                });
        binding.rcvPointFileDetail.setLayoutManager(new LinearLayoutManager(getContext(), RecyclerView.VERTICAL, false));
        binding.rcvPointFileDetail.setAdapter(pointFileDetailAdapter);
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
                List<FilePointData> searchedFilePointDatas = new ArrayList<>();
                for (FilePointData filePointFolderData : totalFilePointData) {
                    if (filePointFolderData.getNamesDescription().contains(filterStr)) {
                        searchedFilePointDatas.add(filePointFolderData);
                    }
                }
                post(new Runnable() {
                    @Override
                    public void run() {
                        pointFileDetailAdapter.updateDatas(searchedFilePointDatas);
                    }
                });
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
                List<FilePointData> chosedFilePointDatas = pointFileDetailAdapter.getChosenFilePointDataList();
                List<TowerPointData> towerPointDataList = new ArrayList<>();
                for (FilePointData chosedFilePointData : chosedFilePointDatas) {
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
        showMapTowers();
    }

    @Override
    public void onDestroy() {
        DataDialogUtil.dismissDataDialog();
        if (totalFilePointData != null) {
            totalFilePointData.clear();
        }
        if (towerPointData != null) {
            towerPointData.clear();
        }
        pointFileDetailAdapter.onDestroy();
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
                    if (isUpdatingFile.compareAndSet(false, true)) {
                        AiriaThreadPoolManager.execute(new Runnable() {
                            @Override
                            public void run() {
                                post(new Runnable() {
                                    @Override
                                    public void run() {
                                        DataDialogUtil.dismissDataDialog();
                                        DataDialogUtil.showDataDialog(getTaskParent(), "加载航迹文件中...");
                                    }
                                });
                                List<File> chosenFiles = new ArrayList<>();
                                for (String path : pathList) {
                                    chosenFiles.addAll(FileUtil.getChildFilesOfFile(path));
                                }
                                List<File> localFiles = FileUtil.getChildFilesOfFile(App.getInstance().getPointFolderPath());
                                for (int i = 0; i < chosenFiles.size(); i++) {
                                    File chosenFile = chosenFiles.get(i);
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
                                        DataDialogUtil.dismissDataDialog();
                                        pointFileDetailAdapter.updateDatas(totalFilePointData);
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
    }

    private CustomOperationDialog deletePointDialog;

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

    private void deletePointData() {
        List<FilePointData> chosedFilePointDatas = pointFileDetailAdapter.getChosenFilePointDataList();
        if (chosedFilePointDatas == null || chosedFilePointDatas.isEmpty()) {
            ToastUtils.setResultToToast("请先选择航迹文件");
        } else {
            try {
                for (FilePointData filePointData : chosedFilePointDatas) {
                    if (filePointData.pointFilePath != null) {
                        try {
                            new File(filePointData.pointFilePath).delete();
                        } catch (Exception e) {
                            e.printStackTrace();
                        }
                    }
                    totalFilePointData.remove(filePointData);
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
            post(new Runnable() {
                @Override
                public void run() {
                    pointFileDetailAdapter.updateDatas(totalFilePointData);
                }
            });
        }
    }

    private void showMapTowers() {
        towerPointData.clear();
        for (int i = 0; i < totalFilePointData.size(); i++) {
            towerPointData.addAll(totalFilePointData.get(i).dataList);
        }
        if (!towerPointData.isEmpty()) {
            getTaskParent().showChosenTower(towerPointData);
        }
    }
}