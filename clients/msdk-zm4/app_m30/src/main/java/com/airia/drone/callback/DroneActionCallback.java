package com.airia.drone.callback;

public interface DroneActionCallback {
    void motorStart();

    void motorOff();

    void onCB1Down();

    void onCB2Down();

    void onCB3Down();

    void onPhotoVideoSwitch();

}
