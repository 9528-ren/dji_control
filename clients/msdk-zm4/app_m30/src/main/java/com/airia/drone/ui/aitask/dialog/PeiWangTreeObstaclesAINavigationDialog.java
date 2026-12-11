package com.airia.drone.ui.aitask.dialog;

import android.content.Context;
import android.os.Build;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;
import android.widget.AdapterView;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.airia.drone.R;
import com.airia.drone.data.AiriaDroneStatus;
import com.airia.drone.ui.adapter.SpinnerAdapter;
import com.airia.drone.ui.dialog.CustomDialog;
import com.airia.drone.ui.dialog.onDialogButtonClickCallback;
import com.fczw.aipatrol.data.LineTowerTaskData;
import com.fczw.aipatrol.data.TaskInfo;
import com.fczw.aipatrol.util.LineRuleUtils;
import com.fczw.aipatrol.util.SharedPreferencesUtil;
import com.fczw.aipatrol.util.ToastUtils;
import com.fczw.aipatrol.util.ToolUtil;
import com.tencent.mars.xlog.Log;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class PeiWangTreeObstaclesAINavigationDialog extends CustomDialog {
    private float velocityControlCoefficient = 0.7f;
    private float safeAlt = 20;
    private double peiWangShotDistance = 3.0, peiwangShotMinRectScale = 0.20;
    public TextView task_name_info, fly_speed_num, shot_distance_num, shot_rect_scale_num, btn_cancel, btn_confirm;
    private EditText line_name_info, tower_name_info, et_safeAlt, et_gimbal_pitch, edittext_groundAlt;
    private SeekBar seekbar_fly_speed, seekbar_shot_distance, seekbar_shot_rect_scale;
    private Switch switch_thermal_need;
    private ImageView iv_fly_speed_plus, iv_fly_speed_minus, iv_shot_distance_plus, iv_shot_distance_minus, iv_shot_rect_scale_plus, iv_shot_rect_scale_minus;
    private TextView dialog_title;
    private ImageView dialog_cancel;
    private Spinner spinner_tower_name_info;
    private SpinnerAdapter spinner_tower_name_info_adapter;

    //线路前进方向，前后左右
    private int direction = 0;
    private double nextTowerDirection = -200;
    private LineTowerTaskData currentLineTowerTaskData;

    public boolean isOrderIncrease() {
        return orderIncrease;
    }

    /**
     * 塔号按递增顺序
     */
    private boolean orderIncrease = true;

    //是否拍四周和通道的照片
    private boolean needShotOthers = true;

    /**
     * 是塔上方六点位拍照还是绕塔七点位拍照
     */
    private boolean isShotAboveTower = true;

    /**
     * 是否需要拍红外照片
     */
    private boolean needThermal = false;

    private int gimbalPitchForShotFourSide = -20;
    private String towerName;

    private String lineName;

    private long firstTowerNo = -1;
    private int towerType = -1;
    private boolean needWriteTaskInfo = true;
    private int selectLineIndex = -1;

    //杆头宽度最大值（超过不下降）
    private double poleHeadMaxWidth =45.0;

    //下方避障最短距离（过小不下降）
    private double downObstacleDistance = 2.0;

    public double getPoleHeadMaxWidth() {
        return poleHeadMaxWidth;
    }

    public void setPoleHeadMaxWidth(double poleHeadMaxWidth) {
        this.poleHeadMaxWidth = poleHeadMaxWidth;
    }


    public double getDownObstacleDistance() {
        return downObstacleDistance;
    }

    public void setDownObstacleDistance(double downObstacleDistance) {
        this.downObstacleDistance = downObstacleDistance;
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

    public boolean isPeiWangShotAboveTower() {
        return isShotAboveTower;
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

    public String getTowerName() {
        return towerName;
    }

    public String getLineName() {
        return lineName;
    }

    public int getTowerType() {
        return towerType;
    }

    public int getSelectLineIndex() {
        return selectLineIndex;
    }

    private boolean mIsLineNameSpinnerClicked = false;

    private double groundAlt = 0;

    private double nearestTowerAlt = 0;

    private int nearestTowerIndex = 0;

    private int towerNameIndex = 0;

    private boolean simulateAndNotUseRtk;
    /**
     * 参数化航点飞行时飞至塔顶与塔高距离
     */
    private double dis2Top = 5;

    /**
     * 参数化航点模式进行飞塔
     */
    private boolean isWayPointFlyToTower = true;

    public boolean isWayPointFlyToTower() {
        return isWayPointFlyToTower;
    }

    public PeiWangTreeObstaclesAINavigationDialog(Context context, int width, int height, LineTowerTaskData lineTowerTaskData, TaskInfo taskInfo, @NonNull onDialogButtonClickCallback clickCallback) {
        super(context, width, height, R.layout.dialog_peiwang_tree_obstacles_ai_navigation, R.style.myDialogTheme);
        setCancelable(false);
        currentLineTowerTaskData = lineTowerTaskData;
        dialog_title = findViewById(R.id.dialog_ly_title).findViewById(R.id.dialog_title);
        dialog_title.setText("树障巡检导航配置");
        dialog_cancel = findViewById(R.id.dialog_ly_title).findViewById(R.id.dialog_cancel);
        dialog_cancel.setOnClickListener(v -> {
            dismiss();
            clickCallback.onNegativeClick();
        });

        //配网
        initPeiWangSettings(context, taskInfo);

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
            boolean checkOK;
            checkOK = confirmPeiWangSettings(taskInfo);
            if (!checkOK) {
                return;
            }
            dismiss();
            clickCallback.onPositiveClick();
        });
    }

    @Override
    public void show() {
        if (AiriaDroneStatus.getDroneStatus().relativeAlt > 5) {
            et_safeAlt.setText(String.valueOf(Math.round(AiriaDroneStatus.getDroneStatus().relativeAlt)));
        }
        if (switch_thermal_need != null) {
            boolean supportThermal = AiriaDroneStatus.getDroneStatus().supportThermal;
            switch_thermal_need.setEnabled(supportThermal);
        }
        super.show();
    }

    public void setParam(boolean simulateAndNotUseRtk, double groundAlt) {
        this.simulateAndNotUseRtk = simulateAndNotUseRtk;
        this.groundAlt = groundAlt;
        edittext_groundAlt.setText(String.format(Locale.CHINESE, "%.1f", groundAlt));
        edittext_groundAlt.setEnabled(simulateAndNotUseRtk);
    }

    public void setCurrentTaskInfo(Context context, LineTowerTaskData lineTowerTaskData, TaskInfo taskInfo) {
        currentLineTowerTaskData = lineTowerTaskData;
        if (currentLineTowerTaskData != null) {
            task_name_info.setText(currentLineTowerTaskData.getTaskName());
            line_name_info.setText(currentLineTowerTaskData.getLineName());
            if (taskInfo != null && taskInfo.getTowerPointDataList() != null && taskInfo.getTowerPointDataList().size() > 0) {
                Log.d("TAG", "setCurrentTaskInfo: " + lineTowerTaskData.getCurrentTowerIndex()
                        + " lineTowerTaskData.getTotalTaskTowerPointDataList().size(): " + lineTowerTaskData.getTotalTaskTowerPointDataList().size()
                        + " lineTowerTaskData.getTotalTowerPointDataList().size(): " + lineTowerTaskData.getTotalTowerPointDataList().size());
                Log.d("TAG", "taskInfo.getTowerPointDataList().size(): " + taskInfo.getTowerPointDataList().size() + " " + lineTowerTaskData.getCurrentTaskTowerIndex());
                if (lineTowerTaskData.getLineName() != null && SharedPreferencesUtil.getSpLastRecordPdLineName(context) != null && lineTowerTaskData.getLineName().equals(SharedPreferencesUtil.getSpLastRecordPdLineName(context))) {
                    spinner_tower_name_info.setSelection(0);
                    for (int i = 0; i < lineTowerTaskData.getTotalTaskTowerPointDataList().size() - 1; i++) {
                        if (!lineTowerTaskData.getTotalTaskTowerPointDataList().get(i).getCollected()) {
                            spinner_tower_name_info.setSelection(i);
                            towerNameIndex = i;
                            Log.i("TAG", "spinner_tower_name_info setSelection: " + i);
                            break;
                        }
                    }
                }

            }
        }
    }

    private void initPeiWangSettings(Context context, TaskInfo taskInfo) {
        edittext_groundAlt = findViewById(R.id.edittext_groundAlt);
        et_safeAlt = findViewById(R.id.et_safeAlt);
        task_name_info = findViewById(R.id.task_name_info);
        line_name_info = findViewById(R.id.line_name_info);
        if (currentLineTowerTaskData != null) {
            task_name_info.setText(currentLineTowerTaskData.getTaskName());
            line_name_info.setText(currentLineTowerTaskData.getLineName());
        }
        if (taskInfo == null) {
            isWayPointFlyToTower = false;
            tower_name_info = findViewById(R.id.tower_name_info);
            line_name_info.setEnabled(true);
        } else {
            isWayPointFlyToTower = true;
            line_name_info.setEnabled(false);
            spinner_tower_name_info = findViewById(R.id.spinner_tower_name_info);
            if (currentLineTowerTaskData != null && currentLineTowerTaskData.getTotalTaskTowerPointDataList() != null && currentLineTowerTaskData.getTotalTaskTowerPointDataList().size() > 1) {
                List<String> towerNames = new ArrayList<>();
                if (currentLineTowerTaskData.getTotalTaskTowerPointDataList().size() >= 2) {
                    for (int i = 0; i < currentLineTowerTaskData.getTotalTaskTowerPointDataList().size() - 1; i++) {
                        towerNames.add(currentLineTowerTaskData.getTotalTaskTowerPointDataList().get(i).getTowerName());
                    }
                }
                spinner_tower_name_info_adapter = new SpinnerAdapter(context, R.layout.spinner_checked_black_text, towerNames.toArray(new String[]{}), spinner_tower_name_info);
                spinner_tower_name_info_adapter.setDropDownViewResource(R.layout.spinner_item_layout);
                spinner_tower_name_info.setAdapter(spinner_tower_name_info_adapter);
                spinner_tower_name_info.setOnTouchListener(new View.OnTouchListener() {
                    @Override
                    public boolean onTouch(View view, MotionEvent motionEvent) {
                        mIsLineNameSpinnerClicked = true;
                        return false;
                    }
                });
                spinner_tower_name_info.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                    @Override
                    public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                        if (!mIsLineNameSpinnerClicked) {
                            return;
                        }
                        mIsLineNameSpinnerClicked = false;
                        towerNameIndex = position;
                    }

                    @Override
                    public void onNothingSelected(AdapterView<?> parent) {

                    }
                });
                spinner_tower_name_info.setSelection(0);
                for (int i = 0; i < currentLineTowerTaskData.getTotalTaskTowerPointDataList().size() - 1; i++) {
                    if (!currentLineTowerTaskData.getTotalTaskTowerPointDataList().get(i).getCollected()) {
                        Log.i("TAG", "spinner_tower_name_info setSelection: " + i);
                        spinner_tower_name_info.setSelection(i);
                        towerNameIndex = i;
                        break;
                    }
                }
            }
        }

        switch_thermal_need = findViewById(R.id.switch_thermal_need);
        switch_thermal_need.setOnCheckedChangeListener((buttonView, isChecked) -> needThermal = isChecked);
//        boolean supportThermal = AiriaDroneStatus.getDroneStatus().supportThermal;
        boolean supportThermal = false;
        switch_thermal_need.setChecked(supportThermal);
        needThermal = supportThermal;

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

        //杆塔拍照距离（米）： 2-6米
        shot_distance_num = findViewById(R.id.shot_distance_num);
        seekbar_shot_distance = findViewById(R.id.seekbar_shot_distance);
        seekbar_shot_distance.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    peiWangShotDistance = progress / 10f;
                    String desc = String.format(Locale.CHINESE, "%.1f", peiWangShotDistance);
                    shot_distance_num.setText(desc);
                }

            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {

            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {

            }
        });
        iv_shot_distance_plus = findViewById(R.id.iv_shot_distance_plus);
        iv_shot_distance_plus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (peiWangShotDistance < 6) {
                    peiWangShotDistance = peiWangShotDistance + 0.1;
                }
                seekbar_shot_distance.setProgress((int) (peiWangShotDistance * 10));
                String desc = String.format(Locale.CHINESE, "%.1f", peiWangShotDistance);
                shot_distance_num.setText(desc);
            }
        });
        iv_shot_distance_minus = findViewById(R.id.iv_shot_distance_minus);
        iv_shot_distance_minus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (peiWangShotDistance > 2) {
                    peiWangShotDistance = peiWangShotDistance - 0.1;
                }
                seekbar_shot_distance.setProgress((int) (peiWangShotDistance * 10));
                String desc = String.format(Locale.CHINESE, "%.1f", peiWangShotDistance);
                shot_distance_num.setText(desc);
            }
        });

        //杆塔拍照塔头框最小占比： 0.3 - 0.6
        shot_rect_scale_num = findViewById(R.id.shot_rect_scale_num);
        seekbar_shot_rect_scale = findViewById(R.id.seekbar_shot_rect_scale);
        seekbar_shot_rect_scale.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    peiwangShotMinRectScale = progress / 100.0;
                    String desc = String.format(Locale.CHINESE, "%.2f", peiwangShotMinRectScale);
                    shot_rect_scale_num.setText(desc);
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {

            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {

            }
        });
        iv_shot_rect_scale_plus = findViewById(R.id.iv_shot_rect_scale_plus);
        iv_shot_rect_scale_plus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (peiwangShotMinRectScale < 0.6) {
                    peiwangShotMinRectScale = peiwangShotMinRectScale + 0.01;
                }
                seekbar_shot_rect_scale.setProgress((int) (peiwangShotMinRectScale * 100));
                String desc = String.format(Locale.CHINESE, "%.2f", peiwangShotMinRectScale);
                shot_rect_scale_num.setText(desc);
            }
        });
        iv_shot_rect_scale_minus = findViewById(R.id.iv_shot_rect_scale_minus);
        iv_shot_rect_scale_minus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (peiwangShotMinRectScale > 0.3) {
                    peiwangShotMinRectScale = peiwangShotMinRectScale - 0.01;
                }
                seekbar_shot_rect_scale.setProgress((int) (peiwangShotMinRectScale * 100));
                String desc = String.format(Locale.CHINESE, "%.2f", peiwangShotMinRectScale);
                shot_rect_scale_num.setText(desc);
            }
        });

        et_gimbal_pitch = findViewById(R.id.et_gimbal_pitch);
        et_gimbal_pitch.setText("-50");
        //杆头宽度 start
        TextView tvPoleWidthNum = findViewById(R.id.tv_pole_width_num);
        SeekBar seekBarPoleWidth = findViewById(R.id.seekbar_pole_width);
        seekBarPoleWidth.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    poleHeadMaxWidth = progress;
                    tvPoleWidthNum.setText(String.valueOf(progress));
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {

            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {

            }
        });
        ImageView ivPoleWidthPlus = findViewById(R.id.iv_pole_width_plus);
        ivPoleWidthPlus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (poleHeadMaxWidth < seekBarPoleWidth.getMax()) {
                    poleHeadMaxWidth++;

                    seekBarPoleWidth.setProgress((int) poleHeadMaxWidth);
                    tvPoleWidthNum.setText(String.valueOf((int) poleHeadMaxWidth));
                }

            }
        });
        ImageView ivPoleWidthMinus = findViewById(R.id.iv_pole_width_minus);
        ivPoleWidthMinus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    if (poleHeadMaxWidth > seekBarPoleWidth.getMin()) {
                        poleHeadMaxWidth--;

                        seekBarPoleWidth.setProgress((int) poleHeadMaxWidth);
                        tvPoleWidthNum.setText(String.valueOf((int) poleHeadMaxWidth));
                    }
                } else {
                    if (poleHeadMaxWidth > 30) {
                        poleHeadMaxWidth--;

                        seekBarPoleWidth.setProgress((int) poleHeadMaxWidth);
                        tvPoleWidthNum.setText(String.valueOf((int) poleHeadMaxWidth));
                    }
                }
            }
        });
        //杆头宽度 end

        //下避障距离 start
        TextView tvDownObsNum = findViewById(R.id.down_obs_dis_num);
        SeekBar seekDownObsWidth = findViewById(R.id.seekbar_down_obs_dis);
        seekDownObsWidth.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                downObstacleDistance = (double) (progress / 10);
                if (fromUser) {
                    tvDownObsNum.setText(String.valueOf(downObstacleDistance));
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {

            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {

            }
        });
        ImageView ivDownObsPlus = findViewById(R.id.iv_down_obs_dis_plus);
        ivDownObsPlus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (downObstacleDistance * 10 < seekDownObsWidth.getMax()) {
                    downObstacleDistance = downObstacleDistance + 0.1;

                    seekDownObsWidth.setProgress((int) (downObstacleDistance * 10));
                    tvDownObsNum.setText(String.valueOf(downObstacleDistance));
                }

            }
        });
        ImageView ivDownObsMinus = findViewById(R.id.iv_down_obs_dis_minus);
        ivDownObsMinus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    if (downObstacleDistance * 10 > seekDownObsWidth.getMin()) {
                        downObstacleDistance = downObstacleDistance - 0.1;


                        seekDownObsWidth.setProgress((int) (downObstacleDistance * 10));
                        tvDownObsNum.setText(String.valueOf(downObstacleDistance));
                    }
                } else {
                    if (downObstacleDistance * 10 > 15) {
                        downObstacleDistance = downObstacleDistance - 0.1;


                        seekDownObsWidth.setProgress((int) (downObstacleDistance * 10));
                        tvDownObsNum.setText(String.valueOf(downObstacleDistance));
                    }
                }
            }
        });
        //下避障距离 end

    }

    private boolean confirmPeiWangSettings(TaskInfo taskInfo) {
        if (taskInfo == null) {
            towerName = tower_name_info.getText().toString().trim().replace("#", "");
            firstTowerNo = LineTowerTaskData.getCurrentTowerStepNumber(towerName);
            if (firstTowerNo == 0) {
                ToastUtils.setResultToToast("请输入大于0的杆塔号");
                return false;
            }
            currentLineTowerTaskData.setTower_no(towerName);
            lineName = line_name_info.getText().toString();
            if (LineRuleUtils.checkLineNameError(lineName)) {
                return false;
            }
        } else {
            if (TextUtils.isEmpty(line_name_info.getText())) {
                ToastUtils.setResultToToast("请填写线路名称");
                return false;
            }
            lineName = line_name_info.getText().toString();
            if (isWayPointFlyToTower) {
                if (currentLineTowerTaskData.getTotalTaskTowerPointDataList().size() > 0) {
                    firstTowerNo = towerNameIndex;
                    towerName = "#" + taskInfo.getTowerPointDataList().get(towerNameIndex).getTowerName().trim().replace("#", "");
                    currentLineTowerTaskData.setCurrentTaskTowerIndex(towerNameIndex);
                    currentLineTowerTaskData.setTower_no(towerName);
                    Log.i("Patrol@peiwang@", "start firstTowerNo:" + firstTowerNo + ";towerName:" + towerName);
                } else {
                    ToastUtils.setResultToToast("无可用杆塔数据，请检查");
                    return false;
                }

            }
        }
        if (needShotOthers && TextUtils.isEmpty(et_gimbal_pitch.getText())) {
            ToastUtils.setResultToToast("请填写四周拍照云台角度，角度范围为-90到0之间");
            return false;
        } else {
            try {
                gimbalPitchForShotFourSide = Integer.parseInt(et_gimbal_pitch.getText().toString().trim());
            } catch (NumberFormatException e) {
                ToastUtils.setResultToToast("请正确填写四周拍照云台角度，角度范围为-90到0之间");
                return false;
            }
        }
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
        String content = ToolUtil.contains_kv(lineName);
        if (!TextUtils.isEmpty(content)) {
            lineName = lineName.replaceAll(content, "kV");
        }
        return true;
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
}
