package com.airia.drone.ui.recordpoint.dialog;

import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.AdapterView;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.RelativeLayout;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.airia.drone.R;
import com.airia.drone.application.App;
import com.airia.drone.ui.adapter.SpinnerAdapter;
import com.airia.drone.ui.dialog.CustomDialog;
import com.airia.drone.ui.dialog.onDialogButtonClickCallback;
import com.airia.drone.ui.view.LineAndTowerPatchView;
import com.fczw.aipatrol.autopilot.AiProvider;
import com.fczw.aipatrol.data.PeiWangLineAndTowerPatch;
import com.fczw.aipatrol.data.TaskInfo;
import com.fczw.aipatrol.data.status.SceneMode;
import com.fczw.aipatrol.util.LineRuleUtils;
import com.fczw.aipatrol.util.ToastUtils;
import com.fczw.aipatrol.wp.PointRecorder;

import java.util.ArrayList;
import java.util.List;

public class PointRecordSettingDialog extends CustomDialog {
    private static final String TAG = "PointRecordSettingDialog";
    private EditText edittext_line_name_dialog_point_record;
    private RadioGroup rg_record_type_dialog_point_record, rg_record_sort_dialog_point_record, rg_record_point_dialog_point_record;
    private TextView task_name, tv_negative_dialog_point_record, tv_positive_dialog_point_record;
    //允许塔顶采点添加其他点开关
    private CheckBox cb_allow_add_other_points;
    private LinearLayout ly_record_point_dialog_point_record, ly_select_line_name;
    // 0 递增  1 递减
    public int towerSort = 0;

    // 0 塔上六点位  1 绕塔七点位
    public int pointType = 0;

    //是否允许塔顶采点添加其他点
    private boolean isAllowAddExtraPoint = false;

    public int getSceneId() {
        return App.getInstance().getLoginUserDetailData().getSceneId();
    }

    //0只采塔顶 1全采
    public int recordMode = -1;
    public String lineName;
    private RadioButton rb_tower_top_only_dialog_point_record, rb_tower_all_dialog_point_record;
    private LinearLayout ly_task_name, ly_line_name_dialog_point_record, ly_record_sort_dialog_point_record;
    private TextView dialog_title;
    private ImageView dialog_cancel;
    private LinearLayout ll_lines_container;
    private TextView tv_add_line;
    private List<LineAndTowerPatchView> lineAndTowerPatchViewList = new ArrayList<>();
    private RelativeLayout ll_multi_loop_lines;
    public List<PeiWangLineAndTowerPatch> peiWangLineAndTowerPatchList;
    private Spinner spinner_line_name_info;
    private SpinnerAdapter spinner_line_name_info_adapter;
    private boolean mIsLineNameSpinnerClicked = false;
    private LinearLayout ly_sd_tower_type;
    private RadioGroup rg_sd_tower_type;

    //1 ==直线  ， 2 == 耐张无跳线 ， 3 == 耐张单跳线
    public int sd_tower_type = 1;

    private void initLineAndTowerPatches(Context context, List<PeiWangLineAndTowerPatch> _peiWangLineAndTowerPatchList) {
        peiWangLineAndTowerPatchList = _peiWangLineAndTowerPatchList;
        if (peiWangLineAndTowerPatchList != null && !peiWangLineAndTowerPatchList.isEmpty()) {
            for (int i = 0; i < 1/* peiWangLineAndTowerPatchList.size() */; i++) {
                lineAndTowerPatchViewList.add(new LineAndTowerPatchView(context, peiWangLineAndTowerPatchList.get(i), ll_lines_container, true));
            }
        } else {
            lineAndTowerPatchViewList.add(new LineAndTowerPatchView(context, null, ll_lines_container, true));
        }
    }

    public PointRecordSettingDialog(Context context, int width, int height, String defaultLineName, TaskInfo taskInfo,
                                    List<PeiWangLineAndTowerPatch> _peiWangLineAndTowerPatchList, boolean isContinue, @NonNull onDialogButtonClickCallback onClickCallback) {
        super(context, width, height, R.layout.dialog_point_record, R.style.myDialogTheme, Gravity.CENTER);
        setCancelable(false);
        dialog_title = findViewById(R.id.dialog_ly_title).findViewById(R.id.dialog_title);
        dialog_title.setText("采点配置");
        dialog_cancel = findViewById(R.id.dialog_ly_title).findViewById(R.id.dialog_cancel);
        dialog_cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onClickCallback.onNegativeClick();
            }
        });
        ly_task_name = findViewById(R.id.ly_task_name);
        task_name = findViewById(R.id.task_name);
        if (taskInfo != null) {
            ly_task_name.setVisibility(View.VISIBLE);
            task_name.setText(taskInfo.getTask_name());
        } else {
            ly_task_name.setVisibility(View.GONE);
        }
        edittext_line_name_dialog_point_record = findViewById(R.id.edittext_line_name_dialog_point_record);
        edittext_line_name_dialog_point_record.setText(defaultLineName);
        ly_select_line_name = findViewById(R.id.ly_select_line_name);
        spinner_line_name_info = findViewById(R.id.spinner_line_name_info);
        if (taskInfo != null && taskInfo.getPatrolLineName() != null && !taskInfo.getPatrolLineName().isEmpty()) {
            if (taskInfo.getPatrolLineName().size() > 1) {
                spinner_line_name_info_adapter = null;
                spinner_line_name_info_adapter = new SpinnerAdapter(context, R.layout.spinner_checked_black_text, taskInfo.getPatrolLineName().toArray(new String[]{}), spinner_line_name_info);
                spinner_line_name_info_adapter.setDropDownViewResource(R.layout.spinner_item_layout);
                spinner_line_name_info.setAdapter(spinner_line_name_info_adapter);
                spinner_line_name_info.setOnTouchListener(new View.OnTouchListener() {
                    @Override
                    public boolean onTouch(View view, MotionEvent motionEvent) {
                        mIsLineNameSpinnerClicked = true;
                        return false;
                    }
                });
                spinner_line_name_info.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                    @Override
                    public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                        if (!mIsLineNameSpinnerClicked) {
                            return;
                        }
                        mIsLineNameSpinnerClicked = false;
                        edittext_line_name_dialog_point_record.setText(taskInfo.getPatrolLineName().get(position));
                    }

                    @Override
                    public void onNothingSelected(AdapterView<?> parent) {

                    }
                });
                ly_select_line_name.setVisibility(View.VISIBLE);
            } else {
                ly_select_line_name.setVisibility(View.GONE);
            }
            edittext_line_name_dialog_point_record.setText(taskInfo.getPatrolLineName().get(taskInfo.getPatrolLineName().size() - 1));
        }
        lineName = edittext_line_name_dialog_point_record.getText().toString();
        ly_record_point_dialog_point_record = findViewById(R.id.ly_record_point_dialog_point_record);
        cb_allow_add_other_points = findViewById(R.id.cb_allow_add_other_points);
        rg_record_type_dialog_point_record = findViewById(R.id.rg_record_type_dialog_point_record);
        rg_record_type_dialog_point_record.setOnCheckedChangeListener((group, checkedId) -> {
            switch (checkedId) {
                case R.id.rb_tower_top_only_dialog_point_record:
                    recordMode = 0;
                    cb_allow_add_other_points.setVisibility(View.VISIBLE);
                    ly_record_point_dialog_point_record.setVisibility(View.VISIBLE);
                    break;
                case R.id.rb_tower_all_dialog_point_record:
                    recordMode = 1;
                    cb_allow_add_other_points.setVisibility(View.GONE);
                    if (getSceneId() == SceneMode.SCENE_MODE_PD.sceneId) {
                        ly_record_point_dialog_point_record.setVisibility(View.VISIBLE);
                    } else {
                        ly_record_point_dialog_point_record.setVisibility(View.GONE);
                    }
                    break;
                default:
                    break;
            }
        });
        /* if (isContinue) {
            rg_record_type_dialog_point_record.check(R.id.rb_tower_all_dialog_point_record);
        } */
        rg_record_type_dialog_point_record.check(R.id.rb_tower_top_only_dialog_point_record);
        cb_allow_add_other_points.setOnCheckedChangeListener((compoundButton, b) -> isAllowAddExtraPoint = b);

        rb_tower_top_only_dialog_point_record = findViewById(R.id.rb_tower_top_only_dialog_point_record);
        rb_tower_top_only_dialog_point_record.setEnabled(false);
        rb_tower_all_dialog_point_record = findViewById(R.id.rb_tower_all_dialog_point_record);
        ly_sd_tower_type = findViewById(R.id.ly_sd_tower_type);
        rg_sd_tower_type = findViewById(R.id.rg_sd_tower_type);
        if (getSceneId() == SceneMode.SCENE_MODE_PD.sceneId) {
            if (AiProvider.getINSTANCE().isAiNavGo) {
                disableTowerTopRecord();
            } else {
                rb_tower_top_only_dialog_point_record.setEnabled(true);
            }
            ly_sd_tower_type.setVisibility(View.GONE);
            ly_record_point_dialog_point_record.setVisibility(View.VISIBLE);
        } else {
            disableTowerTopRecord();
            ly_sd_tower_type.setVisibility(View.VISIBLE);
            ly_record_point_dialog_point_record.setVisibility(View.GONE);
        }

        rg_sd_tower_type.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(RadioGroup group, int checkedId) {
                switch (checkedId) {
                    case R.id.rb_tower_zx:
                        sd_tower_type = 1;
                        break;
                    case R.id.rb_tower_nzwtx:
                        sd_tower_type = 2;
                        break;
                    case R.id.rb_tower_nzdtx:
                        sd_tower_type = 3;
                        break;
                    default:
                        break;
                }
            }
        });

        rg_record_sort_dialog_point_record = findViewById(R.id.rg_record_sort_dialog_point_record);
        rg_record_sort_dialog_point_record.setOnCheckedChangeListener((group, checkedId) -> {
            switch (checkedId) {
                case R.id.rb_sort_ascend_dialog_point_record:
                    towerSort = 0;
                    break;
                case R.id.rb_sort_descend_dialog_point_record:
                    towerSort = 1;
                    break;
                default:
                    break;
            }
        });
        ly_line_name_dialog_point_record = findViewById(R.id.ly_line_name_dialog_point_record);
        ly_record_sort_dialog_point_record = findViewById(R.id.ly_record_sort_dialog_point_record);
        ll_multi_loop_lines = findViewById(R.id.ll_multi_loop_lines);
        rg_record_point_dialog_point_record = findViewById(R.id.rg_record_point_dialog_point_record);
        rg_record_point_dialog_point_record.setOnCheckedChangeListener((group, checkedId) -> {
            switch (checkedId) {
                case R.id.rb_point_normal_dialog_point_record:
                    pointType = 0;
                    break;
                case R.id.rb_point_diagonal_dialog_point_record:
                    pointType = 1;
                    break;
                default:
                    break;
            }
        });
        ll_lines_container = findViewById(R.id.ll_lines_container);
        initLineAndTowerPatches(context, _peiWangLineAndTowerPatchList);
        tv_add_line = findViewById(R.id.tv_add_line);
        tv_add_line.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                lineAndTowerPatchViewList.add(new LineAndTowerPatchView(context, null, ll_lines_container, true));
                ll_lines_container.requestLayout();
            }
        });

        if (getSceneId() == SceneMode.SCENE_MODE_PD.sceneId && taskInfo == null) {
            ly_line_name_dialog_point_record.setVisibility(View.GONE);
            ly_record_sort_dialog_point_record.setVisibility(View.GONE);
        } else {
            ll_multi_loop_lines.setVisibility(View.GONE);
        }

        tv_negative_dialog_point_record = findViewById(R.id.tv_negative_dialog_point_record);
        tv_negative_dialog_point_record.setOnClickListener(v -> {
            onClickCallback.onNegativeClick();
        });

        tv_positive_dialog_point_record = findViewById(R.id.tv_positive_dialog_point_record);
        tv_positive_dialog_point_record.setOnClickListener(v -> {
            if (recordMode < 0) {
                ToastUtils.setResultToToast("请选择采点方式！！");
                return;
            }
            if (getSceneId() == SceneMode.SCENE_MODE_PD.sceneId && taskInfo == null) {
                //清除掉被手动删除的回路记录
                for (int i = 0; i < lineAndTowerPatchViewList.size(); i++) {
                    LineAndTowerPatchView tmp = lineAndTowerPatchViewList.get(i);
                    if (tmp.removed) {
                        lineAndTowerPatchViewList.remove(i);
                        i--;
                    } else {
                        PeiWangLineAndTowerPatch tmpPatch = tmp.getPeiWangLineAndTowerPack();
                        if (tmpPatch == null) {
                            ToastUtils.setResultToToast("请检查第" + (i + 1) + "条线路信息，信息不合法，请修改或者删除");
                            return;
                        }
                    }
                }

                peiWangLineAndTowerPatchList.clear();
                for (int i = 0; i < lineAndTowerPatchViewList.size(); i++) {
                    peiWangLineAndTowerPatchList.add(lineAndTowerPatchViewList.get(i).getPeiWangLineAndTowerPack());
                }
                if (peiWangLineAndTowerPatchList.isEmpty()) {
                    ToastUtils.setResultToToast("至少添加一条线路信息！！");
                    return;
                }
            } else {
                if (TextUtils.isEmpty(edittext_line_name_dialog_point_record.getText())) {
                    ToastUtils.setResultToToast("请填写线路名称！！");
                    return;
                } else {
                    lineName = edittext_line_name_dialog_point_record.getText().toString();
                    if (LineRuleUtils.checkLineNameError(lineName)) {
                        return;
                    }
                }
                if (!PointRecorder.getInstance().isPeiWangRecord()) {
                    if (sd_tower_type == 0) {
                        ToastUtils.setResultToToast("请选择杆塔类型");
                        return;
                    }
                }
            }
            onClickCallback.onPositiveClick();
        });

        /*for (int i = 0; i < rg_record_type_dialog_point_record.getChildCount(); i++) {
            View child = rg_record_type_dialog_point_record.getChildAt(i);
            if (child instanceof RadioButton) {
                child.setEnabled(false);
            }
        }*/
        for (int i = 0; i < rg_record_point_dialog_point_record.getChildCount(); i++) {
            View child = rg_record_point_dialog_point_record.getChildAt(i);
            if (child instanceof RadioButton) {
                child.setEnabled(false);
            }
        }
        cb_allow_add_other_points.setVisibility(View.GONE);
    }


    private void disableTowerTopRecord() {
        rb_tower_top_only_dialog_point_record.setEnabled(false);
        rb_tower_all_dialog_point_record.setChecked(true);
    }

    public boolean isAllowAddExtraPoint() {
        return isAllowAddExtraPoint;
    }
}
