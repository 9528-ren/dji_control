package org.udta.fieldvision;

import android.app.Application;
import android.content.Context;
import android.view.Surface;

import java.io.IOException;
import java.io.File;
import java.util.function.BiConsumer;
import org.json.JSONObject;

public final class MsdkApplication extends Application implements FieldLink {
    private MsdkRuntime runtime;

    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        com.cySdkyc.clx.Helper.install(this);
    }

    @Override public void onCreate() {
        super.onCreate();
        runtime = new MsdkRuntime(this);
    }

    @Override public String status() { return runtime.status(); }

    @Override public Reply exchange(int operation, long sequence, int item) throws IOException {
        return runtime.exchange(operation, sequence, item);
    }

    @Override public void closeLink() { runtime.closeLink(); }

    @Override public void videoSurface(Surface surface, int width, int height) {
        runtime.videoSurface(surface, width, height);
    }

    @Override public int[] videoSize() { return runtime.videoSize(); }
    @Override public boolean zoomLensConfirmed() { return runtime.zoomLensConfirmed(); }
    @Override public String cameraLens() { return runtime.cameraLens(); }
    @Override public Double zoomRatio() { return runtime.zoomRatio(); }
    @Override public void selectZoomRatio(double ratio, GimbalResult result) {
        runtime.selectZoomRatio(ratio, result);
    }
    @Override public void startRecording(File directory) throws IOException { runtime.startRecording(directory); }
    @Override public void stopRecording() { runtime.stopRecording(); }
    @Override public boolean recordingFinished() { return runtime.recordingFinished(); }
    @Override public String recordingStatus() { return runtime.recordingStatus(); }
    @Override public void setAudit(BiConsumer<String, JSONObject> sink) { runtime.setAudit(sink); }
    @Override public void closeTelemetry() { runtime.closeTelemetry(); }
    @Override public boolean wideLensConfirmed() { return runtime.wideLensConfirmed(); }
    @Override public void selectCameraLens(boolean zoom, GimbalResult result) { runtime.selectCameraLens(zoom, result); }
    @Override public Double actualGimbalPitch() { return runtime.actualGimbalPitch(); }
    @Override public Double actualGimbalYaw() { return runtime.actualGimbalYaw(); }
    @Override public void groundMarkerEnabled(boolean enabled) { runtime.groundMarkerEnabled(enabled); }
    @Override public GroundMarker groundMarker() { return runtime.groundMarker(); }
    @Override public boolean mannequinFlightActive() { return runtime.mannequinFlightActive(); }
    @Override public String mannequinFlightStatus() { return runtime.mannequinFlightStatus(); }
    @Override public boolean captureOnly() { return BuildConfig.CAPTURE_ONLY; }
    @Override public void startMannequinFlight() {
        if (!captureOnly()) runtime.startMannequinFlight();
    }
    @Override public void stopMannequinFlight(String reason) { runtime.stopMannequinFlight(reason); }
    @Override public boolean mannequinFollowEnabled() { return runtime.mannequinFollowEnabled(); }
    @Override public void setMannequinFollow(boolean enabled) { runtime.setMannequinFollow(enabled); }
    @Override public void monitorUavFlight(boolean enabled) { runtime.monitorUavFlight(enabled); }
    @Override public void observeUavFlight(ImageFollow.Box ray, String id, long observedAt, long receivedAt) {
        runtime.observeUavFlight(ray, id, observedAt, receivedAt);
    }
    @Override public boolean uavFlightActive() { return runtime.uavFlightActive(); }
    @Override public String uavFlightStatus() { return runtime.uavFlightStatus(); }
    @Override public void startUavFlight() {
        if (!captureOnly()) runtime.startUavFlight();
    }
    @Override public void stopUavFlight(String reason) { runtime.stopUavFlight(reason); }
    @Override public void requestGimbalPitch() { runtime.requestGimbalPitch(); }

    @Override public void stepGimbal(double pitch, double yaw, GimbalResult result) {
        runtime.stepGimbal(pitch, yaw, result);
    }
}
