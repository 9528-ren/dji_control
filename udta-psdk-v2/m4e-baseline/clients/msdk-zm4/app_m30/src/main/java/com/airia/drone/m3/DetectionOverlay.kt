package com.airia.drone.m3

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import java.util.concurrent.atomic.AtomicReference

/**
 * 检测框叠加层: 盖在 FPVWidget 之上, 把载荷经 MOP 送来的目标框画出来。
 *
 * ## 为什么自己画而不用 DjiLiveview_SendAiMetaToPilot
 * 官方 AI 标签推送要求应用以 DPK 方式启动才生效, 而本程序是直接跑 bin;
 * 且实测相关 Liveview 调用会阻塞载荷初始化。故改为载荷只送坐标, App 自绘。
 *
 * ## 坐标换算(最容易画歪的地方)
 * 载荷送的是**归一化到 0~10000 的中心式坐标**(cx,cy,w,h), 基准是它收到的
 * 解码帧尺寸(fw,fh), 与 App 显示分辨率无关。这里要两步换算:
 *  1. 归一化 -> 帧内像素;
 *  2. 帧内像素 -> View 坐标。第 2 步必须考虑**画面在 View 里的实际摆放**:
 *     FPV 通常保持宽高比居中(letterbox), 上下或左右有黑边。若直接按 View
 *     宽高缩放, 框会整体偏移/拉伸。故按 min(scaleX,scaleY) 取等比缩放,
 *     再补上居中偏移。
 *
 * ## 线程
 * DET 行由 MOP 收包线程解析后调用 [update], 用 AtomicReference 整体替换快照,
 * onDraw 只读 —— 不加锁, 避免绘制线程被收包线程阻塞。
 */
// 必须是 public: M3WidgetController 的公开监听接口暴露了 Snapshot 类型,
// internal 会导致 "public function exposes its internal parameter type" 编译错误。
class DetectionOverlay @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    /** 单个框: 归一化中心式坐标(0~10000) + 类型 + 置信度百分比。
     *  [id]/[coco] 仅 VDET(跟踪流)有值: id 是跨帧目标号, coco=true 表示 type 为
     *  COCO 类号(0=人,28=箱), 与 DET 的 DJI 类型(0=Car,3=Person)是两套语义。 */
    data class Box(
        val type: Int,
        val cx: Int,
        val cy: Int,
        val w: Int,
        val h: Int,
        val conf: Int,
        val id: Long = 0L,
        val coco: Boolean = false
    )

    /** 一帧快照。fw/fh 是载荷解码帧尺寸, 用于宽高比换算。
     *  [epoch] 仅 VDET 有值: 检测流代号, 点选换目标时随框一起传给跟踪页。 */
    data class Snapshot(
        val frameId: Long,
        val fw: Int,
        val fh: Int,
        val boxes: List<Box>,
        val atMs: Long,
        val epoch: Long = 0L,
        val nativeSelected: Long? = null
    )

    private val snap = AtomicReference<Snapshot?>(null)

    /** 超过这个时间没新帧就清框, 避免检测停了框还留在画面上。 */
    private val staleMs = 1200L

    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f
        color = Color.rgb(81, 214, 156)
    }
    private val labelBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(190, 8, 14, 22)
    }
    private val labelText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 26f
        isFakeBoldText = true
    }
    private val rect = RectF()

    /**
     * 是否显示框。默认开。
     * 不能叫 enabled: View 已有 setEnabled(boolean), Kotlin 属性会生成同签名
     * 方法导致 "Accidental override" 编译错误。
     */
    @Volatile var drawEnabled = true

    init {
        // 不拦截触摸: 下层 FPV 与按钮仍需正常响应
        isClickable = false
        isFocusable = false
    }

    /** 类型 -> 显示名与颜色。DET 用 DJI 类型(VisionLabels), VDET 用 COCO 类号。 */
    private fun labelOf(b: Box): String = if (b.coco) {
        VisualFollowProtocol.label(b.type)
    } else when (b.type) {
        0 -> "Car"
        1 -> "Truck"
        2 -> "Bus"
        3 -> "Person"
        4 -> "Bicycle"
        5 -> "无人机"
        else -> "Obj${b.type}"
    }

    private fun colorOf(b: Box): Int = if (b.coco) when (b.type) {
        0 -> Color.rgb(255, 92, 92)      // 人 红
        28 -> Color.rgb(255, 214, 0)     // 箱子 黄
        2 -> Color.rgb(81, 214, 156)     // 汽车 绿
        5, 7 -> Color.rgb(255, 176, 32)  // 公交/卡车 橙
        else -> Color.rgb(120, 190, 255)
    } else when (b.type) {
        3 -> Color.rgb(255, 92, 92)      // Person 用红色, 本次重点目标
        0 -> Color.rgb(81, 214, 156)     // Car 绿
        1, 2 -> Color.rgb(255, 176, 32)  // Truck/Bus 橙
        else -> Color.rgb(120, 190, 255)
    }

    /**
     * 超时主动清框任务。
     *
     * 原实现只在 onDraw 里惰性判断过期: 但本 View 是静态叠加层, 没有新帧
     * 触发 postInvalidate 时 onDraw 根本不会跑 —— 检测一停(关开关/载荷停发/
     * 链路断), 旧红框就永远留在画面上。改为收到帧时排一个超时任务, 到点主动
     * clear() 并重绘, 不依赖下一次绘制。
     */
    private val staleClear = Runnable {
        val s = snap.get() ?: return@Runnable
        if (System.currentTimeMillis() - s.atMs >= staleMs) clear()
    }

    /** 收包线程调用: 整体替换快照并请求重绘。 */
    fun update(s: Snapshot) {
        snap.set(s)
        removeCallbacks(staleClear)
        postDelayed(staleClear, staleMs + 80L)
        postInvalidate()
    }

    fun clear() {
        removeCallbacks(staleClear)
        snap.set(null)
        postInvalidate()
    }

    /** 点中可跟踪目标时，交给当前页面处理。 */
    var onBoxTap: ((Box, Snapshot) -> Unit)? = null
    private var downBox: Box? = null
    private var downX = 0f
    private var downY = 0f

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val cb = onBoxTap ?: return false
        if (!drawEnabled) return false
        val s = snap.get() ?: return false
        if (System.currentTimeMillis() - s.atMs > staleMs) return false
        when (e.action) {
            MotionEvent.ACTION_DOWN -> {
                val hit = hitBox(s, e.x, e.y) ?: return false
                downBox = hit; downX = e.x; downY = e.y
                return true
            }
            MotionEvent.ACTION_UP -> {
                val hit = downBox ?: return false
                downBox = null
                if (kotlin.math.abs(e.x - downX) > 24f || kotlin.math.abs(e.y - downY) > 24f) return true
                performClick()
                cb(hit, s)
                return true
            }
            MotionEvent.ACTION_CANCEL -> { downBox = null; return true }
        }
        return downBox != null
    }

    override fun performClick(): Boolean { super.performClick(); return true }

    /** 与 onDraw 同一套 letterbox 换算; 重叠时取最小框(与跟踪页 hit 语义一致)。 */
    private fun hitBox(s: Snapshot, x: Float, y: Float): Box? {
        if (s.fw <= 0 || s.fh <= 0 || width <= 0 || height <= 0) return null
        val scale = minOf(width.toFloat() / s.fw, height.toFloat() / s.fh)
        val drawW = s.fw * scale
        val drawH = s.fh * scale
        val offX = (width - drawW) / 2f
        val offY = (height - drawH) / 2f
        var best: Box? = null
        var bestArea = Float.MAX_VALUE
        for (b in s.boxes) {
            if (!b.coco || b.id <= 0) continue
            val selectable = if (s.nativeSelected == null) b.type == 0
                else s.nativeSelected == 0L && b.type in setOf(0, 2, 5, 7, 80)
            if (!selectable) continue
            val cx = b.cx / 10000f * s.fw * scale + offX
            val cy = b.cy / 10000f * s.fh * scale + offY
            val bw = b.w / 10000f * s.fw * scale
            val bh = b.h / 10000f * s.fh * scale
            if (x >= cx - bw / 2f && x <= cx + bw / 2f && y >= cy - bh / 2f && y <= cy + bh / 2f) {
                val area = bw * bh
                if (area < bestArea) { bestArea = area; best = b }
            }
        }
        return best
    }

    override fun onDetachedFromWindow() {
        // 视图离开窗口必须停掉超时任务, 否则 Runnable 持有 View 造成泄漏。
        removeCallbacks(staleClear)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!drawEnabled) return
        val s = snap.get() ?: return
        if (s.fw <= 0 || s.fh <= 0) return
        val now = System.currentTimeMillis()
        if (now - s.atMs > staleMs) {
            // 帧过期: 清掉并不再画, 否则画面动了框还钉在老位置
            snap.set(null)
            return
        }
        if (s.boxes.isEmpty()) return

        val vw = width.toFloat()
        val vh = height.toFloat()
        if (vw <= 0f || vh <= 0f) return

        // letterbox 反算: 等比缩放 + 居中偏移
        val scale = minOf(vw / s.fw, vh / s.fh)
        val drawW = s.fw * scale
        val drawH = s.fh * scale
        val offX = (vw - drawW) / 2f
        val offY = (vh - drawH) / 2f

        for (b in s.boxes) {
            // 归一化(0~10000) -> 帧内像素 -> View 坐标
            val cx = b.cx / 10000f * s.fw * scale + offX
            val cy = b.cy / 10000f * s.fh * scale + offY
            val bw = b.w / 10000f * s.fw * scale
            val bh = b.h / 10000f * s.fh * scale
            if (bw <= 1f || bh <= 1f) continue

            rect.set(cx - bw / 2f, cy - bh / 2f, cx + bw / 2f, cy + bh / 2f)
            stroke.color = colorOf(b)
            canvas.drawRect(rect, stroke)

            val text = if (b.coco && b.id > 0) "${labelOf(b)} #${b.id} ${b.conf}%"
            else "${labelOf(b)} ${b.conf}%"
            val tw = labelText.measureText(text)
            val th = 30f
            // 标签放框上方; 贴顶时改放框内, 避免画到 View 外面看不见
            var ty = rect.top - 4f
            if (ty - th < 0f) ty = rect.top + th + 4f
            canvas.drawRect(rect.left, ty - th, rect.left + tw + 10f, ty, labelBg)
            canvas.drawText(text, rect.left + 5f, ty - 7f, labelText)
        }
    }

    companion object {
        /**
         * 解析载荷的 DET 行。
         * 格式: DET,<frameId>,<fw>,<fh>,<n>[,<type>,<cx>,<cy>,<w>,<h>,<conf>]...
         * 字段数不足或非法一律返回 null(丢弃), 不做部分解析 —— 半个快照会画出错框。
         */
        fun parse(line: String): Snapshot? {
            if (!line.startsWith("DET,")) return null
            val f = line.split(",")
            if (f.size < 5) return null
            val fid = f[1].trim().toLongOrNull() ?: return null
            val fw = f[2].trim().toIntOrNull() ?: return null
            val fh = f[3].trim().toIntOrNull() ?: return null
            val n = f[4].trim().toIntOrNull() ?: return null
            if (n < 0 || fw <= 0 || fh <= 0) return null
            if (f.size < 5 + n * 6) return null
            val boxes = ArrayList<Box>(n)
            for (i in 0 until n) {
                val o = 5 + i * 6
                val t = f[o].trim().toIntOrNull() ?: return null
                val cx = f[o + 1].trim().toIntOrNull() ?: return null
                val cy = f[o + 2].trim().toIntOrNull() ?: return null
                val w = f[o + 3].trim().toIntOrNull() ?: return null
                val h = f[o + 4].trim().toIntOrNull() ?: return null
                val c = f[o + 5].trim().toIntOrNull() ?: return null
                boxes.add(Box(t, cx, cy, w, h, c))
            }
            return Snapshot(fid, fw, fh, boxes, System.currentTimeMillis())
        }

        /**
         * 解析跟踪流的 VDET 行(任务期间载荷抑制 DET, 只发 VDET)。
         * 格式: VDET,<epoch>,<frame>,<ageMs>,<fw>,<fh>,<n>[,<id>,<klass>,<x>,<y>,<w>,<h>,<conf>]...
         * 坐标已是 0~10000 中心式, 与 Box 同制。atMs 回拨 ageMs, 让过期判断
         * 与跟踪页 fresh() 同语义(帧龄+链路延迟一起算)。
         */
        fun parseVdet(line: String): Snapshot? {
            if (!line.startsWith("VDET,")) return null
            val f = line.split(",")
            if (f.size < 7) return null
            val epoch = f[1].trim().toLongOrNull() ?: return null
            val frame = f[2].trim().toLongOrNull() ?: return null
            val age = f[3].trim().toLongOrNull() ?: return null
            val fw = f[4].trim().toIntOrNull() ?: return null
            val fh = f[5].trim().toIntOrNull() ?: return null
            val n = f[6].trim().toIntOrNull() ?: return null
            if (epoch <= 0 || age < 0 || age > 1200 || fw <= 0 || fh <= 0 || n < 0 || n > 32) return null
            val expected = 7 + n * 7
            if (f.size != expected && f.size != expected + 1) return null
            val nativeSelected = if (f.size == expected + 1) {
                val id = f[expected].trim().toLongOrNull() ?: return null
                if (id < 0L) return null
                id
            } else null
            val boxes = ArrayList<Box>(n)
            for (i in 0 until n) {
                val o = 7 + i * 7
                val id = f[o].trim().toLongOrNull() ?: return null
                val klass = f[o + 1].trim().toIntOrNull() ?: return null
                val cx = f[o + 2].trim().toIntOrNull() ?: return null
                val cy = f[o + 3].trim().toIntOrNull() ?: return null
                val w = f[o + 4].trim().toIntOrNull() ?: return null
                val h = f[o + 5].trim().toIntOrNull() ?: return null
                val c = f[o + 6].trim().toIntOrNull() ?: return null
                if (klass == VisualFollowProtocol.UAV_REVIEW && nativeSelected != null) continue
                if (id <= 0 || klass < 0 || klass > 80 || cx < 0 || cx > 10000 ||
                    cy < 0 || cy > 10000 || w <= 0 || h <= 0 || c < 0 || c > 100) return null
                boxes.add(Box(klass, cx, cy, w, h, c, id, true))
            }
            return Snapshot(frame, fw, fh, boxes, System.currentTimeMillis() - age, epoch, nativeSelected)
        }
    }
}
