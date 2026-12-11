package com.fczw.aipatrol.autopilot.shudian.kuaixun.data;

public enum RectifyType {
    RECTIFY_TYPE_YAW(1, "横向纠偏"),
    RECTIFY_TYPE_PITCH(2, "竖向纠偏"),
    RECTIFY_TYPE_PITCH_YAW(3, "全向纠偏");

    public int type;
    public String description;

    RectifyType(int type, String description) {
        this.type = type;
        this.description = description;
    }
}
