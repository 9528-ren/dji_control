package com.airia.drone.ui.aitask.dialog;

import android.content.Context;
import android.text.TextUtils;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.RadioGroup;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.airia.drone.R;
import com.airia.drone.data.AiriaDroneStatus;
import com.airia.drone.ui.adapter.SpinnerAdapterBlack;
import com.airia.drone.ui.dialog.CustomDialog;
import com.airia.drone.ui.dialog.onDialogButtonClickCallback;
import com.fczw.aipatrol.autopilot.shudian.jijian.data.JiJianTowerSideShootSetting;
import com.fczw.aipatrol.data.LineTowerTaskData;
import com.fczw.aipatrol.util.ToastUtils;

import java.util.Locale;

public class JiJianAINavigationDialog extends CustomDialog {
    private float velocityControlCoefficient = 0.7f;
    private float safeAlt = 20;
    private TextView dialog_title, task_name_info, line_name_info, fly_speed_num, btn_cancel, btn_confirm;
    private ImageView dialog_cancel, iv_fly_speed_plus, iv_fly_speed_minus;
    private EditText et_safeAlt, et_tower_no;
    private SeekBar seekbar_fly_speed;
    private RadioGroup rg_tower_type;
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
    private int towerType = -1;
    private long towerNo = -1;
    private String towerName;

    /**
     * 基建四面拍照距离和焦距参数
     */
    private JiJianTowerSideShootSetting forwardAndBackwardTowerSideShootSetting =
            new JiJianTowerSideShootSetting(25, 10, 10, 15, 20);
    private JiJianTowerSideShootSetting leftAndRightTowerSideShootSetting =
            new JiJianTowerSideShootSetting(15, 10, 10, 15, 20);

    public float getSafeAlt() {
        return safeAlt;
    }

    public float getVelocityControlCoefficient() {
        return velocityControlCoefficient;
    }

    public String getTowerName() {
        return towerName;
    }

    public int getTowerType() {
        return towerType;
    }

    public JiJianTowerSideShootSetting getForwardAndBackwardTowerSideShootSetting() {
        return forwardAndBackwardTowerSideShootSetting;
    }

    public JiJianTowerSideShootSetting getLeftAndRightTowerSideShootSetting() {
        return leftAndRightTowerSideShootSetting;
    }

    public JiJianAINavigationDialog(Context context, int width, int height, LineTowerTaskData lineTowerTaskData, @NonNull onDialogButtonClickCallback clickCallback) {
        super(context, width, height, R.layout.dialog_jijian_ai_navigation, R.style.myDialogTheme);
        setCancelable(false);
        dialog_title = findViewById(R.id.dialog_ly_title).findViewById(R.id.dialog_title);
        dialog_title.setText("AI自主导航配置");
        dialog_cancel = findViewById(R.id.dialog_ly_title).findViewById(R.id.dialog_cancel);
        dialog_cancel.setOnClickListener(v -> {
            dismiss();
            clickCallback.onNegativeClick();
        });

        //基建
        initJiJianSettings(context, lineTowerTaskData);

        btn_cancel = findViewById(R.id.btn_cancel);
        btn_cancel.setOnClickListener(v -> {
            dismiss();
            clickCallback.onNegativeClick();
        });

        btn_confirm = findViewById(R.id.btn_confirm);
        btn_confirm.setOnClickListener(v -> {
            if (TextUtils.isEmpty(et_safeAlt.getText())) {
                ToastUtils.setResultToToast("请填写安全高度");
                return;
            }
            safeAlt = Float.parseFloat(et_safeAlt.getText().toString());
            if (!AiriaDroneStatus.getDroneStatus().onFlying && safeAlt < 3) {
                ToastUtils.setResultToToast("地面起飞安全高度不能低于3米，请修改");
                return;
            }

            boolean checkOK = confirmJiJianSettings(context);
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
        if (et_safeAlt != null && AiriaDroneStatus.getDroneStatus().relativeAlt > 5) {
            et_safeAlt.setText(String.valueOf(Math.round(AiriaDroneStatus.getDroneStatus().relativeAlt)));
        }
    }

    public void setCurrentTaskInfo(LineTowerTaskData lineTowerTaskData) {
        if (lineTowerTaskData != null) {
            task_name_info.setText(lineTowerTaskData.getTaskName());
            line_name_info.setText(lineTowerTaskData.getLineName());
            if (lineTowerTaskData.getTower_no() != null) {
                et_tower_no.setText(lineTowerTaskData.getTower_no());
            }
        }
    }

    private void initJiJianSettings(Context context, LineTowerTaskData lineTowerTaskData) {
        et_safeAlt = findViewById(R.id.et_safeAlt);
        task_name_info = findViewById(R.id.task_name_info);
        line_name_info = findViewById(R.id.line_name_info);
        et_tower_no = findViewById(R.id.et_tower_no);
        if (lineTowerTaskData != null) {
            task_name_info.setText(lineTowerTaskData.getTaskName());
            line_name_info.setText(lineTowerTaskData.getLineName());
            if (lineTowerTaskData.getTower_no() != null) {
                et_tower_no.setText(lineTowerTaskData.getTower_no());
            }
        }
        rg_tower_type = findViewById(R.id.rg_tower_type);
        rg_tower_type.setOnCheckedChangeListener((group, checkedId) -> {
            switch (checkedId) {
                case R.id.rb_tower_type_nzt:
                    towerType = 0;
                    break;
                case R.id.rb_tower_type_zxt:
                case R.id.rb_tower_type_zdt:
                    towerType = 1;
                    break;
            }
        });
        //速度大小控制系数： 0.2 - 1
        fly_speed_num = findViewById(R.id.fly_speed_num);
        seekbar_fly_speed = findViewById(R.id.seekbar_fly_speed);
        seekbar_fly_speed.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    velocityControlCoefficient = progress / 100f;
                    String desc = String.format(Locale.CHINESE, "%.1f", velocityControlCoefficient);
                    fly_speed_num.setText(desc);
                }

            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {

            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {

            }
        });

        iv_fly_speed_plus = findViewById(R.id.iv_fly_speed_plus);
        iv_fly_speed_plus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (velocityControlCoefficient < 1) {
                    velocityControlCoefficient = velocityControlCoefficient + 0.1f;
                }
                seekbar_fly_speed.setProgress((int) (velocityControlCoefficient * 100));
                String desc = String.format(Locale.CHINESE, "%.1f", velocityControlCoefficient);
                fly_speed_num.setText(desc);
            }
        });
        iv_fly_speed_minus = findViewById(R.id.iv_fly_speed_minus);
        iv_fly_speed_minus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (velocityControlCoefficient > 0.2) {
                    velocityControlCoefficient = velocityControlCoefficient - 0.1f;
                }
                seekbar_fly_speed.setProgress((int) (velocityControlCoefficient * 100));
                String desc = String.format(Locale.CHINESE, "%.1f", velocityControlCoefficient);
                fly_speed_num.setText(desc);
            }
        });
        initJiJianPhotoSettings(context);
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

    private boolean confirmJiJianSettings(Context context) {
        if (towerType < 0) {
            ToastUtils.setResultToToast("请选择杆塔类型");
            return false;
        }

        if (TextUtils.isEmpty(et_tower_no.getText())) {
            ToastUtils.setResultToToast("请填写杆塔编号");
            return false;
        }
        towerNo = Long.parseLong(et_tower_no.getText().toString());
        if (towerNo == 0) {
            ToastUtils.setResultToToast("请输入大于0的杆塔号");
            return false;
        }
        towerName = String.format(Locale.CHINESE, "#%03d", towerNo);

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
}
