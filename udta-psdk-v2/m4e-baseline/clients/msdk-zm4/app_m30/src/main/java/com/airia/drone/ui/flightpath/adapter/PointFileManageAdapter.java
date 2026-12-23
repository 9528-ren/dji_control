package com.airia.drone.ui.flightpath.adapter;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.airia.drone.R;
import com.fczw.aipatrol.data.FilePointData;
import com.fczw.aipatrol.data.FilePointFolderData;

import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

public class PointFileManageAdapter extends RecyclerView.Adapter<PointFileManageAdapter.PointFileManageHolder> {
    private final String TAG = "Patrol@PointFile@PointFileManageAdapter";
    private List<FilePointFolderData> filePointFolderDataList = new ArrayList<>();
    private Context mContext;

    private boolean chooseMode = false;

    private boolean[] chooseArray;
    private PointFileManageAdapterCallback pointFileManageAdapterCallback;

    public PointFileManageAdapter(List<FilePointFolderData> dataList, Context mContext, PointFileManageAdapterCallback adapterCallback) {
        if (dataList != null) {
            this.filePointFolderDataList.addAll(dataList);
        }
        this.mContext = mContext;
        if (filePointFolderDataList != null) {
            chooseArray = new boolean[filePointFolderDataList.size()];
        }
        pointFileManageAdapterCallback = adapterCallback;
    }


    @NonNull
    @NotNull
    @Override
    public PointFileManageHolder onCreateViewHolder(@NonNull @NotNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(mContext).inflate(R.layout.item_point_file_manage, parent, false);
        return new PointFileManageHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull @NotNull PointFileManageHolder holder, int position) {
        holder.tv_point_file_name.setText(filePointFolderDataList.get(holder.getAdapterPosition()).getLineName());
        if (chooseMode) {
            holder.cb_file_choose.setVisibility(View.VISIBLE);
            holder.cb_file_choose.setChecked(chooseArray[holder.getAdapterPosition()]);
            holder.rl_item_point_file_manage.setSelected(chooseArray[holder.getAdapterPosition()]);
            holder.cb_file_choose.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                @Override
                public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                    chooseArray[holder.getAdapterPosition()] = isChecked;
                    holder.rl_item_point_file_manage.setSelected(isChecked);
                }
            });
        } else {
            holder.cb_file_choose.setVisibility(View.GONE);
            holder.rl_item_point_file_manage.setSelected(false);
        }
        holder.iv_point_file_to_detail.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (pointFileManageAdapterCallback != null) {
                    pointFileManageAdapterCallback.onDetail(filePointFolderDataList, holder.getAdapterPosition());
                }
            }
        });

        holder.rl_item_point_file_manage.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                chooseMode = !chooseMode;
                if (pointFileManageAdapterCallback != null) {
                    pointFileManageAdapterCallback.modeChange(chooseMode);
                }
                chooseArray[holder.getAdapterPosition()] = chooseMode;
                notifyDataSetChanged();
                return false;
            }
        });
        holder.rl_item_point_file_manage.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (chooseMode) {
                    chooseArray[holder.getAdapterPosition()] = !chooseArray[holder.getAdapterPosition()];
                } else {
                    if (pointFileManageAdapterCallback != null) {
                        pointFileManageAdapterCallback.showMap(filePointFolderDataList, holder.getAdapterPosition());
                    }
                }
                holder.cb_file_choose.setChecked(chooseArray[holder.getAdapterPosition()]);
            }
        });
    }

    public List<FilePointData> getChosenFilePointDataList() {
        if (chooseArray == null) {
            return null;
        }
        List<FilePointData> FilePointDataList = new ArrayList<>();
        for (int i = 0; i < chooseArray.length; i++) {
            if (chooseArray[i]) {
                FilePointDataList.addAll(filePointFolderDataList.get(i).dataList);
            }
        }
        return FilePointDataList;
    }

    @Override
    public int getItemCount() {
        return filePointFolderDataList == null ? 0 : filePointFolderDataList.size();
    }

    public void onDestroy() {
        if (filePointFolderDataList != null) {
            filePointFolderDataList.clear();
        }
        pointFileManageAdapterCallback = null;
        mContext = null;
    }

    public void updateDatas(List<FilePointFolderData> totalPointFileData) {
        filePointFolderDataList.clear();
        if (totalPointFileData != null) {
            this.filePointFolderDataList.addAll(totalPointFileData);
        }
        if (filePointFolderDataList != null) {
            chooseArray = new boolean[filePointFolderDataList.size()];
        } else {
            chooseArray = null;
        }
        notifyDataSetChanged();
    }

    static class PointFileManageHolder extends RecyclerView.ViewHolder {
        TextView tv_point_file_name;
        ImageView iv_point_file_to_detail;
        LinearLayout rl_item_point_file_manage;
        CheckBox cb_file_choose;

        public PointFileManageHolder(@NonNull View itemView) {
            super(itemView);
            tv_point_file_name = itemView.findViewById(R.id.tv_point_file_name);
            iv_point_file_to_detail = itemView.findViewById(R.id.iv_point_file_to_detail);
            rl_item_point_file_manage = itemView.findViewById(R.id.rl_item_point_file_manage);
            cb_file_choose = itemView.findViewById(R.id.cb_file_choose);
        }
    }

    public interface PointFileManageAdapterCallback {
        void onDetail(List<FilePointFolderData> filePointFolderDataList, int position);

        void showMap(List<FilePointFolderData> filePointFolderDataList, int position);

        void modeChange(boolean b);

    }
}
