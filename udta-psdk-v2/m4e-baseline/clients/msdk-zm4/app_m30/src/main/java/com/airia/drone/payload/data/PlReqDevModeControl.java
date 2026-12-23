package com.airia.drone.payload.data;

public class PlReqDevModeControl {
    public static final int CMD_OPEN = 0;
    public static final int CMD_CLOSE = 1;

    private int cmd;
    private String token;

    public PlReqDevModeControl() {}

    public static PlReqDevModeControl build(int cmd, String token) {
        PlReqDevModeControl item = new PlReqDevModeControl();
        item.setCmd(cmd);
        item.setToken(token);
        return item;
    }

    public int getCmd() {
        return cmd;
    }

    public void setCmd(int cmd) {
        this.cmd = cmd;
    }

    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
    }

    @Override
    public String toString() {
        return "PlReqDevModeControl{" +
                "cmd=" + cmd +
                ", token='" + token + '\'' +
                '}';
    }
}