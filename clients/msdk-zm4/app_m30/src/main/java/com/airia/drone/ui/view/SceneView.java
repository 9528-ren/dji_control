package com.airia.drone.ui.view;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;

import com.airia.drone.R;
import com.fczw.aipatrol.data.PeiWangLineAndTowerPatch;
import com.fczw.aipatrol.util.ToastUtils;

public class SceneView extends LinearLayout {
    private final String TAG = "Patrol@SceneView";
    TextView scene_name;
    LinearLayout ly_scene_bg;
    ImageView iv_select_scene;

    public SceneView(Context context, @Nullable PeiWangLineAndTowerPatch patch, ViewGroup parent, boolean isDeleteEnable) {
        super(context);
        View view = LayoutInflater.from(context).inflate(R.layout.view_scene_item, null);
        parent.addView(view);
        scene_name = view.findViewById(R.id.scene_name);
        iv_select_scene = view.findViewById(R.id.iv_select_scene);
        ly_scene_bg = view.findViewById(R.id.ly_scene_bg);
        ly_scene_bg.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                ToastUtils.setResultToToast("确认删除请长按删除键");
            }
        });
    }
}
