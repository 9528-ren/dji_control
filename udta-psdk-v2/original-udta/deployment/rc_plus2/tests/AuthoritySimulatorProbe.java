package org.udta.fieldvision.probe;

import android.app.Activity;
import android.app.Instrumentation;
import android.os.Bundle;
import android.os.SystemClock;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import dji.sdk.keyvalue.key.DJIKey;
import dji.sdk.keyvalue.key.FlightControllerKey;
import dji.sdk.keyvalue.key.KeyTools;
import dji.sdk.keyvalue.value.common.LocationCoordinate2D;
import dji.sdk.keyvalue.value.flightcontroller.FlightControlAuthority;
import dji.sdk.keyvalue.value.flightcontroller.FlightControlAuthorityChangeReason;
import dji.v5.common.callback.CommonCallbacks;
import dji.v5.common.error.IDJIError;
import dji.v5.manager.KeyManager;
import dji.v5.manager.SDKManager;
import dji.v5.manager.aircraft.simulator.InitializationSettings;
import dji.v5.manager.aircraft.simulator.SimulatorManager;
import dji.v5.manager.aircraft.simulator.SimulatorState;
import dji.v5.manager.aircraft.simulator.SimulatorStatusListener;
import dji.v5.manager.aircraft.virtualstick.VirtualStickManager;
import dji.v5.manager.aircraft.virtualstick.VirtualStickState;
import dji.v5.manager.aircraft.virtualstick.VirtualStickStateListener;
import dji.v5.manager.interfaces.ISimulatorManager;
import dji.v5.manager.interfaces.IVirtualStickManager;

/** Bench-only authorization probe. This instrumentation cannot send movement or motor commands. */
public final class AuthoritySimulatorProbe extends Instrumentation {
    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        start();
    }

    @Override public void onStart() {
        new AuthoritySimulatorProbeWorker(this).run();
    }
}

// DJI's protected SDK classes are loaded by the target Application during startup.
final class AuthoritySimulatorProbeWorker {
    private static final long CALLBACK_MS = 8000;
    private static final long FLIGHT_AUTHORITY_MS = 2800;

    private final Instrumentation instrument;
    private final AtomicReference<SimulatorState> simulated = new AtomicReference<>();
    private final AtomicReference<Authority> authority = new AtomicReference<>();
    private final SimulatorStatusListener simListener = simulated::set;
    private final StringBuilder evidence = new StringBuilder();
    private boolean simulatorStartedByProbe;
    private boolean stickRequested;

    private final VirtualStickStateListener stickListener = new VirtualStickStateListener() {
        @Override public void onVirtualStickStateUpdate(VirtualStickState value) {
            if (value != null) authority.set(new Authority(value));
        }

        @Override public void onChangeReasonUpdate(FlightControlAuthorityChangeReason reason) {
            record("authority_change=" + reason);
        }
    };

    AuthoritySimulatorProbeWorker(Instrumentation instrument) {
        this.instrument = instrument;
    }

    void run() {
        boolean passed = false;
        try {
            runProbe();
            passed = true;
        } catch (Exception failure) {
            record("failure=" + failure);
        } finally {
            if (simulatorStartedByProbe) {
                try {
                    complete("simulator_disable", SimulatorManager.getInstance()::disableSimulator);
                    waitFor("simulator_off", () -> !SimulatorManager.getInstance().isSimulatorEnabled(), CALLBACK_MS);
                } catch (Exception cleanupFailure) {
                    passed = false;
                    record("cleanup_failure=" + cleanupFailure);
                }
            }
            Bundle output = new Bundle();
            output.putString("authority_result", passed ? "PASS" : "INCOMPLETE");
            synchronized (evidence) { output.putString("stream", "\n" + evidence); }
            instrument.finish(passed ? Activity.RESULT_OK : Activity.RESULT_CANCELED, output);
        }
    }

    private void runProbe() throws Exception {
        waitFor("sdk_registered", () -> SDKManager.getInstance().isRegistered(), 18000);
        ISimulatorManager simulator = SimulatorManager.getInstance();
        IVirtualStickManager stick = VirtualStickManager.getInstance();
        require(!simulator.isSimulatorEnabled(), "simulator_already_enabled");
        boolean flying = readBoolean(FlightControllerKey.KeyIsFlying);
        boolean motors = readBoolean(FlightControllerKey.KeyAreMotorsOn);
        record("physical_flying=" + flying + " physical_motors=" + motors);
        require(!flying && !motors, "aircraft_is_not_stopped_on_ground");

        instrument.runOnMainSync(() -> {
            simulator.addSimulatorStateListener(simListener);
            stick.setVirtualStickStateListener(stickListener);
        });
        try {
            simulatorStartedByProbe = true;
            complete("simulator_enable", callback -> simulator.enableSimulator(
                InitializationSettings.createInstance(new LocationCoordinate2D(31.5, 120.0), 16), callback));
            waitFor("simulator_state_confirmed", () -> simulator.isSimulatorEnabled() && simulated.get() != null,
                CALLBACK_MS);
            checkSimulatedGround(simulator);
            Authority initial = authority.get();
            record("authority_before=" + initial);
            require(initial == null || (!initial.enabled && (initial.owner == FlightControlAuthority.RC
                || initial.owner == FlightControlAuthority.UNKNOWN || initial.owner == null)), "control_already_in_use");

            long requestedAt = SystemClock.elapsedRealtime();
            stickRequested = true;
            complete("virtual_stick_enable", stick::enableVirtualStick);
            checkSimulatedGround(simulator);
            instrument.runOnMainSync(() -> stick.setVirtualStickAdvancedModeEnabled(true));
            long stillAvailable = FLIGHT_AUTHORITY_MS - (SystemClock.elapsedRealtime() - requestedAt);
            waitFor("advanced_msdk_authority", () -> {
                Authority current = authority.get();
                return simulator.isSimulatorEnabled() && current != null && current.enabled && current.advanced
                    && current.owner == FlightControlAuthority.MSDK;
            }, Math.max(0, stillAvailable));
            record("authority_confirmed=" + authority.get() + " elapsed_ms="
                + (SystemClock.elapsedRealtime() - requestedAt));
            checkSimulatedGround(simulator);
        } finally {
            try {
                if (stickRequested) {
                    complete("virtual_stick_disable", stick::disableVirtualStick);
                    waitFor("rc_authority_restored", () -> {
                        Authority current = authority.get();
                        return current != null && !current.enabled && current.owner == FlightControlAuthority.RC;
                    }, CALLBACK_MS);
                    record("authority_after=" + authority.get());
                }
            } finally {
                instrument.runOnMainSync(() -> {
                    stick.removeVirtualStickStateListener(stickListener);
                    simulator.removeSimulatorStateListener(simListener);
                });
            }
        }
    }

    private boolean readBoolean(dji.sdk.keyvalue.key.DJIKeyInfo<Boolean> info) throws Exception {
        DJIKey<Boolean> key = KeyTools.createKey(info);
        CompletableFuture<Boolean> value = new CompletableFuture<>();
        instrument.runOnMainSync(() -> KeyManager.getInstance().getValue(key,
            new CommonCallbacks.CompletionCallbackWithParam<Boolean>() {
                @Override public void onSuccess(Boolean result) { value.complete(result); }
                @Override public void onFailure(IDJIError error) {
                    value.completeExceptionally(new IllegalStateException(error.errorCode()));
                }
            }));
        Boolean result = value.get(CALLBACK_MS, TimeUnit.MILLISECONDS);
        require(result != null, "physical_motor_or_flight_state_unavailable");
        return result;
    }

    private void complete(String operation, Consumer<CommonCallbacks.CompletionCallback> invoke) throws Exception {
        CompletableFuture<String> callback = new CompletableFuture<>();
        instrument.runOnMainSync(() -> invoke.accept(new CommonCallbacks.CompletionCallback() {
            @Override public void onSuccess() { callback.complete(null); }
            @Override public void onFailure(IDJIError error) { callback.complete(error.errorCode()); }
        }));
        String error = callback.get(CALLBACK_MS, TimeUnit.MILLISECONDS);
        if (error != null) throw new IllegalStateException(operation + " rejected: " + error);
        record(operation + "=ok");
    }

    private void waitFor(String stage, BooleanSupplier condition, long timeMs) {
        long deadline = SystemClock.elapsedRealtime() + timeMs;
        while (!condition.getAsBoolean() && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(25);
        require(condition.getAsBoolean(), stage + " timeout, authority=" + authority.get());
        record(stage + "=ok");
    }

    private void checkSimulatedGround(ISimulatorManager simulator) {
        SimulatorState state = simulated.get();
        require(simulator.isSimulatorEnabled() && state != null && !state.isFlying() && !state.areMotorsOn(),
            "simulator_ground_state_not_confirmed");
    }

    private void record(String event) {
        synchronized (evidence) { evidence.append(event).append('\n'); }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }

    private static final class Authority {
        final FlightControlAuthority owner;
        final boolean enabled;
        final boolean advanced;

        Authority(VirtualStickState state) {
            owner = state.getCurrentFlightControlAuthorityOwner();
            enabled = state.isVirtualStickEnable();
            advanced = state.isVirtualStickAdvancedModeEnabled();
        }

        @Override public String toString() { return owner + ", enabled=" + enabled + ", advanced=" + advanced; }
    }
}
