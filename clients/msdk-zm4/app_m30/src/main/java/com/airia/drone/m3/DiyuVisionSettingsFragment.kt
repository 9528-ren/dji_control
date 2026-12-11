package com.airia.drone.m3

import com.airia.drone.ui.fragment.settings.VisionNoteFragment

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.TextPaint
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.text.style.ImageSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RelativeLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.ContextCompat
import com.airia.drone.R
import com.airia.drone.data.AiriaDroneStatus
import com.airia.drone.ui.dialog.ChooseObstacleCloseDialog
import com.airia.drone.ui.dialog.CustomDialog
import com.airia.drone.ui.fragment.BaseFragment
import com.fczw.aipatrol.util.ToastUtils
import com.tencent.mars.xlog.Log
import dji.sdk.keyvalue.key.FlightAssistantKey
import dji.v5.common.callback.CommonCallbacks.CompletionCallback
import dji.v5.common.error.IDJIError
import dji.v5.et.cancelListen
import dji.v5.et.create
import dji.v5.et.listen
import dji.v5.et.set
import dji.v5.manager.aircraft.perception.PerceptionManager
import dji.v5.manager.aircraft.perception.data.ObstacleAvoidanceType
import dji.v5.manager.aircraft.perception.data.PerceptionDirection
import dji.v5.manager.aircraft.perception.data.PerceptionInfo
import dji.v5.manager.aircraft.perception.listener.PerceptionInformationListener
import dji.v5.ux.core.extension.textColor

/**
 * @author wangyan
 */
class DiyuVisionSettingsFragment : BaseFragment(), View.OnClickListener {
    private var mVisionSettingView: View? = null
    private var mVisionNoteFragment: BaseFragment? = null
    private var mNoteText: TextView? = null
    private lateinit var mNoteString: String
    private lateinit var mSpannableNote: SpannableString
    private var mNoteIcon: Drawable? = null

    private var mModeSelect = 0

    private var mModeHorizontal: TextView? = null
    private var mLyHorizontal: ConstraintLayout? = null
    private var mHorizontalView: ImageView? = null
    private var mLyHorizontalSwitch: RelativeLayout? = null

    @SuppressLint("UseSwitchCompatOrMaterialCode")
    private var mHorizontalSwitch: Switch? = null
    private var mLyHorizontalBrakingDistance: ConstraintLayout? = null
    private var mHorizontalBrakingDistanceSeekBar: SeekBar? = null
    private var mEtHorizontalBrakingDistance: EditText? = null
    private var mHorizontalBrakingDistance: Double = 0.0
    private var mLyHorizontalWarningDistance: ConstraintLayout? = null
    private var mHorizontalWarningDistanceSeekBar: SeekBar? = null
    private var mEtHorizontalWarningDistance: EditText? = null
    private var mHorizontalWarningDistance: Double = 0.0

    private var mModeUpward: TextView? = null
    private var mLyUpward: ConstraintLayout? = null
    private var mUpwardView: ImageView? = null

    @SuppressLint("UseSwitchCompatOrMaterialCode")
    private var mUpwardSwitch: Switch? = null
    private var mLyUpwardSwitch: RelativeLayout? = null
    private var mLyUpwardBrakingDistance: ConstraintLayout? = null
    private var mUpwardBrakingDistanceSeekBar: SeekBar? = null
    private var mEtUpwardBrakingDistance: EditText? = null
    private var mUpwardBrakingDistance: Double = 0.0
    private var mLyUpwardWarningDistance: ConstraintLayout? = null
    private var mUpwardWarningDistanceSeekBar: SeekBar? = null
    private var mEtUpwardWarningDistance: EditText? = null
    private var mUpwardWarningDistance: Double = 0.0

    private var mModeDownward: TextView? = null
    private var mLyDownward: ConstraintLayout? = null
    private var mDownwardView: ImageView? = null

    @SuppressLint("UseSwitchCompatOrMaterialCode")
    private var mDownwardSwitch: Switch? = null
    private var mLyDownwardSwitch: RelativeLayout? = null
    private var mLyDownwardBrakingDistance: ConstraintLayout? = null
    private var mDownwardBrakingDistanceSeekBar: SeekBar? = null
    private var mEtDownwardBrakingDistance: EditText? = null
    private var mDownwardBrakingDistance: Double = 0.0
    private var mLyDownwardWarningDistance: ConstraintLayout? = null
    private var mDownwardWarningDistanceSeekBar: SeekBar? = null
    private var mEtDownwardWarningDistance: EditText? = null
    private var mDownwardWarningDistance: Double = 0.0

    private var mLyAdvanced: ConstraintLayout? = null

    @SuppressLint("UseSwitchCompatOrMaterialCode")
    private var mVpsSwitch: Switch? = null
    private var mLyPrecisionLanding: ConstraintLayout? = null

    @SuppressLint("UseSwitchCompatOrMaterialCode")
    private var mPrecisionLandingSwitch: Switch? = null
    private lateinit var mCustomDialog: CustomDialog
    private lateinit var mDialogMessage: TextView
    private lateinit var mDialogOk: TextView
    private lateinit var mDialogCancel: TextView

    private var mObstacleBrake: TextView? = null
    private var mLyObstacleByPass: LinearLayout? = null
    private var mObstacleBypass: TextView? = null
    private var mObstacleClose: TextView? = null
    private var mObstacleNote: TextView? = null

    @SuppressLint("UseSwitchCompatOrMaterialCode")
    private var mFocclusionWarningSwitch: Switch? = null
    private var mLyFOcclusionWarning: ConstraintLayout? = null
    private var mChooseObstacleCloseDialog: ChooseObstacleCloseDialog? = null
    private val perceptionInformationListener = PerceptionInformationListener {
        post {
            refreshAllView(it)
        }
    }

    private var KeyToFOcclusionWarningEnable =
        FlightAssistantKey.KeyToFOcclusionWarningEnable.create()


    private fun refreshAllView(perceptionInfo: PerceptionInfo) {
        if (mVisionSettingView == null) return
        Log.i(Companion.TAG, "refreshAllView: $perceptionInfo")
        refreshObstacleView(perceptionInfo.obstacleAvoidanceType)
        refreshHorizontalSettings(perceptionInfo)
        refreshUpwardSettings(perceptionInfo)
        refreshDownwardSettings(perceptionInfo)
        refreshAdvancedSettings(perceptionInfo)
        refreshNote()
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        PerceptionManager.getInstance()
            .addPerceptionInformationListener(perceptionInformationListener)
        KeyToFOcclusionWarningEnable.listen(this, getOnce = true, onChange = {
            it?.let {
                post {
                    Log.i(Companion.TAG, "toFOcclusionWarningEnable :$it")
                    mLyFOcclusionWarning?.visibility =
                        if (AiriaDroneStatus.m4()) View.VISIBLE else View.GONE
                    mFocclusionWarningSwitch?.isChecked = it
                }
            }
        })
    }

    override fun onDestroyView() {
        PerceptionManager.getInstance()
            .removePerceptionInformationListener(perceptionInformationListener)
        if (::mCustomDialog.isInitialized) mCustomDialog.dismiss()
        mChooseObstacleCloseDialog?.dismiss()
        mChooseObstacleCloseDialog = null
        KeyToFOcclusionWarningEnable.cancelListen(this)
        mVisionSettingView = null
        super.onDestroyView()
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        mVisionSettingView = inflater.inflate(R.layout.fragment_settings_vision, container, false)
        initVisionSettings()
        return mVisionSettingView
    }

    private fun initCustomDialog() {
        mCustomDialog = CustomDialog(
            requireContext(),
            R.layout.dialog_settings_toast,
            R.style.myDialogTheme
        )
        mDialogMessage = mCustomDialog.findViewById(R.id.message)
        mDialogOk = mCustomDialog.findViewById(R.id.tv_positive)
        mDialogCancel = mCustomDialog.findViewById(R.id.tv_negative)
        mChooseObstacleCloseDialog = ChooseObstacleCloseDialog(requireContext()) { closeType ->
            if (closeType.size == 3) {
                setObstacleActionType(ObstacleAvoidanceType.CLOSE)
            } else {
                closeType.forEach { mode ->
                    when (mode) {
                        0 -> {
                            PerceptionManager.getInstance().setObstacleAvoidanceEnabled(
                                false,
                                PerceptionDirection.HORIZONTAL,
                                object : CompletionCallback {
                                    override fun onSuccess() {
                                        Log.i(
                                            Companion.TAG,
                                            "setObstacleAvoidanceEnabled set false success"
                                        )
                                    }

                                    override fun onFailure(p0: IDJIError) {
                                        Log.i(
                                            Companion.TAG,
                                            "setObstacleAvoidanceEnabled set false error $p0"
                                        )
                                    }

                                })
                        }

                        1 -> {
                            PerceptionManager.getInstance().setObstacleAvoidanceEnabled(
                                false,
                                PerceptionDirection.UPWARD,
                                object : CompletionCallback {
                                    override fun onSuccess() {
                                        Log.i(
                                            Companion.TAG,
                                            "setObstacleAvoidanceEnabled set UPWARD false success"
                                        )
                                    }

                                    override fun onFailure(p0: IDJIError) {
                                        Log.i(
                                            Companion.TAG,
                                            "setObstacleAvoidanceEnabled set UPWARD false error $p0"
                                        )
                                    }

                                })
                        }

                        2 -> {
                            PerceptionManager.getInstance().setObstacleAvoidanceEnabled(
                                false,
                                PerceptionDirection.DOWNWARD,
                                object : CompletionCallback {
                                    override fun onSuccess() {
                                        Log.i(
                                            Companion.TAG,
                                            "setObstacleAvoidanceEnabled set DOWNWARD false success"
                                        )
                                    }

                                    override fun onFailure(p0: IDJIError) {
                                        Log.i(
                                            Companion.TAG,
                                            "setObstacleAvoidanceEnabled set DOWNWARD false error $p0"
                                        )
                                    }

                                })
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (AiriaDroneStatus.getDroneStatus().perceptionInfo != null) {
            refreshAllView(AiriaDroneStatus.getDroneStatus().perceptionInfo)
        }
        if (AiriaDroneStatus.m4()) {
            mFocclusionWarningSwitch?.isChecked =
                AiriaDroneStatus.getDroneStatus().toFOcclusionWarningEnable
        }
    }

    private fun initVisionSettings() {
        mModeHorizontal = mVisionSettingView?.findViewById(R.id.mode_horizontal)
        mModeUpward = mVisionSettingView?.findViewById(R.id.mode_upward)
        mModeDownward = mVisionSettingView?.findViewById(R.id.mode_downward)
        mModeHorizontal?.setOnClickListener(this)
        mModeUpward?.setOnClickListener(this)
        mModeDownward?.setOnClickListener(this)
        initHorizontalSettings()
        initUpwardSettings()
        initDownwardSettings()
        initAdvancedSettings()
        initNote()
        initCustomDialog()
        mObstacleBrake = mVisionSettingView?.findViewById(R.id.obstacle_brake)
        mObstacleBypass = mVisionSettingView?.findViewById(R.id.obstacle_bypass)
        mObstacleClose = mVisionSettingView?.findViewById(R.id.obstacle_close)
        mLyObstacleByPass = mVisionSettingView?.findViewById(R.id.ly_obstacle_bypass)
        mObstacleBrake?.setOnClickListener(this)
        mObstacleBypass?.setOnClickListener(this)
        mObstacleClose?.setOnClickListener(this)
        mObstacleNote = mVisionSettingView?.findViewById(R.id.obstacle_note)
    }

    private fun initNote() {
        mVisionNoteFragment = VisionNoteFragment()
        mNoteText = mVisionSettingView?.findViewById(R.id.vision_note)
        mNoteString = getString(R.string.vision_note_horizontal)//字符串最后加一个两个空格以便将其替换成图标。不然就会被图标占据内容
        mSpannableNote = SpannableString("$mNoteString   ")
        mNoteIcon = ContextCompat.getDrawable(requireContext(), R.drawable.ic_hint_icon)
        mNoteIcon?.let {
            mNoteIcon?.setBounds(0, 0, it.minimumWidth, it.minimumHeight)
        }
    }

    private fun refreshNote() {
        when (mModeSelect) {
            0 -> {
                mNoteString =
                    if (AiriaDroneStatus.getDroneStatus().perceptionInfo.isHorizontalObstacleAvoidanceEnabled) {
                        getString(R.string.vision_note_horizontal)
                    } else {
                        getString(R.string.vision_note_horizontal_disable)
                    }
                mSpannableNote = SpannableString("$mNoteString   ")
                setNoteSpan()
                mNoteText?.text = mSpannableNote
                mNoteText?.movementMethod = LinkMovementMethod.getInstance()
                mNoteText?.visibility = View.VISIBLE
            }

            1 -> {
                mNoteString =
                    if (AiriaDroneStatus.getDroneStatus().perceptionInfo.isUpwardObstacleAvoidanceEnabled) {
                        getString(R.string.vision_note_upward)
                    } else {
                        getString(R.string.vision_note_upward_disable)
                    }
                mSpannableNote = SpannableString("$mNoteString   ")
                setNoteSpan()
                mNoteText?.text = mSpannableNote
                mNoteText?.movementMethod = LinkMovementMethod.getInstance()
                mNoteText?.visibility = View.VISIBLE
            }

            2 -> {
                mNoteString =
                    if (AiriaDroneStatus.getDroneStatus().perceptionInfo.isDownwardObstacleAvoidanceEnabled) {
                        getString(R.string.vision_note_downward)
                    } else {
                        getString(R.string.vision_note_downward_disable)
                    }
                mSpannableNote = SpannableString("$mNoteString   ")
                setNoteSpan()
                mNoteText?.text = mSpannableNote
                mNoteText?.movementMethod = LinkMovementMethod.getInstance()
                mNoteText?.visibility = View.VISIBLE
            }
        }
    }

    private fun setNoteSpan() {
        mSpannableNote.setSpan(//先设置最后一位空格成图标
            mNoteIcon?.let { ImageSpan(it) },
            mNoteString.length - 1,
            mNoteString.length,
            ImageSpan.ALIGN_BASELINE
        )
        mSpannableNote.setSpan(object : ClickableSpan() { //再设置后两位点击事件
            override fun onClick(widget: View) {
                mVisionNoteFragment?.let {
                    (parentFragment as? DiyuSettingsPageFragment)?.openPage(it, "感知避障说明")
                }
            }

            override fun updateDrawState(ds: TextPaint) {
                super.updateDrawState(ds)
                ds.isUnderlineText = false//取消下划线
            }
        }, mNoteString.length - 2, mNoteString.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    private fun initHorizontalSettings() {
        mLyHorizontal = mVisionSettingView?.findViewById(R.id.ly_horizontal)
        mHorizontalView = mVisionSettingView?.findViewById(R.id.horizontal_view)
        mLyHorizontalSwitch =
            mVisionSettingView?.findViewById(R.id.ly_switch_horizontal_vision_system)
        mLyHorizontalBrakingDistance =
            mVisionSettingView?.findViewById(R.id.ly_horizontal_obstacle_braking_distance)
        mLyHorizontalWarningDistance =
            mVisionSettingView?.findViewById(R.id.ly_horizontal_warning_distance)
        mHorizontalSwitch = mVisionSettingView?.findViewById(R.id.switch_horizontal_vision_system)
        mHorizontalBrakingDistanceSeekBar =
            mVisionSettingView?.findViewById(R.id.seekbar_horizontal_obstacle_braking_distance)
        mEtHorizontalBrakingDistance =
            mVisionSettingView?.findViewById(R.id.et_horizontal_obstacle_braking_distance)
        mHorizontalWarningDistanceSeekBar =
            mVisionSettingView?.findViewById(R.id.seekbar_horizontal_warning_distance)
        mEtHorizontalWarningDistance =
            mVisionSettingView?.findViewById(R.id.et_horizontal_warning_distance)
        mHorizontalSwitch?.setOnCheckedChangeListener { compoundButton, isChecked ->
            if (!compoundButton.isPressed) {
                mLyHorizontalBrakingDistance?.visibility =
                    if (isChecked) View.VISIBLE else View.GONE
                mHorizontalView?.setImageResource(if (isChecked) R.drawable.hsi_perception_visual_only else R.drawable.hsi_perception_disable)
                return@setOnCheckedChangeListener
            }
            if (!isChecked) {
                if (mCustomDialog.isShowing) {
                    mCustomDialog.dismiss()
                }
                mDialogMessage.text =
                    "关闭后，飞行器水平避障系统将不可用，飞行器水平四项有障碍物时将无告警，障碍物距离过近时将不会刹停。确认关闭？"
                mDialogOk.setOnClickListener {
                    PerceptionManager.getInstance().setObstacleAvoidanceEnabled(
                        false,
                        PerceptionDirection.HORIZONTAL,
                        object : CompletionCallback {
                            override fun onSuccess() {
                                Log.i(
                                    Companion.TAG,
                                    "setObstacleAvoidanceEnabled set false success"
                                )
                            }

                            override fun onFailure(p0: IDJIError) {
                                Log.i(
                                    Companion.TAG,
                                    "setObstacleAvoidanceEnabled set false error $p0"
                                )
                                post { mHorizontalSwitch?.isChecked = !isChecked }
                            }

                        })
                    mCustomDialog.dismiss()
                }
                mDialogCancel.setOnClickListener {
                    post { mHorizontalSwitch?.isChecked = true }
                    mCustomDialog.dismiss()
                }
                mCustomDialog.show()
            } else {
                PerceptionManager.getInstance().setObstacleAvoidanceEnabled(
                    true,
                    PerceptionDirection.HORIZONTAL,
                    object : CompletionCallback {
                        override fun onSuccess() {
                            Log.i(Companion.TAG, "setObstacleAvoidanceEnabled set true success")
                        }

                        override fun onFailure(p0: IDJIError) {
                            Log.i(Companion.TAG, "setObstacleAvoidanceEnabled set true error $p0")
                            post { mHorizontalSwitch?.isChecked = !isChecked }
                        }

                    })
            }
        }

        mHorizontalBrakingDistanceSeekBar?.setOnSeekBarChangeListener(object :
            SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                seekBar?.let {
                    if (!seekBar.isPressed) {
                        return
                    }
                    Log.i(Companion.TAG, "HorizontalDistance :$progress")
                    FlightAssistantKey.KeyHorizontalAvoidanceDistance.create()
                        .set(progress.toDouble(), {
                            Log.i(
                                Companion.TAG,
                                "KeyHorizontalAvoidanceDistance set success $progress"
                            )
                            mHorizontalBrakingDistance = progress.toDouble()
                            post { mEtHorizontalBrakingDistance?.setText(progress.toString()) }
                        }) {
                            Log.i(Companion.TAG, "KeyHorizontalAvoidanceDistance set error $it")
                            post {
                                mHorizontalBrakingDistanceSeekBar?.progress =
                                    mHorizontalBrakingDistance.toInt()
                            }
                        }
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {
            }

            override fun onStopTrackingTouch(seekBar: SeekBar?) {
            }

        })

        mEtHorizontalBrakingDistance?.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                Log.i(
                    Companion.TAG,
                    "HorizontalBrakingDistance :" + mEtHorizontalBrakingDistance?.text
                )
                val distance = mEtHorizontalBrakingDistance?.text.toString().toDouble()
                PerceptionManager.getInstance().setObstacleAvoidanceBrakingDistance(
                    distance,
                    PerceptionDirection.HORIZONTAL,
                    object : CompletionCallback {
                        override fun onSuccess() {
                            Log.i(
                                Companion.TAG,
                                "setObstacleAvoidanceBrakingDistance set HORIZONTAL success $distance"
                            )
                            mHorizontalBrakingDistance = distance
                            post { mHorizontalBrakingDistanceSeekBar?.progress = distance.toInt() }
                        }

                        override fun onFailure(p0: IDJIError) {
                            Log.i(
                                Companion.TAG,
                                "setObstacleAvoidanceBrakingDistance set HORIZONTAL error $p0"
                            )
                            post { mEtHorizontalBrakingDistance?.setText(mHorizontalBrakingDistance.toString()) }
                        }
                    })
                return@setOnEditorActionListener true
            }
            return@setOnEditorActionListener false
        }

        mHorizontalWarningDistanceSeekBar?.setOnSeekBarChangeListener(object :
            SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                seekBar?.let {
                    if (!seekBar.isPressed) {
                        return
                    }
                    Log.i(Companion.TAG, "HorizontalWarningDistance :$progress")
                    PerceptionManager.getInstance().setObstacleAvoidanceWarningDistance(
                        progress.toDouble(),
                        PerceptionDirection.HORIZONTAL,
                        object : CompletionCallback {
                            override fun onSuccess() {
                                Log.i(
                                    Companion.TAG,
                                    "setObstacleAvoidanceWarningDistance set HORIZONTAL success $progress"
                                )
                                mHorizontalWarningDistance = progress.toDouble()
                                post { mEtHorizontalWarningDistance?.setText(progress.toString()) }
                            }

                            override fun onFailure(p0: IDJIError) {
                                Log.i(
                                    Companion.TAG,
                                    "setObstacleAvoidanceWarningDistance set HORIZONTAL error $p0"
                                )
                                post {
                                    mHorizontalWarningDistanceSeekBar?.progress =
                                        mHorizontalWarningDistance.toInt()
                                }
                            }
                        })
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {
            }

            override fun onStopTrackingTouch(seekBar: SeekBar?) {
            }

        })

        mEtHorizontalWarningDistance?.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                Log.i(
                    Companion.TAG,
                    "HorizontalWarningDistance :" + mEtHorizontalWarningDistance?.text
                )
                val distance = mEtHorizontalWarningDistance?.text.toString().toDouble()
                PerceptionManager.getInstance().setObstacleAvoidanceWarningDistance(
                    distance,
                    PerceptionDirection.HORIZONTAL,
                    object : CompletionCallback {
                        override fun onSuccess() {
                            Log.i(
                                Companion.TAG,
                                "setObstacleAvoidanceWarningDistance set HORIZONTAL success $distance"
                            )
                            mHorizontalWarningDistance = distance
                            post { mHorizontalWarningDistanceSeekBar?.progress = distance.toInt() }
                        }

                        override fun onFailure(p0: IDJIError) {
                            Log.i(
                                Companion.TAG,
                                "setObstacleAvoidanceWarningDistance set HORIZONTAL error $p0"
                            )
                            post { mEtHorizontalWarningDistance?.setText(mHorizontalWarningDistance.toString()) }
                        }
                    })
                return@setOnEditorActionListener true
            }
            return@setOnEditorActionListener false
        }
    }

    private fun refreshHorizontalSettings(perceptionInfo: PerceptionInfo) {
        post {
            mHorizontalSwitch?.isChecked = perceptionInfo.isHorizontalObstacleAvoidanceEnabled
            mHorizontalView?.setImageResource(if (perceptionInfo.isHorizontalObstacleAvoidanceEnabled) R.drawable.hsi_perception_visual_only else R.drawable.hsi_perception_disable)
            mHorizontalBrakingDistance = perceptionInfo.horizontalObstacleAvoidanceBrakingDistance
            mHorizontalBrakingDistanceSeekBar?.progress = mHorizontalBrakingDistance.toInt()
            mEtHorizontalBrakingDistance?.setText(
                String.format(
                    "%.1f",
                    mHorizontalBrakingDistance
                )
            )
            mHorizontalWarningDistance = perceptionInfo.horizontalObstacleAvoidanceWarningDistance
            mHorizontalWarningDistanceSeekBar?.progress = mHorizontalWarningDistance.toInt()
            mEtHorizontalWarningDistance?.setText(
                String.format(
                    "%.1f",
                    mHorizontalWarningDistance
                )
            )

            when (perceptionInfo.obstacleAvoidanceType) {
                ObstacleAvoidanceType.BYPASS -> {
                    mLyHorizontalBrakingDistance?.visibility = View.GONE
                    mLyHorizontalSwitch?.visibility = View.GONE
                }

                ObstacleAvoidanceType.BRAKE -> {
                    mLyHorizontalBrakingDistance?.visibility = View.VISIBLE
                    mLyHorizontalSwitch?.visibility = View.VISIBLE
                }

                ObstacleAvoidanceType.CLOSE -> {
                    mLyHorizontalBrakingDistance?.visibility = View.GONE
                    mLyHorizontalSwitch?.visibility = View.VISIBLE
                }

                null -> {
                    mLyHorizontalBrakingDistance?.visibility = View.VISIBLE
                    mLyHorizontalSwitch?.visibility = View.VISIBLE
                }
            }
        }
    }

    private fun initUpwardSettings() {
        mLyUpward = mVisionSettingView?.findViewById(R.id.ly_upward)
        mUpwardView = mVisionSettingView?.findViewById(R.id.upward_view)
        mLyUpwardSwitch = mVisionSettingView?.findViewById(R.id.rl_upward_vision_system)
        mLyUpwardBrakingDistance =
            mVisionSettingView?.findViewById(R.id.ly_upward_obstacle_braking_distance)
        mLyUpwardWarningDistance =
            mVisionSettingView?.findViewById(R.id.ly_upward_obstacle_warning_distance)
        mUpwardSwitch = mVisionSettingView?.findViewById(R.id.switch_upward_vision_system)
        mUpwardBrakingDistanceSeekBar =
            mVisionSettingView?.findViewById(R.id.seekbar_upward_obstacle_braking_distance)
        mEtUpwardBrakingDistance =
            mVisionSettingView?.findViewById(R.id.et_upward_obstacle_braking_distance)
        mUpwardWarningDistanceSeekBar =
            mVisionSettingView?.findViewById(R.id.seekbar_upward_warning_distance)
        mEtUpwardWarningDistance =
            mVisionSettingView?.findViewById(R.id.et_upward_warning_distance)
        mUpwardSwitch?.setOnCheckedChangeListener { compoundButton, isChecked ->
            if (!compoundButton.isPressed) {
                mLyUpwardBrakingDistance?.visibility = if (isChecked) View.VISIBLE else View.GONE
                mUpwardView?.setImageResource(if (isChecked) R.drawable.pfd_vertical_perception_upward else R.drawable.pfd_vertical_perception_upward_disable)
                return@setOnCheckedChangeListener
            }
            if (!isChecked) {
                if (mCustomDialog.isShowing) {
                    mCustomDialog.dismiss()
                }
                mDialogMessage.text =
                    "关闭后，飞行器上方避障系统将不可用，飞行器上方有障碍物时将无告警，障碍物距离过近时将不会刹停。确认关闭？"
                mDialogOk.setOnClickListener {
                    PerceptionManager.getInstance().setObstacleAvoidanceEnabled(
                        false,
                        PerceptionDirection.UPWARD,
                        object : CompletionCallback {
                            override fun onSuccess() {
                                Log.i(
                                    Companion.TAG,
                                    "setObstacleAvoidanceEnabled set UPWARD false success"
                                )
                            }

                            override fun onFailure(p0: IDJIError) {
                                Log.i(
                                    Companion.TAG,
                                    "setObstacleAvoidanceEnabled set UPWARD false error $p0"
                                )
                                post { mUpwardSwitch?.isChecked = !isChecked }
                            }

                        })
                    mCustomDialog.dismiss()
                }
                mDialogCancel.setOnClickListener {
                    post { mUpwardSwitch?.isChecked = !isChecked }
                    mCustomDialog.dismiss()
                }
                mCustomDialog.show()
            } else {
                PerceptionManager.getInstance().setObstacleAvoidanceEnabled(
                    true,
                    PerceptionDirection.UPWARD,
                    object : CompletionCallback {
                        override fun onSuccess() {
                            Log.i(
                                Companion.TAG,
                                "setObstacleAvoidanceEnabled set UPWARD true success"
                            )
                        }

                        override fun onFailure(p0: IDJIError) {
                            Log.i(
                                Companion.TAG,
                                "setObstacleAvoidanceEnabled set UPWARD true error $p0"
                            )
                            post { mUpwardSwitch?.isChecked = !isChecked }
                        }

                    })
            }
        }

        mUpwardBrakingDistanceSeekBar?.setOnSeekBarChangeListener(object :
            SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                seekBar?.let {
                    if (!seekBar.isPressed) {
                        return
                    }
                    Log.i(Companion.TAG, "UpwardDistance :$progress")
                    PerceptionManager.getInstance().setObstacleAvoidanceBrakingDistance(
                        progress.toDouble(),
                        PerceptionDirection.UPWARD,
                        object : CompletionCallback {
                            override fun onSuccess() {
                                Log.i(
                                    Companion.TAG,
                                    "setObstacleAvoidanceBrakingDistance set UPWARD success $progress"
                                )
                                mUpwardBrakingDistance = progress.toDouble()
                                post { mEtUpwardBrakingDistance?.setText(progress.toString()) }
                            }

                            override fun onFailure(p0: IDJIError) {
                                Log.i(
                                    Companion.TAG,
                                    "setObstacleAvoidanceBrakingDistance set UPWARD error $p0"
                                )
                                post {
                                    mUpwardBrakingDistanceSeekBar?.progress =
                                        mUpwardBrakingDistance.toInt()
                                }
                            }

                        })
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {
            }

            override fun onStopTrackingTouch(seekBar: SeekBar?) {
            }

        })

        mEtUpwardBrakingDistance?.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                Log.i(Companion.TAG, "UpwardBrakingDistance :" + mEtUpwardBrakingDistance?.text)
                val distance = mEtUpwardBrakingDistance?.text.toString().toDouble()
                PerceptionManager.getInstance().setObstacleAvoidanceBrakingDistance(
                    distance,
                    PerceptionDirection.UPWARD,
                    object : CompletionCallback {
                        override fun onSuccess() {
                            Log.i(
                                Companion.TAG,
                                "setObstacleAvoidanceBrakingDistance set UPWARD success $distance"
                            )
                            mUpwardBrakingDistance = distance
                            post { mUpwardBrakingDistanceSeekBar?.progress = distance.toInt() }
                        }

                        override fun onFailure(p0: IDJIError) {
                            Log.i(
                                Companion.TAG,
                                "setObstacleAvoidanceBrakingDistance set UPWARD error $p0"
                            )
                            post { mEtUpwardBrakingDistance?.setText(mUpwardBrakingDistance.toString()) }
                        }
                    })
                return@setOnEditorActionListener true
            }
            return@setOnEditorActionListener false
        }

        mUpwardWarningDistanceSeekBar?.setOnSeekBarChangeListener(object :
            SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                seekBar?.let {
                    if (!seekBar.isPressed) {
                        return
                    }
                    Log.i(Companion.TAG, "UpwardWarningDistance :$progress")
                    PerceptionManager.getInstance().setObstacleAvoidanceWarningDistance(
                        progress.toDouble(),
                        PerceptionDirection.UPWARD,
                        object : CompletionCallback {
                            override fun onSuccess() {
                                Log.i(
                                    Companion.TAG,
                                    "setObstacleAvoidanceWarningDistance set UPWARD success $progress"
                                )
                                mUpwardWarningDistance = progress.toDouble()
                                post { mEtUpwardWarningDistance?.setText(progress.toString()) }
                            }

                            override fun onFailure(p0: IDJIError) {
                                Log.i(
                                    Companion.TAG,
                                    "setObstacleAvoidanceWarningDistance set UPWARD error $p0"
                                )
                                post {
                                    mUpwardWarningDistanceSeekBar?.progress =
                                        mUpwardWarningDistance.toInt()
                                }
                            }

                        })
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {
            }

            override fun onStopTrackingTouch(seekBar: SeekBar?) {
            }

        })

        mEtUpwardWarningDistance?.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                Log.i(Companion.TAG, "UpwardWarningDistance :" + mEtUpwardWarningDistance?.text)
                val distance = mEtUpwardWarningDistance?.text.toString().toDouble()
                PerceptionManager.getInstance().setObstacleAvoidanceWarningDistance(
                    distance,
                    PerceptionDirection.UPWARD,
                    object : CompletionCallback {
                        override fun onSuccess() {
                            Log.i(
                                Companion.TAG,
                                "setObstacleAvoidanceWarningDistance set UPWARD success $distance"
                            )
                            mUpwardWarningDistance = distance
                            post { mUpwardWarningDistanceSeekBar?.progress = distance.toInt() }
                        }

                        override fun onFailure(p0: IDJIError) {
                            Log.i(
                                Companion.TAG,
                                "setObstacleAvoidanceWarningDistance set UPWARD error $p0"
                            )
                            post {
                                mEtUpwardWarningDistance?.setText( String.format(
                                        "%.1f",mUpwardWarningDistance))
                            }
                        }

                    })
                return@setOnEditorActionListener true
            }
            return@setOnEditorActionListener false
        }
    }

    private fun refreshUpwardSettings(perceptionInfo: PerceptionInfo) {
        post {
            mUpwardSwitch?.isChecked = perceptionInfo.isUpwardObstacleAvoidanceEnabled
            mUpwardView?.setImageResource(if (perceptionInfo.isUpwardObstacleAvoidanceEnabled) R.drawable.pfd_vertical_perception_upward else R.drawable.pfd_vertical_perception_upward_disable)
            mUpwardBrakingDistance = perceptionInfo.upwardObstacleAvoidanceBrakingDistance
            mUpwardBrakingDistanceSeekBar?.progress = mUpwardBrakingDistance.toInt()
            mEtUpwardBrakingDistance?.setText(
                String.format(
                    "%.1f",
                    mUpwardBrakingDistance
                )
            )
            mUpwardWarningDistance = perceptionInfo.upwardObstacleAvoidanceWarningDistance
            mUpwardWarningDistanceSeekBar?.progress = mUpwardWarningDistance.toInt()
            mEtUpwardWarningDistance?.setText(
                String.format(
                    "%.1f",
                    mUpwardWarningDistance
                )
            )
            when (perceptionInfo.obstacleAvoidanceType) {
                ObstacleAvoidanceType.BYPASS -> {
                    mLyUpwardBrakingDistance?.visibility = View.GONE
                    mLyUpwardSwitch?.visibility = View.GONE
                }

                ObstacleAvoidanceType.BRAKE -> {
                    mLyUpwardBrakingDistance?.visibility = View.VISIBLE
                    mLyUpwardSwitch?.visibility = View.VISIBLE
                }

                ObstacleAvoidanceType.CLOSE -> {
                    mLyUpwardBrakingDistance?.visibility = View.GONE
                    mLyUpwardSwitch?.visibility = View.VISIBLE
                }

                null -> {
                    mLyUpwardBrakingDistance?.visibility = View.VISIBLE
                    mLyUpwardSwitch?.visibility = View.VISIBLE
                }
            }
        }
    }

    private fun initDownwardSettings() {
        mLyDownward = mVisionSettingView?.findViewById(R.id.ly_downward)
        mDownwardView = mVisionSettingView?.findViewById(R.id.downward_view)
        mLyDownwardSwitch = mVisionSettingView?.findViewById(R.id.rl_downward_vision_system)
        mLyDownwardBrakingDistance =
            mVisionSettingView?.findViewById(R.id.ly_downward_obstacle_braking_distance)
        mLyDownwardWarningDistance =
            mVisionSettingView?.findViewById(R.id.ly_downward_warning_distance)
        mDownwardSwitch = mVisionSettingView?.findViewById(R.id.switch_downward_vision_system)
        mDownwardBrakingDistanceSeekBar =
            mVisionSettingView?.findViewById(R.id.seekbar_downward_obstacle_braking_distance)
        mEtDownwardBrakingDistance =
            mVisionSettingView?.findViewById(R.id.et_downward_obstacle_braking_distance)
        mDownwardWarningDistanceSeekBar =
            mVisionSettingView?.findViewById(R.id.seekbar_downward_warning_distance)
        mEtDownwardWarningDistance =
            mVisionSettingView?.findViewById(R.id.et_downward_warning_distance)
        mDownwardSwitch?.setOnCheckedChangeListener { compoundButton, isChecked ->
            if (!compoundButton.isPressed) {
                mLyDownwardBrakingDistance?.visibility =
                    if (isChecked) View.VISIBLE else View.INVISIBLE
                mDownwardView?.setImageResource(if (isChecked) R.drawable.pfd_vertical_perception_downward else R.drawable.pfd_vertical_perception_downward_disable)
                return@setOnCheckedChangeListener
            }
            if (!isChecked) {
                if (mCustomDialog.isShowing) {
                    mCustomDialog.dismiss()
                }
                mDialogMessage.text =
                    "关闭后，飞行器下方避障系统将不可用，飞行器下方有障碍物时将无告警，障碍物距离过近时将不会刹停。确认关闭？"
                mDialogOk.setOnClickListener {
                    PerceptionManager.getInstance().setObstacleAvoidanceEnabled(
                        false,
                        PerceptionDirection.DOWNWARD,
                        object : CompletionCallback {
                            override fun onSuccess() {
                                Log.i(
                                    Companion.TAG,
                                    "setObstacleAvoidanceEnabled set DOWNWARD false success"
                                )
                            }

                            override fun onFailure(p0: IDJIError) {
                                Log.i(
                                    Companion.TAG,
                                    "setObstacleAvoidanceEnabled set DOWNWARD false error $p0"
                                )
                                post {
                                    mDownwardSwitch?.isChecked = !isChecked
                                }
                            }

                        })
                    mCustomDialog.dismiss()
                }
                mDialogCancel.setOnClickListener {
                    post { mDownwardSwitch?.isChecked = !isChecked }
                    mCustomDialog.dismiss()
                }
                mCustomDialog.show()
            } else {
                PerceptionManager.getInstance().setObstacleAvoidanceEnabled(
                    true,
                    PerceptionDirection.DOWNWARD,
                    object : CompletionCallback {
                        override fun onSuccess() {
                            Log.i(
                                Companion.TAG,
                                "setObstacleAvoidanceEnabled set DOWNWARD true success"
                            )
                        }

                        override fun onFailure(p0: IDJIError) {
                            Log.i(
                                Companion.TAG,
                                "setObstacleAvoidanceEnabled set DOWNWARD true error $p0"
                            )
                            post {
                                mDownwardSwitch?.isChecked = !isChecked
                            }
                        }

                    })
            }
        }
        mDownwardBrakingDistanceSeekBar?.setOnSeekBarChangeListener(object :
            SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                seekBar?.let {
                    if (!seekBar.isPressed) {
                        return
                    }
                    val targetValue = progress2Distance(progress, 5)
                    Log.i(Companion.TAG, "DownwardDistance :$targetValue")

                    PerceptionManager.getInstance().setObstacleAvoidanceBrakingDistance(
                        targetValue,
                        PerceptionDirection.DOWNWARD,
                        object : CompletionCallback {
                            override fun onSuccess() {
                                Log.i(
                                    Companion.TAG,
                                    "KeyDownwardsAvoidanceDistance set success $targetValue"
                                )
                                mDownwardBrakingDistance = targetValue
                                post {
                                    mEtDownwardBrakingDistance?.setText(
                                        String.format(
                                            "%.1f",
                                            mDownwardBrakingDistance
                                        )
                                    )
                                }
                            }

                            override fun onFailure(error: IDJIError) {
                                Log.i(Companion.TAG, "KeyDownwardsAvoidanceDistance set error $it")
                                post {
                                    val progress = distance2Progress(mDownwardBrakingDistance, 5)
                                    mDownwardBrakingDistanceSeekBar?.progress = progress
                                }
                            }
                        })
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {
            }

            override fun onStopTrackingTouch(seekBar: SeekBar?) {
            }

        })

        mEtDownwardBrakingDistance?.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                Log.i(Companion.TAG, "DownwardBrakingDistance :" + mEtDownwardBrakingDistance?.text)
                val targetValue = mEtDownwardBrakingDistance?.text.toString().toDouble()
                PerceptionManager.getInstance().setObstacleAvoidanceBrakingDistance(
                    targetValue,
                    PerceptionDirection.DOWNWARD,
                    object : CompletionCallback {
                        override fun onSuccess() {
                            Log.i(
                                Companion.TAG,
                                "KeyDownwardsAvoidanceDistance set success $targetValue"
                            )
                            mDownwardBrakingDistance = targetValue
                            post {
                                val progress = distance2Progress(mDownwardBrakingDistance, 5)
                                mDownwardBrakingDistanceSeekBar?.progress = progress
                            }
                        }

                        override fun onFailure(error: IDJIError) {
                            Log.i(Companion.TAG, "KeyDownwardsAvoidanceDistance set error $error")
                            post {
                                mEtDownwardBrakingDistance?.setText(
                                    String.format(
                                        "%.1f",
                                        mDownwardBrakingDistance
                                    )
                                )
                            }
                        }
                    })
                return@setOnEditorActionListener true
            }
            return@setOnEditorActionListener false
        }

        mDownwardWarningDistanceSeekBar?.setOnSeekBarChangeListener(object :
            SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                seekBar?.let {
                    if (!seekBar.isPressed) {
                        return
                    }
                    Log.i(Companion.TAG, "DownwardWarningDistance :$progress")
                    PerceptionManager.getInstance().setObstacleAvoidanceWarningDistance(
                        progress.toDouble(),
                        PerceptionDirection.DOWNWARD,
                        object : CompletionCallback {
                            override fun onSuccess() {
                                Log.i(
                                    Companion.TAG,
                                    "setObstacleAvoidanceWarningDistance set DOWNWARD success $progress"
                                )
                                mDownwardWarningDistance = progress.toDouble()
                                post { mEtDownwardWarningDistance?.setText(progress.toString()) }
                            }

                            override fun onFailure(p0: IDJIError) {
                                Log.i(
                                    Companion.TAG,
                                    "setObstacleAvoidanceWarningDistance set DOWNWARD error $p0"
                                )
                                post {
                                    mDownwardWarningDistanceSeekBar?.progress =
                                        mDownwardWarningDistance.toInt()
                                }
                            }

                        })
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {
            }

            override fun onStopTrackingTouch(seekBar: SeekBar?) {
            }

        })

        mEtDownwardWarningDistance?.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                Log.i(Companion.TAG, "DownwardWarningDistance :" + mEtDownwardWarningDistance?.text)
                val distance = mEtDownwardWarningDistance?.text.toString().toDouble()
                PerceptionManager.getInstance().setObstacleAvoidanceWarningDistance(
                    distance,
                    PerceptionDirection.DOWNWARD,
                    object : CompletionCallback {
                        override fun onSuccess() {
                            Log.i(
                                Companion.TAG,
                                "setObstacleAvoidanceWarningDistance set DOWNWARD success $distance"
                            )
                            mDownwardWarningDistance = distance
                            post { mDownwardWarningDistanceSeekBar?.progress = distance.toInt() }
                        }

                        override fun onFailure(p0: IDJIError) {
                            Log.i(
                                Companion.TAG,
                                "setObstacleAvoidanceWarningDistance set DOWNWARD error $p0"
                            )
                            post { mEtDownwardWarningDistance?.setText(String.format(
                                    "%.1f",mDownwardWarningDistance))}
                        }

                    })
                return@setOnEditorActionListener true
            }
            return@setOnEditorActionListener false
        }
    }

    private fun refreshDownwardSettings(perceptionInfo: PerceptionInfo) {
        post {
            mDownwardSwitch?.isChecked = perceptionInfo.isDownwardObstacleAvoidanceEnabled
            mDownwardView?.setImageResource(if (perceptionInfo.isDownwardObstacleAvoidanceEnabled) R.drawable.pfd_vertical_perception_downward else R.drawable.pfd_vertical_perception_downward_disable)
            mDownwardBrakingDistance = perceptionInfo.downwardObstacleAvoidanceBrakingDistance
            val progress = distance2Progress(mDownwardBrakingDistance, 5)
            mDownwardBrakingDistanceSeekBar?.progress = progress
            mEtDownwardBrakingDistance?.setText(
                String.format(
                    "%.1f",
                    mDownwardBrakingDistance
                )
            )
            mDownwardWarningDistance = perceptionInfo.downwardObstacleAvoidanceWarningDistance
            mDownwardWarningDistanceSeekBar?.progress = mDownwardWarningDistance.toInt()
            mEtDownwardWarningDistance?.setText(
                String.format(
                    "%.1f",
                    mDownwardWarningDistance
                )
            )
            when (perceptionInfo.obstacleAvoidanceType) {
                ObstacleAvoidanceType.BYPASS -> {
                    mLyDownwardBrakingDistance?.visibility = View.GONE
                    mLyDownwardSwitch?.visibility = View.GONE
                }

                ObstacleAvoidanceType.BRAKE -> {
                    mLyDownwardBrakingDistance?.visibility = View.VISIBLE
                    mLyDownwardSwitch?.visibility = View.VISIBLE
                }

                ObstacleAvoidanceType.CLOSE -> {
                    mLyDownwardBrakingDistance?.visibility = View.GONE
                    mLyDownwardSwitch?.visibility = View.VISIBLE
                }

                null -> {
                    mLyDownwardBrakingDistance?.visibility = View.VISIBLE
                    mLyDownwardSwitch?.visibility = View.VISIBLE
                }
            }
        }
    }

    private fun initAdvancedSettings() {
        mLyAdvanced = mVisionSettingView?.findViewById(R.id.ly_advanced)
        mVpsSwitch = mVisionSettingView?.findViewById(R.id.switch_vision_position)
        mLyPrecisionLanding = mVisionSettingView?.findViewById(R.id.ly_precision_landing)
        mPrecisionLandingSwitch = mVisionSettingView?.findViewById(R.id.switch_precision_landing)
        mFocclusionWarningSwitch = mVisionSettingView?.findViewById(R.id.switch_focclusion_Warning)
        mLyFOcclusionWarning = mVisionSettingView?.findViewById(R.id.ly_focclusion_Warning)
        if (AiriaDroneStatus.m4()) {
            mLyPrecisionLanding?.visibility = View.VISIBLE
            mLyFOcclusionWarning?.visibility = View.VISIBLE
        } else {
            mLyPrecisionLanding?.visibility = View.GONE
            mLyFOcclusionWarning?.visibility = View.GONE
        }
        mVpsSwitch?.setOnCheckedChangeListener(CompoundButton.OnCheckedChangeListener { compoundButton, check ->
            if (!compoundButton.isPressed) {
                mLyPrecisionLanding?.visibility = if (check) View.VISIBLE else View.GONE
                return@OnCheckedChangeListener
            }
            if (!check) {
                if (mCustomDialog.isShowing) {
                    mCustomDialog.dismiss()
                }
                mDialogMessage.text =
                    "关闭后将对飞行器造成以下影响：\n 1、无法在室内低空定高悬停；\n 2、无法在室内使用避障功能；\n 3、降落速度保护将无法正常运行（高速着陆可能导致机体受损，请注意着陆速度）。\n是否确认关闭？"
                mDialogOk.setOnClickListener {
                    PerceptionManager.getInstance()
                        .setVisionPositioningEnabled(check, object : CompletionCallback {
                            override fun onSuccess() {
                                Log.i(
                                    Companion.TAG,
                                    "setVisionPositioningEnabled set success $check"
                                )
                            }

                            override fun onFailure(p0: IDJIError) {
                                Log.i(Companion.TAG, "setVisionPositioningEnabled set error $p0")
                                post { mVpsSwitch?.isChecked = !check }
                            }
                        })
                    mCustomDialog.dismiss()
                }
                mDialogCancel.setOnClickListener {
                    post { mVpsSwitch?.isChecked = !check }
                    mCustomDialog.dismiss()
                }
                mCustomDialog.show()
            } else {
                PerceptionManager.getInstance()
                    .setVisionPositioningEnabled(check, object : CompletionCallback {
                        override fun onSuccess() {
                            Log.i(Companion.TAG, "setVisionPositioningEnabled set success $check")
                            post {
                                mLyPrecisionLanding?.visibility = View.VISIBLE
                            }
                        }

                        override fun onFailure(p0: IDJIError) {
                            Log.i(Companion.TAG, "setVisionPositioningEnabled set error $p0")
                            post { mVpsSwitch?.isChecked = !check }
                        }
                    })
            }
        })
        mPrecisionLandingSwitch?.setOnCheckedChangeListener(CompoundButton.OnCheckedChangeListener { compoundButton, check ->
            if (!compoundButton.isPressed) {
                return@OnCheckedChangeListener
            }
            PerceptionManager.getInstance()
                .setPrecisionLandingEnabled(check, object : CompletionCallback {
                    override fun onSuccess() {
                        Log.i(Companion.TAG, "KeyPrecisionLandingEnabled set success $check")
                    }

                    override fun onFailure(p0: IDJIError) {
                        Log.i(Companion.TAG, "KeyPrecisionLandingEnabled set error $p0")
                        post { mPrecisionLandingSwitch?.isChecked = !check }
                    }
                })
        })
        mFocclusionWarningSwitch?.setOnCheckedChangeListener(CompoundButton.OnCheckedChangeListener { compoundButton, check ->
            if (!compoundButton.isPressed) {
                return@OnCheckedChangeListener
            }
            KeyToFOcclusionWarningEnable.set(check, onSuccess = {
                Log.i(Companion.TAG, "KeyToFOcclusionWarningEnable$check 成功")
            }, onFailure = {
                Log.i(Companion.TAG, "KeyToFOcclusionWarningEnable$check 失败，$it")
                post { mFocclusionWarningSwitch?.isChecked = !check }
            })
        })
    }

    private fun refreshAdvancedSettings(perceptionInfo: PerceptionInfo) {
        post {
            mVpsSwitch?.isChecked = perceptionInfo.isVisionPositioningEnabled
            if (mVpsSwitch?.isChecked == true && AiriaDroneStatus.m4()) {
                mLyPrecisionLanding?.visibility = View.VISIBLE
            } else {
                mLyPrecisionLanding?.visibility = View.GONE
            }
            post { mPrecisionLandingSwitch?.isChecked = perceptionInfo.isPrecisionLandingEnabled }
        }
    }

    override fun onClick(view: View) {
        when (view.id) {
            R.id.mode_horizontal -> post {
                mModeSelect = 0
                changeView()
            }

            R.id.mode_upward -> post {
                mModeSelect = 1
                changeView()
            }

            R.id.mode_downward -> post {
                mModeSelect = 2
                changeView()
            }

            R.id.obstacle_brake -> post {
                setObstacleActionType(ObstacleAvoidanceType.BRAKE)
            }

            R.id.obstacle_bypass -> post {
                setObstacleActionType(ObstacleAvoidanceType.BYPASS)
            }

            R.id.obstacle_close -> post {
                handleClickObstacleClose()
            }
        }
    }

    private fun handleClickObstacleClose() {
        when (AiriaDroneStatus.getDroneStatus().perceptionInfo.obstacleAvoidanceType) {
            ObstacleAvoidanceType.BRAKE -> {
                post {
                    if (mChooseObstacleCloseDialog?.isShowing == true) {
                        mChooseObstacleCloseDialog?.dismiss()
                    }
                    mChooseObstacleCloseDialog?.refreshCheck()
                    mChooseObstacleCloseDialog?.show()
                }
            }

            ObstacleAvoidanceType.BYPASS -> {
                post {
                    if (mCustomDialog.isShowing) {
                        mCustomDialog.dismiss()
                    }
                    mDialogMessage.text =
                        "关闭后，飞行器全向避障系统将不可用，飞行器全向有障碍物时将不会自动刹停，但仍会显示障碍物信息。确认关闭？"
                    mDialogOk.setOnClickListener {
                        setObstacleActionType(ObstacleAvoidanceType.CLOSE)
                        mCustomDialog.dismiss()
                    }
                    mDialogCancel.setOnClickListener {
                        mCustomDialog.dismiss()
                    }
                    mCustomDialog.show()
                }
            }

            else -> {
                setObstacleActionType(ObstacleAvoidanceType.CLOSE)
            }
        }
    }

    private fun refreshObstacleView(obstacleType: ObstacleAvoidanceType) {
        when (obstacleType) {
            ObstacleAvoidanceType.BRAKE -> {
                mObstacleBrake?.setBackgroundColor(Color.WHITE)
                mObstacleBrake?.textColor = resources.getColor(R.color.black)
                mObstacleBypass?.background = null
                mObstacleBypass?.textColor = resources.getColor(R.color.white)
                mObstacleClose?.background = null
                mObstacleClose?.textColor = resources.getColor(R.color.white)
                mObstacleNote?.text =
                    "刹停模式：飞行器将在遇到障碍物时自动刹停（需打开对应方向的刹停开关）"
            }

            ObstacleAvoidanceType.BYPASS -> {
                mObstacleBypass?.setBackgroundColor(Color.WHITE)
                mObstacleBypass?.textColor = resources.getColor(R.color.black)
                mObstacleBrake?.background = null
                mObstacleBrake?.textColor = resources.getColor(R.color.white)
                mObstacleClose?.background = null
                mObstacleClose?.textColor = resources.getColor(R.color.white)
                mObstacleNote?.text = "绕行模式：处于N档手动飞行模式下，飞行器将自动绕开障碍物或悬停"
            }

            ObstacleAvoidanceType.CLOSE -> {
                mObstacleClose?.setBackgroundColor(Color.WHITE)
                mObstacleClose?.textColor = resources.getColor(R.color.black)
                mObstacleBypass?.background = null
                mObstacleBypass?.textColor = resources.getColor(R.color.white)
                mObstacleBrake?.background = null
                mObstacleBrake?.textColor = resources.getColor(R.color.white)
                mObstacleNote?.text =
                    "关闭模式：飞行器不会自动绕开障碍物或刹停，但仍会显示障碍物信息，请谨慎飞行"
            }
        }
    }

    private fun setObstacleActionType(type: ObstacleAvoidanceType) {
        Log.i(Companion.TAG, "setObstacleAvoidanceType $type")
        PerceptionManager.getInstance().setObstacleAvoidanceType(type,
            object : CompletionCallback {
                override fun onSuccess() {
                    Log.i(
                        Companion.TAG,
                        "setObstacleAvoidanceType $type success"
                    )
                }

                override fun onFailure(error: IDJIError) {
                    Log.i(Companion.TAG, "setObstacleAvoidanceType $type error:$error")
                }
            })
    }

    private fun changeView() {
        when (mModeSelect) {
            0 -> {
                mModeHorizontal?.setBackgroundColor(Color.WHITE)
                mModeHorizontal?.textColor = resources.getColor(R.color.black)
                mModeUpward?.background = null
                mModeUpward?.textColor = resources.getColor(R.color.white)
                mModeDownward?.background = null
                mModeDownward?.textColor = resources.getColor(R.color.white)
                mLyHorizontal?.visibility = View.VISIBLE
                mLyUpward?.visibility = View.GONE
                mLyDownward?.visibility = View.GONE
            }

            1 -> {
                mModeUpward?.setBackgroundColor(Color.WHITE)
                mModeUpward?.textColor = resources.getColor(R.color.black)
                mModeHorizontal?.background = null
                mModeHorizontal?.textColor = resources.getColor(R.color.white)
                mModeDownward?.background = null
                mModeDownward?.textColor = resources.getColor(R.color.white)
                mLyUpward?.visibility = View.VISIBLE
                mLyHorizontal?.visibility = View.GONE
                mLyDownward?.visibility = View.GONE
            }

            2 -> {
                mModeDownward?.setBackgroundColor(Color.WHITE)
                mModeDownward?.textColor = resources.getColor(R.color.black)
                mModeHorizontal?.background = null
                mModeHorizontal?.textColor = resources.getColor(R.color.white)
                mModeUpward?.background = null
                mModeUpward?.textColor = resources.getColor(R.color.white)
                mLyDownward?.visibility = View.VISIBLE
                mLyHorizontal?.visibility = View.GONE
                mLyUpward?.visibility = View.GONE
            }
        }
        refreshNote()
    }

    private fun distance2Progress(distance: Double, offset: Int) =
        ((distance * 10).toInt() - offset)

    private fun progress2Distance(progress: Int, offset: Int) = ((progress + offset) * 0.1)

    companion object {
        private const val TAG = "Patrol@VisionSettingsFragment"
    }

    fun disableBiZhang() {
        Log.i(Companion.TAG, "代码强行关闭避障")
        setObstacleActionType(ObstacleAvoidanceType.CLOSE)
    }
}