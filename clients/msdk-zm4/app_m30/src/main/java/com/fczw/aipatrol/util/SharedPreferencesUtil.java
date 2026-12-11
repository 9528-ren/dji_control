package com.fczw.aipatrol.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;
import androidx.annotation.NonNull;
import com.airia.drone.application.App;
import com.airia.drone.payload.data.LocalBarrierConfig;
import com.fczw.aipatrol.data.LoginUserDetailData;
import com.fczw.aipatrol.data.ScenesData;
import com.fczw.aipatrol.http.UserApiUtil;
import com.fczw.aipatrol.util.cache.KVFileCache;
import com.tencent.mars.xlog.Log;

import java.util.Iterator;
import java.util.Map;
import java.util.Set;

public class SharedPreferencesUtil {
    private static final String TAG = "SharedPreferencesUtil";

    private static final String SP_NAME = "FCZW_APP";
    private static final String SP_MIGRATED = "FCZW_SP_MIGRATED";
    private static final String SP_DEFAULT_SERVER_PORT = "FCZW_SP_DEFAULT_SERVER_PORT";
    private static final String SP_DEFAULT_IMAGE_SERVER_PORT = "FCZW_SP_DEFAULT_IMAGE_SERVER_PORT";
    private static final String SP_DEFAULT_NOTIFY_URL = "FCZW_SP_DEFAULT_NOTIFY_URL";
    private static final String SP_DEFAULT_LIVE_STREAM_URL = "FCZW_SP_DEFAULT_LIVE_STREAM_URL";
    private static final String SP_DEFAULT_USER_LOGIN = "FCZW_SP_DEFAULT_USER_LOGIN";
    private static final String SP_UPLOAD_ORIGINAL_PHOTO = "FCZW_SP_UPLOAD_ORIGINAL_PHOTO";
    private static final String SP_LAST_RECORD_PD_LINE_NAME = "FCZW_SP_LAST_RECORD_PD_LINE_NAME";
    private static final String SP_LAST_RECORD_SD_LINE_NAME = "FCZW_SP_LAST_RECORD_SD_LINE_NAME";
    private static final String SP_LAST_RECORD_LINE_BUCKET = "FCZW_SP_LAST_RECORD_LINE_BUCKET";
    private static final String SP_LAST_RECORD_LINE_ID = "FCZW_SP_LAST_RECORD_LINE_ID";

    private static final String SP_HEART_BEAT_HIGH_FREQUENCY = "FCZW_SP_HEART_BEAT_HIGH_FREQUENCY";

    //是否为主动推流
    private static final String SP_ACTIVE_PUSH_STREAM = "FCZW_SP_ACTIVE_PUSH_STREAM";

    private static final String SP_SCENES = "FCZW_SP_SCENES";

    private static final String SP_USER = "FCZW_SP_USER";

    private static final String SP_RADAR_DISPLAY = "FCZW_SP_RADAR_DISPLAY";

    private static final String SP_ENABLE_STREAM = "FCZW_SP_ENABLE_STREAM";

    private static final String SP_THERMALDATA = "SP_THERMALDATA";

    private static final String SP_SAVE_LINENAME = "sp_save_linename";
    private static final String SP_SAVE_TOWERNAME = "sp_save_towername";

    private static final String SP_SAVE_LINEPATCH = "sp_save_linepatch";
    private static final String SP_SAFETY_CHECK_EXTRA_DIS = "sp_safety_check_extra_dis";

    private static final String SP_ENABLE_LoginVerifyCode = "SP_VerifyCode";
    private static final String SP_ENABLE_HttpCrypt = "SP_HttpCrypt";

    private static final KVFileCache mCache = new KVFileCache(SP_NAME);
    public static final String SP_LDM_LICENSE_TIME = "sp_ldm_license_time";
    private static final String SP_FIRST_POINT_CLOUD_DOWNLOAD = "SP_FIRST_POINT_CLOUD_DOWNLOAD";

    public static void setFirstPointCloudDownloadShown(boolean shown) {
        setObject(App.getInstance().getApplicationContext(), SP_FIRST_POINT_CLOUD_DOWNLOAD, shown);
    }

    public static boolean getFirstPointCloudDownloadShown() {
        Boolean temp = getObject(App.getInstance().getApplicationContext(), SP_FIRST_POINT_CLOUD_DOWNLOAD, Boolean.class);
        if (temp == null) {
            return false;
        }
        return temp;
    }

    public static String getSpDefaultServerPort(Context context) {
        String ipPort = getObject(context, SP_DEFAULT_SERVER_PORT, String.class);
        if (ipPort == null) {
//            return "airia.nat100.top/beta-api/drone/app";  //测试环境
//            return "airia.nat100.top/api/drone/app";  //正式环境
//            return "172.10.40.63:10086";  //正式环境
//            return "172.10.40.63:20086";  //测试环境
//            return "172.10.40.63:8051"; //淮南测试环境
//            return "maicro.nat100.top/api/app";//淮南外网环境(对外不提供)
//            return "airia.nat100.top/api/huainan-app";//淮南外网测试环境
//            return "172.10.40.37:10086";//淮南环境New
//            return "102.3.1.15/api/app";
//            return "172.10.60.170:10089"; // 淮南中台特殊巡检
//            return "maicro-uav.natapp1.cc/api/app"; //(最新地址)
//            return "172.10.60.84:31986";//(基线测试地址)
            //return "xam-uav.natapp1.cc/drone_test/api"; //(最新地址)
//            return "221.6.205.98:30011/drone_test/api";
            return "172.16.10.28:10089";
        }
        return getObject(context, SP_DEFAULT_SERVER_PORT, String.class);
    }

    public static String getSpDownLoadServerPort(Context context) {
        String ipPort = getObject(context, SP_DEFAULT_SERVER_PORT, String.class);
        if (ipPort == null) {
            return "172.16.10.55:30080"; // 升级软件包正式环境 221.6.205.99
//            return "172.16.50.35:8080"; // 升级软件包测试环境
        }
        return getObject(context, SP_DEFAULT_SERVER_PORT, String.class);
    }

    /**
     * 将sp数据转移到mmkv
     */
    public static void migrate(Context context) {
        if (!mCache.get(SP_MIGRATED, false)) {
            SharedPreferences sp = context.getSharedPreferences(SP_NAME, Context.MODE_PRIVATE);
            Map<String, ?> map = sp.getAll();
            if (!map.isEmpty()) {
                Iterator<? extends Map.Entry<String, ?>> iterator = map.entrySet().iterator();
                while (iterator.hasNext()) {
                    Map.Entry<String, ?> item = iterator.next();
                    Object itemValue = item.getValue();
                    Log.i(TAG, String.format("migrate, key: %s, value: %s", item.getKey(), item.getValue().toString()));
                    if (itemValue instanceof String) {
                        mCache.set(item.getKey(), (String) itemValue);
                    } else if (itemValue instanceof Boolean) {
                        mCache.set(item.getKey(), (Boolean) itemValue);
                    } else if (itemValue instanceof Integer) {
                        mCache.set(item.getKey(), (Integer) itemValue);
                    } else if (itemValue instanceof Long) {
                        mCache.set(item.getKey(), (Long) itemValue);
                    } else if (itemValue instanceof Float) {
                        mCache.set(item.getKey(), (Float) itemValue);
                    } else if (itemValue instanceof Double) {
                        mCache.set(item.getKey(), (Double) itemValue);
                    } else if (itemValue instanceof Set) {
                        mCache.setSet(item.getKey(), (Set) itemValue);
                    }
                }

                sp.edit().clear().commit();
            } else {
                Log.i(TAG, String.format("migrate, no data"));
            }

            mCache.set(SP_MIGRATED, true);
        }
    }

    public static void setYanshi(Boolean yanshi) {
        setObject(App.getInstance().getApplicationContext(), "SP_YANSHI", yanshi);
    }

    public static Boolean getYanshi() {
        Boolean temp = getObject(App.getInstance().getApplicationContext(), "SP_YANSHI", Boolean.class);
        if (temp == null) {
            return false;
        }
        return temp;
    }

    public static void setIgnorePlResp(Boolean ignorePlResp) {
        setObject(App.getInstance().getApplicationContext(), "SP_IGNORE_PL_RESP", ignorePlResp);
    }

    public static Boolean getIgnorePlResp() {
        Boolean temp = getObject(App.getInstance().getApplicationContext(), "SP_IGNORE_PL_RESP", Boolean.class);
        if (temp == null) {
            return false;
        }
        return temp;
    }

    public static void setBarrierConfig(LocalBarrierConfig config) {
        setObject(App.getInstance().getApplicationContext(), "SP_BARRIER_CONFIG", config);
    }

    public static @NonNull LocalBarrierConfig getBarrierConfig() {
        LocalBarrierConfig config = getObject(App.getInstance().getApplicationContext(), "SP_BARRIER_CONFIG", LocalBarrierConfig.class);
        if (config == null) {
            config = LocalBarrierConfig.buildDef();
            setBarrierConfig(config);
        }
        return config;
    }

    public static void setFirstOpenApp(boolean isFirst) {
        setObject(App.getInstance().getApplicationContext(), "SP_FIRST_OPEN_APP", isFirst);
    }

    public static boolean getFirstOpenApp() {
        Boolean temp = getObject(App.getInstance().getApplicationContext(), "SP_FIRST_OPEN_APP", Boolean.class);
        if (temp == null) {
            return false;
        }
        return temp;
    }

    public static void setSpDefaultServerPort(Context context, String s) {
        if (TextUtils.isEmpty(s)) {
            return;
        }
        if (!s.equals(getSpDefaultServerPort(context))) {
            UserApiUtil.changeUrl(s);
        }
        setObject(context, SP_DEFAULT_SERVER_PORT, s);
    }

    public static String getDefaultImageServerPort(Context context) {
        String ipPort = getObject(context, SP_DEFAULT_IMAGE_SERVER_PORT, String.class);
        if (ipPort == null) {
//            return "106.14.8.231:8649";
            return "airia.nat100.top/img-serve";
        }
        return getObject(context, SP_DEFAULT_IMAGE_SERVER_PORT, String.class);
    }

    public static void setSpDefaultImageServerPort(Context context, String s) {
        setObject(context, SP_DEFAULT_IMAGE_SERVER_PORT, s);
    }

    public static String getSpDefaultNotifyUrl(Context context) {
        String ipPort = getObject(context, SP_DEFAULT_NOTIFY_URL, String.class);
        if (ipPort == null) {
//            return "106.14.8.231:8649";
            return "http://101.37.161.54:9000/v1/notify/image";
        }
        return getObject(context, SP_DEFAULT_NOTIFY_URL, String.class);
    }

    public static void setSpDefaultNotifyUrl(Context context, String s) {
        setObject(context, SP_DEFAULT_NOTIFY_URL, s);
    }

    public static String getSpDefaultLiveStreamUrl(Context context) {
        String ipPort = getObject(context, SP_DEFAULT_LIVE_STREAM_URL, String.class);
        if (ipPort == null) {
            return "192.168.2.1:1935";
        }
        return getObject(context, SP_DEFAULT_LIVE_STREAM_URL, String.class);
    }

    public static void setSpDefaultLiveStreamUrl(Context context, String s) {
        setObject(context, SP_DEFAULT_LIVE_STREAM_URL, s);
    }

    public static Boolean getSpDefaultUserLogin(Context context) {
        return getObject(context, SP_DEFAULT_USER_LOGIN, Boolean.class);
    }


    public static void setSpDefaultUserLogin(Context context, Boolean should) {
        setObject(context, SP_DEFAULT_USER_LOGIN, should);
    }

    public static Boolean getSpUploadOriginal(Context context) {
        return getObject(context, SP_UPLOAD_ORIGINAL_PHOTO, Boolean.class);
    }

    public static void setSpUploadOriginal(Context context, Boolean should) {
        setObject(context, SP_UPLOAD_ORIGINAL_PHOTO, should);
    }

    public static boolean getSpEnableStream(Context context) {
        return mCache.get(SP_ENABLE_STREAM, true);
    }

    public static void setSpEnableStream(Context context, boolean enable) {
        mCache.set(SP_ENABLE_STREAM, enable);
    }

    public static boolean getSpEnableVerifyCode(Context context) {
        return mCache.get(SP_ENABLE_LoginVerifyCode, false);
    }

    public static void setSpEnableVerifyCode(Context context, boolean enable) {
        mCache.set(SP_ENABLE_LoginVerifyCode, enable);
    }

    public static boolean getSpEnableHttpCrypt(Context context) {
        return mCache.get(SP_ENABLE_HttpCrypt, true);
    }

    public static void setSpEnableHttpCrypt(Context context, boolean enable) {
        //通信加密开关发生变化，重新创建服务
        boolean needChange = (enable != getSpEnableHttpCrypt(context));
        mCache.set(SP_ENABLE_HttpCrypt, enable);
        if (needChange) {
            UserApiUtil.changeUrl(getSpDefaultServerPort(context));
        }

    }

    public static Boolean getSpRadarDisplay(Context context) {
        return getObject(context, SP_RADAR_DISPLAY, Boolean.class);
    }

    public static void setSpRadarDisplay(Context context, Boolean should) {
        setObject(context, SP_RADAR_DISPLAY, should);
    }

    public static String getSpLastRecordPdLineName(Context context) {
        return getObject(context, SP_LAST_RECORD_PD_LINE_NAME, String.class);
    }

    public static void setSpLastRecordPdLineName(Context context, String s) {
        setObject(context, SP_LAST_RECORD_PD_LINE_NAME, s);
    }

    public static String getSpLastRecordSdLineName(Context context) {
        return getObject(context, SP_LAST_RECORD_SD_LINE_NAME, String.class);
    }

    public static void setSpLastRecordSdLineName(Context context, String s) {
        setObject(context, SP_LAST_RECORD_SD_LINE_NAME, s);
    }

    public static String getSpThermaldata(Context context) {
        return getObject(context, SP_THERMALDATA, String.class);
    }

    public static void setSpThermaldata(Context context, String s) {
        setObject(context, SP_THERMALDATA, s);
    }

    public static String getSpSaveLinename(Context context) {
        return getObject(context, SP_SAVE_LINENAME, String.class);
    }

    public static void setSpSaveLinename(Context context, String s) {
        setObject(context, SP_SAVE_LINENAME, s);
    }

    public static String getSpSaveTowername(Context context) {
        return getObject(context, SP_SAVE_TOWERNAME, String.class);
    }

    public static void setSpSaveTowername(Context context, String s) {
        setObject(context, SP_SAVE_TOWERNAME, s);
    }

    public static String getSpSaveLinePatch(Context context) {
        return getObject(context, SP_SAVE_LINEPATCH, String.class);
    }

    public static void setSpSaveLinePatch(Context context, String s) {
        setObject(context, SP_SAVE_LINEPATCH, s);
    }
//    public static String getSpLastRecordLineBucket(Context context) {
//        return getObject(context, SP_LAST_RECORD_LINE_BUCKET, String.class);
//    }
//
//    public static void setSpLastRecordLineBucket(Context context, String s) {
//        setObject(context, SP_LAST_RECORD_LINE_BUCKET, s);
//    }

//    public static Integer getSpLastRecordLineId(Context context) {
//        return getObject(context, SP_LAST_RECORD_LINE_ID, Integer.class);
//    }
//
//    public static void setSpLastRecordLineId(Context context, int lineId) {
//        setObject(context, SP_LAST_RECORD_LINE_ID, lineId);
//    }

    public static void setSpUser(Context context, LoginUserDetailData loginUserResponseData) {
        setObject(context, SP_USER, loginUserResponseData);
    }

    public static LoginUserDetailData getSpUser(Context context) {
        return getObject(context, SP_USER, LoginUserDetailData.class);
    }

    public static void setSpScenes(Context context, ScenesData scenesData) {
        setObject(context, SP_SCENES, scenesData);
    }

    public static ScenesData getSpScenes(Context context) {
        return getObject(context, SP_SCENES, ScenesData.class);
    }

    public static void setHeartbeatHighFrequency(Context context, Boolean frequency) {
        setObject(context, SP_HEART_BEAT_HIGH_FREQUENCY, frequency);
    }

    public static Boolean getHeartbeatHighFrequency(Context context) {
        Boolean isHigh = getObject(context, SP_HEART_BEAT_HIGH_FREQUENCY, Boolean.class);
        if (isHigh == null) {
            return false;
        }
        return getObject(context, SP_HEART_BEAT_HIGH_FREQUENCY, Boolean.class);
    }

    public static void setActivePushStream(Context context, Boolean frequency) {
        setObject(context, SP_ACTIVE_PUSH_STREAM, frequency);
    }

    public static Boolean getIsActivePushStream(Context context) {
        Boolean isHigh = getObject(context, SP_ACTIVE_PUSH_STREAM, Boolean.class);
        if (isHigh == null) {
            return false;
        }
        return getObject(context, SP_ACTIVE_PUSH_STREAM, Boolean.class);
    }

    public static void setSafetyCheckExtraDis(Context context, double safetyCheckExtraDis) {
        setObject(context, SP_SAFETY_CHECK_EXTRA_DIS, safetyCheckExtraDis);
    }

    public static double getSafetyCheckExtraDis(Context context) {
        Double value = getObject(context, SP_SAFETY_CHECK_EXTRA_DIS, Double.class);
        return value != null ? value : 2.0;
    }

    public static Boolean getPayloadProtocalMop() {
        Boolean temp = getObject(App.getInstance().getApplicationContext(), "SP_PAYLOAD_PROTOCAL_MOP", Boolean.class);
        return temp == null ? App.PAYLOAD_PROTOCAL_MOP : temp;
    }

    public static void setPayloadProtocalMop(Boolean isMop) {
        setObject(App.getInstance().getApplicationContext(), "SP_PAYLOAD_PROTOCAL_MOP", isMop);
    }

    public static void setObject(Context context, String key, Object data) {
        if (data == null) {
            mCache.remove(key);
        } else {
            mCache.setJson(key, data);
        }
    }


    public static <T> T getObject(Context context, String key, Class<T> cls) {
        return mCache.getJson(key, cls);
    }


}
