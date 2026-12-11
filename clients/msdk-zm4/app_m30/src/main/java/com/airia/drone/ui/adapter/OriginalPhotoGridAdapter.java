package com.airia.drone.ui.adapter;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.airia.drone.R;
import com.bumptech.glide.Glide;

import java.io.File;

public class OriginalPhotoGridAdapter extends RecyclerView.Adapter<OriginalPhotoGridAdapter.PhotoGridView> {

    private File[] data;
    private Context mContext;

    public OriginalPhotoGridAdapter(Context mContext, File[] folderData) {
        this.data = folderData;
        this.mContext = mContext;
    }


    @NonNull
    @Override
    public OriginalPhotoGridAdapter.PhotoGridView onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(mContext).inflate(R.layout.adapter_original_photo_gallery, parent, false);
        //重新计算高度，按约为4：3的比例展示原图
        int width = mContext.getResources().getDisplayMetrics().widthPixels / 2 - 50;
        view.getLayoutParams().height = width * 3 / 4;
        return new OriginalPhotoGridAdapter.PhotoGridView(view);
    }

    @Override
    public void onBindViewHolder(@NonNull OriginalPhotoGridAdapter.PhotoGridView holder, final int position) {
        File file = data[holder.getAdapterPosition()];
        holder.tv_photo_name.setText(file.getName());
        Glide.with(mContext)
                .load(file)
                .placeholder(R.color.bg_blue)
                .into(holder.iv_photo);
    }

    @Override
    public int getItemCount() {
        return data == null ? 0 : data.length;
    }

    class PhotoGridView extends RecyclerView.ViewHolder {

        ImageView iv_photo;
        TextView tv_photo_name;

        public PhotoGridView(@NonNull View itemView) {
            super(itemView);
            tv_photo_name = (TextView) itemView.findViewById(R.id.tv_photo_name);
            iv_photo = (ImageView) itemView.findViewById(R.id.iv_photo);
        }
    }
}
