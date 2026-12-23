package com.airia.drone.ui.fragment.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import com.airia.drone.R
import com.airia.drone.ui.fragment.BaseFragment

/**
 * @author wangyan
 */
class VisionNoteFragment : BaseFragment() {
    private var mVisionSettingNoteView: View? = null
    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        mVisionSettingNoteView =
            inflater.inflate(R.layout.fragment_settings_vision_note, container, false)
        return mVisionSettingNoteView
    }
}