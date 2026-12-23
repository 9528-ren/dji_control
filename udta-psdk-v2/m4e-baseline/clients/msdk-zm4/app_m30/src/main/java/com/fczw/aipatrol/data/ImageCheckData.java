package com.fczw.aipatrol.data;

public class ImageCheckData {

    private long task_id;

    private String file_name;

    private String file_md5;

    public ImageCheckData(long task_id, String file_name, String file_md5) {
        this.task_id = task_id;
        this.file_name = file_name;
        this.file_md5 = file_md5;
    }

    public String getFile_md5() {
        return file_md5;
    }

    public void setFile_md5(String file_md5) {
        this.file_md5 = file_md5;
    }

    public String getFile_name() {
        return file_name;
    }

    public void setFile_name(String file_name) {
        this.file_name = file_name;
    }

    public long getTask_id() {
        return task_id;
    }

    public void setTask_id(int task_id) {
        this.task_id = task_id;
    }
}
