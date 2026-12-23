package com.airia.drone.ui.adapter;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.airia.drone.R;
import com.fczw.aipatrol.data.TowerPointData;
import com.fczw.aipatrol.util.ClickHelper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class TowerUploadAdapter extends RecyclerView.Adapter<TowerUploadAdapter.AlertPreviewViewHolder> {
    private List<TowerPointData> dataList = new ArrayList<>();

    private Context mContext;
    private boolean[] chooseArray;

    public TowerUploadAdapter(Context mContext) {
        this.mContext = mContext;
    }

    public void setDataList(List<TowerPointData> dataList) {
        this.dataList.addAll(dataList);
        if (!dataList.isEmpty()) {
            chooseArray = new boolean[dataList.size()];
        }
        notifyDataSetChanged();
    }

    public void setChooseArrayAll(boolean isChose) {
        if (chooseArray != null) {
            Arrays.fill(chooseArray, isChose);
        }
    }


    @NonNull
    @Override
    public AlertPreviewViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(mContext).inflate(R.layout.item_select_tower_upload, parent, false);
        return new AlertPreviewViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull AlertPreviewViewHolder holder, int position) {
        TowerPointData towerPointData = dataList.get(position);
        holder.tv_name.setText(towerPointData.getName());
        if (chooseArray != null) {
            holder.view_select.setSelected(chooseArray[position]);
        }
        holder.itemView.setOnClickListener(view -> {
            if (ClickHelper.isFastDoubleClick(200)) {
                return;
            }
            chooseArray[position] = !chooseArray[position];
            holder.view_select.setSelected(chooseArray[position]);
        });
    }

    @Override
    public int getItemCount() {
        return dataList == null ? 0 : dataList.size();
    }

    class AlertPreviewViewHolder extends RecyclerView.ViewHolder {
        TextView tv_name;
        View view_select;

        public AlertPreviewViewHolder(@NonNull View itemView) {
            super(itemView);
            view_select = itemView.findViewById(R.id.view_select);
            tv_name = itemView.findViewById(R.id.tv_name);
        }
    }

    public List<TowerPointData> getChosenTowerPointDataList() {
        if (chooseArray == null) {
            return null;
        }
        List<TowerPointData> towerPointDataList = new ArrayList<>();
        for (int i = 0; i < chooseArray.length; i++) {
            if (chooseArray[i]) {
                towerPointDataList.add(dataList.get(i));
            }
        }
        return towerPointDataList;
    }

}



