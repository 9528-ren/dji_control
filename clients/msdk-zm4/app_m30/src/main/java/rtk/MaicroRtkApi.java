package rtk;

import androidx.annotation.NonNull;
import dji.v5.utils.common.DjiSharedPreferencesManager;
import dji.v5.utils.common.JsonUtil;
import android.text.TextUtils;
import com.airia.drone.application.App;

import com.airia.drone.payload.core.PlManager;
import com.airia.drone.payload.data.AiriaCMDType;
import com.airia.drone.payload.util.PlUtil;
import com.fczw.aipatrol.util.AiriaThreadPoolManager;
import com.fczw.aipatrol.util.ToastUtils;
import com.tencent.mars.xlog.Log;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
import java.util.concurrent.atomic.AtomicInteger;

import dji.sdk.keyvalue.value.rtkbasestation.RTKCustomNetworkSetting;

public class MaicroRtkApi {
    private static final String TAG = "MaicroRtkApi";
    public static final String CUSTOM_RTK_SETTING_CACHE = "customRTKSettingChache";


    public static final long RTK_POS_UPDATE_INTERVAL = 100L;
    
    public static final int MAICRO_RTK_EVENT_RTK_CONNECTED = 0; // 已连接RTK服务
    public static final int MAICRO_RTK_EVENT_RTK_CONNECTING = 1; // 连接中
    public static final int MAICRO_RTK_EVENT_RTK_CONNECT_FAIL = 2; // 连接失败
    public static final int MAICRO_RTK_EVENT_RTK_UNAUTHORIZED = 3; // 验证失败
    public static final int MAICRO_RTK_EVENT_RTK_NARROWING = 4; // 收敛中
    public static final int MAICRO_RTK_EVENT_RTK_DEVICE_OFFLINE = 5; // 设备未连接

    private Set<RtkEventCallback> mRtkEventCbs = new CopyOnWriteArraySet<>();
    private Set<RtkDataCallback> mRtkDataCbs = new CopyOnWriteArraySet<>();
    private final ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();

    private AtomicInteger mEvent = new AtomicInteger(-1);
    private MaicroRtkPosition mRtkPosition = new MaicroRtkPosition();
    private long mRtkPositionUpdateTime = -1L;

    private static final MaicroRtkApi sInstance = new MaicroRtkApi();

    public static MaicroRtkApi getInstance() {
        return sInstance;
    }

    private MaicroRtkApi() {
    }

    public boolean connected() {
        return mEvent.get() == MAICRO_RTK_EVENT_RTK_CONNECTED;
    }

    public String getEventDes(int event) {
        switch (event) {
            case MAICRO_RTK_EVENT_RTK_CONNECTED:
                return "已连接";
            case MAICRO_RTK_EVENT_RTK_CONNECTING:
                return "连接中";
            case MAICRO_RTK_EVENT_RTK_CONNECT_FAIL:
                return "连接失败";
            case MAICRO_RTK_EVENT_RTK_UNAUTHORIZED:
                return "验证失败";
            case MAICRO_RTK_EVENT_RTK_NARROWING:
                return "收敛中";
            case MAICRO_RTK_EVENT_RTK_DEVICE_OFFLINE:
                return "设备未连接";
            default:
                return "未连接";
        }
    }

    public @NonNull MaicroRtkPosition getRtkPosition(boolean checkValid) {
        if (checkValid) {
            boolean statusValid = (mEvent.get() == MAICRO_RTK_EVENT_RTK_CONNECTED);
            if (statusValid) {
                boolean timeValid = (System.currentTimeMillis() - mRtkPositionUpdateTime < 1_000L);
                if (timeValid) {
                    return mRtkPosition;
                }
            }
            return null;
        } else {
            return mRtkPosition;
        }
    }

    public void registerRtkDataCallbackSticky(RtkDataCallback rtkDataCallback, boolean register) {
        if (register) {
            rtkDataCallback.onDataReceived(mRtkPosition);
            mRtkDataCbs.add(rtkDataCallback);
        } else {
            mRtkDataCbs.remove(rtkDataCallback);
        }
    }

    public void registerRtkEventCallbackSticky(RtkEventCallback rtkEventCallback, boolean register) {
        if (register) {
            rtkEventCallback.onRTKEventData(mEvent.get());
            mRtkEventCbs.add(rtkEventCallback);
        } else {
            mRtkEventCbs.remove(rtkEventCallback);
        }
    }

    private void startFetchRTKData() {
        AiriaThreadPoolManager.execute(() -> {
            while (mEvent.get() == MAICRO_RTK_EVENT_RTK_CONNECTED) {
                getRTKPosition(mRtkPosition);
                mRtkPositionUpdateTime = System.currentTimeMillis();
                notifyRtkData(mRtkPosition);
                // Log.i(TAG, "rtk pos, get suc: %s", mRtkPosition);
                try {
                    Thread.sleep(RTK_POS_UPDATE_INTERVAL);
                } catch (InterruptedException e) {
                    Log.i(TAG, "rtk pos, get error: interrupt");
                    break;
                }
            }
            Log.i(TAG, "rtk pos, get end");
        });
    }

    // /**
    // * RTK返还数据回调
    // */
    // public void setRtkDataCb(RtkDataCallback rtkDataCallback) {
    // rtkDataCb = rtkDataCallback;
    // }

    private void notifyRtkStatus(int event) {
        for (RtkEventCallback callback : mRtkEventCbs) {
            callback.onRTKEventData(event);
        }
    }

    private void notifyRtkData(MaicroRtkPosition data) {
        for (RtkDataCallback callback : mRtkDataCbs) {
            callback.onDataReceived(data);
        }
    }

    // /**
    // * 异步RTK数据回调
    // *
    // * @param maicroRtkPosition
    // */
    // public void notifyRtkData(MaicroRtkPosition maicroRtkPosition) {
    // if (rtkDataCb != null) {
    // rtkDataCb.onDataReceived(maicroRtkPosition);
    // }
    // }

    private void nativeRtkEventCallback(int event) {
        onRtkEventChanged(event);
    }

    private void onRtkEventChanged(int event) {
        boolean canFetchRtkData = (mEvent.get() != MAICRO_RTK_EVENT_RTK_CONNECTED
                && event == MAICRO_RTK_EVENT_RTK_CONNECTED);
        this.mEvent.set(event);
        notifyRtkStatus(event);
        if (canFetchRtkData) {
            startFetchRTKData();
        }
        Log.i(TAG, "rtk event changed: %s", event);
    }

    // private synchronized void nativeRtkDataCallback(MaicroRtkPosition
    // rtkDataCallback) {
    // data = rtkDataCallback;
    // Log.d(TAG, data + "+++++++++++++++++++++++++++++++++++");
    // }

    private synchronized void nativeRtkDataCallback(byte[] data, int len) {

        try {
            short checkout = 0;
            for (int i = 0; i < len; i++) {
                checkout ^= (short) (data[i] & 0xFF);
            }
            byteArrayOutputStream.reset();
            byteArrayOutputStream.write(PlUtil.shortToBytes(checkout), 0, 2);
            byteArrayOutputStream.write(PlUtil.intToByteArray(len), 0, 4);
            byteArrayOutputStream.write(data, 0, len);
            byte[] bytes = byteArrayOutputStream.toByteArray();

            // byte[] bytes = new byte[2+4+len];
            // System.arraycopy(bytes,0,FileUtil.shortToBytes(checkout),0,2);
            // System.arraycopy(bytes,2,AiriaFlightController.intToByteArray(len),0,4);
            // System.arraycopy(bytes,6,data,0,len);
            Log.i(TAG, bytes.length + "发送长度" + data.length + "len" + len + "前十"
                    + PlUtil.bytesToHexStringNoReverse(Arrays.copyOfRange(data, 0, 10)));
            if (PlManager.getInstance().connected()) {
                PlManager.getInstance().send(AiriaCMDType.CMD_50.CMDType, bytes, null, null);
            } else {
                Log.i(TAG, "mop不通");
            }
        } catch (Exception e) {
            ToastUtils.setResultToToast("回传RTK数据发生异常！");
            e.printStackTrace();
        }
    }

    public void close() {
        Log.i(TAG, "close");
        onRtkEventChanged(-1);
        AiriaThreadPoolManager.execute(() -> maicroRTKDeInit());
    }

    static {
        System.loadLibrary("rtk");
    }

    public void initLibUseSavedInfo() {
        RTKCustomNetworkSetting defaultSettings = new RTKCustomNetworkSetting(
                "",
                0,
                "",
                "",
                "");
        RTKCustomNetworkSetting rtkCustomNetworkSetting = JsonUtil.toBean(
                DjiSharedPreferencesManager.getString(App.getInstance().getApplication(), CUSTOM_RTK_SETTING_CACHE, defaultSettings.toString()),
                RTKCustomNetworkSetting.class);
        if (rtkCustomNetworkSetting != null &&
                !TextUtils.isEmpty(rtkCustomNetworkSetting.getServerAddress()) &&
                /* rtkCustomNetworkSetting.getPort() > 0 && */
                !TextUtils.isEmpty(rtkCustomNetworkSetting.getUserName()) &&
                !TextUtils.isEmpty(rtkCustomNetworkSetting.getPassword()) &&
                !TextUtils.isEmpty(rtkCustomNetworkSetting.getMountPoint())) {

            ToastUtils.setResultToToast("RTK自动连接中");
            initLib(rtkCustomNetworkSetting);
        }
    }

    public void initLib(RTKCustomNetworkSetting rtkCustomNetworkSetting) {
        Log.i(TAG, "initLib");
        Init(rtkCustomNetworkSetting.getServerAddress(), rtkCustomNetworkSetting.getPort(),
                rtkCustomNetworkSetting.getUserName(),
                rtkCustomNetworkSetting.getPassword(), rtkCustomNetworkSetting.getMountPoint());
    }

    public native void Init(String host, int port, String usr, String passwd, String mnt);

    public native void maicroRTKRawDataFeed(byte[] bytes, int len);

    public native void maicroRTKDeInit();

    public native MaicroRtkPosition getRTKPosition(MaicroRtkPosition maicroRtkPosition);
    //
    // public native void maicroRTKStart();
    //
    // public native void maicroRTKDeInit();

}
