package com.airia.drone.ui.dialog

import android.app.Dialog
import android.content.Context
import android.os.Bundle
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.constraintlayout.widget.ConstraintLayout
import com.airia.drone.R

/**
 * 作者: JonXhnChn
 * 描述: 全屏dialog
 * 日期: 2021/10/14
 */
abstract class FullScreenBaseDialog(context: Context) : Dialog(
    context, R.style.full_screen_dialog
) {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN)/*        val uiOptions: Int = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or  //布局位于状态栏下方
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or  //全屏
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        window?.decorView?.systemUiVisibility = uiOptions*/
        window?.setWindowAnimations(R.style.bottom_in_out)
        setContentView(getLayoutId())
        if (needCancelOut()) {
            val parentContainer = findViewById<FrameLayout>(R.id.fl_container)
            parentContainer?.setOnClickListener { dismiss() }
            val rootView = findViewById<ConstraintLayout>(R.id.cl_root)
            rootView?.setOnClickListener {
                // doNothing拦截点击
            }
        }
        initView()
    }

    open fun needCancelOut(): Boolean {
        return true
    }

    abstract fun getLayoutId(): Int
    abstract fun initView()

}