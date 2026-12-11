package com.airia.drone.payload.page.manage

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.EditText
import com.airia.drone.R
import com.airia.drone.payload.core.PlManager.Companion.getInstance
import com.airia.drone.ui.activity.BaseActivity
import com.fczw.aipatrol.util.SharedPreferencesUtil
import com.fczw.aipatrol.util.ToastUtils
import androidx.core.graphics.toColorInt

class PointRecordSettingActivity : BaseActivity() {
    private lateinit var point_record_setting_dangerous_offset: EditText

    companion object {
        fun start(context: Context) {
            context.startActivity(Intent(context, PointRecordSettingActivity::class.java))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_point_record_setting)

        findViewById<View>(R.id.point_record_setting_back).setOnClickListener {
            finish()
        }

        val config = SharedPreferencesUtil.getBarrierConfig()
        point_record_setting_dangerous_offset = findViewById(R.id.point_record_setting_dangerous_offset)
        point_record_setting_dangerous_offset.setText(config.getLevel1MaxOffset().toString())

        val downloadLogBtn = findViewById<View>(R.id.point_record_setting_download_log)
        if (plReady(false)) {
            downloadLogBtn.setBackgroundColor("#1E90FF".toColorInt())
        }
        downloadLogBtn.setOnClickListener {
            // 跳转到日志管理界面
            if (!plReady(false)) {
                return@setOnClickListener
            }
            if (!canPlClick()) {
                return@setOnClickListener
            }
            LogManagementActivity.start(this@PointRecordSettingActivity)
        }
    }

    private fun plReady(checkRtk: Boolean): Boolean {
        return getInstance().ready(checkRtk)
    }

    private var plLstClickTime = -1L

    /**
     * 避免pl指令连续点击
     */
    private fun canPlClick(): Boolean {
        val currentTimeMillis = System.currentTimeMillis()
        if (currentTimeMillis - plLstClickTime > 1000L) {
            plLstClickTime = currentTimeMillis
            return true
        }
        return false
    }

    override fun onStop() {
        super.onStop()
        val str = point_record_setting_dangerous_offset.text.toString()
        if (str.isEmpty()) {
            return
        }
        val offset = str.toInt()
        if (offset < 100) {
            ToastUtils.setResultToToast("树障距离阈值不能小于1米")
            return
        }
        val config = SharedPreferencesUtil.getBarrierConfig()
        config.setLevel1MaxOffset(offset)
        config.setLevel1MinOffset(offset)
        SharedPreferencesUtil.setBarrierConfig(config)
    }

//    private fun downloadFile() {
//        if (!PlManager.getInstance().ready(false)) {
//            ToastUtils.setResultToToast("盒子未连接")
//            return
//        }
//
//        val cal = Calendar.getInstance()
//        val datePickerDialog = DatePickerDialog(
//            this,
//            DatePickerDialog.OnDateSetListener { _, year, month, dayOfMonth ->
//                cal.set(year, month, dayOfMonth)
//                val timeDes = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(cal.time)
//
//                downloadFileInternal(timeDes)
//            },
//            cal.get(Calendar.YEAR),
//            cal.get(Calendar.MONTH),
//            cal.get(Calendar.DAY_OF_MONTH)
//        )
//        // 设置不能选择今天之后的日期
//        datePickerDialog.datePicker.maxDate = cal.timeInMillis
//        datePickerDialog.show()
//    }
//
//    private fun downloadFileInternal(timeDes: String) {
//        val plReqFileControl = PlReqFileControl()
//        plReqFileControl.type = PlReqFileControl.FILE_TYPE_LOG
//        plReqFileControl.cmd = PlReqFileControl.CMD_START_DOWNLOAD
//        plReqFileControl.param = -1
//        plReqFileControl.filename = timeDes
//        val content = JSON.toJSONString(plReqFileControl)
//        PlManager.getInstance().send(
//            AiriaCMDType.CMD_201.CMDType,
//            content.toByteArray(Charsets.UTF_8),
//            object : ((PlError) -> Unit) {
//                override fun invoke(p1: PlError) {
//                    if (p1 == PlError.SUC) {
//                    } else {
//                        ToastUtils.setResultToToast("下载失败: " + p1.description)
//                    }
//                }
//            },
//            object : ((String?) -> Unit) {
//                override fun invoke(p1: String?) {
//                    // {"err_code":0,"filename":"10kV创研路27线_#008","task_code":1}
//                    val resp = JSON.parseObject(p1, PlRespFileControl::class.java)
//                    val errorCode = resp?.err_code ?: -1
//                    if (errorCode == 0) {
//                        ToastUtils.setResultToToast("开始下载")
//                    } else {
//                        val errorDes = when (errorCode) {
//                            1 -> "未连接数据线"
//                            2 -> "文件不存在"
//                            3 -> "下载中，请勿重复点击"
//                            else -> "未知原因"
//                        }
//                        ToastUtils.setResultToToast(String.format("下载失败(%s): %s", errorCode, errorDes))
//                    }
//                }
//            }
//        )
//    }

}