package com.airia.drone.ui.fragment.settings

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.Spinner
import android.widget.TextView
import com.airia.drone.R
import com.airia.drone.core.AiriaRcButtonActionData
import com.airia.drone.ui.adapter.SettingsSpinnerAdapter
import com.airia.drone.ui.dialog.CustomDialog
import com.airia.drone.ui.dialog.RcButtonActionSelectDialog
import com.airia.drone.ui.fragment.BaseFragment
import com.fczw.aipatrol.util.ToastUtils
import com.tencent.mars.xlog.Log
import dji.sdk.keyvalue.key.RemoteControllerKey
import dji.sdk.keyvalue.value.remotecontroller.RcButtonAction
import dji.sdk.keyvalue.value.remotecontroller.RcCustomizableButton
import dji.sdk.keyvalue.value.remotecontroller.RcMultiButtonActionConfigMsg
import dji.v5.et.create
import dji.v5.et.get
import dji.v5.et.set

class CustomButtonSettingsFragment : BaseFragment(), View.OnClickListener {

    private var mCustomButtonSettingsView: View? = null
    private var mSelectUserSpinner: Spinner? = null
    private var mSelectUserAdapter: SettingsSpinnerAdapter? = null
    private var mIsUserClicked = false
    private var mRcResetButtonConfig: TextView? = null
    private var mTvSelectC1: TextView? = null
    private var mTvSelectC2: TextView? = null
    private var mTvSelectC3: TextView? = null
    private var mTvSelectUp: TextView? = null
    private var mTvSelectDown: TextView? = null
    private var mTvSelectLeft: TextView? = null
    private var mTvSelectRight: TextView? = null
    private lateinit var mAllSelectList: MutableList<AiriaRcButtonActionData.ActionData>
    private lateinit var mActionDialog: RcButtonActionSelectDialog
    private lateinit var mProfileGroups: MutableList<String>
    private lateinit var mCustomDialog: CustomDialog
    private lateinit var mDialogTitle: TextView
    private lateinit var mDialogMessage: TextView
    private lateinit var mDialogOk: TextView
    private lateinit var mDialogCancel: TextView

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        mCustomButtonSettingsView =
            inflater.inflate(R.layout.fragment_custom_button_settings, container, false)
        initSelectUser()
        initSelectButtons()
        refreshButtonsSettings()
        initRcResetButtonConfig()
        initCustomDialog()
        return mCustomButtonSettingsView
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun initSelectUser() {
        mProfileGroups = resources.getStringArray(R.array.settings_list_rc_user).toMutableList()
        mSelectUserSpinner = mCustomButtonSettingsView?.findViewById(R.id.spinner_user)
        RemoteControllerKey.KeyRcButtonProfileGroups.create().get({
            Log.e(Companion.TAG, "KeyRcButtonProfileGroups get success:$it")
            it?.let {
                mProfileGroups = it
            }
        }) {
            Log.e(Companion.TAG, "KeyRcButtonProfileGroups get error:$it")
        }

        mSelectUserAdapter = SettingsSpinnerAdapter(
            requireContext(),
            R.layout.settings_spinner_checked_text,
            mProfileGroups.toTypedArray(),
            mSelectUserSpinner
        )
        mSelectUserAdapter?.setDropDownViewResource(R.layout.settings_spinner_item_layout)
        mSelectUserSpinner?.adapter = mSelectUserAdapter
        mSelectUserSpinner?.setOnTouchListener { _, _ ->
            mIsUserClicked = true
            false
        }
        RemoteControllerKey.KeyRcSelectButtonProfileGroup.create().get({
            mProfileGroups.forEachIndexed { index, profile ->
                if (profile == it) {
                    mSelectUserSpinner?.setSelection(index)
                }
            }
        }) {
            Log.e(Companion.TAG, "KeyRcSelectButtonProfileGroup get error:$it")
        }
        mSelectUserSpinner?.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                adapterView: AdapterView<*>?, view: View?,
                position: Int, l: Long
            ) {
                if (!mIsUserClicked) {
                    return
                }
                mIsUserClicked = false
                RemoteControllerKey.KeyRcSelectButtonProfileGroup.create()
                    .set(mProfileGroups[position]) {
                        Log.i(
                            Companion.TAG,
                            "KeyRcSelectButtonProfileGroup set ${mProfileGroups[position]} error : $it"
                        )
                        post { mSelectUserSpinner?.setSelection(if (position == 0) 1 else 0) }
                    }
            }

            override fun onNothingSelected(adapterView: AdapterView<*>?) {}
        }
    }

    private fun initSelectButtons() {
        mTvSelectC1 = mCustomButtonSettingsView?.findViewById(R.id.select_c1)
        mTvSelectC1?.setOnClickListener(this)
        mTvSelectC2 = mCustomButtonSettingsView?.findViewById(R.id.select_c2)
        mTvSelectC2?.setOnClickListener(this)
        mTvSelectC3 = mCustomButtonSettingsView?.findViewById(R.id.select_c3)
        mTvSelectC3?.setOnClickListener(this)
        mTvSelectUp = mCustomButtonSettingsView?.findViewById(R.id.select_up)
        mTvSelectUp?.setOnClickListener(this)
        mTvSelectDown = mCustomButtonSettingsView?.findViewById(R.id.select_down)
        mTvSelectDown?.setOnClickListener(this)
        mTvSelectLeft = mCustomButtonSettingsView?.findViewById(R.id.select_left)
        mTvSelectLeft?.setOnClickListener(this)
        mTvSelectRight = mCustomButtonSettingsView?.findViewById(R.id.select_right)
        mTvSelectRight?.setOnClickListener(this)
        mAllSelectList = AiriaRcButtonActionData.getInstance().allActionDataList
        refreshButtonsSettings()
    }

    private lateinit var rcMultiButtonActionConfigMsg: RcMultiButtonActionConfigMsg

    private fun refreshButtonsSettings() {
        RemoteControllerKey.KeyRcButtonConfig.create().get({ it ->
            it?.let { it ->
                rcMultiButtonActionConfigMsg = it
                for (i in 0 until it.getValues().size) {
                    if (it.getValues()[i].getButtonID()
                            .equals(RcCustomizableButton.CUSTOM_BUTTON_C1)
                    ) {
                        Log.i(
                            Companion.TAG,
                            "KeyRcButtonConfig CUSTOM_BUTTON_C1 get:${it.getValues()[i].getButtonAction()} "
                        )
                        mAllSelectList.forEach { data ->
                            if (data.rcButtonAction.equals(it.getValues()[i].getButtonAction())) {
                                post {
                                    mTvSelectC1?.text = data.actionDescribe
                                }
                            }
                        }
                    }
                    if (it.getValues()[i].getButtonID()
                            .equals(RcCustomizableButton.CUSTOM_BUTTON_C2)
                    ) {
                        Log.i(
                            Companion.TAG,
                            "KeyRcButtonConfig CUSTOM_BUTTON_C2 get:${it.getValues()[i].getButtonAction()} "
                        )
                        mAllSelectList.forEach { data ->
                            if (data.rcButtonAction.equals(it.getValues()[i].getButtonAction())) {
                                post {
                                    mTvSelectC2?.text = data.actionDescribe
                                }
                            }
                        }
                    }
                    if (it.getValues()[i].getButtonID()
                            .equals(RcCustomizableButton.CUSTOM_BUTTON_C3)
                    ) {
                        Log.i(
                            Companion.TAG,
                            "KeyRcButtonConfig CUSTOM_BUTTON_C3 get:${it.getValues()[i].getButtonAction()} "
                        )
                        mAllSelectList.forEach { data ->
                            if (data.rcButtonAction.equals(it.getValues()[i].getButtonAction())) {
                                post {
                                    mTvSelectC3?.text = data.actionDescribe
                                }
                            }
                        }
                    }
                    if (it.getValues()[i].getButtonID()
                            .equals(RcCustomizableButton.CUSTOM_BUTTON_FIVE_D_UP)
                    ) {
                        Log.i(
                            Companion.TAG,
                            "KeyRcButtonConfig CUSTOM_BUTTON_FIVE_D_UP get:${it.getValues()[i].getButtonAction()} "
                        )
                        mAllSelectList.forEach { data ->
                            if (data.rcButtonAction.equals(it.getValues()[i].getButtonAction())) {
                                post {
                                    mTvSelectUp?.text = data.actionDescribe
                                }
                            }
                        }
                    }
                    if (it.getValues()[i].getButtonID()
                            .equals(RcCustomizableButton.CUSTOM_BUTTON_FIVE_D_DOWN)
                    ) {
                        Log.i(
                            Companion.TAG,
                            "KeyRcButtonConfig CUSTOM_BUTTON_FIVE_D_DOWN get:${it.getValues()[i].getButtonAction()} "
                        )
                        mAllSelectList.forEach { data ->
                            if (data.rcButtonAction.equals(it.getValues()[i].getButtonAction())) {
                                post {
                                    mTvSelectDown?.text = data.actionDescribe
                                }
                            }
                        }
                    }
                    if (it.getValues()[i].getButtonID()
                            .equals(RcCustomizableButton.CUSTOM_BUTTON_FIVE_D_LEFT)
                    ) {
                        Log.i(
                            Companion.TAG,
                            "KeyRcButtonConfig CUSTOM_BUTTON_FIVE_D_LEFT get:${it.getValues()[i].getButtonAction()} "
                        )
                        mAllSelectList.forEach { data ->
                            if (data.rcButtonAction.equals(it.getValues()[i].getButtonAction())) {
                                post {
                                    mTvSelectLeft?.text = data.actionDescribe
                                }
                            }
                        }
                    }
                    if (it.getValues()[i].getButtonID()
                            .equals(RcCustomizableButton.CUSTOM_BUTTON_FIVE_D_RIGHT)
                    ) {
                        Log.i(
                            Companion.TAG,
                            "KeyRcButtonConfig CUSTOM_BUTTON_FIVE_D_RIGHT get:${it.getValues()[i].getButtonAction()} "
                        )
                        mAllSelectList.forEach { data ->
                            if (data.rcButtonAction.equals(it.getValues()[i].getButtonAction())) {
                                post {
                                    mTvSelectRight?.text = data.actionDescribe
                                }
                            }
                        }
                    }
                }
            }
        }) {
            Log.e(Companion.TAG, "KeyRcButtonConfig get error:$it")
        }
    }

    private fun initRcResetButtonConfig() {
        mRcResetButtonConfig = mCustomButtonSettingsView?.findViewById(R.id.rcResetButtonConfig)
        mRcResetButtonConfig?.setOnClickListener {
            if (mCustomDialog.isShowing) {
                mCustomDialog.dismiss()
            }
            mDialogTitle.visibility = View.VISIBLE
            mDialogTitle.text = "提示"
            mDialogMessage.text = "确定重置遥控器自定义按键？"
            mDialogOk.setOnClickListener {
                resetRcMultiButtonActionConfigMsg()
                mCustomDialog.dismiss()
            }
            mDialogCancel.setOnClickListener {
                mCustomDialog.dismiss()
            }
            mCustomDialog.show()
        }
    }

    private fun initCustomDialog() {
        mCustomDialog = CustomDialog(
            requireContext(),
            R.layout.dialog_settings_toast,
            R.style.myDialogTheme
        )
        mDialogTitle = mCustomDialog.findViewById(R.id.title)
        mDialogMessage = mCustomDialog.findViewById(R.id.message)
        mDialogOk = mCustomDialog.findViewById(R.id.tv_positive)
        mDialogCancel = mCustomDialog.findViewById(R.id.tv_negative)
    }

    override fun onClick(view: View) {
        when (view.id) {
            R.id.select_c1 ->
                mAllSelectList.forEach { data ->
                    if (data.actionDescribe.equals(mTvSelectC1?.text.toString())) {
                        post {
                            mActionDialog = RcButtonActionSelectDialog(context, data) {
                                mTvSelectC1?.text = it.actionDescribe
                                mActionDialog.dismiss()
                                setRcMultiButtonActionConfigMsg(
                                    RcCustomizableButton.CUSTOM_BUTTON_C1,
                                    it.rcButtonAction
                                )
                            }
                            mActionDialog.show()
                        }
                    }
                }
            R.id.select_c2 ->
                mAllSelectList.forEach { data ->
                    if (data.actionDescribe.equals(mTvSelectC2?.text.toString())) {
                        post {
                            if (mActionDialog.isShowing) {
                                mActionDialog.dismiss()
                            }
                            mActionDialog = RcButtonActionSelectDialog(context, data) {
                                mTvSelectC2?.text = it.actionDescribe
                                mActionDialog.dismiss()
                                setRcMultiButtonActionConfigMsg(
                                    RcCustomizableButton.CUSTOM_BUTTON_C2,
                                    it.rcButtonAction
                                )
                            }
                            mActionDialog.show()
                        }
                    }
                }
            R.id.select_c3 ->
                mAllSelectList.forEach { data ->
                    if (data.actionDescribe.equals(mTvSelectC3?.text.toString())) {
                        post {
                            if (mActionDialog.isShowing) {
                                mActionDialog.dismiss()
                            }
                            mActionDialog = RcButtonActionSelectDialog(context, data) {
                                mTvSelectC3?.text = it.actionDescribe
                                mActionDialog.dismiss()
                                setRcMultiButtonActionConfigMsg(
                                    RcCustomizableButton.CUSTOM_BUTTON_C3,
                                    it.rcButtonAction
                                )
                            }
                            mActionDialog.show()
                        }
                    }
                }
            R.id.select_up ->
                mAllSelectList.forEach { data ->
                    if (data.actionDescribe.equals(mTvSelectUp?.text.toString())) {
                        post {
                            if (mActionDialog.isShowing) {
                                mActionDialog.dismiss()
                            }
                            mActionDialog = RcButtonActionSelectDialog(context, data) {
                                mTvSelectUp?.text = it.actionDescribe
                                mActionDialog.dismiss()
                                setRcMultiButtonActionConfigMsg(
                                    RcCustomizableButton.CUSTOM_BUTTON_FIVE_D_UP,
                                    it.rcButtonAction
                                )
                            }
                            mActionDialog.show()
                        }
                    }
                }
            R.id.select_down ->
                mAllSelectList.forEach { data ->
                    if (data.actionDescribe.equals(mTvSelectDown?.text.toString())) {
                        post {
                            if (mActionDialog.isShowing) {
                                mActionDialog.dismiss()
                            }
                            mActionDialog = RcButtonActionSelectDialog(context, data) {
                                mTvSelectDown?.text = it.actionDescribe
                                mActionDialog.dismiss()
                                setRcMultiButtonActionConfigMsg(
                                    RcCustomizableButton.CUSTOM_BUTTON_FIVE_D_DOWN,
                                    it.rcButtonAction
                                )
                            }
                            mActionDialog.show()
                        }
                    }
                }
            R.id.select_left ->
                mAllSelectList.forEach { data ->
                    if (data.actionDescribe.equals(mTvSelectLeft?.text.toString())) {
                        post {
                            if (mActionDialog.isShowing) {
                                mActionDialog.dismiss()
                            }
                            mActionDialog = RcButtonActionSelectDialog(context, data) {
                                mTvSelectLeft?.text = it.actionDescribe
                                mActionDialog.dismiss()
                                setRcMultiButtonActionConfigMsg(
                                    RcCustomizableButton.CUSTOM_BUTTON_FIVE_D_LEFT,
                                    it.rcButtonAction
                                )
                            }
                            mActionDialog.show()
                        }
                    }
                }
            R.id.select_right ->
                mAllSelectList.forEach { data ->
                    if (data.actionDescribe.equals(mTvSelectRight?.text.toString())) {
                        post {
                            if (mActionDialog.isShowing) {
                                mActionDialog.dismiss()
                            }
                            mActionDialog = RcButtonActionSelectDialog(context, data) {
                                mTvSelectRight?.text = it.actionDescribe
                                mActionDialog.dismiss()
                                setRcMultiButtonActionConfigMsg(
                                    RcCustomizableButton.CUSTOM_BUTTON_FIVE_D_RIGHT,
                                    it.rcButtonAction
                                )
                            }
                            mActionDialog.show()
                        }
                    }
                }
        }
    }

    private fun setRcMultiButtonActionConfigMsg(
        customizableButton: RcCustomizableButton,
        rcButtonAction: RcButtonAction
    ) {
        Log.i(TAG, "setRcMultiButtonActionConfigMsg rcButtonAction: $rcButtonAction")
        rcMultiButtonActionConfigMsg.getValues().forEach {
            if (it.getButtonID().equals(customizableButton)) {
                it.setButtonAction(rcButtonAction)
            }
        }
        RemoteControllerKey.KeyRcButtonConfig.create().set(rcMultiButtonActionConfigMsg, {
            Log.i(Companion.TAG, "KeyRcButtonConfig set success")
            refreshButtonsSettings()
        }) {
            Log.i(Companion.TAG, "KeyRcButtonConfig set error:$it")
        }
    }

    private fun resetRcMultiButtonActionConfigMsg() {
        rcMultiButtonActionConfigMsg.getValues().forEach {
            if (it.getButtonID().equals(RcCustomizableButton.CUSTOM_BUTTON_C1)) {
                it.setButtonAction(RcButtonAction.GIMBALCENTER)
            }
            if (it.getButtonID().equals(RcCustomizableButton.CUSTOM_BUTTON_C2)) {
                it.setButtonAction(RcButtonAction.GIMBAL_YAW_RECENTER)
            }
            if (it.getButtonID().equals(RcCustomizableButton.CUSTOM_BUTTON_C3)) {
                it.setButtonAction(RcButtonAction.LOOK_AT)
            }
            if (it.getButtonID().equals(RcCustomizableButton.CUSTOM_BUTTON_FIVE_D_UP)) {
                it.setButtonAction(RcButtonAction.EVADD)
            }
            if (it.getButtonID().equals(RcCustomizableButton.CUSTOM_BUTTON_FIVE_D_DOWN)) {
                it.setButtonAction(RcButtonAction.EVMINUS)
            }
            if (it.getButtonID().equals(RcCustomizableButton.CUSTOM_BUTTON_FIVE_D_LEFT)) {
                it.setButtonAction(RcButtonAction.PINPOINT_PREVIOUS)
            }
            if (it.getButtonID().equals(RcCustomizableButton.CUSTOM_BUTTON_FIVE_D_RIGHT)) {
                it.setButtonAction(RcButtonAction.PINPOINT_NEXT)
            }
        }
        RemoteControllerKey.KeyRcButtonConfig.create().set(rcMultiButtonActionConfigMsg, {
            Log.i(Companion.TAG, "KeyRcButtonConfig set reset success")
            refreshButtonsSettings()
            ToastUtils.setResultToToast("重置遥控器自定义按键设置成功")
        }) {
            Log.i(Companion.TAG, "KeyRcButtonConfig set reset error:$it")
            ToastUtils.setResultToToast("重置遥控器自定义按键设置失败")
        }
    }

    companion object {
        private const val TAG = "Patrol@CustomButtonSettingsFragment"
    }
}