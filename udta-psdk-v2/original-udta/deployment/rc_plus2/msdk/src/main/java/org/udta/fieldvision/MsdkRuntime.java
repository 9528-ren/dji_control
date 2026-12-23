package org.udta.fieldvision;

import android.content.Context;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.Surface;

import dji.open.pilot.client.manager.ServerState;
import dji.sdk.keyvalue.key.DJIKey;
import dji.sdk.keyvalue.key.CameraKey;
import dji.sdk.keyvalue.key.FlightControllerKey;
import dji.sdk.keyvalue.key.GimbalKey;
import dji.sdk.keyvalue.key.KeyTools;
import dji.sdk.keyvalue.value.common.ComponentIndexType;
import dji.sdk.keyvalue.value.common.CameraLensType;
import org.json.JSONObject;
import java.util.function.BiConsumer;
import dji.sdk.keyvalue.value.common.Attitude;
import dji.sdk.keyvalue.value.common.Velocity3D;
import dji.sdk.keyvalue.value.common.EmptyMsg;
import dji.sdk.keyvalue.value.camera.CameraVideoStreamSourceType;
import dji.sdk.keyvalue.value.gimbal.GimbalAngleRotation;
import dji.sdk.keyvalue.value.gimbal.GimbalAngleRotationMode;
import dji.sdk.keyvalue.value.mop.PipelineDeviceType;
import dji.sdk.keyvalue.value.mop.PipelineState;
import dji.sdk.keyvalue.value.mop.TransmissionControlType;
import dji.v5.common.error.IDJIError;
import dji.v5.common.callback.CommonCallbacks;
import dji.v5.common.register.DJISDKInitEvent;
import dji.v5.common.register.InitSettings;
import dji.v5.common.register.SDKLinKMode;
import dji.v5.manager.SDKManager;
import dji.v5.manager.KeyManager;
import dji.v5.manager.datacenter.MediaDataCenter;
import dji.v5.manager.interfaces.ICameraStreamManager;
import dji.v5.manager.interfaces.IPipelineManager;
import dji.v5.manager.interfaces.SDKManagerCallback;
import dji.v5.manager.mop.DataResult;
import dji.v5.manager.mop.Pipeline;
import dji.v5.manager.mop.PipelineManager;

import java.io.IOException;
import java.io.File;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;

final class MsdkRuntime implements FieldLink {
    private static final String TAG = "UDTA-MSDK";
    private static final int CHANNEL = 6470;
    private static final int MAGIC = 0x55445441;
    private static final int LIMIT = 2_080_000;
    private static final TransmissionControlType RELIABLE = TransmissionControlType.STABLE;
    private static final ComponentIndexType CAMERA = ComponentIndexType.LEFT_OR_MAIN;
    private volatile String status = "正在初始化 DJI Mobile SDK";
    private volatile boolean registered;
    private volatile boolean connected;
    private final AtomicInteger session = new AtomicInteger();
    private final ReentrantLock exchangeLock = new ReentrantLock(true);
    private Pipeline checkedPipeline;
    private volatile PipelineDeviceType route;
    private final Reader observations=new Reader(), controls=new Reader();
    private int requestsInSession = -1;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Surface requestedSurface;
    private Surface attachedSurface;
    private int surfaceWidth, surfaceHeight;
    private int attachedWidth, attachedHeight;
    private final PreviewSession previewSession = new PreviewSession();
    private final DJIKey<CameraVideoStreamSourceType> lensKey =
        KeyTools.createKey(CameraKey.KeyCameraVideoStreamSource, CAMERA);
    private volatile CameraVideoStreamSourceType actualLens;
    private final DJIKey<Double> zoomKey = KeyTools.createCameraKey(
        CameraKey.KeyCameraZoomRatios, CAMERA, CameraLensType.CAMERA_LENS_ZOOM);
    private volatile Double actualZoom;
    private volatile BiConsumer<String, JSONObject> audit;
    private boolean receivingVideo;
    private volatile CameraRecording recording;
    private DJIKey<Attitude> gimbalAttitudeKey;
    private DJIKey<Double> gimbalYawKey;
    private volatile Double gimbalYaw;
    private volatile long gimbalYawAt;
    private DJIKey<Attitude> aircraftAttitudeKey;
    private volatile Double gimbalNorthYaw, aircraftHeading;
    private volatile long aircraftHeadingAt;
    private boolean yawFallbackLogged;
    private volatile Double gimbalPitch;
    private volatile long gimbalPitchAt;
    private long lastPoseAudit;
    private final HandlerThread poseThread = new HandlerThread("udta-passive-pose");
    private Handler poseHandler;
    private volatile boolean posePolling;
    private final AtomicBoolean poseReadPending = new AtomicBoolean();
    private volatile long poseReadStarted;
    // Separate passive diagnostics from mission telemetry. A read may return cached data.
    private volatile DJIKey<Velocity3D> speedKey;
    private volatile long speedEventAt, speedReadAt;
    private final AtomicBoolean speedBusy = new AtomicBoolean();
    private void probeSpeed() {
        DJIKey<Velocity3D> key = speedKey;
        long now = SystemClock.elapsedRealtime();
        if (!BuildConfig.CAPTURE_ONLY || key==null || now-speedReadAt<100 || !speedBusy.compareAndSet(false,true)) return;
        speedReadAt=now;
        KeyManager.getInstance().getValue(key,new CommonCallbacks.CompletionCallbackWithParam<Velocity3D>() {
            @Override public void onSuccess(Velocity3D value) { finish(value); }
            @Override public void onFailure(IDJIError error) { finish(null); }
            private void finish(Velocity3D value) {
                speedBusy.set(false);
                BiConsumer<String,JSONObject> sink=audit;
                if (key!=speedKey || sink==null || !posePolling) return;
                long end=SystemClock.elapsedRealtime(), event=speedEventAt;
                try {
                    JSONObject sample=new JSONObject().put("read_ms",end-now)
                        .put("listener_age_ms",event==0 ? -1 : end-event).put("ok",value!=null);
                    if (value!=null) sample.put("north",value.getX()).put("east",value.getY()).put("down",value.getZ());
                    sink.accept("speed_probe",sample);
                } catch (org.json.JSONException ignored) { }
            }
        });
    }

    private final Runnable poseTick = new Runnable() {
        @Override public void run() {
            if (!posePolling) return;
            readGimbalPose();
            probeSpeed();
            poseHandler.postDelayed(this,50);
        }
    };

    @Override public void closeTelemetry() {
        posePolling=false;
        poseHandler.removeCallbacks(poseTick);
    }
    private final GroundMarkerReader markerReader = new GroundMarkerReader();
    private final ExecutorService markerWorker = Executors.newSingleThreadExecutor();
    private final AtomicBoolean markerBusy = new AtomicBoolean();
    private volatile GroundMarker marker;
    private volatile boolean markerAttached;
    private boolean markerRequested;
    private boolean uavFlightRequested;
    private final MannequinFlight mannequinFlight = new MannequinFlight(main, this::groundMarker,
        () -> registered && connected && (markerAttached || uavFlightRequested),
        this::actualGimbalYaw, this::requestBodyYaw);
    private volatile int markerGeneration;
    private long lastMarkerFrame;
    private final ICameraStreamManager.CameraFrameListener markerFrames = (data, offset, length, width, height, format) -> {
        int pixels = width * height;
        long now = SystemClock.elapsedRealtime();
        if (!markerAttached || width <= 0 || height <= 0 || pixels <= 0 || length < pixels
                || offset < 0 || offset > data.length - pixels || now - lastMarkerFrame < 180
                || !markerBusy.compareAndSet(false, true)) return;
        lastMarkerFrame = now;
        int generation = markerGeneration;
        byte[] luma = Arrays.copyOfRange(data, offset, offset + pixels);
        markerWorker.execute(() -> {
            try {
                GroundMarker hit = markerReader.read(luma, width, height, now);
                if (hit != null && markerAttached && generation == markerGeneration) marker = hit;
            } finally {
                markerBusy.set(false);
            }
        });
    };
    private ICameraStreamManager.ReceiveStreamListener streamListener;

    private void receiveVideo(ICameraStreamManager camera, long token, boolean retry) {
        streamListener = (data, offset, length, info) -> {
            if (!previewSession.current(token)) return;
            int width = info.getWidth(), height = info.getHeight();
            if (previewSession.update(token, width, height))
                Log.i(TAG, "native_video_size " + width + "x" + height + " fps=" + info.getFrameRate());
            CameraRecording active = recording;
            if (active != null && info.getMimeType() != null && width > 0 && height > 0
                    && previewSession.current(token)) {
                active.receive(data, offset, length, info.getPresentationTimeMs(), info.getMimeType().name(),
                    cameraLens(), width, height, info.getFrameRate(), info.isKeyFrame());
            }
        };
        camera.addReceiveStreamListener(CAMERA, streamListener);
        receivingVideo = true;
        if (!retry) main.postDelayed(() -> {
            if (!previewSession.current(token) || previewSession.size() != null || !registered || !connected
                    || attachedSurface == null || attachedSurface != requestedSurface || !attachedSurface.isValid()) return;
            long next = previewSession.retry(token, !recordingFinished() || mannequinFlightActive() || uavFlightActive());
            if (next == 0) {
                Log.w(TAG, "native_video_size_missing retry_skipped_or_exhausted");
                return;
            }
            Log.w(TAG, "native_video_size_missing retry_listener");
            camera.removeReceiveStreamListener(streamListener);
            receivingVideo = false;
            receiveVideo(camera, next, true);
        }, 1500);
    }

    MsdkRuntime(Context context) {
        poseThread.start();
        poseHandler = new Handler(poseThread.getLooper());
        SDKManager.getInstance().init(context, new InitSettings(SDKLinKMode.LOCAL),
            new SDKManagerCallback() {
                @Override public void onRegisterSuccess() {
                    registered = true;
                    update("MSDK 已注册，等待 4E 连接", "registered");
                    main.post(MsdkRuntime.this::refreshProduct);
                }

                @Override public void onRegisterFailure(IDJIError error) {
                    registered = false;
                    update("MSDK 注册失败 " + code(error), "register_failure " + code(error));
                    main.post(MsdkRuntime.this::refreshProduct);
                }

                @Override public void onProductConnect(int id) {
                    connected = true;
                    update("4E 已连接，正在连接妙算 3", "aircraft_connected " + id);
                    main.post(MsdkRuntime.this::refreshProduct);
                }

                @Override public void onProductDisconnect(int id) {
                    connected = false;
                    update("4E 连接已断开", "aircraft_disconnected " + id);
                    main.post(MsdkRuntime.this::refreshProduct);
                    new Thread(MsdkRuntime.this::closeLink, "close-dji-link").start();
                }

                @Override public void onProductChanged(int id) {
                    Log.i(TAG, "aircraft_changed " + id);
                }

                @Override public void onInitProcess(DJISDKInitEvent event, int progress) {
                    if (event == DJISDKInitEvent.INITIALIZE_COMPLETE) {
                        update("正在注册 DJI Mobile SDK", "init_complete");
                        SDKManager.getInstance().registerApp();
                    }
                }

                @Override public void onDatabaseDownloadProgress(long done, long total) {}
                @Override public void onRemoteServerStateUpdated(ServerState state) {}
                @Override public void onRemoteServerCompatibleError(IDJIError error) {}
            });
    }

    private void update(String display, String event) {
        status = display;
        Log.i(TAG, event);
        BiConsumer<String, JSONObject> sink = audit;
        if (sink != null) {
            JSONObject data = new JSONObject();
            try {
                data.put("state", event).put("status", status);
                sink.accept("msdk_state", data);
            } catch (org.json.JSONException ignored) { }
        }
    }

    private static String code(IDJIError error) {
        return error == null ? "unknown" : error.errorCode();
    }

    @Override public String status() { return status; }

    private void refreshProduct() {
        refreshVideo();
        refreshGroundMarker();
        refreshFlightMonitoring();
        if (registered && connected) {
            if (gimbalAttitudeKey != null) return;
            KeyManager.getInstance().listen(lensKey, this, true, (previous, current) -> actualLens = current);
            KeyManager.getInstance().listen(zoomKey, this, true, (previous, current) ->
                actualZoom = current != null && Double.isFinite(current) && current > 0 ? current : null);
            gimbalAttitudeKey = KeyTools.createKey(GimbalKey.KeyGimbalAttitude, CAMERA);
            if (BuildConfig.CAPTURE_ONLY) {
                speedKey=KeyTools.createKey(FlightControllerKey.KeyAircraftVelocity);
                KeyManager.getInstance().listen(speedKey,this,true,(prev,value)->{
                    if (value!=null) speedEventAt=SystemClock.elapsedRealtime();
                });
            }
            posePolling=true;
            poseHandler.post(poseTick);
            gimbalYawKey = KeyTools.createKey(GimbalKey.KeyYawRelativeToAircraftHeading, CAMERA);
            aircraftAttitudeKey = KeyTools.createKey(FlightControllerKey.KeyAircraftAttitude);
            DJIKey<Attitude> key = gimbalAttitudeKey;
            KeyManager.getInstance().listen(key, this, true, (previous, current) ->
                updateGimbalPitch(current, "listener"));
            KeyManager.getInstance().listen(gimbalYawKey, this, true, (previous, current) -> updateGimbalYaw(current));
            KeyManager.getInstance().listen(aircraftAttitudeKey, this, true,
                (previous, current) -> updateAircraftHeading(current));
            main.postDelayed(() -> {
                if (key == gimbalAttitudeKey) requestGimbalPitch();
            }, 500);
        } else if (gimbalAttitudeKey != null) {
            posePolling=false;
            poseHandler.removeCallbacks(poseTick);
            poseReadPending.set(false);
            if (speedKey!=null) KeyManager.getInstance().cancelListen(speedKey,this);
            speedKey=null;
            speedEventAt=0;
            KeyManager.getInstance().cancelListen(lensKey, this);
            actualLens = null;
            actualZoom = null;
            KeyManager.getInstance().cancelListen(zoomKey, this);
            KeyManager.getInstance().cancelListen(gimbalAttitudeKey, this);
            KeyManager.getInstance().cancelListen(gimbalYawKey, this);
            KeyManager.getInstance().cancelListen(aircraftAttitudeKey, this);
            gimbalAttitudeKey = null;
            gimbalYawKey = null;
            aircraftAttitudeKey = null;
            gimbalPitch = null;
            gimbalYaw = null;
            gimbalNorthYaw = aircraftHeading = null;
            yawFallbackLogged = false;
        }
    }

    @Override public void groundMarkerEnabled(boolean enabled) {
        markerRequested = enabled;
        refreshGroundMarker();
    }

    private void refreshGroundMarker() {
        boolean wanted = registered && connected && markerRequested;
        if (wanted == markerAttached) return;
        ICameraStreamManager camera = MediaDataCenter.getInstance().getCameraStreamManager();
        markerAttached = wanted;
        ++markerGeneration;
        marker = null;
        refreshFlightMonitoring();
        if (wanted) camera.addFrameListener(CAMERA, ICameraStreamManager.FrameFormat.NV21, markerFrames);
        else camera.removeFrameListener(markerFrames);
    }

    @Override public GroundMarker groundMarker() { return marker; }
    @Override public boolean mannequinFlightActive() { return mannequinFlight.active(); }
    @Override public String mannequinFlightStatus() { return mannequinFlight.status(); }
    @Override public boolean captureOnly() { return BuildConfig.CAPTURE_ONLY; }
    @Override public void startMannequinFlight() {
        if (!BuildConfig.CAPTURE_ONLY) mannequinFlight.start();
    }
    @Override public void stopMannequinFlight(String reason) { mannequinFlight.stop(reason); }
    @Override public boolean mannequinFollowEnabled() { return mannequinFlight.following(); }
    @Override public void setMannequinFollow(boolean enabled) { mannequinFlight.setFollow(enabled); }
    private void refreshFlightMonitoring() {
        mannequinFlight.monitor(registered && connected && (markerAttached || uavFlightRequested));
    }

    @Override public void monitorUavFlight(boolean enabled) {
        uavFlightRequested = enabled;
        refreshFlightMonitoring();
    }
    @Override public void observeUavFlight(ImageFollow.Box ray, String id, long observedAt, long receivedAt) {
        mannequinFlight.observeUav(ray, id, observedAt, receivedAt);
    }
    @Override public boolean uavFlightActive() { return mannequinFlight.uavActive(); }
    @Override public String uavFlightStatus() { return mannequinFlight.uavStatus(); }
    @Override public void startUavFlight() {
        if (!BuildConfig.CAPTURE_ONLY && uavFlightRequested && !markerAttached) mannequinFlight.beginUav();
    }
    @Override public void stopUavFlight(String reason) {
        if (mannequinFlight.uavActive()) mannequinFlight.stop(reason);
    }

    private synchronized void updateGimbalPitch(Attitude value, String source) {
        Double pitch = value == null ? null : value.getPitch();
        if (!connected || pitch == null || !Double.isFinite(pitch)) return;
        if (gimbalPitch == null) Log.i(TAG, "gimbal_attitude_ready " + source + " pitch=" + pitch);
        gimbalPitch = pitch;
        gimbalNorthYaw = value.getYaw();
        gimbalPitchAt = SystemClock.elapsedRealtime();
        Double yaw=value.getYaw(),roll=value.getRoll();
        if (yaw!=null && roll!=null) {
            BiConsumer<String,JSONObject> recorder=audit;
            if (recorder!=null && gimbalPitchAt-lastPoseAudit>=40) {
                lastPoseAudit=gimbalPitchAt;
                try { recorder.accept("gimbal_pose",new JSONObject().put("pose_at_elapsed_ms",gimbalPitchAt)
                    .put("pitch_deg",pitch).put("north_yaw_deg",yaw).put("roll_deg",roll)
                    .put("clock","SDK callback receipt").put("source",source)); }
                catch (Exception ignored) { }
            }
        }
    }

    @Override public Double actualGimbalPitch() {
        return connected && SystemClock.elapsedRealtime() - gimbalPitchAt <= 1500 ? gimbalPitch : null;
    }

    private void updateGimbalYaw(Double value) {
        if (!connected || value == null || !Double.isFinite(value)) return;
        if (gimbalYaw == null) Log.i(TAG, "gimbal_body_yaw_ready yaw=" + value);
        gimbalYaw = Math.IEEEremainder(value, 360.);
        gimbalYawAt = SystemClock.elapsedRealtime();
    }

    @Override public Double actualGimbalYaw() {
        long now = SystemClock.elapsedRealtime();
        if (!connected) return null;
        if (now - gimbalYawAt <= 1500 && gimbalYaw != null) return gimbalYaw;
        Double camera = gimbalNorthYaw, heading = aircraftHeading;
        if (camera == null || heading == null || !Double.isFinite(camera) || !Double.isFinite(heading)
                || now - gimbalPitchAt > 1500 || now - aircraftHeadingAt > 1500
                || Math.abs(gimbalPitchAt - aircraftHeadingAt) > 500) return null;
        double yaw = Math.IEEEremainder(camera - heading, 360.);
        if (!yawFallbackLogged) {
            yawFallbackLogged = true;
            Log.i(TAG, "gimbal_body_yaw_derived yaw=" + yaw);
        }
        return yaw;
    }

    private void updateAircraftHeading(Attitude value) {
        Double yaw = value == null ? null : value.getYaw();
        if (!connected || yaw == null || !Double.isFinite(yaw)) return;
        aircraftHeading = yaw;
        aircraftHeadingAt = SystemClock.elapsedRealtime();
    }

    @Override public void requestGimbalPitch() {
        readGimbalPose();
        requestBodyYaw();
    }

    private void readGimbalPose() {
        DJIKey<Attitude> key = gimbalAttitudeKey;
        if (!registered || !connected || key == null) return;
        long now=SystemClock.elapsedRealtime();
        if (poseReadPending.get() && now-poseReadStarted>500) poseReadPending.set(false);
        if (!poseReadPending.compareAndSet(false,true)) return;
        poseReadStarted=now;
        KeyManager.getInstance().getValue(key, new CommonCallbacks.CompletionCallbackWithParam<Attitude>() {
            @Override public void onSuccess(Attitude value) {
                if (key==gimbalAttitudeKey && registered && connected) updateGimbalPitch(value, "read");
                poseReadPending.set(false);
            }
            @Override public void onFailure(IDJIError error) {
                poseReadPending.set(false);
                Log.w(TAG, "gimbal_attitude_read_failure " + code(error));
            }
        });
    }

    private void requestBodyYaw() {
        DJIKey<Double> yawKey = gimbalYawKey;
        if (yawKey != null) KeyManager.getInstance().getValue(yawKey, new CommonCallbacks.CompletionCallbackWithParam<Double>() {
            @Override public void onSuccess(Double value) { updateGimbalYaw(value); }
            @Override public void onFailure(IDJIError ignored) { }
        });
        DJIKey<Attitude> aircraftKey = aircraftAttitudeKey;
        if (aircraftKey != null && actualGimbalYaw() == null) {
            KeyManager.getInstance().getValue(aircraftKey, new CommonCallbacks.CompletionCallbackWithParam<Attitude>() {
                @Override public void onSuccess(Attitude value) { updateAircraftHeading(value); }
                @Override public void onFailure(IDJIError ignored) { }
            });
        }
    }

    @Override public void stepGimbal(double pitch, double yaw, GimbalResult result) {
        if (!registered || !connected || !Double.isFinite(pitch) || !Double.isFinite(yaw)
                || Math.max(Math.abs(pitch), Math.abs(yaw)) > GimbalFollow.MAX_STEP_DEGREES) {
            result.done("云台未连接或角度无效");
            return;
        }
        GimbalAngleRotation step = new GimbalAngleRotation();
        step.setMode(GimbalAngleRotationMode.RELATIVE_ANGLE);
        step.setPitch(pitch);
        step.setPitchIgnored(pitch == 0);
        step.setRollIgnored(true);
        step.setYaw(yaw);
        step.setYawIgnored(yaw == 0);
        step.setDuration(.22);
        KeyManager.getInstance().performAction(KeyTools.createKey(GimbalKey.KeyRotateByAngle, CAMERA),
            step, new CommonCallbacks.CompletionCallbackWithParam<EmptyMsg>() {
                @Override public void onSuccess(EmptyMsg response) { result.done(null); }
                @Override public void onFailure(IDJIError error) { result.done(code(error)); }
            });
    }

    @Override public void videoSurface(Surface surface, int width, int height) {
        requestedSurface = surface;
        surfaceWidth = width;
        surfaceHeight = height;
        refreshVideo();
    }

    @Override public int[] videoSize() { return previewSession.size(); }

    @Override public void setAudit(BiConsumer<String, JSONObject> recorder) {
        audit = recorder;
        mannequinFlight.setAudit(recorder);
        posePolling=recorder!=null && registered && connected && gimbalAttitudeKey!=null;
        poseHandler.removeCallbacks(poseTick);
        if (posePolling) poseHandler.post(poseTick);
    }

    @Override public Double zoomRatio() {
        return zoomLensConfirmed() ? actualZoom : wideLensConfirmed() ? 1.0 : null;
    }

    @Override public void selectZoomRatio(double ratio, GimbalResult result) {
        if (!registered || !connected || !zoomLensConfirmed()) {
            result.done("变焦镜头未确认");
            return;
        }
        AtomicBoolean finished = new AtomicBoolean();
        GimbalResult once = error -> { if (finished.compareAndSet(false, true)) result.done(error); };
        main.postDelayed(() -> once.done("变焦倍率回读超时"), 4500);
        KeyManager.getInstance().setValue(zoomKey, ratio, new CommonCallbacks.CompletionCallback() {
            @Override public void onSuccess() {
                KeyManager.getInstance().getValue(zoomKey, new CommonCallbacks.CompletionCallbackWithParam<Double>() {
                    @Override public void onSuccess(Double value) {
                        actualZoom = value != null && Double.isFinite(value) && value > 0 ? value : null;
                        once.done(actualZoom != null && Math.abs(actualZoom - ratio) <= .15
                            ? null : "当前倍率与请求不一致");
                    }
                    @Override public void onFailure(IDJIError error) { once.done(code(error)); }
                });
            }
            @Override public void onFailure(IDJIError error) { once.done(code(error)); }
        });
    }

    @Override public String cameraLens() {
        CameraVideoStreamSourceType lens = actualLens;
        return lens == null ? "unknown" : lens.name();
    }

    @Override public boolean zoomLensConfirmed() {
        return actualLens == CameraVideoStreamSourceType.ZOOM_CAMERA;
    }

    @Override public synchronized void startRecording(File folder) throws IOException {
        if (!registered || !connected || !receivingVideo) throw new IOException("等待相机图传");
        if (recording != null && !recording.finished()) throw new IOException("上一段录像仍在保存");
        recording = new CameraRecording(folder);
    }

    @Override public void stopRecording() {
        CameraRecording active = recording;
        if (active != null) active.stop();
    }

    @Override public boolean recordingFinished() {
        CameraRecording active = recording;
        return active == null || active.finished();
    }

    @Override public String recordingStatus() {
        CameraRecording active = recording;
        return active == null ? "" : active.status();
    }

    @Override public boolean wideLensConfirmed() { return actualLens == CameraVideoStreamSourceType.WIDE_CAMERA; }

    @Override public void selectCameraLens(boolean zoom, GimbalResult result) {
        if (!registered || !connected) {
            result.done("飞行器未连接");
            return;
        }
        CameraVideoStreamSourceType desired = zoom ? CameraVideoStreamSourceType.ZOOM_CAMERA
            : CameraVideoStreamSourceType.WIDE_CAMERA;
        AtomicBoolean finished = new AtomicBoolean();
        GimbalResult once = error -> { if (finished.compareAndSet(false, true)) result.done(error); };
        main.postDelayed(() -> once.done("镜头回读超时"), 3500);
        KeyManager.getInstance().setValue(lensKey, desired, new CommonCallbacks.CompletionCallback() {
            @Override public void onSuccess() {
                KeyManager.getInstance().getValue(lensKey,
                    new CommonCallbacks.CompletionCallbackWithParam<CameraVideoStreamSourceType>() {
                        @Override public void onSuccess(CameraVideoStreamSourceType readback) {
                            actualLens = readback;
                            once.done(readback == desired ? null : "镜头与请求不一致");
                        }
                        @Override public void onFailure(IDJIError error) { once.done(code(error)); }
                    });
            }
            @Override public void onFailure(IDJIError error) { once.done(code(error)); }
        });
    }

    private void refreshVideo() {
        if (attachedSurface == null && (!registered || !connected || requestedSurface == null)) return;
        ICameraStreamManager camera = MediaDataCenter.getInstance().getCameraStreamManager();
        if (attachedSurface != null && (!registered || !connected || attachedSurface != requestedSurface)) {
            camera.removeCameraStreamSurface(attachedSurface);
            attachedSurface = null;
            if (receivingVideo) camera.removeReceiveStreamListener(streamListener);
            receivingVideo = false;
            previewSession.detach();
        }
        if (!registered || !connected || requestedSurface == null || !requestedSurface.isValid()) return;
        if (attachedSurface != requestedSurface || attachedWidth != surfaceWidth || attachedHeight != surfaceHeight) {
            camera.putCameraStreamSurface(CAMERA, requestedSurface, surfaceWidth, surfaceHeight,
                                          ICameraStreamManager.ScaleType.CENTER_INSIDE);
            attachedSurface = requestedSurface;
            attachedWidth = surfaceWidth;
            attachedHeight = surfaceHeight;
            Log.i(TAG, "native_surface_bound " + surfaceWidth + "x" + surfaceHeight);
        }
        if (!receivingVideo) receiveVideo(camera, previewSession.attach(), false);
    }

    private Pipeline pipeline() throws IOException {
        IPipelineManager manager = PipelineManager.getInstance();
        Pipeline link = manager.getPipelines().get(CHANNEL);
        if (link != null && link.getPipelineState() == PipelineState.CONNECTED) return link;

        PipelineDeviceType[] routes = {PipelineDeviceType.ONBOARD, PipelineDeviceType.PAYLOAD};
        for (PipelineDeviceType type : routes) {
            int generation = session.get();
            route = type;
            IDJIError error = manager.connectPipeline(CHANNEL, type, RELIABLE);
            if (error != null) {
                Log.w(TAG, "mop_connect_failure " + type + " " + code(error));
                continue;
            }
            long deadline = SystemClock.elapsedRealtime() + 1900;
            while (SystemClock.elapsedRealtime() < deadline && generation == session.get()) {
                link = manager.getPipelines().get(CHANNEL);
                if (link != null && link.getPipelineState() == PipelineState.CONNECTED) {
                    update("已通过 MOP 连接妙算 3", "mop_connected " + type);
                    return link;
                }
                SystemClock.sleep(55);
            }
            manager.disconnectPipeline(CHANNEL, type, RELIABLE);
        }
        throw new IOException("等待妙算 3 的 MOP 通道");
    }

    private final class Reader {
    private final byte[] receive = new byte[16384];
    private int received, cursor;
    private byte[] read(Pipeline link, int length, long deadline, int generation) throws IOException {
        byte[] bytes = new byte[length];
        int total = 0;
        while (total < length) {
            if (session.get() != generation || SystemClock.elapsedRealtime() > deadline)
                throw new IOException("MOP 接收超时");
            if (cursor == received) {
                DataResult fragment = link.readData(receive);
                received = fragment.getLength();
                cursor = 0;
                if (received <= 0) {
                    received = 0;
                    if (link.getPipelineState() != PipelineState.CONNECTED)
                        throw new IOException("MOP 通道已断开");
                    SystemClock.sleep(5);
                    continue;
                }
                if (received > receive.length) throw new IOException("MOP 数据长度异常");
            }
            int count = Math.min(length - total, received - cursor);
            System.arraycopy(receive, cursor, bytes, total, count);
            cursor += count;
            total += count;
        }
        return bytes;
    }

    }
    private static final int CONTROL=6471;
    private int activePort=CONTROL;
    private Pipeline commandLink;
    private int commandSession=-1;
    private volatile long minimumEpoch=-1;
    private volatile int lastEpoch=-1;
    private synchronized Reply control(int op,long sequence,int item,int generation) throws IOException {
        if(op!=3) return controlOnce(op,sequence,item,generation);
        final int epoch=lastEpoch;
        final long id=SystemClock.elapsedRealtimeNanos();
        if(epoch<0) throw new IOException("No observed selection epoch");
        try {
            return controlOnce(op,id,epoch,generation);
        } catch(IOException lost) {
            // Both attempts address exactly the same selection. The board deduplicates an applied clear.
            if(generation!=session.get() || !registered || !connected || lastEpoch!=epoch) throw lost;
            activePort=activePort==CONTROL ? CONTROL+1 : CONTROL;
            controls.received=controls.cursor=0;
            Log.i(TAG,"clear_failover "+activePort);
            if(generation!=session.get() || lastEpoch!=epoch) throw lost;
            Reply response=controlOnce(op,id,epoch,generation);
            Log.i(TAG,"clear_retry_completed");
            return response;
        }
    }
    private Reply controlOnce(int op,long sequence,int item,int generation) throws IOException {
        long startControl=SystemClock.elapsedRealtimeNanos();
        int port=activePort;
        IPipelineManager manager=PipelineManager.getInstance();
        if (!connected || !registered || generation!=session.get()) throw new IOException("offline");
        Pipeline link=commandSession==generation ? commandLink : null;
        boolean cached=link!=null;
        if(link==null) link=manager.getPipelines().get(activePort);
        long found=SystemClock.elapsedRealtimeNanos(),checked=0,connectedAt=0,ready=0,returned=0;
        String prior="null",failure="";
        try {
            // Only clear is idempotent and epoch-checked. A failed write invalidates
            // the cached handle and retries the same request on the standby port.
            boolean fastClear=op==3 && cached && commandSession==generation
                    && generation==session.get() && item==lastEpoch && item>=0;
            PipelineState state=fastClear || link==null ? null : link.getPipelineState();
            prior=fastClear ? "cached_clear" : String.valueOf(state);
            checked=SystemClock.elapsedRealtimeNanos();
            if(!fastClear && state!=PipelineState.CONNECTED) {
                controls.received=controls.cursor=0;
                IDJIError error=manager.connectPipeline(activePort,PipelineDeviceType.PAYLOAD,RELIABLE);
                connectedAt=SystemClock.elapsedRealtimeNanos();
                if(error!=null) throw new IOException(code(error));
                long until=SystemClock.elapsedRealtime()+2000;
                do {
                    link=manager.getPipelines().get(activePort);
                    if(link!=null && link.getPipelineState()==PipelineState.CONNECTED) break;
                    SystemClock.sleep(30);
                } while(SystemClock.elapsedRealtime()<until && generation==session.get());
                if(link==null || link.getPipelineState()!=PipelineState.CONNECTED) throw new IOException("control timeout");
            }
            commandLink=link;
            commandSession=generation;
            ready=SystemClock.elapsedRealtimeNanos();
            Reply ack=transmit(link,op,sequence,item,generation,controls);
            returned=SystemClock.elapsedRealtimeNanos();
            if(op!=4 && ack.status==200) {
                long epoch=Long.parseLong(new String(ack.payload,java.nio.charset.StandardCharsets.US_ASCII));
                if(epoch<0 || session.get()!=generation) throw new IOException("stale ack");
                if(op==3 && epoch!=item+1L) throw new IOException("wrong clear epoch");
                minimumEpoch=epoch;
                lastEpoch=(int)epoch;
            }
            return ack;
        } catch(IOException | RuntimeException error) {
            failure=error.toString();
            commandLink=null;
            manager.disconnectPipeline(activePort,PipelineDeviceType.PAYLOAD,RELIABLE);
            Log.w(TAG,"control_failure "+error);

            throw new IOException(error);
        } finally {
            BiConsumer<String,JSONObject> sink=audit;
            if(sink!=null) try {
                sink.accept("command_stage",new JSONObject().put("op",op).put("id",sequence).put("port",port)
                    .put("start",startControl).put("found",found).put("checked",checked).put("connectedAt",connectedAt)
                    .put("ready",ready).put("returned",returned).put("cached",cached).put("prior",prior).put("failure",failure));
            } catch(org.json.JSONException ignored) {}
        }
    }
    private final AtomicInteger urgent=new AtomicInteger();
    private boolean yieldObservation(String where) {
        if(urgent.get()==0) return false;
        BiConsumer<String,JSONObject> sink=audit;
        if(sink!=null) try {
            sink.accept("observation_yield",new JSONObject().put("where",where)
                .put("ticket",ticket).put("pending",pending).put("width",batchWidth));
        } catch(org.json.JSONException ignored) {}
        return true;
    }
    @Override public Reply exchange(int operation, long sequence, int item) throws IOException {
        if(operation==2 || operation==3) {
            urgent.incrementAndGet();
            try { return control(operation,sequence,item,session.get()); }
            finally { urgent.decrementAndGet(); }
        }
        long waiting = SystemClock.elapsedRealtimeNanos();
        exchangeLock.lock();
        double lockMs = (SystemClock.elapsedRealtimeNanos()-waiting)/1e6;
        try {
            if (!registered || !connected) throw new IOException(status);
            int generation = session.get();
            if (requestsInSession != generation) {
                observations.received = observations.cursor = 0;
                requestsInSession = generation;
                checkedPipeline = null;
            }
            if(operation==5 && yieldObservation("lookup"))
                return new Reply(204,new byte[0]);
            Pipeline link = pipeline();
            if (checkedPipeline != link) {
                Reply test = transmit(link, 4, -1, -1, generation);
                if (test.status != 200 || test.payload.length != 0) {
                    throw new IOException("妙算 3 双向测试失败");
                }
                checkedPipeline = link;
                observationLinkId++;
                new Thread(()->{
                    for(int attempt=0;attempt<3 && session.get()==generation;attempt++){
                        SystemClock.sleep(350);
                        try {
                            Log.i(TAG,"control_ready "+control(4,-1,-1,generation).status);
                            break;
                        } catch(IOException ignored) {}
                    }
                },"ground-control").start();
                Log.i(TAG, "mop_roundtrip_ok");
            }
            {
                if (batchLink!=link || batchSession!=generation) {
                    batchLink=link; batchSession=generation; pending=0; trackingWindow=false; readNotBefore=0;
                    minimumEpoch=lastEpoch=-1;
                    bound=Long.MIN_VALUE; ingressBound=Long.MIN_VALUE; board=""; seq=-1;
                }
                if(operation==5 && item==1 && sequence>=-1) return nextGround(link,generation);
                while(pending>0) readGround(link,generation);
                trackingWindow=false;
            }
            Reply response = transmit(link, operation, sequence, item, generation);
            // Paired zoom and UAV discovery keep their original single-response protocol.
            if (response.status==200 && (operation==5 || operation==1 && sequence>=-1)) {
                try {
                    int off=operation==1?4:0;
                    int n=off==0?response.payload.length:ByteBuffer.wrap(response.payload).getInt();
                    JSONObject meta=new JSONObject(new String(response.payload,off,n,java.nio.charset.StandardCharsets.UTF_8));
                    int epoch=meta.getInt("selection_epoch");
                    if (epoch<minimumEpoch) return new Reply(204,new byte[0]);
                    lastEpoch=Math.max(lastEpoch,epoch);
                } catch(Exception invalid) { throw new IOException("metadata epoch",invalid); }
            }
            response.lockMs = lockMs;
            return response;
        } catch (IOException error) {
            if (route != null) closeLink();
            throw error;
        } finally {
            exchangeLock.unlock();
        }
    }

    private long observationLinkId;
    private Pipeline batchLink;
    private int batchSession, pending, batchWidth;
    private boolean trackingWindow;
    private long readNotBefore, pacedNs;
    private long ingressBound=Long.MIN_VALUE, ingressAt;
    private long requestAt, ticket=2000000000L, bound, boundAt, seq=-1;
    private String board="";
    private Reply nextGround(Pipeline link,int generation) throws IOException {
        if(yieldObservation("before_batch")) return new Reply(204,new byte[0]);
        if(pending==0) {
            batchWidth=trackingWindow?12:6;
            if(ticket>2000009900L) ticket=2000000000L;
            byte[] request=ByteBuffer.allocate(20).putInt(MAGIC).putInt(6).putLong(ticket).putInt(batchWidth).array();
            requestAt=SystemClock.elapsedRealtimeNanos();
            DataResult result=link.writeData(request);
            if(result.getError()!=null || result.getLength()!=20) throw new IOException("ground write");
            pending=batchWidth;
            // Never issue another request here. The unread first ticket belongs
            // to this batch, even when its old epoch will be discarded.
            if(yieldObservation("first_read")) return new Reply(204,new byte[0]);
        }
        // Wait outside the SDK only for the early part of an expected frame
        // interval. Never postpone an already buffered response or change tickets.
        long start=SystemClock.elapsedRealtimeNanos();
        if(trackingWindow && observations.received==observations.cursor) {
            long remaining;
            while((remaining=readNotBefore-SystemClock.elapsedRealtimeNanos())>0) {
                if(generation!=session.get()) throw new IOException("expired observation");
                if(yieldObservation("paced")) return new Reply(204,new byte[0]);
                java.util.concurrent.locks.LockSupport.parkNanos(Math.min(2000000L,remaining));
            }
        }
        pacedNs=SystemClock.elapsedRealtimeNanos()-start;
        if(yieldObservation("last_check")) return new Reply(204,new byte[0]);
        readNotBefore=0;
        return readGround(link,generation);
    }
    private Reply readGround(Pipeline link,int generation) throws IOException {
        long readAt=SystemClock.elapsedRealtimeNanos();
        long deadline=SystemClock.elapsedRealtime()+2500;
        ByteBuffer header=ByteBuffer.wrap(observations.read(link,12,deadline,generation));
        if(header.getInt()!=MAGIC) throw new IOException("ground header");
        int status=header.getInt(),n=header.getInt();
        if(n<0 || n>LIMIT) throw new IOException("ground length");
        byte[] body=observations.read(link,n,deadline,generation);
        long now=SystemClock.elapsedRealtimeNanos(), expected=ticket++;
        int index=batchWidth-pending--;
        if(status!=200) {
            if(status!=204) throw new IOException("ground status "+status);
            return new Reply(status,body);
        }
        try {
            int wireLength=body.length;
            if(wireLength>0 && body[0]==0x78){
                java.util.zip.Inflater inflater=new java.util.zip.Inflater();
                try {
                    inflater.setInput(body);
                    byte[] inflated=new byte[32768];
                    int count=inflater.inflate(inflated);
                    if(!inflater.finished() || inflater.getRemaining()!=0) throw new IOException("invalid observation");
                    body=java.util.Arrays.copyOf(inflated,count);
                } catch(java.util.zip.DataFormatException ex){throw new IOException(ex);}
                finally {inflater.end();}
            }
            JSONObject d=new JSONObject(new String(body,java.nio.charset.StandardCharsets.UTF_8));
            d.put("wire_bytes",wireLength);
            String id=d.getString("board_id");
            long served=d.getLong("served_ns"),captured=d.getLong("decoded_at_monotonic_ns"),current=d.getLong("seq");
            if(id.isEmpty() || d.getLong("ticket")!=expected || served<captured || captured<=0) throw new IOException("ground order");
            if(!id.equals(board)) {board=id; seq=-1;bound=Long.MIN_VALUE; ingressBound=Long.MIN_VALUE;}
            if(current<=seq) throw new IOException("ground regression");
            seq=current;
            // Clock samples describe transport even if this first response
            // predates the command. Never publish or adopt its old target.
            final long ingress = d.getLong("ingress_ns");
            if (ingress <= 0 || ingress > served) throw new IOException("MOP timestamp");
            if(index==0 && (requestAt-served>bound || now-boundAt>3500000000L)) {
                bound=requestAt-served; boundAt=now;
            }
            // The request must leave the remote before it reaches the board.
            // A lower bound from ingress is tight without counting time spent
            // waiting for a frame on the board as clock offset.
            if (index == 0 && (requestAt - ingress > ingressBound || now - ingressAt > 3500000000L)) {
                ingressBound=requestAt-ingress; ingressAt=now;
            }
            if (ingressBound == Long.MIN_VALUE || now - ingressAt > 6000000000L)
                return new Reply(204, new byte[0]);
            final long receiveOnBoardClock = now - ingressBound;
            final double age = (receiveOnBoardClock - captured) / 1e6 + 5;
            if (age < 0 || receiveOnBoardClock < served - 5000000L)
                throw new IOException("ground clock");
            if(d.getLong("selection_epoch")<minimumEpoch) return new Reply(204,new byte[0]);
            lastEpoch=Math.max(lastEpoch,d.getInt("selection_epoch"));
            trackingWindow=d.has("track_id") && !"uav".equals(d.optString("selected_kind"));
            d.put("ground_width",batchWidth);
            d.put("ingress_age_ms", age);
            if (bound != Long.MIN_VALUE && now - boundAt <= 6000000000L)
                d.put("legacy_ground_age_ms", (now - bound - captured) / 1e6 + 5);
            if(trackingWindow && d.getLong("selection_epoch")==lastEpoch)
                readNotBefore=now+(long)(Math.max(0,72-2*Math.max(0,age-156))*1e6);
            d.put("paced_ms",pacedNs/1e6).put("observation_link",observationLinkId);
            d.put("read_at_ns",readAt).put("ground_age_ms",age).put("batch_index",index).put("ground_rx_ns",now).put("ground_request_ns",requestAt);
            return new Reply(200,d.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch(org.json.JSONException e) { throw new IOException(e); }
    }

    private Reply transmit(Pipeline link, int operation, long sequence, int item, int generation)
            throws IOException {
        return transmit(link,operation,sequence,item,generation,observations);
    }
    private Reply transmit(Pipeline link,int operation,long sequence,int item,int generation,Reader reader) throws IOException {
        if (session.get() != generation) throw new IOException("MOP 会话已关闭");
        byte[] request = ByteBuffer.allocate(20).putInt(MAGIC).putInt(operation)
            .putLong(sequence).putInt(item).array();
        long start = SystemClock.elapsedRealtimeNanos();
        DataResult sent = link.writeData(request);
        long written = SystemClock.elapsedRealtimeNanos();
        if (sent.getError() != null || sent.getLength() != request.length)
            throw new IOException("MOP 发送失败 " + code(sent.getError()));
        long deadline = SystemClock.elapsedRealtime() + 5000;
        ByteBuffer header = ByteBuffer.wrap(reader.read(link, 12, deadline, generation));
        if (header.getInt() != MAGIC) throw new IOException("MOP 响应格式异常");
        int statusCode = header.getInt(), size = header.getInt();
        if (size < 0 || size > LIMIT) throw new IOException("MOP 响应长度异常");
        long headerAt = SystemClock.elapsedRealtimeNanos();
        Reply response = new Reply(statusCode, reader.read(link, size, deadline, generation));
        response.writeMs = (written-start)/1e6;
        response.headerMs = (headerAt-written)/1e6;
        response.bodyMs = (SystemClock.elapsedRealtimeNanos()-headerAt)/1e6;
        return response;
    }

    @Override public void closeLink() {
        session.incrementAndGet();
        minimumEpoch=-1; lastEpoch=-1;
        PipelineManager.getInstance().disconnectPipeline(CONTROL+1,PipelineDeviceType.PAYLOAD,RELIABLE);
        PipelineManager.getInstance().disconnectPipeline(CONTROL,PipelineDeviceType.PAYLOAD,RELIABLE);
        PipelineDeviceType type = route;
        route = null;
        if (type != null) PipelineManager.getInstance().disconnectPipeline(CHANNEL, type, RELIABLE);
    }
}
