package com.airia.drone.m3

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import androidx.appcompat.widget.AppCompatTextView
import com.airia.drone.m3.M3WidgetController.ConnState
import com.airia.drone.m3.M3WidgetController.StatusListener

/**
 * 主界面上的「妙算3 控件」入口按钮, 同时充当 MOP 连接状态指示灯。
 *
 * 设计要点: 自行注册/注销状态监听(onAttachedToWindow / onDetachedFromWindow),
 * 因此 MainActivity 无需新增任何生命周期代码 —— 只要在布局里放置本控件即可。
 * 参考同目录 PlStatusWidget1 的做法。
 *
 * 颜色语义与妙算3控制页顶部横幅一致:
 *   红 = 未连接, 橙 = 连接中, 绿 = 已连接
 */
class M3EntryStatusView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : AppCompatTextView(context, attrs, defStyleAttr) {

    private val colorDisconnected = Color.parseColor("#C5221F")
    private val colorConnecting = Color.parseColor("#B06000")
    private val colorConnected = Color.parseColor("#137333")

    private val listener = object : StatusListener {
        override fun onStatusChanged(state: ConnState, detail: String) {
            render(state)
        }
    }

    init {
        gravity = Gravity.CENTER
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        setTextColor(Color.WHITE)
        paint.isFakeBoldText = true
        val padH = dp(10)
        setPadding(padH, 0, padH, 0)
        minWidth = dp(96)
        minimumHeight = dp(30)
        isSingleLine = true
        render(ConnState.DISCONNECTED)
        setOnClickListener {
            try {
                context.startActivity(Intent(context, M3WidgetControlActivity::class.java))
            } catch (e: Throwable) {
                // 布局预览期或上下文异常时不应崩溃
            }
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        M3WidgetController.registerStatusListener(listener, true)
    }

    override fun onDetachedFromWindow() {
        M3WidgetController.registerStatusListener(listener, false)
        super.onDetachedFromWindow()
    }

    private fun render(state: ConnState) {
        val color = when (state) {
            ConnState.CONNECTED -> colorConnected
            ConnState.WARMING_UP -> colorConnecting
            ConnState.CONNECTING -> colorConnecting
            ConnState.DISCONNECTED -> colorDisconnected
        }
        background = GradientDrawable().apply {
            cornerRadius = dp(6).toFloat()
            setColor(color)
        }
        text = when (state) {
            ConnState.CONNECTED -> "妙算3 已连接"
            ConnState.WARMING_UP -> "妙算3 预热中"
            ConnState.CONNECTING -> "妙算3 连接中"
            ConnState.DISCONNECTED -> "妙算3 未连接"
        }
    }

    private fun dp(v: Int): Int =
        (v * resources.displayMetrics.density + 0.5f).toInt()
}
