package com.airia.drone.payload.page.manage.adapter

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.airia.drone.R
import com.airia.drone.application.App
import com.airia.drone.openGL.PointCloudPlayActivity
import com.airia.drone.payload.core.PlReader
import com.airia.drone.payload.page.PDFReadActivity
import com.airia.drone.payload.view.ProgressDrawable
import com.fczw.aipatrol.util.ToastUtils
import com.tencent.mars.xlog.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.fczw.aipatrol.util.FileUtil
import com.airia.drone.payload.util.dialog.DataDialogUtil

class RcFileAdapter : RecyclerView.Adapter<RcFileAdapter.ViewHolder>() {
    companion object {
        private const val TAG = "RcFileAdapter"
    }

    var isEdit = false
        set(value) {
            mSelectFileList.clear()
            field = value
            notifyDataSetChanged()
        }

    private val mAllDataList = mutableListOf<File>()
    private val mDataList = mutableListOf<File>()
    private val mSelectFileList = HashSet<String>()

    private var pointCloudMode = true

    init {
        updateData()
    }

    @JvmOverloads
    fun updateData(lineName:String = "全部线路", sort:Int = 0) {
        mAllDataList.clear()

        try {
            val dirList = File(PlReader.getDirPath()).listFiles(File::isDirectory)
            dirList?.let {
                // 根据线路名称进行筛选
                val shouldFilter = !"全部线路".equals(lineName)
                val tempList: List<File>
                if (shouldFilter) {
                    tempList = it.filter { it.name.contains(lineName) }
                } else {
                    tempList = it.toList()
                }
                // 按照时间排序
                mAllDataList.addAll(tempList.sortedBy { it.lastModified() * (if (sort == 0) -1 else 1 ) })
            }
        } catch (e: Exception) {
            Log.i(TAG, "fetch data from rc error: %s", e?.localizedMessage)
        }

        mSelectFileList.clear()
        applyModeFilter()
    }


    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        return ViewHolder(LayoutInflater.from(parent.context).inflate(R.layout.new_fly_line, parent, false))
    }

    override fun getItemCount(): Int = mDataList.size

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = mDataList[position]
        val tempIndex = item.name.indexOf("_")
        if (tempIndex != -1) {
            holder.fly_line_name.text = item.name.substring(0, tempIndex)
            holder.fly_tower.text = item.name.substring(tempIndex + 1)
        }else{
            holder.fly_line_name.text = item.name
        }

        holder.btn_load_point_file.background = ProgressDrawable()
        holder.btn_load_pdf_file.background = ProgressDrawable()
        holder.btn_load_danger_point.background = ProgressDrawable()
        holder.btn_load_mark_point.background = ProgressDrawable()

        updateAllBtnAndTag(holder, item)
        updateModeUi(holder)

        updateEditUI(holder)

        if (mSelectFileList.contains(item.absolutePath)) {
            holder.cb_select.isChecked = true
        } else{
            holder.cb_select.isChecked = false
        }

        holder.btn_load_point_file.setOnClickListener { view ->
            val file = mDataList[position]

            when (view.tag) {
                LoadFileState.Complete -> {
                    val path = file.absolutePath + File.separator + file.name + PlReader.PCD_SUFFIX
                    if (File(path).length() > 0) {
                        PointCloudPlayActivity.start(holder.itemView.context, path)
                    } else {
                        ToastUtils.setResultToToast("空文件")
                    }
                }
                else -> {
                    ToastUtils.setResultToToast("无点云！")
                }
            }
        }
        holder.btn_load_point_file.setOnLongClickListener { view ->
            val file = mDataList[position]

            when (view.tag) {
                LoadFileState.Complete -> {
                    val path = file.absolutePath + File.separator + file.name + PlReader.PCD_SUFFIX
                    if (File(path).length() > 0) {
                        PointCloudPlayActivity.start(holder.itemView.context, path)
                    } else {
                        ToastUtils.setResultToToast("空文件")
                    }
                }
                else -> {
                    ToastUtils.setResultToToast("无点云！")
                }
            }
            true
        }

        holder.btn_load_pdf_file.setOnClickListener { view ->
            val file = mDataList[position]

            when (view.tag) {
                LoadFileState.Complete -> {
                    PDFReadActivity.start(holder.itemView.context, file.absolutePath + File.separator + file.name + ".pdf")
                }

                else -> {
                    ToastUtils.setResultToToast("暂无文档！")
                }
            }
        }

        holder.btn_load_danger_point.setOnClickListener { view ->
            val file = mDataList[position]
            val jsonFile = file.listFiles()?.find { it.name.endsWith(".json") }
            val activity = App.getInstance().crtActivity ?: return@setOnClickListener
            if (jsonFile != null && jsonFile.exists()) {
                showJsonInDialog(jsonFile.absolutePath, activity)
            } else {
                ToastUtils.setResultToToast("暂无危险点数据！")
            }
        }

        holder.btn_load_mark_point.setOnClickListener { view ->
            val file = mDataList[position]
            val htmlFile = file.listFiles()?.find { it.name.endsWith(".html") }
            val activity = App.getInstance().crtActivity ?: return@setOnClickListener
            if (htmlFile != null && htmlFile.exists()) {
                showHtmlInDialog(htmlFile.absolutePath, activity)
            } else {
                ToastUtils.setResultToToast("暂无标记点云数据！")
            }
        }

        holder.cb_bg.setOnClickListener {
            val file = mDataList[position]
            val checkedPrefer = !holder.cb_select.isChecked
            holder.cb_select.isChecked = checkedPrefer

            if (checkedPrefer) {
                mSelectFileList.add(file.absolutePath)
            } else {
                mSelectFileList.remove(file.absolutePath)
            }
        }
    }

    fun setPointCloudMode(pointCloudModePreferred: Boolean) {
        if (pointCloudMode == pointCloudModePreferred) {
            return
        }
        pointCloudMode = pointCloudModePreferred
        mSelectFileList.clear()
        applyModeFilter()
    }

    fun getTotalCount(): Int = mDataList.size

    fun getDownloadedCount(pointCloudMode: Boolean): Int {
        var count = 0
        for (dir in mDataList) {
            val downloaded = if (pointCloudMode) {
                File(dir, dir.name + PlReader.PCD_SUFFIX).exists()/* || File(dir, dir.name + ".html").exists()*/
            } else {
                File(dir, dir.name + ".pdf").exists()/* || File(dir, dir.name + "_detail.json").exists() || File(dir, dir.name + ".json").exists()*/
            }
            if (downloaded) {
                count++
            }
        }
        return count
    }

    private fun updateModeUi(holder: ViewHolder) {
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


    private fun updateEditUI(holder: ViewHolder) {
        if (!isEdit) {
            holder.cb_bg.visibility = View.GONE
            holder.cb_select.isChecked = false
        } else {
            holder.cb_bg.visibility = View.VISIBLE
        }
    }

    fun delete(check: Boolean = false): Boolean {
        if (check) {
            if (mSelectFileList.isEmpty()) {
                ToastUtils.setResultToToast("请选择需要删除的文件");
                return false;
            }
            return true
        }
        val showProgress = (mSelectFileList.size > 20)
        val activity = App.getInstance().getCrtActivity()
        if (showProgress) {
            activity?.let { DataDialogUtil.showDataDialig(it, "删除中"); }
        }
        mSelectFileList.forEach {
            mAllDataList.remove(File(it))
            mDataList.remove(File(it))
            FileUtil.deletePath(it)
        }
        mSelectFileList.clear()
        if (showProgress) {
            activity?.let { DataDialogUtil.dismissDataDialog(); }
        }
        notifyDataSetChanged()
        ToastUtils.setResultToToast("删除成功");
        return true;
    }

    fun selectAll() {
        mSelectFileList.clear()
        for (file in mDataList){
            mSelectFileList.add(file.absolutePath)
        }
        notifyDataSetChanged()
    }

    private fun applyModeFilter() {
        mDataList.clear()
        mDataList.addAll(mAllDataList.filter { shouldDisplayInCurrentMode(it) })
        notifyDataSetChanged()
    }

    private fun shouldDisplayInCurrentMode(dir: File): Boolean {
        return if (pointCloudMode) {
            File(dir, dir.name + PlReader.PCD_SUFFIX).exists()/* || File(dir, dir.name + ".html").exists()*/
        } else {
            File(dir, dir.name + ".pdf").exists()
                /*|| File(dir, dir.name + "_detail.json").exists()
                || File(dir, dir.name + ".json").exists()*/
        }
    }

    private fun updateAllBtnAndTag(holder: ViewHolder, lineFile: File) {
        val lastModified = lineFile.lastModified()
        val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
        holder.fly_first_time.text = dateFormat.format(Date(lastModified))
        updateBtnTag(holder.btn_load_point_file, lineFile.name + PlReader.PCD_SUFFIX, lineFile)
        updatePointBtnUI(holder.btn_load_point_file)
        applyActionStyle(holder.btn_load_point_file)
        updateBtnTag(holder.btn_load_pdf_file, lineFile.name + ".pdf", lineFile)
        updatePdfBtnUI(holder.btn_load_pdf_file)
        applyActionStyle(holder.btn_load_pdf_file)
        
        updateBtnTag(holder.btn_load_danger_point, lineFile.name + "_detail.json", lineFile)
        if (holder.btn_load_danger_point.tag == LoadFileState.Cancel) {
            updateBtnTag(holder.btn_load_danger_point, lineFile.name + ".json", lineFile)
        }
        updateDangerBtnUI(holder.btn_load_danger_point)
        applyActionStyle(holder.btn_load_danger_point)
        
        updateBtnTag(holder.btn_load_mark_point, lineFile.name + ".html", lineFile)
        updateMarkBtnUI(holder.btn_load_mark_point)
        applyActionStyle(holder.btn_load_mark_point)
    }

    private fun updateDangerBtnUI(btn: TextView) {
        when (btn.tag) {
            LoadFileState.Cancel -> {
                btn.text = "无危险点"
            }
            LoadFileState.Complete -> {
                btn.text = "查看危险点"
            }
        }
    }

    private fun updateMarkBtnUI(btn: TextView) {
        when (btn.tag) {
            LoadFileState.Cancel -> {
                btn.text = "无标记点云"
            }
            LoadFileState.Complete -> {
                btn.text = "查看标记点云"
            }
        }
    }


    private fun updatePdfBtnUI(btn: TextView) {
        when (btn.tag) {
            LoadFileState.Cancel -> {
                btn.text = "无报告"
            }
            LoadFileState.Complete -> {
                btn.text = "查看报告"
            }
        }
    }

    private fun updatePointBtnUI(btn: TextView) {
        when (btn.tag) {
            LoadFileState.Cancel -> {
                btn.text = "无点云"
            }
            LoadFileState.Complete -> {
                btn.text = "查看点云"
            }
        }
    }

    private fun applyActionStyle(btn: TextView) {
        val drawable = btn.background as? ProgressDrawable ?: return
        val text = btn.text?.toString() ?: ""
        val ctx = btn.context

        val (bgColor, textColor) = when {
            text.startsWith("无") -> ctx.getColor(R.color.color_btn_unable) to ctx.getColor(R.color.btn_gray_txt_color)
            text.startsWith("查看") -> ctx.getColor(R.color.btn_blue) to Color.WHITE
            text.startsWith("下载") -> ctx.getColor(R.color.jungle_green) to Color.WHITE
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

    private fun updateBtnTag(btn: View, taskName: String, lineFile: File) {
        btn.tag = LoadFileState.Cancel
        if (File(lineFile, taskName).exists()) {
            btn.tag = LoadFileState.Complete
            return
        }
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

    private fun showHtmlInDialog(filePath: String, context: android.content.Context) {
        PointCloudPlayActivity.start(context, filePath, true)
    }

    class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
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


    enum class LoadFileState() {
        Complete,
        Cancel
    }
}
