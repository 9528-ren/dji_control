package com.airia.drone.m3

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import com.airia.drone.R
import com.airia.drone.m3.M3WidgetController.WidgetAction

class M3WidgetFloatingService : Service() {

    private lateinit var wm: WindowManager
    private var panelView: View? = null
    private var bubbleView: View? = null
    private var panelParams: WindowManager.LayoutParams? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var panelShown = false
    private var heartbeatOn = false

    private val handler = Handler(Looper.getMainLooper())
    private val statusCheckRunnable = object : Runnable {
        override fun run() {
            updateStatusColor()
            handler.postDelayed(this, 3000)
        }
    }

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        M3WidgetController.connect()
        createBubble()
        createPanel()
        showBubble()
        handler.post(statusCheckRunnable)
    }

    private val overlayType: Int
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else
            @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE

    private fun createBubble() {
        val size = 56
        val view = View(this)
        val bg = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.RED)
            setStroke(4, Color.WHITE)
        }
        view.background = bg
        view.layoutParams = android.view.ViewGroup.LayoutParams(size, size)

        val params = WindowManager.LayoutParams(
            size, size, overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.TOP or Gravity.END
        params.x = 20
        params.y = 120

        view.setOnTouchListener(BubbleTouchListener(params, view))
        view.setOnClickListener {
            if (panelShown) hidePanel() else showPanel()
        }

        bubbleParams = params
        bubbleView = view
    }

    private fun createPanel() {
        val view = android.view.LayoutInflater.from(this)
            .inflate(R.layout.view_m3_floating_panel, null)

        val tvStatus = view.findViewById<TextView>(R.id.tv_m3_status)
        val btnHeartbeat = view.findViewById<Button>(R.id.btn_heartbeat)
        val btnClose = view.findViewById<Button>(R.id.btn_close)

        val buttonMap = mapOf(
            R.id.btn_takeoff to WidgetAction.TAKEOFF,
            R.id.btn_landing to WidgetAction.LANDING,
            R.id.btn_pitch_up to WidgetAction.PITCH_UP,
            R.id.btn_pitch_down to WidgetAction.PITCH_DOWN,
            R.id.btn_recenter to WidgetAction.RECENTER,
            R.id.btn_move_forward to WidgetAction.MOVE_FORWARD,
            R.id.btn_move_backward to WidgetAction.MOVE_BACKWARD,
            R.id.btn_move_left to WidgetAction.MOVE_LEFT,
            R.id.btn_move_right to WidgetAction.MOVE_RIGHT,
            R.id.btn_go_home to WidgetAction.GO_HOME,
            R.id.btn_go_home_rtk to WidgetAction.GO_HOME_RTK,
        )

        view.findViewById<Button>(R.id.btn_fly_to_target).setOnClickListener {
            hidePanel()
            startActivity(Intent(this, M3WidgetControlActivity::class.java)
                .putExtra("open_m3_route", true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        }
        for ((viewId, action) in buttonMap) {
            view.findViewById<Button>(viewId).setOnClickListener {
                M3WidgetController.sendWidgetAction(action) { ok, msg ->
                    tvStatus.text = if (ok) "✓$msg" else "✗$msg"
                }
            }
        }

        btnHeartbeat.setOnClickListener {
            heartbeatOn = !heartbeatOn
            if (heartbeatOn) {
                M3WidgetController.startHeartbeat(5000)
                btnHeartbeat.text = "停止"
                tvStatus.text = "心跳已启动"
            } else {
                M3WidgetController.stopHeartbeat()
                btnHeartbeat.text = "心跳"
                tvStatus.text = "心跳已停止"
            }
        }

        btnClose.setOnClickListener {
            hidePanel()
        }

        val panelRoot = view.findViewById<View>(R.id.panel_root)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.TOP or Gravity.START
        params.x = 80
        params.y = 120

        panelRoot.setOnTouchListener(DragTouchListener(params))

        panelParams = params
        panelView = view
    }

    private fun showBubble() {
        try { bubbleView?.let { wm.addView(it, bubbleParams) } } catch (e: Exception) {}
    }

    private fun showPanel() {
        try {
            panelView?.let {
                wm.addView(it, panelParams)
                panelShown = true
            }
        } catch (e: Exception) { Log.w(TAG, "showPanel: ${e.message}") }
    }

    private fun hidePanel() {
        try {
            panelView?.let { wm.removeView(it) }
        } catch (e: Exception) {}
        panelShown = false
    }

    private fun updateStatusColor() {
        val connected = M3WidgetController.isPayloadConnected()
        val color = if (connected) Color.GREEN else Color.RED
        bubbleView?.let { v ->
            (v.background as? GradientDrawable)?.setColor(color)
        }
        Log.d(TAG, "status: connected=$connected color=${if (connected) "GREEN" else "RED"}")
    }

    private inner class BubbleTouchListener(
        private val params: WindowManager.LayoutParams,
        private val view: View
    ) : View.OnTouchListener {
        private var initX = 0; private var initY = 0
        private var touchX = 0f; private var touchY = 0f
        private var moved = false
        private var downTime = 0L

        override fun onTouch(v: View, e: MotionEvent): Boolean {
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    initX = params.x; initY = params.y
                    touchX = e.rawX; touchY = e.rawY
                    moved = false; downTime = System.currentTimeMillis()
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - touchX; val dy = e.rawY - touchY
                    if (dx > 5 || dy > 5) moved = true
                    params.x = initX + dx.toInt(); params.y = initY + dy.toInt()
                    wm.updateViewLayout(v, params)
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved && System.currentTimeMillis() - downTime > 600) {
                        stopSelf()
                        return true
                    }
                    if (!moved) {
                        v.performClick()
                        return true
                    }
                }
            }
            return true
        }
    }

    private inner class DragTouchListener(
        private val params: WindowManager.LayoutParams
    ) : View.OnTouchListener {
        private var initX = 0; private var initY = 0
        private var touchX = 0f; private var touchY = 0f

        override fun onTouch(v: View, e: MotionEvent): Boolean {
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    initX = params.x; initY = params.y
                    touchX = e.rawX; touchY = e.rawY
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = initX + (e.rawX - touchX).toInt()
                    params.y = initY + (e.rawY - touchY).toInt()
                    wm.updateViewLayout(v.rootView, params)
                }
            }
            return false
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(statusCheckRunnable)
        // 不在这里 disconnect: MOP 管道随进程常驻(由 M3MopKeepAliveService 保活),
        // 关闭浮窗后仍可复用已建好的链路, 避免下次重开再付一次 15~25 秒预热。
        // 需要真正断开时, 由 M3WidgetControlActivity 的"断开"按钮显式调用。
        hidePanel()
        try { bubbleView?.let { wm.removeView(it) } } catch (e: Exception) {}
        panelView = null; bubbleView = null
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val TAG = "M3Floating"
    }
}
