package com.airia.drone.ui.flightpath.adapter;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.RelativeLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.airia.drone.R;

import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

@SuppressLint("NotifyDataSetChanged")
public class PointFileGroupAdapter extends RecyclerView.Adapter<PointFileGroupAdapter.PointFileGroupViewHolder> {

    private List<String> groupList = new ArrayList<>();

    private String first = null;
    private Context mContext;

    private boolean chooseMode = false;

    private boolean[] chooseArray;
    private PointFileGroupAdapterCallback pointFileGroupAdapterCallback;

    public PointFileGroupAdapter(List<String> dataList, Context mContext, PointFileGroupAdapterCallback adapterCallback) {
        this.groupList.add(first);
        if (dataList != null) {
            this.groupList.addAll(dataList);
        }
        this.mContext = mContext;
        if (groupList != null) {
            chooseArray = new boolean[groupList.size()];
        }
        pointFileGroupAdapterCallback = adapterCallback;
    }


    @NonNull
    @NotNull
    @Override
    public PointFileGroupViewHolder onCreateViewHolder(@NonNull @NotNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(mContext).inflate(R.layout.item_point_file_group, parent, false);
        return new PointFileGroupViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull @NotNull PointFileGroupViewHolder holder, int position) {
        if (groupList.get(holder.getAdapterPosition()) == null) {
            holder.iv_load_point_file.setVisibility(View.VISIBLE);
            holder.iv_point_file_folder.setVisibility(View.GONE);
            holder.tv_point_file_load.setText("文件导入");
            holder.iv_load_point_file.setOnClickListener(v -> {
                if (pointFileGroupAdapterCallback != null) {
                    pointFileGroupAdapterCallback.onAdd();
                }
            });
            holder.cb_file_choose.setVisibility(View.GONE);
            holder.rl_item_point_file_group_bg.setSelected(false);
        } else {
            holder.iv_load_point_file.setVisibility(View.INVISIBLE);
            holder.iv_point_file_folder.setVisibility(View.VISIBLE);
            holder.tv_point_file_load.setText(groupList.get(holder.getAdapterPosition()));
            if (chooseMode) {
                holder.cb_file_choose.setVisibility(View.VISIBLE);
                holder.cb_file_choose.setChecked(chooseArray[holder.getAdapterPosition()]);
                holder.rl_item_point_file_group_bg.setSelected(chooseArray[holder.getAdapterPosition()]);
                holder.cb_file_choose.setOnCheckedChangeListener((buttonView, isChecked) -> {
                    chooseArray[holder.getAdapterPosition()] = isChecked;
                    holder.rl_item_point_file_group_bg.setSelected(isChecked);
                });
            } else {
                holder.cb_file_choose.setVisibility(View.GONE);
                holder.rl_item_point_file_group_bg.setSelected(false);
            }

            holder.rl_item_point_file_group_bg.setOnLongClickListener(v -> {
                chooseMode = !chooseMode;
                if (pointFileGroupAdapterCallback != null) {
                    pointFileGroupAdapterCallback.modeChange(chooseMode);
                }
                chooseArray[holder.getAdapterPosition()] = chooseMode;
                notifyDataSetChanged();
                return false;
            });
            holder.rl_item_point_file_group_bg.setOnClickListener(v -> {
                if (chooseMode) {
                    chooseArray[holder.getAdapterPosition()] = !chooseArray[holder.getAdapterPosition()];
                } else {
                    if (pointFileGroupAdapterCallback != null) {
                        pointFileGroupAdapterCallback.onClick(groupList.get(holder.getAdapterPosition()));
                    }
                }
                holder.cb_file_choose.setChecked(chooseArray[holder.getAdapterPosition()]);

            });
        }
    }

    public List<String> getChosenGroupDatas() {
        if (chooseArray == null) {
            return null;
        }
        List<String> groupDataList = new ArrayList<>();
        for (int i = 0; i < chooseArray.length; i++) {
            if (chooseArray[i]) {
                groupDataList.add(groupList.get(i));
            }
        }
        return groupDataList;
    }

    @Override
    public int getItemCount() {
        return groupList == null ? 0 : groupList.size();
    }

    public void onDestroy() {
        if (groupList != null) {
            groupList.clear();
        }
        pointFileGroupAdapterCallback = null;
        mContext = null;
    }

    public void updateDatas(List<String> totalGroupData) {
        groupList.clear();
        groupList.add(first);
        if (totalGroupData != null) {
            this.groupList.addAll(totalGroupData);
        }
        if (groupList != null) {
            chooseArray = new boolean[groupList.size()];
        } else {
            chooseArray = null;
        }
        notifyDataSetChanged();
    }

    static class PointFileGroupViewHolder extends RecyclerView.ViewHolder {
        CheckBox cb_file_choose;
        TextView tv_point_file_load;
        ImageView iv_load_point_file;
        ImageView iv_point_file_folder;
        RelativeLayout rl_item_point_file_group_bg;

        public PointFileGroupViewHolder(@NonNull View itemView) {
            super(itemView);
            rl_item_point_file_group_bg = itemView.findViewById(R.id.rl_item_point_file_group_bg);
            cb_file_choose = itemView.findViewById(R.id.cb_file_choose);
            tv_point_file_load = itemView.findViewById(R.id.tv_point_file_load);
            iv_load_point_file = itemView.findViewById(R.id.iv_load_point_file);
            iv_point_file_folder = itemView.findViewById(R.id.iv_point_file_folder);
        }
    }

    public interface PointFileGroupAdapterCallback {
        void onAdd();

        void onClick(String name);

        void modeChange(boolean b);

    }
}
