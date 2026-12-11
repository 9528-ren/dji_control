package com.airia.drone.ui.view;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.View;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import com.airia.drone.R;
import com.airia.drone.ui.view.base.checkable.CheckableLayout;
import com.airia.drone.ui.view.base.checkable.CheckableTextView;
import com.fczw.aipatrol.autopilot.peiwang.data.PeiWangNavSetting;
import com.fczw.aipatrol.autopilot.peiwang.data.TowerAttrBean;
import com.fczw.aipatrol.data.LineTowerTaskData;

import java.util.ArrayList;
import java.util.List;

public class AITowerInfoView extends LinearLayout {
    private final String TAG = "Patrol@AITowerInfoView";
    private Context mContext;
    private TextView tv_nav_line, tv_cur_tower, tv_nxt_tower;
    private CheckableLayout ly_check_tower_attribute, ly_check_tower_type;
    private CheckableTextView check_tower_attribute_1, check_tower_attribute_2, check_tower_attribute_3, check_tower_attribute_4;
    private actionListener actionListener;
    private static final long TIMEOUT_DURATION = 6000;
    private static final long TIMEOUT_DURATION_CLICK = 3000;
    private Handler timeoutHandler;
    private Runnable timeoutRunnable;
    private int towerType = 0;
    private GridLayout gl_shoot_six, gl_shoot_seven;
    private CheckableTextView shoot_six_right, shoot_six_front, shoot_six_left, shoot_six_back, shoot_six_tongdao, shoot_six_device, shoot_six_tower_no;
    private CheckableTextView shoot_seven_head, shoot_seven_panorama, shoot_seven_left, shoot_seven_right, shoot_seven_device, shoot_seven_tower_no;

    public AITowerInfoView(Context context) {
        super(context);
        initView(context);
    }

    public AITowerInfoView(Context context, AttributeSet attrs) {
        super(context, attrs);
        initView(context);
    }

    public AITowerInfoView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        initView(context);
    }

    public void initView(@NonNull Context context) {
        mContext = context;
        View view = inflate(mContext, R.layout.layout_nav_tower_info, this);
        tv_nav_line = view.findViewById(R.id.tv_nav_line);
        tv_cur_tower = view.findViewById(R.id.tv_cur_tower);
        tv_nxt_tower = view.findViewById(R.id.tv_nxt_tower);
        ly_check_tower_attribute = view.findViewById(R.id.ly_check_tower_attribute);
        ly_check_tower_type = view.findViewById(R.id.ly_check_tower_type);
        check_tower_attribute_1 = view.findViewById(R.id.check_tower_attribute_1);
        check_tower_attribute_2 = view.findViewById(R.id.check_tower_attribute_2);
        check_tower_attribute_3 = view.findViewById(R.id.check_tower_attribute_3);
        check_tower_attribute_4 = view.findViewById(R.id.check_tower_attribute_4);
        gl_shoot_six = view.findViewById(R.id.gl_shoot_six);
        gl_shoot_seven = view.findViewById(R.id.gl_shoot_seven);
        shoot_six_right = view.findViewById(R.id.shoot_six_right);
        shoot_six_front = view.findViewById(R.id.shoot_six_front);
        shoot_six_left = view.findViewById(R.id.shoot_six_left);
        shoot_six_back = view.findViewById(R.id.shoot_six_back);
        shoot_six_tongdao = view.findViewById(R.id.shoot_six_tongdao);
        shoot_six_device = view.findViewById(R.id.shoot_six_device);
        shoot_six_tower_no = view.findViewById(R.id.shoot_six_tower_no);
        shoot_seven_head = view.findViewById(R.id.shoot_seven_head);
        shoot_seven_panorama = view.findViewById(R.id.shoot_seven_panorama);
        shoot_seven_left = view.findViewById(R.id.shoot_seven_left);
        shoot_seven_right = view.findViewById(R.id.shoot_seven_right);
        shoot_seven_device = view.findViewById(R.id.shoot_seven_device);
        shoot_seven_tower_no = view.findViewById(R.id.shoot_seven_tower_no);

        timeoutHandler = new Handler(Looper.getMainLooper());
        timeoutRunnable = new Runnable() {
            @Override
            public void run() {
                if (actionListener != null) {
                    actionListener.endCheck();
                }
            }
        };

        tv_nav_line.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                resetTimeoutTimer();
                if (actionListener != null) {
                    actionListener.onClick();
                }
            }
        });
        tv_cur_tower.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                resetTimeoutTimer();
                if (actionListener != null) {
                    actionListener.onClick();
                }
            }
        });

        tv_nxt_tower.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                resetTimeoutTimer();
                if (actionListener != null) {
                    actionListener.onClick();
                }
            }
        });
        ly_check_tower_attribute.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                resetTimeoutTimer();
            }
        });

        ly_check_tower_type.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                resetTimeoutTimer();
            }
        });
        gl_shoot_six.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                resetTimeoutTimer();
            }
        });
        gl_shoot_seven.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                resetTimeoutTimer();
            }
        });
        ly_check_tower_type.setOnItemCheckedListener((index, item) -> {
            towerType = index + 1;
        });

        setupCheckableTextViewClick(shoot_six_right);
        setupCheckableTextViewClick(shoot_six_front);
        setupCheckableTextViewClick(shoot_six_left);
        setupCheckableTextViewClick(shoot_six_back);
        setupCheckableTextViewClick(shoot_six_tongdao);
        setupCheckableTextViewClick(shoot_six_device);
        setupCheckableTextViewClick(shoot_six_tower_no);

        setupCheckableTextViewClick(shoot_seven_head);
        setupCheckableTextViewClick(shoot_seven_panorama);
        setupCheckableTextViewClick(shoot_seven_left);
        setupCheckableTextViewClick(shoot_seven_right);
        setupCheckableTextViewClick(shoot_seven_device);
        setupCheckableTextViewClick(shoot_seven_tower_no);

        setupCheckableTextViewClick(check_tower_attribute_1);
        setupCheckableTextViewClick(check_tower_attribute_2);
        setupCheckableTextViewClick(check_tower_attribute_3);
        setupCheckableTextViewClick(check_tower_attribute_4);
    }

    private void setupCheckableTextViewClick(CheckableTextView textView) {
        if (textView != null) {
            textView.setOnClickListener(v -> resetTimeoutTimer());
        }
    }

    public interface actionListener {
        void onClick();

        void endCheck();
    }

    public void setOnActionListener(actionListener l) {
        actionListener = l;
    }

    public void refreshTowerInfo(LineTowerTaskData currentLineTowerTaskData) {
        tv_nav_line.setText(currentLineTowerTaskData.getLineName());
        String[] towerNameArray = currentLineTowerTaskData.getTmpNavTpd().getChannelTowerName().split("_");
        if (towerNameArray.length > 0) {
            tv_cur_tower.setText(towerNameArray[0]);

            if (towerNameArray.length > 1) {
                tv_nxt_tower.setText(towerNameArray[1]);
            } else {
                String towerNameCrt = LineTowerTaskData.addSharpIfNotExist(towerNameArray[0]);

                int step = currentLineTowerTaskData.isTowerNoOrderIncreasing() ? 1 : -1;
                long crtTowerNo = LineTowerTaskData.getCurrentTowerStepNumber(towerNameCrt) == -99 ? -99 : LineTowerTaskData.getCurrentTowerStepNumber(towerNameCrt) + step;
                String towerNameNext = LineTowerTaskData.getTpdTowerName(towerNameCrt, crtTowerNo);
                tv_nxt_tower.setText(towerNameNext);
            }
        }
    }

    public void initInfoShow(LineTowerTaskData currentLineTowerTaskData, TowerAttrBean towerAttrBean, PeiWangNavSetting peiWangNavSetting) {
        tv_nav_line.setText(currentLineTowerTaskData.getLineName());
        tv_cur_tower.setText(currentLineTowerTaskData.getTmpNavTpd().getTowerName());
        tv_nxt_tower.setText(currentLineTowerTaskData.getTmpNavTpd().getNextTowerName());
        check_tower_attribute_1.check(towerAttrBean.isFirstTower());
        check_tower_attribute_2.check(towerAttrBean.isLastTower());
        if (towerAttrBean.isNaiZhang()) {
            ly_check_tower_type.check(1);
            towerType = 2;
        } else if (towerAttrBean.isStraightTower()) {
            ly_check_tower_type.check(0);
            towerType = 1;
        }
        if (peiWangNavSetting.isTongdaoKuaixun()) {
            gl_shoot_six.setVisibility(View.GONE);
            gl_shoot_seven.setVisibility(View.GONE);
        } else if (peiWangNavSetting.isShotAboveTower()) {
            gl_shoot_six.setVisibility(View.VISIBLE);
            gl_shoot_seven.setVisibility(View.GONE);
            if (peiWangNavSetting.isNeedShootDevice()) {
                shoot_six_device.setVisibility(View.VISIBLE);
            } else {
                shoot_six_device.setVisibility(View.GONE);
                shoot_six_device.check(false);
            }
            if (peiWangNavSetting.isNeedShootTowerNo()) {
                shoot_six_tower_no.setVisibility(View.VISIBLE);
            } else {
                shoot_six_tower_no.setVisibility(View.GONE);
                shoot_six_tower_no.check(false);
            }
        } else {
            gl_shoot_six.setVisibility(View.GONE);
            gl_shoot_seven.setVisibility(View.VISIBLE);
            if (peiWangNavSetting.isNeedShootDevice()) {
                shoot_seven_device.setVisibility(View.VISIBLE);
            } else {
                shoot_seven_device.setVisibility(View.GONE);
                shoot_seven_device.check(false);
            }
            if (peiWangNavSetting.isNeedShootTowerNo()) {
                shoot_seven_tower_no.setVisibility(View.VISIBLE);
            } else {
                shoot_seven_tower_no.setVisibility(View.GONE);
                shoot_seven_tower_no.check(false);
            }
        }
        startTimeoutTimer(TIMEOUT_DURATION);
    }

    private void startTimeoutTimer(long timeoutDuration) {
        stopTimeoutTimer();
        timeoutHandler.postDelayed(timeoutRunnable, timeoutDuration);
    }

    public void resetTimeoutTimer() {
        stopTimeoutTimer();
        startTimeoutTimer(TIMEOUT_DURATION_CLICK);
    }

    public void stopTimeoutTimer() {
        if (timeoutHandler != null && timeoutRunnable != null) {
            timeoutHandler.removeCallbacks(timeoutRunnable);
        }
    }

    public void cleanup() {
        stopTimeoutTimer();
    }

    public String getTowerName() {
        return tv_cur_tower.getText().toString();
    }

    public String getNextTowerName() {
        return tv_nxt_tower.getText().toString();
    }

    public String getChannelTowerName() {
        return String.format("%s_%s", getTowerName(), getNextTowerName());
    }

    public String getLineName() {
        return tv_nav_line.getText().toString();
    }

    public String getTowerAttribute() {
        StringBuilder sb = new StringBuilder();
        if (check_tower_attribute_1.checked()) {
            sb.append("1");
        } else {
            sb.append("0");
        }
        if (check_tower_attribute_2.checked()) {
            sb.append("1");
        } else {
            sb.append("0");
        }
        return sb.toString();
    }

    //杆塔属性: 0:默认，1：起始塔，2：终端塔，3：支出塔 从本杆塔转出支线或者与别的线路共用本杆塔，4：交跨塔 与上一基或下一基之间有跨线 ，5：台区塔
    public int[] getAttribute_types() {
        List<Integer> attributeTypes = new ArrayList<>();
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
            attributeTypes.add(5);
        }
        if (attributeTypes.isEmpty()) {
            attributeTypes.add(0);
        }
        int[] attribute_types = new int[attributeTypes.size()];
        for (int i = 0; i < attributeTypes.size(); i++) {
            attribute_types[i] = attributeTypes.get(i);
        }
        return attribute_types;
    }

    public int getTowerType() {
        return towerType;
    }

    public boolean shootSixRight() {
        return gl_shoot_six.getVisibility() == View.VISIBLE && shoot_six_right.checked();
    }

    public boolean shootSixFront() {
        return gl_shoot_six.getVisibility() == View.VISIBLE && shoot_six_front.checked();
    }

    public boolean shootSixLeft() {
        return gl_shoot_six.getVisibility() == View.VISIBLE && shoot_six_left.checked();
    }

    public boolean shootSixBack() {
        return gl_shoot_six.getVisibility() == View.VISIBLE && shoot_six_back.checked();
    }

    public boolean shootSixTongdao() {
        return gl_shoot_six.getVisibility() == View.VISIBLE && shoot_six_tongdao.checked();
    }

    public boolean shootSixDevice() {
        return gl_shoot_six.getVisibility() == View.VISIBLE && shoot_six_device.checked();
    }

    public boolean shootSixTowerNo() {
        return gl_shoot_six.getVisibility() == View.VISIBLE && shoot_six_tower_no.checked();
    }

    public boolean shootSevenHead() {
        return gl_shoot_seven.getVisibility() == View.VISIBLE && shoot_seven_head.checked();
    }

    public boolean shootSevenPanorama() {
        return gl_shoot_seven.getVisibility() == View.VISIBLE && shoot_seven_panorama.checked();
    }

    public boolean shootSevenLeft() {
        return gl_shoot_seven.getVisibility() == View.VISIBLE && shoot_seven_left.checked();
    }

    public boolean shootSevenRight() {
        return gl_shoot_seven.getVisibility() == View.VISIBLE && shoot_seven_right.checked();
    }

    public boolean shootSevenDevice() {
        return gl_shoot_seven.getVisibility() == View.VISIBLE && shoot_seven_device.checked();
    }

    public boolean shootSevenTowerNo() {
        return gl_shoot_seven.getVisibility() == View.VISIBLE && shoot_seven_tower_no.checked();
    }
}
