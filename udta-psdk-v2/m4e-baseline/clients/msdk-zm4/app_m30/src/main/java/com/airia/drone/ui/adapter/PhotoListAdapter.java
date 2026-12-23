package com.airia.drone.ui.adapter;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.airia.drone.R;
import com.fczw.aipatrol.data.ImageFolderData;
import com.tencent.mars.xlog.Log;

import java.util.ArrayList;
import java.util.List;

public class PhotoListAdapter extends RecyclerView.Adapter<PhotoListAdapter.PhotoListViewHolder> {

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
        if (folders == null || list == null) {
            folders = list;
        } else {
            folders.clear();
            folders.addAll(list);
        }
        notifyDataSetChanged();
    }

    public PhotoListAdapter(List<ImageFolderData> folders, Context mContext) {
        this.folders = folders;
        this.mContext = mContext;
    }

    int count = 1;

    @Override
    public PhotoListViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(mContext).inflate(R.layout.adapter_photo_title_list, parent, false);
        PhotoListViewHolder photoListViewHolder = new PhotoListViewHolder(view);
        Log.i("PhotoListAdapter", toString() + "onCreateViewHolder" + (count++));

        return photoListViewHolder;
    }

    @Override
    public void onBindViewHolder(@NonNull PhotoListViewHolder holder, int position) {
        String photoInfo = folders.get(holder.getAdapterPosition()).folderName;
        if (folders.get(holder.getAdapterPosition()).lineTowerName != null) {
            photoInfo = photoInfo + "，属于（" + folders.get(holder.getAdapterPosition()).lineTowerName + "）";
        }
        holder.tv_photo_date.setText(photoInfo);
        PhotoGridAdapter photoGridAdapter = new PhotoGridAdapter(mContext, folders.get(holder.getAdapterPosition()));
        holder.btn_photo_select.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (folders.get(holder.getAdapterPosition()).isAllSelect()) {
                    folders.get(holder.getAdapterPosition()).selectAll(false);
                } else {
                    folders.get(holder.getAdapterPosition()).selectAll(true);
                }
                photoGridAdapter.notifyDataSetChanged();
                selectChange();
            }
        });
//        holder.rcv_photo_grid.setLayoutManager(new GridLayoutManager(mContext, 3, GridLayoutManager.VERTICAL, false));
        holder.rcv_photo_grid.setLayoutManager(new LinearLayoutManager(mContext, LinearLayoutManager.HORIZONTAL, false));
        holder.rcv_photo_grid.setAdapter(photoGridAdapter);
        photoGridAdapter.setItemCheckListener(new PhotoGridAdapter.onItemCheckListener() {
            @Override
            public void onItemSelect(int index, boolean isSelect) {
                folders.get(holder.getAdapterPosition()).select(index, isSelect);
                selectChange();
            }
        });
    }

    private void selectChange() {
        if (onItemSelectedListener != null) {
            onItemSelectedListener.selectChange(isNoneSelect());
        }
    }


    public interface onItemSelectedListener {
        void selectChange(boolean b);
    }

    private onItemSelectedListener onItemSelectedListener;


    public PhotoListAdapter.onItemSelectedListener getOnItemSelectedListener() {
        return onItemSelectedListener;
    }

    public void setOnItemSelectedListener(PhotoListAdapter.onItemSelectedListener onItemSelectedListener) {
        this.onItemSelectedListener = onItemSelectedListener;
    }

    @Override
    public int getItemCount() {
        return folders == null ? 0 : folders.size();
    }

    class PhotoListViewHolder extends RecyclerView.ViewHolder {
        TextView tv_photo_date;
        Button btn_photo_select;
        RecyclerView rcv_photo_grid;

        public PhotoListViewHolder(@NonNull View itemView) {
            super(itemView);
            tv_photo_date = (TextView) itemView.findViewById(R.id.tv_photo_task_name);
            btn_photo_select = (Button) itemView.findViewById(R.id.btn_download);
            rcv_photo_grid = (RecyclerView) itemView.findViewById(R.id.rcv_photo_grid);
            rcv_photo_grid.addItemDecoration(new SpacesItemDecoration(8));
        }
    }
}
