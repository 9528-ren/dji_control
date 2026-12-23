package com.airia.drone.ui.flightpath.fragment;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentResultListener;
import androidx.recyclerview.widget.GridLayoutManager;

import com.airia.drone.application.App;
import com.airia.drone.databinding.FragmentPointFileTowerBinding;
import com.airia.drone.ui.adapter.SpacesItemDecoration;
import com.airia.drone.ui.flightpath.activity.ChooseFileActivity;
import com.airia.drone.ui.flightpath.adapter.PointFileMapAdapter;
import com.airia.drone.ui.flightpath.data.PointFileUIChangeEvent;
import com.fczw.aipatrol.data.FilePointData;
import com.fczw.aipatrol.data.TowerPointData;
import com.fczw.aipatrol.data.status.SceneMode;
import com.fczw.aipatrol.util.AiriaThreadPoolManager;
import com.fczw.aipatrol.util.FileUtil;
import com.fczw.aipatrol.util.GsonUtil;
import com.fczw.aipatrol.util.ToastUtils;
import com.fczw.aipatrol.util.TowerFileParser;
import com.tencent.mars.xlog.Log;

import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public class PointFileTowerFragment extends PointFileBaseFragment {
    private FragmentPointFileTowerBinding binding;
    private PointFileMapAdapter pointFileMapAdapter;
    private List<FilePointData> totalFilePointData = new ArrayList<>();

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getParentFragmentManager().setFragmentResultListener(getEVENT_MSG_TYPE_SHOW_TOWER(), this, new FragmentResultListener() {
            @Override
            public void onFragmentResult(@NonNull String requestKey, @NonNull Bundle result) {
                Log.i(getTAG(), "onFragmentResult :" + requestKey + " result:" + result);
                setCurrentGroupName(result.getString(getKEY_GROUP_NAME()));
                setCurrentRouteName(result.getString(getKEY_ROUTE_NAME()));
            }
        });
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = FragmentPointFileTowerBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        initView();
    }

    private void initView() {
        pointFileMapAdapter = new PointFileMapAdapter(totalFilePointData, getContext(),
                new PointFileMapAdapter.PointFileMapAdapterCallback() {
                    @Override
                    public void onAdd() {
                        startActivityForResult(new Intent(getContext(), ChooseFileActivity.class), getCHOOSE_FILE_REQUEST_CODE());
                    }

                    @Override
                    public void modeChange(boolean b) {
                        binding.btnDeletePointFile.setVisibility(b ? View.VISIBLE : View.GONE);
                    }
                });
        binding.rcvPointFileMap.addItemDecoration(new SpacesItemDecoration(30));
        binding.rcvPointFileMap.setLayoutManager(new GridLayoutManager(getContext(), 2, GridLayoutManager.VERTICAL, false));
        binding.rcvPointFileMap.setAdapter(pointFileMapAdapter);
        binding.btnDeletePointFile.setOnClickListener(v -> {
            List<FilePointData> chosedFilePointDatas = pointFileMapAdapter.getChosedFilePointDatas();
            if (chosedFilePointDatas == null || chosedFilePointDatas.isEmpty()) {
                ToastUtils.setResultToToast("请先选择航迹文件");
            } else {
                PointFileUIChangeEvent pointFileUIChangeEvent = new PointFileUIChangeEvent();
                pointFileUIChangeEvent.setType(getEVENT_MSG_TYPE_DELETE());
                pointFileUIChangeEvent.setGroupName(getCurrentGroupName());
                pointFileUIChangeEvent.setRouteName(getCurrentRouteName());
                showDeleteDialog("确定删除所选航迹文件？", pointFileUIChangeEvent);
            }
        });
    }

    private void deletePointFiles() {
        List<FilePointData> chosedFilePointDatas = pointFileMapAdapter.getChosedFilePointDatas();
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
                    pointFileMapAdapter.updateDatas(totalFilePointData);
                    ToastUtils.setResultToToast("删除成功");
                    App.getInstance().initLocalFlightData();
                }
            });

        }
    }

    @Override
    public void onResume() {
        super.onResume();
        initData();
    }

    private void initData() {
        AiriaThreadPoolManager.execute(new Runnable() {
            @Override
            public void run() {
                updatePointFileDatas();
                post(() -> pointFileMapAdapter.updateDatas(totalFilePointData));
            }
        });
    }

    private void updatePointFileDatas() {
        totalFilePointData.clear();
        String currentParentPath = App.getInstance().getPointFolderPath() + getCurrentGroupName() + "/" + getCurrentRouteName() + "/";
        if ("record".equals(getCurrentGroupName())) {
            if (App.getInstance().getLoginUserDetailData().sceneId == SceneMode.SCENE_MODE_SD.sceneId) {
                currentParentPath = App.getInstance().getPointFolderPath() + getCurrentGroupName() + "/输电/" + getCurrentRouteName() + "/";

            } else if (App.getInstance().getLoginUserDetailData().sceneId == SceneMode.SCENE_MODE_PD.sceneId) {
                currentParentPath = App.getInstance().getPointFolderPath() + getCurrentGroupName() + "/配电/" + getCurrentRouteName() + "/";
            }
        } else {
            currentParentPath = App.getInstance().getPointFolderPath() + getCurrentGroupName() + "/" + getCurrentRouteName() + "/";
        }
        Log.i(getTAG(), "updatePointFileDatas currentParentPath:" + currentParentPath);
        List<File> localFiles = FileUtil.getChildFilesOfFile(currentParentPath);
        for (File file : localFiles) {
            if (file.getName().contains(".trl")) {
                try {
                    String parentPath = file.getParentFile().getAbsolutePath();
                    if (!parentPath.endsWith("/")) {
                        parentPath = parentPath + "/";
                    }
                    List<TowerPointData> list = TowerFileParser.parseTrl(file);
                    if (list.size() == 1) {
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
            totalFilePointData.sort(new Comparator<FilePointData>() {
                @Override
                public int compare(FilePointData o1, FilePointData o2) {
                    if (o1.pointFilePath == null && o2.pointFilePath != null) {
                        return -1;
                    } else if (o1.pointFilePath == null) {
                        return 0;
                    } else if (o2.pointFilePath == null) {
                        return 1;
                    }
                    return o1.pointFilePath.compareTo(o2.pointFilePath);
                }
            });
        } catch (Exception e) {
            e.printStackTrace();
        }
        FileUtil.printLongText(getTAG(), "updatePointFileDatas totalFilePointData:" + totalFilePointData);
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden) {
            initData();
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding.rcvPointFileMap.removeAllViews();
        binding = null;
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onDataReceived(PointFileUIChangeEvent pointFileUIChangeEvent) {
        Log.d(getTAG(), "onDataReceived :" + pointFileUIChangeEvent);
        if (getEVENT_MSG_TYPE_SEARCH().equals(pointFileUIChangeEvent.getType())) {
            String filterStr = pointFileUIChangeEvent.getSearchName();
            if (TextUtils.isEmpty(filterStr)) {
                post(() -> pointFileMapAdapter.updateDatas(totalFilePointData));
            } else {
                filterListData(filterStr);
            }
        }

        if (getEVENT_MSG_TYPE_DELETE().equals(pointFileUIChangeEvent.getType())) {
            if (pointFileUIChangeEvent.getGroupName() != null && pointFileUIChangeEvent.getRouteName() != null) {
                deletePointFiles();
            }
        }
    }

    private void filterListData(String filterStr) {
        List<FilePointData> searchedFilePointDatas = new ArrayList<>();
        for (FilePointData filePointData : totalFilePointData) {
            if (filePointData.fit(filterStr)) {
                searchedFilePointDatas.add(filePointData);
            }
        }
        post(() -> pointFileMapAdapter.updateDatas(searchedFilePointDatas));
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
                            String currentParentPath = App.getInstance().getPointFolderPath() + getCurrentGroupName() + "/" + getCurrentRouteName() + "/";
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
                                String newFilePath = currentParentPath + chosenFile.getName();
                                FileUtil.copyFile(chosenFile.getAbsolutePath(), newFilePath);
                            }
                            updatePointFileDatas();
                            post(() -> {
                                pointFileMapAdapter.updateDatas(totalFilePointData);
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
