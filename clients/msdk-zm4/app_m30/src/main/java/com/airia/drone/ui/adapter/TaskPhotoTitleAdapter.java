package com.airia.drone.ui.adapter;

import android.annotation.SuppressLint;
import android.content.Context;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.airia.drone.R;
import com.fczw.aipatrol.data.ImageFolderData;
import com.fczw.aipatrol.data.PhotoFolderTaskInfo;
import com.tencent.mars.xlog.Log;

import java.util.ArrayList;
import java.util.List;

/**
 * @ClassName TaskPhotoTitleAdapter
 * @Description 飞行照片包含标题栏的适配器
 * @Author marydeng
 * @Date 2023/6/25 15:50
 * @Version 1.0
 */
public class TaskPhotoTitleAdapter extends RecyclerView.Adapter<TaskPhotoTitleAdapter.PhotoListViewHolder> {

    private static final String TAG = "Patrol@TaskPhoto@TitleAdapter";
    private List<ImageFolderData> folders;

    private Context mContext;

    public List<ImageFolderData> getSelectedImageFolderDataList() {
        if (folders == null || folders.isEmpty()) {
            return new ArrayList<>();
        }
        List<ImageFolderData> folderDataList = new ArrayList<>();
        for (ImageFolderData folder : folders) {
            if (!folder.isNoneSelect()) {
                folderDataList.add(folder);
            }
        }
        return folderDataList;
    }


    public boolean isNoneSelect() {
        if (folders == null || folders.isEmpty()) {
            return true;
        }
        for (ImageFolderData folder : folders) {
            if (!folder.isNoneSelect()) {
                return false;
            }
        }
        return true;
    }


    public void updateFolders(List<ImageFolderData> list) {
        if (folders == null) {
            folders = new ArrayList<>();
            if (list != null) {
                folders.addAll(list);
            }
        } else {
            folders.clear();
            folders.addAll(list);
        }
        notifyDataSetChanged();
    }

    public List<ImageFolderData> getFolders() {
        if (folders == null) {
            return new ArrayList<>();
        }
        return folders;
    }


    public TaskPhotoTitleAdapter(List<ImageFolderData> folders, Context mContext) {
        this.folders = folders;
        this.mContext = mContext;
    }

    int count = 1;

    @Override
    public PhotoListViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(mContext).inflate(R.layout.adapter_task_photo_title_list, parent, false);
        PhotoListViewHolder photoListViewHolder = new PhotoListViewHolder(view);
        Log.i("PhotoListAdapter", toString() + "onCreateViewHolder" + (count++));

        return photoListViewHolder;
    }

    @Override
    public void onBindViewHolder(@NonNull PhotoListViewHolder holder, @SuppressLint("RecyclerView") int position) {
        String photoInfo = folders.get(holder.getAdapterPosition()).folderName;
        //有任务名称显示 任务名称（时间戳）
        if (!TextUtils.isEmpty(folders.get(holder.getAdapterPosition()).getTaskName())) {
            holder.tv_photo_task_name.setText(folders.get(holder.getAdapterPosition()).getTaskName() + "（" + photoInfo + "）");
        } else {
            //没有任务名称，显示时间戳+线路名+杆塔名
            if (folders.get(holder.getAdapterPosition()).lineTowerName != null) {
                photoInfo = photoInfo + "，属于（" + folders.get(holder.getAdapterPosition()).lineTowerName + "）";
            }
            holder.tv_photo_task_name.setText(photoInfo);
        }

        if (folders.get(holder.getAdapterPosition()).getTaskStatus() == PhotoFolderTaskInfo.TaskStatus.UNDOWNLOAD) {
            holder.btn_photo_download.setVisibility(View.VISIBLE);
            holder.btn_photo_upload.setVisibility(View.GONE);
            holder.btn_photo_delete.setVisibility(View.GONE);
            //没有绑定任务的不上传平台
        } else if (folders.get(holder.getAdapterPosition()).getTaskStatus() == PhotoFolderTaskInfo.TaskStatus.DOWNLOADED && !TextUtils.isEmpty(folders.get(holder.getAdapterPosition()).getTaskName())) {
            holder.btn_photo_download.setVisibility(View.GONE);
            holder.btn_photo_upload.setVisibility(View.VISIBLE);
            holder.btn_photo_delete.setVisibility(View.GONE);
        } else {
            holder.btn_photo_download.setVisibility(View.GONE);
            holder.btn_photo_upload.setVisibility(View.GONE);
            holder.btn_photo_delete.setVisibility(View.VISIBLE);
        }


        holder.btn_photo_download.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (onItemListener != null) {
                    onItemListener.onClickDownload(position);
                }
            }
        });
        holder.btn_photo_upload.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (onItemListener != null) {
                    onItemListener.onClickUpload(position);
                }
            }
        });
        holder.btn_photo_delete.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (onItemListener != null) {
                    onItemListener.onClickDelete(position);
                }
            }
        });

        TaskPhotoGridAdapter photoGridAdapter = new TaskPhotoGridAdapter(mContext, folders.get(holder.getAdapterPosition()));

        holder.rcv_photo_grid.setLayoutManager(new GridLayoutManager(mContext, 6, GridLayoutManager.VERTICAL, false));
        holder.rcv_photo_grid.setAdapter(photoGridAdapter);
        photoGridAdapter.setItemCheckListener(new TaskPhotoGridAdapter.onItemListener() {
            @Override
            public void onItemSelect(int index, boolean isSelect) {
                folders.get(holder.getAdapterPosition()).select(index, isSelect);
                selectChange();
            }

            @Override
            public void onClickMore() {
                if (onItemListener != null) {
                    onItemListener.onClickMore(position);
                }
            }
        });

        holder.tv_photo_task_name.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (onItemListener != null) {
                    onItemListener.onClickMore(position);
                }
            }
        });

    }

    private void selectChange() {
        if (onItemListener != null) {
            onItemListener.selectChange(isNoneSelect());
        }
    }


    public interface onItemListener {
        void selectChange(boolean b);

        void onClickMore(int position);

        void onClickDownload(int position);

        void onClickUpload(int position);

        void onClickDelete(int position);
    }

    private onItemListener onItemListener;


    public onItemListener getOnItemSelectedListener() {
        return onItemListener;
    }

    public void setOnItemListener(onItemListener onItemListener) {
        this.onItemListener = onItemListener;
    }

    @Override
    public int getItemCount() {
        return folders == null ? 0 : folders.size();
    }

    class PhotoListViewHolder extends RecyclerView.ViewHolder {
        TextView tv_photo_task_name;
        TextView btn_photo_download;
        TextView btn_photo_upload;
        TextView btn_photo_delete;
        TextView btn_photo_status;
        RecyclerView rcv_photo_grid;

        public PhotoListViewHolder(@NonNull View itemView) {
            super(itemView);
            tv_photo_task_name = (TextView) itemView.findViewById(R.id.tv_photo_task_name);
            btn_photo_download = (TextView) itemView.findViewById(R.id.btn_download);
            btn_photo_upload = (TextView) itemView.findViewById(R.id.btn_upload);
            btn_photo_delete = (TextView) itemView.findViewById(R.id.btn_delete);
            btn_photo_status = (TextView) itemView.findViewById(R.id.btn_status);
            rcv_photo_grid = (RecyclerView) itemView.findViewById(R.id.rcv_photo_grid);
            rcv_photo_grid.addItemDecoration(new GridSpacingItemDecoration(12, 48));
        }
    }
}
