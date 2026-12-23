package com.fczw.aipatrol.data;

public class ResponseTResult<T> {


    /**
     * code : 200
     * err : false
     * msg : OK
     * data : {"worker_name":"作业人员","worker_avatar":"作业人员头像URL","org_name":"单位组织名称","auth_token":"授权token"}
     */

    private int code;
    private boolean err;
    private String msg;

    private T data;

    public int getCode() {
        return code;
    }

    public void setCode(int code) {
        this.code = code;
    }

    public boolean isErr() {
        return err;
    }

    public void setErr(boolean err) {
        this.err = err;
    }

    public String getMsg() {
        return msg;
    }

    public void setMsg(String msg) {
        this.msg = msg;
    }

    public T getData() {
        return data;
    }

    public void setData(T data) {
        this.data = data;
    }

    public static class LineTowerBean {
        private long id;
        private String tower_no;

        public String getTower_no() {
            return tower_no;
        }

        public void setTower_no(String tower_no) {
            this.tower_no = tower_no;
        }

        public long getId() {
            return id;
        }

        public void setId(long id) {
            this.id = id;
        }

    }

    public static class TaskBean {
        private String task_no;
        private String media_bucket;

        public String getTask_no() {
            return task_no;
        }

        public void setTask_no(String task_no) {
            this.task_no = task_no;
        }

        public String getMedia_bucket() {
            return media_bucket;
        }

        public void setMedia_bucket(String media_bucket) {
            this.media_bucket = media_bucket;
        }

    }

    public static class StreamBean {
        /**
         * 视频推流地址（为空表示停止推流）
         */
        private String stream_addr;
        /**
         * 手机推流地址（为空表示停止推流）
         */
        private String stream_phone_addr;
        /**
         * 是否启用压缩，二进制位表示：0000 - 关；0001 - 视频流启用；0010 - 手机屏幕流启用；0011 - 同时启用
         */
        private int stream_zip;
        /**
         * 推流开关，二进制位表示：0000 - 关；0001 - 开启视频流；0010 - 开启手机屏幕流；0011 - 同时开启
         */
        private int stream_switch;

        public String getStream_addr() {
            return stream_addr;
        }

        public void setStream_addr(String stream_addr) {
            this.stream_addr = stream_addr;
        }

        public String getStream_phone_addr() {
            return stream_phone_addr;
        }

        public void setStream_phone_addr(String stream_phone_addr) {
            this.stream_phone_addr = stream_phone_addr;
        }

        public int getStream_zip() {
            return stream_zip;
        }

        public void setStream_zip(int stream_zip) {
            this.stream_zip = stream_zip;
        }

        public int getStream_switch() {
            return stream_switch;
        }

        public void setStream_switch(int stream_switch) {
            this.stream_switch = stream_switch;
        }
    }
}
