package com.airia.drone.ui.adapter;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.airia.drone.R;
import com.airia.drone.application.App;
import com.bumptech.glide.Glide;
import com.tencent.mars.xlog.Log;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * @ClassName TaskPhotoTitleAdapter
 * @Description 飞行照片详情网格适配器
 * @Author marydeng
 * @Date 2023/6/25 15:50
 * @Version 1.0
 */
public class TaskPhotoDetailGridAdapter extends RecyclerView.Adapter<TaskPhotoDetailGridAdapter.PhotoGridView> {

    private List<String> dataList;
    private Context mContext;

    private PhotoDetailClickListener mPhotoDetailClickListener;

    public interface PhotoDetailClickListener {
        void onPhotoDetailClick(ArrayList<String> photoList, int index);
    }

    public void setPhotoDetailClickListener(PhotoDetailClickListener listener) {
        this.mPhotoDetailClickListener = listener;
    }


    public TaskPhotoDetailGridAdapter(Context mContext, List<String> list) {
        this.dataList = list;
        this.mContext = mContext;
    }

    int count = 1;

    @NonNull
    @Override
    public PhotoGridView onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(mContext).inflate(R.layout.adapter_task_photo_gallery, parent, false);
        Log.i("PhotoGridAdapter", toString() + "onCreateViewHolder" + (count++));
        return new PhotoGridView(view);
    }

    @Override
    public void onBindViewHolder(@NonNull PhotoGridView holder, final int position) {
        String path = App.getInstance().getPreviewMediaFolderPath() + dataList.get(position);
        File file = new File(path);
        Glide.with(mContext)
                .load(file)
                .centerCrop()
                .placeholder(R.color.bg_blue)
                .into(holder.iv_photo);

        holder.moreTV.setVisibility(View.GONE);
        holder.itemView.setOnClickListener(v -> {
            if (mPhotoDetailClickListener != null) {
                mPhotoDetailClickListener.onPhotoDetailClick(buildPhotoList(), position);
            }
        });
    }

    private ArrayList<String> buildPhotoList() {
        ArrayList<String> resList = new ArrayList<>();
        for (int i = 0;i < dataList.size();i++) {
            resList.add(App.getInstance().getPreviewMediaFolderPath() + dataList.get(i));
        }
        return resList;
    }

    @Override
    public int getItemCount() {
        if (dataList == null) {
            return 0;
        } else {
            return dataList.size();
        }
    }


    class PhotoGridView extends RecyclerView.ViewHolder {

        ImageView iv_photo;
        CheckBox checkBox_photo;
        TextView moreTV;

        public PhotoGridView(@NonNull View itemView) {
            super(itemView);
            iv_photo = (ImageView) itemView.findViewById(R.id.iv_photo);
            checkBox_photo = (CheckBox) itemView.findViewById(R.id.cb_photo_select);
            moreTV = (TextView) itemView.findViewById(R.id.tv_more);
        }
    }

}
