package com.airia.drone.data;

import dji.sdk.keyvalue.value.camera.CameraStorageInfo;
import dji.sdk.keyvalue.value.camera.CameraStorageLocation;

public class AiriaCameraStorage {
    public CameraStorageLocation storageLocation;
    public int totalSpace;
    public int remainingSpace;
    public long availableCaptureCount;
    public int availableRecordingTime;

}
