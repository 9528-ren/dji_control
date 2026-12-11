package com.airia.drone.ui.dialog;

import android.content.Context;
import android.text.TextUtils;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.airia.drone.R;
import com.airia.drone.data.AiriaDroneStatus;
import com.airia.drone.ui.adapter.SpinnerAdapterBlack;
import com.fczw.aipatrol.autopilot.shudian.jijian.data.JiJianTowerSideShootSetting;
import com.fczw.aipatrol.util.DateOrTimeFormatUtil;
import com.fczw.aipatrol.util.LineRuleUtils;
import com.fczw.aipatrol.util.ToastUtils;

import java.util.Locale;

public class AINavigationDialog extends CustomDialog {

    /**
     * 0为配网，1为基建, 2为输电快巡
     */
    private int mode = 0;

    private float velocityControlCoefficient = 0.7f;
    private float safeAlt = 20;
    private double peiWangShotDistance = 2.7, peiwangShotMinRectScale = 0.45;
    private TextView tv_kuaiXun_chose_dialog_ai_navigation_setting,
            tv_peiwang_chose_dialog_ai_navigation_setting,
            tv_jijian_chose_dialog_ai_navigation_setting,
            tv_velocity_control_dialog_ai_navigation_setting,
            tv_peiwang_shot_distance_dialog_ai_navigation_setting,
            tv_peiwang_shot_rect_scale_dialog_ai_navigation_setting,
            tv_negative_dialog_ai_navigation_setting, tv_positive_dialog_ai_navigation_setting;
    private EditText et_safeAlt_dialog_ai_navigation_setting,
            edittext_line_name_peiwang_dialog_ai_navigation_setting,
            edittext_tower_no_peiwang_dialog_ai_navigation_setting,
            et_gimbal_pitch_peiwang_dialog_ai_navigation_setting,
            et_task_name_jijian_dialog_ai_navigation_setting,
            et_tower_name_jijian_dialog_ai_navigation_setting,
            et_line_name_jijian_dialog_ai_navigation_setting,
            et_kuaiXun_tower_width_min_setting,
            et_kuaiXun_tower_width_max_setting;
    private SeekBar seekbar_velocity_control_dialog_ai_navigation_setting, seekbar_peiwang_shot_distance_dialog_ai_navigation_setting, seekbar_peiwang_shot_rect_scale_dialog_ai_navigation_setting;
    private LinearLayout ll_peiwang_dialog_ai_navigation_setting, ll_jijian_dialog_ai_navigation_setting, ll_kuaiXun_dialog_ai_navigation_setting,
            ll_task_jijian_dialog_ai_navigation_setting;
    private RadioGroup rg_line_direction_peiwang_dialog_ai_navigation_setting, rg_tower_type_jijian_dialog_ai_navigation_setting, rg_line_name_jijian_dialog_ai_navigation_setting;
    private Switch switch_fly_tower_reccord_order_peiwang_dialog_ai_navigation_setting, switch_tower_shot_peiwang_dialog_ai_navigation_setting, switch_thermal_need_peiwang_dialog_ai_navigation_setting;

    private Spinner spinner_line_name_jijian_dialog_ai_navigation_setting;
    private SpinnerAdapterBlack mJiJianLineNameAdapter;

    private EditText et_jijian_forward_back_distance_setting, et_jijian_side_distance_setting;
    private Spinner spinner_jijian_forward_back_top_ratios_setting;
    private SpinnerAdapterBlack mJiJianForwardTopRatiosAdapter;
    private Spinner spinner_jijian_side_top_ratios_setting;
    private SpinnerAdapterBlack mJiJianSideTopRatiosAdapter;
    private Spinner spinner_jijian_forward_back_middle_ratios_setting;
    private SpinnerAdapterBlack mJiJianForwardMiddleRatiosAdapter;
    private Spinner spinner_jijian_side_middle_ratios_setting;
    private SpinnerAdapterBlack mJiJianSideMiddleRatiosAdapter;
    private Spinner spinner_jijian_forward_back_bottom_ratios_setting;
    private SpinnerAdapterBlack mJiJianForwardBottomRatiosAdapter;
    private Spinner spinner_jijian_side_bottom_ratios_setting;
    private SpinnerAdapterBlack mJiJianSideBottomRatiosAdapter;
    private Spinner spinner_jijian_forward_back_keypoint_ratios_setting;
    private SpinnerAdapterBlack mJiJianForwardKeypointRatiosAdapter;
    private Spinner spinner_jijian_side_keypoint_ratios_setting;
    private SpinnerAdapterBlack mJiJianSideKeypointRatiosAdapter;

    //线路前进方向，前后左右
    private int direction = -1;
    private double nextTowerDirection = -200;


    public boolean isOrderIncrease() {
        return orderIncrease;
    }

    /**
     * 塔号按递增顺序
     */
    private boolean orderIncrease = true;

    //是否拍四周和通道的照片
    private boolean needShotOthers = true;

    private boolean needThermal = false;

    private int gimbalPitchForShotFourSide = -50;
    private String lineName, towerName, taskName;
    private long firstTowerNo = -1;
    private int towerType = -1;
    private boolean needWriteTaskInfo = true;

    /**
     * 基建选择线路名称index
     */
    private int lineNameIndex = -1;

    private String[] lineNames;

    /**
     * 基建四面拍照距离和焦距参数
     */
    private JiJianTowerSideShootSetting forwardAndBackwardTowerSideShootSetting =
            new JiJianTowerSideShootSetting(25, 10, 10, 15, 20);
    private JiJianTowerSideShootSetting leftAndRightTowerSideShootSetting =
            new JiJianTowerSideShootSetting(15, 10, 10, 15, 20);

    public int getMode() {
        return mode;
    }

    public float getSafeAlt() {
        return safeAlt;
    }

    public int getGimbalPitchForShotFourSide() {
        return gimbalPitchForShotFourSide;
    }

    public boolean isPeiWangTowerNeedShotOthers() {
        return needShotOthers;
    }

    public boolean isPeiWangTowerNeedThermalPhoto() {
        return needThermal;
    }


    public float getVelocityControlCoefficient() {
        return velocityControlCoefficient;
    }

    public double getPeiWangShotDistance() {
        return peiWangShotDistance;
    }

    public double getPeiwangShotMinRectScale() {
        return peiwangShotMinRectScale;
    }

    public double getNextTowerDirection() {
        return nextTowerDirection;
    }

    public long getFirstTowerNo() {
        return firstTowerNo;
    }

    public String getLineName() {
        return lineName;
    }

    public String getTowerName() {
        return towerName;
    }

    public String getTaskName() {
        return taskName;
    }

    public int getTowerType() {
        return towerType;
    }

    public int getLineNameIndex() {
        return lineNameIndex;
    }

    public JiJianTowerSideShootSetting getForwardAndBackwardTowerSideShootSetting() {
        return forwardAndBackwardTowerSideShootSetting;
    }

    public JiJianTowerSideShootSetting getLeftAndRightTowerSideShootSetting() {
        return leftAndRightTowerSideShootSetting;
    }

    public int getKuaiXunTowerMin() {
        return Integer.parseInt(et_kuaiXun_tower_width_min_setting.getText().toString());
    }

    public int getKuaiXunTowerMax() {
        return Integer.parseInt(et_kuaiXun_tower_width_max_setting.getText().toString());
    }

    public void setLineName(Context context, String[] lineNames) {
        this.lineNames = lineNames;
        mJiJianLineNameAdapter = null;
        mJiJianLineNameAdapter = new SpinnerAdapterBlack(context, R.layout.settings_spinner_checked_text, this.lineNames, spinner_line_name_jijian_dialog_ai_navigation_setting);
        mJiJianLineNameAdapter.setDropDownViewResource(R.layout.spinner_item_layout_black);
        spinner_line_name_jijian_dialog_ai_navigation_setting.setAdapter(mJiJianLineNameAdapter);
    }

    public AINavigationDialog(Context context, int width, int height, String defaultLineName, int isAssignTask, String[] lineNames, @NonNull onDialogButtonClickCallback clickCallback) {
        super(context, R.layout.dialog_ai_navigation_setting, R.style.myDialogTheme);
        setCancelable(false);
        this.lineNames = lineNames;
        tv_peiwang_chose_dialog_ai_navigation_setting =
                findViewById(R.id.tv_peiwang_chose_dialog_ai_navigation_setting);
        tv_peiwang_chose_dialog_ai_navigation_setting.setOnClickListener(v -> {
            mode = 0;
            ll_peiwang_dialog_ai_navigation_setting.setVisibility(View.VISIBLE);
            ll_jijian_dialog_ai_navigation_setting.setVisibility(View.GONE);
            ll_kuaiXun_dialog_ai_navigation_setting.setVisibility(View.GONE);
            tv_peiwang_chose_dialog_ai_navigation_setting.setSelected(true);
            tv_jijian_chose_dialog_ai_navigation_setting.setSelected(false);
            tv_kuaiXun_chose_dialog_ai_navigation_setting.setSelected(false);
        });
        tv_jijian_chose_dialog_ai_navigation_setting =
                findViewById(R.id.tv_jijian_chose_dialog_ai_navigation_setting);
        tv_jijian_chose_dialog_ai_navigation_setting.setOnClickListener(v -> {
            mode = 1;
            ll_peiwang_dialog_ai_navigation_setting.setVisibility(View.GONE);
            ll_jijian_dialog_ai_navigation_setting.setVisibility(View.VISIBLE);
            ll_kuaiXun_dialog_ai_navigation_setting.setVisibility(View.GONE);
            tv_peiwang_chose_dialog_ai_navigation_setting.setSelected(false);
            tv_jijian_chose_dialog_ai_navigation_setting.setSelected(true);
            tv_kuaiXun_chose_dialog_ai_navigation_setting.setSelected(false);
        });

        tv_kuaiXun_chose_dialog_ai_navigation_setting =
                findViewById(R.id.tv_kuaiXun_chose_dialog_ai_navigation_setting);
        tv_kuaiXun_chose_dialog_ai_navigation_setting.setOnClickListener(v -> {
            mode = 2;
            ll_peiwang_dialog_ai_navigation_setting.setVisibility(View.GONE);
            ll_jijian_dialog_ai_navigation_setting.setVisibility(View.GONE);
            ll_kuaiXun_dialog_ai_navigation_setting.setVisibility(View.VISIBLE);
            tv_peiwang_chose_dialog_ai_navigation_setting.setSelected(false);
            tv_jijian_chose_dialog_ai_navigation_setting.setSelected(false);
            tv_kuaiXun_chose_dialog_ai_navigation_setting.setSelected(true);
        });

        tv_peiwang_chose_dialog_ai_navigation_setting.setSelected(true);
        tv_jijian_chose_dialog_ai_navigation_setting.setSelected(false);
        tv_kuaiXun_chose_dialog_ai_navigation_setting.setSelected(false);

        et_safeAlt_dialog_ai_navigation_setting =
                findViewById(R.id.et_safeAlt_dialog_ai_navigation_setting);


        tv_velocity_control_dialog_ai_navigation_setting =
                findViewById(R.id.tv_velocity_control_dialog_ai_navigation_setting);
        seekbar_velocity_control_dialog_ai_navigation_setting =
                findViewById(R.id.seekbar_velocity_control_dialog_ai_navigation_setting);
        seekbar_velocity_control_dialog_ai_navigation_setting.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                velocityControlCoefficient = progress / 100f;
                String desc = String.format(Locale.CHINESE, "%.1f", velocityControlCoefficient);
                tv_velocity_control_dialog_ai_navigation_setting.setText(desc);
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {

            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {

            }
        });

        //配网
        initPeiWangSettings(defaultLineName);

        //基建
        initJiJianSettings(context, isAssignTask, defaultLineName);

        //输电快巡
        initKuaiXunSettings(context);

        tv_negative_dialog_ai_navigation_setting = findViewById(R.id.tv_negative_dialog_ai_navigation_setting);
        tv_negative_dialog_ai_navigation_setting.setOnClickListener(v -> {
            dismiss();
            clickCallback.onNegativeClick();
        });

        tv_positive_dialog_ai_navigation_setting = findViewById(R.id.tv_positive_dialog_ai_navigation_setting);
        tv_positive_dialog_ai_navigation_setting.setOnClickListener(v -> {
            if (TextUtils.isEmpty(et_safeAlt_dialog_ai_navigation_setting.getText())) {
                ToastUtils.setResultToToast("请填写安全高度");
                return;
            }
            safeAlt = Float.parseFloat(et_safeAlt_dialog_ai_navigation_setting.getText().toString());
            if (!AiriaDroneStatus.getDroneStatus().onFlying && safeAlt < 3) {
                ToastUtils.setResultToToast("地面起飞安全高度不能低于3米，请修改");
                return;
            }

            boolean checkOK = false;
            if (mode == 0) {
                checkOK = confirmPeiWangSettings();
            } else if (mode == 1) {
                checkOK = confirmJiJianSettings(context, defaultLineName);
            } else if (mode == 2) {
                checkOK = confirmKuaiXunSettings();
            }
            if (!checkOK) {
                return;
            }

            dismiss();
            clickCallback.onPositiveClick();
        });
    }

    @Override
    public void show() {
        super.show();
        if (et_safeAlt_dialog_ai_navigation_setting != null && AiriaDroneStatus.getDroneStatus().relativeAlt > 5) {
            et_safeAlt_dialog_ai_navigation_setting.setText(String.valueOf(Math.round(AiriaDroneStatus.getDroneStatus().relativeAlt)));
        }
        if (this.lineNames.length > 0) {
            rg_line_name_jijian_dialog_ai_navigation_setting.setVisibility(View.VISIBLE);
            if (rg_line_name_jijian_dialog_ai_navigation_setting.getCheckedRadioButtonId() == R.id.rb_exit_jijian_dialog_ai_navigation_setting) {
                spinner_line_name_jijian_dialog_ai_navigation_setting.setVisibility(View.VISIBLE);
                et_line_name_jijian_dialog_ai_navigation_setting.setVisibility(View.GONE);
            } else {
                spinner_line_name_jijian_dialog_ai_navigation_setting.setVisibility(View.GONE);
                et_line_name_jijian_dialog_ai_navigation_setting.setVisibility(View.VISIBLE);
                lineNameIndex = -1;
            }
        } else {
            rg_line_name_jijian_dialog_ai_navigation_setting.setVisibility(View.GONE);
            spinner_line_name_jijian_dialog_ai_navigation_setting.setVisibility(View.GONE);
            et_line_name_jijian_dialog_ai_navigation_setting.setVisibility(View.VISIBLE);
            lineNameIndex = -1;
        }
    }

    private void initPeiWangSettings(String defaultLineName) {
        ll_peiwang_dialog_ai_navigation_setting = findViewById(R.id.ll_peiwang_dialog_ai_navigation_setting);
        rg_line_direction_peiwang_dialog_ai_navigation_setting = findViewById(R.id.rg_line_direction_peiwang_dialog_ai_navigation_setting);
        rg_line_direction_peiwang_dialog_ai_navigation_setting.setOnCheckedChangeListener((group, checkedId) -> {
            switch (checkedId) {
                case R.id.rb_front_peiwang_dialog_ai_navigation_setting:
                    direction = 0;
                    break;
                case R.id.rb_right_peiwang_dialog_ai_navigation_setting:
                    direction = 1;
                    break;
                case R.id.rb_back_peiwang_dialog_ai_navigation_setting:
                    direction = 2;
                    break;
                case R.id.rb_left_peiwang_dialog_ai_navigation_setting:
                    direction = 3;
                    break;
            }
        });
        edittext_line_name_peiwang_dialog_ai_navigation_setting =
                findViewById(R.id.edittext_line_name_peiwang_dialog_ai_navigation_setting);
        edittext_line_name_peiwang_dialog_ai_navigation_setting.setText(defaultLineName);
        edittext_tower_no_peiwang_dialog_ai_navigation_setting = findViewById(R.id.edittext_tower_no_peiwang_dialog_ai_navigation_setting);
        switch_fly_tower_reccord_order_peiwang_dialog_ai_navigation_setting = findViewById(R.id.switch_tower_reccord_order_peiwang_dialog_ai_navigation_setting);
        switch_fly_tower_reccord_order_peiwang_dialog_ai_navigation_setting.setOnCheckedChangeListener((buttonView, isChecked) -> orderIncrease = isChecked);

        switch_tower_shot_peiwang_dialog_ai_navigation_setting = findViewById(R.id.switch_tower_shot_peiwang_dialog_ai_navigation_setting);
        switch_tower_shot_peiwang_dialog_ai_navigation_setting.setOnCheckedChangeListener((buttonView, isChecked) -> needShotOthers = isChecked);
        switch_thermal_need_peiwang_dialog_ai_navigation_setting = findViewById(R.id.switch_thermal_need_peiwang_dialog_ai_navigation_setting);
        switch_thermal_need_peiwang_dialog_ai_navigation_setting.setOnCheckedChangeListener((buttonView, isChecked) -> needThermal = isChecked);
        tv_peiwang_shot_distance_dialog_ai_navigation_setting =
                findViewById(R.id.tv_peiwang_shot_distance_dialog_ai_navigation_setting);
        seekbar_peiwang_shot_distance_dialog_ai_navigation_setting =
                findViewById(R.id.seekbar_peiwang_shot_distance_dialog_ai_navigation_setting);
        seekbar_peiwang_shot_distance_dialog_ai_navigation_setting.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                peiWangShotDistance = progress / 10f;
                String desc = String.format(Locale.CHINESE, "%.1f", peiWangShotDistance);
                tv_peiwang_shot_distance_dialog_ai_navigation_setting.setText(desc);
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {

            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {

            }
        });
        tv_peiwang_shot_rect_scale_dialog_ai_navigation_setting =
                findViewById(R.id.tv_peiwang_shot_rect_scale_dialog_ai_navigation_setting);
        seekbar_peiwang_shot_rect_scale_dialog_ai_navigation_setting =
                findViewById(R.id.seekbar_peiwang_shot_rect_scale_dialog_ai_navigation_setting);
        seekbar_peiwang_shot_rect_scale_dialog_ai_navigation_setting.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                peiwangShotMinRectScale = progress / 100f;
                String desc = String.format(Locale.CHINESE, "%.2f", peiwangShotMinRectScale);
                tv_peiwang_shot_rect_scale_dialog_ai_navigation_setting.setText(desc);
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {

            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {

            }
        });
        et_gimbal_pitch_peiwang_dialog_ai_navigation_setting = findViewById(R.id.et_gimbal_pitch_peiwang_dialog_ai_navigation_setting);

    }

    private boolean confirmPeiWangSettings() {
        if (TextUtils.isEmpty(edittext_line_name_peiwang_dialog_ai_navigation_setting.getText())) {
            ToastUtils.setResultToToast("请填写线路名称");
            return false;
        }
        lineName = edittext_line_name_peiwang_dialog_ai_navigation_setting.getText().toString();

        if (LineRuleUtils.checkLineNameError(lineName)) {
            ToastUtils.setResultToToast("请按照按照默认提示的 多少kV什么线 的格式填写线路名称");
            return false;
        }
        if (lineName.trim().contains(" ")) {
            ToastUtils.setResultToToast("线路名称中不允许有空格");
            return false;
        }
        if (TextUtils.isEmpty(edittext_tower_no_peiwang_dialog_ai_navigation_setting.getText())) {
            ToastUtils.setResultToToast("请填写杆塔编号");
            return false;
        }
        if (needShotOthers && TextUtils.isEmpty(et_gimbal_pitch_peiwang_dialog_ai_navigation_setting.getText())) {
            ToastUtils.setResultToToast("请填写四周拍照云台角度，角度范围为-90到0之间");
            return false;
        } else {
            try {
                gimbalPitchForShotFourSide = Integer.parseInt(et_gimbal_pitch_peiwang_dialog_ai_navigation_setting.getText().toString().trim());
            } catch (NumberFormatException e) {
                ToastUtils.setResultToToast("请正确填写四周拍照云台角度，角度范围为-90到0之间");
                return false;
            }
        }
        firstTowerNo = Long.parseLong(edittext_tower_no_peiwang_dialog_ai_navigation_setting.getText().toString());
        if (firstTowerNo < 0) {
            ToastUtils.setResultToToast("请输入大于0的杆塔号");
            return false;
        }
        towerName = String.format(Locale.CHINESE, "#%03d", firstTowerNo);
        if (direction < 0) {
            ToastUtils.setResultToToast("请选择线路前进方向");
            return false;
        }
        double currentHead = AiriaDroneStatus.getDroneStatus().aircraftYaw;
        switch (direction) {
            case 0:
                nextTowerDirection = currentHead;
                break;
            case 1:
                nextTowerDirection = currentHead + 90;
                break;
            case 2:
                nextTowerDirection = currentHead + 180;
                break;
            case 3:
                nextTowerDirection = currentHead - 90;
                break;
            default:
                break;

        }
        if (nextTowerDirection > 180) {
            nextTowerDirection = nextTowerDirection - 360;
        } else if (nextTowerDirection < -180) {
            nextTowerDirection = nextTowerDirection + 360;
        }
        return true;
    }

    private void initJiJianSettings(Context context, int isAssignTask, String defaultLineName) {
        ll_jijian_dialog_ai_navigation_setting = findViewById(R.id.ll_jijian_dialog_ai_navigation_setting);
        rg_tower_type_jijian_dialog_ai_navigation_setting = findViewById(R.id.rg_tower_type_jijian_dialog_ai_navigation_setting);
        rg_tower_type_jijian_dialog_ai_navigation_setting.setOnCheckedChangeListener((group, checkedId) -> {
            switch (checkedId) {
                case R.id.rb_tower_type_nzt_jijian_dialog_ai_navigation_setting:
                    towerType = 0;
                    break;
                case R.id.rb_tower_type_zxt_jijian_dialog_ai_navigation_setting:
                case R.id.rb_tower_type_zdt_jijian_dialog_ai_navigation_setting:
                    towerType = 1;
                    break;
            }
        });

        initTaskSettings(context, isAssignTask, defaultLineName);
        initJiJianPhotoSettings(context);

    }

    private void initKuaiXunSettings(Context context) {
        ll_kuaiXun_dialog_ai_navigation_setting = findViewById(R.id.ll_kuaiXun_dialog_ai_navigation_setting);
        et_kuaiXun_tower_width_min_setting = findViewById(R.id.et_kuaiXun_tower_width_min_setting);
        et_kuaiXun_tower_width_max_setting = findViewById(R.id.et_kuaiXun_tower_width_max_setting);
    }


    private void initTaskSettings(Context context, int isAssignTask, String defaultLineName) {
        ll_task_jijian_dialog_ai_navigation_setting = findViewById(R.id.ll_task_info_jijian_dialog_ai_navigation_setting);
        if (isAssignTask == 1) {
            needWriteTaskInfo = false;
            ll_task_jijian_dialog_ai_navigation_setting.setVisibility(View.GONE);
        } else {
            needWriteTaskInfo = true;
            ll_task_jijian_dialog_ai_navigation_setting.setVisibility(View.VISIBLE);
        }

        et_task_name_jijian_dialog_ai_navigation_setting = findViewById(R.id.et_task_name_jijian_dialog_ai_navigation_setting);
        et_task_name_jijian_dialog_ai_navigation_setting.setText("基建测试" + DateOrTimeFormatUtil.getDateAndSecondTmp(System.currentTimeMillis()));
        et_tower_name_jijian_dialog_ai_navigation_setting = findViewById(R.id.et_tower_name_jijian_dialog_ai_navigation_setting);
        et_tower_name_jijian_dialog_ai_navigation_setting.setText("#001");

        rg_line_name_jijian_dialog_ai_navigation_setting = findViewById(R.id.rg_line_name_jijian_dialog_ai_navigation_setting);
        spinner_line_name_jijian_dialog_ai_navigation_setting = findViewById(R.id.spinner_line_name_jijian_dialog_ai_navigation_setting);
        et_line_name_jijian_dialog_ai_navigation_setting = findViewById(R.id.et_line_name_jijian_dialog_ai_navigation_setting);
        rg_line_name_jijian_dialog_ai_navigation_setting.check(R.id.rb_create_jijian_dialog_ai_navigation_setting);
        rg_line_name_jijian_dialog_ai_navigation_setting.setVisibility(View.GONE);
        spinner_line_name_jijian_dialog_ai_navigation_setting.setVisibility(View.GONE);
        et_line_name_jijian_dialog_ai_navigation_setting.setVisibility(View.VISIBLE);
        rg_line_name_jijian_dialog_ai_navigation_setting.setOnCheckedChangeListener((group, checkedId) -> {
            switch (checkedId) {
                case R.id.rb_create_jijian_dialog_ai_navigation_setting:
                    spinner_line_name_jijian_dialog_ai_navigation_setting.setVisibility(View.GONE);
                    et_line_name_jijian_dialog_ai_navigation_setting.setVisibility(View.VISIBLE);
                    lineNameIndex = -1;
                    break;
                case R.id.rb_exit_jijian_dialog_ai_navigation_setting:
                    spinner_line_name_jijian_dialog_ai_navigation_setting.setVisibility(View.VISIBLE);
                    et_line_name_jijian_dialog_ai_navigation_setting.setVisibility(View.GONE);
                    break;
            }
        });
        et_line_name_jijian_dialog_ai_navigation_setting.setText(defaultLineName);
        mJiJianLineNameAdapter = new SpinnerAdapterBlack(context, R.layout.settings_spinner_checked_text, this.lineNames, spinner_line_name_jijian_dialog_ai_navigation_setting);
        mJiJianLineNameAdapter.setDropDownViewResource(R.layout.spinner_item_layout_black);
        spinner_line_name_jijian_dialog_ai_navigation_setting.setAdapter(mJiJianLineNameAdapter);
    }

    /**
     * 初始化基建四向拍照的距离和焦距
     *
     * @param context
     */
    private void initJiJianPhotoSettings(Context context) {
        et_jijian_forward_back_distance_setting = this.findViewById(R.id.et_jijian_forward_back_distance_setting);
        et_jijian_forward_back_distance_setting.setText(Double.toString(forwardAndBackwardTowerSideShootSetting.horizontalDistanceToTowerCenter));
        et_jijian_side_distance_setting = this.findViewById(R.id.et_jijian_side_distance_setting);
        et_jijian_side_distance_setting.setText(Double.toString(leftAndRightTowerSideShootSetting.horizontalDistanceToTowerCenter));

        spinner_jijian_forward_back_top_ratios_setting = this.findViewById(R.id.spinner_jijian_forward_back_top_ratios_setting);
        mJiJianForwardTopRatiosAdapter = new SpinnerAdapterBlack(context, R.layout.settings_spinner_checked_text, context.getResources()
                .getStringArray(R.array.super_photo_zoom_ratios), spinner_jijian_forward_back_top_ratios_setting);
        mJiJianForwardTopRatiosAdapter.setDropDownViewResource(R.layout.spinner_item_layout_black);
        spinner_jijian_forward_back_top_ratios_setting.setAdapter(mJiJianForwardTopRatiosAdapter);
        setRatiosSpinnerSelection(context, forwardAndBackwardTowerSideShootSetting.topZoomRatios, R.array.super_photo_zoom_ratios, spinner_jijian_forward_back_top_ratios_setting);

        spinner_jijian_side_top_ratios_setting = this.findViewById(R.id.spinner_jijian_side_top_ratios_setting);
        mJiJianSideTopRatiosAdapter = new SpinnerAdapterBlack(context, R.layout.settings_spinner_checked_text, context.getResources()
                .getStringArray(R.array.super_photo_zoom_ratios), spinner_jijian_side_top_ratios_setting);
        mJiJianSideTopRatiosAdapter.setDropDownViewResource(R.layout.spinner_item_layout_black);
        spinner_jijian_side_top_ratios_setting.setAdapter(mJiJianSideTopRatiosAdapter);
        setRatiosSpinnerSelection(context, leftAndRightTowerSideShootSetting.topZoomRatios, R.array.super_photo_zoom_ratios, spinner_jijian_side_top_ratios_setting);

        spinner_jijian_forward_back_middle_ratios_setting = this.findViewById(R.id.spinner_jijian_forward_back_middle_ratios_setting);
        mJiJianForwardMiddleRatiosAdapter = new SpinnerAdapterBlack(context, R.layout.settings_spinner_checked_text, context.getResources()
                .getStringArray(R.array.super_photo_zoom_ratios), spinner_jijian_forward_back_middle_ratios_setting);
        mJiJianForwardMiddleRatiosAdapter.setDropDownViewResource(R.layout.spinner_item_layout_black);
        spinner_jijian_forward_back_middle_ratios_setting.setAdapter(mJiJianForwardMiddleRatiosAdapter);
        setRatiosSpinnerSelection(context, forwardAndBackwardTowerSideShootSetting.middleZoomRatios, R.array.super_photo_zoom_ratios, spinner_jijian_forward_back_middle_ratios_setting);

        spinner_jijian_side_middle_ratios_setting = this.findViewById(R.id.spinner_jijian_side_middle_ratios_setting);
        mJiJianSideMiddleRatiosAdapter = new SpinnerAdapterBlack(context, R.layout.settings_spinner_checked_text, context.getResources()
                .getStringArray(R.array.super_photo_zoom_ratios), spinner_jijian_side_middle_ratios_setting);
        mJiJianSideMiddleRatiosAdapter.setDropDownViewResource(R.layout.spinner_item_layout_black);
        spinner_jijian_side_middle_ratios_setting.setAdapter(mJiJianSideMiddleRatiosAdapter);
        setRatiosSpinnerSelection(context, leftAndRightTowerSideShootSetting.middleZoomRatios, R.array.super_photo_zoom_ratios, spinner_jijian_side_middle_ratios_setting);

        spinner_jijian_forward_back_bottom_ratios_setting = this.findViewById(R.id.spinner_jijian_forward_back_bottom_ratios_setting);
        mJiJianForwardBottomRatiosAdapter = new SpinnerAdapterBlack(context, R.layout.settings_spinner_checked_text, context.getResources()
                .getStringArray(R.array.super_photo_zoom_ratios), spinner_jijian_forward_back_bottom_ratios_setting);
        mJiJianForwardBottomRatiosAdapter.setDropDownViewResource(R.layout.spinner_item_layout_black);
        spinner_jijian_forward_back_bottom_ratios_setting.setAdapter(mJiJianForwardBottomRatiosAdapter);
        setRatiosSpinnerSelection(context, forwardAndBackwardTowerSideShootSetting.bottomZoomRatios, R.array.super_photo_zoom_ratios, spinner_jijian_forward_back_bottom_ratios_setting);

        spinner_jijian_side_bottom_ratios_setting = this.findViewById(R.id.spinner_jijian_side_bottom_ratios_setting);
        mJiJianSideBottomRatiosAdapter = new SpinnerAdapterBlack(context, R.layout.settings_spinner_checked_text, context.getResources()
                .getStringArray(R.array.super_photo_zoom_ratios), spinner_jijian_side_bottom_ratios_setting);
        mJiJianSideBottomRatiosAdapter.setDropDownViewResource(R.layout.spinner_item_layout_black);
        spinner_jijian_side_bottom_ratios_setting.setAdapter(mJiJianSideBottomRatiosAdapter);
        setRatiosSpinnerSelection(context, leftAndRightTowerSideShootSetting.bottomZoomRatios, R.array.super_photo_zoom_ratios, spinner_jijian_side_bottom_ratios_setting);

        spinner_jijian_forward_back_keypoint_ratios_setting = this.findViewById(R.id.spinner_jijian_forward_back_keypoint_ratios_setting);
        mJiJianForwardKeypointRatiosAdapter = new SpinnerAdapterBlack(context, R.layout.settings_spinner_checked_text, context.getResources()
                .getStringArray(R.array.photo_zoom_ratios), spinner_jijian_forward_back_keypoint_ratios_setting);
        mJiJianForwardKeypointRatiosAdapter.setDropDownViewResource(R.layout.spinner_item_layout_black);
        spinner_jijian_forward_back_keypoint_ratios_setting.setAdapter(mJiJianForwardKeypointRatiosAdapter);
        setRatiosSpinnerSelection(context, forwardAndBackwardTowerSideShootSetting.keypointZoomRatios, R.array.photo_zoom_ratios, spinner_jijian_forward_back_keypoint_ratios_setting);

        spinner_jijian_side_keypoint_ratios_setting = this.findViewById(R.id.spinner_jijian_side_keypoint_ratios_setting);
        mJiJianSideKeypointRatiosAdapter = new SpinnerAdapterBlack(context, R.layout.settings_spinner_checked_text, context.getResources()
                .getStringArray(R.array.photo_zoom_ratios), spinner_jijian_side_keypoint_ratios_setting);
        mJiJianSideKeypointRatiosAdapter.setDropDownViewResource(R.layout.spinner_item_layout_black);
        spinner_jijian_side_keypoint_ratios_setting.setAdapter(mJiJianSideKeypointRatiosAdapter);
        setRatiosSpinnerSelection(context, leftAndRightTowerSideShootSetting.keypointZoomRatios, R.array.photo_zoom_ratios, spinner_jijian_side_keypoint_ratios_setting);

    }

    private void setRatiosSpinnerSelection(Context context, double defaultRatios, int ratiosResId, Spinner ratiosSpinner) {
        String[] ratios = context.getResources().getStringArray(ratiosResId);
        for (int i = 0; i < ratios.length; i++) {
            if (defaultRatios == Double.parseDouble(ratios[i])) {
                ratiosSpinner.setSelection(i);
            }
        }
    }

    private boolean confirmJiJianSettings(Context context, String defaultLineName) {
        if (towerType < 0) {
            ToastUtils.setResultToToast("请选择杆塔类型");
            return false;
        }
        if (TextUtils.isEmpty(et_task_name_jijian_dialog_ai_navigation_setting.getText())) {
            ToastUtils.setResultToToast("请填写任务名称");
            return false;
        }
        taskName = et_task_name_jijian_dialog_ai_navigation_setting.getText().toString();
        if (TextUtils.isEmpty(et_tower_name_jijian_dialog_ai_navigation_setting.getText())) {
            ToastUtils.setResultToToast("请填写杆塔编号");
            return false;
        }
        towerName = et_tower_name_jijian_dialog_ai_navigation_setting.getText().toString();

        if (et_line_name_jijian_dialog_ai_navigation_setting.getVisibility() == View.VISIBLE) {
            if (TextUtils.isEmpty(et_line_name_jijian_dialog_ai_navigation_setting.getText())) {
                ToastUtils.setResultToToast("请填写线路名称");
                return false;
            }
            lineName = et_line_name_jijian_dialog_ai_navigation_setting.getText().toString();
            if (lineName.trim().contains(" ")) {
                ToastUtils.setResultToToast("线路名称中不允许有空格");
                return false;
            }
        } else {
            if (lineNames != null) {
                lineName = lineNames[(int) spinner_line_name_jijian_dialog_ai_navigation_setting.getSelectedItemId()];
                lineNameIndex = (int) spinner_line_name_jijian_dialog_ai_navigation_setting.getSelectedItemId();
            } else {
                lineName = defaultLineName;
            }
        }

        if (TextUtils.isEmpty(et_jijian_forward_back_distance_setting.getText())) {
            ToastUtils.setResultToToast("请填写前后侧拍照距离");
            return false;
        }
        double forwardDistance = Double.parseDouble(String.valueOf(et_jijian_forward_back_distance_setting.getText()));
        double forwardTopRatios = Double.parseDouble(context.getResources().getStringArray(R.array.super_photo_zoom_ratios)[(int) spinner_jijian_forward_back_top_ratios_setting.getSelectedItemId()]);
        double forwardMiddleRatios = Double.parseDouble(context.getResources().getStringArray(R.array.super_photo_zoom_ratios)[(int) spinner_jijian_forward_back_middle_ratios_setting.getSelectedItemId()]);
        double forwardBottomRatios = Double.parseDouble(context.getResources().getStringArray(R.array.super_photo_zoom_ratios)[(int) spinner_jijian_forward_back_bottom_ratios_setting.getSelectedItemId()]);
        double forwardKeypointRatios = Double.parseDouble(context.getResources().getStringArray(R.array.photo_zoom_ratios)[(int) spinner_jijian_forward_back_keypoint_ratios_setting.getSelectedItemId()]);
        forwardAndBackwardTowerSideShootSetting.horizontalDistanceToTowerCenter = forwardDistance;
        forwardAndBackwardTowerSideShootSetting.topZoomRatios = forwardTopRatios;
        forwardAndBackwardTowerSideShootSetting.middleZoomRatios = forwardMiddleRatios;
        forwardAndBackwardTowerSideShootSetting.bottomZoomRatios = forwardBottomRatios;
        forwardAndBackwardTowerSideShootSetting.keypointZoomRatios = forwardKeypointRatios;

        if (TextUtils.isEmpty(et_jijian_side_distance_setting.getText())) {
            ToastUtils.setResultToToast("请填写左右侧拍照距离");
            return false;
        }
        double sideDistance = Double.parseDouble(String.valueOf(et_jijian_side_distance_setting.getText()));
        double sideTopRatios = Double.parseDouble(context.getResources().getStringArray(R.array.super_photo_zoom_ratios)[(int) spinner_jijian_side_top_ratios_setting.getSelectedItemId()]);
        double sideMiddleRatios = Double.parseDouble(context.getResources().getStringArray(R.array.super_photo_zoom_ratios)[(int) spinner_jijian_side_middle_ratios_setting.getSelectedItemId()]);
        double sideBottomRatios = Double.parseDouble(context.getResources().getStringArray(R.array.super_photo_zoom_ratios)[(int) spinner_jijian_side_bottom_ratios_setting.getSelectedItemId()]);
        double sideKeypointRatios = Double.parseDouble(context.getResources().getStringArray(R.array.photo_zoom_ratios)[(int) spinner_jijian_side_keypoint_ratios_setting.getSelectedItemId()]);
        leftAndRightTowerSideShootSetting.horizontalDistanceToTowerCenter = sideDistance;
        leftAndRightTowerSideShootSetting.topZoomRatios = sideTopRatios;
        leftAndRightTowerSideShootSetting.middleZoomRatios = sideMiddleRatios;
        leftAndRightTowerSideShootSetting.bottomZoomRatios = sideBottomRatios;
        leftAndRightTowerSideShootSetting.keypointZoomRatios = sideKeypointRatios;
        return true;
    }

    private boolean confirmKuaiXunSettings() {
        if (TextUtils.isEmpty(et_kuaiXun_tower_width_min_setting.getText())) {
            ToastUtils.setResultToToast("请填写最小塔宽");
            return false;
        }

        if (TextUtils.isEmpty(et_kuaiXun_tower_width_max_setting.getText())) {
            ToastUtils.setResultToToast("请填写最大塔宽");
            return false;
        }
        return true;
    }

    public void refreshAlt() {
        if (et_safeAlt_dialog_ai_navigation_setting != null &&
                AiriaDroneStatus.getDroneStatus().relativeAlt > 5) {
            et_safeAlt_dialog_ai_navigation_setting.setText(String.valueOf(Math.round(AiriaDroneStatus.getDroneStatus().relativeAlt)));
        }
    }
}
