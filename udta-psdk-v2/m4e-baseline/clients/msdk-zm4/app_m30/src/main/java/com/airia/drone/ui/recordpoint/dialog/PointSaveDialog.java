package com.airia.drone.ui.recordpoint.dialog;

import android.content.Context;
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
import com.airia.drone.ui.activity.ImgPreviewAc;
import com.airia.drone.ui.activity.MainActivity;
import com.airia.drone.ui.adapter.PointDetailListAdapter;
import com.airia.drone.ui.adapter.SpacesItemDecoration;
import com.airia.drone.ui.dialog.CustomDialog;
import com.airia.drone.ui.view.FixedSizeRecyclerView;
import com.airia.drone.ui.view.LineAndTowerCheckView;
import com.airia.drone.ui.view.base.checkable.CheckableLayout;
import com.airia.drone.ui.view.base.checkable.CheckableTextView;
import com.fczw.aipatrol.autopilot.AiProvider;
import com.fczw.aipatrol.autopilot.peiwang.PeiwangTaskManager;
import com.fczw.aipatrol.data.PeiWangLineAndTowerPatch;
import com.fczw.aipatrol.data.PointSimpleData;
import com.fczw.aipatrol.data.TaskInfo;
import com.fczw.aipatrol.util.GsonUtil;
import com.fczw.aipatrol.util.LineRuleUtils;
import com.fczw.aipatrol.util.SharedPreferencesUtil;
import com.fczw.aipatrol.util.ToastUtils;
import com.fczw.aipatrol.wp.PointRecorder;
import com.tencent.mars.xlog.Log;

import java.util.ArrayList;
import java.util.List;

public class PointSaveDialog extends CustomDialog {
    private static final String TAG = "Patrol@PointSaveDialog";
    private EditText edittext_line_voltage, edittext_line_name, edittext_tower_name;
    private FixedSizeRecyclerView rcv_tower_point;
    private PointDetailListAdapter pointDetailListAdapter;
    private TextView tv_negative, tv_positive, tv_center;
    private TextView dialog_title;
    private ImageView dialog_cancel;
    private CheckableTextView check_tower_attribute_1, check_tower_attribute_2, check_tower_attribute_3, check_tower_attribute_4, check_tower_attribute_5;
    private List<Integer> attributeTypes = new ArrayList<>();
    private CheckableLayout ly_check_tower_type, ly_check_sd_tower_type;
    private int towerType = 0;
    private LinearLayout ly_line_tower_info, ll_lines_container, ll_tower_attribute, ll_tower_type, ll_sd_tower_type;
    private List<LineAndTowerCheckView> lineAndTowerCheckViewList = new ArrayList<>();
    public List<PeiWangLineAndTowerPatch> peiWangLineAndTowerPatchList;
    public String lineName, originalLineName, towerName;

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

    private void initLineAndTowerPatches(Context context, List<PeiWangLineAndTowerPatch> _peiWangLineAndTowerPatchList) {
        Log.i(TAG, "initLineAndTowerPatches:" + GsonUtil.getJsonString(peiWangLineAndTowerPatchList));
        peiWangLineAndTowerPatchList = _peiWangLineAndTowerPatchList;
        if (peiWangLineAndTowerPatchList != null && !peiWangLineAndTowerPatchList.isEmpty()) {
            for (int i = 0; i < peiWangLineAndTowerPatchList.size(); i++) {
                lineAndTowerCheckViewList.add(new LineAndTowerCheckView(context, peiWangLineAndTowerPatchList.get(i), ll_lines_container));
            }
        }
    }

    public PointSaveDialog(Context context, int width, int height, List<PointSimpleData> recordPoints, TaskInfo taskInfo, List<PeiWangLineAndTowerPatch> _peiWangLineAndTowerPatchList, @NonNull OnClickCallback onClickCallback) {
        super(context, width, height, R.layout.dialog_edit_point_file, R.style.myDialogTheme, Gravity.CENTER);
        this.setCancelable(false);
        this.setCanceledOnTouchOutside(false);
        dialog_title = findViewById(R.id.dialog_ly_title).findViewById(R.id.dialog_title);
        dialog_title.setText("保存航迹文件");
        dialog_cancel = findViewById(R.id.dialog_ly_title).findViewById(R.id.dialog_cancel);
        dialog_cancel.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                onClickCallback.onQuit();
                return false;
            }
        });
        dialog_cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ToastUtils.setResultToToast("确认放弃？请长按放弃");
            }
        });
        if (taskInfo != null) {
            dialog_title.setText(taskInfo.getTask_name() + " 保存航迹文件");
        }
        edittext_line_voltage = this.findViewById(R.id.edittext_line_voltage);

        edittext_line_name = this.findViewById(R.id.edittext_line_name);

        edittext_tower_name = this.findViewById(R.id.edittext_tower_name);
        ly_check_sd_tower_type = findViewById(R.id.ly_check_sd_tower_type);
        if (!PointRecorder.getInstance().isPeiWangRecord()) {
            towerType = PointRecorder.getInstance().getShuDianRecordTowerType();
            ly_check_sd_tower_type.uncheck(new int[]{0, 1, 2});
            if (towerType == 1) {
                ly_check_sd_tower_type.check(0);
            }
            if (towerType == 2) {
                ly_check_sd_tower_type.check(1);
            }
            if (towerType == 3) {
                ly_check_sd_tower_type.check(2);
            }
        }
        refreshPointName(context, recordPoints);
        rcv_tower_point = this.findViewById(R.id.rcv_tower_point);
        tv_negative = this.findViewById(R.id.tv_negative);
        tv_positive = this.findViewById(R.id.tv_positive);
        tv_center = this.findViewById(R.id.tv_center);
        pointDetailListAdapter = new PointDetailListAdapter(recordPoints, context, PointRecorder.getInstance().isPeiWangRecord(), towerType, PointRecorder.getInstance().pointTypeMode());
        pointDetailListAdapter.setPhotoDetailClickListener((photoList, index) -> {
            ImgPreviewAc.Companion.startAc((MainActivity) context, photoList, index);
        });
        rcv_tower_point.setAdapter(pointDetailListAdapter);
        rcv_tower_point.addItemDecoration(new SpacesItemDecoration(3));
        rcv_tower_point.setLayoutManager(new LinearLayoutManager(context));
        check_tower_attribute_1 = findViewById(R.id.check_tower_attribute_1);
        check_tower_attribute_1.check(false);
        check_tower_attribute_2 = findViewById(R.id.check_tower_attribute_2);
        check_tower_attribute_2.check(false);
        check_tower_attribute_3 = findViewById(R.id.check_tower_attribute_3);
        check_tower_attribute_3.check(false);
        check_tower_attribute_4 = findViewById(R.id.check_tower_attribute_4);
        check_tower_attribute_4.check(false);
        check_tower_attribute_5 = findViewById(R.id.check_tower_attribute_5);
        check_tower_attribute_5.check(false);
        ly_check_tower_type = findViewById(R.id.ly_check_tower_type);
        ly_check_tower_type.setOnItemCheckedListener((index, item) -> {
            towerType = index + 1;
        });
        tv_negative.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                onClickCallback.onQuit();
                return false;
            }
        });
        tv_negative.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ToastUtils.setResultToToast("确认放弃？请长按放弃");
            }
        });
        tv_center.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                onClickCallback.onContinue();
                return false;
            }
        });
        tv_center.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ToastUtils.setResultToToast("确认继续？请长按继续");
            }
        });
        ly_line_tower_info = findViewById(R.id.ly_line_tower_info);
        ll_lines_container = findViewById(R.id.ll_lines_container);
        initLineAndTowerPatches(context, _peiWangLineAndTowerPatchList);
        ll_tower_attribute = findViewById(R.id.ll_tower_attribute);
        ll_tower_type = findViewById(R.id.ll_tower_type);
        ll_sd_tower_type = findViewById(R.id.ll_sd_tower_type);
        if (PointRecorder.getInstance().isPeiWangRecord() && taskInfo == null && _peiWangLineAndTowerPatchList != null && _peiWangLineAndTowerPatchList.size() > 1) {
            ly_line_tower_info.setVisibility(View.GONE);
        } else {
            ll_lines_container.setVisibility(View.GONE);
            if (!PointRecorder.getInstance().isPeiWangRecord()) {
                ll_tower_attribute.setVisibility(View.GONE);
                ll_tower_type.setVisibility(View.GONE);
                ll_sd_tower_type.setVisibility(View.VISIBLE);
            }
        }
        if (AiProvider.getINSTANCE().isAiNavGo) {
            ll_tower_attribute.setVisibility(View.GONE);
            ll_tower_type.setVisibility(View.GONE);
            ly_check_tower_type.check(1);
        }
        ly_check_sd_tower_type = findViewById(R.id.ly_check_sd_tower_type);
        ly_check_sd_tower_type.setOnItemCheckedListener((index, item) -> {
            towerType = index + 1;
            refreshPointName(context, recordPoints);
            pointDetailListAdapter.refreshTowerType(towerType);
        });
        tv_positive.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (recordPoints.isEmpty()) {
                    ToastUtils.setResultToToast("没有采集航点，无法保存");
                    return;
                }
                if (PointRecorder.getInstance().isPeiWangRecord()) {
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
                }

                if (PointRecorder.getInstance().isPeiWangRecord() && taskInfo == null && _peiWangLineAndTowerPatchList != null && _peiWangLineAndTowerPatchList.size() > 1) {
                    //清除掉被手动删除的回路记录
                    for (int i = 0; i < lineAndTowerCheckViewList.size(); i++) {
                        PeiWangLineAndTowerPatch tmpPatch = lineAndTowerCheckViewList.get(i).getPeiWangLineAndTowerPack();
                        if (tmpPatch == null) {
                            ToastUtils.setResultToToast("请检查第" + (i + 1) + "条线路杆塔信息");
                            return;
                        }
                    }

                    peiWangLineAndTowerPatchList.clear();
                    for (int i = 0; i < lineAndTowerCheckViewList.size(); i++) {
                        peiWangLineAndTowerPatchList.add(lineAndTowerCheckViewList.get(i).getPeiWangLineAndTowerPack());
                    }
                    if (peiWangLineAndTowerPatchList.isEmpty()) {
                        ToastUtils.setResultToToast("请至少选择一条线路信息！！");
                        return;
                    }
                    for (int i = 0; i < peiWangLineAndTowerPatchList.size(); i++) {
                        if (LineRuleUtils.isTowerExist(peiWangLineAndTowerPatchList.get(i).lineName, peiWangLineAndTowerPatchList.get(i).towerName)) {
                            return;
                        }
                    }
                    PeiwangTaskManager.saveLinePatch(peiWangLineAndTowerPatchList);
                    onClickCallback.onSavePath(peiWangLineAndTowerPatchList, getTowerType(), getAttribute_types());
                } else {
                    if (edittext_line_voltage.length() == 0) {
                        ToastUtils.setResultToToast("必须填写线路电压");
                        return;
                    }
                    if (edittext_line_name.length() == 0) {
                        ToastUtils.setResultToToast("必须填写线路名称");
                        return;
                    }
                    String temp = LineRuleUtils.buildAndCheckLineName(edittext_line_voltage.getText().toString().trim(), edittext_line_name.getText().toString().trim());
                    if (temp == null) {
                        return;
                    }
                    lineName = temp;
                    if (edittext_tower_name.length() == 0) {
                        ToastUtils.setResultToToast("必须填写杆塔编号");
                        return;
                    }
                    towerName = edittext_tower_name.getText().toString().trim();
                    if (LineRuleUtils.checkTowerNameError(towerName)) {
                        return;
                    }
                    if (PointRecorder.getInstance().isPeiWangRecord()) {
                        SharedPreferencesUtil.setSpLastRecordPdLineName(context, lineName);
                    } else {
                        SharedPreferencesUtil.setSpLastRecordSdLineName(context, lineName);
                    }
                    if (LineRuleUtils.isTowerExist(lineName, towerName)) {
                        return;
                    }
                    if (!PointRecorder.getInstance().isPeiWangRecord()) {
                        if (towerType == 0) {
                            ToastUtils.setResultToToast("请选择杆塔类型");
                            return;
                        }
                    }
                    if (lineName != null && towerName != null) {
                        onClickCallback.onSave(lineName, towerName, getTowerType(), getAttribute_types());
                    }
                }
            }
        });

        tv_positive.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                if (recordPoints.isEmpty()) {
                    ToastUtils.setResultToToast("没有采集航点，无法保存");
                    return true;
                }
                if (PointRecorder.getInstance().isPeiWangRecord()) {
                    if (towerType == 0) {
                        ToastUtils.setResultToToast("请选择杆塔类型");
                        return true;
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
                }

                if (PointRecorder.getInstance().isPeiWangRecord() && taskInfo == null && _peiWangLineAndTowerPatchList != null && _peiWangLineAndTowerPatchList.size() > 1) {
                    //清除掉被手动删除的回路记录
                    for (int i = 0; i < lineAndTowerCheckViewList.size(); i++) {
                        PeiWangLineAndTowerPatch tmpPatch = lineAndTowerCheckViewList.get(i).getPeiWangLineAndTowerPack();
                        if (tmpPatch == null) {
                            ToastUtils.setResultToToast("请检查第" + (i + 1) + "条线路杆塔信息");
                            return true;
                        }
                    }

                    peiWangLineAndTowerPatchList.clear();
                    for (int i = 0; i < lineAndTowerCheckViewList.size(); i++) {
                        peiWangLineAndTowerPatchList.add(lineAndTowerCheckViewList.get(i).getPeiWangLineAndTowerPack());
                    }
                    if (peiWangLineAndTowerPatchList.isEmpty()) {
                        ToastUtils.setResultToToast("请至少选择一条线路信息！！");
                        return true;
                    }
                    PeiwangTaskManager.saveLinePatch(peiWangLineAndTowerPatchList);
                    onClickCallback.onSavePath(peiWangLineAndTowerPatchList, getTowerType(), getAttribute_types());
                } else {
                    if (edittext_line_voltage.length() == 0) {
                        ToastUtils.setResultToToast("必须填写线路电压");
                        return true;
                    }
                    if (edittext_line_name.length() == 0) {
                        ToastUtils.setResultToToast("必须填写线路名称");
                        return true;
                    }
                    String temp = LineRuleUtils.buildAndCheckLineName(edittext_line_voltage.getText().toString().trim(), edittext_line_name.getText().toString().trim());
                    if (temp == null) {
                        return true;
                    }
                    lineName = temp;
                    if (edittext_tower_name.length() == 0) {
                        ToastUtils.setResultToToast("必须填写杆塔编号");
                        return true;
                    }
                    towerName = edittext_tower_name.getText().toString().trim();
                    if (LineRuleUtils.checkTowerNameError(towerName)) {
                        return true;
                    }
                    if (PointRecorder.getInstance().isPeiWangRecord()) {
                        SharedPreferencesUtil.setSpLastRecordPdLineName(context, lineName);
                    } else {
                        SharedPreferencesUtil.setSpLastRecordSdLineName(context, lineName);
                    }
                    if (!PointRecorder.getInstance().isPeiWangRecord()) {
                        if (towerType == 0) {
                            ToastUtils.setResultToToast("请选择杆塔类型");
                            return true;
                        }
                    }
                    if (lineName != null && towerName != null) {
                        onClickCallback.onSave(lineName, towerName, getTowerType(), getAttribute_types());
                    }
                }
                return true;
            }
        });
    }

    public interface OnClickCallback {
        void onQuit();

        void onContinue();

        void onSave(String lineName, String towerName, int towerType, int[] attribute_types);

        void onSavePath(List<PeiWangLineAndTowerPatch> lineAndTowerPatchList, int towerType, int[] attribute_types);
    }

    private void refreshPointName(Context context, List<PointSimpleData> recordPoints) {
        try {
            String[] deviceNames = PointRecorder.getInstance().isPeiWangRecord() ?
                    (PointRecorder.getInstance().pointTypeMode() == 1 ? context.getResources().getStringArray(R.array.settings_list_seven_point_names) : context.getResources().getStringArray(R.array.settings_list_six_point_names)) :
                    (towerType == 1 ? context.getResources().getStringArray(R.array.settings_list_shudian_zx_point_names) :
                            (towerType == 2 ? context.getResources().getStringArray(R.array.settings_list_shudian_nzwtx_point_names) :
                                    (towerType == 3 ? context.getResources().getStringArray(R.array.settings_list_shudian_nzdtx_point_names) :
                                            context.getResources().getStringArray(R.array.settings_list_shudian_point_names))));
            int photoIndex = 0;
            for (int i = 0; i < recordPoints.size(); i++) {
                if (recordPoints.get(i).getShoot()) {
                    if (photoIndex < deviceNames.length) {
                        recordPoints.get(i).setDevicePartName(deviceNames[photoIndex++]);
                    }
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public void show(String lineName, String towerName) {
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
        originalLineName = lineName;
        if (!TextUtils.isEmpty(towerName)) {
            edittext_tower_name.setText(towerName);
        }
        pointDetailListAdapter.notifyDataSetChanged();
        super.show();
    }
}
