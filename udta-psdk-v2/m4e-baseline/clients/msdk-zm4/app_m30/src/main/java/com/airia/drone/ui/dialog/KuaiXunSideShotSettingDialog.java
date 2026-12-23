package com.airia.drone.ui.dialog;

import android.content.Context;
import android.text.TextUtils;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.Switch;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.airia.drone.R;
import com.airia.drone.core.AiriaAircraft;
import com.fczw.aipatrol.autopilot.TowerType;
import com.fczw.aipatrol.autopilot.shudian.kuaixun.data.KuaiXunTowerSideShootStrategy;
import com.fczw.aipatrol.autopilot.shudian.kuaixun.data.TowerLocationType;
import com.fczw.aipatrol.util.ToastUtils;

public class KuaiXunSideShotSettingDialog extends CustomDialog {

    private EditText edittext_tower_name, et_kuaiXun_side_shot_distance_setting, et_tashen_shot_gimbal_pitch, et_taji_shot_gimbal_pitch;
    private Switch switch_allow_shoot;
    private TextView tv_negative, tv_positive;
    private LinearLayout ly_side_shoot_setting;
    private RadioGroup rg_tower_type, rg_shoot, rg_tower_location;
    private boolean allowShoot = true;
    private String towerName;
    //-1 不拍，0 拍右侧，1 拍左侧
    private int shootSide = -1;
    //0 直线塔，1 耐张塔
    private int towerType = -1;
    //起始塔终端塔类型，起始塔0，终端塔1，中间塔2
    private int towerLocation = -1;
    private KuaiXunTowerSideShootStrategy kuaiXunTowerSideShootSetting = KuaiXunTowerSideShootStrategy.buildDef();

    public String getTowerName() {
        return towerName;
    }

    public KuaiXunTowerSideShootStrategy getKuaiXunTowerSideShootSetting() {
        return kuaiXunTowerSideShootSetting;
    }

    public KuaiXunSideShotSettingDialog(Context context, int width, int height, String defaultTowerName, @NonNull onDialogButtonClickCallback clickCallback) {
        super(context, width, height, R.layout.dialog_kuaixun_side_shot_confirm, R.style.myDialogTheme);
        setCancelable(false);
        towerName = defaultTowerName;
        edittext_tower_name = findViewById(R.id.edittext_tower_name);
        edittext_tower_name.setText(defaultTowerName);

        switch_allow_shoot = findViewById(R.id.switch_allow_shoot);
        ly_side_shoot_setting = findViewById(R.id.ly_side_shoot_setting);
        et_kuaiXun_side_shot_distance_setting = findViewById(R.id.et_kuaiXun_side_shot_distance_setting);
        et_tashen_shot_gimbal_pitch = findViewById(R.id.et_tashen_shot_gimbal_pitch);
        et_taji_shot_gimbal_pitch = findViewById(R.id.et_taji_shot_gimbal_pitch);
        if (AiriaAircraft.isMavic3_Enterprice()) {
            et_taji_shot_gimbal_pitch.setText("-66");
        }
        if (AiriaAircraft.isM30T()) {
            et_taji_shot_gimbal_pitch.setText("-70");
        }
        rg_tower_type = findViewById(R.id.rg_tower_type);
        rg_tower_type.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(RadioGroup group, int checkedId) {
                switch (checkedId) {
                    case R.id.rb_zhixian:
                        towerType = 0;
                        break;
                    case R.id.rb_naizhang:
                        towerType = 1;
                        break;
                }
            }
        });
        rg_tower_location = findViewById(R.id.rg_tower_location);
        rg_tower_location.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(RadioGroup group, int checkedId) {
                switch (checkedId) {
                    case R.id.rg_tower_location_start:
                        towerLocation = TowerLocationType.TOWER_LOCATION_TYPE_START.type;
                        break;
                    case R.id.rg_tower_location_end:
                        towerLocation = TowerLocationType.TOWER_LOCATION_TYPE_END.type;
                        break;
                    case R.id.rg_tower_location_mid:
                        towerLocation = TowerLocationType.TOWER_LOCATION_TYPE_MIDDLE.type;
                        break;
                }
            }
        });
        switch_allow_shoot.setOnCheckedChangeListener((buttonView, isChecked) -> {
            allowShoot = isChecked;
            if (allowShoot) {
                rg_shoot.check(R.id.rb_shoot_right);
                ly_side_shoot_setting.setVisibility(View.VISIBLE);
            } else {
                rg_shoot.clearCheck();
                shootSide = -1;
                ly_side_shoot_setting.setVisibility(View.GONE);
            }
        });
        rg_shoot = findViewById(R.id.rg_shoot);
        rg_shoot.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(RadioGroup group, int checkedId) {
                switch (checkedId) {
                    case R.id.rb_shoot_right:
                        shootSide = 0;
                        break;
                    case R.id.rb_shoot_left:
                        shootSide = 1;
                        break;
                }
            }
        });

        tv_positive = findViewById(R.id.tv_positive);
        tv_positive.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (TextUtils.isEmpty(edittext_tower_name.getText())) {
                    ToastUtils.setResultToToast("杆塔名称不能为空");
                    return;
                }
                if (towerType == -1) {
                    ToastUtils.setResultToToast("请选择杆塔类型");
                    return;
                }
                if (towerLocation == -1) {
                    ToastUtils.setResultToToast("请选择杆塔位置");
                    return;
                }
                if (allowShoot) {
                    if (TextUtils.isEmpty(et_kuaiXun_side_shot_distance_setting.getText())) {
                        ToastUtils.setResultToToast("请填写侧边拍照距离");
                        return;
                    }
                    if (TextUtils.isEmpty(et_tashen_shot_gimbal_pitch.getText())) {
                        ToastUtils.setResultToToast("请填写塔身拍照云台俯仰角");
                        return;
                    }
                    if (TextUtils.isEmpty(et_taji_shot_gimbal_pitch.getText())) {
                        ToastUtils.setResultToToast("请填写塔基拍照云台俯仰角");
                        return;
                    }
                    if ((ly_side_shoot_setting.getVisibility() == View.VISIBLE) && shootSide == -1) {
                        ToastUtils.setResultToToast("请选择塔侧拍摄方位");
                        return;
                    }
                    double sideDistance = Double.parseDouble(String.valueOf(et_kuaiXun_side_shot_distance_setting.getText()));
                    double taShenPitch = Double.parseDouble(String.valueOf(et_tashen_shot_gimbal_pitch.getText()));
                    double taJiPitch = Double.parseDouble(String.valueOf(et_taji_shot_gimbal_pitch.getText()));
                    if (sideDistance < 5.0) {
                        ToastUtils.setResultToToast("距离太小请保证安全距离");
                        return;
                    }
                    if (taShenPitch > -10.0) {
                        ToastUtils.setResultToToast("俯仰角度不合理，请修正");
                        return;
                    }
                    if (taJiPitch > -30.0) {
                        ToastUtils.setResultToToast("俯仰角度不合理，请修正");
                        return;
                    }
                    kuaiXunTowerSideShootSetting.horizontalDistanceToTowerCenter = sideDistance;
                    kuaiXunTowerSideShootSetting.gimbalPitchForTaShen = taShenPitch;
                    kuaiXunTowerSideShootSetting.gimbalPitchForTaJi = taJiPitch;
                    kuaiXunTowerSideShootSetting.shootSide = shootSide;
                }
                kuaiXunTowerSideShootSetting.towerType = towerType == 0 ? TowerType.zhi_xian_jiao_gang_ta : TowerType.nai_zhang_jiao_gang_ta;
                kuaiXunTowerSideShootSetting.towerLocationType = towerLocation;
                towerName = edittext_tower_name.getText().toString().trim();
                clickCallback.onPositiveClick();
                dismiss();
            }
        });
        tv_negative = findViewById(R.id.tv_negative);
        tv_negative.setOnClickListener(v -> ToastUtils.setResultToToast("确认放弃?请长按按钮!!"));
        tv_negative.setOnLongClickListener(v -> {
            if (towerType == -1) {
                ToastUtils.setResultToToast("请选择杆塔类型");
                return false;
            }
            kuaiXunTowerSideShootSetting.towerType = towerType == 0 ? TowerType.zhi_xian_jiao_gang_ta : TowerType.nai_zhang_jiao_gang_ta;
            kuaiXunTowerSideShootSetting.towerLocationType = towerLocation;
            clickCallback.onNegativeClick();
            dismiss();
            return true;
        });


    }
    public void show() {
        if (rg_tower_location != null) {
            rg_tower_location.check(rg_tower_location.findViewById(R.id.rg_tower_location_mid).getId());
        }
        super.show();
    }

}
