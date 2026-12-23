package com.airia.drone.callback;

public interface DroneConnectCallback {
    void onProductConnected();
    void onProductDisconnected();
    void onRegisterError(String error);
    void onRegisterSucceed();
}
