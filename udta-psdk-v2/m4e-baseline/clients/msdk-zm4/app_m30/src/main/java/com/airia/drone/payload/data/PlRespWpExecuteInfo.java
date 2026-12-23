package com.airia.drone.payload.data;

/*
格式形如：
{
    // 通知类型：执行状态(0)，到达航点（1），执行动作(2)；
    "type": 0,
    // type=0时: 航线已开始(0)，航线被暂停(1)，航线被恢复(2)，航线执行结束(3)，航线异常中断（4），返航(5)；
    // type=1时: 航点序号，例"1"；
    // type=2时: 航点序号+动作序号，逗号分隔，例“1,2”；
    "param": "", 
    // 扩展内容，例如，航线异常中断，此处可填写中断原因
    "extra": ""
}*/
public class PlRespWpExecuteInfo {
    public static final int TYPE_WP_EXECUTE_STATUS = 0;
    public static final int TYPE_ARRIVE_POINT = 1;
    public static final int TYPE_EXECUTE_ACTION = 2;

    public static final int WP_EXECUTE_STATUS_START = 0;
    public static final int WP_EXECUTE_STATUS_PAUSE = 1;
    public static final int WP_EXECUTE_STATUS_RESUME = 2;
    public static final int WP_EXECUTE_STATUS_END = 3;
    public static final int WP_EXECUTE_STATUS_ABORT = 4;
    public static final int WP_EXECUTE_STATUS_GO_HOME = 5;

    private Integer type;
    private Integer param;
    private String extra;

    public PlRespWpExecuteInfo() {}

    public Integer getType() {
        return type;
    }

    public Integer getParam() {
        return param;
    }

    public String getExtra() {
        return extra;
    }

    public void setType(Integer type) {
        this.type = type;
    }

    public void setParam(Integer param) {
        this.param = param;
    }

    public void setExtra(String extra) {
        this.extra = extra;
    }

    @Override
    public String toString() {
        return "PlRespWpExecuteInfo{" +
                "type=" + type +
                ", param=" + param +
                ", extra='" + extra + '\'' +
                '}';
    }
    
}