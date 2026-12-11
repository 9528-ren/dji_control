package com.fczw.aipatrol.autopilot;

public enum TowerType {
//    zhi_xian_gang_guan_ta("直线钢管塔", false),
//    zhuan_jiao_gang_guan_ta("转角钢管塔", true),

    zhi_xian_jiao_gang_ta(1, "直线角钢塔", false),
    nai_zhang_jiao_gang_ta(2, "耐张角钢塔", true),
    zhi_xian_ta(1, "直线塔", false),
    nai_zhang_ta(2, "耐张塔", true),
    zhuan_jiao_ta(3, "转角塔", true);

    public String chineseName;
    public boolean needMakeMoveSafe;
    public int towerType = 0;

    private TowerType(int towerType, String chineseName, boolean needMakeMoveSafe) {
        this.towerType = towerType;
        this.chineseName = chineseName;
        this.needMakeMoveSafe = needMakeMoveSafe;
    }
}
