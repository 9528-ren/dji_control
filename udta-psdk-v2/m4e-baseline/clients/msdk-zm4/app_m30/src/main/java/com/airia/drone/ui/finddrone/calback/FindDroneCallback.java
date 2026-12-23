package com.airia.drone.ui.finddrone.calback;

import com.amap.api.maps.model.LatLng;

public interface FindDroneCallback {

    LatLng getRemoteLocation();

    void updateDroneLocation(LatLng aircarftLocation);

    void updateRemoteLocation(LatLng remoteLocation);
}
