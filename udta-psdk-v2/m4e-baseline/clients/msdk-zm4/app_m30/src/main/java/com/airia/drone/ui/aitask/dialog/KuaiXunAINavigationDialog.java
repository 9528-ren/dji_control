package com.airia.drone.ui.aitask.dialog;

import android.annotation.SuppressLint;
import android.content.Context;
import android.text.TextUtils;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.constraintlayout.widget.ConstraintLayout;

import com.airia.drone.R;
import com.airia.drone.core.AiriaDroneController;
import com.airia.drone.data.AiriaDroneStatus;
import com.airia.drone.ui.dialog.CustomDialog;
import com.airia.drone.ui.dialog.onDialogButtonClickCallback;
import com.fczw.aipatrol.data.LineTowerTaskData;
import com.fczw.aipatrol.util.LineRuleUtils;
import com.fczw.aipatrol.util.ToastUtils;
import com.tencent.mars.xlog.Log;

import java.util.Locale;

public class KuaiXunAINavigationDialog extends CustomDialog {
    private float velocityControlCoefficient = 0.7f;
    private float safeAlt = 20;
    private TextView dialog_title, task_name_info, line_name_info, fly_speed_num, btn_cancel, btn_confirm, tower_record_order_des;
    private ImageView dialog_cancel, iv_fly_speed_plus, iv_fly_speed_minus;
    private EditText et_safeAlt, et_tower_no,
            et_kuaiXun_tower_width_min_setting,
            et_kuaiXun_tower_width_max_setting, edittext_groundAlt, edittext_dis2Top;
    private SeekBar seekbar_fly_speed;

    private Switch switch_tower_info_confirm, switch_thermal_need, switch_tower_record_order;
    private RadioGroup rg_inspect_mode, rg_fly_mode;
    private LinearLayout ly_record_tongdao_gimbal, ly_inspect_mode, ly_tower_no;
    private EditText edittext_tongdao_gimbal;

    private ConstraintLayout ly_dis2Top;

    private int inspectMode = 1;
    private double tongdaoGimbal = -45;

    public int getInspectMode() {
        return inspectMode;
    }

    public double getTongdaoGimbal() {
        return tongdaoGimbal;
    }

    private int towerType = -1;
    private long towerNo = -1;

    private String lineName;
    private String towerName;
    private double groundAlt = 0;
    private boolean simulateAndNotUseRtk;

    /**
     * 是否需要拍红外照片
     */
    private boolean needThermal = true;

    public boolean isOrderIncrease() {
        return orderIncrease;
    }

    /**
     * 塔号按递增顺序
     */
    private boolean orderIncrease = true;

    /**
     * 参数化航点飞行时飞至塔顶与塔高距离
     */
    private double dis2Top = 30;

    public float getSafeAlt() {
        return safeAlt;
    }

    public float getVelocityControlCoefficient() {
        return velocityControlCoefficient;
    }

    public String getTowerName() {
        return towerName;
    }

    public String getLineName() {
        return lineName;
    }

    public long getFirstTowerNo() {
        return towerNo;
    }

    public int getTowerType() {
        return towerType;
    }

    public int getKuaiXunTowerMin() {
        return Integer.parseInt(et_kuaiXun_tower_width_min_setting.getText().toString());
    }

    public int getKuaiXunTowerMax() {
        return Integer.parseInt(et_kuaiXun_tower_width_max_setting.getText().toString());
    }

    public boolean getKuaiXunNeedConfirmTowerInfo() {
        return switch_tower_info_confirm.isChecked();
    }

    public boolean isKuaiXunTowerNeedThermalPhoto() {
        return needThermal;
    }

    public float getGroundAlt() {
        if (simulateAndNotUseRtk) {
            if (edittext_groundAlt.getText() != null) {
                String groundAltString = edittext_groundAlt.getText().toString().trim();
                try {
                    groundAlt = Double.parseDouble(groundAltString);
                } catch (NumberFormatException e) {
                    e.printStackTrace();
                }
            }
        }
        return (float) groundAlt;
    }

    public double getDis2Top() {
        if (edittext_dis2Top.getText() != null) {
            String dis2TopAltString = edittext_dis2Top.getText().toString().trim();
            try {
                dis2Top = Double.parseDouble(dis2TopAltString);
            } catch (NumberFormatException e) {
                e.printStackTrace();
            }
        }
        return dis2Top;
    }

    /**
     * 参数化航点模式进行飞塔
     */
    private boolean isWayPointFlyToTower = false;

    public boolean isWayPointFlyToTower() {
        return isWayPointFlyToTower;
    }

    private LineTowerTaskData currentLineTowerTaskData;

    public KuaiXunAINavigationDialog(Context context, int width, int height, LineTowerTaskData lineTowerTaskData, @NonNull onDialogButtonClickCallback clickCallback) {
        super(context, width, height, R.layout.dialog_kuaixun_ai_navigation, R.style.myDialogTheme);
        setCancelable(false);
        currentLineTowerTaskData = lineTowerTaskData;
        dialog_title = findViewById(R.id.dialog_ly_title).findViewById(R.id.dialog_title);
        dialog_title.setText("AI自主导航配置");
        dialog_cancel = findViewById(R.id.dialog_ly_title).findViewById(R.id.dialog_cancel);
        dialog_cancel.setOnClickListener(v -> {
            dismiss();
            clickCallback.onNegativeClick();
        });

        initKuaiXunSettings(context);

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

            if (TextUtils.isEmpty(edittext_dis2Top.getText())) {
                ToastUtils.setResultToToast("请填写飞机与塔顶的安全高度");
                return;
            }

            dis2Top = Float.parseFloat(edittext_dis2Top.getText().toString());
            if (dis2Top < 10) {
                ToastUtils.setResultToToast("飞机与塔顶的安全高度不能小于10米，请修改");
                return;
            }
            boolean checkOK = confirmKuaiXunSettings(context);
            if (!checkOK) {
                return;
            }
            dismiss();
            clickCallback.onPositiveClick();
        });
    }

    @SuppressLint("SetTextI18n")
    @Override
    public void show() {
        super.show();
        if (et_safeAlt != null && AiriaDroneStatus.getDroneStatus().relativeAlt > 5) {
            et_safeAlt.setText(String.valueOf(Math.round(AiriaDroneStatus.getDroneStatus().relativeAlt) + 10));
        }
        if (switch_thermal_need != null) {
            boolean supportThermal = AiriaDroneStatus.getDroneStatus().supportThermal;
            switch_thermal_need.setEnabled(supportThermal);
        }
    }

    public void setCurrentTaskInfo(LineTowerTaskData lineTowerTaskData) {
        currentLineTowerTaskData = lineTowerTaskData;
        if (currentLineTowerTaskData != null) {
            task_name_info.setText(currentLineTowerTaskData.getTaskName());
            line_name_info.setText(currentLineTowerTaskData.getLineName());
            if (currentLineTowerTaskData.getTower_no() != null) {
                et_tower_no.setText(currentLineTowerTaskData.getTower_no().replace("#", ""));
            }
        }
    }

    private void initKuaiXunSettings(Context context) {
        et_safeAlt = findViewById(R.id.et_safeAlt);
        task_name_info = findViewById(R.id.task_name_info);
        line_name_info = findViewById(R.id.line_name_info);
        et_tower_no = findViewById(R.id.et_tower_no);
        if (currentLineTowerTaskData != null) {
            task_name_info.setText(currentLineTowerTaskData.getTaskName());
            line_name_info.setText(currentLineTowerTaskData.getLineName());
            if (currentLineTowerTaskData.getTower_no() != null) {
                et_tower_no.setText(currentLineTowerTaskData.getTower_no().replace("#", ""));
            }
        }
        ly_tower_no = findViewById(R.id.ly_tower_no);
        ly_dis2Top = findViewById(R.id.ly_dis2Top);
        ly_inspect_mode = findViewById(R.id.ly_inspect_mode);
        rg_fly_mode = findViewById(R.id.rg_fly_mode);
        rg_fly_mode.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(RadioGroup group, int checkedId) {
                switch (checkedId) {
                    case R.id.rb_fly_mode_ai:
                        isWayPointFlyToTower = false;
                        ly_tower_no.setVisibility(View.VISIBLE);
                        ly_inspect_mode.setVisibility(View.GONE);
                        break;
                    case R.id.rb_fly_mode_param:
                        isWayPointFlyToTower = true;
                        ly_tower_no.setVisibility(View.GONE);
                        ly_inspect_mode.setVisibility(View.VISIBLE);
                        break;
                    default:
                        break;
                }
            }
        });
        tower_record_order_des = findViewById(R.id.tower_record_order_des);
        switch_tower_record_order = findViewById(R.id.switch_tower_record_order);
        switch_tower_record_order.setOnCheckedChangeListener((buttonView, isChecked) -> {
            orderIncrease = isChecked;
            if (orderIncrease) {
                tower_record_order_des.setText("升序");
            } else {
                tower_record_order_des.setText("降序");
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
        et_kuaiXun_tower_width_min_setting = findViewById(R.id.et_kuaiXun_tower_width_min_setting);
        et_kuaiXun_tower_width_max_setting = findViewById(R.id.et_kuaiXun_tower_width_max_setting);
        switch_tower_info_confirm = findViewById(R.id.switch_tower_info_confirm_kuaiXun_dialog_ai_navigation_setting);
        edittext_groundAlt = findViewById(R.id.edittext_groundAlt);
        switch_thermal_need = findViewById(R.id.switch_thermal_need);
        switch_thermal_need.setOnCheckedChangeListener((buttonView, isChecked) -> {
            Log.i("Patrol@KuaiXun", "getDroneModel():" + AiriaDroneController.getDroneModel());
            if (!buttonView.isPressed()) {
                return;
            }
            needThermal = isChecked;
        });
        boolean supportThermal = AiriaDroneStatus.getDroneStatus().supportThermal;
        switch_thermal_need.setEnabled(supportThermal);
        switch_thermal_need.setChecked(supportThermal);
        needThermal = supportThermal;
        edittext_dis2Top = findViewById(R.id.edittext_dis2Top);
        rg_inspect_mode = findViewById(R.id.rg_inspect_mode);
        ly_record_tongdao_gimbal = findViewById(R.id.ly_record_tongdao_gimbal);
        edittext_tongdao_gimbal = findViewById(R.id.edittext_tongdao_gimbal);
        rg_inspect_mode.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(RadioGroup group, int checkedId) {
                switch (checkedId) {
                    case R.id.rb_kuaixun:
                        inspectMode = 1;
                        ly_record_tongdao_gimbal.setVisibility(View.GONE);
                        break;
                    case R.id.rb_tongdao_record:
                        inspectMode = 2;
                        ly_record_tongdao_gimbal.setVisibility(View.VISIBLE);
                        break;
                    default:
                        break;
                }

            }
        });

    }

    public void setKuaiXunParam(boolean simulateAndNotUseRtk, double groundAlt) {
        this.simulateAndNotUseRtk = simulateAndNotUseRtk;
        this.groundAlt = groundAlt;
        edittext_groundAlt.setText(String.format(Locale.CHINESE, "%.1f", groundAlt));
        edittext_groundAlt.setEnabled(simulateAndNotUseRtk);
        boolean supportThermal = AiriaDroneStatus.getDroneStatus().supportThermal;
        switch_thermal_need.setEnabled(supportThermal);
        switch_thermal_need.setChecked(supportThermal);
        needThermal = supportThermal;
    }

    private boolean confirmKuaiXunSettings(Context context) {
        if (TextUtils.isEmpty(line_name_info.getText())) {
            ToastUtils.setResultToToast("请填写线路名称");
            return false;
        }
        lineName = line_name_info.getText().toString();
        if (LineRuleUtils.checkLineNameError(lineName)) {
            return false;
        }
        if (!isWayPointFlyToTower) {
            if (TextUtils.isEmpty(et_tower_no.getText())) {
                ToastUtils.setResultToToast("请填写杆塔编号");
                return false;
            }
            if (LineRuleUtils.checkTowerNameError(et_tower_no.getText().toString().trim())) {
                return false;
            }
            towerNo = Long.parseLong(et_tower_no.getText().toString());
            if (towerNo == 0) {
                ToastUtils.setResultToToast("请输入大于0的杆塔号");
                return false;
            }
            towerName = String.format(Locale.CHINESE, "#%03d", towerNo);
            Log.i("Patrol@kuaixun@", "start firstTowerNo:" + towerNo + ";towerName:" + towerName);
        }

        if (TextUtils.isEmpty(et_kuaiXun_tower_width_min_setting.getText())) {
            ToastUtils.setResultToToast("请填写最小塔宽");
            return false;
        }

        if (TextUtils.isEmpty(et_kuaiXun_tower_width_max_setting.getText())) {
            ToastUtils.setResultToToast("请填写最大塔宽");
            return false;
        }
        if (inspectMode == 2) {
            if (TextUtils.isEmpty(edittext_tongdao_gimbal.getText())) {
                ToastUtils.setResultToToast("请填写通道云台俯仰角");
                return false;
            }
            try {
                tongdaoGimbal = Double.parseDouble(edittext_tongdao_gimbal.getText().toString());
            } catch (Exception exception) {
                tongdaoGimbal = 10;
            }
            if (tongdaoGimbal > -10) {
                ToastUtils.setResultToToast("通道巡检云台俯仰角请填写合适的范围");
                return false;
            }
        }
        return true;
    }
}
