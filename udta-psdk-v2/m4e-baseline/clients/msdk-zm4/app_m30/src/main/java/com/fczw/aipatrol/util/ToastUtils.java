package com.fczw.aipatrol.util;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import com.airia.drone.R;
import com.tencent.mars.xlog.Log;

/**
 * Created by DJI on 2/28/17.
 */

public class ToastUtils {
    private static final int MESSAGE_NORMAL_TOAST = 6;
    private static Handler mUIHandler = new Handler(Looper.getMainLooper()) {
        @Override
        public void handleMessage(Message msg) {
            //Get the message string
            switch ((msg.what)) {
                case MESSAGE_NORMAL_TOAST:
                    showNormalToast((String) msg.obj);
                    break;
                default:
                    super.handleMessage(msg);
            }
        }
    };

    public static void initContext(Context mContext) {
        ToastUtils.mContext = mContext;
    }

    private static Context mContext;

    /** 通知消息面板；设置后所有 toast 在面板中以普通常规等级显示，不再弹原生 Toast */
    private static NotificationMsgPanel sPanel;

    /**
     * 设置通知消息面板。设置后，{@link #setResultToToast(String)} 中的所有 toast
     * 将在面板中以「普通常规」等级（{@link NotificationMsg.MsgType#NORMAL}
     * + {@link NotificationMsg.DangerLevel#NORMAL}）显示，不再弹出原生 Toast。
     * 传入 null 可恢复为原生 Toast 行为。
     *
     * @param panel 通知消息面板，可为 null
     */
    public static void setNotificationMsgPanel(NotificationMsgPanel panel) {
        sPanel = panel;
    }

    /**
     * 新增一条完整自定义消息（透传至 {@link NotificationMsgPanel}）。
     * 未设置面板时返回 -1。
     */
    public static long addMsg(NotificationMsg msg) {
        return sPanel != null ? sPanel.addMsg(msg) : -1;
    }

    /**
     * 新增一条告警消息（{@link NotificationMsg.DangerLevel#WARNING}，
     * {@link NotificationMsg.MsgType#NORMAL}，3 秒后自动消失）。
     * 内部已切换至主线程，可在任意线程调用。未设置面板时静默无操作。
     */
    public static void addWarningMsg(CharSequence text) {
        if (sPanel == null) {
            return;
        }
        NotificationMsg msg = new NotificationMsg.Builder()
                .text(text)
                .type(NotificationMsg.MsgType.NORMAL)
                .level(NotificationMsg.DangerLevel.WARNING)
                .build();
        mUIHandler.post(() -> {
            if (sPanel != null) {
                sPanel.addMsg(msg);
            }
        });
    }

    /**
     * 新增一条普通常规消息（透传至 {@link NotificationMsgPanel}）。
     * 未设置面板时返回 -1。
     */
    public static long addNormalMsg(CharSequence text) {
        return sPanel != null ? sPanel.addNormalMsg(text) : -1;
    }

    /**
     * 按 id 移除一条消息（透传至 {@link NotificationMsgPanel}）。
     * 未设置面板时静默无操作。
     */
    public static void removeMsg(long msgId) {
        if (sPanel != null) {
            sPanel.removeMsg(msgId);
        }
    }

    /**
     * 按对象移除一条消息（透传至 {@link NotificationMsgPanel}）。
     * 未设置面板时静默无操作。
     */
    public static void removeMsg(NotificationMsg msg) {
        if (sPanel != null) {
            sPanel.removeMsg(msg);
        }
    }

    /**
     * 清空所有消息（透传至 {@link NotificationMsgPanel}）。
     * 未设置面板时静默无操作。
     */
    public static void clearAll() {
        if (sPanel != null) {
            sPanel.clearAll();
        }
    }

    /**
     * 获取当前面板中消息数量；未设置面板时返回 0。
     */
    public static int getMsgCount() {
        return sPanel != null ? sPanel.getMsgCount() : 0;
    }

    private static void showNormalToast(String msg) {
        // 设置了面板：走面板以普通常规消息显示，不再弹原生 Toast
        if (sPanel != null) {
            sPanel.addNormalMsg(msg);
            return;
        }
        // 以下为原有原生 Toast 逻辑（仅在未设置面板时执行）
        View view = LayoutInflater.from(mContext).inflate(R.layout.custom_toast, null);
        TextView tv_msg = (TextView) view.findViewById(R.id.toast_msg);
        tv_msg.setText(msg);
        Toast toast = new Toast(mContext);
        toast.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM, 0, 60);
        toast.setDuration(Toast.LENGTH_LONG);
        toast.setView(view);
        toast.show();
    }

    private static long lastTime = 0;
    private static String lastMsg = "";

    public static void setResultToToast(final String string) {
        if (string == null) {
            return;
        }
        if (string.equals(lastMsg) && lastTime > 0 && (System.currentTimeMillis() - lastTime) < 8_000) {
            return;
        }
        lastTime = System.currentTimeMillis();
        lastMsg = string;
        Log.i("TOAST", string);
        Message msg = new Message();
        msg.what = MESSAGE_NORMAL_TOAST;
        msg.obj = string;
        mUIHandler.sendMessage(msg);
    }
}
