package com.airia.drone.m3

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.airia.drone.R

/**
 * 航迹列表适配器。
 *
 * 每个条目展示: 名称 / 点数+创建时间 / 详情·删除·执行 三个按钮。
 * 点击回调由 Activity 处理(弹窗确认、跳转详情、发起执行等)。
 */
class TrackAdapter(
    private val onDetail: (M3TrackProtocol.TrackItem) -> Unit,
    private val onDelete: (M3TrackProtocol.TrackItem) -> Unit,
    private val onExec: (M3TrackProtocol.TrackItem) -> Unit
) : RecyclerView.Adapter<TrackAdapter.VH>() {

    private val items = ArrayList<M3TrackProtocol.TrackItem>()

    fun submit(list: List<M3TrackProtocol.TrackItem>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_m3_track, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class VH(view: View) : RecyclerView.ViewHolder(view) {
        private val tvName: TextView = view.findViewById(R.id.tv_item_name)
        private val tvInfo: TextView = view.findViewById(R.id.tv_item_info)
        private val btnDetail: Button = view.findViewById(R.id.btn_item_detail)
        private val btnDelete: Button = view.findViewById(R.id.btn_item_delete)
        private val btnExec: Button = view.findViewById(R.id.btn_item_exec)

        fun bind(item: M3TrackProtocol.TrackItem) {
            tvName.text = item.name
            val ptsText = if (item.pointCount >= 0) "${item.pointCount} 点" else "损坏"
            val timeText = M3TrackProtocol.formatEpoch(item.createdAt)
            tvInfo.text = "$ptsText · $timeText"

            // 损坏的航迹禁用执行与详情, 只允许删除
            val sane = item.pointCount >= 0
            btnDetail.isEnabled = sane
            btnExec.isEnabled = sane
            btnDetail.alpha = if (sane) 1f else 0.4f
            btnExec.alpha = if (sane) 1f else 0.4f

            btnDetail.setOnClickListener { onDetail(item) }
            btnDelete.setOnClickListener { onDelete(item) }
            btnExec.setOnClickListener { onExec(item) }
        }
    }
}
