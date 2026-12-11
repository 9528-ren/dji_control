package com.airia.drone.ui.aitask.dialog;

import android.content.Context;
import android.text.InputFilter;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.AdapterView;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.RelativeLayout;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.constraintlayout.widget.ConstraintLayout;
import cn.maicro.type.MaicroVoice;
import com.airia.drone.R;
import com.airia.drone.application.App;
import com.airia.drone.data.AiriaDroneStatus;
import com.airia.drone.ui.adapter.SpinnerAdapter;
import com.airia.drone.ui.dialog.CustomDialog;
import com.airia.drone.ui.dialog.onDialogButtonClickCallback;
import com.airia.drone.ui.view.LineAndTowerCheckDarkView;
import com.airia.drone.ui.view.base.DataChangedCallback;
import com.airia.drone.ui.view.base.StepAdjustTextWidget;
import com.airia.drone.ui.view.base.checkable.CheckableLayout;
import com.airia.drone.ui.view.base.checkable.CheckableTextView;
import com.fczw.aipatrol.autopilot.peiwang.PeiWangNavHandler;
import com.fczw.aipatrol.autopilot.peiwang.PeiwangTaskManager;
import com.fczw.aipatrol.autopilot.peiwang.data.PeiWangNavSetting;
import com.fczw.aipatrol.autopilot.peiwang.data.TowerAttrBean;
import com.fczw.aipatrol.autopilot.peiwang.data.TowerShotStrategy;
import com.fczw.aipatrol.autopilot.peiwang.view.InputFilterPlusMinusNumbers;
import com.fczw.aipatrol.autopilot.peiwang.wp.data.WpInfo;
import com.fczw.aipatrol.data.LineTowerTaskData;
import com.fczw.aipatrol.data.PeiWangLineAndTowerPatch;
import com.fczw.aipatrol.data.PointSimpleData;
import com.fczw.aipatrol.util.AudioPlayer;
import com.fczw.aipatrol.util.LineRuleUtils;
import com.fczw.aipatrol.util.ToastUtils;
import com.fczw.aipatrol.util.ToolUtil;
import com.tencent.mars.xlog.Log;
import dji.v5.common.utils.GpsUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class AiTowerRecordDialog extends CustomDialog {
    private static final String TAG = "AiTowerRecordDialog";

    private EditText edittext_tower_name, edittext_next_tower_name, edittext_line_name;
    private StepAdjustTextWidget view_tutorial_shoot_next_tower_pitch, view_tutorial_tower_side_shoot_count;
    private Switch switch_allow_down, switch_allow_shoot_bianyaqi, switch_allow_shoot_tower_no, switch_allow_shoot_next_tower, switch_allow_shoot_fly_down;
    public TextView tv_negative, tv_positive;
    private CheckableLayout ly_allow_surround_tower_normal, ly_allow_surround_tower_diagonal, ly_check_tower_type;
    private ConstraintLayout ly_shoot_next_tower, ly_line_name;
    private RelativeLayout ly_shoot_tower_no, ly_shoot_bianyaqi, ly_tower_name;
    private int tower_side_shoot_count = 1;
    private LinearLayout ll_lines_container, ly_shoot_next_tower_pitch, ly_shot_others, ly_shot_others_normal, ly_shot_others_diagonal;
    private int shootNextTowerPitch = -27;
    private CheckableTextView check_tower_attribute_1, check_tower_attribute_2, check_tower_attribute_3, check_tower_attribute_4, check_tower_attribute_5;

    private CheckableLayout cl_no_left, cl_no_right;
    private CheckableTextView ct_no_leftF, ct_no_leftM, ct_no_leftB, ct_no_rightF, ct_no_rightM, ct_no_rightB;
    private CheckableLayout ly_check_fly_direction;
    private View label_check_fly_direction;
    private EditText NOSideDistanceET, NoDownDistanceET, NoGimbalPitchET;
    private RadioGroup noShotStrategyRG;
    private EditText et_device_gimbal_pitch;

    private ConstraintLayout ct_tower_no;
    private List<Integer> attributeTypes = new ArrayList<>();
    private int towerType = 0;
    private TextView ai_tower_record_wp_next_warn, ai_tower_record_wp_crt_hint;
    private Spinner spinner_line_name_info, sp_wp_crt;
    private TextView tv_wp_crt, tv_wp_next;
    private SpinnerAdapter spinner_line_name_info_adapter, sp_wp_crt_adapter;
    private boolean allowDown = true;
    private boolean allowSurroundRight = true;
    private boolean allowSurroundFront = true;
    private boolean allowSurroundLeft = true;
    private boolean allowSurroundBack = true;
    private boolean allowShootBianYaQi = false;
    private boolean allowShootTowerNo = false;
    private boolean allowShootNextTower = true;
    private boolean allowSurroundLeftFront = true;
    private boolean allowSurroundRightBack = true;
    private boolean allowSurroundRightFront = false;
    private boolean allowSurroundLeftBack = false;

    private boolean allowFlyDownShootKeyPoint = true;

    private String towerName, originalLineName, lineName, channelTowerName;
    private boolean mIsLineNameSpinnerClicked = false;
    private double shootKeypointDownDistance = 3;
    private int shootKeypointPitch = -15;
    private PeiWangNavSetting mPeiWangNavSetting;

    //1:策略一 变焦拍摄，未找到提醒手动补拍 2：策略二 下降拍摄
    private int noStrategy = 1;

    private int flyDirection = -1;

    private boolean isTowerNoOrderIncreasing;

    public int getFlyDirection() {
        return flyDirection;
    }

    public boolean isAllowShootTowerNo() {
        return allowShootTowerNo;
    }

    public boolean isAllowShootBianYaQi() {
        return allowShootBianYaQi;
    }

    public int getTower_side_shoot_count() {
        return tower_side_shoot_count;
    }

    public boolean isAllowDown() {
        return allowDown;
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

    public boolean isAllowShootNextTower() {
        return allowShootNextTower;
    }

    public int getShootNextTowerPitch() {
        return shootNextTowerPitch;
    }

    public double getShootKeypointDownDistance() {
        return shootKeypointDownDistance;
    }

    public int getShootKeypointPitch() {
        return shootKeypointPitch;
    }

    public String getTowerName() {
        return towerName;
    }

    public String getChannelTowerName() {
        return channelTowerName;
    }

    public String getLineName() {
        return lineName;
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

    public boolean isAllowFlyDownShootKeyPoint() {
        return allowFlyDownShootKeyPoint;
    }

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

    private List<LineAndTowerCheckDarkView> lineAndTowerCheckViewList = new ArrayList<>();
    public List<PeiWangLineAndTowerPatch> peiWangLineAndTowerPatchList;

    private void initLineAndTowerPatches(Context context, List<PeiWangLineAndTowerPatch> _peiWangLineAndTowerPatchList) {
        peiWangLineAndTowerPatchList = _peiWangLineAndTowerPatchList;
        if (peiWangLineAndTowerPatchList != null && !peiWangLineAndTowerPatchList.isEmpty()) {
            for (int i = 0; i < peiWangLineAndTowerPatchList.size(); i++) {
                lineAndTowerCheckViewList.add(new LineAndTowerCheckDarkView(context, peiWangLineAndTowerPatchList.get(i), ll_lines_container));
            }
        }
    }

    public AiTowerRecordDialog(Context context, int width, int height, LineTowerTaskData currentLineTowerTaskData, PeiWangNavSetting peiWangNavSetting, @NonNull onDialogButtonClickCallback clickCallback) {
        super(context, width, (int) (height - context.getResources().getDimension(R.dimen.uxsdk_50_dp)), R.layout.dialog_ai_tower_record, R.style.myDialogDarkTheme, Gravity.START | Gravity.TOP, -1, context.getResources().getDimension(R.dimen.uxsdk_50_dp));
        setCancelable(false);
        isTowerNoOrderIncreasing = currentLineTowerTaskData.isTowerNoOrderIncreasing();
        mPeiWangNavSetting = peiWangNavSetting;
        channelTowerName = currentLineTowerTaskData.getTmpNavTpd().getChannelTowerName();
        towerName = currentLineTowerTaskData.getTmpNavTpd().getTowerName();
        originalLineName = currentLineTowerTaskData.getLineName();
        lineName = currentLineTowerTaskData.getLineName();
        edittext_tower_name = findViewById(R.id.edittext_tower_name);
        edittext_tower_name.setFilters(new InputFilter[]{new InputFilterPlusMinusNumbers()});
        edittext_next_tower_name = findViewById(R.id.edittext_next_tower_name);
        edittext_next_tower_name.setFilters(new InputFilter[]{new InputFilterPlusMinusNumbers()});
        edittext_line_name = findViewById(R.id.edittext_line_name);
        tv_wp_crt = findViewById(R.id.tv_wp_crt);
        tv_wp_next = findViewById(R.id.tv_wp_next);
        ai_tower_record_wp_next_warn = findViewById(R.id.ai_tower_record_wp_next_warn);
        ai_tower_record_wp_crt_hint = findViewById(R.id.ai_tower_record_wp_crt_hint);
        String towerNameArray[] = channelTowerName.split("_");
        if (towerNameArray != null) {
            if (towerNameArray.length > 0) {
                edittext_tower_name.setText(towerNameArray[0]);

                if (towerNameArray.length > 1) {
                    edittext_next_tower_name.setText(towerNameArray[1]);
                } else {
                    String towerNameCrt = LineTowerTaskData.addSharpIfNotExist(towerNameArray[0]);

                    int step = currentLineTowerTaskData.isTowerNoOrderIncreasing() ? 1 : -1;
                    long crtTowerNo = LineTowerTaskData.getCurrentTowerStepNumber(towerNameCrt) == -99 ? -99 : LineTowerTaskData.getCurrentTowerStepNumber(towerNameCrt) + step;
                    String towerNameNext = LineTowerTaskData.getTpdTowerName(towerNameCrt, crtTowerNo);
                    edittext_next_tower_name.setText(towerNameNext);
                }
            }
        }
        edittext_line_name.setText(originalLineName);
        spinner_line_name_info = findViewById(R.id.spinner_line_name_info);
        ll_lines_container = findViewById(R.id.ll_lines_container);
        ly_line_name = findViewById(R.id.ly_line_name);
        ly_tower_name = findViewById(R.id.ly_tower_name);
        if (currentLineTowerTaskData.getPeiWangLineAndTowerPatchList().size() > 1) {
            initLineAndTowerPatches(context, currentLineTowerTaskData.getPeiWangLineAndTowerPatchList());
        }
        if (currentLineTowerTaskData.getLineNames() != null && currentLineTowerTaskData.getLineNames().size() > 1) {
            spinner_line_name_info_adapter = new SpinnerAdapter(context, R.layout.spinner_checked_white_text, currentLineTowerTaskData.getLineNames().toArray(new String[]{}), spinner_line_name_info);
            spinner_line_name_info_adapter.setDropDownViewResource(R.layout.spinner_item_layout);
            spinner_line_name_info.setAdapter(spinner_line_name_info_adapter);
            spinner_line_name_info.setVisibility(View.VISIBLE);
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
                    edittext_line_name.setText(currentLineTowerTaskData.getLineNames().get(position));
                }

                @Override
                public void onNothingSelected(AdapterView<?> parent) {

                }
            });
        }
        spinner_line_name_info.setVisibility(View.GONE);
        if (currentLineTowerTaskData.getPeiWangLineAndTowerPatchList() != null && currentLineTowerTaskData.getPeiWangLineAndTowerPatchList().size() > 1) {
            ly_line_name.setVisibility(View.GONE);
            ly_tower_name.setVisibility(View.GONE);
        } else {
            ll_lines_container.setVisibility(View.GONE);
        }
        switch_allow_down = findViewById(R.id.switch_allow_down);
        switch_allow_down.setOnCheckedChangeListener((buttonView, isChecked) -> {
            allowDown = isChecked;
        });

        ly_allow_surround_tower_normal = findViewById(R.id.ly_allow_surround_tower_normal);
        ly_allow_surround_tower_normal.setOnItemCheckChangedListener((index, item, check) -> {
            if (index == 0) {
                allowSurroundFront = check;
            }
            if (index == 1) {
                allowSurroundBack = check;
            }
            if (index == 2) {
                allowSurroundLeft = check;
            }
            if (index == 3) {
                allowSurroundRight = check;
            }
        });
        ly_allow_surround_tower_normal.check(new int[]{0, 1, 2, 3});
        ct_tower_no = findViewById(R.id.ct_tower_no);
        ly_shoot_tower_no = findViewById(R.id.ly_shoot_tower_no);
        switch_allow_shoot_tower_no = findViewById(R.id.switch_allow_shoot_tower_no);
        proShootTowerNoChoice(peiWangNavSetting);
        switch_allow_shoot_tower_no.setOnCheckedChangeListener((buttonView, isChecked) -> {
            allowShootTowerNo = isChecked;
            ct_tower_no.setVisibility(isChecked ? View.VISIBLE : View.GONE);
        });
        switch_allow_shoot_bianyaqi = findViewById(R.id.switch_allow_shoot_bianyaqi);
        switch_allow_shoot_bianyaqi.setOnCheckedChangeListener((buttonView, isChecked) -> {
            allowShootBianYaQi = isChecked;
            proShootTowerNoChoice(peiWangNavSetting);
        });
        ly_allow_surround_tower_diagonal = findViewById(R.id.ly_allow_surround_tower_diagonal);
        ly_allow_surround_tower_diagonal.setOnItemCheckChangedListener((index, item, check) -> {
            if (index == 0) {
                allowSurroundLeftFront = check;
            }
            if (index == 1) {
                allowSurroundRightFront = check;
            }
            if (index == 2) {
                allowSurroundLeftBack = check;
            }
            if (index == 3) {
                allowSurroundRightBack = check;
            }
        });
        ly_allow_surround_tower_diagonal.check(new int[]{0, 3});
        ly_shoot_next_tower_pitch = findViewById(R.id.ly_shoot_next_tower_pitch);
        view_tutorial_shoot_next_tower_pitch = findViewById(R.id.view_tutorial_shoot_next_tower_pitch);
        view_tutorial_shoot_next_tower_pitch.setData(-27, "%.0f °");
        view_tutorial_shoot_next_tower_pitch.setAdjustOption(new float[]{-5F, -1F}, new float[]{1F, 5F}, new StepAdjustTextWidget.Option2DesCallback() {
            @NonNull
            @Override
            public String parse(float raw) {
                if (raw > 0) {
                    return String.format(Locale.CHINESE, "+%.0f", raw);
                }
                return String.format(Locale.CHINESE, "-%.0f", raw);
            }
        });
        view_tutorial_shoot_next_tower_pitch.setMinLimit(-90);
        view_tutorial_shoot_next_tower_pitch.setMaxLimit(45);
        view_tutorial_shoot_next_tower_pitch.setDataChangedCallback(new DataChangedCallback<Float>() {
            @Override
            public void onDataChanged(Float data) {
                shootNextTowerPitch = data.intValue();
            }
        });
        view_tutorial_tower_side_shoot_count = findViewById(R.id.view_tutorial_tower_side_shoot_count);
        view_tutorial_tower_side_shoot_count.setData(1, "%.0f");
        view_tutorial_tower_side_shoot_count.setAdjustOption(new float[]{-1F}, new float[]{1F}, new StepAdjustTextWidget.Option2DesCallback() {
            @NonNull
            @Override
            public String parse(float raw) {
                if (raw > 0) {
                    return String.format(Locale.CHINESE, "+%.0f", raw);
                }
                return String.format(Locale.CHINESE, "-%.0f", raw);
            }
        });
        view_tutorial_tower_side_shoot_count.setMinLimit(1);
        view_tutorial_tower_side_shoot_count.setDataChangedCallback(new DataChangedCallback<Float>() {
            @Override
            public void onDataChanged(Float data) {
                tower_side_shoot_count = data.intValue();
            }
        });
        switch_allow_shoot_next_tower = findViewById(R.id.switch_allow_shoot_next_tower);
        switch_allow_shoot_next_tower.setOnCheckedChangeListener((buttonView, isChecked) -> {
            allowShootNextTower = isChecked;
            ly_shoot_next_tower_pitch.setVisibility(allowShootNextTower ? View.VISIBLE : View.GONE);
        });

        switch_allow_shoot_fly_down = findViewById(R.id.switch_allow_shoot_fly_down);
        switch_allow_shoot_fly_down.setOnCheckedChangeListener((buttonView, isChecked) -> {
            allowFlyDownShootKeyPoint = isChecked;
            proShootTowerNoChoice(peiWangNavSetting);
        });
        ly_shot_others = findViewById(R.id.ly_shot_others);
        ly_shot_others_normal = findViewById(R.id.ly_shot_others_normal);
        ly_shot_others_diagonal = findViewById(R.id.ly_shot_others_diagonal);
        ly_shoot_bianyaqi = findViewById(R.id.ly_shoot_bianyaqi);
        ly_shoot_next_tower = findViewById(R.id.ly_shoot_next_tower);
        if (peiWangNavSetting.isNeedShotOthers()) {
            ly_shot_others.setVisibility(View.VISIBLE);
            if (peiWangNavSetting.isShotAboveTower()) {
                ly_shot_others_normal.setVisibility(View.VISIBLE);
                ly_shoot_next_tower.setVisibility(View.VISIBLE);
                ly_shot_others_diagonal.setVisibility(View.GONE);
            } else {
                ly_shot_others_normal.setVisibility(View.GONE);
                ly_shoot_next_tower.setVisibility(View.GONE);
                ly_shot_others_diagonal.setVisibility(View.VISIBLE);
            }
        } else {
            ly_shot_others.setVisibility(View.GONE);
        }
        ly_shot_others_normal.setVisibility(View.GONE);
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
        ly_check_tower_type.check(0);
        tv_positive = findViewById(R.id.tv_positive);
        tv_positive.setOnClickListener(v -> {
            Log.i("towerRecord", "positive");
            if (peiWangNavSetting.isNeedShotOthers()) {
                if (peiWangNavSetting.isShotAboveTower()) {
                    if (allowShootNextTower) {
                        if (view_tutorial_shoot_next_tower_pitch.getData() == null) {
                            ToastUtils.setResultToToast("拍摄通道云台俯仰角度不能为空");
                            return;
                        }
                        try {
                            shootNextTowerPitch = view_tutorial_shoot_next_tower_pitch.getData().intValue();
                        } catch (Exception e) {
                            e.printStackTrace();
                        }
                    }
                } else {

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
            } else {
                allowSurroundRight = false;
                allowSurroundFront = false;
                allowSurroundLeft = false;
                allowSurroundBack = false;
                allowShootBianYaQi = false;
                allowShootNextTower = false;
                allowSurroundLeftFront = false;
                allowSurroundRightBack = false;
                allowSurroundRightFront = false;
                allowSurroundLeftBack = false;
            }
            if (currentLineTowerTaskData.getPeiWangLineAndTowerPatchList().size() > 1) {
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
                currentLineTowerTaskData.setOrUpdatePeiWangLineAndTowerPatchList(peiWangLineAndTowerPatchList);
                lineName = peiWangLineAndTowerPatchList.get(0).lineName;
                towerName = peiWangLineAndTowerPatchList.get(0).towerName;
            } else {
                if (TextUtils.isEmpty(edittext_line_name.getText())) {
                    ToastUtils.setResultToToast("线路名称不能为空");
                    return;
                }
                lineName = edittext_line_name.getText().toString().trim();
                if (LineRuleUtils.checkLineNameError(lineName)) {
                    return;
                }
                if (currentLineTowerTaskData.isOnLineTask() && !lineName.contains(originalLineName) &&
                        !originalLineName.contains(lineName)) {
                    ToastUtils.setResultToToast("新的线路名称和上一个线路没有从属关系");
                    return;
                }
                if (TextUtils.isEmpty(edittext_tower_name.getText())) {
                    ToastUtils.setResultToToast("杆塔名称不能为空");
                    return;
                }
                String towerNameCrt = edittext_tower_name.getText().toString().trim();
                String towerNameNext = edittext_next_tower_name.getText().toString().trim();
                if (!towerNameNext.startsWith("#")) {
                    towerNameNext = "#" + towerNameNext;
                }
                channelTowerName = String.format("%s_%s", towerNameCrt, towerNameNext);
                if (LineRuleUtils.checkTowerNameError(towerNameCrt) ||
                        LineRuleUtils.checkTowerNameError(towerNameNext)) {
                    return;
                }
                towerName = towerNameCrt;
                /**
                 * 离线任务只保存了一个回路 那么更新回路的线路名字以及杆塔名字
                 */
                if (!currentLineTowerTaskData.isOnLineTask()) {
                    List<PeiWangLineAndTowerPatch> list = PeiwangTaskManager.getSaveLinePatch();
                    if (!list.isEmpty()) {
                        list.get(0).towerName = towerName;
                        list.get(0).lineName = lineName;
                        PeiwangTaskManager.saveLinePatch(list);
                    }
                }
            }

            if (towerType == 0) {
                ToastUtils.setResultToToast("请选择杆塔类型");
                return;
            }

            String gimbalPitch = et_device_gimbal_pitch.getText().toString().trim();
            if (TextUtils.isEmpty(gimbalPitch)) {
                ToastUtils.setResultToToast("塔上设备起始云台角度不能为空");
                return;
            }

            if (TextUtils.isEmpty(NOSideDistanceET.getText().toString().trim())) {
                ToastUtils.setResultToToast("塔号牌侧边拍照距离不能为空");
                return;
            }
            if (TextUtils.isEmpty(NoDownDistanceET.getText().toString().trim())) {
                ToastUtils.setResultToToast("塔号牌下降距离不能为空");
                return;
            }
            if (TextUtils.isEmpty(NoGimbalPitchET.getText().toString().trim())) {
                ToastUtils.setResultToToast("塔号牌云台俯仰角不能为空");
                return;
            }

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
            String content = ToolUtil.contains_kv(lineName);
            if (!TextUtils.isEmpty(content)) {
                lineName = lineName.replaceAll(content, "kV");
            }
            clickCallback.onPositiveClick();
            dismiss();
        });
        tv_negative = findViewById(R.id.tv_negative);
        tv_negative.setOnClickListener(v -> ToastUtils.setResultToToast("确认放弃?请长按按钮!!"));
        tv_negative.setOnLongClickListener(v -> {
            Log.i("towerRecord", "negative");
            clickCallback.onNegativeClick();
            dismiss();
            return true;
        });


        //如果只拍通道，默认不下降，四周不拍照
        if (peiWangNavSetting.isTdOnly()) {
            setAllowDownState(false);
            ly_allow_surround_tower_normal.uncheck(new int[]{0, 1, 2, 3});
            switch_allow_shoot_next_tower.setChecked(true);
        } else {
            switch_allow_shoot_next_tower.setChecked(!peiWangNavSetting.isNotTd());
        }
        allowShootNextTower = switch_allow_shoot_next_tower.isChecked();

        et_device_gimbal_pitch = findViewById(R.id.et_device_gimbal_pitch);


        NOSideDistanceET = findViewById(R.id.et_side_distance);
        NoDownDistanceET = findViewById(R.id.et_down_distance);
        NoGimbalPitchET = findViewById(R.id.et_no_gimbal_pitch);
        noShotStrategyRG = findViewById(R.id.rg_no_shot_strategy);
        noShotStrategyRG.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(RadioGroup group, int checkedId) {
                if (checkedId == R.id.rb_no_first) {
                    noStrategy = 1;
                } else {
                    noStrategy = 2;
                }
            }
        });
//        et_device_gimbal_pitch = findViewById(R.id.et_device_gimbal_pitch);

        cl_no_left = findViewById(R.id.cl_no_left);
        cl_no_right = findViewById(R.id.cl_no_right);
        cl_no_left.setOnItemCheckChangedListener((index, item, check) -> {
            ct_no_leftF.check(index == 0 && check);
            ct_no_leftM.check(index == 1 && check);
            ct_no_leftB.check(index == 2 && check);

        });
        cl_no_right.setOnItemCheckChangedListener((index, item, check) -> {
            ct_no_rightF.check(index == 0 && check);
            ct_no_rightM.check(index == 1 && check);
            ct_no_rightB.check(index == 2 && check);
        });


        ct_no_leftF = findViewById(R.id.ct_no_leftF);
        ct_no_leftM = findViewById(R.id.ct_no_leftM);
        ct_no_leftB = findViewById(R.id.ct_no_leftB);
        ct_no_rightF = findViewById(R.id.ct_no_rightF);
        ct_no_rightM = findViewById(R.id.ct_no_rightM);
        ct_no_rightB = findViewById(R.id.ct_no_rightB);

        label_check_fly_direction = findViewById(R.id.label_check_fly_direction);
        ly_check_fly_direction = findViewById(R.id.ly_check_fly_direction);
        ly_check_fly_direction.setOnItemCheckedListener((index, item) -> {
            flyDirection = index;
        });
        boolean flyBesideTower = peiWangNavSetting.getChannelModelingFlyMode() == PeiWangNavSetting.CHANNEL_MODELING_FLY_MODE_SIDE;
        if (flyBesideTower) {
            ly_check_fly_direction.check(0);

            label_check_fly_direction.setVisibility(View.VISIBLE);
            ly_check_fly_direction.setVisibility(View.VISIBLE);
        } else {
            ly_check_fly_direction.check(1);

            label_check_fly_direction.setVisibility(View.GONE);
            ly_check_fly_direction.setVisibility(View.GONE);
        }

        sp_wp_crt = findViewById(R.id.sp_wp_crt);

        setLastConfig();
    }

    private String crtWpFilePath;
    private String nextWpFilePath;

    public List<String> getWpFilePathList() {
        List<String> wpFilePathList = new ArrayList<>();
        if (crtWpFilePath != null) {
            wpFilePathList.add(crtWpFilePath);
        }
        if (nextWpFilePath != null) {
            wpFilePathList.add(nextWpFilePath);
        }
        return wpFilePathList;
    }

    private Map<String, WpInfo> mPreferWpMap = new HashMap<>();

    /**
     * 1. 找到所有的航迹
     * 1.1. 重复航迹；
     * 1.2. 支线；
     */
    private void findSelfWpByPos() {
        mPreferWpMap.clear();

        final double SELF_TOWER_DIS_TOLERANCE = 1.0;

        Map<String, List<WpInfo>> wpNameMap = App.getInstance().getWpNameMap();
        if (wpNameMap != null && !wpNameMap.isEmpty()) {
            double crtLat = AiriaDroneStatus.getDroneStatus().latitude;
            double crtLng = AiriaDroneStatus.getDroneStatus().longitude;


            String splitFuhao = null;
            for (Map.Entry<String, List<WpInfo>> entry : wpNameMap.entrySet()) {
                List<WpInfo> tempList = entry.getValue();
                for (WpInfo wp : tempList) {
                    double[] pos = wp.getPos();
                    if (pos != null && pos.length > 1) {
                        double distance = GpsUtils.distance(crtLat, crtLng, pos[0], pos[1]);
                        if (distance < SELF_TOWER_DIS_TOLERANCE) {
                            mPreferWpMap.put(entry.getKey(), wp);
                        }
                    }
                }
            }
        }

        onGetCandidateWp();
    }

    private static String sPreferedLineName = null;

    private void onGetCandidateWp() {
        if (mPreferWpMap.size() < 1) {
            crtWpFilePath = null;
            findNextTowerWp(null, null, null, null);
            return;
        }
        List<String> contentList = new ArrayList<>(mPreferWpMap.size());
        Iterator<Map.Entry<String, WpInfo>> iterator = mPreferWpMap.entrySet().iterator();
        while (iterator.hasNext()) {
            contentList.add(iterator.next().getKey());
        }

        sp_wp_crt.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                String chosenLineName = contentList.get(position);
                sPreferedLineName = chosenLineName;
                WpInfo chosenWp = mPreferWpMap.get(chosenLineName);

                String splitFuhao = null;
                String chosenWpFilePath = chosenWp.getFilePath();
                if (chosenWpFilePath.contains("_")) {
                    splitFuhao = "_";
                } else if (chosenWpFilePath.contains("@@@")) {
                    splitFuhao = "@@@";
                }
                Log.i(TAG, "(crt)search wp by pos, chosen: %s, %s", chosenLineName, chosenWpFilePath);
                if (splitFuhao != null) {
                    String chosenTowerName = chosenWpFilePath.substring(chosenWpFilePath.lastIndexOf(splitFuhao) + splitFuhao.length(), chosenWpFilePath.lastIndexOf("."));

                    List<WpInfo> wpFiles = null;
                    Map<String, List<WpInfo>> wpNameMap = App.getInstance().getWpNameMap();
                    if (wpNameMap != null && !wpNameMap.isEmpty()) {
                        wpFiles = wpNameMap.get(chosenLineName);
                    }
                    crtWpFilePath = chosenWpFilePath;
                    findNextTowerWp(splitFuhao, chosenLineName, chosenTowerName, wpFiles);
                } else {
                    crtWpFilePath = null;
                    findNextTowerWp(null, null, null, null);
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        sp_wp_crt_adapter = new SpinnerAdapter(getContext(), R.layout.spinner_checked_white_text,
                contentList.toArray(new String[]{}), sp_wp_crt);
        sp_wp_crt_adapter.setDropDownViewResource(R.layout.spinner_item_layout);
        sp_wp_crt.setAdapter(sp_wp_crt_adapter);

        if (!TextUtils.isEmpty(sPreferedLineName)) {
            int position = contentList.indexOf(sPreferedLineName);
            if (position > -1) {
                sp_wp_crt.setSelection(position);
            }
        }

        if (contentList.size() > 1) {
            ToastUtils.setResultToToast("检测到多条线路，请确认或选择");
            AudioPlayer.playMaicroVoice(App.getInstance().getApplication(), MaicroVoice.modeling_multi_line_hint);
        }
    }

    private void findNextTowerWp(String splitFuhao, String tempLineName, String tempTowerName, List<WpInfo> wpFiles) {
        nextWpFilePath = null;
        WpInfo nextWpInfo = null;

        if (!TextUtils.isEmpty(tempLineName) && !TextUtils.isEmpty(tempTowerName) && !TextUtils.isEmpty(splitFuhao)) {
            String tempNextTowerName = LineTowerTaskData.getNextTowerName(tempTowerName, isTowerNoOrderIncreasing);
            String tempNextLineTowerName = String.format("%s%s%s", tempLineName, splitFuhao, tempNextTowerName);
            Log.i(TAG, "(next)search wp by name: %s, %s, %s", tempLineName, tempNextTowerName, splitFuhao);
            if (!tempNextTowerName.equals(tempTowerName)) {
                String tempNextFileName = String.format("%s%s%s.json", tempLineName, splitFuhao, tempNextTowerName);
                if (wpFiles != null && !wpFiles.isEmpty()) {
                    for (WpInfo wpInfo : wpFiles) {
                        if (wpInfo.getFilePath().endsWith(tempNextFileName)) {
                            nextWpFilePath = wpInfo.getFilePath();
                            nextWpInfo = wpInfo;
                            break;
                        }
                    }
                }
            }

            Log.i(TAG, "(next)search wp by name res: %s", nextWpFilePath);
            if (nextWpFilePath != null) {
                //tv_wp_next.setText(tempNextLineTowerName);
                tv_wp_next.setCompoundDrawablesWithIntrinsicBounds(0, 0, R.mipmap.icon_yes, 0);
            } else {
                //tv_wp_next.setText("未找到航迹");
                tv_wp_next.setCompoundDrawablesWithIntrinsicBounds(0, 0, R.mipmap.icon_no, 0);
            }
        } else {
            //tv_wp_next.setText("未找到航迹");
            tv_wp_next.setCompoundDrawablesWithIntrinsicBounds(0, 0, R.mipmap.icon_no, 0);
        }

        String nextWpWarn = checkWpValid(nextWpInfo);
        if (TextUtils.isEmpty(nextWpWarn)) {
            ai_tower_record_wp_next_warn.setVisibility(View.GONE);
        } else {
            /* ai_tower_record_wp_next_warn.setText(nextWpWarn);
            ai_tower_record_wp_next_warn.setVisibility(View.VISIBLE); */

            nextWpFilePath = null;

            tv_wp_next.setCompoundDrawablesWithIntrinsicBounds(0, 0, R.mipmap.icon_no, 0);
        }
    }

    private String checkWpValid(@Nullable WpInfo wpInfo) {
        if (wpInfo == null) {
            return null;
        }
        double[] pos = wpInfo.getPos();
        if (pos == null || pos.length < 2) {
            return null;
        }
        // todo 距离超过120米；
        // todo 高度（坡度）差超过50米；
        double nextTowerTopShootPointLat = pos[0];
        double nextTowerTopShootPointLng = pos[1];
        double nextTowerTopShootPointAbsAlt = pos[2];
        double crtLat = AiriaDroneStatus.getDroneStatus().latitude;
        double crtLng = AiriaDroneStatus.getDroneStatus().longitude;
        Double crtAbsAlt = AiriaDroneStatus.getDroneStatus().absolutAlt;
        double distance = GpsUtils.distance(crtLat, crtLng, nextTowerTopShootPointLat, nextTowerTopShootPointLng);
        if (distance < 1.5) {
            Log.i(TAG, "checkWpValid: distance to near: %s", distance);
            return String.format("*无法使用，航迹过近: %.2f米", distance);
        }
        if (distance > 300) {
            Log.i(TAG, "checkWpValid: distance to far: %s", distance);
            return String.format("*无法使用，航迹过远: %.2f米", distance);
        }
        if (crtAbsAlt != null) {
            double slop = Math.toDegrees(Math.atan2(nextTowerTopShootPointAbsAlt - crtAbsAlt, distance));
            if (Math.abs(slop) > 50) {
                Log.i(TAG, "checkWpValid: slop invalid: %s", slop);
                return String.format("*无法使用，航迹坡度不合理: %.1f°", slop);
            }
        }
        return null;
    }

    private @Nullable PointSimpleData findTowerTopShootPoint(@Nullable List<PointSimpleData> list) {
        if (list == null || list.size() < 1) {
            return null;
        }
        String targetDevicePartName = "塔头上侧";
        for (PointSimpleData item : list) {
            if (targetDevicePartName.equals(item.getDevicePartName())) {
                return item;
            }
        }
        return null;
    }

    private void setLastConfig() {
        ct_no_leftM.check(true);
        ct_no_rightM.check(true);

        if (PeiWangNavHandler.getInstance().getLastTowerShotStrategy() != null) {
            TowerShotStrategy lastTowerShotStrategy = PeiWangNavHandler.getInstance().getLastTowerShotStrategy();
            if (lastTowerShotStrategy.noShootSide != null) {
                ct_no_leftF.check(lastTowerShotStrategy.noShootSide[0] == 1);
                ct_no_leftM.check(lastTowerShotStrategy.noShootSide[1] == 1);
                ct_no_leftB.check(lastTowerShotStrategy.noShootSide[2] == 1);
                ct_no_rightF.check(lastTowerShotStrategy.noShootSide[3] == 1);
                ct_no_rightM.check(lastTowerShotStrategy.noShootSide[4] == 1);
                ct_no_rightB.check(lastTowerShotStrategy.noShootSide[5] == 1);
            }

            NOSideDistanceET.setText(String.valueOf(lastTowerShotStrategy.noSideDistance));
            NoDownDistanceET.setText(String.valueOf(lastTowerShotStrategy.downHeightForNo));
            NoGimbalPitchET.setText(String.valueOf(lastTowerShotStrategy.gambalPitchForNo));

            if (lastTowerShotStrategy.noStrategy == 1) {
                noShotStrategyRG.check(R.id.rb_no_first);
            } else {
                noShotStrategyRG.check(R.id.rb_no_second);
            }

            allowShootTowerNo = lastTowerShotStrategy.shootTowerNo;
            switch_allow_shoot_tower_no.setChecked(allowShootTowerNo);
            ct_tower_no.setVisibility(allowShootTowerNo ? View.VISIBLE : View.GONE);
            et_device_gimbal_pitch.setText(String.valueOf(lastTowerShotStrategy.deviceGimbalPitch));
        }
    }

    private void proShootTowerNoChoice(PeiWangNavSetting peiWangNavSetting) {
        // 兼具：7点位，下降拍摄导线绝缘子，拍摄塔上设备
        if (!peiWangNavSetting.isShotAboveTower()/* && allowShootBianYaQi*/ && allowFlyDownShootKeyPoint) {
            ly_shoot_tower_no.setVisibility(View.VISIBLE);
        } else {
            ly_shoot_tower_no.setVisibility(View.GONE);
            allowShootTowerNo = false;
        }
        switch_allow_shoot_tower_no.setChecked(allowShootTowerNo);
        ct_tower_no.setVisibility(allowShootTowerNo ? View.VISIBLE : View.GONE);
    }

    public void setAllowDownState(boolean isAllowDown) {
        switch_allow_down.setChecked(isAllowDown);
        this.allowDown = isAllowDown;
    }

    @Override
    public void show() {
        focusNotAle();
        super.show();
        handleHideNavigation();
        findSelfWpByPos();
    }

    public void updateTowerAttr(TowerAttrBean towerAttrBean) {

        switch_allow_shoot_bianyaqi.setChecked(towerAttrBean.isTransformer() || towerAttrBean.isHasDevices());
        allowShootBianYaQi = switch_allow_shoot_bianyaqi.isChecked();
        proShootTowerNoChoice(mPeiWangNavSetting);

        check_tower_attribute_1.check(towerAttrBean.isFirstTower());
        check_tower_attribute_2.check(towerAttrBean.isLastTower());
        /*check_tower_attribute_3.check(towerAttrBean.isZhiChuTower());
        check_tower_attribute_5.check(towerAttrBean.isTransformer());*/

        /*if (towerAttrBean.isCornerTower()) {
            ly_check_tower_type.check(2);
            towerType = 3;
        } else*/
        if (towerAttrBean.isNaiZhang()) {
            ly_check_tower_type.check(1);
            towerType = 2;
        } else if (towerAttrBean.isStraightTower()) {
            ly_check_tower_type.check(0);
            towerType = 1;
        }
    }

    public float getDeviceGimbalPitch() {
        String gimbalPitch = et_device_gimbal_pitch.getText().toString().trim();
        return Float.parseFloat(gimbalPitch);
    }


    public double downHeightForNo() {
        return Double.parseDouble(NoDownDistanceET.getText().toString().trim());
    }

    public float gambalPitchForNo() {
        return Float.parseFloat(NoGimbalPitchET.getText().toString().trim());
    }

    public double noSideDistance() {
        return Double.parseDouble(NOSideDistanceET.getText().toString().trim());
    }

    public int[] getNOShootSide() {
        int[] shoot_side = new int[6];
        shoot_side[0] = ct_no_leftF.checked() ? 1 : 0;
        shoot_side[1] = ct_no_leftM.checked() ? 1 : 0;
        shoot_side[2] = ct_no_leftB.checked() ? 1 : 0;
        shoot_side[3] = ct_no_rightF.checked() ? 1 : 0;
        shoot_side[4] = ct_no_rightM.checked() ? 1 : 0;
        shoot_side[5] = ct_no_rightB.checked() ? 1 : 0;
        return shoot_side;
    }

    public int getNoStrategy() {
        return noStrategy;
    }
}
