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
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.recyclerview.widget.RecyclerView;

import com.airia.drone.R;
import com.fczw.aipatrol.data.FilePointData;
import com.tencent.mars.xlog.Log;

import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

public class PointFileDetailAdapter extends RecyclerView.Adapter<PointFileDetailAdapter.PointFileDetailHolder> {
    private List<FilePointData> filePointDataList = new ArrayList<>();
    private final String TAG = "Patrol@PointFile@PointFileDetailAdapter";
    private Context mContext;

    private boolean chooseMode = false;

    private boolean[] chooseArray, expandArray;
    private PointFileDetailAdapterCallback pointFileDetailAdapterCallback;

    public PointFileDetailAdapter(List<FilePointData> dataList, Context mContext, PointFileDetailAdapterCallback adapterCallback) {
        if (dataList != null) {
            this.filePointDataList.addAll(dataList);
        }
        this.mContext = mContext;
        if (filePointDataList != null) {
            chooseArray = new boolean[filePointDataList.size()];
            expandArray = new boolean[filePointDataList.size()];
        }
        pointFileDetailAdapterCallback = adapterCallback;
    }


    @NonNull
    @NotNull
    @Override
    public PointFileDetailHolder onCreateViewHolder(@NonNull @NotNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(mContext).inflate(R.layout.item_point_file_detail, parent, false);
        return new PointFileDetailHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull @NotNull PointFileDetailHolder holder, int position) {
        if (expandArray[holder.getAdapterPosition()]) {
            holder.iv_point_file_expand.setImageResource(R.mipmap.ic_point_file_detail_shrink);
            holder.ly_point_detail.setVisibility(View.VISIBLE);
        } else {
            holder.iv_point_file_expand.setImageResource(R.mipmap.ic_point_file_detail_expand);
            holder.ly_point_detail.setVisibility(View.GONE);
        }
        holder.tv_point_file_name.setText(filePointDataList.get(holder.getAdapterPosition()).getNamesDescription());
        holder.tv_tower_name.setText(filePointDataList.get(holder.getAdapterPosition()).getTowerNamesDescription());
        holder.tv_point_count.setText(Integer.toString(filePointDataList.get(holder.getAdapterPosition()).getPointCount()));
        holder.tv_shoot_point_count.setText(Integer.toString(filePointDataList.get(holder.getAdapterPosition()).getPhotoCount()));
        if (chooseMode) {
            holder.cb_file_choose.setVisibility(View.VISIBLE);
            holder.cb_file_choose.setChecked(chooseArray[holder.getAdapterPosition()]);
            holder.rl_item_point_file_detail.setSelected(chooseArray[holder.getAdapterPosition()]);
            holder.cb_file_choose.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                @Override
                public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                    chooseArray[holder.getAdapterPosition()] = isChecked;
                    holder.rl_item_point_file_detail.setSelected(isChecked);
                }
            });
        } else {
            holder.cb_file_choose.setVisibility(View.GONE);
            holder.rl_item_point_file_detail.setSelected(false);
        }
        holder.iv_point_file_expand.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Log.i(TAG, "iv_point_file_expand onClick");
                expandArray[holder.getAdapterPosition()] = holder.ly_point_detail.getVisibility() == View.GONE;
                notifyDataSetChanged();
            }
        });
        holder.rl_item_point_file_detail.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                chooseMode = !chooseMode;
                if (pointFileDetailAdapterCallback != null) {
                    pointFileDetailAdapterCallback.modeChange(chooseMode);
                }
                chooseArray[holder.getAdapterPosition()] = chooseMode;
                notifyDataSetChanged();
                return false;
            }
        });
        holder.rl_item_point_file_detail.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (chooseMode) {
                    chooseArray[holder.getAdapterPosition()] = !chooseArray[holder.getAdapterPosition()];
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
                FilePointDataList.add(filePointDataList.get(i));
            }
        }
        return FilePointDataList;
    }

    @Override
    public int getItemCount() {
        return filePointDataList == null ? 0 : filePointDataList.size();
    }

    public void onDestroy() {
        if (filePointDataList != null) {
            filePointDataList.clear();
        }
        pointFileDetailAdapterCallback = null;
        mContext = null;
    }

    public void updateDatas(List<FilePointData> totalPointFileData) {
        filePointDataList.clear();
        if (totalPointFileData != null) {
            this.filePointDataList.addAll(totalPointFileData);
        }
        if (filePointDataList != null) {
            chooseArray = new boolean[filePointDataList.size()];
        } else {
            chooseArray = null;
        }
        notifyDataSetChanged();
    }

    class PointFileDetailHolder extends RecyclerView.ViewHolder {
        TextView tv_point_file_name;
        TextView tv_tower_name;
        TextView tv_point_count;
        ImageView iv_point_file_expand;
        LinearLayout ly_point_detail;
        TextView tv_shoot_point_count;
        LinearLayout rl_item_point_file_detail;
        CheckBox cb_file_choose;

        public PointFileDetailHolder(@NonNull View itemView) {
            super(itemView);
            tv_point_file_name = itemView.findViewById(R.id.tv_point_file_name);
            tv_tower_name = itemView.findViewById(R.id.tv_tower_name);
            tv_point_count = itemView.findViewById(R.id.tv_point_count);
            iv_point_file_expand = itemView.findViewById(R.id.iv_point_file_expand);
            ly_point_detail = itemView.findViewById(R.id.ly_point_detail);
            tv_shoot_point_count = itemView.findViewById(R.id.tv_shoot_point_count);
            rl_item_point_file_detail = itemView.findViewById(R.id.rl_item_point_file_detail);
            cb_file_choose = itemView.findViewById(R.id.cb_file_choose);
        }
    }

    public interface PointFileDetailAdapterCallback {
        void onAdd();

        void modeChange(boolean b);

    }
}
