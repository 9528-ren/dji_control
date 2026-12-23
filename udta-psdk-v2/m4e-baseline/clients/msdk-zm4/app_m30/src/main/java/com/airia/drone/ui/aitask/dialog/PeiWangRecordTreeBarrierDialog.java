package com.airia.drone.ui.aitask.dialog;

import android.app.Activity;
import android.app.ProgressDialog;
import com.fczw.aipatrol.util.AiriaThreadPoolManager;
import java.util.Map;
import com.airia.drone.application.App;
import java.util.HashMap;
import java.lang.Thread;
import java.util.Iterator;
import java.util.Comparator;
import dji.v5.common.utils.GpsUtils;
import com.fczw.aipatrol.autopilot.peiwang.wp.data.WpInfo;
import android.widget.CheckBox;
import android.annotation.SuppressLint;
import android.content.Context;
import android.os.Build;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;
import android.widget.AdapterView;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.RelativeLayout;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.ProgressBar;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.serializer.SerializerFeature;
import kotlin.Unit;
import kotlin.jvm.functions.Function1;
import kotlin.text.Charsets;
import com.airia.drone.payload.core.PlManager;
import com.airia.drone.payload.data.PlBaseResp;
import com.airia.drone.payload.data.PlReqChannelModeling;
import com.airia.drone.payload.data.PlReqDaoxianModeling;
import com.airia.drone.payload.data.PlError;
import com.fczw.aipatrol.autopilot.peiwang.wp.WpUtil;
import java.io.File;
import com.fczw.aipatrol.data.PointSimpleData;
import com.airia.drone.payload.data.AiriaCMDType;


import androidx.annotation.NonNull;
import androidx.constraintlayout.widget.ConstraintLayout;

import com.airia.drone.R;
import com.airia.drone.core.AiriaDroneController;
import com.airia.drone.data.AiriaDroneStatus;
import com.airia.drone.ui.adapter.SpinnerAdapter;
import com.airia.drone.ui.dialog.CustomDialog;
import com.airia.drone.ui.dialog.onDialogButtonClickCallback;
import com.airia.drone.ui.view.LineAndTowerPatchView;
import com.airia.drone.ui.view.base.checkable.CheckableLayout;
import com.airia.drone.ui.view.base.checkable.CheckableTextView;
import com.airia.drone.ui.view.base.checkable.OnItemCheckedListener;
import com.fczw.aipatrol.autopilot.peiwang.PeiWangNavHandler;
import com.fczw.aipatrol.autopilot.peiwang.data.PeiWangNavSetting;
import com.fczw.aipatrol.data.LineTowerTaskData;
import com.fczw.aipatrol.data.PeiWangLineAndTowerPatch;
import com.fczw.aipatrol.data.TaskInfo;
import com.fczw.aipatrol.util.LineRuleUtils;
import com.fczw.aipatrol.util.ToastUtils;
import com.fczw.aipatrol.util.ToolUtil;
import com.tencent.mars.xlog.Log;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;

public class PeiWangRecordTreeBarrierDialog extends CustomDialog {
    private static final String TAG = "PeiWangRecordTreeBarrierDialog";
    private float velocityControlCoefficient = 0.7f;
    private float safeAlt = 20;
    private double peiWangShotDistance = 2.7, peiwangShotMinRectScale = 0.32, daoxianMaxRectScale = 0.22;
    private LinearLayout ly_select_line_name, ly_td_only, ly_not_td, ll_more_config, ll_single_line_view;
    public TextView task_name_info, fly_speed_num, shot_distance_num, shot_rect_scale_num, daoxian_rect_scale_num, btn_cancel, btn_confirm, tower_record_order_des;
    private EditText line_name_info, et_safeAlt, et_tower_no, et_gimbal_pitch, edittext_groundAlt, edittext_dis2Top;
    private SeekBar seekbar_fly_speed, seekbar_shot_distance, seekbar_shot_rect_scale, seekbar_daoxian_rect_scale;
    private Switch switch_tower_record_order, switch_tower_shot, switch_thermal_need, switch_td_only, switch_not_td, switch_manual_shoot_need, switch_manual_collect_tower_need;
    private ImageView iv_fly_speed_plus, iv_fly_speed_minus, iv_shot_distance_plus, iv_shot_distance_minus, iv_shot_rect_scale_plus, iv_shot_rect_scale_minus, iv_daoxian_rect_scale_plus, iv_daoxian_rect_scale_minus;
    private TextView dialog_title;
    private CheckableTextView tv_more_config, tv_point_config;
    private ImageView dialog_cancel, iv_point_detail;
    private RadioGroup rg_record_point, rg_fly_mode, rg_terrain_type;
    private Spinner spinner_line_name_info;
    private SpinnerAdapter spinner_line_name_info_adapter;

    private ConstraintLayout ly_tower_no, ly_dis2Top, ly_safeAlt, ly_groundAlt, ly_point_config;
    private Switch switch_tower_no_shot;
    private CheckableLayout channel_modeling_fly_mode;
    private CheckableLayout daoxian_modeling_fly_mode;
    private CheckableLayout satellite_status;
    private CheckBox cb_fly_align_channel, cb_channel_modeling_pitch_vertical_to_slope;

    //线路前进方向，前后左右
    private int direction = 0;
    private double nextTowerDirection = -200;
    private LineTowerTaskData currentLineTowerTaskData;

    private int channelModelingFlyMode = -1;
    private int daoxianModelingFlyMode = -1;
    private boolean posDataFromPl = false;
    private boolean flyAlignChannel = false;
    private boolean channelModelingPitchVerticalToSlope = false;

    private Spinner sp_wp_crt_line, sp_wp_crt_tower;
    private SpinnerAdapter sp_wp_crt_line_adapter, sp_wp_crt_tower_adapter;
    private ProgressBar dialog_peiwang_tree_barrier_pb;

    public boolean isFlyAlignChannel() {
        return flyAlignChannel;
    }

    public boolean isChannelModelingPitchVerticalToSlope() {
        return channelModelingPitchVerticalToSlope;
    }

    public boolean isPosDataFromPl() {
        return posDataFromPl;
    }

    public int getChannelModelingFlyMode() {
        return channelModelingFlyMode;
    }

    public int getDaoxianModelingFlyMode() {
        return daoxianModelingFlyMode;
    }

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
    private boolean needThermal = true;

    private int gimbalPitchForShotFourSide = -20;
    private String towerName;

    private String lineName;

    private long firstTowerNo = -1;
    private int towerType = -1;
    private boolean needWriteTaskInfo = true;
    private int selectLineIndex = -1;

    //杆头宽度最大值（超过不下降）
    private double poleHeadMaxWidth = 55.0;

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

    public double getDaoxianMaxRectScale() {
        return daoxianMaxRectScale;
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

    private boolean simulateAndNotUseRtk;
    /**
     * 参数化航点飞行时飞至塔顶与塔高距离
     */
    private double dis2Top = 5;

    /**
     * 参数化航点模式进行飞塔
     */
    private boolean isWayPointFlyToTower = false;

    public boolean isWayPointFlyToTower() {
        return isWayPointFlyToTower;
    }

    private LinearLayout ll_lines_container, ll_single_line;
    private TextView tv_add_line;
    private List<LineAndTowerPatchView> lineAndTowerPatchViewList = new ArrayList<>();
    private RelativeLayout ll_multi_loop_lines;
    public List<PeiWangLineAndTowerPatch> peiWangLineAndTowerPatchList;

    private void initLineAndTowerPatches(Context context, List<PeiWangLineAndTowerPatch> _peiWangLineAndTowerPatchList) {
        peiWangLineAndTowerPatchList = _peiWangLineAndTowerPatchList;
        if (peiWangLineAndTowerPatchList != null && !peiWangLineAndTowerPatchList.isEmpty()) {
            // 仅仅显示第一个回路
            for (int i = 0; i < 1/* peiWangLineAndTowerPatchList.size() */; i++) {
                LineAndTowerPatchView view = new LineAndTowerPatchView(context, peiWangLineAndTowerPatchList.get(i), ll_lines_container, false);
                lineAndTowerPatchViewList.add(view);
            }
        } else {
            LineAndTowerPatchView view = new LineAndTowerPatchView(context, null, ll_lines_container, false);
            lineAndTowerPatchViewList.add(view);
            view.initContent();
        }
        orderIncrease = peiWangLineAndTowerPatchList.get(0).increaseTowerNo;

        if (lineAndTowerPatchViewList.size() > 0) {
            lineAndTowerPatchViewList.get(0).setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
                @Override
                public void onCheckedChanged(RadioGroup group, int checkedId) {
                    orderIncrease = checkedId == R.id.rb_sort_ascend;

                    checkNextTowerWp();
                }
            });   
        }
    }

    public PeiWangRecordTreeBarrierDialog(Context context, int width, int height, LineTowerTaskData lineTowerTaskData, TaskInfo taskInfo, @NonNull onDialogButtonClickCallback clickCallback) {
        super(context, width, height, R.layout.dialog_peiwang_record_tree_barrier, R.style.myDialogTheme);
        setCancelable(false);
        currentLineTowerTaskData = lineTowerTaskData;
        dialog_title = findViewById(R.id.dialog_ly_title).findViewById(R.id.dialog_title);
        dialog_title.setText("树障手采");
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
            sendReq(clickCallback);
        });

        switch_tower_no_shot = findViewById(R.id.switch_tower_no_shot);

        if (PeiWangNavHandler.TMP_HIDE_USELESS_MENU) {
            findViewById(R.id.ly_settings).setVisibility(View.GONE);
        }

        daoxian_modeling_fly_mode = findViewById(R.id.daoxian_modeling_fly_mode);
        daoxian_modeling_fly_mode.setOnItemCheckedListener((index, item) -> {
            if (index == 1) {
                daoxianModelingFlyMode = PeiWangNavSetting.DAOXIAN_MODELING_FLY_MODE_TWO_POINT;
            } else {
                daoxianModelingFlyMode = PeiWangNavSetting.DAOXIAN_MODELING_FLY_MODE_THREE_POINT;
            }
        });
        daoxian_modeling_fly_mode.check(1);
        
        channel_modeling_fly_mode = findViewById(R.id.channel_modeling_fly_mode);
        channel_modeling_fly_mode.setOnItemCheckedListener((index, item) -> {
            if (index == 1) {
                channelModelingFlyMode = PeiWangNavSetting.CHANNEL_MODELING_FLY_MODE_TOP;
            } else {
                channelModelingFlyMode = PeiWangNavSetting.CHANNEL_MODELING_FLY_MODE_SIDE;
            }
        });
        channel_modeling_fly_mode.check(1);
        findViewById(R.id.ll_channel_modeling_fly_mode).setVisibility(View.GONE);

        satellite_status = findViewById(R.id.satellite_status);
        satellite_status.setOnItemCheckedListener((index, item) -> {
            if (index == 1) {
                posDataFromPl = true;
            } else {
                posDataFromPl = false;
            }
        });
        satellite_status.check(0);
        findViewById(R.id.ll_satellite_status).setVisibility(View.GONE);

        cb_fly_align_channel = findViewById(R.id.cb_fly_align_channel);
        cb_fly_align_channel.setOnCheckedChangeListener((buttonView, isChecked) -> {
            flyAlignChannel = isChecked;
        });
        cb_fly_align_channel.setChecked(true);
        cb_fly_align_channel.setVisibility(View.GONE);

        cb_channel_modeling_pitch_vertical_to_slope = findViewById(R.id.cb_channel_modeling_pitch_vertical_to_slope);
        cb_channel_modeling_pitch_vertical_to_slope.setOnCheckedChangeListener((buttonView, isChecked) -> {
            channelModelingPitchVerticalToSlope = isChecked;
        });
        cb_channel_modeling_pitch_vertical_to_slope.setChecked(false);
    }

    @Override
    public void show() {
        //起飞后以当前高度作为安全高度，未起飞则是20米
        if (AiriaDroneStatus.getDroneStatus().onFlying) {
            et_safeAlt.setText(String.valueOf(Math.round(AiriaDroneStatus.getDroneStatus().relativeAlt)));
        } else {
            et_safeAlt.setText("20");
        }
        ly_safeAlt.setVisibility(View.GONE);
        if (switch_thermal_need != null) {
            boolean supportThermal = AiriaDroneStatus.getDroneStatus().supportThermal;
            switch_thermal_need.setEnabled(supportThermal);
        }
        if (switch_manual_collect_tower_need != null) {
            if (currentLineTowerTaskData.isOnLineTask()) {
                switch_manual_collect_tower_need.setChecked(false);
                switch_manual_collect_tower_need.setEnabled(false);
            } else {
                switch_manual_collect_tower_need.setEnabled(true);
            }
        }
        if (isWayPointFlyToTower) {
            ly_groundAlt.setVisibility(View.VISIBLE);
            ly_dis2Top.setVisibility(View.VISIBLE);
        } else {
            ly_groundAlt.setVisibility(View.GONE);
            ly_dis2Top.setVisibility(View.GONE);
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
            if (currentLineTowerTaskData.getLineNames() != null && currentLineTowerTaskData.getLineNames().size() > 1) {
                spinner_line_name_info_adapter = null;
                spinner_line_name_info_adapter = new SpinnerAdapter(context, R.layout.spinner_checked_black_text, currentLineTowerTaskData.getLineNames().toArray(new String[]{}), spinner_line_name_info);
                spinner_line_name_info_adapter.setDropDownViewResource(R.layout.spinner_item_layout);
                spinner_line_name_info.setAdapter(spinner_line_name_info_adapter);
                ly_select_line_name.setVisibility(View.VISIBLE);
            } else {
                ly_select_line_name.setVisibility(View.GONE);
            }
            proTowerNo();
            lineAndTowerPatchViewList.clear();
            ll_lines_container.removeAllViews();
            initLineAndTowerPatches(context, currentLineTowerTaskData.getPeiWangLineAndTowerPatchList());
            if (taskInfo == null) {
                ll_single_line_view.setVisibility(View.GONE);
            } else {
                ll_multi_loop_lines.setVisibility(View.GONE);
            }
        }
    }

    private void sendReq(onDialogButtonClickCallback clickCallback) {
        if (!PlManager.getInstance().ready(true)) {
            return;
        }
        PointSimpleData crtPointData = WpUtil.loadTowerTopShootPointFromWpFile(new File(mCrtWpFilePath));
        PointSimpleData nextPointData = WpUtil.loadTowerTopShootPointFromWpFile(new File(mNextWpFilePath));
        if (crtPointData == null || nextPointData == null) {
            ToastUtils.setResultToToast("从航线中提取位置信息失败");
            return;
        }

        
        dialog_peiwang_tree_barrier_pb.setVisibility(View.VISIBLE);
        
        AiriaThreadPoolManager.execute(new Runnable() {
            @Override
            public void run() {
                String taskName = String.format("%s_%s_%s", sPreferedLineName, mCrtTowerName, mNextTowerName);
                PlReqChannelModeling item = PlReqChannelModeling.build(taskName, PlReqChannelModeling.                  CMD_REACH_START_POINT);
                item.setExtra(crtPointData.getLat(), crtPointData.getLon(), crtPointData.getAlt(), nextPointData.getLat(), nextPointData.getLon(), nextPointData.getAlt(), 16.0);
                String content = JSON.toJSONString(item);

                String respContent = PlManager.getInstance().sendSync(AiriaCMDType.CMD_104.CMDType, content.getBytes(Charsets.UTF_8), null, 15_000L);

                dialog_peiwang_tree_barrier_pb.post(new Runnable() {
                    @Override
                    public void run() {
                        dialog_peiwang_tree_barrier_pb.setVisibility(View.GONE);

                        String error = proPlResp(respContent);
                        if (error != null) {
                            ToastUtils.setResultToToast(error);
                        } else {
                            dismiss();
                            clickCallback.onPositiveClick();
                            ToastUtils.setResultToToast("采集成功");
                        }
                    }
                });
            }
        });
    }

    private String proPlResp(String respContent) {
        if (respContent == null) {
            return "指令异常：超时未得到盒子响应";
        }
        if ("".equals(respContent)) {
            return "指令异常：发送失败";
        }
        PlBaseResp plResp = JSON.parseObject(respContent, PlBaseResp.class);

        if (plResp == null || plResp.getRet() == null) {
            return "指令异常：指令响应数据异常\n" + respContent;
        }
        if (plResp.ok()) {
            return null;
        } else {
            Integer ret = plResp.getRet();
            return "指令异常：失败，错误码：" + ret;
        }
    }

    private void proTowerNo() {
        String towerNo = currentLineTowerTaskData.getTower_no();
        if (towerNo != null) {
            String[] towerNoArray = towerNo.split("_");
            if (towerNoArray == null || towerNoArray.length < 2) {
                et_tower_no.setText(towerNo);
            } else {
                et_tower_no.setText(towerNoArray[0]);
            }

        } else {
            et_tower_no.setText("#001");
        }
    }

    private void initPeiWangSettings(Context context, TaskInfo taskInfo) {
        edittext_groundAlt = findViewById(R.id.edittext_groundAlt);
        edittext_dis2Top = findViewById(R.id.edittext_dis2Top);
        et_safeAlt = findViewById(R.id.et_safeAlt);
        task_name_info = findViewById(R.id.task_name_info);
        line_name_info = findViewById(R.id.line_name_info);
        if (currentLineTowerTaskData != null) {
            task_name_info.setText(currentLineTowerTaskData.getTaskName());
            line_name_info.setText(currentLineTowerTaskData.getLineName());
        }
        ll_single_line_view = findViewById(R.id.ll_single_line_view);
        ll_single_line = findViewById(R.id.ll_single_line);
        ly_select_line_name = findViewById(R.id.ly_select_line_name);
        spinner_line_name_info = findViewById(R.id.spinner_line_name_info);
        if (currentLineTowerTaskData != null && currentLineTowerTaskData.getLineNames() != null && currentLineTowerTaskData.getLineNames().size() > 1) {
            spinner_line_name_info_adapter = new SpinnerAdapter(context, R.layout.spinner_checked_black_text, currentLineTowerTaskData.getLineNames().toArray(new String[]{}), spinner_line_name_info);
            spinner_line_name_info_adapter.setDropDownViewResource(R.layout.spinner_item_layout);
            spinner_line_name_info.setAdapter(spinner_line_name_info_adapter);
            ly_select_line_name.setVisibility(View.VISIBLE);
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
                    line_name_info.setText(currentLineTowerTaskData.getLineNames().get(position));
                }

                @Override
                public void onNothingSelected(AdapterView<?> parent) {

                }
            });
        } else {
            ly_select_line_name.setVisibility(View.GONE);
        }
        ll_multi_loop_lines = findViewById(R.id.ll_multi_loop_lines);
        ll_lines_container = findViewById(R.id.ll_lines_container);
        initLineAndTowerPatches(context, currentLineTowerTaskData.getPeiWangLineAndTowerPatchList());
        tv_add_line = findViewById(R.id.tv_add_line);
        tv_add_line.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                LineAndTowerPatchView view = new LineAndTowerPatchView(context, null, ll_lines_container, true);
                lineAndTowerPatchViewList.add(view);
                view.initContent();
                ll_lines_container.requestLayout();
            }
        });
        ly_tower_no = findViewById(R.id.ly_tower_no);
        ly_dis2Top = findViewById(R.id.ly_dis2Top);
        rg_fly_mode = findViewById(R.id.rg_fly_mode);
        rg_fly_mode.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(RadioGroup group, int checkedId) {
                switch (checkedId) {
                    case R.id.rb_fly_mode_ai:
                        isWayPointFlyToTower = false;
                        ly_dis2Top.setVisibility(View.GONE);
                        ly_groundAlt.setVisibility(View.GONE);
                        break;
                    case R.id.rb_fly_mode_param:
                        isWayPointFlyToTower = true;
                        ly_dis2Top.setVisibility(View.VISIBLE);
                        ly_groundAlt.setVisibility(View.VISIBLE);
                        break;
                    default:
                        break;
                }
            }
        });
        et_tower_no = findViewById(R.id.et_tower_no);
        proTowerNo();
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


        switch_thermal_need = findViewById(R.id.switch_thermal_need);
        switch_thermal_need.setOnCheckedChangeListener((buttonView, isChecked) -> needThermal = isChecked);
        boolean supportThermal = AiriaDroneStatus.getDroneStatus().supportThermal;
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
        //导线宽度占比
        daoxian_rect_scale_num = findViewById(R.id.daoxian_rect_scale_num);
        seekbar_daoxian_rect_scale = findViewById(R.id.seekbar_daoxian_rect_scale);
        seekbar_daoxian_rect_scale.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    daoxianMaxRectScale = progress / 100.0;
                    String desc = String.format(Locale.CHINESE, "%.2f", daoxianMaxRectScale);
                    daoxian_rect_scale_num.setText(desc);
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {

            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {

            }
        });
        iv_daoxian_rect_scale_plus = findViewById(R.id.iv_daoxian_rect_scale_plus);
        iv_daoxian_rect_scale_plus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (daoxianMaxRectScale < 0.6) {
                    daoxianMaxRectScale = daoxianMaxRectScale + 0.01;
                }
                seekbar_daoxian_rect_scale.setProgress((int) (daoxianMaxRectScale * 100));
                String desc = String.format(Locale.CHINESE, "%.2f", daoxianMaxRectScale);
                daoxian_rect_scale_num.setText(desc);
            }
        });
        iv_daoxian_rect_scale_minus = findViewById(R.id.iv_daoxian_rect_scale_minus);
        iv_daoxian_rect_scale_minus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (daoxianMaxRectScale > 0.1) {
                    daoxianMaxRectScale = daoxianMaxRectScale - 0.01;
                }
                seekbar_daoxian_rect_scale.setProgress((int) (daoxianMaxRectScale * 100));
                String desc = String.format(Locale.CHINESE, "%.2f", daoxianMaxRectScale);
                daoxian_rect_scale_num.setText(desc);
            }
        });

        et_gimbal_pitch = findViewById(R.id.et_gimbal_pitch);
        rg_record_point = findViewById(R.id.rg_record_point);
        switch_tower_shot = findViewById(R.id.switch_tower_shot);
        ly_td_only = findViewById(R.id.ly_td_only);
        ly_not_td = findViewById(R.id.ly_not_td);
        switch_td_only = findViewById(R.id.switch_td_only);
        switch_not_td = findViewById(R.id.switch_not_td);
        iv_point_detail = findViewById(R.id.iv_point_detail);
        switch_tower_shot.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked) {
                switch_not_td.setChecked(false);
                switch_td_only.setChecked(false);
            }
            refreshPointShow();
        });
        switch_td_only.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked) {
                switch_not_td.setChecked(false);
                switch_tower_shot.setChecked(false);
            }
            refreshPointShow();
        });
        switch_not_td.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked) {
                switch_td_only.setChecked(false);
                switch_tower_shot.setChecked(false);
            }
            refreshPointShow();
        });
        rg_record_point.setOnCheckedChangeListener((group, checkedId) -> {
            switch (checkedId) {
                case R.id.rb_point_normal:
                    isShotAboveTower = true;
                    ly_td_only.setVisibility(View.VISIBLE);
                    ly_not_td.setVisibility(View.VISIBLE);
                    et_gimbal_pitch.setText("-50");
                    refreshPointShow();
                    break;
                case R.id.rb_point_diagonal:
                    isShotAboveTower = false;
                    ly_td_only.setVisibility(View.GONE);
                    ly_not_td.setVisibility(View.GONE);
                    switch_not_td.setChecked(false);
                    switch_td_only.setChecked(false);
                    et_gimbal_pitch.setText("-10");
                    refreshPointShow();
                    break;
                default:
                    break;
            }
        });

        if (isShotAboveTower) {
            ly_td_only.setVisibility(View.VISIBLE);
            ly_not_td.setVisibility(View.VISIBLE);
            et_gimbal_pitch.setText("-50");
        } else {
            ly_td_only.setVisibility(View.GONE);
            ly_not_td.setVisibility(View.GONE);
            switch_not_td.setChecked(false);
            switch_td_only.setChecked(false);
            et_gimbal_pitch.setText("-20");
        }
        refreshPointShow();
        switch_manual_shoot_need = findViewById(R.id.switch_manual_shoot_need);
        switch_manual_collect_tower_need = findViewById(R.id.switch_manual_collect_tower_need);
        if (currentLineTowerTaskData.isOnLineTask()) {
            switch_manual_collect_tower_need.setChecked(false);
            switch_manual_collect_tower_need.setEnabled(false);
        } else {
            switch_manual_collect_tower_need.setEnabled(true);
        }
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

        if (taskInfo == null) {
            ll_single_line_view.setVisibility(View.GONE);
        } else {
            ll_multi_loop_lines.setVisibility(View.GONE);
        }
        tv_more_config = findViewById(R.id.tv_more_config);
        ll_more_config = findViewById(R.id.ll_more_config);
        tv_more_config.check(false);
        ll_more_config.setVisibility(View.GONE);
        tv_more_config.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                tv_more_config.check(!tv_more_config.checked());
                if (tv_more_config.checked()) {
                    ll_more_config.setVisibility(View.VISIBLE);
                } else {
                    ll_more_config.setVisibility(View.GONE);
                }
            }
        });
        tv_point_config = findViewById(R.id.tv_point_config);
        ly_point_config = findViewById(R.id.ly_point_config);
        tv_point_config.check(false);
        ly_point_config.setVisibility(View.GONE);
        tv_point_config.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                tv_point_config.check(!tv_point_config.checked());
                if (tv_point_config.checked()) {
                    ly_point_config.setVisibility(View.VISIBLE);
                } else {
                    ly_point_config.setVisibility(View.GONE);
                }
            }
        });
        ly_safeAlt = findViewById(R.id.ly_safeAlt);
        ly_groundAlt = findViewById(R.id.ly_groundAlt);

        sp_wp_crt_line = findViewById(R.id.sp_wp_crt_line);
        sp_wp_crt_tower = findViewById(R.id.sp_wp_crt_tower);
        tv_wp_next_tower = findViewById(R.id.tv_wp_next_tower);
        dialog_peiwang_tree_barrier_pb = findViewById(R.id.dialog_peiwang_tree_barrier_pb);

        findSelfWpByPos();
    }

    private static String sPreferedLineName = null;

    private List<String> mLineList = new ArrayList<>();
    private HashMap<String, List<WpInfo>> mLineTowerMap = new HashMap<>();
    private String mCrtWpFilePath = null;
    private String mNextWpFilePath = null;

    private String mCrtTowerName = null;
    private String mNextTowerName = null;

    private void findSelfWpByPos() {
        mLineList.clear();
        mLineTowerMap.clear();

        Map<String, List<WpInfo>> wpNameMap = App.getInstance().getWpNameMap();
        if (wpNameMap != null && !wpNameMap.isEmpty()) {
            double crtLat = AiriaDroneStatus.getDroneStatus().latitude;
            double crtLng = AiriaDroneStatus.getDroneStatus().longitude;


            final double DISTANCE_RANGE = 200;
            
            HashMap<String, Double> lineTowerDistanceMap = new HashMap<>();

            String splitFuhao = null;
            for (Map.Entry<String, List<WpInfo>> entry : wpNameMap.entrySet()) {
                List<WpInfo> tempList = entry.getValue();

                List<WpInfo> inRangeWpList = new ArrayList<>();
                for (WpInfo wpInfo : tempList) {
                    double[] pos = wpInfo.getPos();
                    if (pos != null && pos.length > 1) {
                        double distance = GpsUtils.distance(crtLat, crtLng, pos[0], pos[1]);
                        if (distance < DISTANCE_RANGE) {
                            inRangeWpList.add(wpInfo);
                        }
                    }
                }
                
                if (!inRangeWpList.isEmpty()) {
                    inRangeWpList.sort((o1, o2) -> {
                        double[] pos1 = o1.getPos();
                        double[] pos2 = o2.getPos();
                        if (pos1 != null && pos1.length > 1 && pos2 != null && pos2.length > 1) {
                            double distance1 = GpsUtils.distance(crtLat, crtLng, pos1[0], pos1[1]);
                            double distance2 = GpsUtils.distance(crtLat, crtLng, pos2[0], pos2[1]);
                            return Double.compare(distance2, distance1);
                        } else {
                            return 0;
                        }
                    });
                    Log.i(TAG, "record tree barrier: in range list: %s", inRangeWpList.toString());

                    double[] nearestWpPos = inRangeWpList.get(0).getPos();
                    double nearestWpDistance = GpsUtils.distance(crtLat, crtLng, nearestWpPos[0], nearestWpPos[1]);
                    mLineTowerMap.put(entry.getKey(), inRangeWpList);
                    lineTowerDistanceMap.put(entry.getKey(), nearestWpDistance);
                }
            }

            List<Map.Entry<String, Double>> sortedEntries = new ArrayList<>(lineTowerDistanceMap.entrySet());
            sortedEntries.sort(Comparator.comparing(Map.Entry::getValue));
            for (Map.Entry<String, Double> entry : sortedEntries) {
                mLineList.add(entry.getKey());
            }
        }

        sp_wp_crt_line.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                String chosenLineName = mLineList.get(position);
                sPreferedLineName = chosenLineName;
                onLineChosen(chosenLineName);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });
        sp_wp_crt_line_adapter = new SpinnerAdapter(getContext(), R.layout.spinner_checked_black_text,
                mLineList.toArray(new String[]{}), sp_wp_crt_line);
        sp_wp_crt_line_adapter.setDropDownViewResource(R.layout.spinner_item_layout);
        sp_wp_crt_line.setAdapter(sp_wp_crt_line_adapter);

        if (mLineList.size() > 0) {
            int preferIndex = mLineList.indexOf(sPreferedLineName);
            if (preferIndex < 0) {
                preferIndex = 0;
            }
            sp_wp_crt_line.setSelection(preferIndex);
        }
    }

    private TextView tv_wp_next_tower;

    private void onLineChosen(String lineName) {
        List<WpInfo> towerWpList = new ArrayList<>();
        if (mLineTowerMap.containsKey(lineName)) {
            towerWpList.addAll(mLineTowerMap.get(lineName));    
        }

        List<String> towerNameList = new ArrayList<>();
        for (WpInfo wpInfo : towerWpList) {
            towerNameList.add(wpInfo.getFileName());
        }

        sp_wp_crt_tower.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                WpInfo chosenWp = towerWpList.get(position);
                mCrtWpFilePath = chosenWp.getFilePath();

                checkNextTowerWp();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });
        sp_wp_crt_tower_adapter = new SpinnerAdapter(getContext(), R.layout.spinner_checked_black_text,
                towerNameList.toArray(new String[]{}), sp_wp_crt_tower);
        sp_wp_crt_tower_adapter.setDropDownViewResource(R.layout.spinner_item_layout);
        sp_wp_crt_tower.setAdapter(sp_wp_crt_tower_adapter);

        if (towerNameList.size() > 0) {
            sp_wp_crt_tower.setSelection(0);
        }
    }

    private void checkNextTowerWp() {
        mNextWpFilePath = null;
                mCrtTowerName = null;

                String splitFuhao = null;
                if (mCrtWpFilePath.contains("_")) {
                    splitFuhao = "_";
                } else if (mCrtWpFilePath.contains("@@@")) {
                    splitFuhao = "@@@";
                }
                Log.i(TAG, "(crt)search wp by pos, chosen: %s", mCrtWpFilePath);

                boolean isNextWpFound = false;
                if (splitFuhao != null) {
                    Map<String, List<WpInfo>> wpNameMap = App.getInstance().getWpNameMap();
                    if (wpNameMap != null && !wpNameMap.isEmpty()) {
                        String crtLineName = sPreferedLineName;
                        List<WpInfo> wpFiles = wpNameMap.get(crtLineName);

                        mCrtTowerName = mCrtWpFilePath.substring(mCrtWpFilePath.lastIndexOf(splitFuhao) + splitFuhao.length(), mCrtWpFilePath.lastIndexOf("."));

                        mNextTowerName = LineTowerTaskData.getNextTowerName(mCrtTowerName, orderIncrease);
                        String tempNextLineTowerName = String.format("%s%s%s", crtLineName, splitFuhao, mNextTowerName);

                        for (WpInfo wpInfo : wpFiles) {
                            if (wpInfo.getFileName().contains(tempNextLineTowerName)) {
                                mNextWpFilePath = wpInfo.getFilePath();
                                break;
                            }
                        }

                        if (mNextWpFilePath != null) {
                            isNextWpFound = true;
                        }
                        Log.i(TAG, "(next)search wp by name: %s, %s, %s, %s", crtLineName, mNextTowerName, splitFuhao, isNextWpFound);
                    }
                }

                tv_wp_next_tower.setCompoundDrawablesWithIntrinsicBounds(0, 0, isNextWpFound ? R.mipmap.icon_yes : R.mipmap.icon_no, 0);
    }

    private boolean confirmPeiWangSettings(TaskInfo taskInfo) {
        if (mCrtWpFilePath == null) {
            ToastUtils.setResultToToast("当前杆塔无航迹");
            return false;
        }
        if (mNextWpFilePath == null) {
            ToastUtils.setResultToToast("下一条杆塔无航迹");
            return false;
        }
        if (taskInfo == null) {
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
                        return false;
                    }
                }
            }

            peiWangLineAndTowerPatchList.clear();
            for (int i = 0; i < lineAndTowerPatchViewList.size(); i++) {
                peiWangLineAndTowerPatchList.add(lineAndTowerPatchViewList.get(i).getPeiWangLineAndTowerPack());
            }
            if (peiWangLineAndTowerPatchList.isEmpty()) {
                ToastUtils.setResultToToast("至少添加一条线路信息！！");
                return false;
            }
            currentLineTowerTaskData.setOrUpdatePeiWangLineAndTowerPatchList(peiWangLineAndTowerPatchList);
            //如果是单回路未添加回路的情况下，就认为是正常的采点，记录当前杆塔号
            towerName = peiWangLineAndTowerPatchList.get(0).towerName;
            firstTowerNo = LineTowerTaskData.getCurrentTowerStepNumber(towerName);
            orderIncrease = peiWangLineAndTowerPatchList.get(0).increaseTowerNo;
            if (firstTowerNo < 0) {
                ToastUtils.setResultToToast("请输入大于0的杆塔号");
                return false;
            }
            currentLineTowerTaskData.setTower_no(towerName);
            lineName = peiWangLineAndTowerPatchList.get(0).lineName;
        } else {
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
                firstTowerNo = LineTowerTaskData.getCurrentTowerStepNumber(et_tower_no.getText().toString());
                if (firstTowerNo < 0) {
                    ToastUtils.setResultToToast("请输入大于0的杆塔号");
                    return false;
                }
                towerName = "#" + et_tower_no.getText().toString().trim().replace("#", "");
                Log.i("Patrol@peiwang@", "start firstTowerNo:" + firstTowerNo + ";towerName:" + towerName);
            }
        }
        needShotOthers = switch_not_td.isChecked() || switch_td_only.isChecked() || switch_tower_shot.isChecked();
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

    public boolean isTdOnly() {
        return switch_td_only.isChecked();
    }

    public boolean isNotTd() {
        return switch_not_td.isChecked();
    }

    public boolean isManualShootPointNeed() {
        return switch_manual_shoot_need.isChecked();
    }

    public boolean isManualCollectTowerNeed() {
        return switch_manual_collect_tower_need.isChecked();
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

    public boolean isZoomShotTowerNo() {
        return switch_tower_no_shot.isChecked();
    }

    @SuppressLint("UseCompatLoadingForDrawables")
    private void refreshPointShow() {
        if (switch_tower_shot.isChecked()) {
            if (isShotAboveTower) {
                iv_point_detail.setBackground(getContext().getResources().getDrawable(R.mipmap.ic_six_point_all));
            } else {
                iv_point_detail.setBackground(getContext().getResources().getDrawable(R.mipmap.ic_seven_point_all));
            }
        } else if (switch_td_only.isChecked()) {
            iv_point_detail.setBackground(getContext().getResources().getDrawable(R.mipmap.ic_six_point_only_route));
        } else if (switch_not_td.isChecked()) {
            iv_point_detail.setBackground(getContext().getResources().getDrawable(R.mipmap.ic_six_point_noroute));
        } else {
            iv_point_detail.setBackground(getContext().getResources().getDrawable(R.mipmap.ic_six_point_top));
        }
    }
}
