package com.airia.drone.ui.adapter;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.airia.drone.R;
import com.airia.drone.ui.jingxihua.view.ProgressButton;
import com.fczw.aipatrol.data.TaskInfo;
import com.fczw.aipatrol.data.status.TaskMode;
import com.fczw.aipatrol.util.ClickHelper;

import java.text.SimpleDateFormat;
import java.util.List;

public class TaskInfoListAdapter extends RecyclerView.Adapter<TaskInfoListAdapter.TaskInfoListViewHolder> {


    private Context mContext;
    private List<TaskInfo> data;
    private TaskInfoListListener taskInfoListListener;

    public TaskInfoListAdapter(Context mContext, List<TaskInfo> data, TaskInfoListListener listListener) {
        this.mContext = mContext;
        this.data = data;
        taskInfoListListener = listListener;
    }

    public List<TaskInfo> getData() {
        return data;
    }


    @NonNull
    @Override
    public TaskInfoListViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(mContext).inflate(R.layout.item_task_list, parent, false);
        return new TaskInfoListViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull TaskInfoListViewHolder holder, int position) {
        int taskMode = data.get(holder.getAdapterPosition()).getTask_mode();
        holder.tv_task_name.setText(data.get(holder.getAdapterPosition()).getTask_name());
        holder.tv_task_name.setOnClickListener(v -> {
            if (taskInfoListListener != null && TaskMode.isWayPointTask(taskMode) && data.get(holder.getAdapterPosition()).isFileDownload()) {
                if (holder.ly_task_title.isSelected()) {
                    holder.ly_task_title.setSelected(false);
                    taskInfoListListener.onMapShow(holder.getAdapterPosition(), false);
                } else {
                    holder.ly_task_title.setSelected(true);
                    taskInfoListListener.onMapShow(holder.getAdapterPosition(), true);
                }
            }
        });
        holder.tv_task_title.setOnClickListener(v -> {
            if (ClickHelper.isFastClick(v.getId())) {
                return;
            }
            if (taskInfoListListener != null) {
                taskInfoListListener.onDetailClicked(holder.getAdapterPosition());
            }
        });
        holder.iv_task_info_detail.setOnClickListener(v -> {
            if (ClickHelper.isFastClick(v.getId())) {
                return;
            }
            if (taskInfoListListener != null) {
                taskInfoListListener.onDetailClicked(holder.getAdapterPosition());
            }
        });
        holder.tv_task_name.setOnClickListener(v -> {
            if (ClickHelper.isFastClick(v.getId())) {
                return;
            }
            if (taskInfoListListener != null) {
                taskInfoListListener.onDetailClicked(holder.getAdapterPosition());
            }
        });
        try {
            @SuppressLint("SimpleDateFormat") SimpleDateFormat sdf1 = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
            @SuppressLint("SimpleDateFormat") SimpleDateFormat sdf2 = new SimpleDateFormat("yy/MM/dd HH:mm");
            holder.tv_task_create_time.setText(sdf2.format(sdf1.parse(data.get(holder.getAdapterPosition()).getTaskCreateTimeFormat())));
        } catch (Exception e) {
            e.printStackTrace();
        }
        holder.tv_task_line.setText(data.get(holder.getAdapterPosition()).getPatrolLineNameDescription());
        holder.tv_task_tower.setText(data.get(holder.getAdapterPosition()).getPatrolTowerNamesDescription());
        holder.tv_task_type.setText(data.get(holder.getAdapterPosition()).getPatrolType());
        boolean isFinished = data.get(holder.getAdapterPosition()).isFinished()
                || data.get(holder.getAdapterPosition()).getPatrolLineNameDescription().isEmpty()
                || data.get(holder.getAdapterPosition()).getPatrolLineName() == null
                || data.get(holder.getAdapterPosition()).getPatrolLineName().isEmpty();
        boolean isFileDownload = data.get(holder.getAdapterPosition()).isFileDownload();
        boolean isTowerLoad = data.get(holder.getAdapterPosition()).isTowerLoad();
        holder.iv_task_info_complete.setBackground(isFinished ?
                mContext.getResources().getDrawable(R.mipmap.ic_complete) :
                mContext.getResources().getDrawable(R.mipmap.ic_uncomplete));
        holder.iv_task_info_complete.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (taskInfoListListener != null) {
                    taskInfoListListener.onTaskFinish(holder.getAdapterPosition());
                }
            }
        });
        if (data.get(holder.getAdapterPosition()).getSource() == 2) {
            holder.iv_task_online.setVisibility(View.GONE);
        } else {
            holder.iv_task_online.setVisibility(View.VISIBLE);
        }
        holder.btn_task_start.setOnClickListener(v -> {
            if (taskInfoListListener != null) {
                taskInfoListListener.onStartTask(holder.getAdapterPosition());
            }
        });
        holder.btn_task_bound.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (taskInfoListListener != null) {
                    taskInfoListListener.onBindTask(holder.getAdapterPosition());
                }
            }
        });
        holder.btn_task_choose_tower.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (taskInfoListListener != null) {
                    if (!isFileDownload) {
                        taskInfoListListener.onTowerDownload(holder.getAdapterPosition(), holder.btn_task_choose_tower);
                    } else {
                        taskInfoListListener.onTowerChoose(holder.getAdapterPosition());
                    }
                }
            }
        });
        if (isFinished) {
            holder.btn_task_start.setEnabled(false);
            holder.btn_task_start.setTextColor(mContext.getResources().getColor(R.color.color_c7c7c7));
            holder.btn_task_bound.setEnabled(false);
            holder.btn_task_bound.setTextColor(mContext.getResources().getColor(R.color.color_c7c7c7));
            holder.btn_task_choose_tower.setEnabled(false);
        } else {
            holder.btn_task_start.setEnabled(true);
            holder.btn_task_start.setTextColor(mContext.getResources().getColor(R.color.colorAccent));
            holder.btn_task_choose_tower.setEnabled(data.get(holder.getAdapterPosition()).isBound());
            if (isFileDownload) {
                holder.btn_task_choose_tower.setText("关联航线");
            } else {
                holder.btn_task_choose_tower.setText("下载航线");
            }
            holder.btn_task_bound.setEnabled(true);
            holder.btn_task_bound.setText(data.get(holder.getAdapterPosition()).isBound() ? "解绑任务" : "绑定任务");
            holder.btn_task_bound.setTextColor(
                    data.get(holder.getAdapterPosition()).isBound() ?
                            mContext.getResources().getColor(R.color.red_light) :
                            mContext.getResources().getColor(R.color.grey_7A7F8B));
            holder.btn_task_choose_tower.setTextColor(
                    data.get(holder.getAdapterPosition()).isBound() ?
                            mContext.getResources().getColor(R.color.colorAccent) :
                            mContext.getResources().getColor(R.color.color_c7c7c7));
        }
        holder.btn_task_start.setText("去执行");
        if (TaskMode.isWayPointTask(taskMode)) {
            if (isTowerLoad || isFinished) {
                holder.ly_button.setVisibility(View.GONE);
                holder.btn_task_start.setVisibility(View.VISIBLE);
                if (data.get(holder.getAdapterPosition()).getTaskStatus() == 1) {
                    holder.btn_task_start.setText("继续执行");
                }
            } else {
                holder.ly_button.setVisibility(View.VISIBLE);
                holder.btn_task_start.setVisibility(View.GONE);
            }
        } else {
            holder.ly_button.setVisibility(View.GONE);
            holder.btn_task_start.setVisibility(View.VISIBLE);
            if (data.get(holder.getAdapterPosition()).getTaskStatus() == 1) {
                holder.btn_task_start.setText("继续执行");
            }
        }

    }

    @Override
    public int getItemCount() {
        return data == null ? 0 : data.size();
    }

    static class TaskInfoListViewHolder extends RecyclerView.ViewHolder {
        RelativeLayout ly_task_title;
        TextView tv_task_title;
        TextView tv_task_name;
        TextView tv_task_create_time;
        TextView tv_task_type;
        TextView tv_task_line;
        Button btn_task_bound;
        ProgressButton btn_task_choose_tower;
        ImageView iv_task_info_detail;
        ImageView iv_task_info_complete;
        ImageView iv_task_online;
        Button btn_task_start;
        LinearLayout ly_button;
        TextView tv_task_tower;

        public TaskInfoListViewHolder(@NonNull View itemView) {
            super(itemView);
            btn_task_choose_tower = itemView.findViewById(R.id.btn_task_choose_tower);
            btn_task_bound = itemView.findViewById(R.id.btn_task_bound);
            tv_task_line = itemView.findViewById(R.id.tv_task_line);
            tv_task_type = itemView.findViewById(R.id.tv_task_type);
            tv_task_create_time = itemView.findViewById(R.id.tv_task_create_time);
            tv_task_name = itemView.findViewById(R.id.tv_task_name);
            iv_task_info_detail = itemView.findViewById(R.id.iv_task_info_detail);
            iv_task_info_complete = itemView.findViewById(R.id.iv_task_info_complete);
            iv_task_online = itemView.findViewById(R.id.iv_task_online);
            btn_task_start = itemView.findViewById(R.id.btn_task_start);
            ly_button = itemView.findViewById(R.id.ly_button);
            tv_task_title = itemView.findViewById(R.id.tv_task_title);
            ly_task_title = itemView.findViewById(R.id.ly_task_title);
            tv_task_tower = itemView.findViewById(R.id.tv_task_tower);
        }
    }

    public interface TaskInfoListListener {
        void onDetailClicked(int position);

        void onStartTask(int position);

        void onBindTask(int position);

        void onTowerDownload(int position, ProgressButton progressButton);

        void onTowerChoose(int position);

        void onTaskFinish(int position);

        void onMapShow(int position, boolean isShow);

    }
}
