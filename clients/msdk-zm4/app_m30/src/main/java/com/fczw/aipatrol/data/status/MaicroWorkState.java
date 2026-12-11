package com.fczw.aipatrol.data.status;

public enum MaicroWorkState {
    /**
     * 刷新任务按钮状态
     * <p>
     * 0 --- 点击执行任务开始
     * 1 --- 点击执行任务结束
     * 2 --- 点击执行返回首页
     * 3 --- 无任务时进入飞控不在任何流程的状态
     * 4 --- 航点模式点击暂停飞行，采点模式点位全采时点击结束当前杆塔采点，自适应巡检时点击结束当前巡检架次
     * 5 --- 航点模式点击继续飞行，采点模式点位全采时点击继续采下一基杆塔，，自适应巡检时点击开始下次巡检架次
     * 6 --- 地图选塔飞行
     */
    MAICRO_WORK_STATE_IDLE(0, "点击执行任务开始"),
    MAICRO_WORK_STATE_FINISH(1, "点击执行任务结束"),
    MAICRO_WORK_STATE_BACK(2, "点击执行返回首页"),
    MAICRO_WORK_STATE_DISABLE(3, "无任务时进入飞控不在任何流程的状态"),
    MAICRO_WORK_STATE_TO_PAUSE(4, "航点模式点击暂停飞行，采点模式点位全采时点击结束当前杆塔采点，自适应巡检时点击结束当前巡检架次"),
    MAICRO_WORK_STATE_TO_RESTART(5, "航点模式点击继续飞行，采点模式点位全采时点击继续采下一基杆塔，，自适应巡检时点击开始下次巡检架次"),
    MAICRO_WORK_STATE_MAP(6, "地图选塔飞行");

    public int state;
    public String description;

    MaicroWorkState(int state, String description) {
        this.state = state;
        this.description = description;
    }
}
