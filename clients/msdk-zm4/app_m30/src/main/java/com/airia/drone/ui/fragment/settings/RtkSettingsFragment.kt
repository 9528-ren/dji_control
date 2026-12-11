package com.airia.drone.ui.fragment.settings

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Context
import android.os.Bundle
import android.text.TextUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.constraintlayout.widget.ConstraintLayout
import com.airia.drone.R
import com.airia.drone.core.AiriaAircraft
import com.airia.drone.core.AiriaFlightController.setNetworkServiceStateCallback
import com.airia.drone.ui.adapter.SettingsSpinnerAdapter
import com.airia.drone.ui.fragment.BaseFragment
import com.fczw.aipatrol.util.ToastUtils
import com.tencent.mars.xlog.Log
import dji.rtk.CoordinateSystem
import dji.sdk.keyvalue.value.rtkbasestation.RTKCustomNetworkSetting
import dji.sdk.keyvalue.value.rtkbasestation.RTKReferenceStationSource
import dji.sdk.keyvalue.value.rtkbasestation.RTKServiceState
import dji.sdk.keyvalue.value.rtkbasestation.RTKStationConnetState
import dji.sdk.keyvalue.value.rtkmobilestation.GNSSType
import dji.sdk.keyvalue.value.rtkmobilestation.RTKPositioningSolution
import dji.v5.common.callback.CommonCallbacks
import dji.v5.common.error.IDJIError
import dji.v5.manager.aircraft.rtk.*
import dji.v5.manager.aircraft.rtk.network.INetworkServiceInfoListener
import dji.v5.manager.aircraft.rtk.station.ConnectedRTKStationInfo
import dji.v5.manager.aircraft.rtk.station.ConnectedRTKStationInfoListener
import dji.v5.manager.aircraft.rtk.station.RTKStationConnectStatusListener
import dji.v5.utils.common.DjiSharedPreferencesManager
import dji.v5.utils.common.JsonUtil

/**
 * @author wangyan
 */
class RtkSettingsFragment : BaseFragment() {
    private val mRTKStationManager = RTKCenter.getInstance().rtkStationManager
    private val mQXRTKManager = RTKCenter.getInstance().qxrtkManager
    private val mCustomRTKManager = RTKCenter.getInstance().customRTKManager
    private val mCMCCRTKManager = RTKCenter.getInstance().cmccrtkManager
    var mCoordinateSystem = CoordinateSystem.CGCS2000
    private var mTvBsPower: TextView? = null
    private var mTvBsVoltage: TextView? = null
    private var mTvBsCurrent: TextView? = null
    private var mTvBsTemp: TextView? = null
    private var mTvLowWarning: TextView? = null
    private var mRtkLinking: TextView? = null
    private val mConnectedRTKStationInfoListener =
        ConnectedRTKStationInfoListener { connectedRTKStationInfo: ConnectedRTKStationInfo ->
            updateConnectedRTKStationInfo(connectedRTKStationInfo)
        }
    private var lastRtkSystemStateRefreshTime = System.currentTimeMillis()
    private val mRTKSystemStateListener =
        RTKSystemStateListener { systemState: RTKSystemState -> updateSystemState(systemState) }
    private var lastRtkLocationInfoRefreshTime = System.currentTimeMillis()
    private val mRTKLocationInfoListener =
        RTKLocationInfoListener { locationInfo: RTKLocationInfo -> updateLocationInfo(locationInfo) }
    private var preNetworkServiceChannelState = RTKServiceState.UNKNOWN
    private var mReferenceStationSource = 0
    private var mRtkSettingView: View? = null
    private var mServiceTypeSpinner: Spinner? = null
    private var mCoordinateSpinner: Spinner? = null
    private var mServiceTypeAdapter: SettingsSpinnerAdapter? = null
    private var mCoordinateAdapter: SettingsSpinnerAdapter? = null
    private var mIsServiceTypeClicked = false
    private var mPositionSwitch: Switch? = null
    private var mMaintainAccuracySwitch: Switch? = null
    private var mTvServiceTypeMsg: TextView? = null
    private var mLyRTKStatus: ConstraintLayout? = null
    private var mLyBaseStation: ConstraintLayout? = null
    private var mLyNetRTK: ConstraintLayout? = null
    private var mLyCustomNetRTK: ConstraintLayout? = null
    private var mTvStatus: TextView? = null
    private var mTvTitleRtk: TextView? = null
    private var mTvPositionAircraft: TextView? = null
    private var mTvPositionRtk: TextView? = null
    private var mTvLatitudeAircraft: TextView? = null
    private var mTvLatitudeRtk: TextView? = null
    private var mTvLongitudeAircraft: TextView? = null
    private var mTvLongitudeRtk: TextView? = null
    private var mTvAltitudeAircraft: TextView? = null
    private var mTvAltitudeRtk: TextView? = null
    private var mTvGpsAircraft: TextView? = null
    private var mTvGpsRtk: TextView? = null
    private var mTvBeidouAircraft: TextView? = null
    private var mTvBeidouRtk: TextView? = null
    private var mTvGlonassAircraft: TextView? = null
    private var mTvGlonassRtk: TextView? = null
    private var mTvGalileoAircraft: TextView? = null
    private var mTvGalileoRtk: TextView? = null
    private var mTvStandardDeviationAircraft: TextView? = null
    private val mRTKStationConnectStatusListener =
        RTKStationConnectStatusListener { connetState: RTKStationConnetState ->
            refreshBaseStationLinkStatus(connetState)
        }
    private val mINetworkServiceInfoListener: INetworkServiceInfoListener =
        object : INetworkServiceInfoListener {
            override fun onServiceStateUpdate(state: RTKServiceState) {
                updateServiceState(state)
            }

            override fun onErrorCodeUpdate(code: IDJIError) {
                Log.i(Companion.TAG, "onErrorCodeUpdate code:$code")
                mTvStatus?.text = "GPS信号异常，请移至开阔环境"
            }
        }
    private var mTvPlanPeriod: TextView? = null
    private var mTvPurchasePlan: TextView? = null
    private var mTvCustomSet: TextView? = null
    private var mEtNtripHost: EditText? = null
    private var mEtPort: EditText? = null
    private var mEtUser: EditText? = null
    private var mEtPassword: EditText? = null
    private var mEtMountPoint: EditText? = null
    private var mLowWarningSeekBar: SeekBar? = null
    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        mRtkSettingView = inflater.inflate(R.layout.fragment_settings_rtk, container, false)
        return mRtkSettingView
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        initPosition()
        initMaintainAccuracy()
        initSourceView()
        initServiceType()

//        mEtNtripHost?.setText("120.253.226.97")
//        mEtPort?.setText("8002")
//        mEtUser?.setText("cwpm10082")
//        mEtPassword?.setText("d5n2jp28")
//        mEtMountPoint?.setText("RTCM33_GRCEJ")
    }

    override fun onDetach() {
        setNetworkServiceStateCallback(KEY_RTK_NETWORK, null)
        mRTKStationManager.removeConnectedRTKStationInfoListener(mConnectedRTKStationInfoListener)
        mRTKStationManager.removeRTKStationConnectStatusListener(mRTKStationConnectStatusListener)
        mCMCCRTKManager.removeNetworkRTKServiceInfoListener(mINetworkServiceInfoListener)
        mQXRTKManager.removeNetworkRTKServiceInfoListener(mINetworkServiceInfoListener)
        mCustomRTKManager.removeNetworkRTKServiceInfoListener(mINetworkServiceInfoListener)
        RTKCenter.getInstance().removeRTKLocationInfoListener(mRTKLocationInfoListener)
        RTKCenter.getInstance().removeRTKSystemStateListener(mRTKSystemStateListener)
        super.onDetach()
    }

    private fun initPosition() {
        mPositionSwitch = mRtkSettingView?.findViewById(R.id.switch_position)
        RTKCenter.getInstance().getAircraftRTKModuleEnabled(object :
            CommonCallbacks.CompletionCallbackWithParam<Boolean> {
            override fun onSuccess(aBoolean: Boolean) {
                Log.i(Companion.TAG, " onSuccess :$aBoolean")
                post { mPositionSwitch?.isChecked = aBoolean }
            }

            override fun onFailure(error: IDJIError) {
                Log.i(Companion.TAG, "getAircraftRTKModuleEnabled onFailure :$error")
                post { mPositionSwitch?.isChecked = false }
            }
        })
        mPositionSwitch?.setOnCheckedChangeListener(CompoundButton.OnCheckedChangeListener { compoundButton, b ->
            if (!compoundButton.isPressed) {
                return@OnCheckedChangeListener
            }
            RTKCenter.getInstance()
                .setAircraftRTKModuleEnabled(b, object : CommonCallbacks.CompletionCallback {
                    override fun onSuccess() {
                        Log.i(
                            Companion.TAG,
                            if (b) "手动打开RTK" else "手动关闭rtk $mReferenceStationSource"
                        )
                        if (b) {
                            if (mReferenceStationSource == 1 || mReferenceStationSource == 5) {
                                mRTKStationManager
                                    .removeConnectedRTKStationInfoListener(
                                        mConnectedRTKStationInfoListener
                                    )
                                mRTKStationManager
                                    .removeRTKStationConnectStatusListener(
                                        mRTKStationConnectStatusListener
                                    )
                                mCustomRTKManager.removeNetworkRTKServiceInfoListener(
                                    mINetworkServiceInfoListener
                                )
                                if (mReferenceStationSource == 5) {
                                    mCMCCRTKManager.addNetworkRTKServiceInfoListener(
                                        mINetworkServiceInfoListener
                                    )
                                    startCMCCNetworkService(mCoordinateSystem)
                                } else {
                                    mQXRTKManager.addNetworkRTKServiceInfoListener(
                                        mINetworkServiceInfoListener
                                    )
                                    qXCoordinateAndStart
                                }
                                setNetworkServiceStateCallback(
                                    KEY_RTK_NETWORK,
                                    mINetworkServiceInfoListener
                                )
                            }
                        } else {
                            if (mReferenceStationSource == 5) {
                                stopCMCCNetworkService()
                            } else {
                                stopQXNetworkService()
                            }
                            stopCustomNetworkService()
                        }
                    }

                    override fun onFailure(error: IDJIError) {
                        Log.i(Companion.TAG, "setAircraftRTKModuleEnabled onFailure :$error")
                        post { mPositionSwitch?.isChecked = !b }
                    }
                })
        })
    }

    private fun initMaintainAccuracy() {
        mMaintainAccuracySwitch = mRtkSettingView?.findViewById(R.id.switch_MaintainAccuracy)
        RTKCenter.getInstance().getRTKMaintainAccuracyEnabled(object :
            CommonCallbacks.CompletionCallbackWithParam<Boolean> {
            override fun onSuccess(aBoolean: Boolean) {
                Log.i(Companion.TAG, "getRTKMaintainAccuracyEnabled onSuccess :$aBoolean")
                post { mMaintainAccuracySwitch?.isChecked = aBoolean }
            }

            override fun onFailure(error: IDJIError) {
                Log.i(Companion.TAG, "getRTKMaintainAccuracyEnabled onFailure :$error")
                post { mMaintainAccuracySwitch?.isChecked = false }
            }
        })
        mMaintainAccuracySwitch?.setOnCheckedChangeListener(CompoundButton.OnCheckedChangeListener { compoundButton, b ->
            if (!compoundButton.isPressed) {
                return@OnCheckedChangeListener
            }
            RTKCenter.getInstance()
                .setRTKMaintainAccuracyEnabled(b, object : CommonCallbacks.CompletionCallback {
                    override fun onSuccess() {
                        Log.i(Companion.TAG, "setRTKMaintainAccuracyEnabled onSuccess :$b")
                    }

                    override fun onFailure(error: IDJIError) {
                        Log.i(Companion.TAG, "setRTKMaintainAccuracyEnabled onFailure :$error")
                        post { mMaintainAccuracySwitch?.isChecked = !b }
                    }
                })
        })
    }

    private fun initSourceView() {
        //serviceType
        mServiceTypeSpinner = mRtkSettingView?.findViewById(R.id.spinner_service_type)
        mServiceTypeAdapter = SettingsSpinnerAdapter(
            requireContext(), R.layout.settings_spinner_checked_text, resources
                .getStringArray(R.array.settings_list_rtk_service_type), mServiceTypeSpinner
        )
        mServiceTypeAdapter?.setDropDownViewResource(R.layout.settings_spinner_item_layout)
        mServiceTypeSpinner?.adapter = mServiceTypeAdapter
        mTvServiceTypeMsg = mRtkSettingView?.findViewById(R.id.service_type_msg)

        //base station
        mLyBaseStation = mRtkSettingView?.findViewById(R.id.ly_base_station)
        mTvBsPower = mRtkSettingView?.findViewById(R.id.rtk_power)
        mTvBsVoltage = mRtkSettingView?.findViewById(R.id.rtk_voltage)
        mTvBsCurrent = mRtkSettingView?.findViewById(R.id.rtk_current)
        mTvBsTemp = mRtkSettingView?.findViewById(R.id.rtk_temp)
        mLowWarningSeekBar = mRtkSettingView?.findViewById(R.id.seekbar_rtk_low_battery_warning)
        mTvLowWarning = mRtkSettingView?.findViewById(R.id.tv_rtk_low_battery_warning)
        mRtkLinking = mRtkSettingView?.findViewById(R.id.rtk_linking)
        mRtkLinking?.setOnClickListener { linkingBaseStation() }

        //network rtk
        mLyNetRTK = mRtkSettingView?.findViewById(R.id.ly_network_rtk)
        mTvPlanPeriod = mRtkSettingView?.findViewById(R.id.plan_validity_period_msg)
        mTvPurchasePlan = mRtkSettingView?.findViewById(R.id.purchase_plan)
        mTvPurchasePlan?.setOnClickListener { purchasePlan() }
        mCoordinateSpinner = mRtkSettingView?.findViewById(R.id.spinner_rtk_coordinates)
        mCoordinateAdapter = SettingsSpinnerAdapter(
            requireContext(), R.layout.settings_spinner_checked_text, resources
                .getStringArray(R.array.settings_list_rtk_coordinates), mCoordinateSpinner
        )
        mCoordinateAdapter?.setDropDownViewResource(R.layout.settings_spinner_item_layout)
        mCoordinateSpinner?.adapter = mCoordinateAdapter
        mCoordinateSpinner?.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                adapterView: AdapterView<*>?, view: View?,
                position: Int, l: Long
            ) {
                mCoordinateSystem =
                    if (position == 0) CoordinateSystem.WGS84 else CoordinateSystem.CGCS2000
                when (mReferenceStationSource) {
                    1 -> {
                        startQXNetworkService(mCoordinateSystem)
                    }
                    5 -> {
                        startCMCCNetworkService(mCoordinateSystem)
                    }
                    4 -> {
                        startCustomNetworkService(mCoordinateSystem)
                    }
                }
            }

            override fun onNothingSelected(adapterView: AdapterView<*>?) {}
        }
        mLyCustomNetRTK = mRtkSettingView?.findViewById(R.id.ly_custom_network_rtk)
        mEtNtripHost = mRtkSettingView?.findViewById(R.id.et_ntrip_host)
        mEtPort = mRtkSettingView?.findViewById(R.id.et_port)
        mEtUser = mRtkSettingView?.findViewById(R.id.et_user)
        mEtPassword = mRtkSettingView?.findViewById(R.id.et_password)
        mEtMountPoint = mRtkSettingView?.findViewById(R.id.et_mountpoint)
        mTvCustomSet = mRtkSettingView?.findViewById(R.id.custom_set)
        mTvCustomSet?.setOnClickListener { setCustomNetworkSettings() }
        //status
        mLyRTKStatus = mRtkSettingView?.findViewById(R.id.ly_status)
        mTvStatus = mRtkSettingView?.findViewById(R.id.tv_status)
        mTvTitleRtk = mRtkSettingView?.findViewById(R.id.title_rtk)
        mTvPositionAircraft = mRtkSettingView?.findViewById(R.id.aircraft_positioning)
        mTvPositionRtk = mRtkSettingView?.findViewById(R.id.rtk_positioning)
        mTvLatitudeAircraft = mRtkSettingView?.findViewById(R.id.aircraft_latitude)
        mTvLatitudeRtk = mRtkSettingView?.findViewById(R.id.rtk_latitude)
        mTvLongitudeAircraft = mRtkSettingView?.findViewById(R.id.aircraft_longitude)
        mTvLongitudeRtk = mRtkSettingView?.findViewById(R.id.rtk_longitude)
        mTvAltitudeAircraft = mRtkSettingView?.findViewById(R.id.aircraft_altitude)
        mTvAltitudeRtk = mRtkSettingView?.findViewById(R.id.rtk_altitude)
        mTvGpsAircraft = mRtkSettingView?.findViewById(R.id.aircraft_gps)
        mTvGpsRtk = mRtkSettingView?.findViewById(R.id.rtk_gps)
        mTvBeidouAircraft = mRtkSettingView?.findViewById(R.id.aircraft_beidou)
        mTvBeidouRtk = mRtkSettingView?.findViewById(R.id.rtk_beidou)
        mTvGlonassAircraft = mRtkSettingView?.findViewById(R.id.aircraft_glonass)
        mTvGlonassRtk = mRtkSettingView?.findViewById(R.id.rtk_glonass)
        mTvGalileoAircraft = mRtkSettingView?.findViewById(R.id.aircraft_galileo)
        mTvGalileoRtk = mRtkSettingView?.findViewById(R.id.rtk_galileo)
        mTvStandardDeviationAircraft =
            mRtkSettingView?.findViewById(R.id.aircraft_standard_deviation)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun initServiceType() {
        mServiceTypeSpinner?.isClickable = true
        mServiceTypeSpinner?.setOnTouchListener { _, _ ->
            mIsServiceTypeClicked = true
            false
        }
        RTKCenter.getInstance().getRTKReferenceStationSource(
            object : CommonCallbacks.CompletionCallbackWithParam<RTKReferenceStationSource> {
                override fun onSuccess(rtkReferenceStationSource: RTKReferenceStationSource) {
                    Log.i(
                        Companion.TAG,
                        "getRTKReferenceStationSource onSuccess:${rtkReferenceStationSource.value()}"
                    )
                    mReferenceStationSource = rtkReferenceStationSource.value()
                    changeRTKSource(mReferenceStationSource)
                }

                override fun onFailure(error: IDJIError) {
                    Log.i(Companion.TAG, "getRTKReferenceStationSource onFailure :$error")
                }
            })
        mServiceTypeSpinner?.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                adapterView: AdapterView<*>?, view: View?,
                position: Int, l: Long
            ) {
                if (!mIsServiceTypeClicked) {
                    return
                }
                mIsServiceTypeClicked = false
                if (position == 0) {
                    RTKCenter.getInstance()
                        .setRTKReferenceStationSource(
                            RTKReferenceStationSource.NONE,
                            object : CommonCallbacks.CompletionCallback {
                                override fun onSuccess() {
                                    Log.i(
                                        Companion.TAG,
                                        "setRTKReferenceStationSource NONE onSuccess"
                                    )
                                    changeRTKSource(RTKReferenceStationSource.NONE.value())
                                }

                                override fun onFailure(error: IDJIError) {
                                    Log.i(
                                        Companion.TAG,
                                        "setRTKReferenceStationSource NONE onFailure:$error"
                                    )
                                }
                            })
                } else if (position == 1) {
                    RTKCenter.getInstance()
                        .setRTKReferenceStationSource(
                            RTKReferenceStationSource.BASE_STATION,
                            object : CommonCallbacks.CompletionCallback {
                                override fun onSuccess() {
                                    Log.i(
                                        Companion.TAG,
                                        "setRTKReferenceStationSource BASE_STATION onSuccess"
                                    )
                                    changeRTKSource(RTKReferenceStationSource.BASE_STATION.value())
                                }

                                override fun onFailure(error: IDJIError) {
                                    Log.i(
                                        Companion.TAG,
                                        "setRTKReferenceStationSource BASE_STATION onFailure:$error"
                                    )
                                }
                            })
                } else if (position == 2) {
                    RTKCenter.getInstance()
                        .setRTKReferenceStationSource(
                            RTKReferenceStationSource.QX_NETWORK_SERVICE,
                            object : CommonCallbacks.CompletionCallback {
                                override fun onSuccess() {
                                    Log.i(
                                        Companion.TAG,
                                        "setRTKReferenceStationSource QX_NETWORK_SERVICE onSuccess"
                                    )
                                    changeRTKSource(RTKReferenceStationSource.QX_NETWORK_SERVICE.value())
                                }

                                override fun onFailure(error: IDJIError) {
                                    Log.i(
                                        Companion.TAG,
                                        "setRTKReferenceStationSource QX_NETWORK_SERVICE onFailure:$error"
                                    )
                                }
                            })
                } else if (position == 3) {
                    RTKCenter.getInstance()
                        .setRTKReferenceStationSource(
                            RTKReferenceStationSource.CUSTOM_NETWORK_SERVICE,
                            object : CommonCallbacks.CompletionCallback {
                                override fun onSuccess() {
                                    Log.i(
                                        Companion.TAG,
                                        "setRTKReferenceStationSource CUSTOM_NETWORK_SERVICE onSuccess"
                                    )
                                    changeRTKSource(RTKReferenceStationSource.CUSTOM_NETWORK_SERVICE.value())
                                }

                                override fun onFailure(error: IDJIError) {
                                    Log.i(
                                        Companion.TAG,
                                        "setRTKReferenceStationSource CUSTOM_NETWORK_SERVICE onFailure:$error"
                                    )
                                }
                            })
                } else if (position == 4) {
                    RTKCenter.getInstance()
                        .setRTKReferenceStationSource(
                            RTKReferenceStationSource.NTRIP_NETWORK_SERVICE,
                            object : CommonCallbacks.CompletionCallback {
                                override fun onSuccess() {
                                    Log.i(
                                        Companion.TAG,
                                        "setRTKReferenceStationSource NTRIP_NETWORK_SERVICE onSuccess"
                                    )
                                    changeRTKSource(RTKReferenceStationSource.NTRIP_NETWORK_SERVICE.value())
                                }

                                override fun onFailure(error: IDJIError) {
                                    Log.i(
                                        Companion.TAG,
                                        "setRTKReferenceStationSource NTRIP_NETWORK_SERVICE onFailure:$error"
                                    )
                                }
                            })
                }
            }

            override fun onNothingSelected(adapterView: AdapterView<*>?) {
                Log.d(Companion.TAG, "on noting ReferenceStationSource selected")
            }
        }
        RTKCenter.getInstance().addRTKLocationInfoListener(mRTKLocationInfoListener)
        RTKCenter.getInstance().addRTKSystemStateListener(mRTKSystemStateListener)
        //        initBaseStationBatteryInfo();
    }

    @SuppressLint("SetTextI18n")
    private fun changeRTKSource(type: Int) {
        // 0 = NONE ， 1= 网络RTK(QX) ，2 = D-RTK2基站， 3 = 暂无 ，4 = 自定义网络rtk,5= 网络RTK(CMCC)
        when (type) {
            0 -> {
                post {
                    mServiceTypeSpinner?.setSelection(0)
                    mLyBaseStation?.visibility = View.GONE
                    mLyNetRTK?.visibility = View.GONE
                    mLyCustomNetRTK?.visibility = View.GONE
                    mLyRTKStatus?.visibility = View.GONE
                    mTvServiceTypeMsg?.visibility = View.INVISIBLE
                }
                mRTKStationManager.removeConnectedRTKStationInfoListener(
                    mConnectedRTKStationInfoListener
                )
                mRTKStationManager.removeRTKStationConnectStatusListener(
                    mRTKStationConnectStatusListener
                )
                setNetworkServiceStateCallback(KEY_RTK_NETWORK, null)
                if (AiriaAircraft.isMavic3_Enterprice()) {
                    mCMCCRTKManager.removeNetworkRTKServiceInfoListener(mINetworkServiceInfoListener)
                } else {
                    mQXRTKManager.removeNetworkRTKServiceInfoListener(mINetworkServiceInfoListener)
                }
                mCustomRTKManager.removeNetworkRTKServiceInfoListener(mINetworkServiceInfoListener)
            }
            2 -> {
                post {
                    mServiceTypeSpinner?.setSelection(1)
                    mLyBaseStation?.visibility = View.VISIBLE
                    mLyNetRTK?.visibility = View.GONE
                    mLyCustomNetRTK?.visibility = View.GONE
                    mLyRTKStatus?.visibility = View.VISIBLE
                    mTvServiceTypeMsg?.visibility = View.VISIBLE
                    mTvServiceTypeMsg?.text = "请确保D-RTK 2 移动站处于空旷地带，切勿挪动架设位置"
                    mTvTitleRtk?.text = "D-RTK 2 移动站"
                }
                setNetworkServiceStateCallback(KEY_RTK_NETWORK, null)
                mRTKStationManager.addConnectedRTKStationInfoListener(
                    mConnectedRTKStationInfoListener
                )
                mRTKStationManager.addRTKStationConnectStatusListener(
                    mRTKStationConnectStatusListener
                )
                if (AiriaAircraft.isMavic3_Enterprice()) {
                    mCMCCRTKManager.removeNetworkRTKServiceInfoListener(mINetworkServiceInfoListener)
                } else {
                    mQXRTKManager.removeNetworkRTKServiceInfoListener(mINetworkServiceInfoListener)
                }
                mCustomRTKManager.removeNetworkRTKServiceInfoListener(mINetworkServiceInfoListener)
            }
            1 -> {
                post {
                    mServiceTypeSpinner?.setSelection(2)
                    mLyBaseStation?.visibility = View.GONE
                    mLyNetRTK?.visibility = View.VISIBLE
                    mLyCustomNetRTK?.visibility = View.GONE
                    mLyRTKStatus?.visibility = View.VISIBLE
                    mTvServiceTypeMsg?.visibility = View.VISIBLE
                    mTvServiceTypeMsg?.text = "你正在接收RTK网络信号，请确保网络连接正常"
                    mTvTitleRtk?.text = "网络RTK(千寻)"
                }
                mRTKStationManager.removeConnectedRTKStationInfoListener(
                    mConnectedRTKStationInfoListener
                )
                mRTKStationManager.removeRTKStationConnectStatusListener(
                    mRTKStationConnectStatusListener
                )
                setNetworkServiceStateCallback(KEY_RTK_NETWORK, mINetworkServiceInfoListener)
                mCustomRTKManager.removeNetworkRTKServiceInfoListener(mINetworkServiceInfoListener)
                stopCustomNetworkService()
                mQXRTKManager.addNetworkRTKServiceInfoListener(mINetworkServiceInfoListener)
                qXCoordinateAndStart
            }

            5 -> {
                post {
                    mServiceTypeSpinner?.setSelection(4)
                    mLyBaseStation?.visibility = View.GONE
                    mLyNetRTK?.visibility = View.VISIBLE
                    mLyCustomNetRTK?.visibility = View.GONE
                    mLyRTKStatus?.visibility = View.VISIBLE
                    mTvServiceTypeMsg?.visibility = View.VISIBLE
                    mTvServiceTypeMsg?.text = "你正在接收RTK网络信号，请确保网络连接正常"
                    mTvTitleRtk?.text = "网络RTK(CMCC)"
                }
                mRTKStationManager.removeConnectedRTKStationInfoListener(
                    mConnectedRTKStationInfoListener
                )
                mRTKStationManager.removeRTKStationConnectStatusListener(
                    mRTKStationConnectStatusListener
                )
                setNetworkServiceStateCallback(KEY_RTK_NETWORK, mINetworkServiceInfoListener)
                mCustomRTKManager.removeNetworkRTKServiceInfoListener(mINetworkServiceInfoListener)
                stopCustomNetworkService()
                mCMCCRTKManager.addNetworkRTKServiceInfoListener(mINetworkServiceInfoListener)
                startCMCCNetworkService(mCoordinateSystem)
            }
            4 -> {
                post {
                    mServiceTypeSpinner?.setSelection(3)
                    mLyBaseStation?.visibility = View.GONE
                    mLyNetRTK?.visibility = View.GONE
                    mLyCustomNetRTK?.visibility = View.VISIBLE
                    mLyRTKStatus?.visibility = View.VISIBLE
                    mTvServiceTypeMsg?.visibility = View.VISIBLE
                    mTvServiceTypeMsg?.text = "你正在接收RTK网络信号，请确保网络连接正常"
                    mTvTitleRtk?.text = "自定义网络RTK"
                    customNetworkSettings
                }
                mRTKStationManager.removeConnectedRTKStationInfoListener(
                    mConnectedRTKStationInfoListener
                )
                mRTKStationManager.removeRTKStationConnectStatusListener(
                    mRTKStationConnectStatusListener
                )
                setNetworkServiceStateCallback(KEY_RTK_NETWORK, mINetworkServiceInfoListener)
                mCMCCRTKManager.removeNetworkRTKServiceInfoListener(mINetworkServiceInfoListener)
                stopCMCCNetworkService()
                mQXRTKManager.removeNetworkRTKServiceInfoListener(mINetworkServiceInfoListener)
                stopQXNetworkService()
                mCustomRTKManager.addNetworkRTKServiceInfoListener(mINetworkServiceInfoListener)
            }
        }
    }

    private val qXCoordinateAndStart: Unit
        private get() {
            mQXRTKManager
                .getNetworkRTKCoordinateSystem(object :
                    CommonCallbacks.CompletionCallbackWithParam<CoordinateSystem> {
                    override fun onSuccess(coordinateSystem: CoordinateSystem) {
                        Log.i(Companion.TAG, "getQXCoordinateAndStart onSuccess:$coordinateSystem")
                        post { mCoordinateSpinner?.setSelection(if (coordinateSystem == CoordinateSystem.WGS84) 0 else 1) }
                        startQXNetworkService(coordinateSystem)
                    }

                    override fun onFailure(error: IDJIError) {
                        Log.i(Companion.TAG, "getQXCoordinateAndStart onFailure :$error")
                    }
                })
        }

    private fun linkingBaseStation() {
        AlertDialog.Builder(requireContext(), R.style.myDialogTheme)
            .setTitle("提示")
            .setMessage("确认要进行对频吗？")
            .setPositiveButton("确认") { _, _ ->
                mRTKStationManager.startSearchRTKStation(object :
                    CommonCallbacks.CompletionCallback {
                    override fun onSuccess() {
                        mRTKStationManager.addSearchRTKStationListener { rtkStationInfos ->
                            Log.i(
                                Companion.TAG,
                                "addSearchRTKStationListener :${rtkStationInfos.size}"
                            )
                            if (rtkStationInfos.size > 0) {
                                Log.i(
                                    Companion.TAG,
                                    "addSearchRTKStationListener :${rtkStationInfos[0].stationId}"
                                )
                                mRTKStationManager.startConnectToRTKStation(
                                    rtkStationInfos[0].stationId,
                                    object : CommonCallbacks.CompletionCallback {
                                        override fun onSuccess() {
                                            mRTKStationManager
                                                .addRTKStationConnectStatusListener(
                                                    mRTKStationConnectStatusListener
                                                )
                                        }

                                        override fun onFailure(
                                            error: IDJIError
                                        ) {
                                        }
                                    })
                            }
                        }
                    }

                    override fun onFailure(error: IDJIError) {}
                })
            }.setNegativeButton("取消", null).show()
    }

    private fun purchasePlan() {}
    private fun startQXNetworkService(coordinateSystem: CoordinateSystem) {
        mQXRTKManager.stopNetworkRTKService(object : CommonCallbacks.CompletionCallback {
            override fun onSuccess() {
                Log.i(Companion.TAG, "stopQXNetworkService stop onSuccess :$coordinateSystem")
                mQXRTKManager.startNetworkRTKService(
                    coordinateSystem,
                    object : CommonCallbacks.CompletionCallback {
                        override fun onSuccess() {
                            Log.i(
                                Companion.TAG,
                                "startQXNetworkService start onSuccess :$coordinateSystem"
                            )
                        }

                        override fun onFailure(error: IDJIError) {
                            Log.i(
                                Companion.TAG,
                                "startQXNetworkService start onFailure :$coordinateSystem $error"
                            )
                        }
                    })
            }

            override fun onFailure(error: IDJIError) {
                Log.i(
                    Companion.TAG,
                    "stopQXNetworkService stop onFailure :$coordinateSystem $error"
                )
            }
        })
    }

    private fun stopQXNetworkService() {
        mQXRTKManager.stopNetworkRTKService(object : CommonCallbacks.CompletionCallback {
            override fun onSuccess() {
                Log.i(Companion.TAG, "stopQXNetworkService onSuccess ")
            }

            override fun onFailure(error: IDJIError) {
                Log.i(Companion.TAG, "stopQXNetworkService onFailure: $error")
            }
        })
    }

    @get:SuppressLint("SetTextI18n")
    private val customNetworkSettings: Unit
        get() {
            val rtkCustomNetworkSetting = JsonUtil.toBean(
                getCurrentCustomNetworkRTKSettingCache(context),
                RTKCustomNetworkSetting::class.java
            )
            if (rtkCustomNetworkSetting != null) {
                mEtNtripHost?.setText(rtkCustomNetworkSetting.getServerAddress())
                mEtPort?.setText(rtkCustomNetworkSetting.getPort().toString())
                mEtUser?.setText(rtkCustomNetworkSetting.getUserName())
                mEtPassword?.setText(rtkCustomNetworkSetting.getPassword())
                mEtMountPoint?.setText(rtkCustomNetworkSetting.getMountPoint())
            }else{
                mEtNtripHost?.setText("120.253.226.97")
                mEtPort?.setText("8002")
                mEtUser?.setText("cwpm10082")
                mEtPassword?.setText("d5n2jp28")
                mEtMountPoint?.setText("RTCM33_GRCEJ")
            }
        }

    private fun getCurrentCustomNetworkRTKSettingCache(context: Context?): String {
        val defaultSettings = RTKCustomNetworkSetting(
            "",
            0,
            "",
            "",
            ""
        )
        context?.let {
            return DjiSharedPreferencesManager.getString(
                context,
                CUSTOM_RTK_SETTING_CACHE,
                defaultSettings.toString()
            )
        }
        return defaultSettings.toString()
    }

    private fun setCustomNetworkSettings() {
        if (TextUtils.isEmpty(mEtNtripHost?.text) || TextUtils.isEmpty(mEtPort?.text) ||
            TextUtils.isEmpty(mEtUser?.text) || TextUtils.isEmpty(mEtPassword?.text) ||
            TextUtils.isEmpty(mEtMountPoint?.text)
        ) {
            ToastUtils.setResultToToast("未填写全部信息")
            return
        }
        val rtkCustomNetworkSetting = RTKCustomNetworkSetting()
        if (!TextUtils.isEmpty(mEtMountPoint?.text)) {
            rtkCustomNetworkSetting.setPort(mEtPort?.text.toString().toInt())
        }
        rtkCustomNetworkSetting.setServerAddress(mEtNtripHost?.text.toString().trim { it <= ' ' })
        rtkCustomNetworkSetting.setUserName(mEtUser?.text.toString().trim { it <= ' ' })
        rtkCustomNetworkSetting.setPassword(mEtPassword?.text.toString().trim { it <= ' ' })
        rtkCustomNetworkSetting.setMountPoint(mEtMountPoint?.text.toString().trim { it <= ' ' })
        mCustomRTKManager.customNetworkRTKSettings = rtkCustomNetworkSetting
        context?.let {
            DjiSharedPreferencesManager.putString(
                it,
                CUSTOM_RTK_SETTING_CACHE,
                rtkCustomNetworkSetting.toString()
            )
        }
        customCoordinateAndStart
    }

    private val customCoordinateAndStart: Unit
        get() {
            startCustomNetworkService(null)
            mCustomRTKManager
                .getNetworkRTKCoordinateSystem(object :
                    CommonCallbacks.CompletionCallbackWithParam<CoordinateSystem> {
                    override fun onSuccess(coordinateSystem: CoordinateSystem) {
                        Log.i(
                            Companion.TAG,
                            "getCustomCoordinateAndStart onSuccess:$coordinateSystem"
                        )
                        post { mCoordinateSpinner?.setSelection(if (coordinateSystem == CoordinateSystem.WGS84) 0 else 1) }
                    }

                    override fun onFailure(error: IDJIError) {
                        Log.i(Companion.TAG, "getCustomCoordinateAndStart onFailure :$error")
                    }
                })
        }

    private fun startCustomNetworkService(coordinateSystem: CoordinateSystem?) {
        mCustomRTKManager.stopNetworkRTKService(object : CommonCallbacks.CompletionCallback {
            override fun onSuccess() {
                Log.i(Companion.TAG, "startCustomNetworkService stop onSuccess :$coordinateSystem")
                mCustomRTKManager.startNetworkRTKService(
                    coordinateSystem,
                    object : CommonCallbacks.CompletionCallback {
                        override fun onSuccess() {
                            Log.i(
                                Companion.TAG,
                                "startCustomNetworkService start onSuccess :$coordinateSystem"
                            )
                        }

                        override fun onFailure(error: IDJIError) {
                            Log.i(
                                Companion.TAG,
                                "startCustomNetworkService start onFailure :$coordinateSystem $error"
                            )
                        }
                    })
            }

            override fun onFailure(error: IDJIError) {
                Log.i(
                    Companion.TAG,
                    "startCustomNetworkService stop onFailure :$coordinateSystem $error"
                )
            }
        })
    }

    private fun stopCustomNetworkService() {
        mCustomRTKManager.stopNetworkRTKService(object : CommonCallbacks.CompletionCallback {
            override fun onSuccess() {
                Log.i(Companion.TAG, "stopCustomNetworkService onSuccess ")
            }

            override fun onFailure(error: IDJIError) {
                Log.i(Companion.TAG, "stopCustomNetworkService onFailure: $error")
            }
        })
    }

    private fun startCMCCNetworkService(coordinateSystem: CoordinateSystem) {
        mCMCCRTKManager.stopNetworkRTKService(object : CommonCallbacks.CompletionCallback {
            override fun onSuccess() {
                Log.i(Companion.TAG, "startCMCCNetworkService stop onSuccess :$coordinateSystem")
                mCMCCRTKManager.startNetworkRTKService(
                    coordinateSystem,
                    object : CommonCallbacks.CompletionCallback {
                        override fun onSuccess() {
                            Log.i(
                                Companion.TAG,
                                "startCMCCNetworkService start onSuccess :$coordinateSystem"
                            )
                        }

                        override fun onFailure(error: IDJIError) {
                            Log.i(
                                Companion.TAG,
                                "startCMCCNetworkService start onFailure :$coordinateSystem $error"
                            )
                        }
                    })
            }

            override fun onFailure(error: IDJIError) {
                Log.i(
                    Companion.TAG,
                    "stopQXNetworkService stop onFailure :$coordinateSystem $error"
                )
            }
        })
    }

    private fun stopCMCCNetworkService() {
        mCMCCRTKManager.stopNetworkRTKService(object : CommonCallbacks.CompletionCallback {
            override fun onSuccess() {
                Log.i(Companion.TAG, "stopCMCCNetworkService onSuccess ")
            }

            override fun onFailure(error: IDJIError) {
                Log.i(Companion.TAG, "stopCMCCNetworkService onFailure: $error")
            }
        })
    }

    @SuppressLint("SetTextI18n")
    private fun updateLocationInfo(locationInfo: RTKLocationInfo) {
        if (locationInfo == null || locationInfo.rtkLocation == null) {
            return
        }
        if (System.currentTimeMillis() - lastRtkLocationInfoRefreshTime < 800) {
            return
        }
        lastRtkLocationInfoRefreshTime = System.currentTimeMillis()
        post {
            if (locationInfo.rtkLocation != null) {
                if (locationInfo.rtkLocation.getPositioningSolution() != null) {
                    when (locationInfo.rtkLocation.getPositioningSolution()) {

                        RTKPositioningSolution.FLOAT -> {
                            mTvPositionAircraft?.text = "FLOAT"
                        }
                        RTKPositioningSolution.SINGLE_POINT -> {
                            mTvPositionAircraft?.text = "SINGLE"
                        }
                        RTKPositioningSolution.FIXED_POINT -> {
                            mTvPositionAircraft?.text = "FIX"
                        }

                        else -> {}
                    }
                }
                if (locationInfo.rtkLocation.mobileStationLocation != null) {
                    mTvLatitudeAircraft?.text =
                        locationInfo.rtkLocation.mobileStationLocation.getLatitude().toString()
                    mTvLongitudeAircraft?.text =
                        locationInfo.rtkLocation.mobileStationLocation.getLongitude().toString()
                }
                mTvAltitudeAircraft?.text =
                    locationInfo.rtkLocation.mobileStationLocation.altitude.toString()
                mTvStandardDeviationAircraft?.text = """
                ${locationInfo.rtkLocation.getStdLatitude()}m
                ${locationInfo.rtkLocation.getStdLongitude()}m
                ${locationInfo.rtkLocation.getStdAltitude()}m
                """.trimIndent()
                if (locationInfo.rtkLocation.getBaseStationLocation() != null) {
                    mTvLatitudeRtk?.text = locationInfo.rtkLocation.getBaseStationLocation()
                        .getLatitude().toString()
                    mTvLongitudeRtk?.text = locationInfo.rtkLocation.getBaseStationLocation()
                        .getLongitude().toString()
                    mTvAltitudeRtk?.text =
                        locationInfo.rtkLocation.getBaseStationLocation().getAltitude().toString()
                }
            }
        }
    }

    @SuppressLint("SetTextI18n")
    private fun updateSystemState(systemState: RTKSystemState) {
        if (System.currentTimeMillis() - lastRtkSystemStateRefreshTime < 800) {
            return
        }
        lastRtkSystemStateRefreshTime = System.currentTimeMillis()
        post {
            if (systemState.satelliteInfo != null) {
                val mobileStationReceiver1Infos = systemState
                    .satelliteInfo.mobileStationReceiver1Info
                for (i in mobileStationReceiver1Infos.indices) {
                    if (mobileStationReceiver1Infos[i].getType() == GNSSType.GPS) {
                        mTvGpsAircraft!!.text =
                            mobileStationReceiver1Infos[i].getCount().toString()
                    }
                    if (mobileStationReceiver1Infos[i].getType() == GNSSType.BEIDOU) {
                        mTvBeidouAircraft?.text =
                            mobileStationReceiver1Infos[i].getCount().toString()
                    }
                    if (mobileStationReceiver1Infos[i].getType() == GNSSType.GLONASS) {
                        mTvGlonassAircraft?.text =
                            mobileStationReceiver1Infos[i].getCount().toString()
                    }
                    if (mobileStationReceiver1Infos[i].getType() == GNSSType.GALILEO) {
                        mTvGalileoAircraft?.text =
                            mobileStationReceiver1Infos[i].getCount().toString()
                    }
                }
                val baseStationReceiverInfos = systemState.satelliteInfo.baseStationReceiverInfo
                for (i in baseStationReceiverInfos.indices) {
                    if (baseStationReceiverInfos[i].getType() == GNSSType.GPS) {
                        mTvGpsRtk?.text = baseStationReceiverInfos[i].getCount().toString()
                    }
                    if (baseStationReceiverInfos[i].getType() == GNSSType.BEIDOU) {
                        mTvBeidouRtk?.text = baseStationReceiverInfos[i].getCount().toString()
                    }
                    if (baseStationReceiverInfos[i].getType() == GNSSType.GLONASS) {
                        mTvGlonassRtk?.text = baseStationReceiverInfos[i].getCount().toString()
                    }
                    if (baseStationReceiverInfos[i].getType() == GNSSType.GALILEO) {
                        mTvGalileoRtk?.text = baseStationReceiverInfos[i].getCount().toString()
                    }
                }
            }
        }
    }

    private fun refreshBaseStationLinkStatus(connetState: RTKStationConnetState) {
        post {
            when (connetState) {
                RTKStationConnetState.SCANNING -> {
                    mTvStatus?.text = "扫描中"
                }
                RTKStationConnetState.CONNECTING -> {
                    mTvStatus?.text = "连接中"
                }
                RTKStationConnetState.CONNECTED -> {
                    mTvStatus?.text = "已连接"
                }
                else -> {
                    mTvStatus?.text = "未连接"
                }
            }
        }
    }

    @SuppressLint("SetTextI18n")
    private fun updateConnectedRTKStationInfo(connectedRTKStationInfo: ConnectedRTKStationInfo) {
        Log.i(
            Companion.TAG, "updateConnectedRTKStationInfo getBatteryCapacityPercent :" +
                    connectedRTKStationInfo.batteryCapacityPercent + "; getBatteryVoltage :" +
                    connectedRTKStationInfo.batteryVoltage + "; getBatteryCurrent:" +
                    connectedRTKStationInfo.batteryCurrent + "; getBatteryTemperature :" +
                    connectedRTKStationInfo.batteryTemperature
        )
        post {
            mTvBsPower?.text = connectedRTKStationInfo.batteryCapacityPercent.toString()
            mTvBsVoltage?.text = connectedRTKStationInfo.batteryVoltage.toString()
            mTvBsCurrent?.text = connectedRTKStationInfo.batteryCurrent.toString()
            mTvBsTemp?.text = connectedRTKStationInfo.batteryTemperature.toFloat().toString()
        }
    }

    @SuppressLint("SetTextI18n")
    private fun updateServiceState(state: RTKServiceState) {
        if (preNetworkServiceChannelState != state) {
            Log.i(
                Companion.TAG,
                "updateServiceState state:" + state + ";preNetworkServiceChannelState:" +
                        preNetworkServiceChannelState
            )
            preNetworkServiceChannelState = state
            post {
                when (state) {
                    RTKServiceState.RTCM_CONNECTED, RTKServiceState.RTCM_NORMAL, RTKServiceState.RTCM_USER_HAS_ACTIVATE, RTKServiceState.RTCM_USER_ACCOUNT_EXPIRES_SOON, RTKServiceState.RTCM_USE_DEFAULT_MOUNT_POINT, RTKServiceState.TRANSMITTING -> mTvStatus?.text =
                        "已连接RTK服务"
                    RTKServiceState.RTCM_AUTH_FAILED, RTKServiceState.LOGIN_FAILURE -> mTvStatus?.text =
                        "验证失败"
                    RTKServiceState.RTCM_USER_NOT_BOUNDED -> mTvStatus?.text = "账号未注册"
                    RTKServiceState.SERVICE_SUSPENSION -> mTvStatus?.text = "暂停账户…"
                    RTKServiceState.RTCM_USER_NOT_ACTIVATED -> mTvStatus?.text = "账号未激活"
                    RTKServiceState.RTCM_ILLEGAL_UTC_TIME, RTKServiceState.ACCOUNT_EXPIRED -> mTvStatus?.text =
                        "时间验证失败"
                    RTKServiceState.NETWORK_NOT_REACHABLE -> mTvStatus?.text = "网络不可用"
                    RTKServiceState.RTCM_SET_COORDINATE_FAILURE -> mTvStatus?.text = "设置网络RTK坐标系失败"
                    RTKServiceState.RTCM_CONNECTING, RTKServiceState.READY -> mTvStatus?.text =
                        "连接中"
                    RTKServiceState.ACCOUNT_ERROR -> mTvStatus?.text = "账户错误"
                    RTKServiceState.CONNECTING -> mTvStatus?.text = "连接到服务器…"
                    RTKServiceState.INVALID_REQUEST -> mTvStatus?.text = "请求被服务器拒绝"
                    RTKServiceState.SERVER_NOT_REACHABLE -> mTvStatus?.text = "连接到服务器失败"
                    RTKServiceState.DISABLED -> mTvStatus?.text = "网络服务未启动"
                    RTKServiceState.AIRCRAFT_DISCONNECTED -> mTvStatus?.text = "飞机未连接"
                    else -> mTvStatus?.text = "未连接"
                }
            }
        }
    }

    companion object {
        private const val TAG = "Patrol@RtkSettingsFragment"
        private const val KEY_RTK_NETWORK = 11
        const val CUSTOM_RTK_SETTING_CACHE = "customRTKSettingChache"
    }
}