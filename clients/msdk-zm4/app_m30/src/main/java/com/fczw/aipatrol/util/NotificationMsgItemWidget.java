package com.fczw.aipatrol.util;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.airia.drone.R;
import com.fczw.aipatrol.autopilot.peiwang.view.MarqueeTextView;

/**
 * 单条通知消息控件。
 *
 * <p>根据 {@link NotificationMsg.DangerLevel} 设置背景色（常规灰 / 告警橙 / 严重红），
 * 文字统一白色；仅 {@link NotificationMsg.MsgType#PERSISTENT} 常驻消息显示关闭按钮。
 */
public class NotificationMsgItemWidget extends LinearLayout {

    private MarqueeTextView tvMsg;
    private ImageView ivClose;

    private NotificationMsg msg;
    private OnCloseListener closeListener;

    public NotificationMsgItemWidget(@NonNull Context context) {
        super(context);
        initView(context);
    }

    public NotificationMsgItemWidget(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        initView(context);
    }

    public NotificationMsgItemWidget(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        initView(context);
    }

    private void initView(Context context) {
        setOrientation(HORIZONTAL);
        setGravity(android.view.Gravity.CENTER_VERTICAL);
        View view = inflate(context, R.layout.view_notification_msg_item, this);
        tvMsg = view.findViewById(R.id.tv_notification_msg);
        ivClose = view.findViewById(R.id.iv_notification_close);
        ivClose.setOnClickListener(v -> {
            if (closeListener != null && msg != null) {
                closeListener.onClose(msg);
            }
        });
    }

    /**
     * 绑定消息数据。
     *
     * @param msg           消息
     * @param closeListener 关闭回调（仅常驻消息会触发）
     */
    public void bind(@NonNull NotificationMsg msg, @Nullable OnCloseListener closeListener) {
        this.msg = msg;
        this.closeListener = closeListener;
        tvMsg.setText(msg.getText());
        applyLevelBackground(msg.getLevel());
        // 仅常驻消息显示关闭按钮
        ivClose.setVisibility(msg.isPersistent() ? VISIBLE : GONE);
    }

    @Nullable
    public NotificationMsg getMsg() {
        return msg;
    }

    private void applyLevelBackground(NotificationMsg.DangerLevel level) {
        int bgRes;
        if (level == null) {
            bgRes = R.drawable.bg_notification_normal;
        } else {
            switch (level) {
                case WARNING:
                    bgRes = R.drawable.bg_notification_warning;
                    break;
                case SEVERE:
                    bgRes = R.drawable.bg_notification_severe;
                    break;
                case NORMAL:
                default:
                    bgRes = R.drawable.bg_notification_normal;
                    break;
            }
        }
        setBackgroundResource(bgRes);
    }

    /** 关闭回调 */
    public interface OnCloseListener {
        void onClose(NotificationMsg msg);
    }
}
