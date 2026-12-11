package com.airia.drone.payload.data;

public class PlError {
    public static final int CODE_UNKNOWN = -1;

    public static final int CODE_SUC = 10000;
    public static final int CODE_NOT_INIT = 10001;
    public static final int CODE_NOT_CONNECT = 10002;
    public static final int CODE_DJI_ERROR = 20000;

    public static final PlError SUC = new PlError(CODE_SUC, "成功");
    public static final PlError NOT_INIT = new PlError(CODE_NOT_INIT, "未初始化");
    public static final PlError NOT_CONNECT = new PlError(CODE_NOT_CONNECT, "未连接");
    public static final PlError UNKNOWN = new PlError(CODE_UNKNOWN, "未知错误");

    private int code;
    private String description;

    private PlError(int code, String description) {
        this.code = code;
        this.description = description;
    }

    public static PlError buildDjiError(String description) {
        return new PlError(CODE_DJI_ERROR, description);
    }

    public static PlError build(int code, String description) {
        return new PlError(code, description);
    }

    public int getCode() {
        return code;
    }

    public void setCode(int code) {
        this.code = code;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    @Override
    public String toString() {
        return "PlError{" +
                "code=" + code +
                ", description='" + description + '\'' +
                '}';
    }
}
