package com.airia.drone.payload.data;

public class PlReqFileControl {
    /**
     * 树障报告
     */
    public static final int FILE_TYPE_REPORT = 1;
    /**
     * 点云文件
     */
    public static final int FILE_TYPE_POINT_CLOUD = 2;
    /**
     * 日志文件
     */
    public static final int FILE_TYPE_LOG = 3;
    /**
     * 报告、点云文件压缩包
     */
    public static final int FILE_TYPE_AAR = 4;
    
    public static final int FILE_TYPE_DANGER_POINT = 5;
    
    public static final int FILE_TYPE_MARK_POINT_CLOUD = 6;
    

    public static final int CMD_START_DOWNLOAD = 1;
    public static final int CMD_STOP_DOWNLOAD = 2;
    public static final int CMD_STAT_UPLOAD = 3;
    public static final int CMD_STOP_UPLOAD = 4;
    public static final int CMD_DELETE = 5;

    public static final int FILE_TYPE_POINT_CLOUD_MCP = 0;
    public static final int FILE_TYPE_POINT_CLOUD_PCD = 1;
    public static final int FILE_TYPE_POINT_CLOUD_LAS = 2;

    //  文件名（包含后缀）
    private String filename;
    //  文件类型：1-树障分析报告；2-点云文件；3. 缺陷图片；4-其他
    private Integer type;
    //  命令类型：1-申请下载；2-停止下载；3-申请上传；4-停止上传；5-删除文件；
    private Integer cmd;
    // 树障分析报告：树障距离阈值；停止命令：任务标识
    private Integer param;

    public PlReqFileControl() {}

    public String getFilename() {
        return filename;
    }

    public void setFilename(String filename) {
        this.filename = filename;
    }

    public Integer getType() {
        return type;
    }

    public void setType(Integer type) {
        this.type = type;
    }

    public Integer getCmd() {
        return cmd;
    }

    public void setCmd(Integer cmd) {
        this.cmd = cmd;
    }

    public Integer getParam() {
        return param;
    }

    public void setParam(Integer param) {
        this.param = param;
    }

    @Override
    public String toString() {
        return "PlReqFileControl{" +
                "filename='" + filename + '\'' +
                ", type=" + type +
                ", cmd=" + cmd +
                ", param=" + param +
                '}';
    }
}
