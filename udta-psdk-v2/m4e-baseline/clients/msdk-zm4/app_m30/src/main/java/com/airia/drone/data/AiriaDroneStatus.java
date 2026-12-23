package com.airia.drone.data;

import androidx.annotation.NonNull;
import com.airia.drone.core.AiriaFlightController;
import com.fczw.aipatrol.autopilot.AiProvider;
import com.fczw.aipatrol.autopilot.peiwang.PeiWangNavHandler;
import com.fczw.aipatrol.util.GsonUtil;
import com.fczw.aipatrol.util.LocationUtils;
import com.fczw.aipatrol.util.ToastUtils;
import com.fczw.aipatrol.wp.WayPointKit;
import com.tencent.mars.xlog.Log;
import dji.sdk.keyvalue.value.airlink.FrequencyInterferenceInfo;
import dji.sdk.keyvalue.value.airlink.WlmDongleWorkState;
import dji.sdk.keyvalue.value.camera.CameraAperture;
import dji.sdk.keyvalue.value.camera.CameraExposureCompensation;
import dji.sdk.keyvalue.value.camera.CameraExposureSettings;
import dji.sdk.keyvalue.value.camera.CameraFocusMode;
import dji.sdk.keyvalue.value.camera.CameraFocusState;
import dji.sdk.keyvalue.value.camera.CameraMeteringMode;
import dji.sdk.keyvalue.value.camera.CameraMode;
import dji.sdk.keyvalue.value.camera.CameraShutterSpeed;
import dji.sdk.keyvalue.value.camera.CameraStorageInfo;
import dji.sdk.keyvalue.value.camera.CameraStorageLocation;
import dji.sdk.keyvalue.value.camera.CameraStorageState;
import dji.sdk.keyvalue.value.camera.CameraType;
import dji.sdk.keyvalue.value.camera.CameraVideoStreamSourceType;
import dji.sdk.keyvalue.value.camera.GeneratedMediaFileInfo;
import dji.sdk.keyvalue.value.camera.LaserMeasureInformation;
import dji.sdk.keyvalue.value.camera.SDCardLoadState;
import dji.sdk.keyvalue.value.common.Attitude;
import dji.sdk.keyvalue.value.common.LocationCoordinate2D;
import dji.sdk.keyvalue.value.common.LocationCoordinate3D;
import dji.sdk.keyvalue.value.common.Velocity3D;
import dji.sdk.keyvalue.value.flightcontroller.CompassCalibrationState;
import dji.sdk.keyvalue.value.flightcontroller.FCFlightMode;
import dji.sdk.keyvalue.value.flightcontroller.FlightControlAuthority;
import dji.sdk.keyvalue.value.flightcontroller.FlightControlAuthorityChangeReason;
import dji.sdk.keyvalue.value.flightcontroller.GoHomeState;
import dji.sdk.keyvalue.value.flightcontroller.RemoteControllerFlightMode;
import dji.sdk.keyvalue.value.gimbal.GimbalMode;
import dji.sdk.keyvalue.value.product.ProductType;
import dji.sdk.keyvalue.value.remotecontroller.RCFlightModeSwitch;
import dji.sdk.keyvalue.value.remotecontroller.RcSoftSwitchMode;
import dji.sdk.keyvalue.value.rtkbasestation.RTKServiceState;
import dji.sdk.keyvalue.value.rtkmobilestation.RTKPositioningSolution;
import dji.sdk.keyvalue.value.rtkmobilestation.RTKTakeoffAltitudeInfo;
import dji.v5.common.callback.CommonCallbacks;
import dji.v5.common.error.IDJIError;
import dji.v5.manager.aircraft.lte.LTEAuthenticationInfo;
import dji.v5.manager.aircraft.lte.LTELinkInfo;
import dji.v5.manager.aircraft.perception.PerceptionManager;
import dji.v5.manager.aircraft.perception.data.ObstacleAvoidanceType;
import dji.v5.manager.aircraft.perception.data.PerceptionDirection;
import dji.v5.manager.aircraft.perception.data.PerceptionInfo;
import dji.v5.manager.aircraft.rtk.RTKLocationInfo;
import dji.v5.manager.aircraft.rtk.RTKSystemState;
import dji.v5.utils.common.LocationUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

public class AiriaDroneStatus {

    private final static String TAG = "AiriaDroneStatus";
    private int rcBattery = 100;

    /**
     * 需要获取实时的飞机状态时，使用这个方法
     *
     * @return
     */
    public static AiriaDroneStatus getDroneStatus() {
        return droneStatus;
    }

    /**
     * 需要保存某一时刻的飞机状态时，需要使用这个方法
     *
     * @return
     */
    public static AiriaDroneStatus getCopyDroneStatus() {
        return new AiriaDroneStatus(droneStatus);
    }

    public static void copyObstacleDistances(int[] currentObstacleDistances) {
        if (currentObstacleDistances.length == droneStatus.mObstacleDistances.length) {
            for (int i = 0; i < droneStatus.mObstacleDistances.length; i++) {
                droneStatus.mObstacleDistances[i] = currentObstacleDistances[i];
            }
        }
    }

    private StringBuilder stringBuilder = new StringBuilder();

    @Override
    public String toString() {
        stringBuilder.setLength(0);
        stringBuilder.append("AiriaDroneStatus{").append(
                        "sn='").append(sn).append(
                        ", rtkUsed=").append(rtkUsed)
                .append("当前飞行模式=").append(fcFlightMode).append(
                        ",isRTKEnabled=").append(isRTKEnabled).append(
                        "rtkSatelliteCount=").append(rtkSatelliteCount).append(
                        ", rtkPositionSolution=").append(rtkPositionSolution).append(
                        ", rtkNetworkStatus='").append(rtkNetworkStatus).append(
                        ", longitude=").append(longitude).append(
                        ", latitude=").append(latitude).append(
                        ", absolutAlt=").append(absolutAlt).append(
                        ", relativeAlt=").append(relativeAlt).append(
                        ", aircraftYaw=").append(aircraftYaw).append(
                        ", gimbalPitch=").append(gimbalPitch).append(
                        ", gimbalYawRelative=").append(gimbalYawRelative).append(
                        ", onFlying=").append(onFlying).append(
                        ", armed=").append(armed).append(
                        ", takeOffAltitude=").append(takeOffAltitude).append(
                        ", battery=").append(battery).append(
                        ", cameraMode=").append(cameraMode).append(
                        ", focusMode=").append(focusMode).append(
                        ", exposureSettings=").append(exposureSettings).append(
                        ", meteringMode=").append(meteringMode).append(
                        ", model='").append(model).append(
                        ", laserDistance='").append(laserDistance).append(
                        ",mObstacleDistances").append(Arrays.toString(mObstacleDistances)).append(
                        ", goHomeState='").append(goHomeState).append(
                        '}');
        if (homeLocation != null) {
            stringBuilder.append("距离home点距离 --").append(LocationUtils.distanceBetween(homeLocation.getLatitude(), homeLocation.getLongitude(), latitude, longitude));
        } else {
            stringBuilder.append("距离home点距离未知");
        }

        if (takeOffLocation != null) {
            stringBuilder.append("距离起飞点点距离 --").append(LocationUtils.distanceBetween(takeOffLocation.getLatitude(), takeOffLocation.getLongitude(), latitude, longitude));
        } else {
            stringBuilder.append("距离起飞点点距离未知");
        }
        stringBuilder.append("当前飞行模式--").append(fcFlightMode);
        return stringBuilder.toString();
    }

    private static AiriaDroneStatus droneStatus = new AiriaDroneStatus();

    public String sn;
    public String rcFirmwareVersion;
    public String fcFirmwareVersion;

    public double plRtkLat = 0;
    public double plRtkLng = 0;

    public double longitude = 0;
    public double latitude = 0;

    public double rtkOneLat = 0;
    public double rtkOneLon = 0;
    public Double absolutAlt;
    public double relativeAlt = 0;
    public double aircraftYaw;
    public double aircraftPitch;
    public double aircraftRoll;
    public double velocityX = 0;
    public double velocityY = 0;
    public double velocityZ = 0;
    public boolean armed;
    public boolean onFlying;
    public FCFlightMode fcFlightMode = FCFlightMode.UNKNOWN;
    public RcSoftSwitchMode rcSoftSwitchMode = RcSoftSwitchMode.UNKNOWN;
    public RCFlightModeSwitch rcFlightModeSwitch = RCFlightModeSwitch.UNKNOWN;
    public RemoteControllerFlightMode rcFlightMode = RemoteControllerFlightMode.UNKNOWN;

    public boolean rtkUsed;
    public boolean isRTKEnabled;
    public Float takeOffAltitude = null;
    public RTKPositioningSolution rtkPositionSolution = RTKPositioningSolution.UNKNOWN;
    public String rtkNetworkStatus = "未知";

    public boolean supportThermal;

    public int battery;

    public double gimbalPitch;
    public double gimbalYaw;
    public double gimbalYawRelative;
    public GimbalMode gimbalMode = GimbalMode.UNKNOWN;

    public CameraMode cameraMode = CameraMode.UNKNOWN;
    public boolean isRecording;
    public boolean isShootingSinglePhoto;
    public boolean isPhotoStoring;
    public CameraFocusState focusStatus = CameraFocusState.UNKNOWN;
    public CameraFocusMode focusMode = CameraFocusMode.UNKNOWN;
    public CameraVideoStreamSourceType cameraVideoStreamSourceType = CameraVideoStreamSourceType.UNKNOWN;
    public CameraExposureSettings exposureSettings = new CameraExposureSettings(CameraAperture.UNKNOWN, CameraShutterSpeed.UNKNOWN, 0, CameraExposureCompensation.UNKNOWN);

    public CameraMeteringMode meteringMode = CameraMeteringMode.UNKNOWN;

    public String model = ProductType.UNKNOWN.name();
    public String cameraType = CameraType.NOT_SUPPORTED.name();
    public AiriaCameraStorage sdAiriaCameraStorage = new AiriaCameraStorage();
    public AiriaCameraStorage internalAiriaCameraStorage = new AiriaCameraStorage();

    private AtomicBoolean rtkEnabled = new AtomicBoolean(false);

    public CompassCalibrationState compassCalibrationState;
    public double videoDataRate;
    public int rssi;
    public int signalQuality;
    public int windSpeed;
    public int rtkSatelliteCount;
    public int[] mObstacleDistances = new int[6];
    public double laserDistance = -1;
    public LocationCoordinate3D laserLocation;

    //遥控器从P挡切至其他挡位
    public boolean isRemoteChangedFromP = false;

    public LocationCoordinate2D homeLocation;
    //飞行总时长
    public double aircraftTotalFlightDuration;
    //飞行总距离
    public double aircraftTotalFlightDistance;
    //飞行总次数
    public int aircraftTotalFlightTimes;
    //飞机限远距离
    public int aircraftDistanceLimit;
    //飞机限远距离是否开启
    public boolean aircraftDistanceLimitEnabled;
    //起飞点的经纬度
    public LocationCoordinate2D takeOffLocation;

    public PerceptionInfo perceptionInfo;

    public GoHomeState goHomeState;

    public LTELinkInfo lteLinkInfo;
    public WlmDongleWorkState aircrafDongleStateInfo;
    public WlmDongleWorkState rcDongleStateInfo;
    public LTEAuthenticationInfo lteAuthenticationInfo;
    private FlightControlAuthority flightControlAuthority;
    private FlightControlAuthorityChangeReason flightControlAuthorityChangeReason;

    private int rcUpLinkQualityRaw = 100;
    private int rcDownLinkQualityRaw = 100;
    public boolean toFOcclusionWarningEnable;

    public AiriaDroneStatus() {
    }

    public Double getRelativeAltWithTakeOffAlt() {
        if (takeOffAltitude != null) {
            return relativeAlt + takeOffAltitude;
        }
        return null;
    }

    public static void copyExposureSettings(CameraExposureSettings exposureSettings) {
        if (exposureSettings == null) {
            return;
        }
        if (droneStatus.exposureSettings.getExposureCompensation() != exposureSettings.getExposureCompensation() ||
                droneStatus.exposureSettings.getAperture() != exposureSettings.getAperture() ||
                droneStatus.exposureSettings.getIso().equals(exposureSettings.getIso()) ||
                droneStatus.exposureSettings.getShutterSpeed() != exposureSettings.getShutterSpeed()) {
//            Log.d(TAG, " camera ExposureSettings update :" + GsonUtil.getJsonString(exposureSettings));
        }
        droneStatus.exposureSettings = exposureSettings;
    }

    private static long lastRtkUpdateTime = System.currentTimeMillis();
    private static long lastLocationUpdateTime = 0L;

    public static void copyRtkInfo(RTKLocationInfo rtkLocationInfo) {
        if (rtkLocationInfo == null) {
            return;
        }
        if (rtkLocationInfo.getRtkLocation() != null) {
            droneStatus.rtkPositionSolution = rtkLocationInfo.getRtkLocation().getPositioningSolution();
        }
        if (droneStatus.rtkEnabled.get() && rtkLocationInfo.getReal3DLocation() != null) {
            droneStatus.longitude = rtkLocationInfo.getReal3DLocation().getLongitude();
            droneStatus.latitude = rtkLocationInfo.getReal3DLocation().getLatitude();
            if (rtkLocationInfo.getRtkLocation() != null) {
                droneStatus.absolutAlt = rtkLocationInfo.getRtkLocation().getMobileStationLocation().getAltitude();
                droneStatus.rtkOneLon = rtkLocationInfo.getRtkLocation().getMobileStationLocation().getLongitude();
                droneStatus.rtkOneLat = rtkLocationInfo.getRtkLocation().getMobileStationLocation().getLatitude();

                notifyAbsAltChange(droneStatus.absolutAlt);
                if (System.currentTimeMillis() - lastRtkUpdateTime > 1000) {
                    Log.i(TAG, "copyDroneLocation: RTK locationDiff=" + getRTKDiff() + "  ,PositionSolution=" + droneStatus.rtkPositionSolution.name() + " ," + rtkLocationInfo);
                    lastRtkUpdateTime = System.currentTimeMillis();
                }
            }
            if (System.currentTimeMillis() - lastLocationUpdateTime > 1000) {
                Log.i(TAG, "copyDroneLocation 无人机位置: droneStatus.longitude=" + droneStatus.longitude + "  ,droneStatus.latitude=" + droneStatus.latitude + " droneStatus.relativeAlt=" + droneStatus.relativeAlt);
                lastLocationUpdateTime = System.currentTimeMillis();
            }
        }

    }

    private static double getRTKDiff() {
        return LocationUtil.distanceBetween(droneStatus.latitude, droneStatus.longitude, droneStatus.rtkOneLat, droneStatus.rtkOneLon);
    }

    public static void copyRtkSystemInfo(RTKSystemState rtkSystemState) {
        if (rtkSystemState == null) {
            return;
        }
        droneStatus.rtkUsed = rtkSystemState.getRTKHealthy() && rtkSystemState.getRTKConnected();
        droneStatus.isRTKEnabled = rtkSystemState.getIsRTKEnabled();
        if (droneStatus.rtkUsed) {
            Log.i(TAG, "copyRTKSystemInfo " + rtkSystemState);
            droneStatus.rtkEnabled.set(true);
        }
    }

    public static void copyTakeoffAlt(RTKTakeoffAltitudeInfo rtkTakeoffAltitudeInfo) {
        if (rtkTakeoffAltitudeInfo == null) {
            return;
        }
//        Log.d(TAG, " RTKTakeoffAltitudeInfo: " + GsonUtil.getJsonString(rtkTakeoffAltitudeInfo));
        if (droneStatus.rtkUsed && rtkTakeoffAltitudeInfo.getValid()) {
            droneStatus.takeOffAltitude = rtkTakeoffAltitudeInfo.getAltitude().floatValue();
        }
    }

    public static void copyRtkNetWork(RTKServiceState networkServiceState) {
        if (networkServiceState == null) {
            return;
        }
        if (!droneStatus.rtkNetworkStatus.equals(networkServiceState.name())) {
            Log.i(TAG, "RTKServiceState update :=>> " + networkServiceState.name());
        }
        droneStatus.rtkNetworkStatus = networkServiceState.name();
    }

    public static void copyFocusState(CameraFocusState focusState) {
        if (focusState == null) {
            return;
        }
        droneStatus.focusStatus = focusState;
        Log.i(TAG, "cameraFocusState update :" + focusState);
    }

    public static void copyFocusMode(CameraFocusMode cameraFocusMode) {
        if (cameraFocusMode == null) {
            return;
        }
        droneStatus.focusMode = cameraFocusMode;
        Log.i(TAG, "CameraFocusMode update :" + cameraFocusMode);

    }

//    public static void copyCameraShooting(Boolean shooting) {
//        Log.i(TAG, "cameraSystemState update :" + GsonUtil.getJsonString(systemState));
//        droneStatus.cameraMode = systemState.getMode();
//        droneStatus.isRecording = systemState.isRecording();
//        droneStatus.isShootingSinglePhoto = shooting;
//        droneStatus.isPhotoStoring = systemState.isStoringPhoto();
//    }

    public static void copyCameraStorageState(CameraStorageState storageState) {
        if (storageState == null || storageState.getStorageState() != SDCardLoadState.INSERTED) {
            return;
        }
        Log.i(TAG, "cameraStorageState update :" + GsonUtil.getJsonString(storageState));
        if (storageState.getStorageType() == CameraStorageLocation.INTERNAL) {
            droneStatus.internalAiriaCameraStorage.remainingSpace = storageState.getStorageLeftCapacity();
            droneStatus.internalAiriaCameraStorage.totalSpace = storageState.getStorageCapacity();
        } else if (storageState.getStorageType() == CameraStorageLocation.SDCARD) {
            droneStatus.sdAiriaCameraStorage.remainingSpace = storageState.getStorageLeftCapacity();
            droneStatus.sdAiriaCameraStorage.totalSpace = storageState.getStorageCapacity();
        }
    }

    /**
     * getAvailableVideoDuration 一直为0，所以无法进行录像信息判断
     *
     * @param storageInfo
     */
    public static void copyCameraStorageInfo(CameraStorageInfo storageInfo) {
        if (storageInfo == null || storageInfo.getStorageState() != SDCardLoadState.INSERTED) {
            return;
        }
        Log.d(TAG, "CameraStorageInfo update :" + GsonUtil.getJsonString(storageInfo));
        if (storageInfo.getStorageType() == CameraStorageLocation.INTERNAL) {
            droneStatus.internalAiriaCameraStorage.remainingSpace = storageInfo.getStorageLeftCapacity();
            droneStatus.internalAiriaCameraStorage.totalSpace = storageInfo.getStorageCapacity();
            droneStatus.internalAiriaCameraStorage.availableCaptureCount = storageInfo.getAvailablePhotoCount();
            droneStatus.internalAiriaCameraStorage.availableRecordingTime = storageInfo.getAvailableVideoDuration();
        } else if (storageInfo.getStorageType() == CameraStorageLocation.SDCARD) {
            droneStatus.sdAiriaCameraStorage.remainingSpace = storageInfo.getStorageLeftCapacity();
            droneStatus.sdAiriaCameraStorage.totalSpace = storageInfo.getStorageCapacity();
            droneStatus.sdAiriaCameraStorage.availableCaptureCount = storageInfo.getAvailablePhotoCount();
            droneStatus.sdAiriaCameraStorage.availableRecordingTime = storageInfo.getAvailableVideoDuration();
        }
    }

//    public static void copyBattery(BatteryState batteryState) {
//        if (batteryState == null) {
//            return;
//        }
//        droneStatus.battery = batteryState.getChargeRemainingInPercent();
//    }

//    public static void copyGimbal(GimbalState gimbalState) {
//        if (gimbalState == null || gimbalState.getAttitudeInDegrees() == null) {
//            Log.e(TAG, "云台状态异常刷新");
//            return;
//        }
//        if (Math.abs(droneStatus.gimbalPitch - gimbalState.getAttitudeInDegrees().getPitch()) > 0.7) {
//            Log.i(TAG, "云台状态刷新：" + GsonUtil.getJsonString(gimbalState));
//        }
//        droneStatus.gimbalPitch = gimbalState.getAttitudeInDegrees().getPitch();
//        droneStatus.gimbalYawRelative = gimbalState.getYawRelativeToAircraftHeading();
//    }

    public static boolean mavicSeries() {
        String model = droneStatus.model;
        return (model != null && model.toLowerCase().contains("mavic"));
    }

    public static boolean matriceSeries() {
        String model = droneStatus.model;
        return (model != null && model.toLowerCase().contains("matrice"));
    }

    public static boolean m4() {
        String model = droneStatus.model;
        return (model != null && model.toLowerCase().contains("matrice_4"));
    }

    public static boolean m30() {
        String model = droneStatus.model;
        return (model != null && model.toLowerCase().contains("m30_series"));
    }

    public static boolean m350() {
        String model = droneStatus.model;
        return (model != null && model.toLowerCase().contains("m350"));
    }

    public static boolean mediumSizeUav() {
        return m30() || m350();
    }

    public static void copyModel(ProductType model) {
        if (model != null) {
            droneStatus.model = model.name();
        } else {
            droneStatus.model = "未连接";
        }
    }

    public static void copyCameraType(CameraType cameraType) {
        if (cameraType != null) {
            droneStatus.cameraType = cameraType.name();
        } else {
            droneStatus.cameraType = "未知相机类型";
        }
    }

    public static void copySn(String s) {
        Log.i(TAG, "获取到序列号" + s);
        droneStatus.sn = s;
    }

    public static void copyFv(String s) {
        Log.i(TAG, "获取到版本号" + s);
        droneStatus.rcFirmwareVersion = s;
    }

    public static void copyFcFirmwareVersion(String s) {
        Log.i(TAG, "获取到飞机固件版本号" + s);
        droneStatus.fcFirmwareVersion = s;
    }

    public static void copyNewGeneratedMediaFileInfo(GeneratedMediaFileInfo mediaFileInfo) {
        Log.i(TAG, " NewGeneratedMediaFileInfo " + GsonUtil.getJsonString(mediaFileInfo));
    }

    public static void copyMeteringMode(CameraMeteringMode meteringMode) {
        if (meteringMode == null) {
            return;
        }
        droneStatus.meteringMode = meteringMode;
    }

    public AiriaDroneStatus getClone() {
        AiriaDroneStatus airiaDroneStatus = new AiriaDroneStatus(droneStatus);
        return airiaDroneStatus;
    }

    public AiriaDroneStatus(AiriaDroneStatus airiaDroneStatus) {
        this.longitude = airiaDroneStatus.longitude;
        this.latitude = airiaDroneStatus.latitude;
        this.absolutAlt = airiaDroneStatus.absolutAlt;
        this.relativeAlt = airiaDroneStatus.relativeAlt;
        this.aircraftYaw = airiaDroneStatus.aircraftYaw;
        this.aircraftPitch = airiaDroneStatus.aircraftPitch;
        this.aircraftRoll = airiaDroneStatus.aircraftRoll;
        this.velocityX = airiaDroneStatus.velocityX;
        this.velocityY = airiaDroneStatus.velocityY;
        this.velocityZ = airiaDroneStatus.velocityZ;
        this.armed = airiaDroneStatus.armed;
        this.onFlying = airiaDroneStatus.onFlying;
        this.fcFlightMode = airiaDroneStatus.fcFlightMode;

        this.battery = airiaDroneStatus.battery;

        this.rtkUsed = airiaDroneStatus.rtkUsed;
        this.isRTKEnabled = airiaDroneStatus.isRTKEnabled;
        this.rtkPositionSolution = airiaDroneStatus.rtkPositionSolution;
        this.rtkNetworkStatus = airiaDroneStatus.rtkNetworkStatus;
        this.takeOffAltitude = airiaDroneStatus.takeOffAltitude;

        this.gimbalPitch = airiaDroneStatus.gimbalPitch;
        this.gimbalYaw = airiaDroneStatus.gimbalYaw;
        this.gimbalYawRelative = airiaDroneStatus.gimbalYawRelative;
        this.gimbalMode = airiaDroneStatus.gimbalMode;

        this.cameraMode = airiaDroneStatus.cameraMode;
        this.isShootingSinglePhoto = airiaDroneStatus.isShootingSinglePhoto;
        this.isRecording = airiaDroneStatus.isRecording;
        this.isPhotoStoring = airiaDroneStatus.isPhotoStoring;
        this.exposureSettings = airiaDroneStatus.exposureSettings;
        this.meteringMode = airiaDroneStatus.meteringMode;
        this.focusMode = airiaDroneStatus.focusMode;

        this.internalAiriaCameraStorage = airiaDroneStatus.internalAiriaCameraStorage;
        this.sdAiriaCameraStorage = airiaDroneStatus.sdAiriaCameraStorage;

        this.sn = airiaDroneStatus.sn;
        this.rcFirmwareVersion = airiaDroneStatus.rcFirmwareVersion;
        this.fcFirmwareVersion = airiaDroneStatus.fcFirmwareVersion;
        this.model = airiaDroneStatus.model;
        this.compassCalibrationState = airiaDroneStatus.compassCalibrationState;
        this.videoDataRate = airiaDroneStatus.videoDataRate;
        this.rssi = airiaDroneStatus.rssi;
        this.rtkSatelliteCount = airiaDroneStatus.rtkSatelliteCount;
        this.mObstacleDistances = airiaDroneStatus.mObstacleDistances;
        this.cameraVideoStreamSourceType = airiaDroneStatus.cameraVideoStreamSourceType;
        this.laserDistance = airiaDroneStatus.laserDistance;
        this.laserLocation = airiaDroneStatus.laserLocation;
        this.rcFlightMode = airiaDroneStatus.rcFlightMode;
        this.signalQuality = airiaDroneStatus.signalQuality;
        this.windSpeed = airiaDroneStatus.windSpeed;
        this.homeLocation = airiaDroneStatus.homeLocation;
        this.aircraftTotalFlightDuration = airiaDroneStatus.aircraftTotalFlightDuration;
        this.aircraftTotalFlightDistance = airiaDroneStatus.aircraftTotalFlightDistance;
        this.aircraftTotalFlightTimes = airiaDroneStatus.aircraftTotalFlightTimes;
        this.aircraftDistanceLimit = airiaDroneStatus.aircraftDistanceLimit;
        this.aircraftDistanceLimitEnabled = airiaDroneStatus.aircraftDistanceLimitEnabled;
        this.takeOffLocation = airiaDroneStatus.takeOffLocation;
        this.perceptionInfo = airiaDroneStatus.perceptionInfo;
        this.goHomeState = airiaDroneStatus.goHomeState;
        this.lteLinkInfo = airiaDroneStatus.lteLinkInfo;
        this.aircrafDongleStateInfo = airiaDroneStatus.aircrafDongleStateInfo;
        this.rcDongleStateInfo = airiaDroneStatus.rcDongleStateInfo;
        this.lteAuthenticationInfo = airiaDroneStatus.lteAuthenticationInfo;
        this.rcUpLinkQualityRaw = airiaDroneStatus.rcUpLinkQualityRaw;
        this.rcDownLinkQualityRaw = airiaDroneStatus.rcDownLinkQualityRaw;
        this.toFOcclusionWarningEnable = airiaDroneStatus.toFOcclusionWarningEnable;

    }

    public static void copyDroneLocation(@Nullable LocationCoordinate3D it) {
        if (it == null) {
            return;
        }
        Log.i(TAG, "drone location update " + it);
        if (!droneStatus.rtkEnabled.get() || droneStatus.longitude == 0.0) {
            droneStatus.longitude = it.getLongitude();
            droneStatus.latitude = it.getLatitude();
        }
        /* droneStatus.relativeAlt = it.getAltitude();
        notifyRelAltChange(droneStatus.relativeAlt); */
    }

    public static void copyDroneRelativeAlt(@Nullable Double it) {
        if (it == null) {
            return;
        }
        droneStatus.relativeAlt = it;
        notifyRelAltChange(droneStatus.relativeAlt);
    }

    public static void copyMotorState(@Nullable Boolean it) {
        if (it == null) {
            return;
        }
        Log.i(TAG, "drone motor update " + it);
        droneStatus.armed = it;
    }

    public static void copyFlying(@Nullable Boolean it) {
        if (it == null) {
            return;
        }
        Log.i(TAG, "drone onFlying update " + it);
        droneStatus.onFlying = it;
    }

    public static void copyCameraMode(@Nullable CameraMode it) {
        if (it != null) {
            droneStatus.cameraMode = it;
        }
    }

    public static void copyCameraIsRecording(Boolean it) {
        if (it != null) {
            droneStatus.isRecording = it;
        }
    }

    public static void copyGimbalPitch(@Nullable Attitude it) {
        if (it != null) {
            droneStatus.gimbalPitch = it.getPitch();
            droneStatus.gimbalYaw = it.getYaw();
        }
    }

    public static void copyGimbalYawRelative(@Nullable Double it) {
        if (it != null) {
            droneStatus.gimbalYawRelative = it;
        }
    }

    public static void copyBatteryChargeRemainingInPercent(@Nullable Integer it) {
        if (it != null) {
            droneStatus.battery = it;
        }
    }

    public static void copySupportThermal(boolean supportThermal) {
        droneStatus.supportThermal = supportThermal;
    }

    public static void copyCameraShooting(boolean b) {
        droneStatus.isShootingSinglePhoto = b;
    }

    public static void copyFlightMode(@Nullable FCFlightMode it) {
        if (it != null && droneStatus.fcFlightMode != it) {
            if (droneStatus.fcFlightMode == FCFlightMode.NAVI_GO) {
                Log.i(TAG, "航点任务状态已退出");
                WayPointKit.Companion.getInstance().notifyMissionStopped();
            }
            Log.i(TAG, "飞行模式更新：" + droneStatus.fcFlightMode + " => " + it);
            droneStatus.fcFlightMode = it;
            if (it.equals(FCFlightMode.MOTOR_START)) {
                if (droneStatus.takeOffLocation == null) {
                    droneStatus.takeOffLocation = new LocationCoordinate2D();
                }
                droneStatus.takeOffLocation.setLatitude(droneStatus.latitude);
                droneStatus.takeOffLocation.setLongitude(droneStatus.longitude);
            }
        }
    }

    public static void copyAircraftAttitude(@Nullable Attitude it) {
        if (it != null) {
            droneStatus.aircraftYaw = it.getYaw();
            droneStatus.aircraftPitch = it.getPitch();
            droneStatus.aircraftRoll = it.getRoll();
        }
    }

    public static void copyAircraftVelocity3D(@Nullable Velocity3D it) {
        if (it != null) {
            droneStatus.velocityX = it.getX();
            droneStatus.velocityY = it.getY();
            droneStatus.velocityZ = it.getZ();
        }
    }

    public static void copyCompassCalibrationState(@Nullable CompassCalibrationState compassCalibrationState) {
        if (compassCalibrationState != null) {
            droneStatus.compassCalibrationState = compassCalibrationState;
        }
    }

    public static void copyVideoDataRate(@Nullable Double videoDataRate) {
        if (videoDataRate != null) {
            droneStatus.videoDataRate = videoDataRate;
        }
    }

    public static void copyFrequencyInterference(@Nullable List<FrequencyInterferenceInfo> frequencyInterferenceInfos) {
        if (frequencyInterferenceInfos != null && !frequencyInterferenceInfos.isEmpty()) {
            droneStatus.rssi = frequencyInterferenceInfos.get(0).getRssi();
        }
    }

    public static void copySignalQuality(int signalQuality) {
        droneStatus.signalQuality = signalQuality;
    }

    public static void copyWindSpeed(int windSpeed) {
        droneStatus.windSpeed = windSpeed;
    }

    public static void copyHomeLocation(LocationCoordinate2D homeLocation) {
        droneStatus.homeLocation = homeLocation;
    }

    public static void copyAircraftTotalFlightDuration(double aircraftTotalFlightDuration) {
        droneStatus.aircraftTotalFlightDuration = aircraftTotalFlightDuration;
    }

    public static void copyAircraftTotalFlightDistance(double aircraftTotalFlightDistance) {
        droneStatus.aircraftTotalFlightDistance = aircraftTotalFlightDistance;
    }

    public static void copyAircraftTotalFlightTimes(int aircraftTotalFlightTimes) {
        droneStatus.aircraftTotalFlightTimes = aircraftTotalFlightTimes;
    }

    public static void copyAircraftDistanceLimitEnabled(boolean aircraftDistanceLimitEnabled) {
        droneStatus.aircraftDistanceLimitEnabled = aircraftDistanceLimitEnabled;
    }

    public static void copyAircraftDistanceLimit(int aircraftDistanceLimit) {
        droneStatus.aircraftDistanceLimit = aircraftDistanceLimit;
    }

    public static void copyRTKSatelliteCount(@Nullable Integer rtkSatelliteCount) {
        if (rtkSatelliteCount == null) {
            return;
        }
        droneStatus.rtkSatelliteCount = rtkSatelliteCount;
    }


    public static void copyRcBattery(@Nullable Integer batteryPercent) {
        if (batteryPercent != null && droneStatus.rcBattery != batteryPercent.intValue()) {
            Log.i(TAG, "遥控电量更新：" + droneStatus.rcBattery + " => " + batteryPercent);
            droneStatus.rcBattery = batteryPercent;
        }
    }

    public static void copyRCFlightSwitchMode(@NonNull RCFlightModeSwitch it) {
        if (droneStatus.rcFlightModeSwitch != it) {
            Log.i(TAG, "遥控硬件档位更新：" + droneStatus.rcFlightModeSwitch + " => " + it);
            droneStatus.rcFlightModeSwitch = it;
        }
    }

    public static void copyCameraVideoStreamSource(@Nullable CameraVideoStreamSourceType it) {
        if (it != null) {
            Log.i(TAG, "CameraVideoStreamSource更新：" + droneStatus.cameraVideoStreamSourceType + " => " + it);
            droneStatus.cameraVideoStreamSourceType = it;
        }
    }

    /**
     * 激光测距官方测量范围 3~1200米
     *
     * @param it
     */
    public static void copyLaserMeasureInformation(@Nullable LaserMeasureInformation it) {
//        Log.i(TAG, "copyLaserMeasureInformation :" + it);
        if (it != null) {
            Log.i(TAG, "copyLaserMeasureInformation getDistance:" + it.getDistance() + " ;getLatitude:" + it.getLocation3D().getLatitude()
                    + ";getLongitude:" + it.getLocation3D().getLongitude() + ";getAltitude:" + it.getLocation3D().getAltitude());
            if (it.getDistance() > 600) {
                droneStatus.laserDistance = 0.0;
                droneStatus.laserLocation = null;
            } else {
                droneStatus.laserDistance = it.getDistance();
                droneStatus.laserLocation = it.getLocation3D();
            }
        }
    }

    public static void copyRemoteControllerFlightMode(RemoteControllerFlightMode it) {
        if (droneStatus.rcFlightMode != it) {
            Log.i(TAG, "遥控器档位模式更新：" + droneStatus.rcFlightMode + " => " + it);
            if (droneStatus.rcFlightMode == RemoteControllerFlightMode.P) {
                copyIsRemoteChangedFromP(true);
            } else {
                copyIsRemoteChangedFromP(false);
            }
            droneStatus.rcFlightMode = it;
            if (AiriaDroneStatus.getDroneStatus().fcFlightMode == FCFlightMode.GO_HOME) {
                AiriaFlightController.INSTANCE.stopGoHome(null);
            }
            if (AiriaDroneStatus.getDroneStatus().fcFlightMode == FCFlightMode.AUTO_LANDING) {
                AiriaFlightController.INSTANCE.stopLanding(null);
            }
        }

    }

    public static void copyIsRemoteChangedFromP(boolean it) {
        droneStatus.isRemoteChangedFromP = it;
        if (it && droneStatus.fcFlightMode == FCFlightMode.JOYSTICK) {
            Log.i(TAG, "手动切档并且飞行模式处于JOYSTICK，退出速度控制模式");
            AiProvider.getINSTANCE().stopAiNavPatrol(null);
        }
        if (it && WayPointKit.Companion.isInMission()) {
            WayPointKit.Companion.stopMission();
        }
    }

    public static void copyAircraftPerceptionInfo(PerceptionInfo perceptionInfo) {
        Log.i(TAG, "copyAircraftPerceptionInfo:" + perceptionInfo.toString());
        droneStatus.perceptionInfo = perceptionInfo;
    }

    public static String getPerceptionStatus() {
        StringBuilder result = new StringBuilder();
        if (!droneStatus.perceptionInfo.isUpwardObstacleAvoidanceEnabled()) {
            result.append("上视避障 ");
        }
        if (!droneStatus.perceptionInfo.isDownwardObstacleAvoidanceEnabled()) {
            result.append("下视避障 ");
        }
        if (!droneStatus.perceptionInfo.isHorizontalObstacleAvoidanceEnabled()) {
            result.append("水平四向避障 ");
        }
        if (result.length() > 0) {
            result.append("未开启，请开启避障再进行巡检！");
        }
        return result.toString();
    }

    public static void disableBiZhang() {
        if (droneStatus.perceptionInfo == null || droneStatus.perceptionInfo.getObstacleAvoidanceType() == ObstacleAvoidanceType.CLOSE) {
            Log.i(TAG, "代码强行设置避障-关闭，目前暂无避障信息或者已经处于关闭状态");
            return;
        }
        Log.i(TAG, "代码强行设置避障-关闭");
        PerceptionManager.getInstance().setObstacleAvoidanceType(ObstacleAvoidanceType.CLOSE, new CommonCallbacks.CompletionCallback() {
            @Override
            public void onSuccess() {
                Log.i(TAG, "代码强行设置避障-关闭成功");
                ToastUtils.setResultToToast("注意：飞机全向避障已关闭");
            }

            @Override
            public void onFailure(@NonNull IDJIError idjiError) {
                Log.e(TAG, "代码强行设置避障-关闭失败: $" + idjiError);

            }
        });
    }

    public static void enableBiZhang() {
        if (droneStatus.perceptionInfo == null || droneStatus.perceptionInfo.getObstacleAvoidanceType() == ObstacleAvoidanceType.BRAKE) {
            Log.i(TAG, "代码强行设置避障-开启，目前暂无避障信息或者已经处于开启状态");
            if (droneStatus.perceptionInfo != null) {
                setMinimumObstacleAvoidanceBrakingDistance();
            }
            return;
        }
        Log.i(TAG, "代码强行设置避障-开启");
        PerceptionManager.getInstance().setObstacleAvoidanceType(ObstacleAvoidanceType.BRAKE, new CommonCallbacks.CompletionCallback() {
            @Override
            public void onSuccess() {
                Log.i(TAG, "代码强行设置避障-开启成功");
                ToastUtils.setResultToToast("注意：飞机全向避障已开启，避障杀停距离设为最小。");
                setMinimumObstacleAvoidanceBrakingDistance();
            }

            @Override
            public void onFailure(@NonNull IDJIError idjiError) {
                Log.e(TAG, "代码强行设置避障-开启失败: " + idjiError);

            }
        });
    }

    public static void setMinimumObstacleAvoidanceBrakingDistance() {
        PerceptionManager.getInstance().setObstacleAvoidanceBrakingDistance(1.0, PerceptionDirection.HORIZONTAL, new CommonCallbacks.CompletionCallback() {
            @Override
            public void onSuccess() {
                Log.i(TAG, "代码强行设置避障-设置水平避障杀停距离1米成功");
            }

            @Override
            public void onFailure(@NonNull IDJIError idjiError) {
                Log.e(TAG, "代码强行设置避障-设置水平避障杀停距离1米失败: " + idjiError);

            }
        });
        PerceptionManager.getInstance().setObstacleAvoidanceBrakingDistance(1.0, PerceptionDirection.UPWARD, new CommonCallbacks.CompletionCallback() {
            @Override
            public void onSuccess() {
                Log.i(TAG, "代码强行设置避障-设置上方避障杀停距离1米成功");
            }

            @Override
            public void onFailure(@NonNull IDJIError idjiError) {
                Log.e(TAG, "代码强行设置避障-设置上方避障杀停距离1米失败: " + idjiError);

            }
        });
        PerceptionManager.getInstance().setObstacleAvoidanceBrakingDistance(0.5, PerceptionDirection.DOWNWARD, new CommonCallbacks.CompletionCallback() {
            @Override
            public void onSuccess() {
                Log.i(TAG, "代码强行设置避障-设置下方避障杀停距离0.5米成功");
            }

            @Override
            public void onFailure(@NonNull IDJIError idjiError) {
                Log.e(TAG, "代码强行设置避障-设置下方避障杀停距离0.5米失败: " + idjiError);

            }
        });
    }

    //水平四向避障是否关闭
    public static boolean isPerceptionDisable() {
        boolean flag = !droneStatus.perceptionInfo.isHorizontalObstacleAvoidanceEnabled();
        Log.i(TAG, "避障是否关闭 " + flag);
        return flag;
    }

    public static void copyGoHomeState(GoHomeState goHomeState) {
        Log.i(TAG, "copyGoHomeState :" + goHomeState);
        droneStatus.goHomeState = goHomeState;
    }

    public static void copyLTELinkInfo(LTELinkInfo lteLinkInfo) {
        Log.i(TAG, "copyLTELinkInfo :" + GsonUtil.getJsonString(lteLinkInfo));
        droneStatus.lteLinkInfo = lteLinkInfo;
    }

    public static void copyAircraftLTEDongleInfo(WlmDongleWorkState workState) {
        Log.i(TAG, "copyAircraftLTEDongleInfo :" + workState);
        droneStatus.aircrafDongleStateInfo = workState;
    }

    public static void copyRcLTEDongleInfo(WlmDongleWorkState workState) {
        Log.i(TAG, "copyRcLTEDongleInfo :" + workState);
        droneStatus.rcDongleStateInfo = workState;
    }

    public static void copyLTEAuthenticationInfo(LTEAuthenticationInfo lteEAuthenticationInfo) {
        Log.i(TAG, "copyLTEAuthenticationInfo :" + GsonUtil.getJsonString(lteEAuthenticationInfo));
        droneStatus.lteAuthenticationInfo = lteEAuthenticationInfo;
    }


    //判断RTK是否为fix
    public static boolean isFixedRtk() {
        return AiriaDroneStatus.getCopyDroneStatus().isRTKEnabled && AiriaDroneStatus.getDroneStatus().rtkUsed && AiriaDroneStatus.getDroneStatus().rtkPositionSolution == RTKPositioningSolution.FIXED_POINT;
    }


    public static void copyFlightControlCurrentAuthority(@NotNull FlightControlAuthority it) {
        if (it != droneStatus.flightControlAuthority) {
            Log.i(TAG, "飞控控制权变化为:" + it);
            droneStatus.flightControlAuthority = it;
        }
    }

    public static void copyFlightControlAuthorityChangeReason(@NotNull FlightControlAuthorityChangeReason it) {
        if (it != droneStatus.flightControlAuthorityChangeReason) {
            Log.i(TAG, "飞控控制权变化原因是 :" + it);
            droneStatus.flightControlAuthorityChangeReason = it;
        }
    }

    public static void copyUpLinkQualityRaw(@NotNull Integer it) {
        if (it != droneStatus.rcUpLinkQualityRaw) {
            Log.i(TAG, "rcUpLinkQualityRaw :" + it);
            droneStatus.rcUpLinkQualityRaw = it;
        }
    }

    public static void copyDownLinkQualityRaw(@NotNull Integer it) {
        if (it != droneStatus.rcDownLinkQualityRaw) {
            Log.i(TAG, "rcDownLinkQualityRaw :" + it);
            droneStatus.rcDownLinkQualityRaw = it;
        }
    }

    public static void copyToFOcclusionWarningEnable(Boolean it) {
        Log.i(TAG, "toFOcclusionWarningEnable :" + it);
        droneStatus.toFOcclusionWarningEnable = it;
    }

    private static final Set<AltChangeCallback> mAltChangeCallbacks = new HashSet<>();

    private static void notifyRelAltChange(Double relAlt) {
        if (relAlt != null/* && droneStatus.takeOffAltitude != null*/) {
            double temp = relAlt/* + droneStatus.takeOffAltitude*/;

            Iterator<AltChangeCallback> iterator = mAltChangeCallbacks.iterator();
            while (iterator.hasNext()) {
                AltChangeCallback callback = iterator.next();
                callback.onRelAltChange(temp);
            }
        }
    }

    private static void notifyAbsAltChange(Double absAlt) {
        if (absAlt != null && droneStatus.takeOffAltitude != null) {
            Iterator<AltChangeCallback> iterator = mAltChangeCallbacks.iterator();
            while (iterator.hasNext()) {
                AltChangeCallback callback = iterator.next();
                callback.onAbsAltChange(absAlt);
            }
        }
    }

    public static void registerAltChangeCallback(AltChangeCallback callback, boolean register) {
        if (register) {
            mAltChangeCallbacks.add(callback);
        } else {
            mAltChangeCallbacks.remove(callback);
        }
    }

    public interface AltChangeCallback {
        void onRelAltChange(double relAlt);

        void onAbsAltChange(double absAlt);
    }
}
