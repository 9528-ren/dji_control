package com.fczw.aipatrol.util;

import android.animation.LayoutTransition;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.widget.LinearLayout;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 通知消息容器。
 *
 * <p>功能：
 * <ul>
 *   <li>支持新增/移除单条消息，新增/删除带有系统自带 {@link LayoutTransition} 动画；</li>
 *   <li>危险等级高的显示在上面（SEVERE &gt; WARNING &gt; NORMAL），同级按插入顺序，
 *       新消息追加到同等级末尾（即同级新消息在旧消息下方）；</li>
 *   <li>普通消息（{@link NotificationMsg.MsgType#NORMAL}）显示
 *       {@link #NORMAL_MSG_DURATION_MS} 后自动移除；</li>
 *   <li>常驻消息（{@link NotificationMsg.MsgType#PERSISTENT}）一直显示，用户可手动关闭。</li>
 * </ul>
 *
 * <p>特殊情况：当消息数量到达 {@link #MAX_MSG_COUNT} 时来了一条新消息，
 * 若存在尚未到显示时长的普通消息，则立即移除该普通消息（最近插入的优先）以插入新消息；
 * 若所有可见消息均为常驻/严重消息，则丢弃新消息。
 *
 * <p>可调常量：
 * <ul>
 *   <li>{@link #MAX_MSG_COUNT} —— 最大可显示的消息数量；</li>
 *   <li>{@link #NORMAL_MSG_DURATION_MS} —— 普通消息显示时长。</li>
 * </ul>
 */
public class NotificationMsgPanel extends LinearLayout {

    /**
     * 最大可显示的消息数量
     */
    private static final int MAX_MSG_COUNT = 5;

    /**
     * 普通消息显示时长（毫秒）
     */
    private static final long NORMAL_MSG_DURATION_MS = 3000L;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    /**
     * 按显示顺序（从上到下）保存的消息
     */
    private final List<NotificationMsg> msgList = new ArrayList<>();
    /**
     * 消息 id -> 对应的 item 控件
     */
    private final Map<Long, NotificationMsgItemWidget> widgetMap = new HashMap<>();
    /**
     * 消息 id -> 普通消息的自动消失任务（仅 NORMAL 消息有）
     */
    private final Map<Long, Runnable> dismissRunnables = new HashMap<>();

    /**
     * 消息移除监听器列表
     */
    private final List<OnMsgRemovedListener> removeListeners = new ArrayList<>();

    public NotificationMsgPanel(@NonNull Context context) {
        super(context);
        initView();
    }

    public NotificationMsgPanel(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        initView();
    }

    public NotificationMsgPanel(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        initView();
    }

    private void initView() {
        setOrientation(VERTICAL);
        // 启用系统自带的 LayoutTransition 动画：新增/移除/位移均有动画
        LayoutTransition transition = new LayoutTransition();
        setLayoutTransition(transition);
    }

    /**
     * 注册消息移除监听器
     */
    public void addOnMsgRemovedListener(OnMsgRemovedListener listener) {
        if (listener != null && !removeListeners.contains(listener)) {
            removeListeners.add(listener);
        }
    }

    /**
     * 取消注册消息移除监听器
     */
    public void removeOnMsgRemovedListener(OnMsgRemovedListener listener) {
        removeListeners.remove(listener);
    }

    /**
     * 消息移除监听器接口
     */
    public interface OnMsgRemovedListener {
        void onMsgRemoved(long msgId);
    }

    int insertIndex = 0;

    /**
     * 新增一条消息。
     *
     * <p>若已达最大数量且存在未到时长的普通消息，则移除该普通消息以腾出位置；
     * 若已达最大数量且无普通消息可移除（全部为常驻/严重），则丢弃新消息。
     *
     * @param msg 消息
     */
    public long addMsg(@NonNull NotificationMsg msg) {
        if (msg == null) {
            return -1;
        }

        // 达到上限：尝试移除一条尚未到时长的普通消息
        if (msgList.size() >= MAX_MSG_COUNT) {
            NotificationMsg evicted = findEvictableNormalMsg();
            if (evicted == null) {
                // 全部为常驻/严重，丢弃新消息
                return -1;
            }
            removeMsg(evicted);
        }

        // 计算插入位置：找第一个 priority 小于新消息的项，插在它前面；
        // 同级时新消息追加到该级末尾（即排在已存在的同级消息下方）
        insertIndex = calcInsertIndex(msg.getLevel());

        // 确保插入索引在有效范围内：基于数据列表的大小，而不是视图数量
        insertIndex = Math.max(0, insertIndex);
        insertIndex = Math.min(insertIndex, msgList.size());

        NotificationMsgItemWidget widget = new NotificationMsgItemWidget(getContext());
        widget.bind(msg, this::removeMsg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        int margin = (int) (2 * getResources().getDisplayMetrics().density);
        lp.topMargin = margin;
        lp.bottomMargin = margin;
        widget.setLayoutParams(lp);

        msgList.add(insertIndex, msg);
        widgetMap.put(msg.getId(), widget);
        // 使用 post 确保在下一个 UI 帧添加视图，避免与正在进行的动画冲突
        post(new Runnable() {
            @Override
            public void run() {
                // 重新计算实际应该插入的位置（基于当前视图数量）
                int actualIndex = Math.min(insertIndex, getChildCount());
                addView(widget, actualIndex);
            }
        });

        // 普通消息：定时自动消失
        if (msg.getType() == NotificationMsg.MsgType.NORMAL) {
            Runnable r = () -> removeMsg(msg);
            dismissRunnables.put(msg.getId(), r);
            mainHandler.postDelayed(r, NORMAL_MSG_DURATION_MS);
        }

        return msg.getId();
    }

    /**
     * 便捷透传方法：新增一条普通常规消息（NORMAL 类型 + NORMAL 等级），
     * 显示 {@link #NORMAL_MSG_DURATION_MS} 后自动消失。
     *
     * @param text 消息文本
     * @return 消息 id，可用于后续 {@link #removeMsg(long)}；丢消息时返回 -1
     */
    public long addNormalMsg(@NonNull CharSequence text) {
        if (TextUtils.isEmpty(text)) {
            return -1;
        }
        return addMsg(new NotificationMsg.Builder()
                .text(text)
                .type(NotificationMsg.MsgType.NORMAL)
                .level(NotificationMsg.DangerLevel.NORMAL)
                .build());
    }

    public void removeMsg(long msgId) {
        NotificationMsgItemWidget widget = widgetMap.remove(msgId);
        if (widget == null) {
            return;
        }
        NotificationMsg toRemove = widget.getMsg();
        if (toRemove != null) {
            msgList.remove(toRemove);
        }
        removeView(widget);
        Runnable r = dismissRunnables.remove(msgId);
        if (r != null) {
            mainHandler.removeCallbacks(r);
        }
        // 触发移除监听
        for (OnMsgRemovedListener listener : removeListeners) {
            try {
                listener.onMsgRemoved(msgId);
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }

    /**
     * 移除一条消息（带动画）。
     */
    public void removeMsg(@NonNull NotificationMsg msg) {
        if (msg == null) {
            return;
        }
        NotificationMsgItemWidget widget = widgetMap.remove(msg.getId());
        if (widget != null) {
            // 先更新数据列表，再移除视图
            msgList.remove(msg);
            removeView(widget);
        }
        // 取消可能存在的自动消失任务
        Runnable r = dismissRunnables.remove(msg.getId());
        if (r != null) {
            mainHandler.removeCallbacks(r);
        }
        // 触发移除监听
        for (OnMsgRemovedListener listener : removeListeners) {
            try {
                listener.onMsgRemoved(msg.getId());
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }

    /**
     * 清空所有消息。
     */
    public void clearAll() {
        // 取消所有定时任务
        for (Runnable r : dismissRunnables.values()) {
            mainHandler.removeCallbacks(r);
        }
        dismissRunnables.clear();
        widgetMap.clear();
        msgList.clear();
        removeAllViews();
    }

    /**
     * 当前显示的消息数量。
     */
    public int getMsgCount() {
        return msgList.size();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        // 防止泄漏：清除所有待执行的自动消失任务
        for (Runnable r : dismissRunnables.values()) {
            mainHandler.removeCallbacks(r);
        }
    }

    /**
     * 从末尾向前查找最近插入的、尚未到显示时长的普通消息。
     */
    private NotificationMsg findEvictableNormalMsg() {
        // 从后往前找最近插入的 NORMAL 消息
        for (int i = msgList.size() - 1; i >= 0; i--) {
            NotificationMsg m = msgList.get(i);
            if (m.getType() == NotificationMsg.MsgType.NORMAL) {
                return m;
            }
        }
        return null;
    }

    /**
     * 计算新消息应插入的位置：危险等级越高越靠上；同级新消息追加到该级末尾。
     */
    private int calcInsertIndex(NotificationMsg.DangerLevel level) {
        int newPriority = level == null ? 0 : level.getPriority();
        for (int i = 0; i < msgList.size(); i++) {
            NotificationMsg existing = msgList.get(i);
            int existPriority = existing.getLevel() == null ? 0 : existing.getLevel().getPriority();
            if (existPriority < newPriority) {
                return i;
            }
        }
        return msgList.size();
    }
}
