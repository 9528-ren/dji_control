package org.udta.fieldvision;

import android.os.Handler;
import android.os.SystemClock;
import android.util.Log;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

import dji.sdk.keyvalue.key.DJIKey;
import dji.sdk.keyvalue.key.FlightControllerKey;
import dji.sdk.keyvalue.key.GimbalKey;
import dji.sdk.keyvalue.key.KeyTools;
import dji.sdk.keyvalue.key.RemoteControllerKey;
import dji.sdk.keyvalue.value.common.Attitude;
import dji.sdk.keyvalue.value.common.ComponentIndexType;
import dji.sdk.keyvalue.value.common.EmptyMsg;
import dji.sdk.keyvalue.value.common.LocationCoordinate2D;
import dji.sdk.keyvalue.value.common.Velocity3D;
import dji.sdk.keyvalue.value.flightcontroller.FlightControlAuthority;
import dji.sdk.keyvalue.value.flightcontroller.FlightCoordinateSystem;
import dji.sdk.keyvalue.value.flightcontroller.RemoteControllerFlightMode;
import dji.sdk.keyvalue.value.flightcontroller.RollPitchControlMode;
import dji.sdk.keyvalue.value.flightcontroller.VerticalControlMode;
import dji.sdk.keyvalue.value.flightcontroller.VirtualStickFlightControlParam;
import dji.sdk.keyvalue.value.flightcontroller.YawControlMode;
import dji.sdk.keyvalue.value.gimbal.GimbalAngleRotation;
import dji.sdk.keyvalue.value.gimbal.GimbalAngleRotationMode;
import dji.v5.common.callback.CommonCallbacks;
import dji.v5.common.error.IDJIError;
import dji.v5.manager.KeyManager;
import dji.v5.manager.aircraft.virtualstick.VirtualStickManager;
import dji.v5.manager.aircraft.virtualstick.VirtualStickState;
import dji.v5.manager.aircraft.virtualstick.VirtualStickStateListener;
import dji.v5.manager.interfaces.IVirtualStickManager;

final class MannequinFlight {
    private java.util.function.BiConsumer<String, org.json.JSONObject> audit;

    void setAudit(java.util.function.BiConsumer<String, org.json.JSONObject> recorder) {
        audit = recorder;
    }

    private static final String TAG = "UDTA-Mannequin";
    private static final long TELEMETRY_LIMIT_MS = 1400;
    private final Handler main;
    private final Supplier<GroundMarker> markerSource;
    private final BooleanSupplier connected;
    private final Supplier<Double> bodyYaw;
    private final Runnable requestBodyYaw;
    private boolean monitoring, airborne, gps, requesting, releasePending;
    private Boolean motorsOn, lowBattery, failsafe, homeSet;
    private boolean takingOff, takeoffAcknowledged;
    private int generation;
    private final Integer[] sticks = new Integer[4];
    private Double height;
    private long altitudeAt, locationAt, attitudeAt, lastPoll;
    private long velocityAt, aircraftAttitudeAt, lastMotionAudit;
    private Velocity3D aircraftVelocity;
    private Attitude aircraftAttitude;
    private long lastAudit;
    private long takeoffAt, climbAt, lastFollowCommand, lastFollowFrame = -1;
    private boolean followEnabled, gimbalMovePending, yawRejected;
    private LocationCoordinate2D position, startPosition;
    private LocationCoordinate2D launchPosition;
    private Attitude gimbal;
    private MannequinApproach controller;
    private ImageFollow uavMission;
    private ImageFollow.Box uavRay;
    private String observedTrackId, missionTrackId;
    private long visualAt, lastVisualCaptureAt, latestObservationAt, lastConfirmedUavAt;
    private boolean uavEnableAccepted;
    private MannequinAscent ascent;
    private VirtualStickState authority;
    private RemoteControllerFlightMode rcFlightMode;
    private String status = "";
    private DJIKey<Attitude> attitudeKey;
    private DJIKey<Double> altitudeKey;
    private DJIKey<LocationCoordinate2D> positionKey;
    private final Runnable tick = this::update;

    private final VirtualStickStateListener authorityListener = new VirtualStickStateListener() {
        @Override public void onVirtualStickStateUpdate(VirtualStickState value) {
            main.post(() -> {
                if (!monitoring) return;
                authority = value;
                if ((ascent != null || controller != null || (uavMission != null && !requesting))
                        && !hasAuthority()) stop("飞控已收回控制权");
            });
        }

        @Override public void onChangeReasonUpdate(
                dji.sdk.keyvalue.value.flightcontroller.FlightControlAuthorityChangeReason reason) {
            Log.i(TAG, "authority " + reason);
        }
    };

    MannequinFlight(Handler main, Supplier<GroundMarker> markerSource, BooleanSupplier connected,
                    Supplier<Double> bodyYaw, Runnable requestBodyYaw) {
        this.main = main;
        this.markerSource = markerSource;
        this.connected = connected;
        this.bodyYaw = bodyYaw;
        this.requestBodyYaw = requestBodyYaw;
    }

    void monitor(boolean enabled) {
        if (enabled == monitoring) return;
        monitoring = enabled;
        if (!enabled) {
            followEnabled = false;
            stop("退出靶标模式");
            KeyManager.getInstance().cancelListen(this);
            manager().removeVirtualStickStateListener(authorityListener);
            authority = null;
            rcFlightMode = null;
            altitudeAt = locationAt = attitudeAt = 0;
            velocityAt = aircraftAttitudeAt = lastMotionAudit = 0;
            aircraftVelocity = null;
            aircraftAttitude = null;
            airborne = gps = false;
            motorsOn = lowBattery = failsafe = homeSet = null;
            java.util.Arrays.fill(sticks, null);
            return;
        }
        status = "";
        manager().setVirtualStickStateListener(authorityListener);
        watch(KeyTools.createKey(FlightControllerKey.KeyIsFlying), value -> airborne = Boolean.TRUE.equals(value));
        watch(KeyTools.createKey(FlightControllerKey.KeyAreMotorsOn), value -> motorsOn = value);
        watch(KeyTools.createKey(FlightControllerKey.KeyIsLowBatteryWarning), value -> lowBattery = value);
        watch(KeyTools.createKey(FlightControllerKey.KeyIsFailSafe), value -> failsafe = value);
        watch(KeyTools.createKey(FlightControllerKey.KeyIsHomeLocationSet), value -> homeSet = value);
        watch(KeyTools.createKey(FlightControllerKey.KeyGPSIsValid), value -> gps = Boolean.TRUE.equals(value));
        watch(KeyTools.createKey(FlightControllerKey.KeyRemoteControllerFlightMode), value -> {
            rcFlightMode = value;
            if (uavMission != null && rcModeIssue() != null) stop(rcModeIssue());
        });
        altitudeKey = KeyTools.createKey(FlightControllerKey.KeyAltitude);
        positionKey = KeyTools.createKey(FlightControllerKey.KeyAircraftLocation);
        watch(altitudeKey, this::updateAltitude);
        watch(positionKey, this::updatePosition);
        // Observation only: actual aircraft response must be distinct from commands.
        watch(KeyTools.createKey(FlightControllerKey.KeyAircraftVelocity), value -> {
            aircraftVelocity = value;
            velocityAt = SystemClock.elapsedRealtime();
            recordMotion();
        });
        watch(KeyTools.createKey(FlightControllerKey.KeyAircraftAttitude), value -> {
            aircraftAttitude = value;
            aircraftAttitudeAt = SystemClock.elapsedRealtime();
            recordMotion();
        });
        attitudeKey = KeyTools.createKey(GimbalKey.KeyGimbalAttitude, ComponentIndexType.LEFT_OR_MAIN);
        watch(attitudeKey, this::setGimbal);
        watchStick(KeyTools.createKey(RemoteControllerKey.KeyStickLeftHorizontal), 0);
        watchStick(KeyTools.createKey(RemoteControllerKey.KeyStickLeftVertical), 1);
        watchStick(KeyTools.createKey(RemoteControllerKey.KeyStickRightHorizontal), 2);
        watchStick(KeyTools.createKey(RemoteControllerKey.KeyStickRightVertical), 3);
        watch(KeyTools.createKey(RemoteControllerKey.KeyPauseButtonDown), value -> {
            if (Boolean.TRUE.equals(value)) stop("飞手按下暂停键");
        });
    }

    private <T> void watch(DJIKey<T> key, Consumer<T> consumer) {
        KeyManager.getInstance().listen(key, this, true,
            (previous, value) -> main.post(() -> { if (monitoring) consumer.accept(value); }));
    }

    private void watchStick(DJIKey<Integer> key, int index) {
        watch(key, value -> {
            sticks[index] = value;
            if (value != null && Math.abs(value) > 35) stop("飞手拨杆接管");
        });
    }

    private boolean sticksNeutral() {
        for (Integer stick : sticks) if (stick == null || Math.abs(stick) > 35) return false;
        return true;
    }

    private void setGimbal(Attitude value) {
        if (value != null) {
            gimbal = value;
            attitudeAt = SystemClock.elapsedRealtime();
        }
    }


    private void updateAltitude(Double value) {
        if (value == null || !Double.isFinite(value)) return;
        height = value;
        altitudeAt = SystemClock.elapsedRealtime();
    }

    private void updatePosition(LocationCoordinate2D value) {
        if (!validPosition(value)) return;
        position = value;
        locationAt = SystemClock.elapsedRealtime();
    }

    private void recordMotion() {
        long now = SystemClock.elapsedRealtime();
        if (audit == null || now - lastMotionAudit < 100) return;
        lastMotionAudit = now;
        org.json.JSONObject details = new org.json.JSONObject();
        try {
            details.put("track_id", missionTrackId).put("status", status)
                .put("in_air", airborne).put("height_m", height);
            appendMotion(details, now);
            audit.accept("aircraft_motion", details);
        } catch (org.json.JSONException ignored) { }
    }

    private void appendMotion(org.json.JSONObject details, long now) throws org.json.JSONException {
        details.put("velocity_age_ms", aircraftVelocity == null ? -1 : now - velocityAt)
            .put("aircraft_attitude_age_ms", aircraftAttitude == null ? -1 : now - aircraftAttitudeAt);
        if (aircraftVelocity != null) {
            putFinite(details, "actual_north_mps", aircraftVelocity.getX());
            putFinite(details, "actual_east_mps", aircraftVelocity.getY());
            putFinite(details, "actual_down_mps", aircraftVelocity.getZ());
        }
        if (aircraftAttitude != null) {
            putFinite(details, "aircraft_pitch_deg", aircraftAttitude.getPitch());
            putFinite(details, "aircraft_roll_deg", aircraftAttitude.getRoll());
            putFinite(details, "aircraft_yaw_deg", aircraftAttitude.getYaw());
        }
    }

    private static void putFinite(org.json.JSONObject details, String key, Double value)
            throws org.json.JSONException {
        details.put(key, value != null && Double.isFinite(value) ? value : org.json.JSONObject.NULL);
    }

    private <T> void readHardware(DJIKey<T> key, Consumer<T> consumer) {
        KeyManager.getInstance().getValue(key, new CommonCallbacks.CompletionCallbackWithParam<T>() {
            @Override public void onSuccess(T value) {
                main.post(() -> { if (monitoring) consumer.accept(value); });
            }
            @Override public void onFailure(IDJIError ignored) { }
        });
    }

    private void pollGimbal(long now) {
        if (now - lastPoll < 700 || !monitoring || attitudeKey == null) return;
        lastPoll = now;
        requestBodyYaw.run();
        if (now - altitudeAt >= 550) readHardware(altitudeKey, this::updateAltitude);
        if (now - locationAt >= 550) readHardware(positionKey, this::updatePosition);
        KeyManager.getInstance().getValue(attitudeKey, new CommonCallbacks.CompletionCallbackWithParam<Attitude>() {
            @Override public void onSuccess(Attitude value) {
                main.post(() -> { if (monitoring) setGimbal(value); });
            }
            @Override public void onFailure(IDJIError ignored) { }
        });
    }

    private String navigationIssue(long now) {
        if (!monitoring || !connected.getAsBoolean()) return "飞行器未连接";
        if (!gps || now - locationAt > TELEMETRY_LIMIT_MS || !validPosition(position))
            return "等待有效卫星定位";
        if (!Boolean.TRUE.equals(homeSet)) return "等待返航点建立";
        if (!Boolean.FALSE.equals(lowBattery) || !Boolean.FALSE.equals(failsafe))
            return "请检查低电量和飞控保护状态";
        if (height == null || !Double.isFinite(height) || now - altitudeAt > TELEMETRY_LIMIT_MS)
            return "等待有效高度读数";
        if (!sticksNeutral()) return "等待遥控器摇杆回中读数";
        return null;
    }

    private String telemetryIssue(long now) {
        String issue = navigationIssue(now);
        if (issue != null) return issue;
        if (!airborne || !MannequinApproach.usableHeight(height)) return "等待 10 米定高";
        return gimbalUsable(now) ? null : "等待有效云台姿态";
    }

    private boolean gimbalUsable(long now) {
        return gimbal != null && now - attitudeAt <= TELEMETRY_LIMIT_MS && gimbal.getPitch() != null
            && Double.isFinite(gimbal.getPitch()) && gimbal.getRoll() != null && Math.abs(gimbal.getRoll()) <= 4
            && gimbal.getYaw() != null && Double.isFinite(gimbal.getYaw());
    }

    boolean following() { return followEnabled; }

    void setFollow(boolean enabled) {
        if (followEnabled == enabled) return;
        followEnabled = enabled;
        lastFollowFrame = -1;
        yawRejected = false;
        if (!enabled && active()) stop("飞手关闭云台随动");
    }

    private boolean targetVisible(GroundMarker marker, long now) {
        return followEnabled && marker != null && marker.fresh(now)
            && Math.abs(marker.x() - .5) < .40 && Math.abs(marker.y() - .5) < .43;
    }

    String status() {
        long now = SystemClock.elapsedRealtime();
        pollGimbal(now);
        GroundMarker marker = markerSource.get();
        if (!active() && targetVisible(marker, now) && gimbalUsable(now)) followMarker(marker, now, false);
        if (!status.isEmpty()) return status;
        String issue = airborne ? telemetryIssue(now) : navigationIssue(now);
        return issue == null ? (airborne ? "假人靶标实飞已就绪" : "等待点选假人靶标") : issue;
    }

    boolean active() { return takingOff || requesting || ascent != null || controller != null || uavMission != null; }

    void observeUav(ImageFollow.Box ray, String trackId, long observedAt, long receivedAt) {
        boolean identityMissing = trackId == null || trackId.isEmpty();
        if (uavMission != null && !missionTrackId.equals(trackId)
                && !identityMissing) {
            stop("原锁定身份已失效");
        }
        uavRay = uavMission != null && identityMissing ? null : ray;
        observedTrackId = trackId;
        latestObservationAt = uavMission != null && identityMissing ? 0 : observedAt;
        if (receivedAt > visualAt) visualAt = receivedAt;
        if (observedAt > lastVisualCaptureAt) lastVisualCaptureAt=observedAt;
        long now=SystemClock.elapsedRealtime();
        if (uavRay!=null && uavRay.fresh(now)) {
            if (!uavRay.person) lastConfirmedUavAt=now;
            if (uavMission!=null) {
                String reason=uavMission.termination(uavRay,gimbalUsable(now)?gimbal.getPitch():Double.NaN);
                if (reason!=null) { stop(reason); return; }
            }
        }
        // Consume a fresh frame before the next control tick can age it out.
        if (uavMission != null && !requesting && uavAuthorityConfirmed()) {
            main.removeCallbacks(tick);
            update();
        }
    }

    boolean uavActive() { return uavMission != null; }

    String uavStatus() {
        long now = SystemClock.elapsedRealtime();
        pollGimbal(now);
        if (!status.isEmpty()) return status;
        String issue = navigationIssue(now);
        return issue == null ? (airborne ? "等待选择居中跟随" : "请先由飞手起飞") : issue;
    }

    private String rcModeIssue() {
        return rcFlightMode == null || rcFlightMode == RemoteControllerFlightMode.UNKNOWN
            || rcFlightMode == RemoteControllerFlightMode.P ? null : "请切换到定位挡，当前挡位 " + rcFlightMode;
    }

    private String uavTelemetryIssue(long now) {
        String issue = navigationIssue(now);
        if (issue != null) return issue;
        if (!airborne) return "请先由飞手手动起飞";
        if (UavObliqueMission.linkExpired(now, visualAt)) return "视觉链路中断";
        return rcModeIssue();
    }

    void beginUav() {
        if (active() || releasePending) {
            Log.i(TAG, "uav_start_blocked busy_or_releasing");
            return;
        }
        long now = SystemClock.elapsedRealtime();
        FlightControlAuthority owner = authority == null ? null : authority.getCurrentFlightControlAuthorityOwner();
        String issue = uavTelemetryIssue(now);
        if (issue != null) {
            rejectUavStart(issue);
            return;
        }
        if (uavRay == null) {
            rejectUavStart("请先保持目标锁定");
            return;
        }
        if (observedTrackId == null || observedTrackId.isEmpty()) {
            rejectUavStart("等待板端确认目标身份");
            return;
        }
        if (!uavRay.fresh(now) || !gimbalUsable(now)) {
            rejectUavStart("等待新鲜目标框及云台状态");
            return;
        }
        String reached=uavRay.stopReason(gimbal.getPitch());
        if (reached!=null || gimbal.getPitch()<=-87) {
            rejectUavStart(reached!=null?reached:"近垂直视角禁止平移");
            return;
        }
        if ((authority != null && authority.isVirtualStickEnable())
                || (owner != null && owner != FlightControlAuthority.UNKNOWN && owner != FlightControlAuthority.RC)) {
            rejectUavStart("飞控权已被占用 · " + owner);
            return;
        }
        launchPosition = null;
        uavMission = new ImageFollow(now,uavRay);
        missionTrackId = observedTrackId;
        uavEnableAccepted = false;
        requestControl();
    }

    private void rejectUavStart(String reason) {
        status = reason;
        Log.i(TAG, "uav_start_blocked " + reason);
    }

    void start() {
        if (active() || releasePending) return;
        long now = SystemClock.elapsedRealtime();
        GroundMarker marker = markerSource.get();
        String issue = airborne ? telemetryIssue(now) : navigationIssue(now);
        if (issue != null || !targetVisible(marker, now) || !gimbalUsable(now)
                || !MannequinApproach.suitableStart(marker)) {
            status = issue != null ? issue : "请先开启云台随动并确认靶标";
            return;
        }
        if (authority == null || authority.isVirtualStickEnable()
                || authority.getCurrentFlightControlAuthorityOwner() != FlightControlAuthority.RC) {
            status = "请先确认飞手拥有飞控权";
            return;
        }
        if (airborne) {
            launchPosition = null;
            requestControl();
        } else if (Boolean.FALSE.equals(motorsOn) && Math.abs(height) <= .7) {
            launchPosition = position;
            takeoffAt = now;
            takingOff = true;
            takeoffAcknowledged = false;
            status = "请求 DJI 自动起飞";
            int ticket = ++generation;
            takeoffAction(true, new CommonCallbacks.CompletionCallbackWithParam<EmptyMsg>() {
                @Override public void onSuccess(EmptyMsg value) {
                    main.post(() -> { if (ticket == generation && takingOff) takeoffAcknowledged = true; });
                }
                @Override public void onFailure(IDJIError error) {
                    main.post(() -> {
                        if (ticket == generation && takingOff) stop("起飞失败 · " + error.errorCode());
                    });
                }
            });
            update();
        } else status = "起飞前需要飞机在地面且电机停止";
    }

    private void requestControl() {
        requesting = true;
        status = "请求飞控权";
        int ticket = ++generation;
        main.postDelayed(tick, 100);
        manager().enableVirtualStick(new CommonCallbacks.CompletionCallback() {
            @Override public void onSuccess() {
                main.post(() -> {
                    if (ticket != generation || !requesting) {
                        manager().disableVirtualStick(new CommonCallbacks.CompletionCallback() {
                            @Override public void onSuccess() { }
                            @Override public void onFailure(IDJIError error) {
                                Log.w(TAG, "late_authority_release " + error.errorCode());
                            }
                        });
                        return;
                    }
                    manager().setVirtualStickAdvancedModeEnabled(true);
                    if (uavMission != null) {
                        uavEnableAccepted = true;
                        status = "DJI 已受理，等待飞控权回读";
                        Log.i(TAG, "uav_enable_accepted");
                    } else main.postDelayed(() -> activate(ticket), 650);
                });
            }
            @Override public void onFailure(IDJIError error) {
                main.post(() -> {
                    if (ticket == generation) {
                        requesting = false;
                        uavMission = null;
                        status = "飞控授权失败 · " + error.errorCode();
                        Log.w(TAG, "virtual_stick_enable_failed " + error.errorCode());
                    }
                });
            }
        });
        main.postDelayed(() -> {
            if (ticket != generation || !requesting) return;
            stop("等待飞控授权超时");
        }, 2800);
    }

    private void activate(int ticket) {
        if (ticket != generation || !requesting) return;
        main.removeCallbacks(tick);
        long now = SystemClock.elapsedRealtime();
        GroundMarker marker = markerSource.get();
        String issue = launchPosition == null ? telemetryIssue(now) : navigationIssue(now);
        if (launchPosition != null) {
            if (issue != null || !airborne || !hasAuthority() || !targetVisible(marker, now)) {
                stop(issue == null ? "未获得升高控制权" : issue);
                return;
            }
            requesting = false;
            startPosition = launchPosition;
            ascent = new MannequinAscent();
            climbAt = now;
            status = "正在垂直升至 10 米";
            update();
            return;
        }
        if (issue != null || !hasAuthority() || !MannequinApproach.suitableStart(marker)
                || !targetVisible(marker, now)) {
            stop(issue == null ? "起动条件已变化" : issue);
            return;
        }
        requesting = false;
        startPosition = position;
        controller = new MannequinApproach(now);
        status = "10 米定高 · 自动靠近";
        Log.i(TAG, "started");
        update();
    }

    private void update() {
        long now = SystemClock.elapsedRealtime();
        pollGimbal(now);
        GroundMarker marker = markerSource.get();
        if (requesting) {
            if (uavMission != null) {
                // Follow mode starts its zero-velocity heartbeat as soon as authority
                // is confirmed. Delayed images keep it holding until a fresh observation.
                String issue = navigationIssue(now);
                if (issue == null && !airborne) issue="请先由飞手手动起飞";
                if (issue != null) stop(issue);
                else if (!uavAuthorityConfirmed()) main.postDelayed(tick, 100);
                else {
                    requesting = false;
                    Log.i(TAG, "uav_authority_confirmed");
                    updateUav(now);
                }
                return;
            }
            if (!targetVisible(marker, now) || !gimbalUsable(now)) {
                stop("等待飞控授权时失去靶标");
                return;
            }
            followMarker(marker, now, false);
            main.postDelayed(tick, 100);
            return;
        }
        if (uavMission != null) {
            updateUav(now);
            return;
        }
        if (takingOff) {
            String issue = navigationIssue(now);
            if (!targetVisible(marker, now) || !gimbalUsable(now)) {
                stop("起飞时失去靶标或云台姿态");
                return;
            }
            followMarker(marker, now, false);
            if (issue != null || now - takeoffAt > 15000
                    || distance(launchPosition, position) > MannequinAscent.MAX_DRIFT_M) {
                stop(issue != null ? issue : "起飞超时或水平漂移");
            } else if (takeoffAcknowledged && airborne && height >= .8 && authority != null
                    && authority.getCurrentFlightControlAuthorityOwner() == FlightControlAuthority.RC) {
                takingOff = false;
                requestControl();
            } else main.postDelayed(tick, 100);
            return;
        }
        if (ascent != null) {
            updateAscent(now, marker);
            return;
        }
        if (controller == null) return;
        String issue = telemetryIssue(now);
        if (issue != null || !hasAuthority() || !targetVisible(marker, now)) {
            stop(issue == null ? "飞控权限或靶标链路失效" : issue);
            return;
        }
        double travelled = distance(startPosition, position);
        MannequinApproach.Command command = controller.update(now, marker,
            height, gimbal.getPitch(), gimbal.getRoll(), gimbal.getYaw(), travelled);
        if (command.stop != null) {
            stop(command.stop);
            return;
        }
        followMarker(marker, now, command.verticalAim);
        send(command.north, command.east, 0);
        if (now - lastAudit >= 1000) {
            lastAudit = now;
            Log.i(TAG, String.format(java.util.Locale.ROOT,
                "height=%.2f pitch=%.1f center_x=%.3f center_y=%.3f travel=%.2f north=%.2f east=%.2f",
                height, gimbal.getPitch(), marker.x(), marker.y(), travelled, command.north, command.east));
        }
        main.postDelayed(tick, 100);
    }

    private void updateUav(long now) {
        String issue = navigationIssue(now);
        if (issue != null || !airborne || !hasAuthority()) {
            stop(issue == null ? "飞控权或飞行状态失效" : issue);
            return;
        }
        if (UavObliqueMission.linkExpired(now, visualAt)) {
            stop("视觉链路中断");
            return;
        }
        if (!uavMission.followsPerson() && now-lastConfirmedUavAt>1800) {
            stop("原目标观测持续失效 · 恢复后需重新授权");
            return;
        }
        if (!gimbalUsable(now)) {
            stop("云台姿态失效");
            return;
        }
        String reached=uavMission.termination(uavRay,gimbal.getPitch());
        if (reached!=null) { stop(reached); return; }
        UavObliqueMission.Command command=uavMission.update(now,uavRay,gimbal.getYaw(),gimbal.getPitch());
        String reason=uavMission.decisionReason();
        status=reason.equals("tracking") ? (uavMission.followsPerson()?"人员居中跟随":uavMission.followsVehicle()?"车辆居中跟随":"无人机居中跟随")
            : reason.equals("centering") ? "悬停 · 等待云台居中" : "悬停 · 等待有效目标框";
        send(command.north,command.east,0.);
        main.postDelayed(tick,100);
    }

    private void updateAscent(long now, GroundMarker marker) {
        String issue = navigationIssue(now);
        if (issue != null || !airborne || !hasAuthority() || !targetVisible(marker, now) || !gimbalUsable(now)) {
            stop(issue == null ? "升高过程中丢失靶标或控制失效" : issue);
            return;
        }
        if (distance(startPosition, position) > MannequinAscent.MAX_DRIFT_M
                || height > 10.5 || now - climbAt > 36000) {
            stop("升高超时、超高或水平漂移");
            return;
        }
        followMarker(marker, now, false);
        if (!ascent.settled(now, height)) {
            send(0, 0, ascent.climb(height));
        } else {
            send(0, 0, 0);
            ascent = null;
            controller = new MannequinApproach(now);
            status = "10 米定高 · 云台随动 · 水平靠近";
        }
        main.postDelayed(tick, 100);
    }

    private void followMarker(GroundMarker marker, long now, boolean verticalAim) {
        if (gimbalMovePending || now - lastFollowCommand < 300 || marker.capturedAt <= lastFollowFrame)
            return;
        double currentPitch = gimbal.getPitch();
        double targetPitch = verticalAim ? -90. : MannequinApproach.followPitch(currentPitch, marker);
        if (verticalAim) targetPitch = Math.max(-90., currentPitch - Math.min(4., Math.abs(currentPitch + 90.)));
        double pitchChange = Math.abs(targetPitch - currentPitch) >= .35 ? targetPitch - currentPitch : 0.;
        double yawChange = verticalAim || currentPitch < -83 || yawRejected ? 0. :
            GimbalFollow.yawStep(marker.x() - .5, now - marker.capturedAt, bodyYaw.get());
        if (pitchChange == 0 && yawChange == 0) return;
        gimbalMovePending = true;
        lastFollowCommand = now;
        lastFollowFrame = marker.capturedAt;
        GimbalAngleRotation rotation = new GimbalAngleRotation();
        rotation.setMode(GimbalAngleRotationMode.RELATIVE_ANGLE);
        rotation.setPitch(pitchChange);
        rotation.setPitchIgnored(pitchChange == 0);
        rotation.setRollIgnored(true);
        rotation.setYaw(yawChange);
        rotation.setYawIgnored(yawChange == 0);
        rotation.setDuration(.25);
        int ticket = generation;
        KeyManager.getInstance().performAction(
            KeyTools.createKey(GimbalKey.KeyRotateByAngle, ComponentIndexType.LEFT_OR_MAIN),
            rotation, new CommonCallbacks.CompletionCallbackWithParam<EmptyMsg>() {
                @Override public void onSuccess(EmptyMsg value) {
                    main.post(() -> { if (lastFollowCommand == now) gimbalMovePending = false; });
                }
                @Override public void onFailure(IDJIError error) {
                    main.post(() -> {
                        if (lastFollowCommand == now) gimbalMovePending = false;
                        if (yawChange != 0) {
                            yawRejected = true;
                            Log.w(TAG, "gimbal_yaw_rejected " + error.errorCode());
                        } else if (generation == ticket && active()) stop("云台随动失败 · " + error.errorCode());
                    });
                }
            });
        main.postDelayed(() -> {
            if (lastFollowCommand == now && gimbalMovePending) {
                gimbalMovePending = false;
                if (generation == ticket && active()) stop("云台随动应答超时");
            }
        }, 1000);
    }

    private static void takeoffAction(boolean start, CommonCallbacks.CompletionCallbackWithParam<EmptyMsg> callback) {
        KeyManager.getInstance().performAction(
            KeyTools.createKey(start ? FlightControllerKey.KeyStartTakeoff : FlightControllerKey.KeyStopTakeoff),
            callback);
    }

    void stop(String reason) {
        if (!active()) return;
        boolean cancelTakeoff = takingOff;
        takingOff = takeoffAcknowledged = false;
        ++generation;
        requesting = false;
        controller = null;
        if (uavMission!=null && audit!=null) {
            try {
                org.json.JSONObject result=new org.json.JSONObject().put("reason",reason).put("track_id",missionTrackId);
                if (uavRay!=null) {
                    result.put("stop_percent",uavRay.limit).put("zoom_3x",uavRay.zoom);
                    putFinite(result,"box_ratio",uavRay.size);
                }
                audit.accept("image_follow_exit",result);
            } catch (org.json.JSONException ignored) {}
        }
        uavMission = null;
        ascent = null;
        main.removeCallbacks(tick);
        if (cancelTakeoff) {
            releasePending = true;
            status = reason + " · 正在取消起飞";
            takeoffAction(false, new CommonCallbacks.CompletionCallbackWithParam<EmptyMsg>() {
                @Override public void onSuccess(EmptyMsg value) {
                    main.post(() -> { releasePending = false; status = reason + " · 起飞已取消"; });
                }
                @Override public void onFailure(IDJIError error) {
                    main.post(() -> {
                        releasePending = false;
                        status = reason + " · 请飞手确认接管 " + error.errorCode();
                    });
                }
            });
            Log.i(TAG, "stop " + reason);
            return;
        }
        if (connected.getAsBoolean() && hasAuthority()) send(0, 0, 0);
        status = reason + " · 正在交还飞控";
        releasePending = true;
        Log.i(TAG, "stop " + reason);
        manager().disableVirtualStick(new CommonCallbacks.CompletionCallback() {
            @Override public void onSuccess() {
                main.post(() -> { releasePending = false; status = reason + " · 飞控已交还"; });
            }
            @Override public void onFailure(IDJIError error) {
                main.post(() -> {
                    releasePending = false;
                    status = reason + " · 请飞手确认接管 " + error.errorCode();
                });
            }
        });
    }

    private boolean uavAuthorityConfirmed() { return uavEnableAccepted && hasAuthority(); }

    private boolean hasAuthority() {
        return authority != null && authority.isVirtualStickEnable()
            && authority.isVirtualStickAdvancedModeEnabled()
            && authority.getCurrentFlightControlAuthorityOwner() == FlightControlAuthority.MSDK;
    }

    private static IVirtualStickManager manager() { return VirtualStickManager.getInstance(); }

    private void send(double north, double east, double up) {
        send(north, east, up, 0.);
    }

    private void send(double north, double east, double up, double yawRate) {
        long commandAt = SystemClock.elapsedRealtime();
        VirtualStickFlightControlParam command = new VirtualStickFlightControlParam();
        command.setRollPitchCoordinateSystem(FlightCoordinateSystem.GROUND);
        command.setRollPitchControlMode(RollPitchControlMode.VELOCITY);
        command.setVerticalControlMode(VerticalControlMode.VELOCITY);
        command.setYawControlMode(YawControlMode.ANGULAR_VELOCITY);
        command.setRoll(north);
        command.setPitch(east);
        command.setVerticalThrottle(up);
        command.setYaw(yawRate);
        manager().sendVirtualStickAdvancedParam(command);
        if (audit != null) {
            try {
                org.json.JSONObject details = new org.json.JSONObject().put("north_mps", north)
                    .put("east_mps", east).put("up_mps", up).put("yaw_rate_deg_s", yawRate)
                    .put("height_m", height).put("in_air", airborne).put("motors_on", motorsOn)
                    .put("failsafe", failsafe).put("authority", authority == null ? null :
                         String.valueOf(authority.getCurrentFlightControlAuthorityOwner()))
                    .put("rc_mode", rcFlightMode == null ? null : rcFlightMode.name())
                    .put("track_id", missionTrackId).put("visual_at_ms",lastVisualCaptureAt)
                    .put("visual_packet_received_at_ms", visualAt)
                    .put("observation_at_ms", latestObservationAt).put("status", status)
                    .put("altitude_age_ms", altitudeAt > 0 ? commandAt - altitudeAt : -1)
                    .put("position_age_ms", locationAt > 0 ? commandAt - locationAt : -1)
                    .put("gimbal_age_ms", attitudeAt > 0 ? commandAt - attitudeAt : -1);
                if (uavMission != null) details
                    .put("requested_north_mps", uavMission.requestedNorth())
                    .put("requested_east_mps", uavMission.requestedEast())
                    .put("command_accel_limit_mps2", uavMission.activeSlew())
                    .put("retreat_speed_boost", uavMission.activeBoost())
                    .put("controller_decision",uavMission.decisionReason());
                if (uavMission!=null) {
                    details.put("control_mode","image_center_stop")
                        .put("box_fresh",uavRay!=null && uavRay.fresh(commandAt));
                    if (uavRay!=null) {
                        details.put("image_reference_at_ms",uavRay.time)
                            .put("source_decode_sample_ms",uavRay.sampleTime)
                            .put("center_error_x",uavRay.x).put("center_error_y",uavRay.y)
                            .put("stop_percent",uavRay.limit).put("zoom_3x",uavRay.zoom);
                        putFinite(details,"box_ratio",uavRay.size);
                    }
                }
                appendMotion(details, commandAt);
                if (position != null) details.put("latitude", position.getLatitude()).put("longitude", position.getLongitude());
                if (gimbal != null) details.put("gimbal_pitch_deg", gimbal.getPitch())
                    .put("gimbal_yaw_deg", gimbal.getYaw()).put("gimbal_roll_deg", gimbal.getRoll());
                audit.accept("flight_command", details);
            } catch (org.json.JSONException ignored) { }
        }
    }

    private static boolean validPosition(LocationCoordinate2D value) {
        if (value == null || value.getLatitude() == null || value.getLongitude() == null) return false;
        double lat = value.getLatitude(), lon = value.getLongitude();
        return Math.abs(lat) <= 90 && Math.abs(lon) <= 180 && (lat != 0 || lon != 0);
    }

    private static double distance(LocationCoordinate2D start, LocationCoordinate2D current) {
        double lat = Math.toRadians(start.getLatitude());
        double x = Math.toRadians(current.getLatitude() - start.getLatitude()) * 6371000;
        double y = Math.toRadians(current.getLongitude() - start.getLongitude()) * Math.cos(lat) * 6371000;
        return Math.hypot(x, y);
    }
}
