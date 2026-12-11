package com.fczw.aipatrol.autopilot.shudian.kuaixun.data;

public enum TowerLocationType {
    TOWER_LOCATION_TYPE_START(1, "起始塔"),
    TOWER_LOCATION_TYPE_END(2, "终端塔"),
    TOWER_LOCATION_TYPE_MIDDLE(3, "中间塔");

    public int type;
    public String description;

    TowerLocationType(int type, String description) {
        this.type = type;
        this.description = description;
    }
}
