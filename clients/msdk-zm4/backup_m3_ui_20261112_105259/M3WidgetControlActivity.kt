package com.airia.drone.m3

import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.airia.drone.R
import com.airia.drone.m3.M3WidgetController.WidgetAction

class M3WidgetControlActivity : AppCompatActivity() {

    private lateinit var tvStatus: TextView
    private lateinit var btnHeartbeat: Button
    private var heartbeatOn = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_m3_widget_control)

        tvStatus = findViewById(R.id.tv_m3_status)
        btnHeartbeat = findViewById(R.id.btn_m3_heartbeat)

        findViewById<Button>(R.id.btn_m3_back).setOnClickListener { finish() }

        val btnFloat = Button(this).apply {
            text = "浮窗模式"
            textSize = 13f
            setOnClickListener {
                startService(android.content.Intent(this@M3WidgetControlActivity, M3WidgetFloatingService::class.java))
                finish()
            }
        }
        (findViewById<Button>(R.id.btn_m3_back).parent as android.view.ViewGroup).addView(btnFloat, 
            android.widget.LinearLayout.LayoutParams(android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginEnd = 16 })

        val buttonMap = mapOf(
            R.id.btn_takeoff to WidgetAction.TAKEOFF,
            R.id.btn_landing to WidgetAction.LANDING,
            R.id.btn_pitch_up to WidgetAction.PITCH_UP,
            R.id.btn_pitch_down to WidgetAction.PITCH_DOWN,
            R.id.btn_recenter to WidgetAction.RECENTER,
            R.id.btn_fly_to_target to WidgetAction.FLY_TO_TARGET,
            R.id.btn_move_forward to WidgetAction.MOVE_FORWARD,
            R.id.btn_move_backward to WidgetAction.MOVE_BACKWARD,
            R.id.btn_move_left to WidgetAction.MOVE_LEFT,
            R.id.btn_move_right to WidgetAction.MOVE_RIGHT,
            R.id.btn_go_home to WidgetAction.GO_HOME,
            R.id.btn_go_home_rtk to WidgetAction.GO_HOME_RTK,
        )

        for ((viewId, action) in buttonMap) {
            findViewById<Button>(viewId).setOnClickListener {
                M3WidgetController.sendWidgetAction(action) { ok, msg ->
                    runOnUiThread {
                        tvStatus.text = if (ok) "✓ $msg" else "✗ $msg"
                        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }

        btnHeartbeat.setOnClickListener {
            heartbeatOn = !heartbeatOn
            if (heartbeatOn) {
                M3WidgetController.startHeartbeat(5000)
                btnHeartbeat.text = "停止心跳"
                tvStatus.text = "心跳已启动(5s间隔)"
            } else {
                M3WidgetController.stopHeartbeat()
                btnHeartbeat.text = "启动心跳"
                tvStatus.text = "心跳已停止"
            }
        }
    }

    override fun onResume() {
        super.onResume()
        updatePayloadStatus()
    }

    override fun onDestroy() {
        super.onDestroy()
    }

    private fun updatePayloadStatus() {
        val connected = M3WidgetController.isPayloadConnected()
        tvStatus.text = if (connected) "Payload: 已连接" else "Payload: 未连接"
        tvStatus.setTextColor(
            if (connected) android.graphics.Color.parseColor("#00FF00")
            else android.graphics.Color.parseColor("#FF6666")
        )
    }
}
