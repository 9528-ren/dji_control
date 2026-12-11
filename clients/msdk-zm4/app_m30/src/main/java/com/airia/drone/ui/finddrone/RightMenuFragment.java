package com.airia.drone.ui.finddrone;

import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.airia.drone.R;


public class RightMenuFragment extends Fragment {

    private Bitmap qrcodeBitmap;

    // 构造函数
    public RightMenuFragment(Bitmap bitmap) {
        this.qrcodeBitmap = bitmap;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        // 加载布局文件
        View view = inflater.inflate(R.layout.fragment_finddrone_rightmenu, container, false);

        // 找到 ImageView 并设置其图像为传入的 Bitmap
        ImageView imageView = view.findViewById(R.id.flightrecord_qrcimage);
        if (qrcodeBitmap != null && !qrcodeBitmap.isRecycled()) {
            imageView.setImageBitmap(qrcodeBitmap);
        }
        view.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                //用于拦截点击事件
                //do nothing
            }
        });

        return view;
    }

}