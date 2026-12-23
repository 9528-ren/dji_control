package com.airia.drone.ui.view;

import android.annotation.SuppressLint;
import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.airia.drone.R;
import com.fczw.aipatrol.autopilot.peiwang.PeiWangNavHandler;

public class AINavInfoView extends LinearLayout {
    private final String TAG = "Patrol@AINavInfoView";
    private Context mContext;
    private TextView info_title, tv_nav_line, tv_nav_tower, tv_nav_stage, tv_nav_pic;
    private ImageView nav_info_cancel;
    private RelativeLayout layout_info_title, ly_nav_pic;

    public AINavInfoView(Context context) {
        super(context);
        initView(context);
    }

    public AINavInfoView(Context context, AttributeSet attrs) {
        super(context, attrs);
        initView(context);
    }

    public AINavInfoView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        initView(context);
    }

    @SuppressLint("CutPasteId")
    public void initView(@NonNull Context context) {
        mContext = context;
        View view = inflate(mContext, R.layout.layout_nav_go_info, this);
        layout_info_title = view.findViewById(R.id.layout_info_title);
        info_title = layout_info_title.findViewById(R.id.info_title);
        tv_nav_line = view.findViewById(R.id.tv_nav_line);
        tv_nav_tower = view.findViewById(R.id.tv_nav_tower);
        tv_nav_stage = view.findViewById(R.id.tv_nav_stage);
        ly_nav_pic = view.findViewById(R.id.ly_nav_pic);
        tv_nav_pic = view.findViewById(R.id.tv_nav_pic);
        nav_info_cancel = layout_info_title.findViewById(R.id.info_cancel);
    }

    public void setCancelCallback(onDialogButtonClickCallback clickCallback) {
        nav_info_cancel.setOnClickListener(v -> {
            clickCallback.onNegativeClick();
        });
    }

    public void refreshLineName(String lineName) {
        tv_nav_line.setText(lineName);
    }

    public void refreshTowerName(String towerName) {
        tv_nav_tower.setText(towerName);
    }

    public void refreshNavStage(String stageDes) {
        tv_nav_stage.setText(stageDes);
    }

    public void refreshTowerShoot(String shoot) {
        tv_nav_pic.setText(shoot);
    }

    public void initInfoShow(String lineName, String towerName, boolean isShotAboveTower) {
        info_title.setText("自适应巡检进行中");
        tv_nav_line.setText(lineName);
        tv_nav_tower.setText(towerName);
        tv_nav_stage.setText("起飞阶段");
        tv_nav_pic.setText(isShotAboveTower ? "0/6" : "0/7");
        tv_nav_pic.setVisibility(VISIBLE);
        if (PeiWangNavHandler.TMP_HIDE_USELESS_MENU) {
            ly_nav_pic.setVisibility(GONE);
        }
    }

    public void initTreeObstaclesInfoShow(String lineName, String towerName) {
        info_title.setText("树障巡检进行中");
        tv_nav_line.setText(lineName);
        tv_nav_tower.setText(towerName);
        tv_nav_stage.setText("起飞阶段");
        tv_nav_pic.setText("0/5");
        tv_nav_pic.setVisibility(VISIBLE);
    }

    public void initWaypointInfoShow(String lineName, String towerName) {
        info_title.setText("航点任务中");
        tv_nav_line.setText(lineName);
        tv_nav_tower.setText(towerName);
        tv_nav_stage.setText("飞往杆塔");
        ly_nav_pic.setVisibility(GONE);
    }

    public void refreshInfoShow(boolean isManual) {
        info_title.setText(isManual ? "人工采塔中" : "自适应巡检进行中");
        tv_nav_stage.setText(isManual ? "采点中" : "飞往杆塔");
        ly_nav_pic.setVisibility(isManual ? GONE : VISIBLE);
    }


    public interface onDialogButtonClickCallback {
        void onNegativeClick();
    }
}
