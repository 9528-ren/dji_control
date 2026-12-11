package com.airia.drone.ui.adapter;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.airia.drone.R;
import com.fczw.aipatrol.data.ImageFolderData;
import com.bumptech.glide.Glide;
import com.tencent.mars.xlog.Log;

import java.io.File;


public class PhotoGridAdapter extends RecyclerView.Adapter<PhotoGridAdapter.PhotoGridView> {

    private ImageFolderData data;
    private Context mContext;

    public interface onItemCheckListener {
        void onItemSelect(int index, boolean isSelect);

    }

    private onItemCheckListener itemCheckListener;

    public onItemCheckListener getItemCheckListener() {
        return itemCheckListener;
    }

    public void setItemCheckListener(onItemCheckListener itemCheckListener) {
        this.itemCheckListener = itemCheckListener;
    }

    public PhotoGridAdapter(Context mContext, ImageFolderData folderData) {
        this.data = folderData;
        this.mContext = mContext;
    }

    int count=1;

    @NonNull
    @Override
    public PhotoGridView onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(mContext).inflate(R.layout.adapter_photo_gallery, parent, false);
        Log.i("PhotoGridAdapter",toString()+"onCreateViewHolder"+(count++));
        return new PhotoGridView(view);
    }

    @Override
    public void onBindViewHolder(@NonNull PhotoGridView holder,final int position) {
        File file = data.getFileList()[holder.getAdapterPosition()];
        Glide.with(mContext)
                .load(file)
                .centerCrop()
                .placeholder(R.color.bg_blue)
                .into(holder.iv_photo);
        if (holder.getAdapterPosition() < data.getChooseArray().length) {
            holder.checkBox_photo.setChecked(data.getChooseArray()[holder.getAdapterPosition()]);
        }
        holder.checkBox_photo.setOnClickListener(null);
        holder.checkBox_photo.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                Log.i("photo","photo check " + holder.getAdapterPosition() + " " + isChecked);
                if (itemCheckListener != null) {
                    itemCheckListener.onItemSelect(holder.getAdapterPosition(), isChecked);
                }
            }
        });

    }

    @Override
    public int getItemCount() {
        return (data == null || data.getFileList() == null ) ? 0 : data.getFileList().length;
    }

    class PhotoGridView extends RecyclerView.ViewHolder {

        ImageView iv_photo;
        CheckBox checkBox_photo;

        public PhotoGridView(@NonNull View itemView) {
            super(itemView);
            iv_photo = (ImageView) itemView.findViewById(R.id.iv_photo);
            checkBox_photo = (CheckBox) itemView.findViewById(R.id.cb_photo_select);
        }
    }

}
