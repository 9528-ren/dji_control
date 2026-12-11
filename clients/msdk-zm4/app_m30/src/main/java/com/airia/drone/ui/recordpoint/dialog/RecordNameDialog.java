package com.airia.drone.ui.recordpoint.dialog;

import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.airia.drone.R;
import com.airia.drone.ui.dialog.CustomDialog;
import com.airia.drone.ui.view.LineAndTowerCheckView;
import com.fczw.aipatrol.autopilot.AiProvider;
import com.fczw.aipatrol.data.PeiWangLineAndTowerPatch;
import com.fczw.aipatrol.data.TaskInfo;
import com.fczw.aipatrol.util.LineRuleUtils;
import com.fczw.aipatrol.util.ToastUtils;
import com.fczw.aipatrol.wp.PointRecorder;

import java.util.ArrayList;
import java.util.List;

public class RecordNameDialog extends CustomDialog {
    private EditText edittext_tower_name, edittext_line_name;
    private TextView titleView;
    private TextView negativeBtn, positiveBtn;
    private Switch switch_allow_surround_tower_all, switch_allow_surround_tower_right,
            switch_allow_surround_tower_front, switch_allow_surround_tower_left,
            switch_allow_surround_tower_back, switch_allow_surround_tower_nextTower,
            switch_allow_surround_tower_leftFront, switch_allow_surround_tower_rightBack,
            switch_allow_surround_tower_rightFront, switch_allow_surround_tower_leftBack;
    private SeekBar seekbar_tower_side_shoot_count;
    private TextView tv_tower_side_shoot_count;
    private LinearLayout ly_switch_allow_surround_tower, ly_shoot_count, ly_point_normal, ly_point_diagonal, ll_tower_attribute, ll_tower_type;
    private boolean allowSurroundAll = true, allowSurroundRight = true, allowSurroundFront = true,
            allowSurroundLeft = true, allowSurroundBack = true, allowSurroundNextTower = true,
            allowSurroundLeftFront = true, allowSurroundRightBack = true,
            allowSurroundRightFront = false, allowSurroundLeftBack = false;
    private int tower_side_shoot_count = 1;
    private CheckBox cb_tower_attribute_1, cb_tower_attribute_2, cb_tower_attribute_3, cb_tower_attribute_4, cb_tower_attribute_5;
    private List<Integer> attributeTypes = new ArrayList<>();
    private RadioGroup rg_tower_type;
    private int towerType = 0;
    private String towerName, originalLineName, lineName;
    private LinearLayout ll_lines_container, ly_line_name, ly_tower_name;

    //杆塔属性: 0:默认，1：起始塔，2：终端塔，3：支出塔，4：交跨塔，5：台区塔
    public int[] getAttribute_types() {
        int[] attribute_types = new int[attributeTypes.size()];
        for (int i = 0; i < attributeTypes.size(); i++) {
            attribute_types[i] = attributeTypes.get(i);
        }
        return attribute_types;
    }

    //杆塔类型：1 直线 2 耐张 3 转角
    public int getTowerType() {
        return towerType;
    }

    public boolean isAllowSurroundRight() {
        return allowSurroundRight;
    }

    public boolean isAllowSurroundFront() {
        return allowSurroundFront;
    }

    public boolean isAllowSurroundLeft() {
        return allowSurroundLeft;
    }

    public boolean isAllowSurroundBack() {
        return allowSurroundBack;
    }

    public boolean isAllowSurroundNextTower() {
        return allowSurroundNextTower;
    }

    public boolean isAllowSurroundLeftFront() {
        return allowSurroundLeftFront;
    }

    public boolean isAllowSurroundRightBack() {
        return allowSurroundRightBack;
    }

    public boolean isAllowSurroundRightFront() {
        return allowSurroundRightFront;
    }

    public boolean isAllowSurroundLeftBack() {
        return allowSurroundLeftBack;
    }

    public int getTowerSideShootCount() {
        return tower_side_shoot_count;
    }

    private List<LineAndTowerCheckView> lineAndTowerCheckViewList = new ArrayList<>();
    public List<PeiWangLineAndTowerPatch> peiWangLineAndTowerPatchList;

    private void initLineAndTowerPatches(Context context, List<PeiWangLineAndTowerPatch> _peiWangLineAndTowerPatchList) {
        peiWangLineAndTowerPatchList = _peiWangLineAndTowerPatchList;
        if (peiWangLineAndTowerPatchList != null && !peiWangLineAndTowerPatchList.isEmpty()) {
            for (int i = 0; i < peiWangLineAndTowerPatchList.size(); i++) {
                lineAndTowerCheckViewList.add(new LineAndTowerCheckView(context, peiWangLineAndTowerPatchList.get(i), ll_lines_container));
            }
        }
    }

    public RecordNameDialog(Context context, boolean isNormalPoint, int width, int height, String title,
                            String hint, String positiveText, String negativeText, String towerName, String defaultLineName,
                            List<PeiWangLineAndTowerPatch> _peiWangLineAndTowerPatchList, TaskInfo taskInfo, @NonNull onClickCallback clickCallback) {
        super(context, width, height, R.layout.dialog_record_naming, R.style.myDialogTheme, Gravity.CENTER);
        titleView = findViewById(R.id.tv_dialog_title);
        titleView.setText(title);
        setCancelable(false);
        lineName = defaultLineName;
        originalLineName = defaultLineName;
        edittext_line_name = findViewById(R.id.edittext_line_name);
        edittext_line_name.setText(TextUtils.isEmpty(originalLineName) ? hint : originalLineName);
        edittext_tower_name = findViewById(R.id.edittext_tower_name);
        edittext_tower_name.setText(TextUtils.isEmpty(towerName) ? hint : towerName);
        ll_lines_container = findViewById(R.id.ll_lines_container);
        if (PointRecorder.getInstance().isPeiWangRecord() && taskInfo == null && _peiWangLineAndTowerPatchList != null && _peiWangLineAndTowerPatchList.size() > 1) {
            initLineAndTowerPatches(context, _peiWangLineAndTowerPatchList);
        }
        ly_line_name = findViewById(R.id.ly_line_name);
        ly_tower_name = findViewById(R.id.ly_tower_name);

        if (PointRecorder.getInstance().isPeiWangRecord() && taskInfo == null && _peiWangLineAndTowerPatchList != null && _peiWangLineAndTowerPatchList.size() > 1) {
            ly_line_name.setVisibility(View.GONE);
            ly_tower_name.setVisibility(View.GONE);
        } else {
            ll_lines_container.setVisibility(View.GONE);
        }
        ly_shoot_count = findViewById(R.id.ly_shoot_count);
        seekbar_tower_side_shoot_count = findViewById(R.id.seekbar_tower_side_shoot_count);
        tv_tower_side_shoot_count = findViewById(R.id.tv_tower_side_shoot_count);
        seekbar_tower_side_shoot_count.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean b) {
                if (progress > 4) {
                    progress = 4;
                } else if (progress < 1) {
                    progress = 1;
                }
                tower_side_shoot_count = progress;
                tv_tower_side_shoot_count.setText(String.valueOf(tower_side_shoot_count));
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {

            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {

            }
        });

        ly_switch_allow_surround_tower = findViewById(R.id.ly_switch_allow_surround_tower);
        ly_point_normal = findViewById(R.id.ly_point_normal);
        ly_point_diagonal = findViewById(R.id.ly_point_diagonal);
        if (isNormalPoint) {
            ly_point_normal.setVisibility(View.VISIBLE);
            ly_point_diagonal.setVisibility(View.GONE);
        } else {
            ly_point_normal.setVisibility(View.GONE);
            ly_point_diagonal.setVisibility(View.VISIBLE);
        }
        switch_allow_surround_tower_all = findViewById(R.id.switch_allow_surround_tower_all);
        switch_allow_surround_tower_front = findViewById(R.id.switch_allow_surround_tower_front);
        switch_allow_surround_tower_right = findViewById(R.id.switch_allow_surround_tower_right);
        switch_allow_surround_tower_left = findViewById(R.id.switch_allow_surround_tower_left);
        switch_allow_surround_tower_back = findViewById(R.id.switch_allow_surround_tower_back);
        switch_allow_surround_tower_nextTower = findViewById(R.id.switch_allow_surround_tower_nextTower);
        switch_allow_surround_tower_leftFront = findViewById(R.id.switch_allow_surround_tower_leftFront);

        switch_allow_surround_tower_leftFront.setOnCheckedChangeListener((buttonView, isChecked) -> {
            allowSurroundLeftFront = isChecked;
        });
        switch_allow_surround_tower_rightBack = findViewById(R.id.switch_allow_surround_tower_rightBack);
        switch_allow_surround_tower_rightBack.setOnCheckedChangeListener((buttonView, isChecked) -> {
            allowSurroundRightBack = isChecked;
        });

        switch_allow_surround_tower_rightFront = findViewById(R.id.switch_allow_surround_tower_rightFront);
        switch_allow_surround_tower_rightFront.setOnCheckedChangeListener((buttonView, isChecked) -> {
            allowSurroundRightFront = isChecked;
        });
        switch_allow_surround_tower_leftBack = findViewById(R.id.switch_allow_surround_tower_leftBack);
        switch_allow_surround_tower_leftBack.setOnCheckedChangeListener((buttonView, isChecked) -> {
            allowSurroundLeftBack = isChecked;
        });
        switch_allow_surround_tower_all.setOnCheckedChangeListener((buttonView, isChecked) -> {
            allowSurroundAll = isChecked;
            if (isChecked) {
                ly_shoot_count.setVisibility(View.VISIBLE);
                ly_switch_allow_surround_tower.setVisibility(View.VISIBLE);
                if (isNormalPoint) {
                    ly_point_normal.setVisibility(View.VISIBLE);
                    ly_point_diagonal.setVisibility(View.GONE);
                    switch_allow_surround_tower_front.setChecked(true);
                    switch_allow_surround_tower_back.setChecked(true);
                    switch_allow_surround_tower_left.setChecked(true);
                    switch_allow_surround_tower_right.setChecked(true);
                    switch_allow_surround_tower_nextTower.setChecked(true);
                    allowSurroundBack = true;
                    allowSurroundRight = true;
                    allowSurroundFront = true;
                    allowSurroundLeft = true;
                    allowSurroundNextTower = true;
                } else {
                    ly_point_normal.setVisibility(View.GONE);
                    ly_point_diagonal.setVisibility(View.VISIBLE);
                    allowSurroundLeftFront = true;
                    allowSurroundRightBack = true;
                    allowSurroundRightFront = false;
                    allowSurroundLeftBack = false;
                    switch_allow_surround_tower_leftFront.setChecked(true);
                    switch_allow_surround_tower_rightBack.setChecked(true);
                    switch_allow_surround_tower_rightFront.setChecked(false);
                    switch_allow_surround_tower_leftBack.setChecked(false);
                }

            } else {
                ly_switch_allow_surround_tower.setVisibility(View.GONE);
                ly_shoot_count.setVisibility(View.GONE);
                allowSurroundBack = false;
                allowSurroundRight = false;
                allowSurroundFront = false;
                allowSurroundLeft = false;
                allowSurroundNextTower = false;
                allowSurroundLeftFront = false;
                allowSurroundRightBack = false;
                allowSurroundRightFront = false;
                allowSurroundLeftBack = false;
                switch_allow_surround_tower_leftFront.setChecked(false);
                switch_allow_surround_tower_rightBack.setChecked(false);
                switch_allow_surround_tower_rightFront.setChecked(false);
                switch_allow_surround_tower_leftBack.setChecked(false);
            }
        });
        switch_allow_surround_tower_left.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (allowSurroundAll) {
                allowSurroundLeft = isChecked;
            }
            if (!allowSurroundLeft && !allowSurroundRight && !allowSurroundFront && !allowSurroundBack && !allowSurroundNextTower) {
                switch_allow_surround_tower_all.setChecked(false);
            }
        });
        switch_allow_surround_tower_right.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (allowSurroundAll) {
                allowSurroundRight = isChecked;
            }
            if (!allowSurroundLeft && !allowSurroundRight && !allowSurroundFront && !allowSurroundBack && !allowSurroundNextTower) {
                switch_allow_surround_tower_all.setChecked(false);
            }
        });
        switch_allow_surround_tower_front.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (allowSurroundAll) {
                allowSurroundFront = isChecked;
            }
            if (!allowSurroundLeft && !allowSurroundRight && !allowSurroundFront && !allowSurroundBack && !allowSurroundNextTower) {
                switch_allow_surround_tower_all.setChecked(false);
            }
        });
        switch_allow_surround_tower_back.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (allowSurroundAll) {
                allowSurroundBack = isChecked;
            }
            if (!allowSurroundLeft && !allowSurroundRight && !allowSurroundFront && !allowSurroundBack && !allowSurroundNextTower) {
                switch_allow_surround_tower_all.setChecked(false);
            }
        });
        switch_allow_surround_tower_nextTower.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (allowSurroundAll) {
                allowSurroundNextTower = isChecked;
            }
            if (!allowSurroundLeft && !allowSurroundRight && !allowSurroundFront && !allowSurroundBack && !allowSurroundNextTower) {
                switch_allow_surround_tower_all.setChecked(false);
            }
        });
        cb_tower_attribute_1 = findViewById(R.id.cb_tower_attribute_1);
        cb_tower_attribute_1.setChecked(false);
        cb_tower_attribute_2 = findViewById(R.id.cb_tower_attribute_2);
        cb_tower_attribute_2.setChecked(false);
        cb_tower_attribute_3 = findViewById(R.id.cb_tower_attribute_3);
        cb_tower_attribute_3.setChecked(false);
        cb_tower_attribute_4 = findViewById(R.id.cb_tower_attribute_4);
        cb_tower_attribute_4.setChecked(false);
        cb_tower_attribute_5 = findViewById(R.id.cb_tower_attribute_5);
        cb_tower_attribute_5.setChecked(false);
        rg_tower_type = findViewById(R.id.rg_tower_type);
        rg_tower_type.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(RadioGroup group, int checkedId) {
                switch (checkedId) {
                    case R.id.rb_zhixian:
                        towerType = 1;
                        break;
                    case R.id.rb_naizhang:
                        towerType = 2;
                        break;
                    case R.id.rb_zhuanjiao:
                        towerType = 3;
                        break;
                    default:
                        break;
                }
            }
        });
        ll_tower_attribute = findViewById(R.id.ll_tower_attribute);
        ll_tower_type = findViewById(R.id.ll_tower_type);
        if (!PointRecorder.getInstance().isPeiWangRecord()) {
            ll_tower_attribute.setVisibility(View.GONE);
            ll_tower_type.setVisibility(View.GONE);
        }
        if (AiProvider.getINSTANCE().isAiNavGo) {
            ll_tower_attribute.setVisibility(View.GONE);
            ll_tower_type.setVisibility(View.GONE);
            rg_tower_type.check(R.id.rb_naizhang);
        }
        positiveBtn = findViewById(R.id.tv_positive);
        positiveBtn.setText(positiveText);
        positiveBtn.setOnClickListener(v -> {
            if (!isNormalPoint) {
                int selectCount = 0;
                if (isAllowSurroundLeftFront()) {
                    selectCount += 1;
                }
                if (isAllowSurroundRightBack()) {
                    selectCount += 1;
                }
                if (isAllowSurroundRightFront()) {
                    selectCount += 1;
                }
                if (isAllowSurroundLeftBack()) {
                    selectCount += 1;
                }
                if (selectCount > 2) {
                    ToastUtils.setResultToToast("目前杆塔四周只最多允许拍两侧，请重新选择");
                    return;
                }
            }
            if (PointRecorder.getInstance().isPeiWangRecord()) {
                if (towerType == 0) {
                    ToastUtils.setResultToToast("请选择杆塔类型");
                    return;
                }

                if (cb_tower_attribute_1.isChecked()) {
                    attributeTypes.add(1);
                }
                if (cb_tower_attribute_2.isChecked()) {
                    attributeTypes.add(2);
                }
                if (cb_tower_attribute_3.isChecked()) {
                    attributeTypes.add(3);
                }
                if (cb_tower_attribute_4.isChecked()) {
                    attributeTypes.add(4);
                }
                if (cb_tower_attribute_5.isChecked()) {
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
            } else {
                if (LineRuleUtils.checkTowerNameError(getTowerName())) {
                    return;
                }
                if (TextUtils.isEmpty(edittext_line_name.getText())) {
                    ToastUtils.setResultToToast("线路名称不能为空");
                    return;
                }
                lineName = edittext_line_name.getText().toString().trim();
                if (LineRuleUtils.checkLineNameError(lineName)) {
                    return;
                }
                String error = clickCallback.checkContent();
                if (error != null) {
                    ToastUtils.setResultToToast(error);
                    return;
                }
            }
            clickCallback.onPositiveClick();
        });
        positiveBtn.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                if (!isNormalPoint) {
                    int selectCount = 0;
                    if (isAllowSurroundLeftFront()) {
                        selectCount += 1;
                    }
                    if (isAllowSurroundRightBack()) {
                        selectCount += 1;
                    }
                    if (isAllowSurroundRightFront()) {
                        selectCount += 1;
                    }
                    if (isAllowSurroundLeftBack()) {
                        selectCount += 1;
                    }
                    if (selectCount > 2) {
                        ToastUtils.setResultToToast("目前杆塔四周只最多允许拍两侧，请重新选择");
                        return true;
                    }
                }
                if (PointRecorder.getInstance().isPeiWangRecord()) {
                    if (towerType == 0) {
                        ToastUtils.setResultToToast("请选择杆塔类型");
                        return true;
                    }

                    attributeTypes.clear();
                    if (cb_tower_attribute_1.isChecked()) {
                        attributeTypes.add(1);
                    }
                    if (cb_tower_attribute_2.isChecked()) {
                        attributeTypes.add(2);
                    }
                    if (cb_tower_attribute_3.isChecked()) {
                        attributeTypes.add(3);
                    }
                    if (cb_tower_attribute_4.isChecked()) {
                        attributeTypes.add(4);
                    }
                    if (cb_tower_attribute_5.isChecked()) {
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
                } else {
                    if (LineRuleUtils.checkTowerNameError(getTowerName())) {
                        return true;
                    }
                    if (TextUtils.isEmpty(edittext_line_name.getText())) {
                        ToastUtils.setResultToToast("线路名称不能为空");
                        return true;
                    }
                    lineName = edittext_line_name.getText().toString().trim();
                    if (LineRuleUtils.checkLineNameError(lineName)) {
                        return true;
                    }
                }
                clickCallback.onPositiveLongClick();
                return true;
            }
        });


        negativeBtn = findViewById(R.id.tv_negative);
        if (negativeText != null) {
            negativeBtn.setVisibility(View.VISIBLE);
            negativeBtn.setText(negativeText);
            negativeBtn.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    clickCallback.onNegativeClick();
                    return true;
                }
            });
            negativeBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    ToastUtils.setResultToToast("确定放弃记录当前杆塔数据么，确定的话请长按按钮");
                }
            });
        } else {
            negativeBtn.setVisibility(View.GONE);
        }


        ll_tower_attribute.setVisibility(View.GONE);
        ly_switch_allow_surround_tower.setVisibility(View.GONE);
        ly_shoot_count.setVisibility(View.GONE);
        findViewById(R.id.ly_switch_allow_surround_tower_all).setVisibility(View.GONE);
    }

    public String getTowerName() {
        return edittext_tower_name != null && edittext_tower_name.getText() != null ?
                edittext_tower_name.getText().toString().trim() : null;
    }

    public String getLineName() {
        return edittext_line_name != null && edittext_line_name.getText() != null ?
                edittext_line_name.getText().toString().trim() : null;
    }

    public interface onClickCallback {

        String checkContent();

        void onPositiveClick();

        void onPositiveLongClick();

        void onNegativeClick();

    }
}
