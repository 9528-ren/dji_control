package com.airia.drone.callback;

import com.fczw.aipatrol.data.TaskDataBean;

public interface TaskDataCallback {

    void downloadProgress(int downloadedCount, int totalCount);

    void downloadSpeed(float size, float downloadSpeed);

    void uploadProgress(int uploadedCount, int totalCount);

    void onSingleFileDownload(String mediaName, String mediaFolderPath);

    void onSingleFileDownloadWithTaskData(String mediaName, String mediaFolderPath, TaskDataBean taskDataBean);
}
