package com.airia.drone.payload.data;

public enum AiriaCMDType {

    /**
     * app自身使用
     */
    CMD_0(new byte[]{0x00, 0x00}, 0, "雷达连接失败"),
    CMD_1(new byte[]{0x00, 0x01}, 1, "雷达连接成功"),

    /**
     * 盒子通信接口
     * 树障: <a href="https://alidocs.dingtalk.com/i/nodes/KGZLxjv9VGApeGdNc9egNQgl86EDybno?utm_scene=team_space">树障指令文档</a>
     */
    CMD_30(new byte[]{0x00, 0x1E}, 30, "机载设备信息查询"),
    CMD_31(new byte[]{0x00, 0x1F}, 31, "开发者模式开关"),
    CMD_50(new byte[]{0x00, 0x32}, 50, "第三方RTK数据交换"),

    CMD_100(new byte[]{0x00, 0x64}, 100, "杆塔检测开关"),
    CMD_101(new byte[]{0x00, 0x65}, 101, "杆头信息推送"),
    CMD_103(new byte[]{0x00, 0x67}, 103, "Obs检测开关"),
    CMD_104(new byte[]{0x00, 0x68}, 104, "导线信息开关"),
    CMD_105(new byte[]{0x00, 0x69}, 105, "导线信息推送"),

    CMD_200(new byte[]{0x00, (byte) 0xC8}, 200, "障碍物信息查询"),
    CMD_201(new byte[]{0x00, (byte) 0xC9}, 201, "文件传输控制"),
    CMD_202(new byte[]{0x00, (byte) 0xCA}, 202, "文件数据传输"),
    CMD_203(new byte[]{0x00, (byte) 0xCB}, 203, "获取报告列表"),

    CMD_300(new byte[]{0x01, (byte) 0x2C}, 300, "路径安全查询"),

    CMD_401(new byte[]{0x01, (byte) 0x91}, 401, "状态数据上报"),

    CMD_501(new byte[]{0x01, (byte) 0xF5}, 501, "航线上传"),
    CMD_502(new byte[]{0x01, (byte) 0xF6}, 502, "航线控制"),

    CMD_700(new byte[]{0x02, (byte) 0xBC}, 700, "功能开关(废弃)"),
    CMD_701(new byte[]{0x02, (byte) 0xBD}, 701, "开始录点(废弃)"),
    CMD_702(new byte[]{0x02, (byte) 0xBE}, 702, "结束录点(废弃)"),
    CMD_703(new byte[]{0x02, (byte) 0xBF}, 703, "建模开关"),
    CMD_704(new byte[]{0x02, (byte) 0xC0}, 704, "bag开关"),
    CMD_705(new byte[]{0x02, (byte) 0xC1}, 705, "提取导线"),

    CMD_800(new byte[]{0x03, (byte) 0x20}, 800, "点云广播开关"),
    CMD_801(new byte[]{0x03, (byte) 0x21}, 801, "点云广播"),

    CMD_901(new byte[]{0x03, (byte) 0x85}, 901, "日志-线路列表"),
    CMD_902(new byte[]{0x03, (byte) 0x86}, 902, "日志-杆塔列表"),
    CMD_1000(new byte[]{0x03, (byte) 0xE8}, 1000, "盒子飞行控制"),

    CMD_UNKOWN(null, -1, "未知");


    public static AiriaCMDType getCMDType(int CMDId) {
        for (AiriaCMDType cmdType : AiriaCMDType.values()) {
            if (cmdType.CMDId == CMDId) {
                return cmdType;
            }
        }
        return CMD_UNKOWN;
    }

    public static boolean byteCmd(int cmd) {
        return (cmd == 700);
    }

    public static boolean unImportantCmd(int cmd) {
        return (cmd == 50);
    }

    public static boolean syncCmd(int cmd) {
        return (cmd == 30 ||
                cmd == 100 || cmd == 101 || cmd == 103 || cmd == 104 ||
                cmd == 203 || cmd == 201 ||
                cmd == 300 ||
                cmd == 703 || cmd == 704 ||
                cmd == 800 ||
                cmd == 901 || cmd == 902 || cmd == 1000);
    }

    public static boolean needRetrySendCmd(int cmd) {
        return (cmd == 100 || cmd == 101 || cmd == 104 || cmd == -1);
    }

    public byte[] CMDType;

    public int CMDId;

    public String CMDDescription;

    AiriaCMDType(byte[] CMDType, int CMDId, String CMDDescription) {
        this.CMDType = CMDType;
        this.CMDId = CMDId;
        this.CMDDescription = CMDDescription;
    }

}
