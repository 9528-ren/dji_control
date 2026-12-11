package com.fczw.aipatrol.autopilot.shudian.kuaixun.data;

public enum TargetType {
    TARGET_TYPE_DI_XIAN(1, "地线"),
    TARGET_TYPE_HORIZON(2, "横向拍照"),
    TARGET_TYPE_VERTICAL(3, "竖向拍照"),
    TARGET_TYPE_VERTICAL_Insulator(4, "竖向绝缘子"),
    TARGET_TYPE_OTHER(5, "其他部件"),
    ;

    public int type;
    public String description;

    TargetType(int type, String description) {
        this.type = type;
        this.description = description;
    }
}
