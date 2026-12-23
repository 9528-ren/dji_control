package com.airia.drone.ui.adapter;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.airia.drone.R;
import com.fczw.aipatrol.data.TowerProgressData;

import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class TowerChoseAdapter extends RecyclerView.Adapter<TowerChoseAdapter.TowerChoseViewHolder> {


    private List<TowerProgressData> dataList;

    private Context mContext;

    private boolean[] chooseArray;

    public TowerChoseAdapter(List<TowerProgressData> dataList, Context mContext) {
        this.dataList = dataList;
        this.mContext = mContext;
        if (dataList != null && !dataList.isEmpty()) {
            chooseArray = new boolean[dataList.size()];
        }
    }

    public void setChooseArrayAll(boolean isChose) {
        if (chooseArray != null) {
            Arrays.fill(chooseArray, isChose);
        }
    }

    @NonNull
    @NotNull
    @Override
    public TowerChoseViewHolder onCreateViewHolder(@NonNull @NotNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(mContext).inflate(R.layout.list_item_tower_choose, parent, false);
        return new TowerChoseViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull @NotNull TowerChoseViewHolder holder, int position) {
        holder.checkBoxForTower.setOnClickListener(null);
        holder.checkBoxForTower.setText(dataList.get(position).name);
        if (dataList.get(position).finished) {
            holder.checkBoxForTower.setChecked(false);
            holder.checkBoxForTower.setEnabled(false);
        } else {
            holder.checkBoxForTower.setEnabled(true);
            if (chooseArray != null) {
                holder.checkBoxForTower.setChecked(chooseArray[position]);
            }
            holder.checkBoxForTower.setOnClickListener(view -> {
                chooseArray[position] = !chooseArray[position];
                holder.checkBoxForTower.setChecked(chooseArray[position]);
            });
//            holder.checkBoxForTower.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
//                @Override
//                public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
//                    chooseArray[position] = isChecked;
//                }
//            });
        }
    }

    public List<TowerProgressData> getChosenTowerDatas() {
        if (chooseArray == null) {
            return null;
        }
        List<TowerProgressData> towerProgressDataList = new ArrayList<>();
        for (int i = 0; i < chooseArray.length; i++) {
            if (chooseArray[i]) {
                towerProgressDataList.add(dataList.get(i));
            }
        }
        return towerProgressDataList;
    }

    @Override
    public int getItemCount() {
        return dataList == null ? 0 : dataList.size();
    }

    static class TowerChoseViewHolder extends RecyclerView.ViewHolder {
        CheckBox checkBoxForTower;

        public TowerChoseViewHolder(@NonNull View itemView) {
            super(itemView);
            checkBoxForTower = itemView.findViewById(R.id.cb_tower_item_choose);
        }
    }

}
