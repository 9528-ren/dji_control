package com.airia.drone.ui.fragment

import android.annotation.SuppressLint
import android.content.Context
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.os.Bundle
import android.os.Environment
import android.text.TextUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.EditText
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import com.airia.drone.R
import com.airia.drone.payload.util.Base64
import com.airia.drone.ui.adapter.SpinnerAdapter
import com.airia.drone.ui.fragment.settings.RtkSettingsFragment
import com.airia.drone.ui.listener.NetworkChangeReceiver
import com.fczw.aipatrol.util.AiriaThreadPoolManager
import com.fczw.aipatrol.util.FileUtil
import com.fczw.aipatrol.util.GsonUtil
import com.fczw.aipatrol.util.ToastUtils
import com.tencent.mars.xlog.Log
import dji.rtk.CoordinateSystem
import dji.sdk.keyvalue.value.rtkbasestation.RTKCustomNetworkSetting
import dji.v5.common.callback.CommonCallbacks
import dji.v5.common.error.IDJIError
import dji.v5.manager.aircraft.rtk.RTKCenter
import dji.v5.utils.common.DjiSharedPreferencesManager
import dji.v5.utils.common.JsonUtil
import rtk.MaicroRtkApi
import rtk.MaicroRtkPosition
import rtk.RtkDataCallback
import rtk.RtkEventCallback
import java.io.BufferedReader
import java.io.File
import java.io.IOException
import java.io.InputStreamReader
import java.util.concurrent.atomic.AtomicBoolean


/**
 * @author wangyan
 */
class RtkMaicroFragment : BaseFragment() {

    private val mCustomRTKManager = RTKCenter.getInstance().customRTKManager
    private val mCMCCRTKManager = RTKCenter.getInstance().cmccrtkManager
    private val mQXRTKManager = RTKCenter.getInstance().qxrtkManager

    var mCoordinateSystem = CoordinateSystem.CGCS2000
    private var mRtkMaicroView: View? = null
    private var mServiceTypeSpinner: Spinner? = null
    private var mCoordinateSpinner: Spinner? = null
    private var mServiceTypeAdapter: SpinnerAdapter? = null
    private var mCoordinateAdapter: SpinnerAdapter? = null
    private var mIsServiceTypeClicked = false
    private var mPositionSwitch: Switch? = null
    private var mMaintainAccuracySwitch: Switch? = null
    private var mTvServiceTypeMsg: TextView? = null
    private var mLyRTKStatus: ConstraintLayout? = null
//    private var mLyBaseStation: ConstraintLayout? = null
    private var mLyNetRTK: ConstraintLayout? = null
    private var mLyCustomNetRTK: ConstraintLayout? = null
    private var mTvStatus: TextView? = null
    private var mTvTitleRtk: TextView? = null
    private var mTvPositionAircraft: TextView? = null
    private var mTvPositionRtk: TextView? = null
    private var mTvLatitudeAircraft: TextView? = null
    private var mTvLatitudeRtk: TextView? = null
    private var mTvLongitudeAircraft: TextView? = null
    private var mTvLongitudeRtk: TextView? = null
    private var mTvAltitudeAircraft: TextView? = null
    private var mTvAltitudeRtk: TextView? = null
    private var mTvGpsAircraft: TextView? = null
    private var mTvGpsRtk: TextView? = null
    private var mTvBeidouAircraft: TextView? = null
    private var mTvBeidouRtk: TextView? = null
    private var mTvGlonassAircraft: TextView? = null
    private var mTvGlonassRtk: TextView? = null
    private var mTvGalileoAircraft: TextView? = null
    private var mTvGalileoRtk: TextView? = null
    private var mTvStandardDeviationAircraft: TextView? = null
    private var mTvStandardDeviationrtk: TextView? = null


    private var mTvCustomSet: TextView? = null
    private var mEtNtripHost: EditText? = null
    private var mEtPort: EditText? = null
    private var mEtUser: EditText? = null
    private var mEtPassword: EditText? = null
    private var mEtMountPoint: EditText? = null

    private var rtkSelectedItem = 0

    private var startLogcat:AtomicBoolean = AtomicBoolean(false)

    var networkChangeReceiver = NetworkChangeReceiver { isConnected ->
        Log.i(TAG, "网络状态： $isConnected")
        if (mTvStatus == null){
            return@NetworkChangeReceiver
        }
        if (!isConnected) {
            post{
                mTvStatus?.text = "网络未连接"
            }
        }else{
            if (mPositionSwitch?.isChecked == false){
                post{
                    mTvStatus?.text = "未连接"
                }
            }
        }
    }

    private val mRtkDataCallback = RtkDataCallback { data ->
        post {
            updateLocationInfo(data)
        }
    }

    private val mRtkEventCallback: RtkEventCallback = RtkEventCallback { data ->
        post {
            refreshBaseStationLinkStatus(data)
        }
    }
    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        mRtkMaicroView = inflater.inflate(R.layout.fragment_maicro_rtk, container, false)
        return mRtkMaicroView
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val intentFilter = IntentFilter()
        intentFilter.addAction(ConnectivityManager.CONNECTIVITY_ACTION)
        requireActivity().registerReceiver(networkChangeReceiver, intentFilter)

//        stopCustomNetworkService()
//        stopCMCCNetworkService()
//        stopQXNetworkService()
        startLogcat.set(true)
        // 捕捉盒子日志用
        /*AiriaThreadPoolManager.execute {
            collectingFromLogCat(startLogcat)
        }*/

        initSourceView()
        MaicroRtkApi.getInstance().registerRtkEventCallbackSticky(mRtkEventCallback, true)
        MaicroRtkApi.getInstance().registerRtkDataCallbackSticky(mRtkDataCallback, true)
        customNetworkSettings
    }

    private fun initSourceView() {
        mPositionSwitch = mRtkMaicroView?.findViewById(R.id.switch_position)
        mPositionSwitch!!.isChecked = true
        mPositionSwitch!!.setOnCheckedChangeListener { buttonView, isChecked ->
            if (isChecked) {
                setCustomNetworkSettings()
            } else {
                MaicroRtkApi.getInstance().close()
            }
        }

        //serviceType
        mServiceTypeSpinner = mRtkMaicroView?.findViewById(R.id.spinner_service_type)
        mServiceTypeAdapter = SpinnerAdapter(
            requireContext(), R.layout.spinner_checked_text, resources
                .getStringArray(R.array.maicro_list_rtk_service_type), mServiceTypeSpinner
        )
        mServiceTypeAdapter?.setDropDownViewResource(R.layout.spinner_item_layout)
        mServiceTypeSpinner?.adapter = mServiceTypeAdapter
        mTvServiceTypeMsg = mRtkMaicroView?.findViewById(R.id.service_type_msg)
        mServiceTypeSpinner?.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: AdapterView<*>?,
                view: View?,
                position: Int,
                id: Long
            ) {
                rtkSelectedItem = position
                if (position == 1){
                    mLyCustomNetRTK?.visibility = View.GONE
                }else{
                    mLyCustomNetRTK?.visibility = View.VISIBLE
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {
                TODO("Not yet implemented")
            }
        }


        //network rtk
        mCoordinateAdapter = SpinnerAdapter(
            requireContext(), R.layout.spinner_checked_text, resources
                .getStringArray(R.array.maicro_list_rtk_coordinates), mCoordinateSpinner
        )
        mCoordinateAdapter?.setDropDownViewResource(R.layout.spinner_item_layout)
        mCoordinateSpinner?.adapter = mCoordinateAdapter
        mCoordinateSpinner?.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                adapterView: AdapterView<*>?, view: View?,
                position: Int, l: Long
            ) {
                mCoordinateSystem = CoordinateSystem.WGS84
            }

            override fun onNothingSelected(adapterView: AdapterView<*>?) {}
        }
        mLyCustomNetRTK = mRtkMaicroView?.findViewById(R.id.ly_custom_network_rtk)
        mEtNtripHost = mRtkMaicroView?.findViewById(R.id.et_ntrip_host)
        mEtPort = mRtkMaicroView?.findViewById(R.id.et_port)
        mEtUser = mRtkMaicroView?.findViewById(R.id.et_user)
        mEtPassword = mRtkMaicroView?.findViewById(R.id.et_password)
        mEtMountPoint = mRtkMaicroView?.findViewById(R.id.et_mountpoint)
        mTvCustomSet = mRtkMaicroView?.findViewById(R.id.custom_set)
//        mTvCustomSet?.setOnClickListener { setCustomNetworkSettings() }
        //status
        mLyRTKStatus = mRtkMaicroView?.findViewById(R.id.ly_status)
        mTvStatus = mRtkMaicroView?.findViewById(R.id.tv_status)
        mTvTitleRtk = mRtkMaicroView?.findViewById(R.id.title_rtk)
        mTvPositionAircraft = mRtkMaicroView?.findViewById(R.id.aircraft_positioning)
        mTvPositionRtk = mRtkMaicroView?.findViewById(R.id.rtk_positioning)
        mTvLatitudeAircraft = mRtkMaicroView?.findViewById(R.id.aircraft_latitude)
        mTvLatitudeRtk = mRtkMaicroView?.findViewById(R.id.rtk_latitude)
        mTvLongitudeAircraft = mRtkMaicroView?.findViewById(R.id.aircraft_longitude)
        mTvLongitudeRtk = mRtkMaicroView?.findViewById(R.id.rtk_longitude)
        mTvAltitudeAircraft = mRtkMaicroView?.findViewById(R.id.aircraft_altitude)
        mTvAltitudeRtk = mRtkMaicroView?.findViewById(R.id.rtk_altitude)
        mTvGpsAircraft = mRtkMaicroView?.findViewById(R.id.aircraft_gps)
        mTvGpsRtk = mRtkMaicroView?.findViewById(R.id.rtk_gps)
        mTvBeidouAircraft = mRtkMaicroView?.findViewById(R.id.aircraft_beidou)
        mTvBeidouRtk = mRtkMaicroView?.findViewById(R.id.rtk_beidou)
        mTvGlonassAircraft = mRtkMaicroView?.findViewById(R.id.aircraft_glonass)
        mTvGlonassRtk = mRtkMaicroView?.findViewById(R.id.rtk_glonass)
        mTvGalileoAircraft = mRtkMaicroView?.findViewById(R.id.aircraft_galileo)
        mTvGalileoRtk = mRtkMaicroView?.findViewById(R.id.rtk_galileo)
        mTvStandardDeviationAircraft =
            mRtkMaicroView?.findViewById(R.id.aircraft_standard_deviation)
        mTvStandardDeviationrtk =
            mRtkMaicroView?.findViewById(R.id.rtk_standard_deviation)
    }


    @get:SuppressLint("SetTextI18n")
    private val customNetworkSettings: Unit
        get() {
            val rtkCustomNetworkSetting = JsonUtil.toBean(
                getCurrentCustomNetworkRTKSettingCache(context),
                RTKCustomNetworkSetting::class.java
            )
            if (rtkCustomNetworkSetting != null) {
                mEtNtripHost?.setText(rtkCustomNetworkSetting.serverAddress)
                mEtPort?.setText(rtkCustomNetworkSetting.port.toString())
                mEtUser?.setText(rtkCustomNetworkSetting.userName)
                mEtPassword?.setText(rtkCustomNetworkSetting.password)
                mEtMountPoint?.setText(rtkCustomNetworkSetting.mountPoint)
            }
        }

    private fun getCurrentCustomNetworkRTKSettingCache(context: Context?): String {
        val defaultSettings = RTKCustomNetworkSetting(
            "",
            0,
            "",
            "",
            ""
        )
        context?.let {
            return DjiSharedPreferencesManager.getString(
                context,
                MaicroRtkApi.CUSTOM_RTK_SETTING_CACHE,
                defaultSettings.toString()
            )
        }
        return defaultSettings.toString()
    }

    override fun onDestroy() {
        MaicroRtkApi.getInstance().registerRtkDataCallbackSticky(mRtkDataCallback, false)
        MaicroRtkApi.getInstance().registerRtkEventCallbackSticky(mRtkEventCallback, false)
        super.onDestroy()
        startLogcat.set(false)
        requireActivity().unregisterReceiver(networkChangeReceiver);
    }

    private fun setCustomNetworkSettings() {
        if (rtkSelectedItem == 0){
            if (TextUtils.isEmpty(mEtNtripHost?.text) || TextUtils.isEmpty(mEtPort?.text) ||
                TextUtils.isEmpty(mEtUser?.text) || TextUtils.isEmpty(mEtPassword?.text) ||
                TextUtils.isEmpty(mEtMountPoint?.text)
            ) {
                ToastUtils.setResultToToast("未填写全部信息")
                return
            }
            val rtkCustomNetworkSetting = RTKCustomNetworkSetting()
            if (!TextUtils.isEmpty(mEtMountPoint?.text)) {
                rtkCustomNetworkSetting.port = mEtPort?.text.toString().toInt()
            }
            rtkCustomNetworkSetting.serverAddress = mEtNtripHost?.text.toString().trim { it <= ' ' }
            rtkCustomNetworkSetting.userName = mEtUser?.text.toString().trim { it <= ' ' }
            rtkCustomNetworkSetting.password = mEtPassword?.text.toString().trim { it <= ' ' }
            rtkCustomNetworkSetting.mountPoint = mEtMountPoint?.text.toString().trim { it <= ' ' }

            MaicroRtkApi.getInstance().initLib(rtkCustomNetworkSetting)

            context?.let {
                DjiSharedPreferencesManager.putString(
                    it,
                    MaicroRtkApi.CUSTOM_RTK_SETTING_CACHE,
                    rtkCustomNetworkSetting.toString()
                )
            }
        } else {
            if (File(Environment.getExternalStorageDirectory().absolutePath + "/rtkAccount.txt").exists()){
                try {
                    val str = FileUtil.readContentFromFile(File(Environment.getExternalStorageDirectory().absolutePath + "/rtkAccount.txt"))
                    val rtkinfo = GsonUtil.fromJson(Base64.decode(str),RTKCustomNetworkSetting::class.java)
                    Log.i(TAG," rtkinfo $rtkinfo")
                    val rtkCustomNetworkSetting = RTKCustomNetworkSetting()
                    if (!TextUtils.isEmpty(mEtMountPoint?.text)) {
                        rtkCustomNetworkSetting.port = mEtPort?.text.toString().toInt()
                    }
                    rtkCustomNetworkSetting.serverAddress = mEtNtripHost?.text.toString().trim { it <= ' ' }
                    rtkCustomNetworkSetting.userName = mEtUser?.text.toString().trim { it <= ' ' }
                    rtkCustomNetworkSetting.password = mEtPassword?.text.toString().trim { it <= ' ' }
                    rtkCustomNetworkSetting.mountPoint = mEtMountPoint?.text.toString().trim { it <= ' ' }
                    MaicroRtkApi.getInstance().initLib(rtkCustomNetworkSetting)
                }catch (e:Exception){
                    e.printStackTrace()
                }
            }else{
                ToastUtils.setResultToToast("未检测到rtk信息，请检查是否有网络RTK！")
            }
        }

    }

    @SuppressLint("SetTextI18n", "DefaultLocale")
    private fun updateLocationInfo(locationInfo : MaicroRtkPosition?) {
        if (locationInfo != null) {
            when (locationInfo.posQuality) {
                0 -> {
                    mTvPositionRtk?.text = "NONE"
                }
                4 -> {
                    mTvPositionRtk?.text = "FLOAT"
                }
                5 -> {
                    mTvPositionRtk?.text = "FIX"
                }
            }

            mTvLatitudeRtk?.text = String.format("%.6f", locationInfo.lat)
            mTvLongitudeRtk?.text = String.format("%.6f", locationInfo.lon)
            mTvAltitudeRtk?.text = String.format("%.6f", locationInfo.alt)

//            mTvLatitudeAircraft?.text = String.format("%.6f", AiriaDroneStatus.getDroneStatus().uav_lat)
//            mTvLongitudeAircraft?.text = String.format("%.6f", AiriaDroneStatus.getDroneStatus().uav_lon)
//            mTvAltitudeAircraft?.text = String.format("%.6f", AiriaDroneStatus.getDroneStatus().relativeAlt)

            mTvStandardDeviationrtk?.text = """
            ${String.format("%.6f", locationInfo.latStd)}m
            ${String.format("%.6f", locationInfo.lonStd)}m
            ${String.format("%.6f", locationInfo.altStd)}m
            """.trimIndent()

        }

    }

    private fun stopCustomNetworkService() {
        mCustomRTKManager.stopNetworkRTKService(object : CommonCallbacks.CompletionCallback {
            override fun onSuccess() {
                Log.i(TAG, "stopCustomNetworkService onSuccess ")
                //ToastUtils.setResultToToast("stopCustomNetworkService onSuccess ")
            }

            override fun onFailure(error: IDJIError) {
                Log.i(TAG, "stopCustomNetworkService onFailure: $error")
                ToastUtils.setResultToToast("关闭网络RTK失败: $error")
            }
        })
    }

    private fun stopQXNetworkService() {
        mQXRTKManager.stopNetworkRTKService(object : CommonCallbacks.CompletionCallback {
            override fun onSuccess() {
                Log.i(TAG, "stopQXNetworkService onSuccess ")
                //ToastUtils.setResultToToast("stopQXNetworkService onSuccess ")
            }

            override fun onFailure(error: IDJIError) {
                Log.i(TAG, "stopQXNetworkService onFailure: $error")
                ToastUtils.setResultToToast("关闭QXRTK失败: $error")
            }
        })
    }

    private fun stopCMCCNetworkService() {
        mCMCCRTKManager.stopNetworkRTKService(object : CommonCallbacks.CompletionCallback {
            override fun onSuccess() {
                Log.i(TAG, "stopCMCCNetworkService onSuccess ")
                //ToastUtils.setResultToToast("stopCMCCNetworkService onSuccess ")
            }

            override fun onFailure(error: IDJIError) {
                Log.i(TAG, "stopCMCCNetworkService onFailure: $error")
                ToastUtils.setResultToToast("关闭CMCCrtk失败: $error")
            }
        })
    }

    fun collectingFromLogCat(flag: AtomicBoolean) {
        val logcatCmd = arrayOf(
            "logcat", "-c"
        )
        val shellCmd = "logcat -v time -s *:D"
        var process: Process? = null
        val runtime = Runtime.getRuntime()
        var reader: BufferedReader? = null
        Log.i(TAG, " watch logcat start")
        try {
            runtime.exec(logcatCmd).waitFor()
            process = runtime.exec(shellCmd)
            reader = BufferedReader(InputStreamReader(process.inputStream))
            var line: String? = null
            while ((reader.readLine().also { line = it }) != null && flag.get()) {
                if (line!!.contains("Maicro@rtk")) {
                    Log.i(TAG, line!!.replace("Maicro@rtk", "maicro@rtk"))
                }
            }
            Log.i(TAG, "watch logcat end")
        } catch (e: java.lang.Exception) {
            Log.printErrStackTrace(TAG, e, "error logcat ")
        } finally {
            try {
                reader?.close()
            } catch (e: IOException) {
                Log.printErrStackTrace(TAG, e, "error logcat close")
            }
        }
    }


    private fun refreshBaseStationLinkStatus(event: Int) {
        mTvStatus?.text = MaicroRtkApi.getInstance().getEventDes(event)
    }

    companion object {
        private const val TAG = "Patrol@RtkSettingsFragment"
        private const val KEY_RTK_NETWORK = 11
    }
}