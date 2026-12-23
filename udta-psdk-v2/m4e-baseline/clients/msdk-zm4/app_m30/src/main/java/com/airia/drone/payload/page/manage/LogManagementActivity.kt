package com.airia.drone.payload.page.manage

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.ListView
import android.widget.CheckBox
import android.widget.LinearLayout
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.appcompat.app.AlertDialog
import com.airia.drone.R
import com.airia.drone.ui.activity.BaseActivity
import com.alibaba.fastjson.JSON
import com.airia.drone.payload.core.PlManager
import com.airia.drone.payload.data.AiriaCMDType
import com.airia.drone.payload.data.PlError
import com.airia.drone.payload.data.PlReqFileControl
import com.airia.drone.payload.data.PlReqLogLineInfo
import com.airia.drone.payload.data.PlReqLogTowerInfo
import com.airia.drone.payload.data.PlRespLogLineInfo
import com.airia.drone.payload.data.PlRespLogTowerInfo
import com.fczw.aipatrol.util.ToastUtils

class LogManagementActivity : BaseActivity() {

    private lateinit var lineListView: ListView
    private lateinit var towerRecyclerView: RecyclerView
    private var lineAdapter: ArrayAdapter<String>? = null
    private var towerAdapter: TowerAdapter? = null

    private var currentLineResponse: PlRespLogLineInfo? = null
    private var currentTowerResponse: PlRespLogTowerInfo? = null

    private var selectedLinePosition = -1

    companion object {
        fun start(context: Context) {
            context.startActivity(Intent(context, LogManagementActivity::class.java))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_log_management)

        // 初始化视图
        lineListView = findViewById(R.id.log_line_list)
        towerRecyclerView = findViewById(R.id.log_tower_list)

        findViewById<View>(R.id.log_back).setOnClickListener {
            finish()
        }

        // 初始化 RecyclerView
        towerRecyclerView.layoutManager = LinearLayoutManager(this)
        towerAdapter = TowerAdapter(mutableListOf()) { towerName ->
            showTowerOptions(towerName)
        }
        towerRecyclerView.adapter = towerAdapter

        // 初始化列表适配器
        lineAdapter = object : ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, mutableListOf<String>()) {
            override fun getView(position: Int, convertView: View?, parent: android.view.ViewGroup): View {
                val view = super.getView(position, convertView, parent)
                if (position == selectedLinePosition) {
                    view.setBackgroundColor(android.graphics.Color.parseColor("#D0E8FF")) // 浅蓝色背景
                } else {
                    view.setBackgroundColor(android.graphics.Color.WHITE)
                }
                return view
            }
        }
        lineListView.adapter = lineAdapter

        // 设置线路列表点击监听
        lineListView.setOnItemClickListener { _, _, position, _ ->
            selectedLinePosition = position
            lineAdapter?.notifyDataSetChanged()
            if (currentLineResponse?.list != null && position < currentLineResponse!!.list!!.size) {
                val selectedLine = currentLineResponse!!.list!![position].name ?: ""
                requestTowerList(selectedLine)
            }
        }

        // 加载线路列表
        loadLineList()
    }

    /**
     * 加载线路列表
     */
    private fun loadLineList() {
        if (!PlManager.getInstance().ready(false)) {
            ToastUtils.setResultToToast("盒子未连接")
            return
        }

        val lineRequest = PlReqLogLineInfo()
        lineRequest.p_num = 0
        lineRequest.p_size = 10
        lineRequest.keyword = ""
        lineRequest.time_span = ""

        val lineRequestContent = JSON.toJSONString(lineRequest)
        PlManager.getInstance().send(
            AiriaCMDType.CMD_901.CMDType,
            lineRequestContent.toByteArray(Charsets.UTF_8),
            { plError ->
                if (plError != PlError.SUC) {
                    runOnUiThread {
                        ToastUtils.setResultToToast(plError.description)
                    }
                }
            },
            { lineResponseContent ->
                val lineResponse = JSON.parseObject(lineResponseContent, PlRespLogLineInfo::class.java)
                if (lineResponse != null && lineResponse.ret == 0 && lineResponse.list != null) {
                    currentLineResponse = lineResponse
                    val lineNames = mutableListOf<String>()
                    for (line in lineResponse.list!!) {
                        lineNames.add(line.name ?: "")
                    }
                    runOnUiThread {
                        lineAdapter?.clear()
                        lineAdapter?.addAll(lineNames)
                        lineAdapter?.notifyDataSetChanged()
                    }
                } else {
                    runOnUiThread {
                        ToastUtils.setResultToToast("获取线路列表失败")
                    }
                }
            }
        )
    }

    /**
     * 请求杆塔列表
     */
    private fun requestTowerList(lineName: String) {
        val towerRequest = PlReqLogTowerInfo()
        towerRequest.p_num = 0
        towerRequest.p_size = 10
        towerRequest.line_name = lineName
        towerRequest.keyword = ""
        towerRequest.time_span = ""

        val towerRequestContent = JSON.toJSONString(towerRequest)
        PlManager.getInstance().send(
            AiriaCMDType.CMD_902.CMDType,
            towerRequestContent.toByteArray(Charsets.UTF_8),
            { plError ->
                if (plError != PlError.SUC) {
                    runOnUiThread {
                        ToastUtils.setResultToToast(plError.description)
                    }
                }
            },
            { towerResponseContent ->
                val towerResponse = JSON.parseObject(towerResponseContent, PlRespLogTowerInfo::class.java)
                if (towerResponse != null && towerResponse.ret == 0 && towerResponse.list != null) {
                    currentTowerResponse = towerResponse
                    val towerNames = mutableListOf<String>()
                    for (tower in towerResponse.list!!) {
                        towerNames.add(tower.name ?: "")
                    }
                    runOnUiThread {
                        towerAdapter?.updateData(towerNames)
                    }
                } else {
                    runOnUiThread {
                        ToastUtils.setResultToToast("获取杆塔列表失败")
                    }
                }
            }
        )
    }

    /**
     * 下载日志
     */
    private fun initiateLogDownload(towerName: String, param: Int) {
        val plReqFileControl = PlReqFileControl()
        plReqFileControl.type = PlReqFileControl.FILE_TYPE_LOG
        plReqFileControl.cmd = PlReqFileControl.CMD_START_DOWNLOAD
        plReqFileControl.param = param
        plReqFileControl.filename = towerName

        val content = JSON.toJSONString(plReqFileControl)
        PlManager.getInstance().send(
            AiriaCMDType.CMD_201.CMDType,
            content.toByteArray(Charsets.UTF_8),
            { plError ->
                if (plError != PlError.SUC) {
                    runOnUiThread {
                        ToastUtils.setResultToToast(plError.description)
                    }
                }
            },
            { downloadResponseContent ->
                runOnUiThread {
                    ToastUtils.setResultToToast("开始下载日志: $towerName")
                }
            }
        )
    }
    private fun initiateLogDelete(towerName: String, param: Int) {
        val plReqFileControl = PlReqFileControl()
        plReqFileControl.type = PlReqFileControl.FILE_TYPE_LOG
        plReqFileControl.cmd = PlReqFileControl.CMD_DELETE
        plReqFileControl.param = param
        plReqFileControl.filename = towerName

        val content = JSON.toJSONString(plReqFileControl)
        PlManager.getInstance().send(
            AiriaCMDType.CMD_201.CMDType,
            content.toByteArray(Charsets.UTF_8),
            { plError ->
                if (plError != PlError.SUC) {
                    runOnUiThread {
                        ToastUtils.setResultToToast(plError.description)
                    }
                }
            },
            { deleteResponseContent ->
                runOnUiThread {
                    ToastUtils.setResultToToast("删除日志: $towerName")
                }
            }
        )
    }
    private fun showTowerOptions(towerName: String) {
        val selectedLineName = if (selectedLinePosition >= 0 && currentLineResponse?.list != null && selectedLinePosition < currentLineResponse!!.list!!.size) {
            currentLineResponse!!.list!![selectedLinePosition].name ?: ""
        } else {
            ""
        }

        if (selectedLineName.isEmpty()) {
            ToastUtils.setResultToToast("请先选择线路")
            return
        }
        val fullTowerName = selectedLineName + "_" + towerName

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 30, 40, 10)
        }
        val checkBox = CheckBox(this).apply {
            text = "包含bag包"
            isChecked = true
        }
        container.addView(checkBox)
        AlertDialog.Builder(this)
            .setTitle(fullTowerName)
            .setView(container)
            .setPositiveButton("下载") { _, _ ->
                val param = if (checkBox.isChecked) 1 else 0
                initiateLogDownload(fullTowerName, param)
            }
            .setNeutralButton("删除") { _, _ ->
                val param = if (checkBox.isChecked) 1 else 0
                initiateLogDelete(fullTowerName, param)
            }
            .setNegativeButton("取消", null)
            .show()
    }
}

/**
 * 杆塔列表适配器
 */
class TowerAdapter(
    private val towerList: MutableList<String>,
    private val onItemClick: (String) -> Unit
) : RecyclerView.Adapter<TowerAdapter.ViewHolder>() {

    inner class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val towerNameView: android.widget.TextView = itemView as android.widget.TextView

        fun bind(towerName: String) {
            towerNameView.text = towerName
            itemView.setOnClickListener {
                onItemClick(towerName)
            }
        }
    }

    override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): ViewHolder {
        val textView = android.widget.TextView(parent.context).apply {
            layoutParams = android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setPadding(20, 20, 20, 20)
            textSize = 14f
            setTextColor(android.graphics.Color.parseColor("#252524"))
        }
        return ViewHolder(textView)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(towerList[position])
    }

    override fun getItemCount(): Int = towerList.size

    fun updateData(newList: List<String>) {
        towerList.clear()
        towerList.addAll(newList)
        notifyDataSetChanged()
    }
}
