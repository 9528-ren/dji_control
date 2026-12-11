package com.fczw.aipatrol.data.status;

public enum SceneMode {
    /**
     * 任务模式：1 - 精细巡检；2 - 航线踩点；3 - AI自主巡检；4-通道巡检;5-特殊巡检
     */
    SCENE_MODE_SD(1, "输电"),
    SCENE_MODE_PD(2, "配电"),
    SCENE_MODE_JJ(3, "基建");

    public int sceneId;
    public String description;

    SceneMode(int sceneId, String description) {
        this.sceneId = sceneId;
        this.description = description;
    }
}
