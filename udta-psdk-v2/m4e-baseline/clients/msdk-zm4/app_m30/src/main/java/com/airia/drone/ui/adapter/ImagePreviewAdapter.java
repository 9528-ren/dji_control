package com.airia.drone.ui.adapter;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;

import com.airia.drone.R;
import com.bumptech.glide.Glide;
import com.github.chrisbanes.photoview.PhotoView;

import java.util.List;

public class ImagePreviewAdapter extends EasyPagerAdapter<String> {
    public PhotoViewClickListener mListener;

    public ImagePreviewAdapter(Context context, List<String> dataList) {
        super(context, dataList);
    }

    public void setListener(PhotoViewClickListener listener) {
        this.mListener = listener;
    }

    @Override
    protected View instantiateView(int position) {
        View view = LayoutInflater.from(mContext).inflate(R.layout.img_preview_item, null);
        PhotoView imgPreviewItemContent = view.findViewById(R.id.img_preview_item_content);
        imgPreviewItemContent.setOnPhotoTapListener((view1, x, y) -> {
            if (mListener != null) {
                mListener.onPhotoTapListener(view1, x, y);
            }
        });

        String imgUrl = getItem(position);
        Glide.with(mContext)
                .load(imgUrl)
                .error(mContext.getDrawable((R.mipmap.ic_no_photo)))
                .centerCrop()
                .placeholder(R.color.bg_blue)
                .into(imgPreviewItemContent);
        return view;
    }

    public interface PhotoViewClickListener {
        void onPhotoTapListener(View view, float v, float v1);
    }
}
