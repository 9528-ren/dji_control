package com.airia.drone.ui.fragment.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.AdapterView
import android.widget.EditText
import android.widget.RadioGroup
import android.widget.Spinner
import android.widget.TextView
import android.widget.TextView.OnEditorActionListener
import com.airia.drone.R
import com.airia.drone.ui.adapter.SettingsSpinnerAdapter
import com.airia.drone.ui.fragment.BaseFragment
import com.fczw.aipatrol.data.LiveStreamData
import com.fczw.aipatrol.util.ToastUtils
import com.tencent.mars.xlog.Log

/**
 * @author wangyan
 */
class RtmpLiveSettingsFragment : BaseFragment() {
    private val liveVideoResolutions = arrayOf(
        LiveVideoResolution.VIDEO_RESOLUTION_1920_1080,
        LiveVideoResolution.VIDEO_RESOLUTION_1280_960,
        LiveVideoResolution.VIDEO_RESOLUTION_1280_720,
        LiveVideoResolution.VIDEO_RESOLUTION_960_720,
        LiveVideoResolution.VIDEO_RESOLUTION_960_540,
        LiveVideoResolution.VIDEO_RESOLUTION_720_540,
        LiveVideoResolution.VIDEO_RESOLUTION_480_360
    )
    private var mUrlH264 = "a654c7c123660d65.natapp.cc:42006"
    private var mUrlH265 = "a061962ab2996639.natapp.cc:41006"
    private var mBiteRateH265 = "2000"
    private var mBiteRateH264 = "8000"
    private var mRtmpLiveSettingView: View? = null
    private var mEtRtmpLink: EditText? = null
    private var mEtBiteRate: EditText? = null
    private var mEtPublishLink: EditText? = null
    private var mVideoResolutionSpinner: Spinner? = null
    private var mVideoResolutionAdapter: SettingsSpinnerAdapter? = null
    private var mMimeTypeRg: RadioGroup? = null
    private var mLiveStreamData: LiveStreamData? = null
    private var mLiveVideoResolutionId = 0
    private var mPublishLink = "172.10.40.69:9001"
    private var mMimeType = "video/avc"
    private var mSaveBtn: TextView? = null
    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        mRtmpLiveSettingView =
            inflater.inflate(R.layout.fragment_settings_live_rtmp, container, false)
        initLiveSettings()
        return mRtmpLiveSettingView
    }

    private fun initLiveSettings() {
        mEtRtmpLink = mRtmpLiveSettingView?.findViewById(R.id.et_rtmp_link)
        mEtBiteRate = mRtmpLiveSettingView?.findViewById(R.id.et_bite_rate)
        mVideoResolutionSpinner = mRtmpLiveSettingView?.findViewById(R.id.spinner_video_resolution)
        mVideoResolutionAdapter =
            SettingsSpinnerAdapter(
                requireContext(),
                R.layout.settings_spinner_checked_text,
                resources
                    .getStringArray(R.array.string_array_default_live_video_resolution),
                mVideoResolutionSpinner
            )
        mVideoResolutionAdapter?.setDropDownViewResource(R.layout.settings_spinner_item_layout)
        mVideoResolutionSpinner?.adapter = mVideoResolutionAdapter
        mMimeTypeRg = mRtmpLiveSettingView?.findViewById<RadioGroup>(R.id.rg_mimetype)
        mEtPublishLink = mRtmpLiveSettingView?.findViewById(R.id.et_publish_url)
        mSaveBtn = mRtmpLiveSettingView?.findViewById(R.id.save_rtmp)
        iniData()
        mEtRtmpLink?.setOnEditorActionListener(OnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                Log.i(Companion.TAG, "rtmp_url :" + mEtRtmpLink?.text)
                if (mMimeTypeRg?.checkedRadioButtonId == R.id.rb_h264) {
                    mUrlH264 = mEtRtmpLink?.text.toString().trim { it <= ' ' }
                } else {
                    mUrlH265 = mEtRtmpLink?.text.toString().trim { it <= ' ' }
                }
                return@OnEditorActionListener true
            }
            false
        })
        mEtBiteRate?.setOnEditorActionListener(OnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                Log.i(Companion.TAG, "BiteRate :" + mEtBiteRate?.text)
                if (mMimeTypeRg?.checkedRadioButtonId == R.id.rb_h264) {
                    mBiteRateH264 = mEtBiteRate?.text.toString().trim { it <= ' ' }
                } else {
                    mBiteRateH265 = mEtBiteRate?.text.toString().trim { it <= ' ' }
                }
                return@OnEditorActionListener true
            }
            false
        })
        mMimeTypeRg?.setOnCheckedChangeListener(RadioGroup.OnCheckedChangeListener { _, checkedId ->
            mMimeType = if (checkedId == R.id.rb_h264) {
                mEtRtmpLink?.setText(mUrlH264)
                mEtBiteRate?.setText(mBiteRateH264)
                "video/avc"
            } else {
                mEtRtmpLink?.setText(mUrlH265)
                mEtBiteRate?.setText(mBiteRateH265)
                "video/hevc"
            }
        })
        mVideoResolutionSpinner?.onItemSelectedListener =
            object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(
                    parent: AdapterView<*>?, view: View,
                    position: Int, id: Long
                ) {
                    mLiveVideoResolutionId = position
                }

                override fun onNothingSelected(parent: AdapterView<*>?) {}
            }
        mEtPublishLink?.setOnEditorActionListener(OnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                Log.i(Companion.TAG, "PublishLink :" + mEtPublishLink?.text)
                mPublishLink = mEtPublishLink?.text.toString().trim { it <= ' ' }
                return@OnEditorActionListener true
            }
            false
        })

        mSaveBtn?.setOnClickListener {
            restoreData()
            ToastUtils.setResultToToast("保存成功")
        }
    }

    override fun onResume() {
        super.onResume()
        iniData()
    }

    private fun iniData() {
        mLiveStreamData = LiveStreamData.readStreamFileData()
        if (mLiveStreamData == null) {
            mLiveStreamData = LiveStreamData.getDefault()
        }
        if (mLiveStreamData != null) {
            if (mLiveStreamData!!.h264RtmpLink != null) {
                mUrlH264 = mLiveStreamData!!.h264RtmpLink
            }
            if (mLiveStreamData!!.h265RtmpLink != null) {
                mUrlH265 = mLiveStreamData!!.h265RtmpLink
            }
            if (mLiveStreamData!!.h264BiteRate != null) {
                mBiteRateH264 = mLiveStreamData!!.h264BiteRate
            }
            if (mLiveStreamData!!.h265BiteRate != null) {
                mBiteRateH265 = mLiveStreamData!!.h265BiteRate
            }
            if (mLiveStreamData!!.mimeType != null) {
                mMimeType = mLiveStreamData!!.mimeType
            }

            if (mLiveStreamData!!.publishLink != null) {
                mPublishLink = mLiveStreamData!!.publishLink
            }
            mLiveVideoResolutionId = mLiveStreamData!!.liveVideoChosenId
        }
        refreshView();
    }

    private fun refreshView() {
        if (mMimeType == "video/avc") {
            mMimeTypeRg?.check(R.id.rb_h264)
            mEtRtmpLink?.setText(mUrlH264)
            mEtBiteRate?.setText(mBiteRateH264)
        } else if (mMimeType == "video/hevc") {
            mMimeTypeRg?.check(R.id.rb_h265)
            mEtRtmpLink?.setText(mUrlH265)
            mEtBiteRate?.setText(mBiteRateH265)
        }
        mVideoResolutionSpinner?.setSelection(mLiveVideoResolutionId)
        mEtPublishLink?.setText(mPublishLink)
    }

    private fun restoreData() {
        if (mLiveStreamData == null) {
            mLiveStreamData = LiveStreamData.getDefault()
        }
        if (mEtPublishLink!!.text != null) {
            mPublishLink = mEtPublishLink!!.text.toString().trim { it <= ' ' }
        }
        if (mEtBiteRate!!.text != null) {
            if (mMimeTypeRg!!.checkedRadioButtonId == R.id.rb_h264) {
                mBiteRateH264 = mEtBiteRate!!.text.toString().trim { it <= ' ' }
            } else {
                mBiteRateH265 = mEtBiteRate!!.text.toString().trim { it <= ' ' }
            }
        }
        if (mEtRtmpLink!!.text != null) {
            if (mMimeTypeRg!!.checkedRadioButtonId == R.id.rb_h264) {
                mUrlH264 = mEtRtmpLink!!.text.toString().trim { it <= ' ' }
            } else {
                mUrlH265 = mEtRtmpLink!!.text.toString().trim { it <= ' ' }
            }
        }
        mLiveStreamData!!.h264RtmpLink = mUrlH264
        mLiveStreamData!!.h265RtmpLink = mUrlH265
        mLiveStreamData!!.h264BiteRate = mBiteRateH264
        mLiveStreamData!!.h265BiteRate = mBiteRateH265
        mLiveStreamData!!.liveVideoChosenId = mLiveVideoResolutionId
        mLiveStreamData!!.videoWidth = liveVideoResolutions[mLiveVideoResolutionId].width
        mLiveStreamData!!.videoHeight = liveVideoResolutions[mLiveVideoResolutionId].height
        mLiveStreamData!!.mimeType = mMimeType
        mLiveStreamData!!.publishLink = mPublishLink
        Log.i(
            RtmpLiveSettingsFragment.TAG,
            "restoreData mLiveStreamData :" + mLiveStreamData.toString()
        )
        if (!LiveStreamData.writeStreamFile(mLiveStreamData)) {
            ToastUtils.setResultToToast("保存失败")
        } else {
            ToastUtils.setResultToToast("保存成功")
        }
    }

    class LiveVideoResolution(var width: Int, var height: Int) {

        companion object {
            var VIDEO_RESOLUTION_1920_1080 = LiveVideoResolution(1920, 1080)
            var VIDEO_RESOLUTION_1280_960 = LiveVideoResolution(1280, 960)
            var VIDEO_RESOLUTION_1280_720 = LiveVideoResolution(1280, 720)
            var VIDEO_RESOLUTION_960_720 = LiveVideoResolution(960, 720)
            var VIDEO_RESOLUTION_960_540 = LiveVideoResolution(960, 540)
            var VIDEO_RESOLUTION_720_540 = LiveVideoResolution(720, 540)
            var VIDEO_RESOLUTION_480_360 = LiveVideoResolution(480, 360)
        }
    }

    companion object {
        private const val TAG = "Patrol@RtmpLiveSettingsFragment"
    }
}