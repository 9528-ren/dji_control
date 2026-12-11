package com.airia.drone.openGL

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.airia.drone.R
import com.tencent.mars.xlog.Log


class PointCloudPreviewActivity : AppCompatActivity() {
    private val TAG = "PointCloudPreviewActivity"

    private var mGLSurfaceView: PcGLSurfaceView? = null

    private var path: String? = null

    companion object {
        @JvmStatic
        fun start(context: Context, filePath: String) {
            val intent = Intent(context, PointCloudPreviewActivity::class.java)
            intent.putExtra("path", filePath)
            context.startActivity(intent)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main_reader)

        // 设置状态栏为黑色
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        window.statusBarColor = ContextCompat.getColor(this, android.R.color.black)

        path = intent.getStringExtra("path")
        Log.i(TAG, "path: $path")

        mGLSurfaceView = findViewById(R.id.mGLSurfaceView)
        mGLSurfaceView!!.setPcFilePath(path);
    }
}