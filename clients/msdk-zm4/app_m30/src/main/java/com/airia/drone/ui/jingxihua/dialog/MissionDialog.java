package com.airia.drone.ui.jingxihua.dialog;

import android.content.Context;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.View;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RadioGroup;
import android.widget.RelativeLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.airia.drone.R;
import com.airia.drone.application.App;
import com.airia.drone.data.AiriaDroneStatus;
import com.airia.drone.ui.dialog.CustomDialog;
import com.fczw.aipatrol.data.TaskInfo;
import com.fczw.aipatrol.data.status.SceneMode;
import com.fczw.aipatrol.data.status.TaskMode;

import java.util.Locale;

public class MissionDialog extends CustomDialog {

    private TextView tv_dialog_mission_title;
    private LinearLayout ll_dialog_mission_setting, ll_dialog_mission_rectify, ll_dialog_mission_ev;
    private RadioGroup rg_model, rg_head_mode, rg_gimbal_pitch_mode;
    private EditText edittext_groundAlt, edittext_highest_alt, edittext_takeoff_Alt, edittext_goHome_Alt;
    private int chosenSpeed = 3;
    private CheckBox cb_rectify_enable, cb_record_video, cb_watch_rtk, cb_test_experience_help, cb_test_ai_help, cb_thermal_need,
            cb_auto_rtl, cb_focus_auto, cb_spot_check, cb_defect_enable, cb_detour, cb_ai_contrast, cb_reverse_waypoints, cb_only_show_next_tower;
    private SeekBar seekBar_flight_speed, seekbar_dialog_mission_rectify_time, seekbar_dialog_mission_ev_steps;
    private TextView tv_flight_spped, tv_dialog_mission_rectify_time, tv_dialog_mission_ev_steps;

    //飞机沿航线前进过程中，机头是否沿着飞机前进方向
    private boolean isHeadAlongWayLine = false;

    //飞机沿航线前进过程中，云台是否沿着飞机前进方向朝向正前方
    private boolean isGimbalAlongWayLine = false;
    private boolean rectify_enable = true;
    private boolean focus_auto = true;
    private boolean check_rtk = false;
    private boolean test_ai_help = false;
    private boolean test_experience_help = false;
    private int ev_steps = 0;

    public int getEv_steps() {
        return ev_steps;
    }

    public boolean isUse_npu() {
        return use_npu;
    }

    private boolean use_npu = false;
    private boolean spot_check = false;
    private boolean detour_enable = false;
    private boolean record_video = false;
    private boolean auto_rtl = false;
    private boolean defect_enable = false;
    private boolean ai_contrast_enable = false;
    private boolean isPd = true;
    private boolean reverseWaypoints = false;
    private boolean onlyShootNextTower = false;
    private RelativeLayout rl_dialog_mission_uploading;
    private TextView tv_dialog_mission_uploading_progress_tip, tv_dialog_mission_alt_setting_alert, tv_dialog_mission_brief_info, tv_dialog_mission_load_waypoints;
    private ProgressBar pb_dialog_mission_uploading;
    private TextView btn_dialog_mission_start;
    private double groundAlt = 0, takeoffAlt = 0, goHomeAlt = 0, safeAlt = 0;
    private boolean simulateAndNotUseRtk;
    private TextWatcher textWatcher;
    private ImageView iv_fly_speed_plus, iv_fly_speed_minus, iv_rectify_time_plus, iv_rectify_time_minus, iv_ev_steps_plus, iv_ev_steps_minus;

    final String SPEED = "8 米/秒";
    private int speed = 3;
    private int AiHelpTimeInMs = 1200;
    private boolean thermal_need = false;

    public boolean isThermal_need() {
        return thermal_need;
    }

    private int rectify_time_progress = 12;

    public int getAiHelpTimeInMs() {
        return AiHelpTimeInMs;
    }

    public boolean isRectify_enable() {
        return rectify_enable;
    }

    public boolean isFocus_auto() {
        return focus_auto;
    }

    public boolean isSpot_check() {
        return spot_check;
    }

    public boolean isAi_contrast_enable() {
        return ai_contrast_enable;
    }

    public boolean isRecord_video() {
        return record_video;
    }

    public boolean isAuto_rtl() {
        return auto_rtl;
    }

    public int getChosenSpeed() {
        return speed;
    }

    public boolean isDefect_enable() {
        return defect_enable;
    }

    public boolean isPd() {
        return App.getInstance().getLoginUserDetailData().getSceneId() == SceneMode.SCENE_MODE_PD.sceneId;
    }

    public boolean isReverseWaypoints() {
        return reverseWaypoints;
    }

    public boolean isOnlyShootNextTower() {
        return onlyShootNextTower;
    }

    public boolean isPatrolTypeNeedChose() {
        return rectify_enable /*&& rg_model != null && rg_model.getCheckedRadioButtonId() == -1*/;
    }

    public MissionDialog(Context context, TaskInfo taskInfo, int width, int height, int layout, int style, @NonNull OnClickCallback onClickCallback) {
        super(context, width, height, layout, style);
        tv_dialog_mission_title = this.findViewById(R.id.dialog_ly_title).findViewById(R.id.dialog_title);
        tv_dialog_mission_title.setText("飞行设置");
        tv_dialog_mission_load_waypoints = this.findViewById(R.id.tv_dialog_mission_load_waypoints);
        tv_dialog_mission_load_waypoints
                .setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        tv_dialog_mission_load_waypoints.setEnabled(false);
                        onClickCallback.onConfirm();
                        tv_dialog_mission_load_waypoints.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                tv_dialog_mission_load_waypoints.setEnabled(true);
                            }
                        }, 5000);
                    }
                });
        ll_dialog_mission_setting = this.findViewById(R.id.ll_dialog_mission_setting);
        ll_dialog_mission_setting.setVisibility(View.VISIBLE);

        cb_detour = this.findViewById(R.id.cb_detour);
        cb_detour.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                detour_enable = isChecked;
            }
        });

        cb_thermal_need = this.findViewById(R.id.cb_thermal_need);
        boolean supportThermal = AiriaDroneStatus.getDroneStatus().supportThermal;
        cb_thermal_need.setEnabled(supportThermal);
        cb_thermal_need.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                thermal_need = isChecked;
            }
        });
        if (taskInfo != null) {
            if (supportThermal && taskInfo.getTask_mode() == TaskMode.TASK_MODE_WP_INFRA.mode) {
                thermal_need = true;
                cb_thermal_need.setChecked(true);
                cb_thermal_need.setEnabled(false);
            }
        }
        cb_defect_enable = this.findViewById(R.id.cb_defect_enable);
        cb_defect_enable.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                defect_enable = isChecked;
            }
        });

        cb_reverse_waypoints = this.findViewById(R.id.cb_reverse_waypoints);
        cb_reverse_waypoints.setOnCheckedChangeListener((buttonView, isChecked) -> reverseWaypoints = isChecked);

        cb_only_show_next_tower = this.findViewById(R.id.cb_only_show_next_tower);
        cb_only_show_next_tower.setOnCheckedChangeListener((buttonView, isChecked) -> onlyShootNextTower = isChecked);
        if (taskInfo == null) {
            cb_only_show_next_tower.setVisibility(View.VISIBLE);
        }
        if (isPd) {
            cb_detour.setEnabled(true);
            cb_defect_enable.setEnabled(true);
        } else {
            detour_enable = false;
            cb_detour.setChecked(false);
            cb_detour.setEnabled(false);
            cb_defect_enable.setChecked(false);
            cb_defect_enable.setEnabled(false);
        }
        /*rg_model = this.findViewById(R.id.rg_model);
        rg_model.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(RadioGroup group, int checkedId) {
                switch (checkedId) {
                    case R.id.rb_model_pd:
                        isPd = true;
                        cb_detour.setEnabled(true);
                        cb_defect_enable.setEnabled(true);
                        break;
                    case R.id.rb_model_sd:
                        isPd = false;
                        detour_enable = false;
                        cb_detour.setChecked(false);
                        cb_detour.setEnabled(false);
                        cb_defect_enable.setChecked(false);
                        cb_defect_enable.setEnabled(false);
                    default:
                        break;
                }
            }
        });*/
        rg_head_mode = findViewById(R.id.rg_head_mode);
        rg_head_mode.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(RadioGroup group, int checkedId) {
                switch (checkedId) {
                    case R.id.rb_head_mode_along:
                        isHeadAlongWayLine = true;
                        break;
                    case R.id.rb_head_mode_rotate:
                        isHeadAlongWayLine = false;
                        break;
                    default:
                        break;
                }
            }
        });
        rg_gimbal_pitch_mode = findViewById(R.id.rg_gimbal_pitch_mode);
        rg_gimbal_pitch_mode.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(RadioGroup group, int checkedId) {
                switch (checkedId) {
                    case R.id.rb_gimbal_pitch_mode_along:
                        isGimbalAlongWayLine = true;
                        break;
                    case R.id.rb_gimbal_pitch_mode_rotate:
                        isGimbalAlongWayLine = false;
                        break;
                }
            }
        });
        tv_flight_spped = findViewById(R.id.tv_dialog_mission_speed);
        seekBar_flight_speed = this.findViewById(R.id.seekbar_dialog_mission_flight_speed);
        seekBar_flight_speed.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                speed = progress;
                if (speed > 15) {
                    speed = 15;
                } else if (speed < 1) {
                    speed = 1;
                }
                tv_flight_spped.setText(SPEED.replace("8", String.valueOf(speed)));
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
                if (speed < 15) {
                    speed++;
                }
                seekBar_flight_speed.setProgress(speed);
            }
        });
        iv_fly_speed_minus = findViewById(R.id.iv_fly_speed_minus);
        iv_fly_speed_minus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (speed > 1) {
                    speed--;
                }
                seekBar_flight_speed.setProgress(speed);
            }
        });

        cb_record_video = this.findViewById(R.id.cb_record_video);
        cb_record_video.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                record_video = isChecked;
            }
        });
        cb_rectify_enable = this.findViewById(R.id.cb_rectify_enable);
        cb_rectify_enable.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                rectify_enable = isChecked;
                if (rectify_enable) {
                    cb_defect_enable.setEnabled(true);
                    ll_dialog_mission_rectify.setVisibility(View.VISIBLE);
                } else {
                    cb_defect_enable.setEnabled(false);
                    cb_defect_enable.setChecked(false);
                    ll_dialog_mission_rectify.setVisibility(View.GONE);
                }
            }
        });

        ll_dialog_mission_rectify = findViewById(R.id.ll_dialog_mission_rectify);
        tv_dialog_mission_rectify_time = findViewById(R.id.tv_dialog_mission_rectify_time);
        seekbar_dialog_mission_rectify_time = findViewById(R.id.seekbar_dialog_mission_rectify_time);
        seekbar_dialog_mission_rectify_time.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                rectify_time_progress = progress;
                if (rectify_time_progress > 35) {
                    rectify_time_progress = 35;
                } else if (rectify_time_progress < 5) {
                    rectify_time_progress = 5;
                }
                AiHelpTimeInMs = rectify_time_progress * 100;
                tv_dialog_mission_rectify_time.setText(String.format(Locale.CHINESE, "%.1f 秒", rectify_time_progress / 10f));
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {

            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {

            }
        });

        iv_rectify_time_plus = findViewById(R.id.iv_rectify_time_plus);
        iv_rectify_time_plus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (rectify_time_progress < 35) {
                    rectify_time_progress++;
                }
                seekbar_dialog_mission_rectify_time.setProgress(rectify_time_progress);
            }
        });
        iv_rectify_time_minus = findViewById(R.id.iv_rectify_time_minus);
        iv_rectify_time_minus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (rectify_time_progress > 5) {
                    rectify_time_progress--;
                }
                seekbar_dialog_mission_rectify_time.setProgress(rectify_time_progress);
            }
        });

        cb_ai_contrast = findViewById(R.id.cb_ai_contrast);
        cb_ai_contrast.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                ai_contrast_enable = isChecked;
                if (isChecked) {
                    cb_thermal_need.setChecked(false);
                    cb_thermal_need.setEnabled(false);
                } else {
                    boolean supportThermal = AiriaDroneStatus.getDroneStatus().supportThermal;
                    cb_thermal_need.setEnabled(supportThermal);
                }
            }
        });

        cb_focus_auto = this.findViewById(R.id.cb_focus_auto);
        cb_focus_auto.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                focus_auto = isChecked;
                if (!focus_auto) {
                    cb_spot_check.setChecked(false);
                    cb_spot_check.setEnabled(false);
                    ll_dialog_mission_ev.setVisibility(View.GONE);
                } else {
                    cb_spot_check.setEnabled(true);
                    ll_dialog_mission_ev.setVisibility(View.VISIBLE);
                }
            }
        });
        ll_dialog_mission_ev = findViewById(R.id.ll_dialog_mission_ev);
        tv_dialog_mission_ev_steps = findViewById(R.id.tv_dialog_mission_ev_steps);
        seekbar_dialog_mission_ev_steps = findViewById(R.id.seekbar_dialog_mission_ev_steps);
        seekbar_dialog_mission_ev_steps.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (progress > 9) {
                    progress = 9;
                } else if (progress < 0) {
                    progress = 0;
                }
                ev_steps = progress;
                tv_dialog_mission_ev_steps.setText(String.valueOf(progress));
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {

            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {

            }
        });

        iv_ev_steps_plus = findViewById(R.id.iv_ev_steps_plus);
        iv_ev_steps_plus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (ev_steps < 9) {
                    ev_steps++;
                }
                seekbar_dialog_mission_ev_steps.setProgress(ev_steps);
            }
        });
        iv_ev_steps_minus = findViewById(R.id.iv_ev_steps_minus);
        iv_ev_steps_minus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (ev_steps > 0) {
                    ev_steps--;
                }
                seekbar_dialog_mission_ev_steps.setProgress(ev_steps);
            }
        });

        cb_spot_check = this.findViewById(R.id.cb_spot_check);
        cb_spot_check.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                spot_check = isChecked;
            }
        });

        cb_watch_rtk = findViewById(R.id.cb_watch_rtk);
        cb_watch_rtk.setEnabled(false);
        cb_watch_rtk.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                check_rtk = isChecked;
            }
        });
//        cb_test_experience_help = findViewById(R.id.cb_test_experience_help);
//        cb_test_experience_help.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
//            @Override
//            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
//                test_experience_help = isChecked;
//            }
//        });
//        cb_test_ai_help = findViewById(R.id.cb_test_ai_help);
//        cb_test_ai_help.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
//            @Override
//            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
//                test_ai_help = isChecked;
//            }
//        });

        edittext_groundAlt = findViewById(R.id.edittext_groundAlt);
        edittext_highest_alt = findViewById(R.id.edittext_highest_alt);
        edittext_takeoff_Alt = findViewById(R.id.edittext_takeoff_Alt);
        textWatcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {

            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {

            }

            @Override
            public void afterTextChanged(Editable s) {
                if (s != null && !TextUtils.isEmpty(s.toString())) {
                    double tmp = Double.parseDouble(s.toString().trim());
                    if (tmp - safeAlt < -0.6) {
                        tv_dialog_mission_alt_setting_alert.setVisibility(View.VISIBLE);
                        tv_dialog_mission_alt_setting_alert.setText("起飞或者返航高度设置可能有风险，请仔细检查");
                        if (tmp - safeAlt > -5) {
                            tv_dialog_mission_alt_setting_alert.setTextColor(getContext().getResources().getColor(R.color.red_dark));
                        } else {
                            tv_dialog_mission_alt_setting_alert.setTextColor(getContext().getResources().getColor(R.color.red_light));
                        }
                    } else {
                        tv_dialog_mission_alt_setting_alert.setVisibility(View.INVISIBLE);
                    }
                }
            }
        };
        edittext_takeoff_Alt.addTextChangedListener(textWatcher);
        edittext_goHome_Alt = findViewById(R.id.edittext_goHome_Alt);
        edittext_goHome_Alt.addTextChangedListener(textWatcher);
        rl_dialog_mission_uploading = this.findViewById(R.id.rl_dialog_mission_uploading);
        rl_dialog_mission_uploading.setVisibility(View.GONE);
        tv_dialog_mission_alt_setting_alert = this.findViewById(R.id.tv_dialog_mission_alt_setting_alert);
        tv_dialog_mission_alt_setting_alert.setVisibility(View.GONE);
        tv_dialog_mission_uploading_progress_tip = this.findViewById(R.id.tv_dialog_mission_uploading_progress_tip);
        pb_dialog_mission_uploading = this.findViewById(R.id.pb_dialog_progress);
        tv_dialog_mission_brief_info = findViewById(R.id.tv_dialog_mission_brief_info);
        btn_dialog_mission_start = findViewById(R.id.btn_dialog_mission_start);
        btn_dialog_mission_start.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                btn_dialog_mission_start.setEnabled(false);
                onClickCallback.onStart();
                btn_dialog_mission_start.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        btn_dialog_mission_start.setEnabled(true);
                    }
                }, 3000);
            }
        });
        this.setCancelable(false);
        this.setCanceledOnTouchOutside(false);
        this.findViewById(R.id.dialog_ly_title).findViewById(R.id.dialog_cancel).setOnClickListener(v -> {
            onClickCallback.onCanceled();
        });
    }

    public boolean isHeadAlongWayLine() {
        return isHeadAlongWayLine;
    }

    public boolean isGimbalAlongWayLine() {
        return isGimbalAlongWayLine;
    }

    public boolean isTest_ai_help() {
        return test_ai_help;
    }

    public boolean isTest_experience_help() {
        return test_experience_help;
    }

    public boolean isCheck_rtk() {
        return check_rtk;
    }

    public boolean isDetour_enable() {
        return detour_enable;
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

    public double getTakeOffAlt() {
        if (edittext_takeoff_Alt.getText() != null) {
            String takeoffAltString = edittext_takeoff_Alt.getText().toString().trim();
            try {
                takeoffAlt = Double.parseDouble(takeoffAltString);
            } catch (NumberFormatException e) {
                e.printStackTrace();
            }
        }
        return takeoffAlt;
    }

    public double getGoHomeAlt() {
        if (edittext_goHome_Alt.getText() != null) {
            String goHomeAltString = edittext_goHome_Alt.getText().toString().trim();
            try {
                goHomeAlt = Double.parseDouble(goHomeAltString);
            } catch (NumberFormatException e) {
                e.printStackTrace();
            }
        }
        return goHomeAlt;
    }

    public void showFlightSettingPanel(boolean simulateAndNotUseRtk, double groundAlt, double highestPointRelativeAlt) {
        tv_dialog_mission_title.setText("飞行设置");
        ll_dialog_mission_setting.setVisibility(View.VISIBLE);
        rl_dialog_mission_uploading.setVisibility(View.GONE);
        this.simulateAndNotUseRtk = simulateAndNotUseRtk;
        this.groundAlt = groundAlt;
        this.safeAlt = highestPointRelativeAlt;
        this.takeoffAlt = highestPointRelativeAlt;
        this.goHomeAlt = highestPointRelativeAlt;
        // TODO: 2022/7/5 需要检查起飞高度和起点高度
        edittext_highest_alt.setText(String.format("%.1f", safeAlt));
        edittext_takeoff_Alt.setText(String.format("%.1f", takeoffAlt));
        edittext_goHome_Alt.setText(String.format("%.1f", goHomeAlt));
        edittext_groundAlt.setText(String.format("%.1f", groundAlt));
        edittext_groundAlt.setEnabled(simulateAndNotUseRtk);
        cb_watch_rtk.setEnabled(!simulateAndNotUseRtk);
        if (!isShowing()) {
            show();
        }
    }

    public void showUploadingPanel(String missionDescription, int totalPointCount) {
        tv_dialog_mission_title.setText("航点任务上传中");
        ll_dialog_mission_setting.setVisibility(View.GONE);
        rl_dialog_mission_uploading.setVisibility(View.VISIBLE);
        tv_dialog_mission_brief_info.setText(missionDescription);
        btn_dialog_mission_start.setEnabled(false);
        btn_dialog_mission_start.setText("请等待航点任务完成准备工作");
        tv_dialog_mission_uploading_progress_tip.setText(0 + "/" + totalPointCount);
        pb_dialog_mission_uploading.setProgress(0);
        pb_dialog_mission_uploading.setMax(totalPointCount);
        if (!isShowing()) {
            show();
        }
    }

    public void showMissionStartPanel() {
        if (tv_dialog_mission_title != null) {
            tv_dialog_mission_title.post(new Runnable() {
                @Override
                public void run() {
                    tv_dialog_mission_title.setText("航点任务准备完毕");
                    tv_dialog_mission_uploading_progress_tip.setText("完成");
                    btn_dialog_mission_start.setEnabled(true);
                    btn_dialog_mission_start.setText("启动航点任务");
                }
            });
        }
    }

    public void updateWaypointUploadProgress(int progress, int total) {
        tv_dialog_mission_uploading_progress_tip.setText((progress + 1) + "/" + total);
        pb_dialog_mission_uploading.setProgress(progress + 1);
        pb_dialog_mission_uploading.setMax(total);
    }

    public void updateTitle(String t) {
        tv_dialog_mission_title.setText(t);

    }

    public void clear() {
        if (edittext_goHome_Alt != null) {
            edittext_goHome_Alt.removeTextChangedListener(textWatcher);
        }
        if (edittext_takeoff_Alt != null) {
            edittext_takeoff_Alt.removeTextChangedListener(textWatcher);
        }
    }

    public interface OnClickCallback {
        /**
         * 点击了取消任务
         */
        void onCanceled();

        /**
         * 点击了确认执行任务
         */
        void onConfirm();

        void onStart();

    }


}
