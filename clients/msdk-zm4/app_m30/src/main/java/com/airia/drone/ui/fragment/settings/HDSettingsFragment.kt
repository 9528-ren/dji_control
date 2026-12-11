package com.airia.drone.ui.fragment.settings

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import com.airia.drone.R
import com.airia.drone.core.AiriaDroneController.isAircraftConnect
import com.airia.drone.data.AiriaDroneStatus
import com.airia.drone.ui.adapter.SettingsSpinnerAdapter
import com.airia.drone.ui.fragment.BaseFragment
import com.fczw.aipatrol.util.ToastUtils
import com.tencent.mars.xlog.Log
import dji.sdk.keyvalue.key.AirLinkKey
import dji.sdk.keyvalue.key.DJIKey
import dji.sdk.keyvalue.value.airlink.Bandwidth
import dji.sdk.keyvalue.value.airlink.FrequencyBand
import dji.sdk.keyvalue.value.airlink.FrequencyInterferenceInfo
import dji.sdk.keyvalue.value.airlink.WlmDongleWorkState
import dji.v5.common.callback.CommonCallbacks
import dji.v5.common.error.IDJIError
import dji.v5.et.cancelListen
import dji.v5.et.create
import dji.v5.et.get
import dji.v5.et.listen
import dji.v5.manager.aircraft.lte.LTELinkType
import dji.v5.manager.aircraft.lte.LTEManager
import java.util.*

/**
 * @author wangyan
 */
class HDSettingsFragment : BaseFragment() {
    private var mHDSettingView: View? = null
    private var mImageTransmissionSpinner: Spinner? = null
    private var mAppOutputSpinner: Spinner? = null
    private val mHDModeSpinner: Spinner? = null
    private var mImageTransmissionAdapter: SettingsSpinnerAdapter? = null
    private var mAppOutputAdapter: SettingsSpinnerAdapter? = null
    private val mHDModeAdapter: SettingsSpinnerAdapter? = null
    private var mIsImageTransmissionClicked = false
    private var mBindWidthSeekBar: SeekBar? = null
    private var mTvHdmi: TextView? = null
    private var mTvAv: TextView? = null
    private var mTvWorkFrequency: TextView? = null
    private var mTvSignalStrength: TextView? = null
    private var mTvInterfereSignalStrength: TextView? = null
    private var mTvDownLinkBandWidth: TextView? = null
    private var mTvRate: TextView? = null
    private var mSwLteEnable: Switch? = null
    private var mTvLteSetting: TextView? = null
    private var mTvLteAuthenticate: TextView? = null
    private var mTvLteAircrafDongleInfo: TextView? = null
    private var mTvLteRcDongleInfo: TextView? = null
    private var mTvLteAuthenticateInfo: TextView? = null
    private var mTvLteLinkInfo: TextView? = null
    private var mTvlteAuthenticateInfo: TextView? = null

    private var mIsAuthenticateSucceed: Boolean? = null
    private var mLTELinkType: LTELinkType? = null
    private var mRcDongleState: WlmDongleWorkState? = null
    private var mAircrafState: WlmDongleWorkState? = null
    private var mLTEEnhancedTransmissionType: LTELinkType? = null
    private var mLTEAuthenticatedPhoneNumber: String? = null
    private var mIsLteEnable: Boolean? = null
    private var AirLinkKeyKeySignalQuality: DJIKey<Int?>? = null;
    private var AirLinkKeyKeyFrequencyInterference: DJIKey<List<FrequencyInterferenceInfo>?>? =
        null;
    private var AirLinkKeyKeyBandwidth: DJIKey<Bandwidth?>? = null;
    private var AirLinkKeyKeyVideoDataRate: DJIKey<Double?>? = null


    @SuppressLint("SetTextI18n")
    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        mHDSettingView = inflater.inflate(R.layout.fragment_settings_hd, container, false)
        refreshView()
        initWorkFrequency()
        initSignalStrength()
        initLteAuthenticate()
        initOther()
        return mHDSettingView
    }

    override fun onDestroyView() {
        super.onDestroyView()
        AirLinkKeyKeySignalQuality?.cancelListen(this)
        AirLinkKeyKeyBandwidth?.cancelListen(this)
        AirLinkKeyKeyFrequencyInterference?.cancelListen(this)
        AirLinkKeyKeyVideoDataRate?.cancelListen(this)
    }

    override fun onResume() {
        super.onResume()
        refreshView()
        refreshLTEInfo()
    }

    private fun refreshView() {
        if (isAircraftConnect()) {
            mHDSettingView?.findViewById<View>(R.id.ly_signal_detail)?.visibility = View.VISIBLE
            mHDSettingView?.findViewById<View>(R.id.ly_other)?.visibility = View.GONE
        } else {
            mHDSettingView?.findViewById<View>(R.id.ly_signal_detail)?.visibility = View.GONE
            mHDSettingView?.findViewById<View>(R.id.ly_other)?.visibility = View.VISIBLE
        }
    }

    private fun initWorkFrequency() {
        mTvWorkFrequency = mHDSettingView?.findViewById(R.id.work_frequency_value)
        AirLinkKey.KeyFrequencyBand.create().get({
            Log.i(Companion.TAG, "KeyFrequencyBand get onSuccess :$it")
            post {
                when (it) {
                    FrequencyBand.BAND_2_DOT_4G -> {
                        mTvWorkFrequency?.text = "2.4G"
                    }

                    FrequencyBand.BAND_5_DOT_8G -> {
                        mTvWorkFrequency?.text = "5.8G"
                    }

                    FrequencyBand.BAND_MULTI -> {
                        mTvWorkFrequency?.text = "双频"
                    }

                    FrequencyBand.UNKNOWN -> {
                        mTvWorkFrequency?.text = "unknown"
                    }

                    else -> {}
                }
            }
        }) {
            Log.i(Companion.TAG, "KeyFrequencyBand get  onFailure :$it")
            post { mTvWorkFrequency?.text = "unknown" }
        }
    }

    @SuppressLint("SetTextI18n")
    private fun initSignalStrength() {
        mTvSignalStrength = mHDSettingView?.findViewById(R.id.signal_strength_value)
        mTvInterfereSignalStrength =
            mHDSettingView?.findViewById(R.id.interfere_signal_strength_value)
        mTvDownLinkBandWidth = mHDSettingView?.findViewById(R.id.downlink_bandwidth_value)
        mTvRate = mHDSettingView?.findViewById(R.id.rate_value)


        AirLinkKeyKeySignalQuality = AirLinkKey.KeySignalQuality.create()
        AirLinkKeyKeySignalQuality?.listen(this) {
            post { mTvSignalStrength?.text = it.toString() }
        }
        AirLinkKeyKeyFrequencyInterference = AirLinkKey.KeyFrequencyInterference.create()
        AirLinkKeyKeyFrequencyInterference?.listen(this) {
            post { mTvInterfereSignalStrength?.text = "${it?.get(0)?.rssi}dBm" }
        }

        AirLinkKeyKeyBandwidth = AirLinkKey.KeyBandwidth.create()
        AirLinkKeyKeyBandwidth?.listen(this) {
            post {
                when (it) {
                    Bandwidth.BANDWIDTH_10MHZ -> mTvDownLinkBandWidth?.text = "10MHZ"
                    Bandwidth.BANDWIDTH_20MHZ -> mTvDownLinkBandWidth?.text = "20MHZ"
                    Bandwidth.BANDWIDTH_40MHZ -> mTvDownLinkBandWidth?.text = "40MHZ"
                    else -> mTvDownLinkBandWidth?.text = "unknown"
                }
            }
        }
        AirLinkKeyKeyVideoDataRate =
            AirLinkKey.KeyVideoDataRate.create()
        AirLinkKeyKeyVideoDataRate?.listen(this) {
            post { mTvRate?.text = String.format(Locale.CHINESE, "%.1fMbps", it) }
        }
    }

    @SuppressLint("SetTextI18n")
    private fun initLteAuthenticate() {
        mSwLteEnable = mHDSettingView?.findViewById(R.id.switch_enable_lte)
        mTvLteSetting = mHDSettingView?.findViewById(R.id.lte_setting)
        mTvLteAircrafDongleInfo = mHDSettingView?.findViewById(R.id.tv_lte_aircraf_dongle_info_value)
        mTvLteRcDongleInfo = mHDSettingView?.findViewById(R.id.tv_lte_rc_dongle_info_value)
        mTvLteLinkInfo = mHDSettingView?.findViewById(R.id.tv_lte_link_info_value)
        mTvlteAuthenticateInfo = mHDSettingView?.findViewById(R.id.lte_authenticate_info)
        refreshLTEInfo()

        mIsLteEnable = LTELinkType.OCU_SYNC_LTE == mLTELinkType
        mSwLteEnable?.isChecked = mIsLteEnable!!
        mSwLteEnable?.setOnCheckedChangeListener(object : CompoundButton.OnCheckedChangeListener {
            override fun onCheckedChanged(buttonView: CompoundButton?, isChecked: Boolean) {
                if (isChecked) {
                    Log.i(
                        Companion.TAG,
                        "mRcDongleState $mRcDongleState,mAircrafState $mAircrafState"
                    )
                    if (WlmDongleWorkState.REGISTER_HOME_NETWORK == mAircrafState
                        || WlmDongleWorkState.REGISTER_ROAMING == mAircrafState
                    ) {
                        Log.i(Companion.TAG, "mIsAuthenticateSucceed $mIsAuthenticateSucceed")
                        if (mIsAuthenticateSucceed!!) {
                            LTEManager.getInstance()
                                .setLTEEnhancedTransmissionType(
                                    LTELinkType.OCU_SYNC_LTE,
                                    object :
                                        CommonCallbacks.CompletionCallback {
                                        override fun onSuccess() {
                                            Log.i(Companion.TAG, "开启图传增强成功")
                                            ToastUtils.setResultToToast("开启图传增强成功！")
                                            mIsLteEnable = true
                                            refreshLTEInfo()
                                        }

                                        override fun onFailure(error: IDJIError) {
                                            Log.i(Companion.TAG, "开启图传增强失败:$error")
                                            ToastUtils.setResultToToast("开启图传增强失败！")
                                            mIsLteEnable = false
                                            refreshLTEInfo()
                                        }
                                    })
                            refreshLTEInfo()
                        } else {
                            ToastUtils.setResultToToast("LTE未认证")
                            Log.i(Companion.TAG, "LTE未认证")
                            //开启认证
                            mIsLteEnable = false
                            mSwLteEnable?.isChecked = false
                        }

                    } else {
                        ToastUtils.setResultToToast("飞机端网络不可用")
                        Log.i(Companion.TAG, "飞机端网络不可用")
                        mIsLteEnable = false
                        mSwLteEnable?.isChecked = false
                    }
                } else {
                    LTEManager.getInstance()
                        .setLTEEnhancedTransmissionType(
                            LTELinkType.OCU_SYNC,
                            object :
                                CommonCallbacks.CompletionCallback {
                                override fun onSuccess() {
                                    Log.i(Companion.TAG, "关闭图传增强成功")
                                    ToastUtils.setResultToToast("关闭图传增强成功！")
                                    mIsLteEnable = false
                                    refreshLTEInfo()
                                }

                                override fun onFailure(error: IDJIError) {
                                    Log.i(Companion.TAG, "关闭图传增强失败:$error")
                                    ToastUtils.setResultToToast("关闭图传增强失败！")
                                    mIsLteEnable = true
                                    refreshLTEInfo()
                                    mSwLteEnable?.isChecked = true
                                }
                            })
                }
            }

        })

    }

    private fun refreshLTEInfo() {
        mRcDongleState = AiriaDroneStatus.getDroneStatus().rcDongleStateInfo
        mAircrafState = AiriaDroneStatus.getDroneStatus().aircrafDongleStateInfo
        mIsAuthenticateSucceed =
            if (AiriaDroneStatus.getDroneStatus().lteAuthenticationInfo == null) false else AiriaDroneStatus.getDroneStatus().lteAuthenticationInfo.isLTEAuthenticated
        mLTELinkType =
            if (AiriaDroneStatus.getDroneStatus().lteLinkInfo == null) null else AiriaDroneStatus.getDroneStatus().lteLinkInfo.lteLinkType

        mTvLteAircrafDongleInfo?.text = mAircrafState?.toString()
        mTvLteRcDongleInfo?.text = mRcDongleState?.toString()
        mTvLteLinkInfo?.text = mLTELinkType?.toString()
        if (mIsAuthenticateSucceed == true) {
            mTvlteAuthenticateInfo?.text = "已认证"
        } else {
            mTvlteAuthenticateInfo?.text = "未认证"
        }
    }

    @SuppressLint("SetTextI18n")
    private fun initOther() {
        mAppOutputSpinner = mHDSettingView?.findViewById(R.id.spinner_app_output_mode)
        mAppOutputAdapter = SettingsSpinnerAdapter(
            requireContext(), R.layout.settings_spinner_checked_text, resources
                .getStringArray(R.array.settings_list_app_output_mode), mAppOutputSpinner
        )
        mAppOutputAdapter?.setDropDownViewResource(R.layout.settings_spinner_item_layout)
        mAppOutputSpinner?.adapter = mAppOutputAdapter
        mTvHdmi = mHDSettingView?.findViewById(R.id.bandwidth_hdmi)
        mTvAv = mHDSettingView?.findViewById(R.id.bandwidth_av)
        mBindWidthSeekBar = mHDSettingView?.findViewById(R.id.seekbar_bandwidth)
        mTvHdmi?.text = "HDMI:" + mBindWidthSeekBar?.progress + "%"
        mTvAv?.text = "AV:" + (100 - mBindWidthSeekBar?.progress!!) + "%"
        mBindWidthSeekBar?.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                mTvHdmi?.text = "HDMI:$progress%"
                mTvAv?.text = "AV:" + (100 - progress) + "%"
            }

            override fun onStartTrackingTouch(seekBar: SeekBar) {}
            override fun onStopTrackingTouch(seekBar: SeekBar) {}
        })
    }

    companion object {
        private const val TAG = "Patrol@HDSettingsFragment"
    }
}