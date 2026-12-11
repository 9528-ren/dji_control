package com.airia.drone.payload.page;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.view.WindowManager;

import androidx.core.content.ContextCompat;
import androidx.appcompat.app.AppCompatActivity;

import com.airia.drone.R;
import com.github.barteksc.pdfviewer.PDFView;

import java.io.File;

public class PDFReadActivity extends AppCompatActivity {

    private String TAG = "SearchEmptyActivity";

    private PDFView webView;

    public static void start(Context context, String value) {
        Intent intent = new Intent(context, PDFReadActivity.class);
        intent.putExtra("key", value);
        context.startActivity(intent);
    }

    public static void start(Activity activity, String value) {
        Intent intent = new Intent(activity, PDFReadActivity.class);
        intent.putExtra("key", value);
        activity.startActivity(intent);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_search_empty);

        setTransparentStatusBar();

        //可以在 onCreate 前，或者初始化的时候执行它，但必须保证是在使用 poi 前
        System.setProperty("org.apache.poi.javax.xml.stream.XMLInputFactory", "com.fasterxml.aalto.stax.InputFactoryImpl");
        System.setProperty("org.apache.poi.javax.xml.stream.XMLOutputFactory", "com.fasterxml.aalto.stax.OutputFactoryImpl");
        System.setProperty("org.apache.poi.javax.xml.stream.XMLEventFactory", "com.fasterxml.aalto.stax.EventFactoryImpl");

        Bundle bundle = getIntent().getExtras();
        String value = bundle.getString("key");
        Log.i(TAG," value " + value);
        webView = findViewById(R.id.pdfView);

        File docxFile = new File(value);
        webView.fromFile(docxFile).load();
        webView.fitToWidth();
        webView.zoomTo(2);
    }

    private void setTransparentStatusBar() {
        // 设置状态栏透明
        getWindow().setStatusBarColor(ContextCompat.getColor(this, android.R.color.transparent));
        
        // 设置全屏显示，状态栏覆盖在内容上
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE |
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN |
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        );
        
        // 设置窗口标志，允许内容绘制到状态栏区域
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
    }
}
