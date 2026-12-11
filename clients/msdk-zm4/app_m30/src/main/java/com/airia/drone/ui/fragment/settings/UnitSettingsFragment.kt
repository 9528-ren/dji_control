package com.airia.drone.ui.fragment.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Spinner
import com.airia.drone.R
import com.airia.drone.ui.adapter.SettingsSpinnerAdapter
import com.airia.drone.ui.fragment.BaseFragment

/**
 * // * @author wangyan
 * //
 */
class UnitSettingsFragment : BaseFragment() {
    private var mUnitSettingView: View? = null
    private var mUnitSpinner: Spinner? = null
    private var mAreaUnitSpinner: Spinner? = null
    private var mTempUnitSpinner: Spinner? = null
    private var mGpsFormatSpinner: Spinner? = null
    private var mUnitAdapter: SettingsSpinnerAdapter? = null
    private var mAreaUnitAdapter: SettingsSpinnerAdapter? = null
    private var mTempUnitAdapter: SettingsSpinnerAdapter? = null
    private var mGpsFormatAdapter: SettingsSpinnerAdapter? = null
    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        mUnitSettingView = inflater.inflate(R.layout.fragment_settings_units, container, false)
        initUnit()
        initAreaUnit()
        initTempUnit()
        initGpsFormat()
        return mUnitSettingView
    }

    private fun initUnit() {
        mUnitSpinner = mUnitSettingView?.findViewById(R.id.spinner_unit)
        mUnitAdapter = SettingsSpinnerAdapter(
            requireContext(), R.layout.settings_spinner_checked_text, resources
                .getStringArray(R.array.settings_list_unit), mUnitSpinner
        )
        mUnitAdapter?.setDropDownViewResource(R.layout.settings_spinner_item_layout)
        mUnitSpinner?.adapter = mUnitAdapter
    }

    private fun initAreaUnit() {
        mAreaUnitSpinner = mUnitSettingView?.findViewById(R.id.spinner_area_unit)
        mAreaUnitAdapter = SettingsSpinnerAdapter(
            requireContext(), R.layout.settings_spinner_checked_text, resources
                .getStringArray(R.array.settings_list_area_unit), mAreaUnitSpinner
        )
        mAreaUnitAdapter?.setDropDownViewResource(R.layout.settings_spinner_item_layout)
        mAreaUnitSpinner?.adapter = mAreaUnitAdapter
    }

    private fun initTempUnit() {
        mTempUnitSpinner = mUnitSettingView?.findViewById(R.id.spinner_temp_unit)
        mTempUnitAdapter = SettingsSpinnerAdapter(
            requireContext(), R.layout.settings_spinner_checked_text, resources
                .getStringArray(R.array.settings_list_temp_unit), mTempUnitSpinner
        )
        mTempUnitAdapter?.setDropDownViewResource(R.layout.settings_spinner_item_layout)
        mTempUnitSpinner?.adapter = mTempUnitAdapter
    }

    private fun initGpsFormat() {
        mGpsFormatSpinner = mUnitSettingView?.findViewById(R.id.spinner_gps_format)
        mGpsFormatAdapter = SettingsSpinnerAdapter(
            requireContext(), R.layout.settings_spinner_checked_text, resources
                .getStringArray(R.array.settings_list_gps_format), mGpsFormatSpinner
        )
        mGpsFormatAdapter?.setDropDownViewResource(R.layout.settings_spinner_item_layout)
        mGpsFormatSpinner?.adapter = mGpsFormatAdapter
    }

    companion object {
        private const val TAG = "Patrol@UnitSettingsFragment"
    }
}