package com.airia.drone.ui.adapter;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import cn.maicro.type.MaicroVoice;
import com.airia.drone.R;
import com.airia.drone.application.App;
import com.airia.drone.ui.dialog.LoadingDialog;
import com.airia.drone.ui.dialog.TowerConfirmDialog;
import com.fczw.aipatrol.data.LineTowerDataPack;
import com.fczw.aipatrol.data.LineTowerPhotoInfo;
import com.fczw.aipatrol.data.PhotoFolderTaskInfo;
import com.fczw.aipatrol.data.PointSimpleData;
import com.fczw.aipatrol.data.TaskDataBean;
import com.fczw.aipatrol.data.TowerPointData;
import com.fczw.aipatrol.db.DbRecordUtil;
import com.fczw.aipatrol.db.TaskFinishRecord;
import com.fczw.aipatrol.util.AiriaThreadPoolManager;
import com.fczw.aipatrol.util.AudioPlayer;
import com.fczw.aipatrol.util.FileUtil;
import com.fczw.aipatrol.util.GsonUtil;
import com.fczw.aipatrol.util.ToastUtils;
import com.fczw.aipatrol.util.TowerFileParser;
import com.google.gson.reflect.TypeToken;
import com.tencent.mars.xlog.Log;
import dji.v5.utils.common.JsonUtil;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import static dji.v5.utils.common.ThreadUtil.runOnUiThread;

public class TowerMessageAdapter extends RecyclerView.Adapter<TowerMessageAdapter.TowerMessageViewHolder> {

    private final String TAG = "离线数据操作" + getClass().getSimpleName();
    private List<TowerPointData> dataList = new ArrayList<>();
    private final Context mContext;
    private AlertDialog alert;
    private TowerConfirmDialog towerConfirmDialog;
    private UpdateMessage updateMessage;

    public TowerMessageAdapter(Context mContext, UpdateMessage updateMessage) {
        this.mContext = mContext;
        this.updateMessage = updateMessage;
    }

    public void setData(List<TowerPointData> dataList) {
        this.dataList.clear();
        this.dataList.addAll(dataList);
        notifyDataSetChanged();
    }


    @NonNull
    @Override
    public TowerMessageAdapter.TowerMessageViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(mContext).inflate(R.layout.adapter_tower_data_manage, parent, false);
        return new TowerMessageViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull TowerMessageAdapter.TowerMessageViewHolder holder, int position) {
        TowerPointData towerPointData = dataList.get(position);
        final boolean isChecked = towerPointData.getLastCheck() != null && towerPointData.getLastCheck();
        holder.iv_tower_name_adapter_tower_data_manage.setBackgroundResource(isChecked ? R.mipmap.ic_manual_data_check : R.mipmap.ic_manual_data_uncheck);
        holder.tv_tower_name_adapter_tower_data_manage.setText(towerPointData.getTowerName());

        holder.btn_delete_adapter_tower_data_manage.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                AudioPlayer.playMaicroVoice(mContext, MaicroVoice.alert_delete_points_file);
                ToastUtils.setResultToToast("确定删除？请长按删除按钮!!");
            }
        });
        holder.btn_delete_adapter_tower_data_manage.setOnLongClickListener(view -> {
            if (alert != null && alert.isShowing()) {
                alert.dismiss();
            }
            alert = new AlertDialog.Builder(mContext).setCancelable(false)
                    .setMessage("确定删除杆塔" + towerPointData.getTowerName() + " ？")
                    .setPositiveButton("确认", new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface dialog, int which) {
                            Log.e(TAG, "强制删除" + towerPointData.getLineName() + towerPointData.getTowerName());
                            Log.w(TAG, "强制删除的航迹内容" + GsonUtil.getJsonString(towerPointData));
                            if (!TextUtils.isEmpty(towerPointData.getTowerFile())) {
                                try {
                                    File file = new File(towerPointData.getTowerFile());
                                    File parentFile = file.getParentFile();
                                    Log.e(TAG, "强制删除" + towerPointData.getTowerFile());
                                    boolean b = file.delete();
                                    Log.e(TAG, "强制删除航迹文件" + (b ? "成功" : "失败"));
                                    if (parentFile.listFiles().length == 0) {
                                        parentFile.delete();
                                    }
                                } catch (Exception e) {
                                    e.printStackTrace();
                                }
                            }

                            dataList.remove(holder.getAdapterPosition());
                            notifyDataSetChanged();
                            if (updateMessage != null) {
                                updateMessage.deleteHangjiFile(dataList);
                            }
                            dialog.dismiss();
                        }
                    })
                    .setNegativeButton("取消", new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface dialog, int which) {
                            dialog.dismiss();
                        }
                    })
                    .show();
            return false;
        });
        holder.btn_manage_point_adapter_tower_data_manage.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                if (towerConfirmDialog != null && towerConfirmDialog.isShowing()) {
                    towerConfirmDialog.dismiss();
                }
                towerConfirmDialog = new TowerConfirmDialog(mContext, towerPointData, new TowerConfirmDialog.OnClickCallback() {
                    @Override
                    public void onQuit() {
                        towerConfirmDialog.dismiss();
                    }

                    @Override
                    public void onSave(TowerPointData towerPointData) {
                        if (updateMessage != null) {
                            updateMessage.updateMessage(holder.getAdapterPosition(), towerPointData);
                        }

                        holder.iv_tower_name_adapter_tower_data_manage.post(() -> {
                            holder.iv_tower_name_adapter_tower_data_manage.setBackgroundResource(R.mipmap.ic_manual_data_check);
                            towerConfirmDialog.dismiss();
                        });
                    }

                    @Override
                    public void onSaveFile(TowerPointData preTowerPointData, TowerPointData towerPointData) {
                        updateData(preTowerPointData, towerPointData);

                        holder.iv_tower_name_adapter_tower_data_manage.post(() -> {
                            holder.iv_tower_name_adapter_tower_data_manage.setBackgroundResource(R.mipmap.ic_manual_data_check);
                            towerConfirmDialog.dismiss();
                        });
                    }
                });
                towerConfirmDialog.show();
            }
        });
        holder.view.setVisibility(position != dataList.size() - 1 ? View.VISIBLE : View.GONE);
    }

    @Override
    public int getItemCount() {
        return dataList == null ? 0 : dataList.size();
    }

    static class TowerMessageViewHolder extends RecyclerView.ViewHolder {
        ImageView iv_tower_name_adapter_tower_data_manage;
        TextView tv_tower_name_adapter_tower_data_manage;
        TextView btn_manage_point_adapter_tower_data_manage;
        TextView btn_delete_adapter_tower_data_manage;
        View view;

        public TowerMessageViewHolder(@NonNull View itemView) {
            super(itemView);
            iv_tower_name_adapter_tower_data_manage = itemView.findViewById(R.id.iv_tower_name_adapter_tower_data_manage);
            tv_tower_name_adapter_tower_data_manage = itemView.findViewById(R.id.tv_tower_name_adapter_tower_data_manage);
            btn_manage_point_adapter_tower_data_manage = itemView.findViewById(R.id.btn_manage_point_adapter_tower_data_manage);
            btn_delete_adapter_tower_data_manage = itemView.findViewById(R.id.btn_delete_adapter_tower_data_manage);
            view = itemView.findViewById(R.id.view);
        }
    }

    public interface UpdateMessage {
        void updateMessage(int position, TowerPointData towerPointData);

        void updateLineList(List<LineTowerDataPack> templist);

        void deleteHangjiFile(List<TowerPointData> dataList);
    }

    private LoadingDialog loadingDialog;
    private AtomicBoolean isUpdatingFile = new AtomicBoolean(false);
    private static String ROOT_PATH = "/sdcard/fczw/aipatrol/point/record/配电/";
    private List<LineTowerDataPack> lineTowerDataPackList = null;

    public void updateData(TowerPointData preTowerPointData, TowerPointData towerPointData) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                loadingDialog = new LoadingDialog.Builder(mContext)
                        .setMessage("更新航迹文件中...")
                        .setCancelable(true)
                        .setCancelOutside(false).create();
                loadingDialog.show();
            }
        });
        if (isUpdatingFile.compareAndSet(false, true)) {
            AiriaThreadPoolManager.execute(new Runnable() {
                @Override
                public void run() {
                    //修改数据库
                    Log.i("TAG", "towerPointData:" + GsonUtil.getJsonString(towerPointData));
                    Log.i("TAG", "preTowerPointData:" + GsonUtil.getJsonString(preTowerPointData));
                    try {
                        String previewFilePath = null;
                        for (int i = 0; i < towerPointData.getWayPointList().size(); i++) {
                            if (towerPointData.getWayPointList().get(i).getShoot()) {
                                if (towerPointData.getWayPointList().get(i).getShotPointPack() != null && towerPointData.getWayPointList().get(i).getShotPointPack().ApreviewFile != null) {
                                    previewFilePath = towerPointData.getWayPointList().get(i).getShotPointPack().ApreviewFile;
                                }
                                Log.i(TAG, "previewFilePath:" + previewFilePath);
                                break;
                            }
                        }
                        if (previewFilePath == null || previewFilePath.contains("recordPointPhoto")) {
                            Log.i(TAG, "手动采集的点位不支持修改数据库和photoInfo，previewFilePath " + previewFilePath);
                        } else {
                            File previewFile = new File(previewFilePath);
                            String fileParentName = previewFile.getParent().substring(previewFile.getParent().lastIndexOf("/") + 1);
                            if (previewFilePath != null && previewFile.exists()) {
                                Log.i(TAG, "getPreviewName:" + fileParentName);
                                //读取数据库记录
                                List<TaskFinishRecord> allTaskFinishRecordList = new ArrayList<>();
                                TaskFinishRecord taskFinishRecord = DbRecordUtil.queryTaskFinishRecord(fileParentName);
                                FileUtil.printLongText(TAG, "downloadPhoto taskFinishRecord:" + GsonUtil.getJsonString(taskFinishRecord));
                                if (taskFinishRecord != null) {  //根据文件夹名获取的，没绑定任务，只下载不做上传
                                    List<TaskDataBean> taskDataBeans = taskFinishRecord.returnTaskDataBeanList();
                                    updateTaskDataBean(taskDataBeans, preTowerPointData, towerPointData, taskFinishRecord);
                                } else {
                                    allTaskFinishRecordList = DbRecordUtil.getAllTaskFinishRecord();
                                    FileUtil.printLongText(TAG, "2 downloadPhoto allTaskFinishRecordList:" + GsonUtil.getJsonString(allTaskFinishRecordList));
                                    for (int i = 0; i < allTaskFinishRecordList.size(); i++) {
                                        Log.i(TAG, "2 downloadPhoto taskFinishRecord getPreviewFolders:" + allTaskFinishRecordList.get(i).getPreviewFolders());
                                        if (allTaskFinishRecordList.get(i).havePreviewFolder(fileParentName)) {
                                            taskFinishRecord = allTaskFinishRecordList.get(i);
                                            Log.i(TAG, "2 downloadPhoto taskFinishRecord havePreviewFolder:" + taskFinishRecord.getPreviewFolders());
                                            List<TaskDataBean> taskDataBeans = taskFinishRecord.returnTaskDataBeanList();
                                            updateTaskDataBean(taskDataBeans, preTowerPointData, towerPointData, taskFinishRecord);
                                            break;
                                        }
                                    }
                                }

                                //更新taskInfo,任务状态
                                File taskInfoFile = new File(App.getInstance().getPreviewMediaFolderPath() + fileParentName + "/taskInfo.json");
                                if (taskInfoFile.exists()) {
                                    String taskInfo = FileUtil.readContentFromFile(taskInfoFile);
                                    Log.i(TAG, "resetTaskInfo " + taskInfoFile.getPath() + " taskInfo:" + taskInfo);
                                    PhotoFolderTaskInfo photoFolderTaskInfo = GsonUtil.fromJson(taskInfo, PhotoFolderTaskInfo.class);
                                    if (photoFolderTaskInfo != null) {
                                        photoFolderTaskInfo.setTaskStatus(PhotoFolderTaskInfo.TaskStatus.UNDOWNLOAD);
                                        FileUtil.writeToFileWithCreateDir(taskInfoFile.getPath(), JsonUtil.toJson(photoFolderTaskInfo));
                                        FileUtil.printLongText(TAG, "resetTaskInfo ,更新" + taskInfoFile.getPath() + "任务状态:" + JsonUtil.toJson(photoFolderTaskInfo));
                                    }
                                } else {
                                    Log.i(TAG, "resetTaskInfo:" + taskInfoFile.getPath() + " 目录下无任务数据");
                                }

                                //线路和杆塔名称都未修改时，不修改photoInfo
                                if (!towerPointData.getTowerFile().equals(preTowerPointData.getTowerFile())) {
                                    //更新photoInfo,任务状态
                                    File photoInfoFile = new File(App.getInstance().getPreviewMediaFolderPath() + fileParentName + "/photoInfo.json");
                                    if (photoInfoFile.exists()) {
                                        String photoInfo = FileUtil.readContentFromFile(photoInfoFile);
                                        Log.i(TAG, "resetPhotoInfo " + photoInfoFile.getPath() + " photoInfo:" + photoInfo);
                                        List<LineTowerPhotoInfo> lineTowerPhotoInfoList = GsonUtil.fromJson(photoInfo,
                                                new TypeToken<List<LineTowerPhotoInfo>>() {
                                                }.getType());
                                        LineTowerPhotoInfo lineTowerPhotoInfo = null;
                                        LineTowerPhotoInfo newLineTowerPhotoInfo = null;
                                        //将原数据提取出来，作为新的线路信息，删除原线路中的数据
                                        for (LineTowerPhotoInfo info : lineTowerPhotoInfoList) {
                                            if (info != null && info.getLineName().equals(preTowerPointData.getLineName())) {
                                                lineTowerPhotoInfo = info;//找到原线路信息
                                            }
                                            if (info != null && info.getLineName().equals(towerPointData.getLineName())) {
                                                newLineTowerPhotoInfo = info;//找到新线路信息
                                            }
                                        }
                                        //线路名称修改了，需要在在list中检查是否包含新线路，在新线路中增加数据，将旧线路中数据删除
                                        // 若杆塔名称修改了，需要删除之前的杆塔id和照片信息，添加新的杆塔id和照片信息
                                        if (lineTowerPhotoInfo != null) {
                                            boolean isNewLineName = !preTowerPointData.getLineName().equals(towerPointData.getLineName());
                                            if (isNewLineName) {
                                                Log.i(TAG, "resetPhotoInfo 新线路 newLineTowerPhotoInfo:" + JsonUtil.toJson(newLineTowerPhotoInfo) + " lineTowerPhotoInfo:" + JsonUtil.toJson(lineTowerPhotoInfo));
                                                //在新线路中增加杆塔信息
                                                if (newLineTowerPhotoInfo != null) {
                                                    //在已存在的线路中新增杆塔信息，需要排查新增的杆塔是否与已存在的杆塔冲突
                                                    if (newLineTowerPhotoInfo.getTowerIds().contains(towerPointData.getTowerName())) {
                                                        //新增的杆塔已存在，将旧信息修改为新杆塔信息
                                                        newLineTowerPhotoInfo.getTowerPreviewMap().put(towerPointData.getTowerName(), lineTowerPhotoInfo.getTowerPreviewMap().get(preTowerPointData.getTowerName()));
                                                        Log.i(TAG, "1 resetPhotoInfo 新线路 newLineTowerPhotoInfo:" + JsonUtil.toJson(newLineTowerPhotoInfo) + " lineTowerPhotoInfo:" + JsonUtil.toJson(lineTowerPhotoInfo));
                                                    } else {
                                                        //新增杆塔不存在，将新杆塔添加到list和map中
                                                        newLineTowerPhotoInfo.getTowerIds().add(towerPointData.getTowerName());
                                                        newLineTowerPhotoInfo.getTowerPreviewMap().put(towerPointData.getTowerName(), lineTowerPhotoInfo.getTowerPreviewMap().get(preTowerPointData.getTowerName()));
                                                        Log.i(TAG, "2 resetPhotoInfo 新线路 newLineTowerPhotoInfo:" + JsonUtil.toJson(newLineTowerPhotoInfo) + " lineTowerPhotoInfo:" + JsonUtil.toJson(lineTowerPhotoInfo));
                                                    }
                                                } else {
                                                    //新线路不存在，添加新的线路信息
                                                    newLineTowerPhotoInfo = new LineTowerPhotoInfo();
                                                    newLineTowerPhotoInfo.setLineName(towerPointData.getLineName());
                                                    newLineTowerPhotoInfo.setTowerIds(Arrays.asList(towerPointData.getTowerName()));
                                                    Map<String, List<String>> towerPreviewMap = new HashMap<>();
                                                    towerPreviewMap.put(towerPointData.getTowerName(), lineTowerPhotoInfo.getTowerPreviewMap().get(preTowerPointData.getTowerName()));
                                                    newLineTowerPhotoInfo.setTowerPreviewMap(towerPreviewMap);
                                                    lineTowerPhotoInfoList.add(newLineTowerPhotoInfo);
                                                    Log.i(TAG, "3 resetPhotoInfo 新线路 newLineTowerPhotoInfo:" + JsonUtil.toJson(newLineTowerPhotoInfo) + " lineTowerPhotoInfo:" + JsonUtil.toJson(lineTowerPhotoInfo));

                                                }
                                                //删除原线路中原杆塔
                                                if (lineTowerPhotoInfo != null) {
                                                    lineTowerPhotoInfo.getTowerIds().remove(preTowerPointData.getTowerName());
                                                    lineTowerPhotoInfo.getTowerPreviewMap().remove(preTowerPointData.getTowerName());
                                                    if (lineTowerPhotoInfo.getTowerIds().size() == 0) {
                                                        lineTowerPhotoInfoList.remove(lineTowerPhotoInfo);
                                                    }
                                                }
                                                Log.i(TAG, "resetPhotoInfo 新线路名称 newLineTowerPhotoInfo:" + newLineTowerPhotoInfo + " lineTowerPhotoInfo:" + lineTowerPhotoInfo);
                                            } else {
                                                //针对此线路判断杆塔名称是否已存在，若不存在，则直接修改towerID和map中的key,若存在，则需要删除已存在的towerID和map，再修改
                                                Log.i(TAG, "resetPhotoInfo 新杆塔名称 newLineTowerPhotoInfo:" + newLineTowerPhotoInfo + " lineTowerPhotoInfo:" + lineTowerPhotoInfo);
                                                //在已存在的线路中新增杆塔信息，需要排查新增的杆塔是否与已存在的杆塔冲突
                                                if (lineTowerPhotoInfo.getTowerIds().contains(towerPointData.getTowerName())) {
                                                    //新增的杆塔已存在，将旧信息修改为新杆塔信息
                                                    lineTowerPhotoInfo.getTowerPreviewMap().put(towerPointData.getTowerName(), lineTowerPhotoInfo.getTowerPreviewMap().get(preTowerPointData.getTowerName()));
                                                    Log.i(TAG, "4 resetPhotoInfo 新线路 newLineTowerPhotoInfo:" + JsonUtil.toJson(newLineTowerPhotoInfo) + " lineTowerPhotoInfo:" + JsonUtil.toJson(lineTowerPhotoInfo));
                                                } else {
                                                    //新增杆塔不存在，将新杆塔添加到list和map中
                                                    lineTowerPhotoInfo.getTowerIds().add(towerPointData.getTowerName());
                                                    lineTowerPhotoInfo.getTowerPreviewMap().put(towerPointData.getTowerName(), lineTowerPhotoInfo.getTowerPreviewMap().get(preTowerPointData.getTowerName()));
                                                    Log.i(TAG, "2 resetPhotoInfo 新线路 newLineTowerPhotoInfo:" + JsonUtil.toJson(newLineTowerPhotoInfo) + " lineTowerPhotoInfo:" + JsonUtil.toJson(lineTowerPhotoInfo));
                                                }
                                                //删除线路中原杆塔
                                                lineTowerPhotoInfo.getTowerIds().remove(preTowerPointData.getTowerName());
                                                lineTowerPhotoInfo.getTowerPreviewMap().remove(preTowerPointData.getTowerName());
                                                if (lineTowerPhotoInfo.getTowerIds().size() == 0) {
                                                    lineTowerPhotoInfoList.remove(lineTowerPhotoInfo);
                                                }
                                                Log.i(TAG, "resetPhotoInfo 新杆塔名称 newLineTowerPhotoInfo:" + newLineTowerPhotoInfo + " lineTowerPhotoInfo:" + lineTowerPhotoInfo);
                                            }
                                            FileUtil.writeToFileWithCreateDir(photoInfoFile.getPath(), JsonUtil.toJson(lineTowerPhotoInfoList));
                                            FileUtil.printLongText(TAG, "resetPhotoInfo ,更新" + photoInfoFile.getPath() + "线路数据:" + JsonUtil.toJson(lineTowerPhotoInfoList));
                                        } else {
                                            Log.i(TAG, "resetPhotoInfo:" + photoInfoFile.getPath() + " 没有匹配到原杆塔信息");
                                        }
                                    } else {
                                        Log.i(TAG, "resetPhotoInfo:" + photoInfoFile.getPath() + " 目录下无任务数据");
                                    }
                                }
                            }
                        }
                    } catch (Exception e) {
                        Log.printErrStackTrace(TAG, e, "覆盖保存时更新数据库和预览文件信息失败");
                    }

                    //读取更新后的本地航迹文件
                    List<TowerPointData> tmp = TowerFileParser.loadLocalFileFromPointFolder(ROOT_PATH);
                    lineTowerDataPackList = new ArrayList<>();
                    for (int j = 0; j < tmp.size(); j++) {
                        LineTowerDataPack lineTowerDataPack = null;
                        for (int i = 0; i < lineTowerDataPackList.size(); i++) {
                            if (TextUtils.equals(lineTowerDataPackList.get(i).lineName, tmp.get(j).getLineName())) {
                                lineTowerDataPack = lineTowerDataPackList.get(i);
                                break;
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
                    isUpdatingFile.set(false);

                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (updateMessage != null) {
                                updateMessage.updateLineList(lineTowerDataPackList);
                            }
                            if (loadingDialog != null && loadingDialog.isShowing()) {
                                loadingDialog.dismiss();
                            }
                        }
                    });
                }
            });
        }
    }

    public void updateTaskDataBean(List<TaskDataBean> taskDataBeans, TowerPointData preTowerPointData, TowerPointData chosenTpd, TaskFinishRecord taskFinishRecord) {
        if (taskDataBeans == null || taskDataBeans.size() == 0 || taskFinishRecord == null) {
            Log.i(TAG, "updateTaskDataBean taskDataBeans is null or empty");
            return;
        }
        Iterator<TaskDataBean> iterator = taskDataBeans.iterator();
        while (iterator.hasNext()) {
            //找到杆塔对应的taskdatabean
            TaskDataBean taskDataBean = iterator.next();
            if (taskDataBean.getLineName().equals(preTowerPointData.getLineName()) && taskDataBean.getTowerName().equals(preTowerPointData.getTowerName())) {
                boolean pointExist = false;
                FileUtil.printLongText(TAG, "updateTaskDataBean taskDataBean :" + GsonUtil.getJsonString(taskDataBean));
                for (PointSimpleData pointSimpleData : chosenTpd.getWayPointList()) {
                    for (String s : taskDataBean.getPreviewFileShortPath()) {
                        if (pointSimpleData.getShoot() && pointSimpleData.getShotPointPack() != null && pointSimpleData.getShotPointPack().ApreviewFile != null && pointSimpleData.getShotPointPack().ApreviewFile.contains(s)) {
                            pointExist = true;
                            taskDataBean.setTowerName(chosenTpd.getTowerName());
                            taskDataBean.setLineName(chosenTpd.getLineName());
                            taskDataBean.setMediaName(pointSimpleData.getMediaName());
                            taskDataBean.setDevicePartName(pointSimpleData.getDevicePartName());
                            taskDataBean.setFolderPath(taskDataBean.getFolderPath().substring(0, taskDataBean.getFolderPath().lastIndexOf(")") + 1) + "/" + taskDataBean.getLineName() + "/" + taskDataBean.getLineName() + taskDataBean.getTowerName() + "/");
                            //修改了线路名称，照片需要重新下载，因此将下载状态置位
                            taskDataBean.setDownloaded(false);
                            Log.i(TAG, "updateTaskDataBean 更新:" + GsonUtil.getJsonString(taskDataBean));
                            break;
                        }
                    }
                }
                if (!pointExist) {
                    taskDataBean.setDeleted(true);// 逻辑上删除未匹配的数据，下载照片时，不再下载此点位照片
                    Log.i(TAG, "updateTaskDataBean 逻辑上删除:" + GsonUtil.getJsonString(taskDataBean));
                }
            }
        }
        taskFinishRecord.updateTotalTaskDataList(taskDataBeans);
        DbRecordUtil.insertOrReplaceTaskFinishRecord(taskFinishRecord);


//        LineTowerPhotoInfo lineTowerPhotoInfo = new LineTowerPhotoInfo();
//        if (!currentLineTowerTaskData.getLineTowerPhotoInfoList().isEmpty()) {
//            for (int i = 0; i < currentLineTowerTaskData.getLineTowerPhotoInfoList().size(); i++) {
//                if (currentLineTowerTaskData.getLineName().equals(currentLineTowerTaskData.getLineTowerPhotoInfoList().get(i).getLineName())) {
//                    lineTowerPhotoInfo = currentLineTowerTaskData.getLineTowerPhotoInfoList().get(i);
//                    if (!currentLineTowerTaskData.getLineTowerPhotoInfoList().get(i).getTowerIds().contains(chosenTpd.getTowerName())) {
//                        currentLineTowerTaskData.getLineTowerPhotoInfoList().get(i).getTowerIds().add(chosenTpd.getTowerName());
//                    }
//                    if (currentLineTowerTaskData.getLineTowerPhotoInfoList().get(i).getTowerPreviewMap().get(chosenTpd.getTowerName()) == null) {
//                        currentLineTowerTaskData.getLineTowerPhotoInfoList().get(i).getTowerPreviewMap().put(chosenTpd.getTowerName(), new ArrayList<>(taskDataBean.getPreviewFileShortPath()));
//                    } else {
//                        currentLineTowerTaskData.getLineTowerPhotoInfoList().get(i).getTowerPreviewMap().get(chosenTpd.getTowerName()).addAll(taskDataBean.getPreviewFileShortPath());
//                    }
//                }
//            }
//        }
//        if (lineTowerPhotoInfo.getLineName() == null) {
//            lineTowerPhotoInfo.setLineName(currentLineTowerTaskData.getLineName());
//            lineTowerPhotoInfo.getTowerIds().add(chosenTpd.getTowerName());
//            lineTowerPhotoInfo.getTowerPreviewMap().put(chosenTpd.getTowerName(), new ArrayList<>(taskDataBean.getPreviewFileShortPath()));
//            currentLineTowerTaskData.getLineTowerPhotoInfoList().add(lineTowerPhotoInfo);
//        }
//        Log.i(TAG, "updateTaskDataBean getLineTowerPhotoInfoList:" + GsonUtil.getJsonString(currentLineTowerTaskData.getLineTowerPhotoInfoList()));
//        FileUtil.writeToFileWithCreateDir(currentLineTowerTaskData.getPreviewPhotoFolderPath() + "photoInfo.json", GsonUtil.getJsonString(currentLineTowerTaskData.getLineTowerPhotoInfoList()));
    }
}
