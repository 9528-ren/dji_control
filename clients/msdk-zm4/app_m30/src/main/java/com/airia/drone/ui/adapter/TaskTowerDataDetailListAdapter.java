package com.airia.drone.ui.adapter;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.airia.drone.R;
import com.fczw.aipatrol.data.TowerProgressData;

import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

public class TaskTowerDataDetailListAdapter extends RecyclerView.Adapter<TaskTowerDataDetailListAdapter.TowerDataViewHolder> {

    private List<TowerProgressData> dataList = new ArrayList<>();

    private Context mContext;

    private boolean chooseMode = false;

    private boolean[] chooseArray;

    public TaskTowerDataDetailListAdapter(List<TowerProgressData> datas, Context mContext) {
        this.dataList.clear();
        this.dataList.add(new TowerProgressData("杆塔编号", -1, -1, false));
        if (datas != null) {
            this.dataList.addAll(datas);
        }
        this.mContext = mContext;
    }


    @NonNull
    @NotNull
    @Override
    public TowerDataViewHolder onCreateViewHolder(@NonNull @NotNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(mContext)
                .inflate(R.layout.item_task_data_detail, parent, false);
        TowerDataViewHolder towerDataViewHolder = new TowerDataViewHolder(view);
        return towerDataViewHolder;
    }


    @Override
    public void onBindViewHolder(@NonNull @NotNull TowerDataViewHolder holder, int position) {
        if (dataList.get(position).name.equals("杆塔编号")) {
            holder.tv_task_data_detail_tower_NO.setText("杆塔编号");
            holder.tv_task_data_detail_tower_complete.setCompoundDrawables(null, null, null, null);
            holder.tv_task_data_detail_tower_complete.setText("完成情况");
            holder.tv_task_data_detail_tower_photo_count.setText("照片数量");
            holder.tv_task_data_detail_tower_shoot_point_count.setText("拍照点数量");
        } else {
            holder.tv_task_data_detail_tower_NO.setText(dataList.get(position).name);
            holder.tv_task_data_detail_tower_shoot_point_count.setText(dataList.get(position).expectCount + "");
            holder.tv_task_data_detail_tower_photo_count.setText(dataList.get(position).actualCount + "");
            Drawable drawable = mContext.getResources().getDrawable(R.drawable.selector_tower_complete);
            drawable.setBounds(0, 0, drawable.getMinimumWidth(), drawable.getMinimumHeight());
            holder.tv_task_data_detail_tower_complete.setCompoundDrawables(drawable, null, null, null);
            holder.tv_task_data_detail_tower_complete.setText("    ");
            holder.tv_task_data_detail_tower_complete.setSelected(dataList.get(position).actualCount >= dataList.get(position).expectCount ? true : dataList.get(position).finished);
        }


    }


    @Override
    public int getItemCount() {
        return dataList == null ? 0 : dataList.size();
    }

    public void onDestroy() {
        if (dataList != null) {
            dataList.clear();
        }
        mContext = null;
    }

    public void updateData(List<TowerProgressData> datas) {
        this.dataList.clear();
        this.dataList.add(new TowerProgressData("杆塔编号", -1, -1, false));
        if (datas != null) {
            this.dataList.addAll(datas);
        }
        notifyDataSetChanged();
    }


    class TowerDataViewHolder extends RecyclerView.ViewHolder {

        TextView tv_task_data_detail_tower_NO,
                tv_task_data_detail_tower_shoot_point_count,
                tv_task_data_detail_tower_photo_count,
                tv_task_data_detail_tower_complete;


        public TowerDataViewHolder(@NonNull View itemView) {
            super(itemView);
            tv_task_data_detail_tower_NO =
                    itemView.findViewById(R.id.tv_task_data_detail_tower_NO);
            tv_task_data_detail_tower_shoot_point_count =
                    itemView.findViewById(R.id.tv_task_data_detail_tower_shoot_point_count);
            tv_task_data_detail_tower_photo_count =
                    itemView.findViewById(R.id.tv_task_data_detail_tower_photo_count);
            tv_task_data_detail_tower_complete =
                    itemView.findViewById(R.id.tv_task_data_detail_tower_complete);
        }
    }

}
