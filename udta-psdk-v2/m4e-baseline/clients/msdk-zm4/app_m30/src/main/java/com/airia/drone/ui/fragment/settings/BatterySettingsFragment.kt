package com.airia.drone.ui.fragment.settings

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import com.airia.drone.R
import com.airia.drone.core.AiriaAircraft
import com.airia.drone.core.AiriaDroneController.isAircraftConnect
import com.airia.drone.ui.fragment.BaseFragment
import com.fczw.aipatrol.util.ToastUtils
import com.tencent.mars.xlog.Log
import dji.sdk.keyvalue.key.BatteryKey
import dji.sdk.keyvalue.key.DJIKey
import dji.sdk.keyvalue.key.FlightControllerKey
import dji.v5.et.cancelListen
import dji.v5.et.create
import dji.v5.et.get
import dji.v5.et.listen
import dji.v5.et.set


/**
 * @author wangyan
 */
class BatterySettingsFragment : BaseFragment() {
    private var mBatterySettingView: View? = null
    private var mLowWarningSeekBar: SeekBar? = null
    private var mSeriousWarningSeekBar: SeekBar? = null
    private var mTvLowWarning: TextView? = null
    private var mTvSeriousWarning: TextView? = null
    private var mSmartReturnHomeSwitch: Switch? = null

    private var mTvTotalBattery: TextView? = null
    private var mTvFlightTimes: TextView? = null
    private var mLyBattery1Detail: ConstraintLayout? = null
    private var battery1_name: TextView? = null
    private var mTvBattery1Status: TextView? = null
    private var mTvPower1: TextView? = null
    private var mTvTemp1: TextView? = null
    private var mTvVoltage1: TextView? = null
    private var mTvCycles1: TextView? = null
    private var mBattery1SelfDischargeSeekBar: SeekBar? = null
    private var mTvBattery1SelfDischarge: TextView? = null

    private var mLyBattery2Detail: ConstraintLayout? = null
    private var mTvBattery2Status: TextView? = null
    private var mTvPower2: TextView? = null
    private var mTvTemp2: TextView? = null
    private var mTvVoltage2: TextView? = null
    private var mTvCycles2: TextView? = null
    private var mBattery2SelfDischargeSeekBar: SeekBar? = null
    private var mTvBattery2SelfDischarge: TextView? = null
    private var mTvShowBattery: TextView? = null
    private var battery1_self_discharge: TextView? = null
    private var divider5: View? = null
    private var battery2_self_discharge: TextView? = null
    private var seekbar_battery2_self_discharge: SeekBar? = null
    private var tv_battery2_self_discharge: TextView? = null
    private var BatteryKeyKeyBatterySelfDischargeInDays1: DJIKey<Int?>? = null;
    private var BatteryKeyKeyBatterySelfDischargeInDays0: DJIKey<Int?>? = null;
    private var BatteryKeyKeyChargeRemainingInPercent0: DJIKey<Int?>? = null;
    private var BatteryKeyKeyChargeRemainingInPercent1: DJIKey<Int?>? = null;
    private var BatteryKeyKeyBatteryTemperature0: DJIKey<Double?>? = null;
    private var BatteryKeyKeyBatteryTemperature1: DJIKey<Double?>? = null;
    private var BatteryKeyKeyVoltage0: DJIKey<Int?>? = null;
    private var BatteryKeyKeyVoltage1: DJIKey<Int?>? = null;
    private var BatteryKeyKeyNumberOfDischarges0: DJIKey<Int?>? = null;
    private var BatteryKeyKeyNumberOfDischarges1: DJIKey<Int?>? = null;


    @SuppressLint("SetTextI18n")
    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        mBatterySettingView = inflater.inflate(R.layout.fragment_settings_battery, container, false)
        initBatteryInfo()
        initSmartReturnHome()
        initBatteryWarning()
        initBatterySelfDischarge()
        return mBatterySettingView
    }

    override fun onResume() {
        super.onResume()
        refreshView()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        BatteryKeyKeyBatterySelfDischargeInDays0?.cancelListen(this)
        BatteryKeyKeyBatterySelfDischargeInDays1?.cancelListen(this)
        BatteryKeyKeyChargeRemainingInPercent0?.cancelListen(this)
        BatteryKeyKeyChargeRemainingInPercent1?.cancelListen(this)
        BatteryKeyKeyBatteryTemperature0?.cancelListen(this)
        BatteryKeyKeyBatteryTemperature1?.cancelListen(this)
        BatteryKeyKeyVoltage0?.cancelListen(this)
        BatteryKeyKeyVoltage1?.cancelListen(this)
        BatteryKeyKeyNumberOfDischarges0?.cancelListen(this)
        BatteryKeyKeyNumberOfDischarges1?.cancelListen(this)
    }

    private fun refreshView() {
        if (isAircraftConnect()) {
            mBatterySettingView?.findViewById<View>(R.id.ly_battery_info)?.visibility =
                View.VISIBLE
            mBatterySettingView?.findViewById<View>(R.id.ly_battery_self_discharge)?.visibility =
                View.VISIBLE
            if (AiriaAircraft.isMavic3_Enterprice()) {
                battery1_name!!.text = "电池"
                battery1_self_discharge!!.text = "电池"
                mLyBattery2Detail!!.visibility = View.GONE
                divider5!!.visibility = View.GONE
                battery2_self_discharge!!.visibility = View.GONE
                seekbar_battery2_self_discharge!!.visibility = View.GONE
                tv_battery2_self_discharge!!.visibility = View.GONE
            } else {
                battery1_name!!.text = "左电池"
                battery1_self_discharge!!.text = "左电池"
                mLyBattery2Detail!!.visibility = View.VISIBLE
                divider5!!.visibility = View.VISIBLE
                battery2_self_discharge!!.visibility = View.VISIBLE
                seekbar_battery2_self_discharge!!.visibility = View.VISIBLE
                tv_battery2_self_discharge!!.visibility = View.VISIBLE
            }
        } else {
            mBatterySettingView?.findViewById<View>(R.id.ly_battery_info)?.visibility = View.GONE
            mBatterySettingView?.findViewById<View>(R.id.ly_battery_self_discharge)?.visibility =
                View.GONE
        }
    }

    @SuppressLint("SetTextI18n")
    private fun initBatteryInfo() {
        mTvTotalBattery = mBatterySettingView?.findViewById(R.id.total_battery)
        mTvFlightTimes = mBatterySettingView?.findViewById(R.id.flight_time)

        mLyBattery1Detail = mBatterySettingView?.findViewById(R.id.ly_battery1_detail)
        battery1_name = mBatterySettingView?.findViewById(R.id.battery1_name)
        mTvBattery1Status = mBatterySettingView?.findViewById(R.id.battery1_status)
        mTvPower1 = mBatterySettingView?.findViewById(R.id.power1)
        mTvTemp1 = mBatterySettingView?.findViewById(R.id.temp1)
        mTvVoltage1 = mBatterySettingView?.findViewById(R.id.voltage1)
        mTvCycles1 = mBatterySettingView?.findViewById(R.id.cycles1)

        mLyBattery2Detail = mBatterySettingView?.findViewById(R.id.ly_battery2_detail)
        mTvBattery2Status = mBatterySettingView?.findViewById(R.id.battery2_status)
        mTvPower2 = mBatterySettingView?.findViewById(R.id.power2)
        mTvTemp2 = mBatterySettingView?.findViewById(R.id.temp2)
        mTvVoltage2 = mBatterySettingView?.findViewById(R.id.voltage2)
        mTvCycles2 = mBatterySettingView?.findViewById(R.id.cycles2)
        mTvShowBattery = mBatterySettingView?.findViewById(R.id.show_battery_detail)

        battery1_self_discharge = mBatterySettingView?.findViewById(R.id.battery1_self_discharge)
        divider5 = mBatterySettingView?.findViewById(R.id.divider5)
        battery2_self_discharge = mBatterySettingView?.findViewById(R.id.battery2_self_discharge)
        seekbar_battery2_self_discharge =
            mBatterySettingView?.findViewById(R.id.seekbar_battery2_self_discharge)
        tv_battery2_self_discharge =
            mBatterySettingView?.findViewById(R.id.tv_battery2_self_discharge)

        BatteryKeyKeyChargeRemainingInPercent0 =
            BatteryKey.KeyChargeRemainingInPercent.create(0)
        BatteryKeyKeyChargeRemainingInPercent0?.listen(this) {
            Log.i(Companion.TAG, "KeyChargeRemainingInPercent listen 0 onSuccess :$it")
            it?.let {
                post {
                    mTvTotalBattery?.text = "$it%"
                    mTvPower1?.text = "$it%"
                }
            }
        }
        BatteryKeyKeyBatteryTemperature0 =
            BatteryKey.KeyBatteryTemperature.create(0)
        BatteryKeyKeyBatteryTemperature0?.listen(this) {
            Log.i(Companion.TAG, "KeyBatteryTemperature listen 0 onSuccess :$it")
            it?.let {
                post { mTvTemp1?.text = "${it}℃" }
            }
        }
        BatteryKeyKeyVoltage0 = BatteryKey.KeyVoltage.create(0)
        BatteryKeyKeyVoltage0?.listen(this) {
            Log.i(Companion.TAG, "KeyVoltage listen 0 onSuccess :$it")
            it?.let {
                post {
                    mTvVoltage1?.text = "${it * 1.0 / 1000}V"
                }
            }
        }
        BatteryKeyKeyNumberOfDischarges0 =
            BatteryKey.KeyNumberOfDischarges.create(0)
        BatteryKeyKeyNumberOfDischarges0?.listen(this) {
            Log.i(Companion.TAG, "KeyNumberOfDischarges listen 1 onSuccess :$it")
            it?.let {
                post { mTvCycles1?.text = "$it" }
            }
        }
        BatteryKeyKeyChargeRemainingInPercent1 =
            BatteryKey.KeyChargeRemainingInPercent.create(1)
        BatteryKeyKeyChargeRemainingInPercent1?.listen(this) {
            Log.i(Companion.TAG, "KeyChargeRemainingInPercent listen 1 onSuccess :$it")
            it?.let {
                post {
                    mTvTotalBattery?.text = "$it%"
                    mTvPower2?.text = "$it%"
                }
            }
        }
        BatteryKeyKeyBatteryTemperature1 =
            BatteryKey.KeyBatteryTemperature.create(1)
        BatteryKeyKeyBatteryTemperature1?.listen(this) {
            Log.i(Companion.TAG, "KeyBatteryTemperature listen 1 onSuccess :$it")
            it?.let {
                post { mTvTemp2?.text = "${it}℃" }
            }
        }
        BatteryKeyKeyVoltage1 = BatteryKey.KeyVoltage.create(1)
        BatteryKeyKeyVoltage1?.listen(this) {
            Log.i(Companion.TAG, "KeyVoltage listen 1 onSuccess :$it")
            it?.let {
                post {
                    mTvVoltage2?.text = "${it * 1.0 / 1000}V"
                }
            }
        }

        BatteryKeyKeyNumberOfDischarges1 =
            BatteryKey.KeyNumberOfDischarges.create(1)
        BatteryKeyKeyNumberOfDischarges1?.listen(this) {
            Log.i(Companion.TAG, "KeyNumberOfDischarges listen 1 onSuccess :$it")
            it?.let {
                post { mTvCycles2?.text = "$it" }
            }
        }
    }

    private fun initSmartReturnHome() {
        mSmartReturnHomeSwitch = mBatterySettingView?.findViewById(R.id.switch_smart_return_home)
        mSmartReturnHomeSwitch!!.isChecked = false
        mSmartReturnHomeSwitch!!.isClickable = false
        mSmartReturnHomeSwitch!!.isEnabled = false
        FlightControllerKey.KeyLowBatteryRTHEnabled.create().get({
            mSmartReturnHomeSwitch!!.isClickable = true
            mSmartReturnHomeSwitch!!.isChecked = (it ?: false)
            mSmartReturnHomeSwitch!!.isEnabled = true
        }) {}
        mSmartReturnHomeSwitch!!.setOnTouchListener { v, event ->
            if (event.actionMasked == MotionEvent.ACTION_UP) {
                if (isAircraftConnect()) {
                    val checkedNow = mSmartReturnHomeSwitch!!.isChecked

                    if (checkedNow) {
                        AlertDialog.Builder(requireContext())
                            .setMessage("关闭后，飞行器即使到达低电量状态也不会自动返航，飞行时请务必注意剩余电量和飞行安全。确认要关闭吗？")
                            .setPositiveButton("确定") { _, _ ->
                                proSmartBatteryGoHomeSet(checkedNow)
                            }
                            .setNegativeButton("取消") { _, _ -> }
                            .show()
                    } else {
                        proSmartBatteryGoHomeSet(checkedNow)
                    }
                }
            }
            true
        }
    }

    private fun proSmartBatteryGoHomeSet(checkedNow: Boolean) {
        Log.i(TAG, "set smart battery go home: " + !checkedNow)
        mSmartReturnHomeSwitch!!.isEnabled = false
        FlightControllerKey.KeyLowBatteryRTHEnabled.create().set(!checkedNow, {
            mSmartReturnHomeSwitch!!.isChecked = !checkedNow
            mSmartReturnHomeSwitch!!.isEnabled = true
        }) {
            mSmartReturnHomeSwitch!!.isEnabled = true
            ToastUtils.setResultToToast(
                String.format(
                    "设置失败: " + (it?.description() ?: "未知原因")
                )
            )
        }
    }

    @SuppressLint("SetTextI18n")
    private fun initBatteryWarning() {
        mTvSeriousWarning = mBatterySettingView?.findViewById(R.id.tv_serious_battery_warning)
        mTvLowWarning = mBatterySettingView?.findViewById(R.id.tv_low_battery_warning)
        mSeriousWarningSeekBar =
            mBatterySettingView?.findViewById(R.id.seekbar_serious_battery_warning)
        mLowWarningSeekBar = mBatterySettingView?.findViewById(R.id.seekbar_low_battery_warning)
        if (isAircraftConnect()) {
            mLowWarningSeekBar?.max = 50
            //            mLowWarningSeekBar.setMin(15);
            mTvLowWarning?.visibility = View.VISIBLE
            //            mSeriousWarningSeekBar.setMin(10);
            mTvSeriousWarning?.visibility = View.VISIBLE
            FlightControllerKey.KeyLowBatteryWarningThreshold.create().get({
                Log.i(Companion.TAG, "KeyLowBatteryWarningThreshold get onSuccess:$it")
                it?.let {
                    post {
                        mLowWarningSeekBar?.progress = it
                        mTvLowWarning?.text = "$it%"
                        mSeriousWarningSeekBar?.max = it - 5
                    }
                }
            }) {
                Log.i(Companion.TAG, "KeyLowBatteryWarningThreshold get onFailure:$it")
            }
            FlightControllerKey.KeySeriousLowBatteryWarningThreshold.create().get({
                Log.i(Companion.TAG, "KeySeriousLowBatteryWarningThreshold get onSuccess:$it")
                it?.let {
                    post {
                        mSeriousWarningSeekBar?.progress = it
                        mTvSeriousWarning?.text = "$it%"
                    }
                }
            }) {
                Log.i(Companion.TAG, "KeySeriousLowBatteryWarningThreshold get onFailure:$it")
            }
        } else {
            mSeriousWarningSeekBar?.max = 100
            //            mSeriousWarningSeekBar.setMin(0);
            mTvSeriousWarning?.visibility = View.INVISIBLE
            mLowWarningSeekBar?.max = 100
            //            mLowWarningSeekBar.setMin(0);
            mTvLowWarning?.visibility = View.INVISIBLE
        }
        mSeriousWarningSeekBar?.setOnSeekBarChangeListener(object :
            SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                post {
                    mTvSeriousWarning?.visibility = View.VISIBLE
                    mTvSeriousWarning?.text = "$progress%"
                }
                FlightControllerKey.KeySeriousLowBatteryWarningThreshold.create().set(progress) {
                    Log.i(
                        Companion.TAG,
                        "KeySeriousLowBatteryWarningThreshold:$progress ;error:$it"
                    )
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar) {
                mSeriousWarningSeekBar?.isClickable =
                    !isAircraftConnect() || mLowWarningSeekBar?.progress != 15
            }

            override fun onStopTrackingTouch(seekBar: SeekBar) {}
        })
        mLowWarningSeekBar?.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                post {
                    mTvLowWarning?.visibility = View.VISIBLE
                    mTvLowWarning?.text = "$progress%"
                }
                FlightControllerKey.KeyLowBatteryWarningThreshold.create().set(progress, {
                    post {
                        if (mSeriousWarningSeekBar?.progress!! > progress - 5) {
                            mSeriousWarningSeekBar?.max = progress - 5
                            mSeriousWarningSeekBar?.progress = progress - 5
                            FlightControllerKey.KeySeriousLowBatteryWarningThreshold.create()
                                .set(progress - 5) {
                                    Log.i(
                                        Companion.TAG,
                                        "Serious > low setSeriousLowBatteryWarningThreshold:" + (progress - 5) + " ;error:" + it
                                    )
                                }
                        } else if (mSeriousWarningSeekBar?.max!! > progress - 5) {
                            mSeriousWarningSeekBar?.max = progress - 5
                        }
                    }
                }) {

                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar) {}
            override fun onStopTrackingTouch(seekBar: SeekBar) {}
        })
    }

    @SuppressLint("SetTextI18n")
    private fun initBatterySelfDischarge() {
        mBattery1SelfDischargeSeekBar =
            mBatterySettingView?.findViewById(R.id.seekbar_battery1_self_discharge)
        mTvBattery1SelfDischarge =
            mBatterySettingView?.findViewById(R.id.tv_battery1_self_discharge)
        mBattery2SelfDischargeSeekBar =
            mBatterySettingView?.findViewById(R.id.seekbar_battery2_self_discharge)
        mTvBattery2SelfDischarge =
            mBatterySettingView?.findViewById(R.id.tv_battery2_self_discharge)
        mBattery1SelfDischargeSeekBar!!.isEnabled = false
        mBattery2SelfDischargeSeekBar!!.isEnabled = false
        BatteryKeyKeyBatterySelfDischargeInDays0 =
            BatteryKey.KeyBatterySelfDischargeInDays.create(0);
        BatteryKeyKeyBatterySelfDischargeInDays0?.listen(this) {
            Log.i(Companion.TAG, "KeyBatterySelfDischargeInDays listen 0 onSuccess :$it")
            it?.let {
                post {
                    mBattery1SelfDischargeSeekBar?.progress = it
                    mTvBattery1SelfDischarge?.text = "${it}天"
                }
            }
        }
        BatteryKeyKeyBatterySelfDischargeInDays1 =
            BatteryKey.KeyBatterySelfDischargeInDays.create(1);
        BatteryKeyKeyBatterySelfDischargeInDays1?.listen(this) {
            Log.i(Companion.TAG, "KeyBatterySelfDischargeInDays listen 1 onSuccess :$it")
            it?.let {
                post {
                    mBattery2SelfDischargeSeekBar?.progress = it
                    mTvBattery2SelfDischarge?.text = "${it}天"
                }
            }
        }

    }

    companion object {
        private const val TAG = "Patrol@BatterySettingsFragment"
    }
}