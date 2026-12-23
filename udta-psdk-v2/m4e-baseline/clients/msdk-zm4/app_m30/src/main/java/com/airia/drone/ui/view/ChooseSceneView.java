package com.airia.drone.ui.view;

import android.annotation.SuppressLint;
import android.content.Context;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.airia.drone.R;
import com.fczw.aipatrol.data.ResponseResult;

import java.util.ArrayList;
import java.util.List;

public class ChooseSceneView extends RecyclerView {
    private ChooseLineAdapter mAdapter;

    public ChooseSceneView(Context context) {
        super(context);
        init();
    }

    public ChooseSceneView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public ChooseSceneView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    public void setData(List<ResponseResult.ScenesBean> dataList) {
        mAdapter.updateData(dataList);
    }

    public @NonNull
    ResponseResult.ScenesBean getSelectedData() {
        return mAdapter.getSelectData();
    }

    public @NonNull
    void setSelectedData(ResponseResult.ScenesBean scenesBean) {
        mAdapter.setSelectData(scenesBean);
    }

    private void init() {
        setLayoutManager(new GridLayoutManager(getContext(), 3));
        mAdapter = new ChooseLineAdapter(getContext(), R.layout.view_scene_item);
        setAdapter(mAdapter);
    }

    public static class ChooseLineAdapter extends Adapter<ChooseLineAdapter.ViewHolder> {
        private List<ResponseResult.ScenesBean> data;
        private Context context;
        private int layoutId;

        private ResponseResult.ScenesBean selectData;

        public ChooseLineAdapter(Context context, int layoutId) {
            this.context = context;
            this.data = new ArrayList<>();
            this.selectData = new ResponseResult.ScenesBean();
            this.layoutId = layoutId;
        }

        @SuppressLint("NotifyDataSetChanged")
        public void updateData(List<ResponseResult.ScenesBean> data) {
            this.data.clear();
            this.data.addAll(data);
            notifyDataSetChanged();
        }

        public ResponseResult.ScenesBean getSelectData() {
            return selectData;
        }

        public void setSelectData(ResponseResult.ScenesBean scenesBean) {
            selectData = scenesBean;
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(context).inflate(layoutId, parent, false);
            return new ViewHolder(view);
        }

        @SuppressLint("NotifyDataSetChanged")
        @Override
        public void onBindViewHolder(final ViewHolder holder, final int position) {
            ResponseResult.ScenesBean item = data.get(position);
            holder.scene_name.setText(item.getName() + "场景");
            proSelectUi(holder, item);
            holder.item.setOnClickListener(v -> {
                boolean checkedNow = holder.iv_select_scene.getVisibility() == VISIBLE;
                if (!checkedNow) {
                    selectData = item;
                }
                notifyDataSetChanged();
            });
        }

        @SuppressLint("UseCompatLoadingForDrawables")
        private void proSelectUi(ViewHolder holder, ResponseResult.ScenesBean item) {
            if (!selectData.equals(item)) {
                holder.iv_select_scene.setVisibility(View.GONE);
                holder.ly_scene_bg.setBackground(context.getDrawable(R.drawable.shape_edittext_stoke_white_1));
            } else {
                holder.ly_scene_bg.setBackground(context.getDrawable(R.mipmap.bg_btn_blue));
                holder.iv_select_scene.setVisibility(View.VISIBLE);
            }
        }

        @Override
        public int getItemCount() {
            return data.size();
        }

        public class ViewHolder extends RecyclerView.ViewHolder {
            private ImageView iv_select_scene;
            private TextView scene_name;
            private LinearLayout ly_scene_bg;
            private View item;

            public ViewHolder(View view) {
                super(view);
                item = view;
                iv_select_scene = view.findViewById(R.id.iv_select_scene);
                scene_name = view.findViewById(R.id.scene_name);
                ly_scene_bg = view.findViewById(R.id.ly_scene_bg);
            }
        }
    }
}
