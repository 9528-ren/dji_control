package com.airia.drone.ui.dialog

import GridItemDecoration
import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.PorterDuff
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.AdapterView
import android.widget.EditText
import android.widget.Spinner
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.airia.drone.R
import com.airia.drone.application.App
import com.airia.drone.ui.adapter.SpinnerAdapterBlack
import com.airia.drone.ui.adapter.TowerEnterExitSetAdapter
import com.fczw.aipatrol.data.TowerPointData
import com.fczw.aipatrol.util.AiriaThreadPoolManager
import com.fczw.aipatrol.util.ToastUtils
import com.fczw.aipatrol.util.kmz.TowerKmzUtil
import java.io.File


/**
 * Copyright： Airia
 * Author: JonXhnChn
 * Description:进出塔高度设置
 * History: 2024/7/4
 */

typealias changeListener = () -> Void

class EnterExitTowerHeightSettingDialog(
    context: Context,
    val listener: changeListener
) : FullScreenBaseDialog(context) {

    companion object {
        val KMZ_PATH: String = App.getInstance().reeditPointFolderPath
    }


    private var mTvLineName: TextView? = null
    private var mTvEditMode: TextView? = null
    private var mTvCancel: TextView? = null
    private var mTvConfirm: TextView? = null
    private var mEtEditName: EditText? = null
    private var mEtEditTakeOffHeight: EditText? = null
    private var mEtEditFlySpeed: EditText? = null
    private var mRvPoleData: RecyclerView? = null
    private var sp_modeOptions: Spinner? = null
    private var tv_editTowerName: TextView? = null

    var isOneToOne = false


    var mode = 0
        set(value) {
            when (value) {
                0 -> {
                    mTvEditMode?.text = "精细化巡检"
                }

                1 -> {
                    mTvEditMode?.text = "通道巡检"
                }

                2 -> {
                    mTvEditMode?.text = "塔顶巡检"
                }
            }
            field = value
        }


    private var wayLineName = ""

    private var takeOffH = 0.0

    private var useSpeed = 0.0

    /**
     * 塔信息适配器
     */
    private val mTowerEnterExitSetAdapter: TowerEnterExitSetAdapter by lazy {
        TowerEnterExitSetAdapter()
    }

    override fun getLayoutId(): Int {
        return R.layout.dialog_flight_setting
    }


    @SuppressLint("NotifyDataSetChanged")
    override fun initView() {
        setCancelable(false)
        setCanceledOnTouchOutside(false)

        // 不同模块下资源引用，不能使用 kt-extension
        mTvLineName = findViewById(R.id.tv_linename)
        mTvEditMode = findViewById(R.id.tv_editMode)
        mEtEditName = findViewById(R.id.et_editName)
        mEtEditTakeOffHeight = findViewById(R.id.et_editTakeOffHeight)
        mEtEditFlySpeed = findViewById(R.id.et_edit_fly_speed)
        mTvCancel = findViewById(R.id.tv_cancel)
        mTvConfirm = findViewById(R.id.tv_confirm)
        mRvPoleData = findViewById(R.id.rv_pole_data)
        mRvPoleData!!.layoutManager = GridLayoutManager(context, 3)
        mRvPoleData!!.addItemDecoration(GridItemDecoration(context))
        mRvPoleData!!.adapter = mTowerEnterExitSetAdapter


        sp_modeOptions = findViewById(R.id.sp_modeOptions)
        sp_modeOptions?.adapter = SpinnerAdapterBlack(
            context,
            R.layout.settings_spinner_checked_text,
            arrayOf("多对多", "多对一"),
            sp_modeOptions
        )


        tv_editTowerName = findViewById(R.id.tv_editTowerName)
        sp_modeOptions?.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: AdapterView<*>?,
                view: View?,
                position: Int,
                id: Long
            ) {
                if (position == 0) {
                    tv_editTowerName?.visibility = View.GONE
                    mEtEditName?.visibility = View.GONE
                    isOneToOne = true
                } else {
                    tv_editTowerName?.visibility = View.VISIBLE
                    mEtEditName?.visibility = View.VISIBLE
                    if(mTowerEnterExitSetAdapter.data.size == 1){
                        mEtEditName?.setText(mTowerEnterExitSetAdapter.data.first().name)
                    } else if (mTowerEnterExitSetAdapter.data.size >  1){
                        mEtEditName?.setText(mTowerEnterExitSetAdapter.data.first().name + "-" + mTowerEnterExitSetAdapter.data.last().name)
                    }
                    isOneToOne = false
                }

            }

            override fun onNothingSelected(parent: AdapterView<*>?) {
                TODO("Not yet implemented")
            }

        }

        mEtEditTakeOffHeight?.setText("100")
        mEtEditFlySpeed?.setText("3.0")
        this.mode = mode

        mTvLineName!!.text = mTowerEnterExitSetAdapter.data.first().lineName


        mTvCancel!!.setOnClickListener {
            dismiss()
        }

        mTvConfirm!!.setOnClickListener {

            wayLineName = (mEtEditName?.text ?: "").toString()

            takeOffH =
                if (mEtEditTakeOffHeight?.text.isNullOrEmpty()) 0.0 else mEtEditTakeOffHeight!!.text.toString()
                    .toDouble()
            if (takeOffH !in 12.0..500.0) {
                ToastUtils.setResultToToast("起飞高度需要在12~500之间")
                return@setOnClickListener
            }

            useSpeed =
                if (mEtEditFlySpeed?.text.isNullOrEmpty()) 0.0 else mEtEditFlySpeed!!.text.toString()
                    .toDouble()
            if (useSpeed !in 1.0..15.0) {
                ToastUtils.setResultToToast("飞行速度需要在1~15之间")
                return@setOnClickListener
            }


            var isRepeat = false

            if (isOneToOne) {
                val data = mTowerEnterExitSetAdapter.data
                for (towerPointData in data) {
                    if (File(KMZ_PATH + towerPointData.name).exists()) {
                        isRepeat = true
                        break
                    }
                }

            } else {
                if (wayLineName.isEmpty()) {
                    ToastUtils.setResultToToast("航线名称不能为空")
                    return@setOnClickListener
                }
                isRepeat = File(KMZ_PATH + wayLineName).exists()
            }


            if (isRepeat) {
                showCheckDialog()
            } else {
                startKmzRunnable(wayLineName, takeOffH, useSpeed)
            }
        }
    }

    private fun showCheckDialog() {
        val drawable = ContextCompat.getDrawable(context, R.drawable.icon_action_about)
        drawable!!.setColorFilter(Color.RED, PorterDuff.Mode.SRC_IN)

        AlertDialog.Builder(context)
            .setIcon(drawable)
            .setTitle("该航线名称已重复，\n是否选择覆盖保存?")
            .setNegativeButton(
                "取消"
            ) { dialog, which -> dialog?.dismiss() }

            .setPositiveButton("确认") { dialog, which ->
                dialog?.dismiss()
                startKmzRunnable(wayLineName, takeOffH, useSpeed)
            }
            .setCancelable(false)
            .show()
    }


    private fun startKmzRunnable(name: String, takeOffH: Double, speed: Double) {
        DataDialogUtil.showDataDialog(context, "航迹文件转换中...")
        val data = mTowerEnterExitSetAdapter.data
        if (isOneToOne) {
            val runnable = Runnable {
                for (towerPointData in data) {
                    TowerKmzUtil.createKmzNoMissionId(
                        KMZ_PATH,
                        towerPointData.name,
                        towerPointData.jointPoints,
                        false,
                        takeOffH, speed,
                        false, false,
                        false, false, "noAction", false
                    )
                }

                Handler(Looper.getMainLooper()).post {
                    DataDialogUtil.dismissDataDialog()
                    dismiss()
                    listener()
                }
            }

            AiriaThreadPoolManager.execute(runnable)

        } else {
            val allJointPoints = data.map { it.jointPoints }.flatten()
            val runnable = Runnable {
                TowerKmzUtil.createKmzNoMissionId(
                    KMZ_PATH,
                    name,
                    allJointPoints,
                    false,
                    takeOffH, speed,
                    false, false,
                    false, false, "noAction", false
                )

                Handler(Looper.getMainLooper()).post {
                    DataDialogUtil.dismissDataDialog()
                    dismiss()
                    listener()
                }
            }

            AiriaThreadPoolManager.execute(runnable)
        }
    }


    @SuppressLint("NotifyDataSetChanged", "SetTextI18n")
    fun initDataList(selectTowerPointData: List<TowerPointData>, mode: Int = 0) {
        mEtEditTakeOffHeight?.setText("100")
        mEtEditFlySpeed?.setText("3.0")

        this.mode = mode

        if (selectTowerPointData.isNotEmpty()) {
            mTvLineName?.text = selectTowerPointData.first().lineName
            if(!isOneToOne) {
                if (selectTowerPointData.size == 1) {
                    mEtEditName?.setText(selectTowerPointData.first().name)
                } else if (selectTowerPointData.size > 1){
                    mEtEditName?.setText(selectTowerPointData.first().name + "-" + selectTowerPointData.last().name)
                }
            }
            selectTowerPointData.forEach { it.createShotPointHighestAlt(mode) }
            mTowerEnterExitSetAdapter.setNewData(selectTowerPointData)
        } else {
            ToastUtils.setResultToToast("获取塔列表信息失败")
            dismiss()
        }
    }
}