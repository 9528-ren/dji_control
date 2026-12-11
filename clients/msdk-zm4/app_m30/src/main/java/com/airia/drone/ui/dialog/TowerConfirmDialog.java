package com.airia.drone.ui.dialog;

import static dji.v5.utils.common.ThreadUtil.runOnUiThread;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.airia.drone.R;
import com.airia.drone.application.App;
import com.airia.drone.data.AiriaDroneStatus;
import com.airia.drone.ui.activity.ImgPreviewAc;
import com.airia.drone.ui.activity.TaskChooseActivity;
import com.airia.drone.ui.adapter.PointDetailListAdapter;
import com.airia.drone.ui.adapter.SpacesItemDecoration;
import com.airia.drone.ui.view.FixedSizeRecyclerView;
import com.airia.drone.ui.view.base.checkable.CheckableLayout;
import com.airia.drone.ui.view.base.checkable.CheckableTextView;
import com.fczw.aipatrol.data.PointSimpleData;
import com.fczw.aipatrol.data.TowerPointData;
import com.fczw.aipatrol.util.AiriaThreadPoolManager;
import com.fczw.aipatrol.util.AudioPlayer;
import com.fczw.aipatrol.util.FileUtil;
import com.fczw.aipatrol.util.GsonUtil;
import com.fczw.aipatrol.util.LineRuleUtils;
import com.fczw.aipatrol.util.ToastUtils;
import com.fczw.aipatrol.util.ToolUtil;
import com.fczw.aipatrol.wp.PointRecorder;
import com.tencent.mars.xlog.Log;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import cn.maicro.type.MaicroVoice;

public class TowerConfirmDialog extends CustomDialog {
    private static final String TAG = "Patrol@TowerConfirmDialog";
    private EditText edittext_line_voltage, edittext_line_name, edittext_tower_name;
    private FixedSizeRecyclerView rcv_tower_point;
    private PointDetailListAdapter pointDetailListAdapter;
    private TextView tv_negative, tv_positive, tv_center;
    private TowerPointData tpd;
    private TextView dialog_title;
    private TextView tv_kv_label;
    private ImageView dialog_cancel;
    private CheckableTextView check_tower_attribute_1, check_tower_attribute_2, check_tower_attribute_3, check_tower_attribute_4, check_tower_attribute_5;
    private List<Integer> attributeTypes = new ArrayList<>();
    private CheckableLayout ly_check_tower_type, ly_check_sd_tower_type;
    private int towerType = 0;

    private LinearLayout ll_tower_attribute, ll_tower_type, ll_sd_tower_type;
    private AlertDialog alert;

    //杆塔属性: 0:默认，1：起始塔，2：终端塔，3：支出塔，4：交跨塔，5：台区塔
    public int[] getAttribute_types() {
        int[] attribute_types = new int[attributeTypes.size()];
        for (int i = 0; i < attributeTypes.size(); i++) {
            attribute_types[i] = attributeTypes.get(i);
        }
        return attribute_types;
    }

    //配电杆塔类型：1 直线 2 耐张 3 转角
    //输电杆塔类型：1 ==直线  ， 2 == 耐张无跳线 ， 3 == 耐张单跳线
    public int getTowerType() {
        return towerType;
    }

    public TowerConfirmDialog(Context context, TowerPointData tpd, @NonNull TowerConfirmDialog.OnClickCallback onClickCallback) {
        super(context, ratioOfWidth(0.66F), ratioOfHeight(0.8F), R.layout.dialog_edit_point_file, R.style.myDialogTheme, Gravity.CENTER);
        this.tpd = tpd;
        dialog_title = findViewById(R.id.dialog_ly_title).findViewById(R.id.dialog_title);
        tv_kv_label = findViewById(R.id.tv_kv_label);
        String content = ToolUtil.contains_kv(tpd.getLineName());
        if (!TextUtils.isEmpty(content)) {
            tv_kv_label.setText(content);
        }
        dialog_title.setText("保存航迹文件");
        dialog_cancel = findViewById(R.id.dialog_ly_title).findViewById(R.id.dialog_cancel);
        dialog_cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onClickCallback.onQuit();
            }
        });
        edittext_line_voltage = this.findViewById(R.id.edittext_line_voltage);
        edittext_line_voltage.setEnabled(false);
        edittext_line_name = this.findViewById(R.id.edittext_line_name);
//        edittext_line_name.setEnabled(false);

        edittext_tower_name = this.findViewById(R.id.edittext_tower_name);
        String lineName = tpd.getLineName();
        String towerName = tpd.getTowerName();
        if (!TextUtils.isEmpty(lineName)) {
            try {
                Integer kvOrNull = LineRuleUtils.getKvOrNullFromLineName(lineName);
                if (kvOrNull != null) {
                    edittext_line_voltage.setText(String.valueOf(kvOrNull));
                } else {
                    edittext_line_voltage.setText("10");
                }

            } catch (Exception e) {
                e.printStackTrace();
            }
        }
        if (!TextUtils.isEmpty(lineName)) {
            int index = lineName.lastIndexOf("线");
            int indexOfVoltage = LineRuleUtils.indexOfKv(lineName);
            if (indexOfVoltage >= 0) {
                edittext_line_name.setText(lineName.substring(indexOfVoltage + 2, indexOfVoltage + 2 < index ? index : lineName.length()));
            } else {
                edittext_line_name.setText(lineName.substring(0, 0 < index ? index : lineName.length()));
            }
        }
        if (!TextUtils.isEmpty(towerName)) {
            edittext_tower_name.setText(towerName);
        }
        ll_sd_tower_type = findViewById(R.id.ll_sd_tower_type);
        ll_tower_attribute = findViewById(R.id.ll_tower_attribute);
        ll_tower_type = findViewById(R.id.ll_tower_type);
        boolean isPd = true;
        try {
            isPd = Integer.parseInt(edittext_line_voltage.getText().toString().trim()) < 35;
        } catch (NumberFormatException e) {
            e.printStackTrace();
        }
        List<PointSimpleData> recordPoints = new ArrayList<>();
        recordPoints.addAll(tpd.getClone().getWayPointList());
        int pointType = 0;
        String[] sevenPoints = context.getResources().getStringArray(R.array.settings_list_seven_point_names);
        for (PointSimpleData recordPoint : recordPoints) {
            //后面的设备名称会重复，所以只取前七位
            for (int i = 0; i < 7; i++) {
                if (recordPoint.getDevicePartName().equals(sevenPoints[i])) {
                    pointType = 1;
                    break;
                }
            }
        }
        towerType = tpd.getTowerType();
        rcv_tower_point = this.findViewById(R.id.rcv_tower_point);
        pointDetailListAdapter = new PointDetailListAdapter(recordPoints, context, isPd, towerType, pointType);
        pointDetailListAdapter.setPhotoDetailClickListener((photoList, index) -> {
            ImgPreviewAc.Companion.startAc((TaskChooseActivity) context, photoList, index);
        });
        rcv_tower_point.setAdapter(pointDetailListAdapter);
        rcv_tower_point.addItemDecoration(new SpacesItemDecoration(3));
        rcv_tower_point.setLayoutManager(new LinearLayoutManager(context));
        tv_negative = this.findViewById(R.id.tv_negative);
        tv_negative.setText("取消");
        tv_positive = this.findViewById(R.id.tv_positive);
        tv_positive.setText("覆盖保存");
        tv_center = this.findViewById(R.id.tv_center);
        tv_center.setText("不覆盖保存");
        tv_center.setVisibility(View.GONE);

        if (!isPd) {
            ll_tower_attribute.setVisibility(View.GONE);
            ll_tower_type.setVisibility(View.GONE);
            ll_sd_tower_type.setVisibility(View.VISIBLE);
        }
        attributeTypes.clear();
        if (tpd.getAttribute_types() != null) {
            for (int attribute_type : tpd.getAttribute_types()) {
                attributeTypes.add(attribute_type);
            }
        }
        check_tower_attribute_1 = findViewById(R.id.check_tower_attribute_1);
        check_tower_attribute_1.check(attributeTypes.contains(1));
        check_tower_attribute_2 = findViewById(R.id.check_tower_attribute_2);
        check_tower_attribute_2.check(attributeTypes.contains(2));
        check_tower_attribute_3 = findViewById(R.id.check_tower_attribute_3);
        check_tower_attribute_3.check(attributeTypes.contains(3));
        check_tower_attribute_4 = findViewById(R.id.check_tower_attribute_4);
        check_tower_attribute_4.check(attributeTypes.contains(4));
        check_tower_attribute_5 = findViewById(R.id.check_tower_attribute_5);
        check_tower_attribute_5.check(attributeTypes.contains(5));
        ly_check_tower_type = findViewById(R.id.ly_check_tower_type);
        ly_check_tower_type.setOnItemCheckedListener((index, item) -> {
            towerType = index + 1;
        });
        ly_check_sd_tower_type = findViewById(R.id.ly_check_sd_tower_type);
        ly_check_sd_tower_type.setOnItemCheckedListener((index, item) -> {
            towerType = index + 1;
            pointDetailListAdapter.refreshTowerType(towerType);
        });
        if (isPd) {
            ly_check_tower_type.uncheck(new int[]{0, 1, 2});
            if (tpd.getTowerType() == 1) {
                ly_check_tower_type.check(0);
            }
            if (tpd.getTowerType() == 2) {
                ly_check_tower_type.check(1);
            }
            if (tpd.getTowerType() == 3) {
                ly_check_tower_type.check(2);
            }
        } else {
            ly_check_sd_tower_type.uncheck(new int[]{0, 1, 2});
            if (tpd.getTowerType() == 1) {
                ly_check_sd_tower_type.check(0);
            }
            if (tpd.getTowerType() == 2) {
                ly_check_sd_tower_type.check(1);
            }
            if (tpd.getTowerType() == 3) {
                ly_check_sd_tower_type.check(2);
            }
        }
        tv_negative.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onClickCallback.onQuit();
            }
        });
        tv_center.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (edittext_line_voltage.length() == 0) {
                    ToastUtils.setResultToToast("必须填写线路电压");
                    return;
                }
                if (edittext_line_name.length() == 0) {
                    ToastUtils.setResultToToast("必须填写线路名称");
                    return;
                }
                if (edittext_tower_name.length() == 0) {
                    ToastUtils.setResultToToast("必须填写杆塔编号");
                    return;
                }
                if (recordPoints.isEmpty()) {
                    ToastUtils.setResultToToast("没有采集航点，无法保存");
                    return;
                }
                if (towerType == 0) {
                    ToastUtils.setResultToToast("请选择杆塔类型");
                    return;
                }
                attributeTypes.clear();
                if (check_tower_attribute_1.checked()) {
                    attributeTypes.add(1);
                }
                if (check_tower_attribute_2.checked()) {
                    attributeTypes.add(2);
                }
                if (check_tower_attribute_3.checked()) {
                    attributeTypes.add(3);
                }
                if (check_tower_attribute_4.checked()) {
                    attributeTypes.add(4);
                }
                if (check_tower_attribute_5.checked()) {
                    attributeTypes.add(5);
                }
                if (attributeTypes.isEmpty()) {
                    attributeTypes.add(0);
                }

                TowerPointData towerPointData = tpd.getClone();
                towerPointData.setTowerName("#" + edittext_tower_name.getText().toString().trim().replace("#", ""));
                towerPointData.setName(towerPointData.getLineName() + App.APPEND_STR + towerPointData.getTowerName());
                //设置航迹文件保存位置，配电和输电分开保存
                towerPointData.setAttribute_types(getAttribute_types());
                towerPointData.setTowerType(getTowerType());
                for (PointSimpleData recordPoint : recordPoints) {
                    if (recordPoint.getShoot()) {
                        recordPoint.setMediaName(towerPointData.getLineName() + App.APPEND_STR + towerPointData.getTowerName() + App.APPEND_STR + recordPoint.getDevicePartName() + ".JPG");
                    }
                }
                towerPointData.setWayPointList(recordPoints);
                towerPointData.setLastCheck(true);
                onClickCallback.onSave(towerPointData);
            }
        });
        tv_positive.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (edittext_line_voltage.length() == 0) {
                    ToastUtils.setResultToToast("必须填写线路电压");
                    return;
                }
                if (edittext_line_name.length() == 0) {
                    ToastUtils.setResultToToast("必须填写线路名称");
                    return;
                }
                if (edittext_tower_name.length() == 0) {
                    ToastUtils.setResultToToast("必须填写杆塔编号");
                    return;
                }
                if (recordPoints.isEmpty()) {
                    ToastUtils.setResultToToast("没有采集航点，无法保存");
                    return;
                }
                if (towerType == 0) {
                    ToastUtils.setResultToToast("请选择杆塔类型");
                    return;
                }
                attributeTypes.clear();
                if (check_tower_attribute_1.checked()) {
                    attributeTypes.add(1);
                }
                if (check_tower_attribute_2.checked()) {
                    attributeTypes.add(2);
                }
                if (check_tower_attribute_3.checked()) {
                    attributeTypes.add(3);
                }
                if (check_tower_attribute_4.checked()) {
                    attributeTypes.add(4);
                }
                if (check_tower_attribute_5.checked()) {
                    attributeTypes.add(5);
                }
                if (attributeTypes.isEmpty()) {
                    attributeTypes.add(0);
                }

                TowerPointData towerPointData = tpd.getClone();
                String pointFilePath = towerPointData.getTowerFile();
                towerPointData.setLineName(edittext_line_voltage.getText().toString().trim() + tv_kv_label.getText().toString() + edittext_line_name.getText().toString().trim() + "线");
                towerPointData.setTowerName("#" + edittext_tower_name.getText().toString().trim().replace("#", ""));
                towerPointData.setName(towerPointData.getLineName() + App.APPEND_STR + towerPointData.getTowerName());
                //设置航迹文件保存位置，配电和输电分开保存

                towerPointData.setTowerFile((PointRecorder.getInstance().isPeiWangRecord() ? App.getInstance().getPdRecordPointFolderPath() : App.getInstance().getSdRecordPointFolderPath()) + towerPointData.getLineName() + "/" + towerPointData.getName() + ".json");
                towerPointData.setAttribute_types(getAttribute_types());
                towerPointData.setTowerType(getTowerType());
                for (PointSimpleData recordPoint : recordPoints) {
                    if (recordPoint.getShoot()) {
                        recordPoint.setMediaName(towerPointData.getLineName() + App.APPEND_STR + towerPointData.getTowerName() + App.APPEND_STR + recordPoint.getDevicePartName() + ".JPG");
                    }
                }
                towerPointData.setWayPointList(recordPoints);
                towerPointData.setLastCheck(true);
                towerPointData.setAircraftModel(AiriaDroneStatus.getDroneStatus().model);
                //杆塔号或线路名被修改，航迹文件名称需要更新，可能会覆盖已存在的文件，检查文件名称是否相同
                Log.i(TAG, "towerPointData.getTowerFile():" + towerPointData.getTowerFile() + " pointFilePath" + pointFilePath);
                if (!pointFilePath.equals(towerPointData.getTowerFile())) {
                    //新的文件名称已存在，提示是否覆盖文件
                    File file = new File(towerPointData.getTowerFile());
                    if (file.exists()) {
                        File parentFile = file.getParentFile();
                        if (parentFile != null && parentFile.exists()) {
                            Log.i(TAG, "towerPointData.getTowerFile():" + towerPointData.getTowerFile() + " parentFile" + parentFile);
                            if (parentFile.listFiles() != null && parentFile.listFiles().length > 0) {
                                File[] files = parentFile.listFiles();
                                boolean isExist = false;
                                for (int i = 0; i < files.length; i++) {
                                    if (files[i].getName().equals(file.getName())) {
                                        Log.i(TAG, "files[i].getName():" + files[i].getName() + " file.getName()" + file.getName());
                                        isExist = true;
                                        break;
                                    }
                                }
                                if (isExist) {
                                    //新的文件路径和已存在的文件路径相同，提示用户，确认要覆盖保存
                                    runOnUiThread(new Runnable() {
                                        @Override
                                        public void run() {
                                            if (alert != null && alert.isShowing()) {
                                                alert.dismiss();
                                            }
                                            alert = new AlertDialog.Builder(context)
                                                    .setTitle("警告")
                                                    .setMessage("将覆盖已存在的航迹，是否覆盖？")
                                                    .setPositiveButton("确认", new DialogInterface.OnClickListener() {
                                                        @Override
                                                        public void onClick(DialogInterface dialog, int which) {
                                                            savePointFile(context, pointFilePath, tpd, towerPointData, onClickCallback);
                                                        }
                                                    })
                                                    .setNegativeButton("取消", new DialogInterface.OnClickListener() {
                                                        @Override
                                                        public void onClick(DialogInterface dialog, int which) {
                                                            runOnUiThread(new Runnable() {
                                                                @Override
                                                                public void run() {
                                                                    if (alert != null && alert.isShowing()) {
                                                                        alert.dismiss();
                                                                    }
                                                                }
                                                            });
                                                        }
                                                    })
                                                    .setCancelable(true)
                                                    .show();
                                        }
                                    });
                                } else {
                                    savePointFile(context, pointFilePath, tpd, towerPointData, onClickCallback);
                                }
                            }
                        }
                    } else {
                        //修改杆塔号和线路，航迹文件无冲突，直接更新数据和列表
                        savePointFile(context, pointFilePath, tpd, towerPointData, onClickCallback);
                    }
                } else {
                    //未修改杆塔号和线路，只更新文件内部数据，不更新列表
                    savePointFile(context, pointFilePath, tpd, towerPointData, onClickCallback);
                }
            }
        });
        setCanceledOnTouchOutside(false);
    }

    private void savePointFile(Context context, String pointFilePath, TowerPointData preTowerPointData, TowerPointData towerPointData, @NonNull TowerConfirmDialog.OnClickCallback onClickCallback) {
        AiriaThreadPoolManager.execute(new Runnable() {
            @Override
            public void run() {
                if (pointFilePath != null && towerPointData.getTowerFile() != null && !pointFilePath.equals(towerPointData.getTowerFile())) {
                    if (!TextUtils.isEmpty(pointFilePath)) {
                        try {
                            File file = new File(pointFilePath);
                            File parentFile = file.getParentFile();
                            Log.e(TAG, "删除" + pointFilePath);
                            boolean b = file.delete();
                            Log.e(TAG, "删除旧航迹文件" + (b ? "成功" : "失败"));
                            if (parentFile.listFiles().length == 0) {
                                parentFile.delete();
                            }
                        } catch (Exception e) {
                            e.printStackTrace();
                        }
                    }
                }
                String newTowerContent = GsonUtil.getJsonString(towerPointData);
                FileUtil.printLongText("WP", "离线检查航线 创建新航迹文件：" + towerPointData.getTowerFile() + "\n" + newTowerContent);
                if (FileUtil.writeToFileWithCreateDir(towerPointData.getTowerFile(), newTowerContent)) {
                    AudioPlayer.playMaicroVoice(context, MaicroVoice.point_file_save, false);
                }
                onClickCallback.onSaveFile(preTowerPointData, towerPointData);
            }
        });
    }

    public interface OnClickCallback {
        void onQuit();

        void onSave(TowerPointData towerPointData);

        void onSaveFile(TowerPointData preTowerPointData, TowerPointData towerPointData);
    }

}
