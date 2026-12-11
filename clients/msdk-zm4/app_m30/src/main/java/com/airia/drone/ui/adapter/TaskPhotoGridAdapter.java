package com.airia.drone.ui.adapter;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.airia.drone.R;
import com.bumptech.glide.Glide;
import com.fczw.aipatrol.data.ImageFolderData;
import com.tencent.mars.xlog.Log;

import java.io.File;

/**
 * @ClassName TaskPhotoTitleAdapter
 * @Description 飞行照片网格适配器
 * @Author marydeng
 * @Date 2023/6/25 15:50
 * @Version 1.0
 */
public class TaskPhotoGridAdapter extends RecyclerView.Adapter<TaskPhotoGridAdapter.PhotoGridView> {

    private ImageFolderData data;
    private Context mContext;

    public interface onItemListener {
        void onItemSelect(int index, boolean isSelect);

        void onClickMore();

    }

    private onItemListener itemCheckListener;

    public onItemListener getItemCheckListener() {
        return itemCheckListener;
    }

    public void setItemCheckListener(onItemListener itemCheckListener) {
        this.itemCheckListener = itemCheckListener;
    }

    public TaskPhotoGridAdapter(Context mContext, ImageFolderData folderData) {
        this.data = folderData;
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
                Log.i("photo", "photo check " + holder.getAdapterPosition() + " " + isChecked);
                if (itemCheckListener != null) {
                    itemCheckListener.onItemSelect(holder.getAdapterPosition(), isChecked);
                }
            }
        });

        if (position == getMaxShowNum() - 1) {
            //显示照片总数量
            holder.moreTV.setVisibility(View.VISIBLE);
            int moreNum = data.getFileList().length - getMaxShowNum();
            if (moreNum > 0) {
                holder.moreTV.setText("+"+moreNum);

                //点击跳转页面
                holder.itemView.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (itemCheckListener != null) {
                            itemCheckListener.onClickMore();
                        }
                    }
                });
            } else {
                holder.moreTV.setVisibility(View.GONE);
                holder.itemView.setOnClickListener(null);
            }

        } else {
            holder.moreTV.setVisibility(View.GONE);
            holder.itemView.setOnClickListener(null);
        }

    }

    @Override
    public int getItemCount() {
        if (data == null || data.getFileList() == null) {
            return 0;
        } else if (data.getFileList().length <= getMaxShowNum()) {
            return data.getFileList().length;
        } else { //最多只展示8张照片
            return 12;
        }
    }

    private int getMaxShowNum() {
        return 12;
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
