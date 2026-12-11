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
import com.airia.drone.databinding.FragmentPointFileRouteBinding;
import com.airia.drone.ui.adapter.SpacesItemDecoration;
import com.airia.drone.ui.flightpath.activity.ChooseFileActivity;
import com.airia.drone.ui.flightpath.adapter.PointFileRouteAdapter;
import com.airia.drone.ui.flightpath.data.PointFileUIChangeEvent;
import com.fczw.aipatrol.data.status.SceneMode;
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

public class PointFileRouteFragment extends PointFileBaseFragment {
    private FragmentPointFileRouteBinding binding;
    private List<String> routeDirectoryNames = new ArrayList<>();
    private PointFileRouteAdapter pointFileRouteAdapter;
    private String currentParentPath;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getParentFragmentManager().setFragmentResultListener(getEVENT_MSG_TYPE_SHOW_ROUTE(), this, new FragmentResultListener() {
            @Override
            public void onFragmentResult(@NonNull String requestKey, @NonNull Bundle result) {
                Log.i(getTAG(), "onFragmentResult :" + requestKey + " result:" + result);
                setCurrentGroupName(result.getString(getKEY_GROUP_NAME()));
            }
        });
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = FragmentPointFileRouteBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        initView();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden) {
            refreshRouteNames();
        }
    }

    private void initView() {
        pointFileRouteAdapter = new PointFileRouteAdapter(routeDirectoryNames, getContext(), new PointFileRouteAdapter.PointFileRouteAdapterCallback() {
            @Override
            public void onAdd() {
                startActivityForResult(new Intent(getContext(), ChooseFileActivity.class), getCHOOSE_FILE_REQUEST_CODE());
            }

            @Override
            public void onClick(String name) {
                setCurrentRouteName(name);
                PointFileUIChangeEvent pointFileUIChangeEvent = new PointFileUIChangeEvent();
                pointFileUIChangeEvent.setGroupName(getCurrentGroupName());
                pointFileUIChangeEvent.setRouteName(getCurrentRouteName());
                pointFileUIChangeEvent.setType(getEVENT_MSG_TYPE_SHOW_TOWER());
                EventBus.getDefault().post(pointFileUIChangeEvent);
                Bundle result = new Bundle();
                result.putString(getKEY_GROUP_NAME(), getCurrentGroupName());
                result.putString(getKEY_ROUTE_NAME(), name);
                getParentFragmentManager().setFragmentResult(getEVENT_MSG_TYPE_SHOW_TOWER(), result);

            }

            @Override
            public void modeChange(boolean b) {
                binding.btnDeletePointFile.setVisibility(b ? View.VISIBLE : View.GONE);
            }
        });
        binding.rvPointFileRoute.addItemDecoration(new SpacesItemDecoration(30));
        binding.rvPointFileRoute.setLayoutManager(new GridLayoutManager(getContext(), 4, GridLayoutManager.VERTICAL, false));
        binding.rvPointFileRoute.setAdapter(pointFileRouteAdapter);
        binding.btnDeletePointFile.setOnClickListener(v -> {
            List<String> chosenRouteDatas = pointFileRouteAdapter.getChosenRouteDatas();
            if (chosenRouteDatas == null || chosenRouteDatas.isEmpty()) {
                ToastUtils.setResultToToast("请先选择航线");
            } else {
                PointFileUIChangeEvent pointFileUIChangeEvent = new PointFileUIChangeEvent();
                pointFileUIChangeEvent.setType(getEVENT_MSG_TYPE_DELETE());
                pointFileUIChangeEvent.setGroupName(getCurrentGroupName());
                showDeleteDialog("确定删除所选航线及航线下的航迹文件？", pointFileUIChangeEvent);

            }
        });
    }

    private void initData() {
        refreshRouteNames();
    }

    private void deleteRoutes() {
        List<String> chosenRouteDatas = pointFileRouteAdapter.getChosenRouteDatas();
        if (chosenRouteDatas == null || chosenRouteDatas.isEmpty()) {
            ToastUtils.setResultToToast("请先选择航线");
        } else {
            try {
                for (String routeData : chosenRouteDatas) {
                    if (routeData != null) {
                        try {
                            FileUtil.deleteDirWithFile(new File(currentParentPath + "/" + routeData));
                        } catch (Exception e) {
                            e.printStackTrace();
                        }
                    }
                    routeDirectoryNames.remove(routeData);
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
            post(() -> {
                pointFileRouteAdapter.updateDatas(routeDirectoryNames);
                ToastUtils.setResultToToast("删除成功");
                App.getInstance().initLocalFlightData();
            });

        }
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshRouteNames();
        pointFileRouteAdapter.updateDatas(routeDirectoryNames);
    }

    private void refreshRouteNames() {
        Log.i(getTAG(), "refreshRouteNames currentGroupName:" + getCurrentGroupName());
        File groupFile = null;
        if ("record".equals(getCurrentGroupName())) {
            if (App.getInstance().getLoginUserDetailData().sceneId == SceneMode.SCENE_MODE_SD.sceneId) {
                groupFile = new File(App.getInstance().getPointFolderPath() + getCurrentGroupName() + "/输电/");

            } else if (App.getInstance().getLoginUserDetailData().sceneId == SceneMode.SCENE_MODE_PD.sceneId) {
                groupFile = new File(App.getInstance().getPointFolderPath() + getCurrentGroupName() + "/配电/");

            }
        } else {
            groupFile = new File(App.getInstance().getPointFolderPath() + getCurrentGroupName() + "/");
        }
        Log.i(getTAG(), "refreshRouteNames groupFile:" + groupFile);
        if (groupFile != null) {
            currentParentPath = groupFile.getAbsolutePath();
            File[] routeFiles = groupFile.listFiles();
            FileUtil.printLongText(getTAG(), "refreshRouteNames All:" + Arrays.toString(routeFiles));
            routeDirectoryNames.clear();
            if (routeFiles != null) {
                for (File routeFile : routeFiles) {
                    Log.i(getTAG(), "refreshRouteNames :" + routeFile.getName());
                    if (routeFile.isDirectory() && routeFile.getName().endsWith("线")) {
                        routeDirectoryNames.add(routeFile.getName());
                    }
                }
                post(() -> pointFileRouteAdapter.updateDatas(routeDirectoryNames));
            }
        }
        FileUtil.printLongText(getTAG(), "refreshRouteNames result:" + routeDirectoryNames.toString());
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding.rvPointFileRoute.removeAllViews();
        binding = null;
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onDataReceived(PointFileUIChangeEvent pointFileUIChangeEvent) {
        Log.d(getTAG(), "onDataReceived :" + pointFileUIChangeEvent);
        if (getEVENT_MSG_TYPE_SEARCH().equals(pointFileUIChangeEvent.getType())) {
            String filterStr = pointFileUIChangeEvent.getSearchName();
            if (TextUtils.isEmpty(filterStr)) {
                post(() -> pointFileRouteAdapter.updateDatas(routeDirectoryNames));
            } else {
                filterListData(filterStr);
            }
        }
        if (getEVENT_MSG_TYPE_DELETE().equals(pointFileUIChangeEvent.getType())) {
            if (pointFileUIChangeEvent.getGroupName() != null && pointFileUIChangeEvent.getRouteName() == null) {
                deleteRoutes();
            }
        }
    }

    private void filterListData(String filterStr) {
        List<String> filterList = new ArrayList<>();
        for (String routeName : routeDirectoryNames) {
            if (!TextUtils.isEmpty(routeName) && routeName.contains(filterStr)) {
                filterList.add(routeName);
            }
        }
        post(() -> pointFileRouteAdapter.updateDatas(filterList));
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
                            if ("record".equals(getCurrentGroupName())) {
                                if (App.getInstance().getLoginUserDetailData().sceneId == SceneMode.SCENE_MODE_SD.sceneId) {
                                    currentParentPath = App.getInstance().getPointFolderPath() + getCurrentGroupName() + "/输电/";

                                } else if (App.getInstance().getLoginUserDetailData().sceneId == SceneMode.SCENE_MODE_PD.sceneId) {
                                    currentParentPath = App.getInstance().getPointFolderPath() + getCurrentGroupName() + "/配电/";

                                }
                            }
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
                            refreshRouteNames();
                            post(() -> {
                                pointFileRouteAdapter.updateDatas(routeDirectoryNames);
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
