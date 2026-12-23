package com.airia.drone.ui.fragment.settings

import android.annotation.SuppressLint
import android.graphics.Color
import android.os.Bundle
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.*
import androidx.core.view.forEach
import com.airia.drone.R
import com.airia.drone.core.AiriaDroneController
import com.airia.drone.ui.adapter.SettingsSpinnerAdapter
import com.airia.drone.ui.dialog.CustomDialog
import com.airia.drone.ui.fragment.BaseFragment
import com.fczw.aipatrol.util.ToastUtils
import com.tencent.mars.xlog.Log
import dji.sdk.keyvalue.key.FlightControllerKey
import dji.sdk.keyvalue.value.common.EmptyMsg
import dji.sdk.keyvalue.value.flightcontroller.FailsafeAction
import dji.sdk.keyvalue.value.flightcontroller.GoHomePathMode
import dji.sdk.keyvalue.value.flightcontroller.NavigationSatelliteSystem
import dji.v5.common.callback.CommonCallbacks
import dji.v5.common.error.IDJIError
import dji.v5.et.create
import dji.v5.et.get
import dji.v5.et.set
import dji.v5.manager.aircraft.rtk.RTKCenter
import dji.v5.ux.core.extension.textColor

/**
 * @author wangyan
 */
class FlightSettingsFragment : BaseFragment() {
    private var mFlightSettingView: View? = null
    private var mSettingFlightGoHomeModeDes: TextView? = null
    private var mLvGoHomeModeSelect: ViewGroup? = null
    private var mMultipleFlightModeSwitch: Switch? = null
    private var mLimitDistanceSwitch: Switch? = null
    private var mCoordinatedTurnSwitch: Switch? = null
    private var mRCSignalLostSpinner: Spinner? = null
    private var mGnssSpinner: Spinner? = null
    private var mRCSignalLostAdapter: SettingsSpinnerAdapter? = null
    private var mGnssAdapter: SettingsSpinnerAdapter? = null
    private var mBtnHomePointNow: ImageView? = null
    private var mBtnHomePointRc: ImageView? = null
    private var mEtHomeAltitude: EditText? = null
    private var mEtMaximumAltitude: EditText? = null
    private var mEtMaximumFlightDistance: EditText? = null
    private lateinit var mInitialHomeAltitude: String
    private lateinit var mInitialMaximumAltitude: String
    private lateinit var mInitialMaximumFlightDistance: String
    private var mIsGnssClicked = false
    private var mIsFailSafeClicked = false
    private lateinit var mCustomDialog: CustomDialog
    private lateinit var mDialogTitle: TextView
    private lateinit var mDialogMessage: TextView
    private lateinit var mDialogLyBtn: LinearLayout
    private lateinit var mDialogOk: TextView
    private lateinit var mDialogCancel: TextView
    private lateinit var mDialogNeutral: TextView
    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        mFlightSettingView = inflater.inflate(R.layout.fragment_settings_flight, container, false)
        refreshViewAccordingAircraftConnect()
        initGoHomeMode()
        initHomePoint()
        initMultipleFlightMode()
        initHomeAltitude()
        initMaximumAltitude()
        initMaximumFlightDistance()
        initRCSignalLost()
        initCoordinatedTurn()
        initSatelliteSystem()
        initCustomDialog()
        return mFlightSettingView
    }

    private fun initCustomDialog() {
        mCustomDialog = CustomDialog(
            requireContext(),
            R.layout.dialog_settings_toast,
            R.style.myDialogTheme
        )
        mDialogTitle = mCustomDialog.findViewById(R.id.title)
        mDialogMessage = mCustomDialog.findViewById(R.id.message)
        mDialogLyBtn = mCustomDialog.findViewById(R.id.ly_btn)
        mDialogOk = mCustomDialog.findViewById(R.id.tv_positive)
        mDialogCancel = mCustomDialog.findViewById(R.id.tv_negative)
        mDialogNeutral = mCustomDialog.findViewById(R.id.tv_neutral)
    }

    override fun onResume() {
        super.onResume()
        refreshViewAccordingAircraftConnect()
        refreshMultipleFlightModeData()
        refreshHomeAltitude()
        refreshMaximumAltitude()
        refreshMaximumFlightDistance()
        refreshFailsafe()
        refreshCoordinatedTurn()
        refreshSatelliteSystem()
    }

    /**
     * 根据飞行器是否连接来初始化item是否可见。
     */
    private fun refreshViewAccordingAircraftConnect() {
        if (AiriaDroneController.isAircraftConnect()) {
            mFlightSettingView?.findViewById<View>(R.id.ly_homepoint_flightmode)?.visibility =
                View.VISIBLE
            mFlightSettingView?.findViewById<View>(R.id.ly_center_auto_calibration)?.visibility =
                View.GONE
        } else {
            mFlightSettingView?.findViewById<View>(R.id.ly_homepoint_flightmode)?.visibility =
                View.GONE
            mFlightSettingView?.findViewById<View>(R.id.ly_center_auto_calibration)?.visibility =
                View.VISIBLE
        }
    }

    private fun initGoHomeMode() {
        mSettingFlightGoHomeModeDes = mFlightSettingView?.findViewById(R.id.setting_flight_go_home_mode_des)
        mLvGoHomeModeSelect = mFlightSettingView?.findViewById(R.id.ly_go_home_mode_select)
        mLvGoHomeModeSelect?.forEach { item ->
            if (item is TextView && item.tag != null) {
                item.setOnClickListener {
                    val selected = (item.textColor == Color.BLACK)
                    if (selected) {
                        return@setOnClickListener
                    }
                    val index = (it.tag as String).toInt()
                    val goHomeMode = if (index == 0) GoHomePathMode.HEIGHT_FIXED else GoHomePathMode.HEIGHT_NEAR_GROUND
                    FlightControllerKey.KeyGoHomePathMode.create().set(goHomeMode, {
                        selectGoHomeMode(index)
                    })
                }
            }
        }
        FlightControllerKey.KeyGoHomePathMode.create().get({
            if (it == null || it == GoHomePathMode.UNKNOWN) {
                selectGoHomeMode()
                return@get
            }
            val fixedHeight = (it == GoHomePathMode.HEIGHT_FIXED)
            selectGoHomeMode(if (fixedHeight) 0 else 1)
        }) {
            selectGoHomeMode()
        }
    }

    private fun selectGoHomeMode(index: Int = -1) {
        mLvGoHomeModeSelect?.forEach { item ->
            if (item is TextView) {
                if (item.tag != null && (item.tag as String).toInt() == index) {
                    item.setTextColor(Color.BLACK)
                    item.setBackgroundColor(Color.WHITE)
                } else {
                    item.setTextColor(Color.WHITE)
                    item.setBackgroundColor(Color.TRANSPARENT)
                }
            }
        }

        if (index == -1) {
            mSettingFlightGoHomeModeDes?.visibility = View.GONE
        } else {
            mSettingFlightGoHomeModeDes?.visibility = View.VISIBLE
            mSettingFlightGoHomeModeDes?.setText(if (index == 0) R.string.setting_flight_go_home_mode1_des else R.string.setting_flight_go_home_mode2_des)
        }
    }

    /**
     * 返航点设置初始化和监听变化
     */
    private fun initHomePoint() {
        mBtnHomePointNow = mFlightSettingView?.findViewById(R.id.btn_home_point_now)
        mBtnHomePointNow?.setOnClickListener {
            if (mCustomDialog.isShowing) {
                mCustomDialog.dismiss()
            }
            mDialogTitle.visibility = View.VISIBLE
            mDialogTitle.text = "设置当前飞机位置为返航点"
            mDialogMessage.text =
                "飞行器将设置返航点到当前位置，如果需要时，返航时飞机将会适当调整高度并以不低于90.0m(295.3ft)的高度返航，请留意地图返航位置更新。"
            mDialogLyBtn.visibility = View.VISIBLE
            mDialogNeutral.visibility = View.GONE
            mDialogOk.setOnClickListener {
                FlightControllerKey.KeyHomeLocationUsingCurrentAircraftLocation.create().set(
                    EmptyMsg()
                ) {
                    Log.i(
                        Companion.TAG,
                        "KeyHomeLocationUsingCurrentAircraftLocation set error:$it"
                    )
                    post {
                        if (mCustomDialog.isShowing) {
                            mCustomDialog.dismiss()
                        }
                        mDialogTitle.visibility = View.VISIBLE
                        mDialogTitle.text = "提示"
                        mDialogMessage.text = "设置飞机当前位置为返航点失败"
                        mDialogLyBtn.visibility = View.GONE
                        mDialogNeutral.visibility = View.VISIBLE
                        mDialogNeutral.setOnClickListener {
                            mCustomDialog.dismiss()
                        }
                        mCustomDialog.show()
                    }
                }
                mCustomDialog.dismiss()
            }
            mDialogCancel.setOnClickListener {
                mCustomDialog.dismiss()
            }
            mCustomDialog.show()
        }
        mBtnHomePointRc = mFlightSettingView?.findViewById(R.id.btn_home_point_rc)
        mBtnHomePointRc?.setOnClickListener {
            if (mCustomDialog.isShowing) {
                mCustomDialog.dismiss()
            }
            mDialogTitle.visibility = View.VISIBLE
            mDialogTitle.text = "提示"
            mDialogMessage.text = "手持设备GPS信号微弱，暂时获取不到当前位置信息"
            mDialogLyBtn.visibility = View.GONE
            mDialogNeutral.visibility = View.VISIBLE
            mDialogNeutral.setOnClickListener {
                mCustomDialog.dismiss()
            }
            mCustomDialog.show()
        }
    }

    /**
     * 允许切换飞行模式初始化和监听变化
     */
    private fun initMultipleFlightMode() {
        mMultipleFlightModeSwitch =
            mFlightSettingView?.findViewById(R.id.switch_multiple_flight_mode)
        mMultipleFlightModeSwitch?.setOnCheckedChangeListener(object :
            CompoundButton.OnCheckedChangeListener {
            override fun onCheckedChanged(compoundButton: CompoundButton, b: Boolean) {
                Log.i(Companion.TAG, "mMultipleFlightModeSwitch onCheckedChanged :$b")
                if (!compoundButton.isPressed) {
                    return
                }
                FlightControllerKey.KeyMultipleFlightModeEnabled.create().set(b) {
                    Log.i(Companion.TAG, "KeyMultipleFlightModeEnabled set error:$it")
                    mMultipleFlightModeSwitch?.isChecked = !b
                }
                refreshFlightSettingsView()
            }
        })
    }

    private fun refreshMultipleFlightModeData() {
        FlightControllerKey.KeyMultipleFlightModeEnabled.create().get({
            Log.i(Companion.TAG, "KeyMultipleFlightModeEnabled get:$it")
            mMultipleFlightModeSwitch?.isChecked = it ?: false
        }) {
            mMultipleFlightModeSwitch?.isChecked = false
        }
        refreshFlightSettingsView()
    }

    private fun refreshFlightSettingsView() {
        mMultipleFlightModeSwitch?.isChecked?.let {
            if (!it) {
                mFlightSettingView?.findViewById<View>(R.id.flight_mode_msg)?.visibility = View.GONE
            } else {
                mFlightSettingView?.findViewById<View>(R.id.flight_mode_msg)?.visibility =
                    View.VISIBLE
            }
        }
    }

    /**
     * 返航高度初始化和监听变化
     */
    @SuppressLint("SetTextI18n")
    private fun initHomeAltitude() {
        mEtHomeAltitude = mFlightSettingView?.findViewById(R.id.et_gohome_altitude)
        mEtHomeAltitude?.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(charSequence: CharSequence, i: Int, i1: Int, i2: Int) {}
            override fun onTextChanged(charSequence: CharSequence, i: Int, i1: Int, i2: Int) {
                Log.i(Companion.TAG, "mEtHomeAltitude  onTextChanged :$charSequence")
                if (!TextUtils.isEmpty(charSequence)) {
                    if (charSequence.toString().toInt() in 20..500
                    ) {
                        mEtHomeAltitude?.setTextColor(resources.getColor(R.color.blue))
                    } else {
                        mEtHomeAltitude?.setTextColor(resources.getColor(R.color.red))
                    }
                }
            }

            override fun afterTextChanged(editable: Editable) {}
        })
        mEtHomeAltitude?.onFocusChangeListener =
            View.OnFocusChangeListener { _, hasFocus ->
                if (!hasFocus) {
                    mEtHomeAltitude?.setText(mInitialHomeAltitude)
                }
            }
        mEtHomeAltitude?.setOnEditorActionListener(object : TextView.OnEditorActionListener {
            override fun onEditorAction(
                textView: TextView,
                actionId: Int,
                keyEvent: KeyEvent?
            ): Boolean {
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    if (TextUtils.isEmpty(mEtHomeAltitude?.text) || mEtHomeAltitude?.text
                            .toString().toInt() < 20 || mEtHomeAltitude?.text.toString()
                            .toInt() > 500
                    ) {
                        ToastUtils.setResultToToast("请输入范围内的数字")
                        mEtHomeAltitude?.setText(mInitialHomeAltitude)
                    } else {
                        if (mEtHomeAltitude?.text.toString()
                                .toInt() > mInitialMaximumAltitude.toInt()
                        ) {
                            if (mCustomDialog.isShowing) {
                                mCustomDialog.dismiss()
                            }
                            mDialogTitle.visibility = View.VISIBLE
                            mDialogTitle.text = "提示"
                            mDialogMessage.text = "无法设置高于当前限高的返航高度。"
                            mDialogLyBtn.visibility = View.GONE
                            mDialogNeutral.visibility = View.VISIBLE
                            mDialogNeutral.setOnClickListener {
                                mCustomDialog.dismiss()
                                mEtHomeAltitude?.setText(mInitialHomeAltitude)
                            }
                            mCustomDialog.show()
                        } else {
                            FlightControllerKey.KeyGoHomeHeight.create().set(mEtHomeAltitude?.text
                                .toString().toInt(), {
                                post {
                                    ToastUtils.setResultToToast("返航高度保存成功")
                                    mInitialHomeAltitude = mEtHomeAltitude?.text.toString()
                                }
                            }) {
                                post {
                                    ToastUtils.setResultToToast("返航高度设置失败")
                                    mEtHomeAltitude?.setText(mInitialHomeAltitude)
                                }
                            }
                        }
                    }
                    return true
                }
                return false
            }
        })
    }

    private fun refreshHomeAltitude() {
        FlightControllerKey.KeyGoHomeHeight.create().get({
            Log.i(Companion.TAG, "KeyGoHomeHeight get onSuccess :$it")
            post {
                mEtHomeAltitude?.setText(it.toString())
                mInitialHomeAltitude = mEtHomeAltitude?.text.toString()
            }
        }) {
            Log.i(Companion.TAG, "KeyGoHomeHeight get onFailure :$it")
            post { mInitialHomeAltitude = mEtHomeAltitude?.text.toString() }
        }
    }

    /**
     * 限高初始化和监听变化
     */
    @SuppressLint("SetTextI18n")
    private fun initMaximumAltitude() {
        mEtMaximumAltitude = mFlightSettingView?.findViewById(R.id.et_maximum_altitude)
        mEtMaximumAltitude?.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(charSequence: CharSequence, i: Int, i1: Int, i2: Int) {}
            override fun onTextChanged(charSequence: CharSequence, i: Int, i1: Int, i2: Int) {
                Log.i(Companion.TAG, "mEtMaximumAltitude  onTextChanged :$charSequence")
                if (!TextUtils.isEmpty(charSequence)) {
                    if (charSequence.toString().toInt() in 20..500
                    ) {
                        mEtMaximumAltitude?.setTextColor(resources.getColor(R.color.blue))
                    } else {
                        mEtMaximumAltitude?.setTextColor(resources.getColor(R.color.red))
                    }
                }
            }

            override fun afterTextChanged(editable: Editable) {}
        })
        mEtMaximumAltitude?.onFocusChangeListener =
            View.OnFocusChangeListener { _, hasFocus ->
                if (!hasFocus) {
                    mEtMaximumAltitude?.setText(mInitialMaximumAltitude)
                }
            }
        mEtMaximumAltitude?.setOnEditorActionListener(object : TextView.OnEditorActionListener {
            override fun onEditorAction(
                textView: TextView,
                actionId: Int,
                keyEvent: KeyEvent?
            ): Boolean {
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    if (AiriaDroneController.isAircraftConnect()) {
                        if (TextUtils.isEmpty(mEtMaximumAltitude?.text) || mEtMaximumAltitude?.text
                                .toString().toInt() < 20 || mEtMaximumAltitude?.text.toString()
                                .toInt() > 500
                        ) {
                            ToastUtils.setResultToToast("请输入范围内的数字")
                            mEtMaximumAltitude?.setText(mInitialMaximumAltitude)
                        } else {
                            FlightControllerKey.KeyHeightLimit.create()
                                .set(mEtMaximumAltitude?.text
                                    .toString().toInt(), {
                                    if (mEtMaximumAltitude?.text.toString().toInt() > 120) {
                                        post {
                                            if (mCustomDialog.isShowing) {
                                                mCustomDialog.dismiss()
                                            }
                                            mDialogTitle.visibility = View.VISIBLE
                                            mDialogTitle.text = "提示"
                                            mDialogMessage.text =
                                                "飞行高度高于120米（约400英尺）可能违反当地法律法规，请您事先了解相关规定，确保安全合法飞行\n"
                                            mDialogLyBtn.visibility = View.VISIBLE
                                            mDialogNeutral.visibility = View.GONE
                                            mDialogOk.setOnClickListener {
                                                ToastUtils.setResultToToast("限高保存成功")
                                                mInitialMaximumAltitude =
                                                    mEtMaximumAltitude?.text.toString()
                                                mCustomDialog.dismiss()
                                            }
                                            mDialogCancel.setOnClickListener {
                                                mEtMaximumAltitude?.setText(
                                                    mInitialMaximumAltitude
                                                )
                                                mCustomDialog.dismiss()
                                            }
                                            mCustomDialog.show()
                                        }

                                    } else {
                                        post {
                                            ToastUtils.setResultToToast("限高保存成功")
                                            mInitialMaximumAltitude =
                                                mEtMaximumAltitude?.text.toString()
                                        }
                                    }
                                }) {
                                    ToastUtils.setResultToToast("限高设置失败")
                                    post { mEtMaximumAltitude?.setText(mInitialMaximumAltitude) }
                                }
                        }
                    } else {
                        mInitialMaximumAltitude =
                            if (TextUtils.isEmpty(mEtMaximumAltitude?.text) ||
                                mEtMaximumAltitude?.text.toString().toInt() < 20
                            ) {
                                mEtMaximumAltitude?.setText("20")
                                "20"
                            } else if (mEtMaximumAltitude?.text.toString().toInt() > 500) {
                                mEtMaximumAltitude?.setText("500")
                                "500"
                            } else {
                                mEtMaximumAltitude?.text.toString()
                            }
                    }
                    return true
                }
                return false
            }
        })
    }

    private fun refreshMaximumAltitude() {
        FlightControllerKey.KeyHeightLimit.create().get({
            Log.i(Companion.TAG, "KeyHeightLimit get onSuccess :$it")
            post {
                mEtMaximumAltitude?.setText(it.toString())
                mInitialMaximumAltitude = mEtMaximumAltitude?.text.toString()
            }
        }) {
            Log.i(Companion.TAG, "KeyHeightLimit get onFailure :$it")
            post { mInitialMaximumAltitude = mEtMaximumAltitude?.text.toString() }
        }
    }

    /**
     * 限远初始化和监听变化
     */
    private fun initMaximumFlightDistance() {
        mLimitDistanceSwitch = mFlightSettingView?.findViewById(R.id.switch_limit_distance)
        mLimitDistanceSwitch?.setOnCheckedChangeListener(object :
            CompoundButton.OnCheckedChangeListener {
            override fun onCheckedChanged(compoundButton: CompoundButton, b: Boolean) {
                if (!compoundButton.isPressed) {
                    return
                }
                FlightControllerKey.KeyDistanceLimitEnabled.create().set(b) {
                    Log.i(Companion.TAG, "KeyDistanceLimitEnabled set:$b; djiError :$it")
                    post { mLimitDistanceSwitch?.isChecked = !b }
                }
                if (mLimitDistanceSwitch?.isChecked == true) {
                    mFlightSettingView?.findViewById<View>(R.id.ly_maximum_flight_distance)?.visibility =
                        View.VISIBLE
                } else {
                    mFlightSettingView?.findViewById<View>(R.id.ly_maximum_flight_distance)?.visibility =
                        View.GONE
                }
            }
        })
        mEtMaximumFlightDistance = mFlightSettingView?.findViewById(R.id.et_maximum_flight_distance)
        mEtMaximumFlightDistance?.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(charSequence: CharSequence, i: Int, i1: Int, i2: Int) {}
            override fun onTextChanged(charSequence: CharSequence, i: Int, i1: Int, i2: Int) {
                Log.i(Companion.TAG, "mEtMaximumFlightDistance  onTextChanged :$charSequence")
                if (!TextUtils.isEmpty(charSequence)) {
                    if (charSequence.toString().toInt() in 15..8000
                    ) {
                        mEtMaximumFlightDistance?.setTextColor(resources.getColor(R.color.blue))
                    } else {
                        mEtMaximumFlightDistance?.setTextColor(resources.getColor(R.color.red))
                    }
                }
            }

            override fun afterTextChanged(editable: Editable) {}
        })
        mEtMaximumFlightDistance?.onFocusChangeListener =
            View.OnFocusChangeListener { _, hasFocus ->
                if (!hasFocus) {
                    mEtMaximumFlightDistance?.setText(mInitialMaximumFlightDistance)
                }
            }
        mEtMaximumFlightDistance?.setOnEditorActionListener(object :
            TextView.OnEditorActionListener {
            override fun onEditorAction(
                textView: TextView,
                actionId: Int,
                keyEvent: KeyEvent?
            ): Boolean {
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    if (AiriaDroneController.isAircraftConnect()) {
                        if (TextUtils.isEmpty(mEtMaximumFlightDistance?.text) || mEtMaximumFlightDistance?.text
                                .toString().toInt() < 15 || mEtMaximumFlightDistance?.text
                                .toString().toInt() > 8000
                        ) {
                            ToastUtils.setResultToToast("请输入范围内的数字")
                            mEtMaximumFlightDistance?.setText(mInitialMaximumFlightDistance)
                        } else {
                            FlightControllerKey.KeyDistanceLimit.create()
                                .set(mEtMaximumFlightDistance?.text.toString().toInt(), {
                                    ToastUtils.setResultToToast("修改成功")
                                    mInitialMaximumFlightDistance =
                                        mEtMaximumFlightDistance?.text.toString()
                                }
                                ) {
                                    ToastUtils.setResultToToast("修改失败")
                                    mEtMaximumFlightDistance?.setText(
                                        mInitialMaximumFlightDistance
                                    )
                                }
                        }
                    } else {
                        mInitialMaximumFlightDistance =
                            if (TextUtils.isEmpty(mEtMaximumFlightDistance?.text) ||
                                mEtMaximumFlightDistance?.text.toString().toInt() < 15
                            ) {
                                mEtMaximumFlightDistance?.setText("15")
                                "15"
                            } else if (mEtMaximumFlightDistance?.text.toString().toInt() > 8000) {
                                mEtMaximumFlightDistance?.setText("8000")
                                "8000"
                            } else {
                                mEtMaximumFlightDistance?.text.toString()
                            }
                    }
                    return true
                }
                return false
            }
        })
    }

    private fun refreshMaximumFlightDistance() {
        FlightControllerKey.KeyDistanceLimitEnabled.create().get({
            Log.i(Companion.TAG, "KeyDistanceLimitEnabled get onSuccess:$it")
            post {
                mLimitDistanceSwitch?.isChecked = it ?: false
                if (it == true) {
                    mFlightSettingView?.findViewById<View>(R.id.ly_maximum_flight_distance)?.visibility =
                        View.VISIBLE
                } else {
                    mFlightSettingView?.findViewById<View>(R.id.ly_maximum_flight_distance)?.visibility =
                        View.GONE
                }
            }
        }) {
            Log.i(Companion.TAG, "KeyDistanceLimitEnabled get onFailure djiError :$it")
            post {
                mLimitDistanceSwitch?.isChecked = false
                mFlightSettingView?.findViewById<View>(R.id.ly_maximum_flight_distance)?.visibility =
                    View.GONE
            }
        }

        FlightControllerKey.KeyDistanceLimit.create().get({
            Log.i(Companion.TAG, "KeyDistanceLimit get onSuccess :$it")
            it?.let {
                post {
                    mEtMaximumFlightDistance?.setText(it.toString())
                    mInitialMaximumFlightDistance = mEtMaximumFlightDistance?.text.toString()
                }
            }
        }) {
            Log.i(Companion.TAG, "KeyDistanceLimit get onFailure :$it")
            post {
                mInitialMaximumFlightDistance = mEtMaximumFlightDistance?.text.toString()
            }
        }
    }

    /**
     * 失控行为初始化和监听变化
     */
    private fun initRCSignalLost() {
        mRCSignalLostSpinner = mFlightSettingView?.findViewById(R.id.spinner_rc_signal_lost)
        mRCSignalLostAdapter = SettingsSpinnerAdapter(
            requireContext(), R.layout.settings_spinner_checked_text, resources
                .getStringArray(R.array.settings_list_rc_signal_lost), mRCSignalLostSpinner
        )
        mRCSignalLostAdapter?.setDropDownViewResource(R.layout.settings_spinner_item_layout)
        mRCSignalLostSpinner?.adapter = mRCSignalLostAdapter
        mRCSignalLostSpinner?.setOnTouchListener(
            (View.OnTouchListener { _, _ ->
                mIsFailSafeClicked = true
                false
            })
        )
        mRCSignalLostSpinner?.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                adapterView: AdapterView<*>?, view: View?,
                position: Int, l: Long
            ) {
                Log.i(Companion.TAG, "mGnssSpinner onItemSelected position :$position;l:$l")
                if (!mIsFailSafeClicked) {
                    return
                }
                mIsFailSafeClicked = false
                when (position) {
                    0 -> {
                        FlightControllerKey.KeyFailsafeAction.create()
                            .set(FailsafeAction.HOVER) {
                                Log.i(Companion.TAG, "KeyFailsafeAction set HOVER false :$it")
                                mRCSignalLostSpinner?.lastVisiblePosition?.let {
                                    post { mRCSignalLostSpinner?.setSelection(it) }
                                }
                            }
                    }
                    1 -> {
                        FlightControllerKey.KeyFailsafeAction.create()
                            .set(FailsafeAction.LANDING) {
                                Log.i(Companion.TAG, "KeyFailsafeAction set LANDING false :$it")
                                mRCSignalLostSpinner?.lastVisiblePosition?.let {
                                    post { mRCSignalLostSpinner?.setSelection(it) }
                                }
                            }
                    }
                    2 -> {
                        FlightControllerKey.KeyFailsafeAction.create()
                            .set(FailsafeAction.GOHOME) {
                                Log.i(Companion.TAG, "KeyFailsafeAction set GOHOME false :$it")
                                mRCSignalLostSpinner?.lastVisiblePosition?.let {
                                    post { mRCSignalLostSpinner?.setSelection(it) }
                                }
                            }
                    }
                }
            }

            override fun onNothingSelected(adapterView: AdapterView<*>?) {}
        }

    }

    private fun refreshFailsafe() {
        FlightControllerKey.KeyFailsafeAction.create().get({
            Log.i(Companion.TAG, "KeyFailsafeAction get success :$it")
            it?.let {
                post {
                    when (it) {
                        FailsafeAction.HOVER -> {
                            mRCSignalLostSpinner?.setSelection(0)
                        }
                        FailsafeAction.LANDING -> {
                            mRCSignalLostSpinner?.setSelection(1)
                        }
                        FailsafeAction.GOHOME -> {
                            mRCSignalLostSpinner?.setSelection(2)
                        }

                        else -> {}
                    }
                }
            }
        }) {
            Log.i(Companion.TAG, "KeyFailsafeAction get false :$it")
        }
    }

    private fun initSatelliteSystem() {
        mGnssSpinner = mFlightSettingView?.findViewById(R.id.spinner_gnss)
        mGnssAdapter = SettingsSpinnerAdapter(
            requireContext(), R.layout.settings_spinner_checked_text, resources
                .getStringArray(R.array.settings_list_gnss), mGnssSpinner
        )
        mGnssAdapter?.setDropDownViewResource(R.layout.settings_spinner_item_layout)
        mGnssSpinner?.adapter = mGnssAdapter
        mGnssSpinner?.setOnTouchListener(
            (View.OnTouchListener { _, _ ->
                mIsGnssClicked = true
                false
            })
        )
        mGnssSpinner?.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                adapterView: AdapterView<*>?, view: View?,
                position: Int, l: Long
            ) {
                Log.i(Companion.TAG, "mGnssSpinner onItemSelected position :$position;l:$l")
                if (!mIsGnssClicked) {
                    return
                }
                mIsGnssClicked = false
                if (mCustomDialog.isShowing) {
                    mCustomDialog.dismiss()
                }
                mDialogTitle.visibility = View.GONE
                mDialogMessage.text = "切换卫星定位系统模式后，请确认飞行器已完成搜星定位后以上再起飞。"
                mDialogLyBtn.visibility = View.VISIBLE
                mDialogNeutral.visibility = View.GONE
                mDialogOk.setOnClickListener {
                    if (position == 0) {
                        FlightControllerKey.KeyNavigationSatelliteSystemSource.create()
                            .set(NavigationSatelliteSystem.GPS_GLONASS) {
                                Log.i(
                                    Companion.TAG,
                                    "KeyFCUrgentStopMotorMode set IN_OUT_ALWAYS false :$it"
                                )
                                post {
                                    mGnssSpinner?.setSelection(1)
                                }
                            }
                    } else {
                        FlightControllerKey.KeyNavigationSatelliteSystemSource.create()
                            .set(NavigationSatelliteSystem.BEIDOU) {
                                Log.i(
                                    Companion.TAG,
                                    "KeyFCUrgentStopMotorMode set NEVER false :$it"
                                )
                                post {
                                    mGnssSpinner?.setSelection(0)
                                }
                            }
                    }
                    mCustomDialog.dismiss()
                }
                mDialogCancel.setOnClickListener {
                    mCustomDialog.dismiss()
                }
                mCustomDialog.show()
            }

            override fun onNothingSelected(adapterView: AdapterView<*>?) {}
        }
    }

    private fun refreshSatelliteSystem() {
        RTKCenter.getInstance().getAircraftRTKModuleEnabled(object :
            CommonCallbacks.CompletionCallbackWithParam<Boolean> {
            override fun onSuccess(aBoolean: Boolean) {
                Log.i(Companion.TAG, " onSuccess :$aBoolean")
                mGnssSpinner?.isClickable = !aBoolean
            }

            override fun onFailure(error: IDJIError) {
                Log.i(Companion.TAG, "getAircraftRTKModuleEnabled onFailure :$error")
                mGnssSpinner?.isClickable = true
            }
        })
        FlightControllerKey.KeyNavigationSatelliteSystemSource.create().get({
            Log.i(Companion.TAG, "KeyNavigationSatelliteSystemSource get onSuccess :$it")
            post {
                if (it == NavigationSatelliteSystem.GPS_GLONASS) {
                    mGnssSpinner?.setSelection(0)
                } else {
                    mGnssSpinner?.setSelection(1)
                }
            }
        }) {
            Log.i(Companion.TAG, "KeyNavigationSatelliteSystemSource get onFailure :$it")
        }
    }

    /**
     * 脚架初始化和监听变化
     */
    private fun initCoordinatedTurn() {
        mCoordinatedTurnSwitch =
            mFlightSettingView?.findViewById(R.id.switch_coordinated_turn)
        mCoordinatedTurnSwitch?.setOnCheckedChangeListener { _, b ->
            FlightControllerKey.KeyCoordinatedTurnEnabled.create().set(b) {
                Log.i(Companion.TAG, "KeyCoordinatedTurnEnabled set false :$it")
            }
        }
    }

    private fun refreshCoordinatedTurn() {
        FlightControllerKey.KeyCoordinatedTurnEnabled.create().get({
            post { mCoordinatedTurnSwitch?.isChecked = it ?: false }
        }) {
            Log.i(Companion.TAG, "KeyCoordinatedTurnEnabled get false :$it")
        }
    }

    companion object {
        private const val TAG = "Patrol@FlightSettingsFragment"
    }
}
