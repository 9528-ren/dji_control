package com.airia.drone.openGL

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.airia.drone.R
import com.airia.drone.payload.core.DynamicFloatArray
import com.airia.drone.payload.core.PlManager
import com.airia.drone.payload.core.PlReader
import com.airia.drone.payload.data.AiriaCMDType
import com.airia.drone.payload.data.PlError
import com.airia.drone.payload.data.PlReqFileControl
import com.airia.drone.payload.data.PlRespFileControl
import com.airia.drone.payload.jni.PCDCompressor
import com.alibaba.fastjson.JSON
import com.fczw.aipatrol.util.AiriaThreadPoolManager
import com.fczw.aipatrol.util.ToastUtils
import com.tencent.mars.xlog.Log
import java.io.File


class PointCloudPlayActivity : AppCompatActivity() {
    private val TAG = "PointCloudPlayActivity"

    private var mGLSurfaceView: PcGLSurfaceView? = null

    private var path: String? = null
    private var mFileName: String? = null

    companion object {
        @JvmStatic
        fun start(context: Context, filePath: String, isHtml: Boolean = false) {
            val intent = Intent(context, PointCloudPlayActivity::class.java)
            intent.putExtra("path", filePath)
            intent.putExtra("isHtml", isHtml)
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
        val isHtml = intent.getBooleanExtra("isHtml", false)
        Log.i(TAG, "path: $path, isHtml: $isHtml")
        
        val lineNameTitle: TextView = findViewById(R.id.lineNameTitle)
        mGLSurfaceView = findViewById(R.id.mGLSurfaceView)
        val clearBtn = findViewById<Button>(R.id.clear)
        val convertToPcdBtn = findViewById<Button>(R.id.convertToPcd)
        val convertToLasBtn = findViewById<Button>(R.id.convertToLas)
        val webView = findViewById<android.webkit.WebView>(R.id.webview_html)
        
        if (isHtml) {
            webView.visibility = View.VISIBLE
            mGLSurfaceView?.visibility = View.GONE
            clearBtn.visibility = View.GONE
            convertToPcdBtn.visibility = View.GONE
            convertToLasBtn.visibility = View.GONE
            
            webView.settings.javaScriptEnabled = true
            webView.settings.domStorageEnabled = true
            webView.settings.allowFileAccess = true
            webView.settings.allowFileAccessFromFileURLs = true
            webView.settings.allowUniversalAccessFromFileURLs = true
            webView.settings.loadWithOverviewMode = true
            webView.settings.useWideViewPort = true
            webView.webViewClient = android.webkit.WebViewClient()
            
            try {
                // 使用 Uri 编码处理可能包含中文字符的路径
                val encodedPath = android.net.Uri.fromFile(File(path)).toString()
                webView.loadUrl(encodedPath)
            } catch (e: Exception) {
                ToastUtils.setResultToToast("网页加载异常: ${e.message}")
                e.printStackTrace()
            }
            return
        } else {
            webView.visibility = View.GONE
            mGLSurfaceView?.visibility = View.VISIBLE
            convertToPcdBtn.visibility = View.VISIBLE
            convertToLasBtn.visibility = View.VISIBLE
        }

        mFileName = extractLineNameFromPath(path)
        lineNameTitle.text = mFileName!!

        AiriaThreadPoolManager.execute {
            val file = File(path!!)
            if (file.isDirectory()) {
                file.listFiles()?.forEach {
                    if (it.name.endsWith(PlReader.PCD_SUFFIX)) {
                        val xyz = DynamicFloatArray()
                        val rgb = DynamicFloatArray()
                        PcFileUtil.readPointCloud(it.path, xyz, rgb)

                        mGLSurfaceView!!.addPointCloudData(xyz, rgb)

                        try {
                            Thread.sleep(1_00L)
                        } catch (e: Exception) {}
                    }
                }
            } else {
                if (PlReader.compressedPcd(file.absolutePath)) {
                    val compressor = PCDCompressor()
                    compressor.decompress(file.absolutePath, 40_000) { xyz, rgb ->
                        mGLSurfaceView!!.addPointCloudData(xyz, rgb)
                        try {
                            Thread.sleep(1_00L)
                        } catch (e: Exception) {}
                    }
                } else {
                    PcFileUtil.readPointCloudWithCallback(file.absolutePath, 1_00L) { xyz, rgb ->
                        mGLSurfaceView!!.addPointCloudData(xyz, rgb)
                    }
                }
            }
        }

        clearBtn.setOnClickListener {
            mGLSurfaceView?.clear()
        }

        convertToPcdBtn.setOnClickListener {
            mFileName?.let { fileName ->
                downloadFile(fileName, PlReqFileControl.FILE_TYPE_POINT_CLOUD_PCD)
            } ?: run {
                ToastUtils.setResultToToast("文件名不能为空")
            }
        }

        convertToLasBtn.setOnClickListener {
            mFileName?.let { fileName ->
                downloadFile(fileName, PlReqFileControl.FILE_TYPE_POINT_CLOUD_LAS)
            } ?: run {
                ToastUtils.setResultToToast("文件名不能为空")
            }
        }
    }

    private fun extractLineNameFromPath(filePath: String?): String {
        if (filePath.isNullOrEmpty()) return ""
        
        return File(filePath).nameWithoutExtension
    }

    private fun downloadFile(fileName: String, fileType: Int) {
        if (!PlManager.getInstance().ready(false)) {
            return
        }
        val plReqFileControl = PlReqFileControl()
        plReqFileControl.type = PlReqFileControl.FILE_TYPE_POINT_CLOUD
        plReqFileControl.cmd = PlReqFileControl.CMD_START_DOWNLOAD
        plReqFileControl.param = fileType
        plReqFileControl.filename = fileName
        val content = JSON.toJSONString(plReqFileControl)
        PlManager.getInstance().send(
            AiriaCMDType.CMD_201.CMDType,
            content.toByteArray(Charsets.UTF_8),
            object : ((PlError) -> Unit) {
                override fun invoke(p1: PlError) {
                    if (p1 == PlError.SUC) {
                    } else {
                        ToastUtils.setResultToToast("下载失败: " + p1.description)
                    }
                }
            },
            object : ((String?) -> Unit) {
                override fun invoke(p1: String?) {
                    // {"err_code":0,"filename":"10kV创研路27线_#008","task_code":1}
                    val resp = JSON.parseObject(p1, PlRespFileControl::class.java)
                    val errorCode = resp?.err_code ?: -1
                    if (errorCode == 0) {
                        ToastUtils.setResultToToast("开始下载")
                    } else {
                        val errorDes = when (errorCode) {
                            1 -> "未连接数据线"
                            2 -> "文件不存在"
                            3 -> "下载中，请勿重复点击"
                            else -> "未知原因"
                        }
                        ToastUtils.setResultToToast(String.format("下载失败(%s): %s", errorCode, errorDes))
                    }
                }
            }
        )
    }
}