package com.airia.drone.payload.data;

public class PlRespFileControl {
    //  文件名
    private String filename;
    //  任务标识：用于后续文件传输中唯一标识；
    private Integer task_code;
    //  错误码：0-成功；1-文件不存在；2-任务不存在；3-任务重复
    //错误码：
    // 0 - 成功
    // 1 - 请求参数错误（JSON解析失败、字段缺失、文件名格式无效）
    // 2 - 文件/目录不存在（段名无法匹配到patrol目录）
    // 3 - PDF生成失败（包含wire.pcd但生成失败）
    // 4 - 缺少导线数据（wire.pcd缺失，无法分析危险点）
    // 5 - 点云文件转换失败（PCD→LAS/MCP）
    // 6 - ZIP打包失败（机载日志）
    // 7 - 有线链路未连接（请接入USB）
    // 8 - 文件I/O错误（文件推送失败、路径获取失败）
    // 9 - 删除失败（对应201删除指令）
    private Integer err_code;

    public PlRespFileControl() {}

    public String getFilename() {
        return filename;
    }

    public void setFilename(String filename) {
        this.filename = filename;
    }

    public Integer getTask_code() {
        return task_code;
    }

    public void setTask_code(Integer task_code) {
        this.task_code = task_code;
    }

    public Integer getErr_code() {
        return err_code;
    }

    public void setErr_code(Integer err_code) {
        this.err_code = err_code;
    }

    @Override
    public String toString() {
        return "PlRespFileControl{" +
                "filename='" + filename + '\'' +
                ", task_code=" + task_code +
                ", err_code=" + err_code +
                '}';
    }
}
