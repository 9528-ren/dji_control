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
    // 预热单独一色(蓝): 管道已建好但数据面未通, 与"连接中"是不同阶段。
    // 原来两者同色同橙, 用户分不清是在找载荷还是在等预热。
    private val colorWarming = Color.parseColor("#1A6FB5")

    /** 预热开始时刻, 用于显示已等待秒数。0 表示不在预热。 */
    @Volatile private var warmStartMs = 0L

    /** 预热进度刷新: 每秒更新一次文案, 让用户看到"还在动、还要等多久"。 */
    private val tick = object : Runnable {
        override fun run() {
            if (warmStartMs == 0L) return
            renderWarm()
            postDelayed(this, 1000L)
        }
    }

    private val listener = object : StatusListener {
        override fun onStatusChanged(state: ConnState, detail: String) {
            post {
                removeCallbacks(tick)
                if (state == ConnState.WARMING_UP) {
                    if (warmStartMs == 0L) warmStartMs = System.currentTimeMillis()
                    renderWarm()
                    postDelayed(tick, 1000L)
                } else {
                    warmStartMs = 0L
                    render(state)
                }
            }
        }
    }

    /**
     * 紧凑模式: 供主页右侧窄图标栏(50dp)使用。
     * 宽模式下 minWidth=96dp 会撑破 50dp 的格子把整排图标挤变形, 故按容器宽度切换。
     */
    private var compact = false

    init {
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        paint.isFakeBoldText = true
        // 宽度 <= 64dp 视为窄栏: 去掉 minWidth 与横向 padding, 允许两行短文案。
        // layoutParams 在 init 阶段可能尚未就绪, 故在 onMeasure 里再判一次。
        applyMode(false)
        render(ConnState.DISCONNECTED)
        setOnClickListener {
            // 已在控制页时不再跳转: 否则会重建当前页面, 打断正在进行的操作
            // (本控件也放在控制页顶部栏, 那里点击只当作状态提示)。
            if (context is M3WidgetControlActivity) return@setOnClickListener
            try {
                context.startActivity(Intent(context, M3WidgetControlActivity::class.java))
            } catch (e: Throwable) {
                // 布局预览期或上下文异常时不应崩溃
            }
        }
    }

    private fun applyMode(isCompact: Boolean) {
        if (compact == isCompact) return
        compact = isCompact
        if (isCompact) {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
            setPadding(dp(2), 0, dp(2), 0)
            minWidth = 0
            minimumHeight = 0
            isSingleLine = false
            maxLines = 2
            setLineSpacing(0f, 0.9f)
        } else {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            val padH = dp(10)
            setPadding(padH, 0, padH, 0)
            minWidth = dp(96)
            minimumHeight = dp(30)
            isSingleLine = true
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        if (w in 1..dp(64)) {
            val was = compact
            applyMode(true)
            // 模式变了要重算文案, 否则还留着宽模式的长串
            if (!was) renderCurrent()
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    /** 记住最近状态, 供模式切换时重绘。 */
    private var lastState: ConnState = ConnState.DISCONNECTED

    private fun renderCurrent() {
        if (warmStartMs != 0L) renderWarm() else render(lastState)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        M3WidgetController.registerStatusListener(listener, true)
    }

    override fun onDetachedFromWindow() {
        // 必须停掉每秒刷新, 否则视图离开窗口后 Runnable 仍持有它 -> 泄漏
        removeCallbacks(tick)
        warmStartMs = 0L
        M3WidgetController.registerStatusListener(listener, false)
        super.onDetachedFromWindow()
    }

    private fun paintBg(color: Int) {
        background = GradientDrawable().apply {
            cornerRadius = dp(6).toFloat()
            setColor(color)
        }
    }

    /**
     * 预热态单独渲染: 显示已等待秒数与预计总时长。
     * 预热实测约 24 秒(MOP RELIABLE 通道首次写入的建链协商), 期间点按钮无反应属正常。
     * 不显示进度的话, 用户会以为卡死而反复点击。
     */
    private fun renderWarm() {
        lastState = ConnState.WARMING_UP
        paintBg(colorWarming)
        val sec = ((System.currentTimeMillis() - warmStartMs) / 1000L).toInt()
        text = if (compact) {
            "预热\n${sec}s"
        } else {
            if (sec <= 26) "妙算3 预热 ${sec}s/25s" else "妙算3 预热 ${sec}s(偏慢)"
        }
    }

    private fun render(state: ConnState) {
        lastState = state
        val color = when (state) {
            ConnState.CONNECTED -> colorConnected
            ConnState.WARMING_UP -> colorWarming
            ConnState.CONNECTING -> colorConnecting
            ConnState.DISCONNECTED -> colorDisconnected
        }
        paintBg(color)
        // 窄栏用两行短文案: 50dp 放不下"妙算3 已连接", 强塞会被截断成看不出状态。
        text = if (compact) {
            when (state) {
                ConnState.CONNECTED -> "妙算\n已连"
                ConnState.WARMING_UP -> "妙算\n预热"
                ConnState.CONNECTING -> "妙算\n连接"
                ConnState.DISCONNECTED -> "妙算\n未连"
            }
        } else {
            when (state) {
                ConnState.CONNECTED -> "妙算3 已连接"
                ConnState.WARMING_UP -> "妙算3 预热中"
                ConnState.CONNECTING -> "妙算3 连接中"
                ConnState.DISCONNECTED -> "妙算3 未连接"
            }
        }
    }

    private fun dp(v: Int): Int =
        (v * resources.displayMetrics.density + 0.5f).toInt()
}
