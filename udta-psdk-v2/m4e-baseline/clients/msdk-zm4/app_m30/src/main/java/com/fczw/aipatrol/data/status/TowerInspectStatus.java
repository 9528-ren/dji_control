package com.fczw.aipatrol.data.status;

public enum TowerInspectStatus {
    /**
     * 杆塔巡检状态：
     * 1 - 未巡检或采集；
     * 2 - 正在巡检或采集中；
     * 3 - 已经巡检或采集完；
     * 4 - 未选择杆塔；
     */
    TOWER_NOT_INSPECT(1, "未巡检或采集"),
    TOWER_INSPECTING(2, "正在巡检或采集中"),
    TOWER_INSPECTED(3, "已经巡检或采集完"),
    TOWER_NOT_SELECT(4, "未选择杆塔");

    public int status;
    public String description;

    TowerInspectStatus(int status, String description) {
        this.status = status;
        this.description = description;
    }
}
