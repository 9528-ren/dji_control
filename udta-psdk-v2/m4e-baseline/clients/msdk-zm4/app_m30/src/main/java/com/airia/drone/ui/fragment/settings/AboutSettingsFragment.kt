package com.airia.drone.ui.fragment.settings

import android.app.ProgressDialog
import android.content.Context
import android.content.pm.PackageInfo
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.airia.drone.core.AiriaDroneController
import com.airia.drone.R
import com.airia.drone.ui.fragment.BaseFragment
import com.fczw.aipatrol.util.ToastUtils
import com.tencent.mars.xlog.Log
import dji.sdk.keyvalue.key.*
import dji.v5.et.create
import dji.v5.et.get
import dji.v5.utils.common.LogUtils

/**
 * @author wangyan
 */
class AboutSettingsFragment : BaseFragment() {
    private var mAboutSettingView: View? = null
    private var mTvAppVersion: TextView? = null
    private var mTvAirVersion: TextView? = null
    private var mCheckAirVersion: TextView? = null
    private var mTvRcVersion: TextView? = null
    private var mTvGimbalVersion: TextView? = null
    private var mTvCameraVersion: TextView? = null
    private var mTvBatteryVersion: TextView? = null
    private var mTvPreciseDbFly: TextView? = null
    private var mCheckPreciseDbFly: TextView? = null
    private var mTvPreciseDbApp: TextView? = null
    private var mCheckPreciseDbApp: TextView? = null
    private var mTvBaseDb: TextView? = null
    private var mCheckBaseDb: TextView? = null
    private var mFcSn: TextView? = null
    private var mRcSn: TextView? = null
    private var loadingDialog: ProgressDialog? = null
    private var mIsUpgrading = false

    //    private var mFlyZoneManager: FlyZoneManager? = null
    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        mAboutSettingView = inflater.inflate(R.layout.fragment_settings_about, container, false)
        initAppVersion()
        initAircraftInfo()
        initFlyDb()
        initSn()
        return mAboutSettingView
    }

    override fun onResume() {
        super.onResume()
        initAircraftInfo()
    }

    private fun initAppVersion() {
        mTvAppVersion = mAboutSettingView?.findViewById(R.id.app_version_value)
        mTvAppVersion?.text = getVersionName(requireContext())
    }

    private fun getVersionName(context: Context): String {
        return try {
            val packageInfo: PackageInfo =
                context.packageManager.getPackageInfo(context.packageName, 0)
            packageInfo.versionName
        } catch (e: Exception) {
            "N/A"
        }
    }

    private fun initAircraftInfo() {
        mTvAirVersion = mAboutSettingView?.findViewById(R.id.aircraft_version_value)
        mCheckAirVersion = mAboutSettingView?.findViewById(R.id.aircraft_version_check)
        mTvGimbalVersion = mAboutSettingView?.findViewById(R.id.gimbal_value)
        mTvCameraVersion = mAboutSettingView?.findViewById(R.id.camera_value)
        mTvBatteryVersion = mAboutSettingView?.findViewById(R.id.battery_value)
        mTvPreciseDbFly =
            mAboutSettingView?.findViewById(R.id.precise_fly_safe_db_fly_value)
        mCheckPreciseDbFly =
            mAboutSettingView?.findViewById(R.id.precise_fly_safe_db_fly_check)
        if (AiriaDroneController.isAircraftConnect()) {
            mAboutSettingView?.findViewById<View>(R.id.ly_aircraft)?.visibility = View.VISIBLE
            FlightControllerKey.KeyFirmwareVersion.create().get({
                LogUtils.i(tag, "FlightControllerKey FirmwareVersion get onSuccess:$it")
                post { mTvAirVersion?.text = it ?: "N/A" }
            }) {
                LogUtils.i(tag, "FlightControllerKey FirmwareVersion get onFailure:$it")
                post { mTvAirVersion?.text = "N/A" }
            }
            GimbalKey.KeyFirmwareVersion.create().get({
                LogUtils.i(tag, "GimbalKey FirmwareVersion get onSuccess:$it")
                post { mTvGimbalVersion?.text = it ?: "N/A" }
            }) {
                LogUtils.i(tag, "GimbalKey FirmwareVersion get onFailure:$it")
                post { mTvGimbalVersion?.text = "N/A" }
            }

            CameraKey.KeyFirmwareVersion.create().get({
                LogUtils.i(tag, "CameraKey FirmwareVersion get onSuccess:$it")
                post { mTvCameraVersion?.text = it ?: "N/A" }
            }) {
                LogUtils.i(tag, "CameraKey FirmwareVersion get onFailure:$it")
                post { mTvCameraVersion?.text = "N/A" }
            }

            BatteryKey.KeyFirmwareVersion.create().get({
                LogUtils.i(tag, "BatteryKey FirmwareVersion get onSuccess:$it")
                post { mTvBatteryVersion?.text = it ?: "N/A" }
            }) {
                LogUtils.i(tag, "BatteryKey FirmwareVersion get onFailure:$it")
                post { mTvBatteryVersion?.text = "N/A" }
            }
        } else {
            mAboutSettingView?.findViewById<View>(R.id.ly_aircraft)?.visibility = View.GONE
        }
    }

    private fun initFlyDb() {
        mTvPreciseDbApp =
            mAboutSettingView?.findViewById(R.id.precise_fly_safe_db_app_value)
        mCheckPreciseDbApp =
            mAboutSettingView?.findViewById(R.id.precise_fly_safe_db_app_check)
        mTvBaseDb = mAboutSettingView?.findViewById(R.id.base_fly_safe_db_value)
        mCheckBaseDb = mAboutSettingView?.findViewById(R.id.base_fly_safe_db_check)
//        mFlyZoneManager = FlyZoneManager(requireContext())
        preciseDbVersion
        baseDbVersion
        mCheckBaseDb?.setOnClickListener {

//            if (mFlyZoneManager != null) {
//                mFlyZoneManager
//                    .getBasicDatabaseState(object :
//                        CompletionCallbackWith<FlyZoneDatabaseState?>() {
//                        fun onSuccess(flyZoneDatabaseState: FlyZoneDatabaseState) {
//                            Log.i(
//                                Companion.TAG,
//                                "getBasicDatabaseState onSuccess :$flyZoneDatabaseState"
//                            )
//                            if (flyZoneDatabaseState.equals(FlyZoneDatabaseState.UP_TO_DATE)) {
//                                ToastUtils.setResultToToast("已经是最新版本")
//                            } else if (flyZoneDatabaseState.equals(FlyZoneDatabaseState.OUT_OF_DATE)) {
//                                mFlyZoneManager
//                                    .setBasicDatabaseUpgradeProgressUpdatedCallback(this@AboutSettingsFragment)
//                                mFlyZoneManager
//                                    .startBasicDatabaseUpgrade(object : CompletionCallback() {
//                                        fun onResult(djiError: DJIError?) {
//                                            Log.i(
//                                                Companion.TAG,
//                                                "startBasicDatabaseUpgrade onResult :$djiError"
//                                            )
//                                            if (djiError == null && mFlyZoneManager != null) {
//                                                post {
//                                                    showUpgradingDialog()
//                                                    mIsUpgrading = true
//                                                }
//                                            } else {
//                                                ToastUtils.setResultToToast("更新失败")
//                                            }
//                                        }
//                                    })
//                            }
//                        }
//
//                        fun onFailure(djiError: DJIError) {
//                            Log.i(Companion.TAG, "getBasicDatabaseState onFailure :$djiError")
//                            ToastUtils.setResultToToast("获取失败")
//                        }
//                    })
//            } else {
            ToastUtils.setResultToToast("无法更新")
//            }
        }
    }

    private val preciseDbVersion: Unit
        private get() {
//            if (mFlyZoneManager != null) {
//                mFlyZoneManager.getPreciseDatabaseVersion(object :
//                    CompletionCallbackWith<String?>() {
//                    fun onSuccess(s: String) {
//                        Log.i(Companion.TAG, "getPreciseDatabaseVersion onSuccess :$s")
//                        post { mTvPreciseDbApp.setText(s) }
//                    }
//
//                    fun onFailure(djiError: DJIError) {
//                        Log.i(Companion.TAG, "getPreciseDatabaseVersion onFailure :$djiError")
//                        post { mTvPreciseDbApp.setText("N/A") }
//                    }
//                })
//            } else {
//                mTvPreciseDbApp?.text = "N/A"
//            }
        }
    private val baseDbVersion: Unit
        private get() {
//            if (mFlyZoneManager != null) {
//                mFlyZoneManager.getBasicDatabaseVersion(object : CompletionCallbackWith<String?>() {
//                    fun onSuccess(s: String) {
//                        Log.i(Companion.TAG, "getBasicDatabaseVersion onSuccess :$s")
//                        post { mTvBaseDb?.text = s }
//                    }
//
//                    fun onFailure(djiError: DJIError) {
//                        Log.i(Companion.TAG, "getBasicDatabaseVersion onFailure :$djiError")
//                        post { mTvBaseDb?.text = "N/A" }
//                    }
//                })
//            } else {
//                mTvBaseDb?.text = "N/A"
//            }
        }

    private fun showUpgradingDialog() {
        if (loadingDialog == null) {
            loadingDialog = ProgressDialog(requireActivity())
            loadingDialog?.setCancelable(false)
        }
        if (loadingDialog != null && loadingDialog!!.isShowing) {
            loadingDialog?.dismiss()
        }
        if (loadingDialog != null) {
            loadingDialog!!.show()
        }
    }

    private fun initSn() {
        mTvRcVersion = mAboutSettingView?.findViewById(R.id.remote_control_value)
        mFcSn = mAboutSettingView?.findViewById(R.id.fc_sn_value)
        mRcSn = mAboutSettingView?.findViewById(R.id.rc_sn_value)
        FlightControllerKey.KeySerialNumber.create().get({
            LogUtils.i(tag, "FlightControllerKey KeySerialNumber get onSuccess:$it")
            post { mFcSn?.text = it ?: "N/A" }
        }) {
            LogUtils.i(tag, "FlightControllerKey KeySerialNumber get onFailure:$it")
            post { mFcSn?.text = "N/A" }
        }
        RemoteControllerKey.KeySerialNumber.create().get({
            LogUtils.i(tag, "RemoteControllerKey KeySerialNumber get onSuccess:$it")
            post { mTvRcVersion?.text = it ?: "N/A" }
        }) {
            LogUtils.i(tag, "RemoteControllerKey KeySerialNumber get onFailure:$it")
            post { mTvRcVersion?.text = "N/A" }
        }
        RemoteControllerKey.KeySerialNumber.create().get({
            LogUtils.i(tag, "RemoteControllerKey KeySerialNumber get onSuccess:$it")
            post { mRcSn?.text = it ?: "N/A" }
        }) {
            LogUtils.i(tag, "RemoteControllerKey KeySerialNumber get onFailure:$it")
            post { mRcSn?.text = "N/A" }
        }
    }

    fun onUpdate(v: Float) {
        Log.i(
            Companion.TAG,
            "setBasicDatabaseUpgradeProgressUpdatedCallback onUpdate :$v;mIsUpgrading:$mIsUpgrading"
        )
        if (mIsUpgrading) {
            post {
                loadingDialog?.setMessage("更新中 $v%")
                if (v == 100f) {
                    if (loadingDialog != null && loadingDialog!!.isShowing) {
                        loadingDialog!!.dismiss()
                    }
                    mIsUpgrading = false
                    ToastUtils.setResultToToast("更新成功！")
                }
            }
            if (v == 100f) {
                baseDbVersion
            }
        }
    }

    companion object {
        private const val TAG = "Patrol@AboutSettingsFragment"
    }
}