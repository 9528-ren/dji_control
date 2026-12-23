package com.airia.drone.ui.adapter;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.airia.drone.R;
import com.fczw.aipatrol.data.TowerPhotoListData;

import java.util.ArrayList;
import java.util.List;

/**
 * @ClassName TaskPhotoDetailTitleAdapter
 * @Description 飞行照片包含标题栏的适配器
 * @Author marydeng
 * @Date 2023/6/25 15:50
 * @Version 1.0
 */
public class TaskPhotoDetailTitleAdapter extends RecyclerView.Adapter<TaskPhotoDetailTitleAdapter.PhotoListViewHolder> {

    private static final String TAG = "Patrol@TaskPhoto@DetailTitleAdapter";
    private List<TowerPhotoListData> dataList;
    private Context mContext;
    private TaskPhotoDetailGridAdapter.PhotoDetailClickListener mPhotoDetailClickListener;

    public void setPhotoDetailClickListener(TaskPhotoDetailGridAdapter.PhotoDetailClickListener listener) {
        this.mPhotoDetailClickListener = listener;
    }

    public void updateData(List<TowerPhotoListData> list) {
        if (dataList == null) {
            dataList = new ArrayList<>();
            if (list != null) {
                dataList.addAll(list);
            }
        } else {
            dataList.clear();
            dataList.addAll(list);
        }
        notifyDataSetChanged();
    }

    public List<TowerPhotoListData> getDataList() {
        if (dataList == null) {
            return new ArrayList<>();
        }
        return dataList;
    }


    public TaskPhotoDetailTitleAdapter(Context mContext) {
        this.mContext = mContext;
    }


    @Override
    public PhotoListViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(mContext).inflate(R.layout.adapter_task_photo_detail_title_list, parent, false);
        PhotoListViewHolder photoListViewHolder = new PhotoListViewHolder(view);

        return photoListViewHolder;
    }

    @Override
    public void onBindViewHolder(@NonNull PhotoListViewHolder holder, @SuppressLint("RecyclerView") int position) {

        holder.tv_photo_task_name.setText(dataList.get(position).getLineName() + dataList.get(position).getTowerName());

        TaskPhotoDetailGridAdapter photoGridAdapter = new TaskPhotoDetailGridAdapter(mContext, dataList.get(position).getPhotoList());
        photoGridAdapter.setPhotoDetailClickListener(mPhotoDetailClickListener);

        holder.rcv_photo_grid.setLayoutManager(new GridLayoutManager(mContext, 6, GridLayoutManager.VERTICAL, false));
        holder.rcv_photo_grid.setAdapter(photoGridAdapter);
        holder.tv_photo_time.setText(dataList.get(position).getPhotoTime());

    }


    @Override
    public int getItemCount() {
        return dataList == null ? 0 : dataList.size();
    }

    class PhotoListViewHolder extends RecyclerView.ViewHolder {
        TextView tv_photo_task_name;
        RecyclerView rcv_photo_grid;
        TextView tv_photo_time;

        public PhotoListViewHolder(@NonNull View itemView) {
            super(itemView);
            tv_photo_task_name = (TextView) itemView.findViewById(R.id.tv_photo_task_name);
            rcv_photo_grid = (RecyclerView) itemView.findViewById(R.id.rcv_photo_grid);
            rcv_photo_grid.addItemDecoration(new GridSpacingItemDecoration(12, 48));
            tv_photo_time = itemView.findViewById(R.id.tv_photo_time);
        }
    }
}
