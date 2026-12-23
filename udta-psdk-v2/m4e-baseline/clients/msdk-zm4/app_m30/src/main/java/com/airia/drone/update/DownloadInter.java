package com.airia.drone.update;

public interface DownloadInter {
    void fail();

    void progress(int progress, long fileLength);

    void success();

    void start();
}
