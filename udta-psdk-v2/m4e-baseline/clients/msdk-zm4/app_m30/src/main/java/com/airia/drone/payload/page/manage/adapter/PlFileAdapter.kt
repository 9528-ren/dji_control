package com.airia.drone.payload.page.manage.adapter

import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.RecyclerView
import com.airia.drone.R
import com.airia.drone.application.App
import com.airia.drone.openGL.PointCloudPlayActivity
import com.airia.drone.payload.core.PlManager
import com.airia.drone.payload.core.PlReader
import com.airia.drone.payload.data.AiriaCMDType
import com.airia.drone.payload.data.PlError
import com.airia.drone.payload.data.PlReqFileControl
import com.airia.drone.payload.data.PlRespFileControl
import com.airia.drone.payload.data.PlRespReportListInfo
import com.airia.drone.payload.page.PDFReadActivity
import com.airia.drone.payload.util.PlUtil
import com.airia.drone.payload.util.dialog.DataDialogUtil
import com.airia.drone.payload.view.ProgressDrawable
import com.alibaba.fastjson.JSON
import com.fczw.aipatrol.util.SharedPreferencesUtil
import com.fczw.aipatrol.util.ToastUtils
import com.tencent.mars.xlog.Log
import java.io.File

class PlFileAdapter() : RecyclerView.Adapter<PlFileAdapter.ThisViewHolder>() {
    companion object {
        private const val TAG = "PlFileAdapter"
        private const val PAYLOAD_PROGRESS_UPDATE = "progress_update"
        private const val DOWNLOAD_STATE_WAITING = -2
        private const val DOWNLOAD_STATE_DOWNLOADING = 0
    }

    val mDataList = ArrayList<PlRespReportListInfo.PlRespReportItem>()

    var isEdit = false
        set(value) {
            if (field != value) {
                mSelectFiles.clear()
                field = value
                notifyDataSetChanged()
            }
        }

    private var pointCloudMode = true

    private val mSelectFiles = HashSet<String>()

    private val mDownloadProgressMap = mutableMapOf<String, Int>()

    init {
        setHasStableIds(true)
    }

    override fun getItemId(position: Int): Long {
        return mDataList[position].name.hashCode().toLong()
    }

    fun updateDownloadEvent(fileName: String, event: Int) {
        if (event == PlReader.DOWNLOAD_EVENT_SUCCESS || event == PlReader.DOWNLOAD_EVENT_FAILED) {
            clearDownloadingStateByDownloadFileName(fileName)
        }
    }

    fun updateDownloadProgress(fileName: String, progress: Int) {
        runOnMainThread {
            val downloadKey = normalizeDownloadKey(fileName)
            val index = getFileIndex(downloadKey)
            if (progress < 0) {
                mDownloadProgressMap.remove(downloadKey)
                if (index != -1) {
                    notifyItemChanged(index)
                }
                return@runOnMainThread
            }
            mDownloadProgressMap[downloadKey] = progress
            if (index != -1) {
                notifyItemChanged(index, PAYLOAD_PROGRESS_UPDATE)
            }
        }
    }

    private fun getFileIndex(fileName: String): Int {
        val temp = extractItemName(fileName)
        for (i in 0 until mDataList.size) {
            if (mDataList[i].name == temp) {
                return i
            }
        }
        for (i in 0 until mDataList.size) {
            if (mDataList[i].name.contains(temp) || temp.contains(mDataList[i].name)) {
                return i
            }
        }
        return -1
    }

    fun getSelectFiles(): HashSet<String> {
        return mSelectFiles
    }

    @JvmOverloads
    fun addOrRefreshData(
        refreshData: Boolean,
        lineList: List<PlRespReportListInfo.PlRespReportItem>,
        lineName: String = "全部线路",
        sort: Int = 0
    ) {
        if (refreshData) {
            mDataList.clear()
            mSelectFiles.clear()
        }

        lineList?.let {
            // 根据线路名称进行筛选
            val shouldFilter = !"全部线路".equals(lineName)
            val tempList: List<PlRespReportListInfo.PlRespReportItem>
            if (shouldFilter) {
                tempList = it.filter { it.name.contains(lineName) }
            } else {
                tempList = it
            }
            // 过滤不规则线路
            // 按照时间排序
            if (sort == 0) {
                mDataList.addAll(tempList
                    .filter { it.name.contains("_") }
                    .sortedByDescending { it.gen_time })
            } else {
                mDataList.addAll(tempList
                    .filter { it.name.contains("_") }
                    .sortedBy { it.gen_time })
            }
        }

        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ThisViewHolder {
        return ThisViewHolder(
            LayoutInflater.from(parent.context)
                .inflate(R.layout.new_fly_line, parent, false)
        )
    }

    override fun getItemCount(): Int = mDataList.size

    override fun onBindViewHolder(
        holder: ThisViewHolder,
        position: Int,
        payloads: MutableList<Any>
    ) {
        if (payloads.isEmpty()) {
            onBindViewHolder(holder, position)
            return
        }

        val item = mDataList[position]
        payloads.forEach { payload ->
            when (payload) {
                PAYLOAD_PROGRESS_UPDATE -> {
                    proProgressUi(item, holder)
                }
            }
        }
    }


    override fun onBindViewHolder(holder: ThisViewHolder, position: Int) {
        val item = mDataList[position]
        val tempIndex = item.name.indexOf("_")
        if (tempIndex != -1) {
            holder.fly_line_name.text = item.name.substring(0, tempIndex)
            holder.fly_tower.text = item.name.substring(tempIndex + 1)
        } else {
            holder.fly_line_name.text = item.name
        }

        holder.fly_first_time.text = item.gen_time

        holder.btn_load_point_file.background = ProgressDrawable()
        holder.btn_load_pdf_file.background = ProgressDrawable()
        holder.btn_load_danger_point.background = ProgressDrawable()
        holder.btn_load_mark_point.background = ProgressDrawable()

        updateEditUI(holder)

        proFileUi(item, holder)
        updateModeUi(holder)

        holder.cb_bg.setOnClickListener {
            val adapterPosition = holder.adapterPosition
            if (adapterPosition != RecyclerView.NO_POSITION && adapterPosition < mDataList.size) {
                val file = mDataList[adapterPosition]
                val checked = !holder.cb_select.isChecked
                holder.cb_select.isChecked = checked

                if (checked) {
                    mSelectFiles.add(file.name)
                } else {
                    mSelectFiles.remove(file.name)
                }
            }
        }

        proProgressUi(item, holder)
    }

    fun setPointCloudMode(pointCloudModePreferred: Boolean) {
        if (pointCloudMode == pointCloudModePreferred) {
            return
        }
        pointCloudMode = pointCloudModePreferred
        notifyDataSetChanged()
    }

    private fun updateModeUi(holder: ThisViewHolder) {
        if (pointCloudMode) {
            holder.btn_load_point_file.visibility = View.VISIBLE
            holder.btn_load_danger_point.visibility = View.GONE
            holder.btn_load_mark_point.visibility = View.GONE
            holder.btn_load_pdf_file.visibility = View.GONE
        } else {
            holder.btn_load_point_file.visibility = View.GONE
            holder.btn_load_danger_point.visibility = View.GONE
            holder.btn_load_mark_point.visibility = View.GONE
            holder.btn_load_pdf_file.visibility = View.VISIBLE
        }
    }

    private fun proPcFileUi(item: PlRespReportListInfo.PlRespReportItem, holder: ThisViewHolder) {
        if (fileExist(item.name, true)) {
            holder.btn_load_point_file.text = "查看点云"
            holder.btn_load_point_file.setOnClickListener { view ->
                val path = getFilePath(item.name, true)
                val file = File(path)
                if (file.exists()) {
                    if (file.length() > 0) {
                        PointCloudPlayActivity.start(holder.itemView.context, path)
                    } else {
                        ToastUtils.setResultToToast("空文件")
                    }
                } else {
                    ToastUtils.setResultToToast("点云文件已被删除，请重新下载")
                    holder.btn_load_point_file.text = "下载点云"
                    holder.btn_load_point_file.setOnClickListener { view ->
                        downloadFile(item.name, true)
                    }
                }
            }
        } else {
            holder.btn_load_point_file.text = "下载点云"
            holder.btn_load_point_file.setOnClickListener { view ->
                downloadFile(item.name, true)
            }
        }
        applyActionStyle(holder.btn_load_point_file)
    }

    private fun proReportFileUi(
        item: PlRespReportListInfo.PlRespReportItem,
        holder: ThisViewHolder
    ) {
        if (item.pdf == 1) {
            // pdf = 1 表示无报告，不可点击下载
            holder.btn_load_pdf_file.text = "无报告"
            holder.btn_load_pdf_file.isEnabled = false
            holder.btn_load_pdf_file.setOnClickListener(null)
        } else {
            holder.btn_load_pdf_file.isEnabled = true
            if (fileExist(item.name, false)) {
                holder.btn_load_pdf_file.text = "查看报告"
                holder.btn_load_pdf_file.setOnClickListener { view ->
                    val path = getFilePath(item.name, false)
                    if (File(path).exists()) {
                        PDFReadActivity.start(holder.itemView.context, path)
                    } else {
                        ToastUtils.setResultToToast("报告文件已被删除，请重新下载")
                        holder.btn_load_pdf_file.text = "下载报告"
                        holder.btn_load_pdf_file.setOnClickListener { view ->
                            downloadFile(item.name, false)
                        }
                    }
                }
            } else {
                holder.btn_load_pdf_file.text = "下载报告"
                holder.btn_load_pdf_file.setOnClickListener { view ->
                    downloadFile(item.name, false)
                }
            }
        }
        applyActionStyle(holder.btn_load_pdf_file)

    }

    private fun proDangerFileUi(item: PlRespReportListInfo.PlRespReportItem, holder: ThisViewHolder) {
        if (fileExist(item.name, ".json") || fileExist(item.name, "_detail.json")) {
            holder.btn_load_danger_point.text = "查看危险点"
            holder.btn_load_danger_point.setOnClickListener { view ->
                val path = if (fileExist(item.name, ".json")) getFilePath(item.name, ".json") else getFilePath(item.name, "_detail.json")
                val file = File(path)
                if (file.exists()) {
                    showJsonInDialog(path, holder.itemView.context)
                } else {
                    ToastUtils.setResultToToast("危险点文件已被删除，请重新下载")
                    holder.btn_load_danger_point.text = "下载危险点"
                    holder.btn_load_danger_point.setOnClickListener {
                        downloadOtherFile(item.name, PlReqFileControl.FILE_TYPE_DANGER_POINT)
                    }
                }
            }
        } else {
            holder.btn_load_danger_point.text = "下载危险点"
            holder.btn_load_danger_point.setOnClickListener {
                downloadOtherFile(item.name, PlReqFileControl.FILE_TYPE_DANGER_POINT)
            }
        }
        applyActionStyle(holder.btn_load_danger_point)
    }

    private fun proMarkFileUi(item: PlRespReportListInfo.PlRespReportItem, holder: ThisViewHolder) {
        if (fileExist(item.name, ".html")) {
            holder.btn_load_mark_point.text = "查看标记点云"
            holder.btn_load_mark_point.setOnClickListener { view ->
                val path = getFilePath(item.name, ".html")
                val file = File(path)
                if (file.exists()) {
                    showHtmlInActivity(path, holder.itemView.context)
                } else {
                    ToastUtils.setResultToToast("标记点云文件已被删除，请重新下载")
                    holder.btn_load_mark_point.text = "下载标记点云"
                    holder.btn_load_mark_point.setOnClickListener {
                        downloadOtherFile(item.name, PlReqFileControl.FILE_TYPE_MARK_POINT_CLOUD)
                    }
                }
            }
        } else {
            holder.btn_load_mark_point.text = "下载标记点云"
            holder.btn_load_mark_point.setOnClickListener {
                downloadOtherFile(item.name, PlReqFileControl.FILE_TYPE_MARK_POINT_CLOUD)
            }
        }
        applyActionStyle(holder.btn_load_mark_point)
    }

    private fun proFileUi(item: PlRespReportListInfo.PlRespReportItem, holder: ThisViewHolder) {
        proPcFileUi(item, holder)
        proReportFileUi(item, holder)
        proDangerFileUi(item, holder)
        proMarkFileUi(item, holder)
    }

    private fun fileExist(name: String, pc: Boolean): Boolean {
        val filePath = getFilePath(name, pc)
        Log.d(TAG, "fileExist: $filePath")
        return File(filePath).exists()
    }

    private fun fileExist(name: String, suffix: String): Boolean {
        val filePath = getFilePath(name, suffix)
        Log.d(TAG, "fileExist: $filePath")
        return File(filePath).exists()
    }

    private fun getFilePath(name: String, pc: Boolean): String {
        val suffix = if (pc) PlReader.PCD_SUFFIX else ".pdf"
        return getFilePath(name, suffix)
    }

    private fun getFilePath(name: String, suffix: String): String {
        val fileName = name + suffix
        return PlReader.getDirPath() + name + File.separator + fileName
    }

    private fun getProgressByName(name: String, suffix: String): Int {
        return mDownloadProgressMap[name + suffix] ?: -1
    }

    private fun getBaseFileName(fileName: String): String {
        val slashIndex = fileName.lastIndexOf('/')
        val backslashIndex = fileName.lastIndexOf('\\')
        val cutIndex = if (slashIndex > backslashIndex) slashIndex else backslashIndex
        return if (cutIndex >= 0 && cutIndex + 1 < fileName.length) {
            fileName.substring(cutIndex + 1)
        } else {
            fileName
        }
    }

    private fun extractItemName(fileName: String): String {
        val baseFileName = getBaseFileName(fileName)
        return when {
            baseFileName.endsWith("_detail.json") -> baseFileName.removeSuffix("_detail.json")
            baseFileName.endsWith(".json") -> baseFileName.removeSuffix(".json")
            baseFileName.endsWith(".html") -> baseFileName.removeSuffix(".html")
            baseFileName.endsWith(".pdf") -> baseFileName.removeSuffix(".pdf")
            baseFileName.endsWith(PlReader.PCD_SUFFIX) -> baseFileName.removeSuffix(PlReader.PCD_SUFFIX)
            else -> baseFileName
        }
    }

    private fun normalizeDownloadKey(fileName: String): String {
        val baseFileName = getBaseFileName(fileName)
        val itemName = extractItemName(baseFileName)
        val suffix = when {
            baseFileName.endsWith("_detail.json") || baseFileName.endsWith(".json") -> ".json"
            baseFileName.endsWith(".html") -> ".html"
            baseFileName.endsWith(".pdf") -> ".pdf"
            baseFileName.endsWith(PlReader.PCD_SUFFIX) -> PlReader.PCD_SUFFIX
            else -> ""
        }
        return itemName + suffix
    }

    private fun runOnMainThread(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            Handler(Looper.getMainLooper()).post(block)
        }
    }

    private fun markDownloadingState(fileName: String, suffix: String) {
        runOnMainThread {
            val key = fileName + suffix
            val current = mDownloadProgressMap[key]
            if (current == DOWNLOAD_STATE_WAITING || current == DOWNLOAD_STATE_DOWNLOADING) {
                return@runOnMainThread
            }
            mDownloadProgressMap[key] = DOWNLOAD_STATE_WAITING
            val index = getFileIndex(fileName)
            if (index != -1) {
                notifyItemChanged(index, PAYLOAD_PROGRESS_UPDATE)
            }
        }
    }

    private fun markDownloadingStart(fileName: String, suffix: String) {
        runOnMainThread {
            val key = fileName + suffix
            val current = mDownloadProgressMap[key]
            if (current != null && current > 0) {
                return@runOnMainThread
            }
            if (current == DOWNLOAD_STATE_DOWNLOADING) {
                return@runOnMainThread
            }
            mDownloadProgressMap[key] = DOWNLOAD_STATE_DOWNLOADING
            val index = getFileIndex(fileName)
            if (index != -1) {
                notifyItemChanged(index, PAYLOAD_PROGRESS_UPDATE)
            }
        }
    }

    private fun clearDownloadingState(fileName: String, suffix: String? = null) {
        runOnMainThread {
            val key = if (suffix == null) fileName else fileName + suffix
            val normalizedKey = normalizeDownloadKey(key)
            mDownloadProgressMap.remove(key)
            mDownloadProgressMap.remove(normalizedKey)
            val index = getFileIndex(fileName)
            if (index != -1) {
                notifyItemChanged(index)
            }
        }
    }

    private fun clearDownloadingStateByDownloadFileName(fileName: String) {
        runOnMainThread {
            val key = normalizeDownloadKey(fileName)
            mDownloadProgressMap.remove(key)
            val index = getFileIndex(key)
            if (index != -1) {
                notifyItemChanged(index)
            }
        }
    }

    private fun proProgressUi(item: PlRespReportListInfo.PlRespReportItem, holder: ThisViewHolder) {
        val pcProgress = getProgressByName(item.name, PlReader.PCD_SUFFIX)
        val reportProgress = getProgressByName(item.name, ".pdf")
        val dangerProgress = getProgressByName(item.name, ".json")
        val markProgress = getProgressByName(item.name, ".html")

        if (pcProgress > 99) {
            proPcFileUi(item, holder)
            mDownloadProgressMap.remove(item.name + PlReader.PCD_SUFFIX)
        } else if (pcProgress == DOWNLOAD_STATE_WAITING) {
            holder.btn_load_point_file.text = "等待下载"
            applyActionStyle(holder.btn_load_point_file)
        } else if (pcProgress == DOWNLOAD_STATE_DOWNLOADING) {
            holder.btn_load_point_file.text = "下载中"
            applyActionStyle(holder.btn_load_point_file)
        }
        if (reportProgress > 99) {
            proReportFileUi(item, holder)
            mDownloadProgressMap.remove(item.name + ".pdf")
        } else if (reportProgress == DOWNLOAD_STATE_WAITING) {
            holder.btn_load_pdf_file.text = "等待下载"
            applyActionStyle(holder.btn_load_pdf_file)
        } else if (reportProgress == DOWNLOAD_STATE_DOWNLOADING) {
            holder.btn_load_pdf_file.text = "下载中"
            applyActionStyle(holder.btn_load_pdf_file)
        }
        
        if (dangerProgress > 99) {
            proDangerFileUi(item, holder)
            mDownloadProgressMap.remove(item.name + ".json")
        } else if (dangerProgress == DOWNLOAD_STATE_WAITING) {
            holder.btn_load_danger_point.text = "等待下载"
            applyActionStyle(holder.btn_load_danger_point)
        } else if (dangerProgress == DOWNLOAD_STATE_DOWNLOADING) {
            holder.btn_load_danger_point.text = "下载中"
            applyActionStyle(holder.btn_load_danger_point)
        }

        if (markProgress > 99) {
            proMarkFileUi(item, holder)
            mDownloadProgressMap.remove(item.name + ".html")
        } else if (markProgress == DOWNLOAD_STATE_WAITING) {
            holder.btn_load_mark_point.text = "等待下载"
            applyActionStyle(holder.btn_load_mark_point)
        } else if (markProgress == DOWNLOAD_STATE_DOWNLOADING) {
            holder.btn_load_mark_point.text = "下载中"
            applyActionStyle(holder.btn_load_mark_point)
        }

        (holder.btn_load_point_file.background as ProgressDrawable).progress =
            (if (pcProgress > 99 || pcProgress < 0) 0 else pcProgress) / 100.0F
        (holder.btn_load_pdf_file.background as ProgressDrawable).progress =
            (if (reportProgress > 99 || reportProgress < 0) 0 else reportProgress) / 100.0F
        (holder.btn_load_danger_point.background as ProgressDrawable).progress =
            (if (dangerProgress > 99 || dangerProgress < 0) 0 else dangerProgress) / 100.0F
        (holder.btn_load_mark_point.background as ProgressDrawable).progress =
            (if (markProgress > 99 || markProgress < 0) 0 else markProgress) / 100.0F
    }

    fun getTotalCount(): Int = mDataList.size

    fun getDownloadedCount(pointCloudMode: Boolean): Int {
        var count = 0
        for (item in mDataList) {
            val downloaded = if (pointCloudMode) {
                File(getFilePath(item.name, true)).exists()/* || File(getFilePath(item.name, ".html")).exists()*/
            } else {
                val reportDownloaded = item.pdf != 1 && File(getFilePath(item.name, false)).exists()
                /*val dangerDownloaded =
                    File(getFilePath(item.name, ".json")).exists() || File(getFilePath(item.name, "_detail.json")).exists()*/
                reportDownloaded/* || dangerDownloaded*/
            }
            if (downloaded) {
                count++
            }
        }
        return count
    }

    private fun applyActionStyle(btn: TextView) {
        val drawable = btn.background as? ProgressDrawable ?: return
        val text = btn.text?.toString() ?: ""
        val ctx = btn.context

        val (bgColor, textColor) = when {
            text.startsWith("无") -> ctx.getColor(R.color.color_btn_unable) to ctx.getColor(R.color.btn_gray_txt_color)
            text.startsWith("查看") -> ctx.getColor(R.color.btn_blue) to Color.WHITE
            text.startsWith("下载") || text.startsWith("等待") -> ctx.getColor(R.color.jungle_green) to Color.WHITE
            else -> Color.WHITE to ctx.getColor(R.color.black)
        }

        drawable.baseColor = bgColor
        drawable.progressColor = darkenColor(bgColor)
        btn.setTextColor(textColor)
    }

    private fun darkenColor(color: Int): Int {
        val factor = 0.85f
        val a = Color.alpha(color)
        val r = (Color.red(color) * factor).toInt().coerceIn(0, 255)
        val g = (Color.green(color) * factor).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) * factor).toInt().coerceIn(0, 255)
        return Color.argb(a, r, g, b)
    }

    private fun getProgressByName(name: String, pc: Boolean): Int {
        val suffix = if (pc) PlReader.PCD_SUFFIX else ".pdf"
        return mDownloadProgressMap[name + suffix] ?: -1
    }

    private fun downloadFile(fileName: String, pc: Boolean) {
        if (!PlManager.getInstance().ready(false)) {
            return
        }
        if (!SharedPreferencesUtil.getFirstPointCloudDownloadShown()) {
            showFirstDownloadDialog(fileName, pc)
            return
        }
        doDownloadFile(fileName, pc)
    }

    private fun downloadOtherFile(fileName: String, type: Int) {
        if (!PlManager.getInstance().ready(false)) {
            return
        }
        val suffix = when (type) {
            PlReqFileControl.FILE_TYPE_DANGER_POINT -> ".json"
            PlReqFileControl.FILE_TYPE_MARK_POINT_CLOUD -> ".html"
            else -> null
        }
        if (suffix != null) {
            markDownloadingState(fileName, suffix)
        }
        val plReqFileControl = PlReqFileControl()
        plReqFileControl.type = type
        plReqFileControl.cmd = PlReqFileControl.CMD_START_DOWNLOAD
        if (type == PlReqFileControl.FILE_TYPE_DANGER_POINT || type == PlReqFileControl.FILE_TYPE_MARK_POINT_CLOUD) {
            plReqFileControl.param = getDangerousOffset()
            plReqFileControl.filename = fileName
        } else {
            plReqFileControl.filename = parseSelectedFile1(hashSetOf(fileName))
        }
        val content = JSON.toJSONString(plReqFileControl)
        PlManager.getInstance().send(
            AiriaCMDType.CMD_201.CMDType,
            content.toByteArray(Charsets.UTF_8),
            { plError: PlError ->
                if (plError !== PlError.SUC) {
                    if (suffix != null) {
                        clearDownloadingState(fileName, suffix)
                    }
                    ToastUtils.setResultToToast("下载失败[$fileName]: " + plError.description)
                }
            },
            { s: String? ->
                val resp = JSON.parseObject(s, PlRespFileControl::class.java)
                val errorCode = resp?.err_code ?: -1
                if (errorCode == 0) {
                    if (suffix != null) {
                        markDownloadingStart(fileName, suffix)
                    }
                    Log.i(TAG, "download start success, fileName=$fileName, type=$type")
                } else {
                    Log.w(TAG, "download start failed, fileName=$fileName, type=$type, errorCode=$errorCode")
                    if (suffix != null) {
                        clearDownloadingState(fileName, suffix)
                    }
                    val errorDes = when (errorCode) {
                        1 -> "请求参数错误"
                        2 -> "文件/目录不存在"
                        3 -> "PDF生成失败"
                        4 -> "缺少导线数据"
                        5 -> "点云文件转换失败（PCD->LAS/MCP）"
                        6 -> "ZIP打包失败（机载日志）"
                        7 -> "未连接数据线"
                        8 -> "文件I/O错误（文件推送失败、路径获取失败）"
                        9 -> "删除失败（部分文件删除失败）"
                        else -> "未知错误"
                    }
                    ToastUtils.setResultToToast("下载出错[$fileName]: $errorDes")
                }
            }
        )
    }

    private fun showJsonInDialog(filePath: String, context: android.content.Context) {
        try {
            val jsonStr = File(filePath).readText(Charsets.UTF_8)
            android.app.AlertDialog.Builder(context)
                .setTitle("危险点详情")
                .setMessage(jsonStr)
                .setPositiveButton("关闭", null)
                .show()
        } catch (e: Exception) {
            ToastUtils.setResultToToast("读取JSON失败: " + e.message)
            e.printStackTrace()
        }
    }

    private fun showHtmlInActivity(filePath: String, context: android.content.Context) {
        PointCloudPlayActivity.start(context, filePath, true)
    }

    private fun showFirstDownloadDialog(fileName: String, pc: Boolean) {
        val activity = App.getInstance().crtActivity ?: return

        val dialogView =
            LayoutInflater.from(activity).inflate(R.layout.dialog_first_download_tip, null)

        val dialog = AlertDialog.Builder(activity)
            .setView(dialogView)
            .setCancelable(false)
            .create()

        dialogView.findViewById<View>(R.id.btn_i_know).setOnClickListener {
            SharedPreferencesUtil.setFirstPointCloudDownloadShown(true)
            dialog.dismiss()
        }

        dialog.show()
    }

    private fun doDownloadFile(fileName: String, pc: Boolean) {
        val suffix = if (pc) PlReader.PCD_SUFFIX else ".pdf"
        markDownloadingState(fileName, suffix)

        val plReqFileControl = PlReqFileControl()
        plReqFileControl.type =
            if (pc) PlReqFileControl.FILE_TYPE_POINT_CLOUD else PlReqFileControl.FILE_TYPE_REPORT
        plReqFileControl.cmd = PlReqFileControl.CMD_START_DOWNLOAD
        if (!pc) {
            plReqFileControl.param = getDangerousOffset()
        }
        plReqFileControl.filename = parseSelectedFile1(hashSetOf(fileName))
        val content = JSON.toJSONString(plReqFileControl)
        PlManager.getInstance().send(
            AiriaCMDType.CMD_201.CMDType,
            content.toByteArray(Charsets.UTF_8),
            object : ((PlError) -> Unit) {
                override fun invoke(p1: PlError) {
                    if (p1 == PlError.SUC) {
                    } else {
                        clearDownloadingState(fileName, suffix)
                        ToastUtils.setResultToToast("下载失败[$fileName]: " + p1.description)
                    }
                }
            },
            object : ((String?) -> Unit) {
                override fun invoke(p1: String?) {
                    // {"err_code":0,"filename":"10kV创研路27线_#008","task_code":1}
                    val resp = JSON.parseObject(p1, PlRespFileControl::class.java)
                    val errorCode = resp?.err_code ?: -1
                    if (errorCode == 0) {
                        markDownloadingStart(fileName, suffix)
                        Log.i(TAG,"download start success, fileName=$fileName, type=${plReqFileControl.type}, pc=$pc")
                    } else {
                        Log.w(TAG, "download start failed, fileName=$fileName, type=${plReqFileControl.type}, pc=$pc, errorCode=$errorCode")
                        clearDownloadingState(fileName, suffix)
                        val errorDes = when (errorCode) {
                            1 -> "请求参数错误"
                            2 -> "文件/目录不存在"
                            3 -> "PDF生成失败"
                            4 -> "缺少导线数据"
                            5 -> "点云文件转换失败（PCD->LAS/MCP）"
                            6 -> "ZIP打包失败（机载日志）"
                            7 -> "未连接数据线"
                            8 -> "文件I/O错误（文件推送失败、路径获取失败）"
                            9 -> "删除失败（部分文件删除失败）"
                            else -> "未知原因"
                        }
                        ToastUtils.setResultToToast(
                            String.format(
                                "下载失败[%s](%s): %s",
                                fileName,
                                errorCode,
                                errorDes
                            )
                        )
                    }
                }
            }
        )
    }

    private fun updateEditUI(holder: ThisViewHolder) {
        if (!isEdit) {
            holder.cb_bg.visibility = View.GONE
            holder.cb_select.isChecked = false
        } else {
            holder.cb_bg.visibility = View.VISIBLE

            val adapterPosition = holder.adapterPosition
            if (adapterPosition != RecyclerView.NO_POSITION && adapterPosition < mDataList.size) {
                holder.cb_select.isChecked = mSelectFiles.contains(mDataList[adapterPosition].name)
            } else {
                holder.cb_select.isChecked = false
            }
        }
    }

    fun delete(check: Boolean = false): Boolean {
        if (check) {
            if (mSelectFiles.isEmpty()) {
                ToastUtils.setResultToToast("请选择需要删除的文件")
                return false
            }
            return true
        }

        val activity = App.getInstance().getCrtActivity()
        if (activity != null) {
            DataDialogUtil.showDataDialig(activity, "删除中")
        }

        val plReqFileControl = PlReqFileControl()
        plReqFileControl.type = PlReqFileControl.FILE_TYPE_POINT_CLOUD
        plReqFileControl.cmd = PlReqFileControl.CMD_DELETE
        plReqFileControl.param = getDangerousOffset()
        plReqFileControl.filename = PlUtil.toDotFormat(mSelectFiles)
        val content = JSON.toJSONString(plReqFileControl)
        PlManager.getInstance().send(AiriaCMDType.CMD_201.CMDType,
            content.toByteArray(Charsets.UTF_8),
            { plError: PlError ->
                if (plError !== PlError.SUC) {
                    activity?.runOnUiThread { DataDialogUtil.dismissDataDialog() }
                    ToastUtils.setResultToToast("删除失败: " + plError.description)
                }
                null
            },
            { s: String? ->
                mSelectFiles.forEach { selectItem ->
                    mDataList.removeIf { it.name == selectItem }
                }
                mSelectFiles.clear()
                activity?.runOnUiThread {
                    notifyDataSetChanged()
                    DataDialogUtil.dismissDataDialog()
                }
                ToastUtils.setResultToToast("删除成功")
                null
            })
        return true
    }

    fun generate() {
        if (mSelectFiles.isEmpty()) {
            ToastUtils.setResultToToast("请选择杆塔")
            return
        }
        if (!PlManager.getInstance().ready(false)) {
            ToastUtils.setResultToToast("盒子未连接")
            return;
        }
        val reqFileName = parseSelectedFile1(mSelectFiles)
        if (reqFileName == null) {
            ToastUtils.setResultToToast("请选择同一线路的杆塔")
            return
        }

        val plReqFileControl = PlReqFileControl()
        plReqFileControl.type = PlReqFileControl.FILE_TYPE_REPORT
        plReqFileControl.cmd = PlReqFileControl.CMD_START_DOWNLOAD
        plReqFileControl.param = getDangerousOffset()
        plReqFileControl.filename = reqFileName
        val content = JSON.toJSONString(plReqFileControl)

        PlManager.getInstance().send(
            AiriaCMDType.CMD_201.CMDType,
            content.toByteArray(Charsets.UTF_8),
            null,
            null
        );
        ToastUtils.setResultToToast("开始生成，预计时长20s");
    }

    private fun parseSelectedFile1(selectFiles: HashSet<String>): String? {
        val lineNameSet = selectFiles.map {
            val index = it.indexOf("_")
            val lineName = it.substring(0, index)
            lineName
        }.toSet()
        if (lineNameSet.size > 1) {
            return null
        }

        val tempLineName = lineNameSet.first()

        val resSb = StringBuilder()
        resSb.append(tempLineName)

        selectFiles.forEach {
            val index = it.indexOf("_")
            val towerName = it.substring(index + 1)
            resSb.append(",").append(towerName)
        }

        return resSb.toString()
    }


    /**
     * 格式：门口测试1线, 001_008,012,015_045
     */
    private fun parseSelectedFile(): String? {
        val lineNameSet = mSelectFiles.map {
            val index = it.indexOf("_")
            val lineName = it.substring(0, index)
            lineName
        }.toSet()
        if (lineNameSet.size > 1) {
            return null
        }

        val tempLineName = lineNameSet.first()

        val towerNameList = mSelectFiles.map {
            val index = it.indexOf("_")
            val towerName = it.substring(index + 1)
            if (towerName.startsWith("#")) {
                towerName.substring(1)
            } else {
                towerName
            }
        }
        val specialTowerNameList = towerNameList.filter {
            try {
                it.toInt()
                false
            } catch (e: Exception) {
                true
            }
        }
        val mResSb = StringBuilder()
        // 升序排列
        val normalTowerNameListRaw = towerNameList.filter { !specialTowerNameList.contains(it) }
        val normalTowerNameList = normalTowerNameListRaw.map { it.toInt() }.sorted()

        val normalTowerNameMap = HashMap<Int, String>(normalTowerNameList.size)
        for (i in 0 until normalTowerNameListRaw.size) {
            val item = normalTowerNameListRaw[i]
            normalTowerNameMap[item.toInt()] = item
        }

        var lstTowerNo = -1
        var lstTowerNoDes: String? = null
        var tempStartTowerNo = -1
        for (i in 0 until normalTowerNameList.size) {
            val item = normalTowerNameList[i]
            val itemDes = normalTowerNameMap[item]
            if (lstTowerNo < 0) {
                tempStartTowerNo = item
                mResSb.append(itemDes)
            } else {
                if (item == lstTowerNo + 1) {
                    // 连续
                    if (i == normalTowerNameList.size - 1) {
                        mResSb.append("_").append(itemDes)
                    }
                } else {
                    if (lstTowerNo == tempStartTowerNo) {
                        mResSb.append(",").append(itemDes)
                        tempStartTowerNo = item
                    } else {
                        mResSb.append("_").append(lstTowerNoDes)
                            .append(",").append(itemDes)
                        tempStartTowerNo = item
                    }
                }
            }
            lstTowerNo = item
            lstTowerNoDes = itemDes
        }

        for (item in specialTowerNameList) {
            if (mResSb.isEmpty()) {
                mResSb.append(item)
            } else {
                mResSb.append(",").append(item)
            }
        }
        return String.format("%s,%s", tempLineName, mResSb.toString())
    }


    fun selectAll() {
        mSelectFiles.clear()
        for (file in mDataList) {
            mSelectFiles.add(file.name)
        }
        notifyDataSetChanged()
    }

    fun getDangerousOffset(): Int {
        val config = SharedPreferencesUtil.getBarrierConfig()
        return config.getLevel1MaxOffset() / 100
    }

    class ThisViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val fly_line_name = itemView.findViewById<TextView>(R.id.fly_line_name)
        val fly_tower = itemView.findViewById<TextView>(R.id.fly_tower)
        val fly_first_time = itemView.findViewById<TextView>(R.id.fly_first_time)

        val btn_load_pdf_file = itemView.findViewById<TextView>(R.id.btn_load_pdf_file)
        val btn_load_point_file = itemView.findViewById<TextView>(R.id.btn_load_point_file)
        val btn_load_danger_point = itemView.findViewById<TextView>(R.id.btn_load_danger_point)
        val btn_load_mark_point = itemView.findViewById<TextView>(R.id.btn_load_mark_point)

        val cb_bg = itemView.findViewById<ViewGroup>(R.id.cb_bg)
        val cb_select = itemView.findViewById<CheckBox>(R.id.cb_select)
    }
}
