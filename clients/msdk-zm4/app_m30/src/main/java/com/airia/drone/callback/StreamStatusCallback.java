package com.airia.drone.callback;

public interface StreamStatusCallback {
    void onStreamChange(String stream_addr, String stream_phone_addr, int stream_zip, int stream_switch);
}
