package com.airia.drone.ui.fragment.settings

import android.widget.EditText
import android.view.LayoutInflater
import android.view.ViewGroup
import android.os.Bundle
import android.view.View
import com.airia.drone.R
import com.airia.drone.ui.fragment.BaseFragment

/**
 * @author wangyan
 */
class GBLiveSettingsFragment : BaseFragment() {
    private var mGBLiveSettingsView: View? = null
    private val mEtSIPIpAddress: EditText? = null
    private val mEtSIPPort: EditText? = null
    private val mEtSIPId: EditText? = null
    private val mEtSIPUserAuthId: EditText? = null
    private val mEtSIPUserAuth: EditText? = null
    private val mEtSIPLocalPort: EditText? = null
    private val mEtChannel1Id: EditText? = null
    private val mEtChannel2Id: EditText? = null
    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        mGBLiveSettingsView = inflater.inflate(R.layout.fragment_settings_live_gb, container, false)
        initLiveSettings()
        return mGBLiveSettingsView
    }

    private fun initLiveSettings() {}

    companion object {
        private const val TAG = "Patrol@GBLiveSettingsFragment"
    }
}