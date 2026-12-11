package com.airia.drone.payload.data;

import java.util.List;

public class PlReqFuncSwitch1 {
    /**
     * 1、杆头检测
     * 2、包络线
     * 3、路径搜索
     * 4、slam算法
     * 5、导线检测
     * 6、bag录制
     */
    public static final int FUNC_INVALID = -1;
    public static final int FUNC_TOWER_DETECT = 1;
    public static final int FUNC_OBS = 2;
    public static final int FUNC_PATH_SAFETY = 3;
    public static final int FUNC_SLAM = 4;
    public static final int FUNC_CHANNEL_DETECT = 5;
    public static final int FUNC_BAG_RECORD = 6;

    public static final int STATUS_INVALID = -1;
    public static final int STATUS_DISABLE = 0;
    public static final int STATUS_ENABLE = 1;

    private List<PlReqFuncSwitch1Item> funcSwitchList;

    public PlReqFuncSwitch1() {}

    public List<PlReqFuncSwitch1Item> getFuncSwitchList() {
        return funcSwitchList;
    }

    public void setFuncSwitchList(List<PlReqFuncSwitch1Item> funcSwitchList) {
        this.funcSwitchList = funcSwitchList;
    }

    @Override
    public String toString() {
        return "PlReqFuncSwitch1{" +
                "funcSwitchList=" + funcSwitchList +
                '}';
    }


    public static class PlReqFuncSwitch1Item {
        private int type = FUNC_INVALID;
        private int status = STATUS_INVALID;
        private String s_param;

        public PlReqFuncSwitch1Item() {}

        public void setType(int type) {
            this.type = type;
        }

        public int getType() {
            return type;
        }

        public void setStatus(int status) {
            this.status = status;
        }

        public int getStatus() {
            return status;
        }

        public void setS_param(String s_param) {
            this.s_param = s_param;
        }

        public String getS_param() {
            return s_param;
        }

        @Override
        public String toString() {
            return "PlReqFuncSwitch1Item{" +
                    "type=" + type +
                    ", status=" + status +
                    ", s_param='" + s_param + '\'' +
                    '}';
        }
    }
}
