package com.airia.drone.ui.flightpath.activity;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import androidx.appcompat.widget.SearchView;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.airia.drone.R;
import com.airia.drone.application.App;
import com.airia.drone.ui.activity.BaseActivity;
import com.airia.drone.ui.adapter.SpacesItemDecoration;
import com.airia.drone.ui.dialog.LoadingDialog;
import com.airia.drone.ui.flightpath.adapter.PointFileMapAdapter;
import com.fczw.aipatrol.data.FilePointData;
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
public class PointFileManageActivity extends BaseActivity {

    private RecyclerView rcv_point_file_map;
    private SearchView sv_point_file_filter;
    private TextView tv_point_file_manage_back;
    private Button btn_delete_point_file, btn_load_point_file;

    private PointFileMapAdapter pointFileMapAdapter;
    private AtomicBoolean isUpdatingFile = new AtomicBoolean(false);
    private LoadingDialog loadingDialog;

    private List<FilePointData> totalFilePointData = new ArrayList<>();


    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_point_file_manage);

        tv_point_file_manage_back = findViewById(R.id.tv_point_file_manage_back);
        tv_point_file_manage_back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onBackPressed();
            }
        });

        pointFileMapAdapter = new PointFileMapAdapter(totalFilePointData,
                PointFileManageActivity.this,
                new PointFileMapAdapter.PointFileMapAdapterCallback() {
                    @Override
                    public void onAdd() {
                        startActivityForResult(new Intent(PointFileManageActivity.this,
                                ChooseFileActivity.class), 3);
                    }

                    @Override
                    public void modeChange(boolean b) {
                        btn_delete_point_file.setVisibility(b ? View.VISIBLE : View.GONE);
                        btn_load_point_file.setVisibility(b ? View.VISIBLE : View.GONE);
                    }
                });
        rcv_point_file_map = findViewById(R.id.rcv_point_file_map);
        rcv_point_file_map.addItemDecoration(new SpacesItemDecoration(20));
        rcv_point_file_map.setLayoutManager(new GridLayoutManager(
                PointFileManageActivity.this, 2, GridLayoutManager.VERTICAL, false));
        rcv_point_file_map.setAdapter(pointFileMapAdapter);
        sv_point_file_filter = findViewById(R.id.sv_point_file_filter);
        sv_point_file_filter.setFocusable(false);
        sv_point_file_filter.clearFocus();
        sv_point_file_filter.setOnQueryTextListener(new SearchView.OnQueryTextListener() {
            @Override
            public boolean onQueryTextSubmit(String query) {

                List<FilePointData> searchedFilePointDatas = new ArrayList<>();
                for (FilePointData filePointData : totalFilePointData) {
                    if (filePointData.fit(query)) {
                        searchedFilePointDatas.add(filePointData);
                    }
                }
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        pointFileMapAdapter.updateDatas(searchedFilePointDatas);
                    }
                });

                return false;
            }

            @Override
            public boolean onQueryTextChange(String newText) {
                if (TextUtils.isEmpty(newText)) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            pointFileMapAdapter.updateDatas(totalFilePointData);
                        }
                    });
                }
                return false;
            }
        });

        btn_delete_point_file = findViewById(R.id.btn_delete_point_file);
        btn_delete_point_file.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {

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
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            pointFileMapAdapter.updateDatas(totalFilePointData);
                        }
                    });

                }
            }
        });

        btn_load_point_file = findViewById(R.id.btn_load_point_file);
        btn_load_point_file.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                List<FilePointData> chosedFilePointDatas = pointFileMapAdapter.getChosedFilePointDatas();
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
                finish();
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        sv_point_file_filter.clearFocus();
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
                            loadingDialog = new LoadingDialog.Builder(PointFileManageActivity.this)
                                    .setMessage("加载航迹文件中...")
                                    .setCancelable(true)//返回键是否可点击
                                    .setCancelOutside(false).create();
                            loadingDialog.show();
                        }
                    });
                    updatePointFileDatas();
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (loadingDialog != null) {
                                loadingDialog.dismiss();
                            }
                            pointFileMapAdapter.updateDatas(totalFilePointData);
                        }
                    });
                    isUpdatingFile.set(false);
                }
            });
        }
    }

    @Override
    protected void onDestroy() {
        if (loadingDialog != null && loadingDialog.isShowing()) {
            loadingDialog.dismiss();
        }
        if (totalFilePointData != null) {
            totalFilePointData.clear();
        }
        loadingDialog = null;
        pointFileMapAdapter.onDestroy();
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
                                runOnUiThread(new Runnable() {
                                    @Override
                                    public void run() {
                                        if (loadingDialog != null && loadingDialog.isShowing()) {
                                            loadingDialog.dismiss();
                                        }
                                        loadingDialog = new LoadingDialog.Builder(PointFileManageActivity.this)
                                                .setMessage("加载航迹文件中...")
                                                .setCancelable(true)//返回键是否可点击
                                                .setCancelOutside(false).create();
                                        loadingDialog.show();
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
                                runOnUiThread(new Runnable() {
                                    @Override
                                    public void run() {
                                        if (loadingDialog != null) {
                                            loadingDialog.dismiss();
                                        }
                                        pointFileMapAdapter.updateDatas(totalFilePointData);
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
}