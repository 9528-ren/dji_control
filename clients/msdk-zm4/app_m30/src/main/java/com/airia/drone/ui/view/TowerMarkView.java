package com.airia.drone.ui.view;

import android.content.Context;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;

import com.airia.drone.R;
import com.airia.drone.application.App;
import com.bumptech.glide.Glide;
import com.fczw.aipatrol.data.status.SceneMode;
import com.fczw.aipatrol.data.status.TowerInspectStatus;

public class TowerMarkView extends LinearLayout {
    private TextView tv_content;
    private ImageView image;

    public TowerMarkView(Context context) {
        super(context);
        initView(context);
    }

    public TowerMarkView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        initView(context);
    }

    public TowerMarkView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        initView(context);
    }

    private void initView(Context context) {
        LayoutInflater.from(context).inflate(R.layout.maicro_map_marker, this, true);
        tv_content = findViewById(R.id.titleTv);
        image = findViewById(R.id.iconIv);
    }

    /**
     * @param content
     * @param towerStatus
     */
    public void setContent(String content, int towerStatus) {
        tv_content.setText(content);
        if (towerStatus == TowerInspectStatus.TOWER_NOT_INSPECT.status) {
            if (App.getInstance().getLoginUserDetailData().sceneId == SceneMode.SCENE_MODE_PD.sceneId) {
                Glide.with(App.getInstance().getApplication())
                        .load(R.mipmap.icon_map_tower_blue_pd)
                        .placeholder(R.mipmap.icon_map_tower_blue_pd)
                        .into(image);
            } else {
                Glide.with(App.getInstance().getApplication())
                        .load(R.mipmap.icon_map_tower_blue_sd)
                        .placeholder(R.mipmap.icon_map_tower_blue_sd)
                        .into(image);
            }
        }
        if (towerStatus == TowerInspectStatus.TOWER_INSPECTING.status) {
            if (App.getInstance().getLoginUserDetailData().sceneId == SceneMode.SCENE_MODE_PD.sceneId) {
                Glide.with(App.getInstance().getApplication())
                        .load(R.mipmap.icon_map_tower_orange_pd)
                        .placeholder(R.mipmap.icon_map_tower_orange_pd)
                        .into(image);
            } else {
                Glide.with(App.getInstance().getApplication())
                        .load(R.mipmap.icon_map_tower_orange_sd)
                        .placeholder(R.mipmap.icon_map_tower_orange_sd)
                        .into(image);
            }
        }
        if (towerStatus == TowerInspectStatus.TOWER_INSPECTED.status) {
            if (App.getInstance().getLoginUserDetailData().sceneId == SceneMode.SCENE_MODE_PD.sceneId) {
                Glide.with(App.getInstance().getApplication())
                        .load(R.mipmap.icon_map_tower_green_pd)
                        .placeholder(R.mipmap.icon_map_tower_green_pd)
                        .into(image);
            } else {
                Glide.with(App.getInstance().getApplication())
                        .load(R.mipmap.icon_map_tower_green_sd)
                        .placeholder(R.mipmap.icon_map_tower_green_sd)
                        .into(image);
            }
        }

        if (towerStatus == TowerInspectStatus.TOWER_NOT_SELECT.status) {
            if (App.getInstance().getLoginUserDetailData().sceneId == SceneMode.SCENE_MODE_PD.sceneId) {
                Glide.with(App.getInstance().getApplication())
                        .load(R.mipmap.icon_map_tower_gray_pd)
                        .placeholder(R.mipmap.icon_map_tower_gray_pd)
                        .into(image);
            } else {
                Glide.with(App.getInstance().getApplication())
                        .load(R.mipmap.icon_map_tower_gray_sd)
                        .placeholder(R.mipmap.icon_map_tower_gray_sd)
                        .into(image);
            }
        }
    }
}
