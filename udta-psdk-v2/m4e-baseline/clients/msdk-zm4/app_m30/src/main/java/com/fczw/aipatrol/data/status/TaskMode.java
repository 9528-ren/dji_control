package com.fczw.aipatrol.data.status;

public enum TaskMode {
    TASK_MODE_WP(1, "可见光精细化巡检"),

    TASK_MODE_WP_TONG_DAO(2, "通道巡检"),

    TASK_MODE_WP_INFRA(3, "红外巡检"),

    TASK_MODE_AI_NAV(4, "自适应巡检"),

    TASK_MODE_POINT_RECORDER(5, "智能采点"),

    TASK_MODE_WP_SPECIAL(6, "特殊巡检"),
    TASK_MODE_ELIMINATE_DEFECTS(7, "消缺任务"),
    TASK_MODE_CYCLE(8, "定期巡检"),
    TASK_MODE_FAULT(9, "故障巡检"),
    TASK_MODE_AUDIT_CHECK(10, "监察性巡视"),
    TASK_MODE_PROJECT(11, "工程验收"),
    TASK_MODE_DISCOVERY(12, "勘察计划"),
    TASK_MODE_TREE_OBSTACLE_INSPECTION(15, "树障巡检");

    public int mode;
    public String description;

    TaskMode(int mode, String description) {
        this.mode = mode;
        this.description = description;
    }

    public static boolean isAITask(int taskMode) {
        boolean isAI = false;
        if (taskMode == TASK_MODE_AI_NAV.mode /*|| taskMode == TASK_MODE_SPECIAL_INSPECTION.mode*/ || taskMode == TASK_MODE_ELIMINATE_DEFECTS.mode
                || taskMode == TASK_MODE_CYCLE.mode || taskMode == TASK_MODE_FAULT.mode || taskMode == TASK_MODE_AUDIT_CHECK.mode
                || taskMode == TASK_MODE_PROJECT.mode || taskMode == TASK_MODE_DISCOVERY.mode) {
            isAI = true;
        }
        return isAI;
    }

    public static String getModeDescription(int taskMode) {
        String modeDescription = "";
        for (TaskMode taskModeEnum : TaskMode.values()) {
            if (taskModeEnum.mode == taskMode) {
                modeDescription = taskModeEnum.description;
                break;
            }
        }
        return modeDescription;
    }

    public static boolean isWayPointTask(int taskMode) {
        boolean isWayPoint = false;
        if (taskMode == TASK_MODE_WP.mode || taskMode == TASK_MODE_WP_TONG_DAO.mode || taskMode == TASK_MODE_WP_INFRA.mode
                || taskMode == TASK_MODE_WP_SPECIAL.mode) {
            isWayPoint = true;
        }
        return isWayPoint;
    }
}
