package com.airia.drone.ui.recordpoint.adapter;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.airia.drone.R;
import com.airia.drone.application.App;
import com.fczw.aipatrol.data.status.SceneMode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class PointLabelAdapter extends RecyclerView.Adapter<PointLabelAdapter.PointLabelViewHolder> {

    private Context mContext;
    private List<String> mLabelList = new ArrayList<>();
    private List<String> mSelectLabelList = new ArrayList<>();
    private LabelSelectListener mLabelSelectListener;


    public PointLabelAdapter(Context context, LabelSelectListener labelSelectListener) {
        this.mContext = context;
        mLabelSelectListener = labelSelectListener;
        setLabelList();
    }

    //1. 输电标签：塔全貌、塔头、塔身、塔基、塔号牌、导线侧、横担侧、绝缘子、
    //    地线、上相、中相、下相、左回、右回、大号侧、小号侧、通道环境、光缆挂点、防鸟设施
    //2. 配网标签：塔头、变压器、通道、塔号牌
    private void setLabelList() {
        String[] labels;
        if (App.getInstance().getLoginUserDetailData().getSceneId() == SceneMode.SCENE_MODE_PD.sceneId) {
            labels = mContext.getResources().getStringArray(R.array.settings_list_seven_point_names);
        } else {
            labels = mContext.getResources().getStringArray(R.array.settings_list_shudian_point_names);
        }
        mLabelList.clear();
        mLabelList.addAll(Arrays.asList(labels));
    }

    @NonNull
    @Override
    public PointLabelAdapter.PointLabelViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new PointLabelViewHolder(LayoutInflater.from(mContext).inflate(R.layout.item_point_label, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull PointLabelAdapter.PointLabelViewHolder holder, int position) {
        holder.tv_point_label.setText(mLabelList.get(holder.getAdapterPosition()));
        holder.tv_point_label.setSelected(false);
        if (mSelectLabelList.size() > 0) {
            if (mSelectLabelList.contains(mLabelList.get(holder.getAdapterPosition()))) {
                holder.tv_point_label.setSelected(true);
            }
        }
        holder.tv_point_label.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String label = mLabelList.get(holder.getAdapterPosition());
                if (holder.tv_point_label.isSelected()) {
                    if (!mSelectLabelList.isEmpty()) {
                        mSelectLabelList.remove(label);
                    }
                    holder.tv_point_label.setSelected(false);
                } else {
                    mSelectLabelList.add(label);
                    holder.tv_point_label.setSelected(true);
                }
                if (mLabelSelectListener != null) {
                    mLabelSelectListener.onLabelSelect(mSelectLabelList);
                }
            }
        });
    }

    @Override
    public int getItemCount() {
        return mLabelList == null ? 0 : mLabelList.size();
    }

    static class PointLabelViewHolder extends RecyclerView.ViewHolder {

        private TextView tv_point_label;

        public PointLabelViewHolder(@NonNull View itemView) {
            super(itemView);
            tv_point_label = itemView.findViewById(R.id.tv_point_label);
        }
    }

    public void setSelectLabelList(List<String> mSelectLabelList) {
        this.mSelectLabelList = mSelectLabelList;
    }

    public interface LabelSelectListener {
        void onLabelSelect(List<String> mSelectLabelList);
    }
}
