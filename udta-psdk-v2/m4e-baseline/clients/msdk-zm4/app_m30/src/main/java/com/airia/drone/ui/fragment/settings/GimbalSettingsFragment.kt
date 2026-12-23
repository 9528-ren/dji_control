package com.airia.drone.ui.fragment.settings

import dji.v5.ux.gimbal.GimbalTaskPriority
import android.annotation.SuppressLint
import android.app.ProgressDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AlertDialog
import com.airia.drone.R
import com.airia.drone.core.AiriaDroneController
import com.airia.drone.ui.adapter.SettingsSpinnerAdapter
import com.airia.drone.ui.fragment.BaseFragment
import com.tencent.mars.xlog.Log
import dji.sdk.keyvalue.key.DJIKey
import dji.sdk.keyvalue.key.GimbalKey
import dji.sdk.keyvalue.value.common.EmptyMsg
import dji.sdk.keyvalue.value.gimbal.GimbalCalibrationState
import dji.sdk.keyvalue.value.gimbal.GimbalCalibrationStatusInfo
import dji.sdk.keyvalue.value.gimbal.GimbalMode
import dji.sdk.keyvalue.value.gimbal.GimbalResetType
import dji.v5.et.cancelListen
import dji.v5.et.create
import dji.v5.et.get
import dji.v5.et.listen
import dji.v5.et.set

/**
 * @author wangyan
 */
class GimbalSettingsFragment : BaseFragment() {
    private var mGimbalSettingView: View? = null
    private var mGimbalModeSpinner: Spinner? = null
    private var mGimbalModeAdapter: SettingsSpinnerAdapter? = null
    private var mIsModeClicked = false
    private var mPitchLimitSwitch: Switch? = null
    private var mPitchSmoothStartSeekBar: SeekBar? = null
    private var mTvPitchSmoothStart: TextView? = null
    private var mTvCameraForward: TextView? = null
    private var mTvResetGimbal: TextView? = null
    private var mTvCalibrationGimbal: TextView? = null
    private var mTvAdjustGimbal: TextView? = null
    private var loadingDialog: ProgressDialog? = null
    private var mIsCalibrating = false
    private var GimbalKeyKeyGimbalCalibrationStatus: DJIKey<GimbalCalibrationStatusInfo?>? = null
    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        mGimbalSettingView = inflater.inflate(R.layout.fragment_settings_gimbal, container, false)
        initGimbalMode()
        initPitchLimit()
        initPitchSmoothStartStop()
        initCameraForwardDown()
        initResetGimbal()
        initCalibrateGimbal()
        initAdjustGimbal()
        //        AiriaCamera.setGimbalCallback(1, this);
        return mGimbalSettingView
    }

    override fun onDestroyView() {
        super.onDestroyView()
        GimbalKeyKeyGimbalCalibrationStatus?.cancelListen(this)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun initGimbalMode() {
        mGimbalModeSpinner = mGimbalSettingView?.findViewById(R.id.spinner_gimbal_mode)
        mGimbalModeAdapter = SettingsSpinnerAdapter(
            requireContext(), R.layout.settings_spinner_checked_text, resources
                .getStringArray(R.array.settings_list_gimbal_mode), mGimbalModeSpinner
        )
        mGimbalModeAdapter?.setDropDownViewResource(R.layout.settings_spinner_item_layout)
        mGimbalModeSpinner?.adapter = mGimbalModeAdapter
        mGimbalModeSpinner?.setOnTouchListener { _, _ ->
            mIsModeClicked = true
            false
        }
        GimbalKey.KeyGimbalMode.create().get({
            mGimbalModeSpinner?.setSelection(if (it == GimbalMode.FPV) 0 else 1)
        }) {

        }
        mGimbalModeSpinner?.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                adapterView: AdapterView<*>?, view: View?,
                position: Int, l: Long
            ) {
                if(GimbalTaskPriority.isHeld())return
                if (!mIsModeClicked) {
                    return
                }
                mIsModeClicked = false
                val gimbalMode = if (position == 0) GimbalMode.FPV else GimbalMode.YAW_FOLLOW
                GimbalKey.KeyGimbalMode.create().set(gimbalMode) {
                    Log.i(
                        Companion.TAG,
                        "KeyGimbalMode set: " + (if (position == 0) "FPV" else "YAW_FOLLOW") + " ; onResult :" + it
                    )
                    post { mGimbalModeSpinner?.setSelection(if (position == 0) 1 else 0) }
                }
            }

            override fun onNothingSelected(adapterView: AdapterView<*>?) {}
        }
    }

    private fun initPitchLimit() {
        mPitchLimitSwitch = mGimbalSettingView?.findViewById(R.id.switch_pitch_limit_extension)
        GimbalKey.KeyPitchRangeExtensionEnabled.create().get({
            Log.i(Companion.TAG, "KeyPitchRangeExtensionEnabled get onSuccess:$it")
            post { mPitchLimitSwitch?.isChecked = it ?: false }
        }) {
            Log.i(Companion.TAG, "KeyPitchRangeExtensionEnabled get onFailure:$it")
            post { mPitchLimitSwitch?.isChecked = false }
        }
        mPitchLimitSwitch?.setOnCheckedChangeListener(CompoundButton.OnCheckedChangeListener { compoundButton, check ->
            if(GimbalTaskPriority.isHeld())return@OnCheckedChangeListener
            if (!compoundButton.isPressed) {
                return@OnCheckedChangeListener
            }
            GimbalKey.KeyPitchRangeExtensionEnabled.create().set(check) {
                Log.i(Companion.TAG, "KeyPitchRangeExtensionEnabled set : $check;error:$it")
                post { mPitchLimitSwitch?.isChecked = !check }
            }
        })
    }

    @SuppressLint("SetTextI18n")
    private fun initPitchSmoothStartStop() {
        mTvPitchSmoothStart = mGimbalSettingView?.findViewById(R.id.tv_pitch_smooth_start)
        mPitchSmoothStartSeekBar = mGimbalSettingView?.findViewById(R.id.seekbar_pitch_smooth_start)
        GimbalKey.KeyPitchSmoothingFactor.create().get({
            Log.i(Companion.TAG, "KeyPitchSmoothingFactor get onSuccess: $it")
            post {
                mPitchSmoothStartSeekBar?.progress = it ?: 0
                mTvPitchSmoothStart?.text = if (it == null) "0" else "$it"
            }
        }) {
            Log.i(Companion.TAG, "KeyPitchSmoothingFactor get onFailure: $it")
        }
        mPitchSmoothStartSeekBar?.setOnSeekBarChangeListener(object :
            SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                if(GimbalTaskPriority.isHeld())return
                if (!seekBar.isPressed) {
                    return
                }
                mTvPitchSmoothStart?.text = progress.toString()
                GimbalKey.KeyPitchSmoothingFactor.create().set(progress) {
                    Log.i(Companion.TAG, "KeyPitchSmoothingFactor set:$progress;error :$it")
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar) {}
            override fun onStopTrackingTouch(seekBar: SeekBar) {}
        })
    }

    private fun initCameraForwardDown() {
        mTvCameraForward = mGimbalSettingView?.findViewById(R.id.camera_forward_down)
        mTvCameraForward?.setOnClickListener {
            if(GimbalTaskPriority.isHeld())return@setOnClickListener
            GimbalKey.KeyGimbalReset.create()
                .set(GimbalResetType.PITCH_UP_OR_DOWN_WITH_YAW_CENTER) {
                    Log.i(
                        Companion.TAG,
                        "KeyGimbalReset PITCH_UP_OR_DOWN_WITH_YAW_CENTER set error:$it"
                    )
                }
        }
    }

    private fun initResetGimbal() {
        mTvResetGimbal = mGimbalSettingView?.findViewById(R.id.gimbal_reset)
        mTvResetGimbal?.setOnClickListener {
            if(GimbalTaskPriority.isHeld())return@setOnClickListener
            GimbalKey.KeyResetControlParameters.create().set(EmptyMsg()) {
                Log.i(Companion.TAG, "KeyResetControlParameters set error:$it")
            }
        }
    }

    private fun initCalibrateGimbal() {
        mTvCalibrationGimbal = mGimbalSettingView?.findViewById(R.id.gimbal_auto_calibrate)
        mTvCalibrationGimbal?.setOnClickListener {
            if(GimbalTaskPriority.isHeld())return@setOnClickListener
            if (AiriaDroneController.isAircraftConnect()) {
                AlertDialog.Builder(requireContext(), R.style.myDialogTheme)
                    .setMessage("请确保您的飞机在地面上，并保持水平，按确定后云台将会开始自动校准")
                    .setPositiveButton("确定") { _, _ ->
                        if(GimbalTaskPriority.isHeld())return@setPositiveButton
                        GimbalKey.KeyGimbalCalibrate.create().set(EmptyMsg(), {
                            Log.i(Companion.TAG, "KeyGimbalCalibrate set success")
                            post { showCalibratingDialog() }
                            mIsCalibrating = true
                            listenCalibration()
                        }) {
                            Log.i(Companion.TAG, "KeyGimbalCalibrate set error :$it")
                        }
                    }
                    .setNegativeButton("取消", null).show()
            }
        }
    }

    private fun showCalibratingDialog() {
        if (loadingDialog == null) {
            loadingDialog = ProgressDialog(requireActivity())
            loadingDialog?.setCancelable(false)
        }
        if (loadingDialog != null && loadingDialog!!.isShowing) {
            loadingDialog!!.dismiss()
        }
        if (loadingDialog != null) {
            loadingDialog!!.show()
        }
    }

    private fun initAdjustGimbal() {
        mTvAdjustGimbal = mGimbalSettingView?.findViewById(R.id.gimbal_adjust)
        mTvAdjustGimbal?.setOnClickListener { }
    }

    private fun listenCalibration() {

        GimbalKeyKeyGimbalCalibrationStatus = GimbalKey.KeyGimbalCalibrationStatus.create()
        GimbalKeyKeyGimbalCalibrationStatus?.listen(this) {
            it?.let {
                if (mIsCalibrating) {
                    if (it.status == GimbalCalibrationState.IN_PROGRESS) {
                        loadingDialog?.setMessage("云台校准中" + it.progress + "%，请不要移动飞机")
                    } else if (it.status == GimbalCalibrationState.FAILED) {
                        AlertDialog.Builder(requireContext(), R.style.myDialogTheme)
                            .setTitle("提示")
                            .setMessage("云台校准失败")
                            .setPositiveButton("重新校准") { _, _ ->
                                GimbalKey.KeyGimbalCalibrate.create().set(EmptyMsg(), {
                                    Log.i(Companion.TAG, "KeyGimbalCalibrate set success")
                                    post { showCalibratingDialog() }
                                    mIsCalibrating = true
                                    listenCalibration()
                                }) {
                                    Log.i(Companion.TAG, "KeyGimbalCalibrate set error :$it")
                                }
                            }
                            .setNegativeButton("退出", null).show()
                    } else if (it.status == GimbalCalibrationState.IDLE) {
                        if (loadingDialog != null && loadingDialog!!.isShowing) {
                            loadingDialog!!.dismiss()
                        }
                        AlertDialog.Builder(requireContext(), R.style.myDialogTheme)
                            .setTitle("提示")
                            .setMessage("云台校准成功")
                            .setNeutralButton("退出", null)
                            .show()
                        mIsCalibrating = false
                    }
                }
            }
        }
    }

    companion object {
        private const val TAG = "Patrol@GimbalSettingsFragment"
    }
}