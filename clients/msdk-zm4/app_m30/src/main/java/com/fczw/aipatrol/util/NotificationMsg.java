package com.fczw.aipatrol.util;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 通知消息数据模型。
 *
 * <p>消息类型 {@link MsgType}：
 * <ul>
 *   <li>{@link MsgType#NORMAL} —— 普通消息，显示一段时间后自动消失；</li>
 *   <li>{@link MsgType#PERSISTENT} —— 常驻消息，一直显示，允许用户手动关掉。</li>
 * </ul>
 *
 * <p>危险等级 {@link DangerLevel}（等级越高显示越靠上）：
 * <ul>
 *   <li>{@link DangerLevel#NORMAL} —— 常规，灰底白字；</li>
 *   <li>{@link DangerLevel#WARNING} —— 告警，橙底白字；</li>
 *   <li>{@link DangerLevel#SEVERE} —— 严重，红底白字。</li>
 * </ul>
 */
public class NotificationMsg {

    /** 消息类型 */
    public enum MsgType {
        /** 普通消息：显示一段时间后自动消失 */
        NORMAL,
        /** 常驻消息：一直显示，允许用户手动关掉 */
        PERSISTENT
    }

    /** 危险等级，priority 越大显示越靠上 */
    public enum DangerLevel {
        /** 常规：灰底白字 */
        NORMAL(0),
        /** 告警：橙底白字 */
        WARNING(1),
        /** 严重：红底白字 */
        SEVERE(2);

        private final int priority;

        DangerLevel(int priority) {
            this.priority = priority;
        }

        public int getPriority() {
            return priority;
        }
    }

    private static final AtomicLong ID_GEN = new AtomicLong(0);

    private final long id;
    private final CharSequence text;
    private final MsgType type;
    private final DangerLevel level;
    private final long addTimeMs;

    private NotificationMsg(Builder b) {
        this.id = ID_GEN.incrementAndGet();
        this.text = b.text;
        this.type = b.type;
        this.level = b.level;
        this.addTimeMs = System.currentTimeMillis();
    }

    public long getId() {
        return id;
    }

    public CharSequence getText() {
        return text;
    }

    public MsgType getType() {
        return type;
    }

    public DangerLevel getLevel() {
        return level;
    }

    public long getAddTimeMs() {
        return addTimeMs;
    }

    public boolean isPersistent() {
        return type == MsgType.PERSISTENT;
    }

    @Override
    public boolean equals(Object o) {
        if (o == null || getClass() != o.getClass()) return false;
        NotificationMsg that = (NotificationMsg) o;
        return id == that.id;
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(id);
    }

    /** Builder */
    public static class Builder {
        private CharSequence text;
        private MsgType type = MsgType.NORMAL;
        private DangerLevel level = DangerLevel.NORMAL;

        public Builder text(CharSequence text) {
            this.text = text;
            return this;
        }

        public Builder type(MsgType type) {
            this.type = type;
            return this;
        }

        public Builder level(DangerLevel level) {
            this.level = level;
            return this;
        }

        public NotificationMsg build() {
            if (text == null) {
                throw new IllegalArgumentException("text must not be null");
            }
            if (type == null) {
                type = MsgType.NORMAL;
            }
            if (level == null) {
                level = DangerLevel.NORMAL;
            }
            return new NotificationMsg(this);
        }
    }
}
