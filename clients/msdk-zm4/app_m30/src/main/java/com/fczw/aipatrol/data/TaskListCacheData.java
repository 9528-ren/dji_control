package com.fczw.aipatrol.data;

import com.fczw.aipatrol.data.TaskInfo;

import java.util.List;

public class TaskListCacheData {
    public String userName;
    public List<TaskInfo> taskInfos;

    public TaskListCacheData(String userName, List<TaskInfo> taskInfos) {
        this.userName = userName;
        this.taskInfos = taskInfos;
    }
}
