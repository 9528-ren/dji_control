package com.airia.drone.payload.gl;

import android.os.Bundle;
import android.widget.Toast;

import java.io.FileInputStream;
import java.util.List;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.view.WindowManager;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

public class PointCloudPreviewActivity1 extends AppCompatActivity {
    private PointCloudView glView;

    private String path;

    public static void start(Context context, String filePath) {
        Intent intent = new Intent(context, PointCloudPreviewActivity1.class);
        intent.putExtra("path", filePath);
        context.startActivity(intent);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // 设置状态栏为黑色
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        getWindow().setStatusBarColor(Color.parseColor("#FF1A1A1A"));
        
        glView = new PointCloudView(this);
        setContentView(glView);
        
        try {
            path = getIntent().getStringExtra("path");
            List<PointCloudParser.Point> points = PointCloudParser.parse(path);
            glView.setPointCloud(points);
        } catch (Exception e) {
            Toast.makeText(this, "Error loading point cloud: " + e.getMessage(), Toast.LENGTH_LONG).show();
            e.printStackTrace();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        glView.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        glView.onResume();
    }
}