package com.airia.drone.ui.flightpath.fragment;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.GridLayoutManager;

import com.airia.drone.application.App;
import com.airia.drone.databinding.FragmentPointFileGroupBinding;
import com.airia.drone.ui.adapter.SpacesItemDecoration;
import com.airia.drone.ui.flightpath.adapter.PointFileGroupAdapter;
import com.airia.drone.ui.flightpath.data.PointFileUIChangeEvent;
import com.fczw.aipatrol.util.AiriaThreadPoolManager;
import com.fczw.aipatrol.util.FileUtil;
import com.fczw.aipatrol.util.ToastUtils;
import com.tencent.mars.xlog.Log;

import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class PointFileGroupFragment extends PointFileBaseFragment {
    private FragmentPointFileGroupBinding binding;
    private PointFileGroupAdapter pointFileGroupAdapter;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = FragmentPointFileGroupBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        initView();
        initData();
    }

    private void initView() {
        pointFileGroupAdapter = new PointFileGroupAdapter(getGroupDirectoryNames(), getContext(), new PointFileGroupAdapter.PointFileGroupAdapterCallback() {
            @Override
            public void onAdd() {
                showSelectGroupDialog();
            }

            @Override
            public void onClick(String name) {
                Log.i(getTAG(), "onClick :" + name);
                setCurrentGroupName(name);
                PointFileUIChangeEvent pointFileUIChangeEvent = new PointFileUIChangeEvent();
                pointFileUIChangeEvent.setGroupName(getCurrentGroupName());
                pointFileUIChangeEvent.setType(getEVENT_MSG_TYPE_SHOW_ROUTE());
                EventBus.getDefault().post(pointFileUIChangeEvent);
                Bundle result = new Bundle();
                result.putString(getKEY_GROUP_NAME(), name);
                getParentFragmentManager().setFragmentResult(getEVENT_MSG_TYPE_SHOW_ROUTE(), result);
            }

            @Override
            public void modeChange(boolean b) {
                binding.btnDeletePointFile.setVisibility(b ? View.VISIBLE : View.GONE);
            }
        });
        binding.rvPointFileGroup.addItemDecoration(new SpacesItemDecoration(30));
        binding.rvPointFileGroup.setLayoutManager(new GridLayoutManager(getContext(), 3, GridLayoutManager.VERTICAL, false));
        binding.rvPointFileGroup.setAdapter(pointFileGroupAdapter);
        binding.btnDeletePointFile.setOnClickListener(v -> {
            List<String> chosenGroupDatas = pointFileGroupAdapter.getChosenGroupDatas();
            if (chosenGroupDatas == null || chosenGroupDatas.isEmpty()) {
                ToastUtils.setResultToToast("请先选择分组");
                return;
            }
            PointFileUIChangeEvent pointFileUIChangeEvent = new PointFileUIChangeEvent();
            pointFileUIChangeEvent.setType(getEVENT_MSG_TYPE_DELETE());
            showDeleteDialog("确定删除所选分组及分组内的航线？", pointFileUIChangeEvent);
        });
    }

    private void deleteGroups() {
        List<String> chosenGroupDatas = pointFileGroupAdapter.getChosenGroupDatas();
        if (chosenGroupDatas == null || chosenGroupDatas.isEmpty()) {
            ToastUtils.setResultToToast("请先选择分组");
        } else {
            try {
                for (String groupData : chosenGroupDatas) {
                    if (groupData != null) {
                        try {
                            FileUtil.deleteDirWithFile(new File(App.getInstance().getPointFolderPath() + groupData));
                        } catch (Exception e) {
                            e.printStackTrace();
                        }
                    }
                    getGroupDirectoryNames().remove(groupData);
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
            post(() -> {
                pointFileGroupAdapter.updateDatas(getGroupDirectoryNames());
                ToastUtils.setResultToToast("删除成功");
                App.getInstance().initLocalFlightData();
            });
        }

    }

    private void initData() {
        refreshGroupNames();
    }

    private void refreshGroupNames() {
        File pointFile = new File(App.getInstance().getPointFolderPath());
        File[] groupFiles = pointFile.listFiles();
        FileUtil.printLongText(getTAG(), "refreshGroupNames All:" + Arrays.toString(groupFiles));
        getGroupDirectoryNames().clear();
        if (groupFiles != null) {
            for (File groupFile : groupFiles) {
                if (groupFile.isDirectory() && !groupFile.getName().contains("线")) {
                    getGroupDirectoryNames().add(groupFile.getName());
                }
            }
            post(() -> pointFileGroupAdapter.updateDatas(getGroupDirectoryNames()));
        }
        FileUtil.printLongText(getTAG(), "refreshGroupNames result:" + getGroupDirectoryNames());
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding.rvPointFileGroup.removeAllViews();
        binding = null;
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden) {
            refreshGroupNames();
        }
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onDataReceived(PointFileUIChangeEvent pointFileUIChangeEvent) {
        Log.d(getTAG(), "onDataReceived :" + pointFileUIChangeEvent);
        if (getEVENT_MSG_TYPE_CREATE_GROUP().equals(pointFileUIChangeEvent.getType())) {
            refreshGroupNames();
        }
        if (getEVENT_MSG_TYPE_SEARCH().equals(pointFileUIChangeEvent.getType())) {
            String filterStr = pointFileUIChangeEvent.getSearchName();
            if (TextUtils.isEmpty(filterStr)) {
                post(() -> pointFileGroupAdapter.updateDatas(getGroupDirectoryNames()));
            } else {
                filterListData(filterStr);
            }
        }
        if (getEVENT_MSG_TYPE_DELETE().equals(pointFileUIChangeEvent.getType())) {
            if (pointFileUIChangeEvent.getGroupName() == null) {
                deleteGroups();
            }
        }
    }

    private void filterListData(String filterStr) {
        List<String> filterList = new ArrayList<>();
        for (String groupName : getGroupDirectoryNames()) {
            if (!TextUtils.isEmpty(groupName) && groupName.contains(filterStr)) {
                filterList.add(groupName);
            }
        }
        post(() -> pointFileGroupAdapter.updateDatas(filterList));
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        Log.i(getTAG(), "onActivityResult requestCode:" + requestCode + ";resultCode:" + resultCode);
        if (requestCode == getCHOOSE_FILE_REQUEST_CODE() && resultCode == 3 && data != null) {
            List<String> pathList = data.getStringArrayListExtra("SELECTPATH");
            Log.i(getTAG(), "onActivityResult 选择的文件夹路经 " + pathList);
            if (pathList != null && pathList.size() > 0) {
                if (isUpdatingFile().compareAndSet(false, true)) {
                    AiriaThreadPoolManager.execute(new Runnable() {
                        @Override
                        public void run() {
                            List<File> chosenFiles = new ArrayList<>();
                            for (String path : pathList) {
                                chosenFiles.addAll(FileUtil.getChildFilesOfFile(path));
                            }
                            String currentParentPath = App.getInstance().getPointFolderPath() + getCurrentGroupName() + "/";
                            List<File> localFiles = FileUtil.getChildFilesOfFile(currentParentPath);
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
                                    File newParentFile = new File(currentParentPath + parentFile.getName());
                                    newParentFile.mkdirs();
                                    newFilePath = newParentFile.getAbsolutePath() + "/" + chosenFile.getName();
                                } else {
                                    String[] chosenNames = chosenFile.getName().split("线");
                                    if (chosenNames.length > 1) {
                                        String parentName = chosenNames[0] + "线";
                                        File newParentFile = new File(currentParentPath + parentName);
                                        newParentFile.mkdirs();
                                        newFilePath = newParentFile.getAbsolutePath() + "/" + chosenFile.getName();
                                    } else {
                                        newFilePath = currentParentPath + getCurrentGroupName() + "测试线/" + chosenFile.getName();
                                    }
                                }
                                FileUtil.copyFile(chosenFile.getAbsolutePath(), newFilePath);
                            }
                            refreshGroupNames();
                            post(() -> {
                                pointFileGroupAdapter.updateDatas(getGroupDirectoryNames());
                                ToastUtils.setResultToToast("导入成功");
                                App.getInstance().initLocalFlightData();
                            });
                            isUpdatingFile().set(false);
                        }
                    });
                }
            }
        }
    }
}
