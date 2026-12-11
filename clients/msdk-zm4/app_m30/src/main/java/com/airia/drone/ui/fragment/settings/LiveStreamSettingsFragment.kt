package com.airia.drone.ui.fragment.settings

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Switch
import android.widget.TextView
import com.airia.drone.R
import com.airia.drone.ui.fragment.BaseFragment
import com.fczw.aipatrol.data.LiveStreamData
import com.fczw.aipatrol.util.SharedPreferencesUtil

/**
 * @author wangyan
 */
class LiveStreamSettingsFragment : BaseFragment() {
    var mRtmpLiveSettingsFragment: BaseFragment? = null
    var mGBLiveSettingsFragment: BaseFragment? = null
    private var mLiveStreamSettingView: View? = null
    private var mGb28181Switch: Switch? = null
    private var mRtmpSwitch: Switch? = null
    private var mTvGb28181: TextView? = null
    private var mTvRtmp: TextView? = null
    private var mLiveStreamData: LiveStreamData? = null
    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        mLiveStreamSettingView =
            inflater.inflate(R.layout.fragment_settings_live_stream, container, false)
        mLiveStreamData = SharedPreferencesUtil.getObject(
            requireContext(),
            "live_settings",
            LiveStreamData::class.java
        )
        initGB28181()
        initRtmp()
        return mLiveStreamSettingView
    }

    private fun initGB28181() {
        mGBLiveSettingsFragment = GBLiveSettingsFragment()
        mGb28181Switch = mLiveStreamSettingView?.findViewById(R.id.switch_gb28181_live)
        mTvGb28181 = mLiveStreamSettingView?.findViewById(R.id.gb28181_live_set)
        mTvGb28181?.setOnClickListener {
            if (checkMainParent()&&mainParent.mIsSettingsPanelOpen) {
                mainParent.mSettingsName.text = "GB28181配置信息"
                mainParent.mBtnBack.visibility = View.VISIBLE
                mainParent.showSettingFragment(mGBLiveSettingsFragment);
            }
        }
    }

    @SuppressLint("SetTextI18n")
    private fun initRtmp() {
        mRtmpLiveSettingsFragment = RtmpLiveSettingsFragment()
        mRtmpSwitch = mLiveStreamSettingView?.findViewById(R.id.switch_rtmp_live)
        mRtmpSwitch?.setOnCheckedChangeListener { _, isChecked ->
            if (mLiveStreamData != null) {
                mLiveStreamData!!.isEnableRtmp = isChecked
                if(checkMainParent()) SharedPreferencesUtil.setObject(mainParent, "live_settings", mLiveStreamData)
            }
        }
        mTvRtmp = mLiveStreamSettingView?.findViewById(R.id.rtmp_live_set)
        mTvRtmp?.setOnClickListener {
            if (checkMainParent()&&mainParent.mIsSettingsPanelOpen) {
                mainParent.mSettingsName.text = "RTMP直播"
                mainParent.mBtnBack.visibility = View.VISIBLE
                mainParent.showSettingFragment(mRtmpLiveSettingsFragment)
            }
        }
        if (mLiveStreamData != null) {
            when (mLiveStreamData?.mimeType) {
                "video/avc" -> {
                    mTvRtmp?.text = "rtmp://" + mLiveStreamData?.h264RtmpLink
                }
                "video/hevc" -> {
                    mTvRtmp?.text = "rtmp://" + mLiveStreamData?.h265RtmpLink
                }
                else -> {
                    mTvRtmp?.text = "rtmp://"
                }
            }
            mRtmpSwitch?.isChecked = mLiveStreamData?.isEnableRtmp ?: false
        } else {
            mTvRtmp?.text = "rtmp://"
            mRtmpSwitch?.isChecked = false
            mLiveStreamData = LiveStreamData()
        }
    }

}
