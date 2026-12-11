package com.airia.drone.ui.fragment.settings

import android.app.AlertDialog
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import com.airia.drone.R
import com.airia.drone.ui.fragment.BaseFragment
import com.airia.drone.core.AiriaFlightController
import com.tencent.mars.xlog.Log
import dji.sdk.keyvalue.key.RemoteControllerKey
import dji.sdk.keyvalue.value.remotecontroller.ControlMode
import dji.v5.et.create
import dji.v5.et.get
import dji.v5.et.set

/**
 * @author wangyan
 */
class StickModeSettingsFragment : BaseFragment(), View.OnClickListener {
    private var mStickModeSettingsView: View? = null
    private var mMode1: TextView? = null
    private var mMode2: TextView? = null
    private var mMode3: TextView? = null
    private var mTvLeftV: TextView? = null
    private var mTvLeftH: TextView? = null
    private var mTvRightV: TextView? = null
    private var mTvRightH: TextView? = null
    private var mIvModeLeftV: ImageView? = null
    private var mIvModeLeftH: ImageView? = null
    private var mIvModeRightV: ImageView? = null
    private var mIvModeRightH: ImageView? = null
    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        mStickModeSettingsView =
            inflater.inflate(R.layout.fragment_settings_stick_mode, container, false)
        initStickSettings()
        return mStickModeSettingsView
    }

    private fun initStickSettings() {
        mMode1 = mStickModeSettingsView?.findViewById(R.id.mode_1)
        mMode2 = mStickModeSettingsView?.findViewById(R.id.mode_2)
        mMode3 = mStickModeSettingsView?.findViewById(R.id.mode_3)
        mMode1?.setOnClickListener(this)
        mMode2?.setOnClickListener(this)
        mMode3?.setOnClickListener(this)
        mIvModeLeftV = mStickModeSettingsView?.findViewById(R.id.mode_left_v)
        mIvModeLeftH = mStickModeSettingsView?.findViewById(R.id.mode_left_h)
        mTvLeftV = mStickModeSettingsView?.findViewById(R.id.left_msg_v)
        mTvLeftH = mStickModeSettingsView?.findViewById(R.id.left_msg_h)
        mIvModeRightV = mStickModeSettingsView?.findViewById(R.id.mode_right_v)
        mIvModeRightH = mStickModeSettingsView?.findViewById(R.id.mode_right_h)
        mTvRightV = mStickModeSettingsView?.findViewById(R.id.right_msg_v)
        mTvRightH = mStickModeSettingsView?.findViewById(R.id.right_msg_h)
        RemoteControllerKey.KeyControlMode.create().get({
            it?.let {
                post { changeView(it) }
            }
        }) {
            Log.i(Companion.TAG, "KeyControlMode get error :$it")
        }
    }

    override fun onClick(view: View) {
        when (view.id) {
            R.id.mode_1 -> post { showAlertDialog(ControlMode.JP) }
            R.id.mode_2 -> post { showAlertDialog(ControlMode.USA) }
            R.id.mode_3 -> post { showAlertDialog(ControlMode.CH) }
        }
    }

    private fun showAlertDialog(controlMode: ControlMode) {
        AlertDialog.Builder(context, R.style.myDialogTheme)
            .setTitle("提示")
            .setMessage("请确认是否熟悉该摇杆模式操作，切换将改变原有控制逻辑，请谨慎操作。")
            .setPositiveButton("确认") { _, _ ->
                RemoteControllerKey.KeyControlMode.create().set(controlMode, {
                    AiriaFlightController.refreshStickControlMode()
                    post { changeView(controlMode) }
                }) {
                    Log.i(Companion.TAG, "KeyControlMode set :$controlMode error :$it")
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun changeView(controlMode: ControlMode) {
        when (controlMode) {
            ControlMode.JP -> {
                mMode1?.setBackgroundColor(Color.WHITE)
                mMode1?.setTextColor(Color.BLACK)
                mMode2?.background = null
                mMode2?.setTextColor(Color.WHITE)
                mMode3?.background = null
                mMode3?.setTextColor(Color.WHITE)
                mIvModeLeftV?.setBackgroundResource(R.drawable.setting_ui_rc_mode_forward)
                mTvLeftV?.text = "前进/后退"
                mIvModeLeftH?.setBackgroundResource(R.drawable.setting_ui_rc_mode_turn_left)
                mTvLeftH?.text = "左转/右转"
                mIvModeRightV?.setBackgroundResource(R.drawable.setting_ui_rc_mode_up)
                mTvRightV?.text = "上升/下降"
                mIvModeRightH?.setBackgroundResource(R.drawable.setting_ui_rc_mode_move_left)
                mTvRightH?.text = "向左/向右"
            }
            ControlMode.USA -> {
                mMode2?.setBackgroundColor(Color.WHITE)
                mMode2?.setTextColor(Color.BLACK)
                mMode1?.background = null
                mMode1?.setTextColor(Color.WHITE)
                mMode3?.background = null
                mMode3?.setTextColor(Color.WHITE)
                mIvModeLeftV?.setBackgroundResource(R.drawable.setting_ui_rc_mode_up)
                mTvLeftV?.text = "上升/下降"
                mIvModeLeftH?.setBackgroundResource(R.drawable.setting_ui_rc_mode_turn_left)
                mTvLeftH?.text = "左转/右转"
                mIvModeRightV?.setBackgroundResource(R.drawable.setting_ui_rc_mode_forward)
                mTvRightV?.text = "前进/后退"
                mIvModeRightH?.setBackgroundResource(R.drawable.setting_ui_rc_mode_move_left)
                mTvRightH?.text = "向左/向右"
            }
            ControlMode.CH -> {
                mMode3?.setBackgroundColor(Color.WHITE)
                mMode3?.setTextColor(Color.BLACK)
                mMode1?.background = null
                mMode1?.setTextColor(Color.WHITE)
                mMode2?.background = null
                mMode2?.setTextColor(Color.WHITE)
                mIvModeLeftV?.setBackgroundResource(R.drawable.setting_ui_rc_mode_forward)
                mTvLeftV?.text = "前进/后退"
                mIvModeLeftH?.setBackgroundResource(R.drawable.setting_ui_rc_mode_move_left)
                mTvLeftH?.text = "向左/向右"
                mIvModeRightV?.setBackgroundResource(R.drawable.setting_ui_rc_mode_up)
                mTvRightV?.text = "上升/下降"
                mIvModeRightH?.setBackgroundResource(R.drawable.setting_ui_rc_mode_turn_left)
                mTvRightH?.text = "左转/右转"
            }
            else -> {
                mMode2?.setBackgroundColor(Color.WHITE)
                mMode1?.background = null
                mMode3?.background = null
                mIvModeLeftV?.setBackgroundResource(R.drawable.setting_ui_rc_mode_up)
                mTvLeftV?.text = "上升/下降"
                mIvModeLeftH?.setBackgroundResource(R.drawable.setting_ui_rc_mode_turn_left)
                mTvLeftH?.text = "左转/右转"
                mIvModeRightV?.setBackgroundResource(R.drawable.setting_ui_rc_mode_forward)
                mTvRightV?.text = "前进/后退"
                mIvModeRightH?.setBackgroundResource(R.drawable.setting_ui_rc_mode_move_left)
                mTvRightH?.text = "向左/向右"
            }
        }
    }

    companion object {
        private const val TAG = "Patrol@StickModeSettingsFragment"
    }
}