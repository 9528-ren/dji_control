package org.udta.fieldvision;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.SurfaceTexture;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.ImageView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.DataInputStream;
import java.io.BufferedOutputStream;
import java.io.FileInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;

interface FieldLink {
    default boolean captureOnly() { return false; }
    interface GimbalResult {
        void done(String error);
    }

    final class Reply {
        final int status;
        final byte[] payload;
        double lockMs, writeMs, headerMs, bodyMs;

        Reply(int status, byte[] payload) {
            this.status = status;
            this.payload = payload;
        }
    }

    String status();
    Reply exchange(int operation, long sequence, int item) throws java.io.IOException;
    void closeLink();
    default void videoSurface(Surface surface, int width, int height) {}
    default int[] videoSize() { return null; }
    default boolean wideLensConfirmed() { return false; }
    default boolean zoomLensConfirmed() { return false; }
    default String cameraLens() { return "unknown"; }
    default void startRecording(File directory) throws java.io.IOException {
        throw new java.io.IOException("录像接口不可用");
    }
    default void stopRecording() {}
    default boolean recordingFinished() { return true; }
    default String recordingStatus() { return ""; }
    default void setAudit(java.util.function.BiConsumer<String, JSONObject> sink) {}
    default void closeTelemetry() {}
    default void selectCameraLens(boolean zoom, GimbalResult result) { result.done("镜头切换不可用"); }
    default void selectZoomRatio(double ratio, GimbalResult result) { result.done("变焦倍率不可用"); }
    default Double zoomRatio() { return null; }
    default Double actualGimbalPitch() { return null; }
    default Double actualGimbalYaw() { return null; }
    default void requestGimbalPitch() {}
    default void groundMarkerEnabled(boolean enabled) {}
    default GroundMarker groundMarker() { return null; }
    default boolean mannequinFlightActive() { return false; }
    default String mannequinFlightStatus() { return ""; }
    default void startMannequinFlight() {}
    default void stopMannequinFlight(String reason) {}
    default boolean mannequinFollowEnabled() { return false; }
    default void setMannequinFollow(boolean enabled) {}
    default void monitorUavFlight(boolean enabled) {}
    default void observeUavFlight(ImageFollow.Box ray, String id, long observedAt, long receivedAt) {}
    default boolean uavFlightActive() { return false; }
    default String uavFlightStatus() { return "飞控接口不可用"; }
    default void startUavFlight() {}
    default void stopUavFlight(String reason) {}
    default void stepGimbal(double pitch, double yaw, GimbalResult result) {
        result.done("云台接口不可用");
    }
}

public final class FieldVision extends Activity {
    private static final int EXPORT = 702;
    private static final int GREEN = Color.rgb(50, 224, 168);
    private static final int BLUE = Color.rgb(74, 181, 247);
    private static final int GOLD = Color.rgb(255, 194, 91);
    private final ExecutorService commands = Executors.newSingleThreadExecutor();
    private final ExecutorService renderAudit = Executors.newSingleThreadExecutor();
    private SharedPreferences preferences;
    private Preview preview;
    private TextView status;
    private File log;
    private volatile int connection;
    private volatile String address;
    private volatile String token;
    private volatile HttpURLConnection stream;
    private volatile boolean awaitingSelection;
    private FieldLink radio;
    private TextureView nativeVideo;
    private Surface nativeSurface;
    private boolean foreground;
    private volatile boolean preferNative = true;
    private long pairedControlAt;
    private boolean selectedUavQualified;
    private boolean showUavProposals;
    private AlertDialog proposalDialog;
    private volatile long lastNativeFrame;
    private long lastTextureTimestamp;
    private long windowStarted;
    private int videoFrames;
    private long maxTextureGap, previewStartedAt;
    private int longTextureGaps;
    private Button gimbalButton;
    private boolean gimbalEnabled;
    private boolean gimbalBusy;
    private long gimbalCommand;
    private long lastGimbalStep;
    private long lastGimbalSequence = -1;
    private long skipGimbalUntil;
    private long lastGimbalRead;
    private boolean yawRejected;
    private final OverheadCheck overhead = new OverheadCheck();
    private boolean overheadEnabled;
    private boolean overheadPassed;
    private long lastOverheadAudit;
    private long lastPitchRequest;
    private TextView overheadStatus;
    private LinearLayout overheadPanel;
    private Button markerMode;
    private Button approachButton;
    private Button flightButton;
    private boolean groundMode;
    private boolean markerSelected;
    private GroundApproachPreview approach;
    private Button zoomButton;
    private volatile boolean nativeReviewOnly;
    private String selectedTargetKind;
    private String selectedTrackId;
    private String previousFlightStatus = "";
    private long lastMarkerFollowAudit;
    private Button uavTrackFlightButton, uavStopButton;
    private boolean uavFlightRequested, uavFlightReady;
    private long readyRayAt;
    private String pendingFollowTrack;
    private long pendingFollowUntil;
    private String previousUavFlightStatus = "";
    private AlertDialog uavFlightDialog;
    private TextView uavFollowStatus;
    private ImageFollow.Box followBox;
    private Button recordButton;
    private volatile boolean recordingRequested;
    private File recordingFolder;
    private int recordingNumber;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (getApplication() instanceof FieldLink) radio = (FieldLink) getApplication();
        preferences = getSharedPreferences("connection", MODE_PRIVATE);
        address = preferences.getString("address", "http://127.0.0.1:8765");
        token = preferences.getString("token", "");
        File logs = new File(getFilesDir(), "sessions");
        logs.mkdirs();
        log = new File(logs, "udta-rc-" + System.currentTimeMillis() + ".jsonl");
        if (radio != null) radio.setAudit(this::writeLog);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(Color.rgb(13, 22, 32));
        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setPadding(dp(16), 0, dp(12), 0);
        TextView title = new TextView(this);
        title.setText(radio!=null && radio.captureOnly() ? "A20 采集" : "UDTA 视觉跟踪");
        title.setTextSize(19);
        title.setTextColor(Color.WHITE);
        toolbar.addView(title);
        status = new TextView(this);
        status.setText(radio == null ? "设置妙算 3 地址后连接" : radio.status());
        status.setTextSize(13);
        status.setMaxLines(2);
        status.setTextColor(GREEN);
        status.setPadding(dp(20), 0, dp(8), 0);
        toolbar.addView(status, new LinearLayout.LayoutParams(0, dp(52), 1));
        status.setGravity(Gravity.CENTER_VERTICAL);
        if (radio == null) addButton(toolbar, "连接设置", v -> settings());
        else {
            addButton(toolbar, "同步画面", v -> {
                cancelAuto();
                preferNative = !preferNative;
                preview.update(null,null);
                if (!preferNative) setGimbalFollow(false, "同步画面");
                ((Button) v).setText(preferNative ? "同步画面" : "流畅画面");
            });
            gimbalButton = addButton(toolbar, "云台随动 关", v -> {
                if (groundMode) {
                    toggleMannequinFollow();
                    return;
                }
                setGimbalFollow(!gimbalEnabled, "手动切换");
            });
            addButton(toolbar, "正上方观测", v -> {
                overheadEnabled = !overheadEnabled;
                preview.resetBoxMotion();
                if (overheadEnabled) {
                    if (nativeReviewOnly || !radio.wideLensConfirmed()) changeCameraLens(false);
                    clearUavPreview();
                } else refreshUavFlightActions();
                overheadPanel.setVisibility(overheadEnabled ? View.VISIBLE : View.GONE);
                if (!overheadEnabled) setGroundMode(false);
                ((Button) v).setText(overheadEnabled ? "退出观测" : "正上方观测");
                resetOverhead("请在流畅预览中点选人员");
                preview.invalidate();
                writeLog(overheadEnabled ? "overhead_open" : "overhead_close", null);
            });
            zoomButton = addButton(toolbar, "广角／长焦", v -> {
                if (!overheadEnabled) new AlertDialog.Builder(this).setTitle("选择相机镜头")
                    .setItems(new String[]{"广角 · 检测和跟踪", "变焦镜头 · 当前倍率",
                        "3× · 同步识别", "7× · 同步识别",
                        showUavProposals ? "隐藏待确认线索" : "显示待确认线索"}, (dialog, index) -> {
                            if (index == 4) {
                                showUavProposals = !showUavProposals;
                                preview.invalidate();
                                writeLog("proposal_visibility", detail("enabled", showUavProposals));
                            } else changeCameraLens(index != 0, index < 2 ? null : (index == 2 ? 3.0 : 7.0));
                        }).show();
            });
            zoomButton.setMinWidth(0);
            zoomButton.setMinimumWidth(0);
        }
        addButton(toolbar, "解除锁定", v -> send("clear", new JSONObject()));
        if (radio != null) recordButton = addButton(toolbar, "录像", v -> toggleRecording());
        addButton(toolbar, "导出采集", v -> pickLogDestination());
        for (int i = 0; i < toolbar.getChildCount(); i++) {
            View item = toolbar.getChildAt(i);
            if (item instanceof Button) {
                Button button = (Button) item;
                button.setMinWidth(0);
                button.setMinimumWidth(0);
                button.setTextSize(12);
                button.setPadding(dp(7), 0, dp(7), 0);
            }
        }
        page.addView(toolbar);
        FrameLayout views = new FrameLayout(this);
        if (radio != null) {
            nativeVideo = new TextureView(this);
            setupNativeVideo();
            views.addView(nativeVideo, new FrameLayout.LayoutParams(-1, -1));
        }
        preview = new Preview();
        views.addView(preview, new FrameLayout.LayoutParams(-1, -1));
        page.addView(views, new LinearLayout.LayoutParams(-1, 0, 1));
        overheadPanel = new LinearLayout(this);
        overheadPanel.setGravity(Gravity.CENTER_VERTICAL);
        overheadStatus = new TextView(this);
        overheadStatus.setTextColor(Color.WHITE);
        overheadStatus.setPadding(dp(16), dp(7), dp(16), dp(7));
        overheadPanel.addView(overheadStatus, new LinearLayout.LayoutParams(0, -2, 1));
        markerMode = addButton(overheadPanel, "地面靶标", v -> setGroundMode(!groundMode));
        approachButton = addButton(overheadPanel, "正上方预演", v -> toggleApproach());
        flightButton = addButton(overheadPanel, "飞到正上方", v -> toggleMannequinFlight());
        approachButton.setVisibility(View.GONE);
        flightButton.setVisibility(View.GONE);
        overheadPanel.setVisibility(View.GONE);
        page.addView(overheadPanel);

        LinearLayout uavFlightPanel = new LinearLayout(this);
        uavFlightPanel.setGravity(Gravity.CENTER_VERTICAL);
        uavFlightPanel.setBackgroundColor(Color.rgb(24, 39, 53));
        uavFollowStatus = new TextView(this);
        uavFollowStatus.setTextSize(13);
        // Keep the preview surface height stable while the readiness message
        // switches from one to two lines during camera startup.
        uavFollowStatus.setLines(2);
        uavFollowStatus.setEllipsize(android.text.TextUtils.TruncateAt.END);
        uavFollowStatus.setTextColor(Color.WHITE);
        uavFollowStatus.setPadding(dp(16), dp(7), dp(16), dp(7));
        uavFlightPanel.addView(uavFollowStatus, new LinearLayout.LayoutParams(0, -2, 1));
        if(radio!=null) {
            searchMode=addButton(uavFlightPanel,"切到搜机",v -> switchSearch());
            addButton(uavFlightPanel,"跟踪人",v -> armAuto(false));
            addButton(uavFlightPanel,"跟踪车",v -> armAuto(true));
        }
        addButton(uavFlightPanel,"停止阈值",v -> editStopLimits());
        uavTrackFlightButton = addButton(uavFlightPanel, "居中跟随", v -> confirmUavFlight());
        uavStopButton = addButton(uavFlightPanel, "停止并接管", v -> {
            pendingFollowTrack=null;
            radio.stopUavFlight("飞手停止");
            refreshUavFlightActions();
        });
        uavFlightPanel.setVisibility(radio != null ? View.VISIBLE : View.GONE);
        page.addView(uavFlightPanel);


        refreshUavFlightActions();
        setContentView(page);
        JSONObject build = detail("schema", 2);
        try { build.put("capture_only",radio!=null && radio.captureOnly()); }
        catch (Exception ignored) { }
        try { build.put("app_version", getPackageManager().getPackageInfo(getPackageName(), 0).versionName); }
        catch (Exception ignored) { }
        writeLog("session_open", build);
    }

    @Override protected void onStart() {
        super.onStart();
        foreground = true;
        if (radio != null && preferNative) preview.updateNative(null, 0);
        attachNativeSurface();
        if (radio != null || !token.isEmpty()) reconnect();
    }

    @Override protected void onPause() {
        cancelAuto();
        if (proposalDialog!=null) proposalDialog.dismiss();
        setGimbalFollow(false, "退出前台");
        setGroundMode(false);
        clearUavPreview();
        resetOverhead("返回后等待新画面");
        super.onPause();
    }

    @Override protected void onStop() {
        foreground = false;
        if (recordingRequested) stopRecording("退出图传");
        lastNativeFrame = 0;
        windowStarted = 0;
        videoFrames = 0;
        maxTextureGap = 0;
        longTextureGaps = 0;
        lastTextureTimestamp = 0;
        if (radio != null) radio.videoSurface(null, 0, 0);
        closeConnection();
        super.onStop();
    }

    private void attachNativeSurface() {
        if (foreground && radio != null && nativeSurface != null && nativeVideo.getWidth() > 0
                && nativeVideo.getHeight() > 0) {
            if (lastNativeFrame==0) previewStartedAt=SystemClock.elapsedRealtime();
            radio.videoSurface(nativeSurface, nativeVideo.getWidth(), nativeVideo.getHeight());
        }
    }

    private void changeCameraLens(boolean requestZoom) {
        changeCameraLens(requestZoom, null);
    }

    private void changeCameraLens(boolean requestZoom, Double ratio) {
        cancelAuto();
        if (!zoomButton.isEnabled()) return;
        if (radio.uavFlightActive() || radio.mannequinFlightActive()) {
            status.setText("请结束当前跟飞后再切换镜头");
            return;
        }
        zoomButton.setEnabled(false);
        nativeReviewOnly = true;
        setGimbalFollow(false, "切换相机镜头");
        clearUavPreview();
        preview.updateNative(null, 0);
        status.setText("切换相机镜头中");
        FieldLink.GimbalResult finished = error -> runOnUiThread(() -> {
            zoomButton.setEnabled(true);
            Double actualRatio = radio.zoomRatio();
            if (radio.wideLensConfirmed() || radio.zoomLensConfirmed()) {
                boolean zoom = radio.zoomLensConfirmed();
                zoomButton.setText(zoom && actualRatio != null
                    ? String.format(Locale.ROOT, "%.1f× 镜头", actualRatio) : (zoom ? "长焦镜头" : "广角镜头"));
                nativeReviewOnly = false;
                reconnect();
                send("clear", new JSONObject());
            }
            if (error != null) status.setText("镜头切换未确认 · " + error);
            refreshUavFlightActions();
            JSONObject details = detail("lens", radio.cameraLens());
            try {
                details.put("requested_ratio", ratio);
                details.put("actual_ratio", actualRatio);
                details.put("error", error);
            } catch (Exception ignored) { }
            writeLog("camera_lens", details);
        });
        radio.selectCameraLens(requestZoom, error -> {
            if (error != null || ratio == null) finished.done(error);
            else radio.selectZoomRatio(ratio, finished);
        });
    }

    private void setupNativeVideo() {
        nativeVideo.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override public void onSurfaceTextureAvailable(SurfaceTexture texture, int w, int h) {
                nativeSurface = new Surface(texture);
                attachNativeSurface();
            }

            @Override public void onSurfaceTextureSizeChanged(SurfaceTexture texture, int w, int h) {
                attachNativeSurface();
            }

            @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture texture) {
                radio.videoSurface(null, 0, 0);
                if (nativeSurface != null) nativeSurface.release();
                nativeSurface = null;
                lastNativeFrame = 0;
                lastTextureTimestamp = 0;
                windowStarted = 0;
                videoFrames = 0;
                maxTextureGap = 0;
                longTextureGaps = 0;
                return true;
            }

            @Override public void onSurfaceTextureUpdated(SurfaceTexture texture) {
                long timestamp = texture.getTimestamp();
                if (!foreground || timestamp <= 0 || timestamp == lastTextureTimestamp) return;
                lastTextureTimestamp = timestamp;
                long now = SystemClock.elapsedRealtime();
                if (lastNativeFrame==0) {
                    writeLog("native_first_texture",detail("surface_wait_ms",now-previewStartedAt));
                }
                if (lastNativeFrame > 0) {
                    long gap = now-lastNativeFrame;
                    maxTextureGap = Math.max(maxTextureGap,gap);
                    if (gap >= 100) longTextureGaps++;
                }
                lastNativeFrame = now;
                if (windowStarted == 0) windowStarted = now;
                videoFrames++;
                if (now - windowStarted >= 1000) {
                    double fps = videoFrames * 1000.0 / (now - windowStarted);
                    boolean shown = preview != null && preview.directVideo;
                    long maxGap = maxTextureGap;
                    int gaps = longTextureGaps;
                    maxTextureGap = longTextureGaps = 0;
                    boolean sized = radio.videoSize()!=null;
                    if (!renderAudit.isShutdown()) renderAudit.execute(() -> {
                        JSONObject sample = detail("fps", fps);
                        try { sample.put("shown", shown).put("max_gap_ms",maxGap).put("gaps_100ms",gaps).put("sized",sized); }
                        catch (Exception invalid) { throw new IllegalStateException(invalid); }
                        writeLog("native_video", sample);
                    });
                    videoFrames = 0;
                    windowStarted = now;
                }
            }
        });
    }

    private boolean nativeReady() {
        return radio != null && radio.wideLensConfirmed() && !nativeReviewOnly && preferNative && lastNativeFrame > 0
            && SystemClock.elapsedRealtime() - lastNativeFrame < 900 && radio.videoSize() != null;
    }

    private boolean controlPreviewReady() {
        return nativeReady() || (radio != null && !nativeReviewOnly && pairedControlAt > 0
            && CameraControl.threeX(radio.zoomLensConfirmed(),radio.zoomRatio())
            && UavObliqueMission.fresh(SystemClock.elapsedRealtime(),pairedControlAt));
    }

    private static double frameAge(JSONObject frame, long receivedNs) {
        if(frame.has("ground_age_ms")) return frame.optDouble("ground_age_ms",Double.POSITIVE_INFINITY)
            + millis(SystemClock.elapsedRealtimeNanos()-frame.optLong("ground_rx_ns",receivedNs));
        return frame.optDouble("source_age_ms",Double.POSITIVE_INFINITY)
            + Math.max(0,frame.optDouble("rc_request_ms",0)-frame.optDouble("board_wait_ms",0))
            + millis(SystemClock.elapsedRealtimeNanos()-receivedNs);
    }

    private void observeControlPreview(JSONObject frame, long receivedNs, boolean direct, boolean compactPaired) {
        pairedControlAt = 0;
        if (radio == null || direct || nativeReviewOnly) return;
        double age = frameAge(frame,receivedNs);
        JSONObject locked = frame.optJSONObject("locked");
        if (locked != null && !locked.optBoolean("flight_qualified",false)) return;
        boolean valid = CameraControl.pairedUav(radio.zoomLensConfirmed(),radio.zoomRatio(),
            "jpeg".equals(frame.optString("preview_transport")) || compactPaired,sameGeometry(frame,radio.videoSize()),
            "live".equals(frame.optString("mode")),"uav_roi_v1".equals(frame.optString("control_profile")),
            "uav".equals(frame.optString("selected_kind")),age);
        if (valid) pairedControlAt = SystemClock.elapsedRealtime()-(long)Math.ceil(age);
    }

    private void closeConnection() {
        ++connection;
        HttpURLConnection request = stream;
        if (request != null) new Thread(request::disconnect, "close-stream").start();
        if (radio != null) new Thread(radio::closeLink, "close-mop").start();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private Button addButton(LinearLayout bar, String label, View.OnClickListener action) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextSize(13);
        button.setOnClickListener(action);
        bar.addView(button);
        return button;
    }

    private void setGimbalFollow(boolean enabled, String reason) {
        if (gimbalEnabled == enabled) return;
        gimbalEnabled = enabled;
        if (enabled) {
            lastGimbalSequence = -1;
            yawRejected = false;
        } else if (radio != null) {
            pendingFollowTrack=null;
            radio.stopUavFlight(reason);
            uavFlightReady = false;
        }
        gimbalButton.setText(enabled ? "云台已启用 · 等待观测" : "云台随动 关");
        refreshUavFlightActions();
        writeLog(enabled ? "gimbal_enabled" : "gimbal_disabled", detail("reason", reason));
    }

    private void resetOverhead(String reason) {
        overhead.reset();
        overheadPassed = false;
        if (overheadEnabled) overheadStatus.setText("正上方观测 · " + reason);
    }

    private void clearUavPreview() {
        selectedUavQualified = false;
        followBox=null;
        pairedControlAt = 0;
        if (uavFlightDialog != null) uavFlightDialog.dismiss();
        if (radio != null) {
            radio.stopUavFlight("画面或锁定状态已重置");
            radio.observeUavFlight(null, null, 0, 0);
            radio.monitorUavFlight(false);
        }
        uavFlightRequested = false;
        pendingFollowTrack=null;
        uavFlightReady = false;
        previousUavFlightStatus = "";
        selectedTargetKind = null;
        selectedTrackId = null;
        refreshUavFlightActions();
    }

    private volatile boolean groundPriority=true;
    private AutoLock acquisition;
    private Button searchMode;
    private long autoSeed=-1, autoUntil;
    private int autoItem;
    private String autoBoard,autoKind;

    private void note(String text) {
        android.widget.Toast.makeText(this,text,android.widget.Toast.LENGTH_SHORT).show();
    }
    private void cancelAuto() {
        acquisition=null;
        autoSeed=-1;
    }
    private boolean canChooseGround() {
        return foreground && !groundMode && !overheadEnabled && !nativeReviewOnly && nativeReady()
            && !followingFlight() && pendingFollowTrack==null && uavFlightDialog==null
            && !awaitingSelection && (selectedTrackId==null || selectedTrackId.isEmpty());
    }
    private void switchSearch() {
        if(!canChooseGround()) { note("请回到广角原生预览并解除锁定"); return; }
        cancelAuto();
        groundPriority=!groundPriority;
        searchMode.setText(groundPriority?"切到搜机":"切到人车");
        preview.updateNative(null,0);
        note(groundPriority?"广角人车优先":"广角无人机搜索");
    }
    private void armAuto(boolean vehicle) {
        if(!canChooseGround()) { note("请回到广角原生预览并解除锁定"); return; }
        if(autoSeed>=0) { note("等待板端确认，或手动解除"); return; }
        if(acquisition!=null && acquisition.vehicle==vehicle) {
            cancelAuto(); refreshUavFlightActions(); return;
        }
        groundPriority=true;
        searchMode.setText("切到搜机");
        AutoLock token=new AutoLock(vehicle,SystemClock.elapsedRealtime());
        acquisition=token;
        writeLog("auto_search",detail("vehicle",vehicle));
        refreshUavFlightActions();
        searchMode.postDelayed(()->{
            if(acquisition==token) {
                cancelAuto(); refreshUavFlightActions();
                note("未找到唯一稳定目标，请重试或点选");
            }
        },10000);
    }
    private void autoFrame(JSONObject frame,long received) {
        if(acquisition==null && autoSeed<0) return;
        long now=SystemClock.elapsedRealtime();
        String board=frame.optString("board_id","");
        double age=frameAge(frame,received);
        if(autoSeed>=0) {
            if(now>=autoUntil || !board.equals(autoBoard)) { cancelAuto(); return; }
            JSONObject box=frame.optJSONObject("locked");
            if(!awaitingSelection && box!=null && "tracking".equals(frame.optString("state"))
                    && !frame.optString("track_id").isEmpty() && autoKind.equals(box.optString("kind"))
                    && frame.optLong("seed_seq",-1)==autoSeed && frame.optInt("seed_item",-1)==autoItem
                    && age>=0 && age<400) {
                writeLog("auto_locked",detail("kind",autoKind));
                note("已锁定"+targetLabel(autoKind)+(gimbalEnabled?"":" · 可开启云台随动"));
                cancelAuto();
            }
            return;
        }
        if(!canChooseGround() || now>=acquisition.deadline || frame.has("track_id")) {
            cancelAuto(); return;
        }
        if(!frame.optBoolean("ground_priority") || !"live".equals(frame.optString("mode"))
            || !"idle".equals(frame.optString("state")) || !frame.optBoolean("rc_geometry_match")) return;
        java.util.List<AutoLock.Hit> hits=new java.util.ArrayList<>();
        JSONArray list=frame.optJSONArray("objects");
        if(list==null) return;
        for(int i=0;i<list.length();i++) {
            JSONObject obj=list.optJSONObject(i);
            if(obj==null) return;
            JSONArray box=obj.optJSONArray("box");
            if(box==null || box.length()!=4) return;
            hits.add(new AutoLock.Hit(obj.optString("kind"),obj.optInt("id",-1),obj.optDouble("score"),
                box.optDouble(0),box.optDouble(1),box.optDouble(2),box.optDouble(3)));
        }
        long seq=frame.optLong("seq",-1);
        AutoLock.Hit hit=acquisition.accept(now,board,seq,age,hits);
        if(acquisition.ambiguous) {
            cancelAuto(); note("多个同类目标，请手动点选"); return;
        }
        if(hit==null) return;
        acquisition=null;
        JSONObject body=detail("seq",seq);
        try { body.put("id",hit.id); } catch(Exception invalid) { return; }
        writeLog("auto_match",detail("kind",hit.kind));
        send("select",body);
        autoSeed=seq; autoItem=hit.id; autoBoard=board; autoKind=hit.kind; autoUntil=now+4500;
        searchMode.postDelayed(()->{
            if(autoSeed==seq) { cancelAuto(); note("未确认锁定，请检查画面或解除后重选"); }
        },4500);
    }

    private void confirmUavFlight() {
        if (!canStartUavFlight() || uavFlightDialog != null) return;
        String targetKind=selectedTargetKind;
        String trackId=selectedTrackId;
        boolean person="person".equals(targetKind);
        boolean vehicle=ImageFollow.vehicle(targetKind);
        final ImageFollow.Box agreed=followBox;
        AlertDialog dialog=new AlertDialog.Builder(this)
            .setTitle(person?"人员居中跟随":vehicle?"车辆居中跟随":"无人机居中跟随")
            .setMessage((followBox.zoom?"3×":"广角") + (person?" 人员框高":vehicle?" 车辆框宽或高":" 无人机框长边")+
                "达到 "+followBox.limit+"% 或居中近垂直时停止平移、交还飞控。保留目标框和云台随动。"+
                String.format(Locale.ROOT,"速度上限 %.1f m/s。", ImageFollow.maxSpeed(agreed.kind)) +
                "框大小不能保证安全间距，需飞手随时接管。")
            .setNegativeButton("取消",null).setPositiveButton("授权平飞",null).create();
        uavFlightDialog=dialog;
        dialog.setOnDismissListener(ignored -> uavFlightDialog=null);
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (!canStartUavFlight() || followBox.zoom!=agreed.zoom || followBox.limit!=agreed.limit || !trackId.equals(selectedTrackId) || !targetKind.equals(selectedTargetKind)) {
                dialog.setMessage("等待原目标的新鲜观测，再确认授权");
                writeLog("uav_flight_blocked",detail("reason","观测或身份在授权时变化"));
                return;
            }
            pendingFollowTrack=trackId;
            pendingFollowUntil=SystemClock.elapsedRealtime()+5000;
            JSONObject audit=detail("mode","image_center_stop");
            try {
                audit.put("stop_percent",agreed.limit).put("zoom_3x",agreed.zoom).put("target_kind",targetKind).put("track_id",trackId)
                    .put("speed_limit_mps",ImageFollow.maxSpeed(followBox.kind));
            } catch (org.json.JSONException ignored) {}
            writeLog("visual_follow_authorized",audit);
            startPendingFollow();
            uavTrackFlightButton.postDelayed(() -> {
                startPendingFollow();
                refreshUavFlightActions();
            },5000);
            refreshUavFlightActions();
            dialog.dismiss();
        });
    }

    private void startPendingFollow() {
        if (pendingFollowTrack==null) return;
        if (SystemClock.elapsedRealtime()>=pendingFollowUntil || !foreground || !gimbalEnabled
                || selectedTrackId!=null && !selectedTrackId.isEmpty() && !pendingFollowTrack.equals(selectedTrackId)) {
            pendingFollowTrack=null;
            writeLog("visual_follow_authorization_expired",null);
            return;
        }
        if (!pendingFollowTrack.equals(selectedTrackId) || !canStartUavFlight()) return;
        pendingFollowTrack=null;
        uavFlightRequested=true;
        previousUavFlightStatus="";
        writeLog("uav_flight_requested",detail("track_id",selectedTrackId));
        radio.startUavFlight();
    }

    private String limitKey(boolean person,boolean zoom) {
        return "center_stop_" + (person?"person":"uav") + (zoom?"_3x":"_wide");
    }

    private int stopLimit(boolean person,boolean zoom) {
        return preferences.getInt(limitKey(person,zoom),ImageFollow.defaultPercent(person,zoom));
    }

    private int vehicleLimit() {
        return preferences.getInt("center_stop_vehicle_wide",ImageFollow.VEHICLE_PERCENT);
    }

    private void editStopLimits() {
        if (radio==null || radio.uavFlightActive() || pendingFollowTrack!=null || uavFlightDialog!=null) {
            status.setText("请先停止自动飞行");
            return;
        }
        LinearLayout form=new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        String[] names={"广角人员框高","3× 人员框高","广角无人机框长边","3× 无人机框长边","广角车辆框宽或高"};
        EditText[] values=new EditText[names.length];
        for (int i=0;i<values.length;i++) {
            LinearLayout row=new LinearLayout(this);
            TextView label=new TextView(this);
            label.setText(names[i]+" (%)");
            label.setPadding(dp(20),0,dp(12),0);
            row.addView(label,new LinearLayout.LayoutParams(0,-2,1));
            values[i]=new EditText(this);
            values[i].setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
            values[i].setText(String.valueOf(i==4?vehicleLimit():stopLimit(i<2,i%2==1)));
            row.addView(values[i],new LinearLayout.LayoutParams(dp(100),-2));
            form.addView(row);
        }
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("停止阈值 · 有效画面占比")
            .setView(form).setNegativeButton("取消",null).setPositiveButton("保存",null).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (radio.uavFlightActive() || pendingFollowTrack!=null) { dialog.dismiss(); return; }
            SharedPreferences.Editor editor=preferences.edit();
            for (int i=0;i<values.length;i++) {
                int value=0;
                try { value=Integer.parseInt(values[i].getText().toString()); }
                catch (NumberFormatException ignored) {}
                if (value<1 || value>90) { values[i].setError("请输入 1 到 90 的整数"); return; }
                editor.putInt(i==4?"center_stop_vehicle_wide":limitKey(i<2,i%2==1),value);
            }
            editor.apply();
            followBox=null;
            uavFlightReady=false;
            refreshUavFlightActions();
            dialog.dismiss();
        });
    }

    private ImageFollow.Box imageBox(JSONObject frame,JSONObject locked,long observedAt) {
        JSONArray b=locked.optJSONArray("box"), s=frame.optJSONArray("source_size"), a=frame.optJSONArray("content_box");
        if (b==null || b.length()!=4 || s==null || s.length()!=2 || a==null || a.length()!=4) return null;
        boolean person="person".equals(locked.optString("kind"));
        boolean zoom=CameraControl.threeX(radio.zoomLensConfirmed(),radio.zoomRatio());
        if (zoom==radio.wideLensConfirmed()) return null;
        return ImageFollow.Box.from(observedAt,frame.optLong("decoded_at_monotonic_ns",0),
            locked.optString("kind"),zoom,ImageFollow.vehicle(locked.optString("kind"))?vehicleLimit():stopLimit(person,zoom),b.optDouble(0),b.optDouble(1),b.optDouble(2),b.optDouble(3),
            s.optDouble(0),s.optDouble(1),a.optDouble(0),a.optDouble(1),a.optDouble(2),a.optDouble(3));
    }

    private void observeUavPreview(JSONObject frame, long receivedNs, boolean direct) {
        if (overheadEnabled || groundMode) {
            clearUavPreview();
            return;
        }
        JSONObject locked = frame.optJSONObject("locked");
        boolean live = (direct || (pairedControlAt > 0 && controlPreviewReady()))
            && !nativeReviewOnly && !awaitingSelection && "live".equals(frame.optString("mode"));
        boolean visible = !nativeReviewOnly && !awaitingSelection && "live".equals(frame.optString("mode"));
        selectedTargetKind = visible && "tracking".equals(frame.optString("state")) && locked != null
            ? locked.optString("kind") : null;
        selectedTrackId = visible ? frame.optString("track_id", "") : "";
        boolean targetLocked = ImageFollow.vehicle(selectedTargetKind) || "person".equals(selectedTargetKind) || "uav".equals(selectedTargetKind);
        selectedUavQualified = targetLocked && "uav".equals(selectedTargetKind)
            && locked.optBoolean("flight_qualified",false)
            && "uav_roi_v1".equals(frame.optString("control_profile"));
        if (radio != null) {
            radio.monitorUavFlight(targetLocked || uavFlightRequested);
            double age = frameAge(frame,receivedNs);
            long observedAt = visible && age >= 0 && age <= UavObliqueMission.LINK_LIMIT_MS
                ? SystemClock.elapsedRealtime() - (long) Math.ceil(age) : 0;
            followBox=targetLocked?imageBox(frame,locked,observedAt):null;
            boolean person="person".equals(selectedTargetKind);
            boolean controlAllowed = live && gimbalEnabled && !yawRejected;
            boolean qualified=person || selectedUavQualified || ImageFollow.vehicle(selectedTargetKind) && direct;
            long receivedAt=visible ? receivedNs/1000000 : 0;
            radio.observeUavFlight(controlAllowed && qualified ? followBox : null, selectedTrackId,
                controlAllowed ? observedAt : 0,receivedAt);
            uavFlightReady=controlAllowed && qualified && followBox!=null && !followBox.reached()
                && followBox.fresh(SystemClock.elapsedRealtime()) && !selectedTrackId.isEmpty();
            readyRayAt=uavFlightReady?followBox.time:0;
        }
        startPendingFollow();
        refreshUavFlightActions();
    }

    private String flightReadinessReason() {
        if (overheadEnabled || groundMode) return "请先退出正上方观测";
        if (nativeReviewOnly) return "等待镜头切换确认";
        boolean threeX = CameraControl.threeX(radio.zoomLensConfirmed(),radio.zoomRatio());
        if (radio.zoomLensConfirmed() && !threeX) return "自动跟飞支持广角或固定 3×；请切换镜头";
        if (!radio.wideLensConfirmed() && !threeX) return "等待镜头回读";
        if (!threeX && !preferNative) return "请恢复广角流畅预览";
        if (!threeX && radio.videoSize() == null) return "等待广角视频尺寸 · 持续无响应请重新进入预览";
        if (!controlPreviewReady()) return threeX ? "3× 等待已确认无人机的新鲜局部复核" : "等待新鲜的广角图传";
        if (selectedTargetKind == null) return "点选目标或选择跟踪人、跟踪车";
        if ("uav".equals(selectedTargetKind) && !selectedUavQualified) return "等待无人机确认与局部复核";
        if (followBox!=null && followBox.reached()) return "目标框已达阈值或触边 · 禁止平移";
        if (!gimbalEnabled) return "请开启云台随动";
        if (yawRejected) return "云台左右指令被拒绝，请检查后重新开启随动";
        if (!freshFlightObservation()) return "等待有效身份和新鲜目标框";
        return radio.uavFlightStatus();
    }

    private String previousReadinessReason = "";

    private boolean freshFlightObservation() {
        return uavFlightReady && UavObliqueMission.fresh(SystemClock.elapsedRealtime(), readyRayAt);
    }

    private boolean canStartUavFlight() {
        return canRequestFollow() && freshFlightObservation() && controlPreviewReady() && followBox!=null
            && followBox.zoom==CameraControl.threeX(radio.zoomLensConfirmed(),radio.zoomRatio());
    }

    private boolean canRequestFollow() {
        return radio!=null && !radio.captureOnly() && !radio.uavFlightActive() && foreground && gimbalEnabled && !yawRejected
            && !nativeReviewOnly && !overheadEnabled && !groundMode
            && (preferNative && radio.wideLensConfirmed() || CameraControl.threeX(radio.zoomLensConfirmed(),radio.zoomRatio()))
            && ("person".equals(selectedTargetKind) || ImageFollow.vehicle(selectedTargetKind) || selectedUavQualified)
            && selectedTrackId!=null && !selectedTrackId.isEmpty();
    }

    private void refreshUavFlightActions() {
        if (radio == null) return;
        if (radio.captureOnly()) {
            uavTrackFlightButton.setEnabled(false);
            uavTrackFlightButton.setVisibility(View.GONE);
            uavStopButton.setVisibility(radio.uavFlightActive() ? View.VISIBLE : View.GONE);
            uavFollowStatus.setText("仅采集 · 禁用自动飞行 · 可单独操作云台");
            return;
        }
        boolean active = radio.uavFlightActive();
        boolean ready = canStartUavFlight();
        boolean person="person".equals(selectedTargetKind);
        boolean vehicle=ImageFollow.vehicle(selectedTargetKind);
        uavTrackFlightButton.setText(selectedTargetKind==null?"授权跟随":person?"人员居中跟随":vehicle?"车辆居中跟随":"无人机居中跟随");
        uavTrackFlightButton.setEnabled(pendingFollowTrack==null && ready);
        uavStopButton.setVisibility(active || pendingFollowTrack!=null ? View.VISIBLE : View.GONE);
        String message;
        if (acquisition!=null) message=acquisition.vehicle?"正在查找唯一车辆":"正在查找唯一人员";
        else if (autoSeed>=0) message="等待板端确认锁定";
        else if (pendingFollowTrack!=null) message="已授权 · 等待原目标的新鲜观测";
        else if (uavFlightRequested || active) message = radio.uavFlightStatus();
        else message = flightReadinessReason();
        if (!message.equals(previousReadinessReason)) {
            previousReadinessReason = message;
            JSONObject readiness = detail("reason", message);
            try {
                readiness.put("ready", ready).put("active", active)
                    .put("lens", radio.cameraLens()).put("zoom_ratio", radio.zoomRatio())
                    .put("track_id", selectedTrackId).put("target_kind", selectedTargetKind)
                    .put("gimbal_enabled", gimbalEnabled).put("native_ready", nativeReady())
                    .put("stream_size_ready", radio.videoSize() != null)
                    .put("native_frame_age_ms", lastNativeFrame > 0 ? SystemClock.elapsedRealtime()-lastNativeFrame : -1)
                    .put("flight_observation_ready", freshFlightObservation());
            } catch (Exception ignored) { }
            writeLog("flight_readiness", readiness);
        }
        String label = "自动飞行 · " + message;
        if (followBox!=null && Double.isFinite(followBox.size))
            label+=String.format(java.util.Locale.ROOT," · 框 %.1f%% / %d%%",100*followBox.size,followBox.limit);
        if (!label.contentEquals(uavFollowStatus.getText())) uavFollowStatus.setText(label);
        if (uavFlightRequested && !message.equals(previousUavFlightStatus)) {
            previousUavFlightStatus = message;
            writeLog("uav_flight_status", detail("status", message));
        }
    }

    private void setGroundMode(boolean enabled) {
        if (groundMode == enabled) return;
        groundMode = enabled;
        previousFlightStatus = "";
        if (enabled) setGimbalFollow(false, "进入地面靶标");
        gimbalButton.setText("云台随动 关");
        gimbalButton.setEnabled(!enabled);
        markerSelected = false;
        stopApproach();
        radio.groundMarkerEnabled(enabled);
        markerMode.setText(enabled ? "切回人员" : "地面靶标");
        approachButton.setVisibility(enabled ? View.VISIBLE : View.GONE);
        approachButton.setEnabled(false);
        flightButton.setVisibility(enabled && !radio.captureOnly() ? View.VISIBLE : View.GONE);
        flightButton.setEnabled(false);
        resetOverhead(enabled ? "等待地面靶标" : "请在流畅预览中点选人员");
        preview.invalidate();
        writeLog(enabled ? "ground_marker_open" : "ground_marker_close", null);
    }

    private GroundMarker freshMarker() {
        GroundMarker marker = groundMode && nativeReady() ? radio.groundMarker() : null;
        return marker != null && marker.fresh(SystemClock.elapsedRealtime()) ? marker : null;
    }

    private void toggleMannequinFollow() {
        boolean enabled = !radio.mannequinFollowEnabled();
        if (enabled && (!markerSelected || freshMarker() == null)) return;
        radio.setMannequinFollow(enabled);
        gimbalButton.setText(enabled ? "云台已启用 · 等待观测" : "云台随动 关");
        writeLog("mannequin_follow", detail("enabled", enabled));
    }

    private void stopApproach() {
        approach = null;
        if (approachButton != null) approachButton.setText("正上方预演");
    }

    private void toggleApproach() {
        if (approach != null) {
            stopApproach();
            writeLog("ground_approach_cancel", null);
        } else {
            GroundMarker marker = freshMarker();
            if (!markerSelected || marker == null || radio.mannequinFlightActive()) return;
            approach = new GroundApproachPreview(marker, SystemClock.elapsedRealtime());
            approachButton.setText("停止预演");
            writeLog("ground_approach_preview", null);
        }
        preview.invalidate();
    }

    private void toggleMannequinFlight() {
        if (radio.mannequinFlightActive()) {
            radio.stopMannequinFlight("飞手在 App 停止");
            writeLog("mannequin_flight_cancel", null);
            return;
        }
        if (radio.captureOnly() || !markerSelected || freshMarker() == null || approach != null || !radio.mannequinFollowEnabled()) return;
        new AlertDialog.Builder(this)
            .setTitle("静态假人 · 正上方实飞")
            .setMessage("确认目标是带专用靶标的静态假人。起飞区和垂直上方净空，整个短航段无人，起飞点与靶标地面同高。云台继续跟住靶标，飞机垂直升到 10 米后再水平靠近。")
            .setNegativeButton("取消", null)
            .setPositiveButton("确认开始", (dialog, item) -> {
                if (!foreground || !groundMode || !markerSelected || freshMarker() == null
                        || !radio.mannequinFollowEnabled()) return;
                radio.startMannequinFlight();
                writeLog("mannequin_flight_request", null);
            })
            .show();
    }

    private void observeGroundMarker() {
        GroundMarker marker = freshMarker();
        boolean activeFlight = radio.mannequinFlightActive();
        if (marker == null && !activeFlight) radio.setMannequinFollow(false);
        boolean following = radio.mannequinFollowEnabled();
        String flightStatus = radio.mannequinFlightStatus();
        if (!flightStatus.equals(previousFlightStatus)) {
            previousFlightStatus = flightStatus;
            writeLog("mannequin_flight_state", detail("status", flightStatus));
        }
        long auditNow = SystemClock.elapsedRealtime();
        if (following && marker != null && auditNow - lastMarkerFollowAudit >= 1000) {
            lastMarkerFollowAudit = auditNow;
            JSONObject sample = detail("center_x", marker.x());
            Double pitch = radio.actualGimbalPitch();
            try {
                sample.put("center_y", marker.y());
                sample.put("pitch_deg", pitch == null ? JSONObject.NULL : pitch);
                sample.put("age_ms", auditNow - marker.capturedAt);
                sample.put("flight_active", activeFlight);
            } catch (org.json.JSONException invalid) {
                throw new IllegalStateException(invalid);
            }
            writeLog("mannequin_follow_observation", sample);
        }
        flightButton.setText(activeFlight ? "停止并接管" : "飞到正上方");
        flightButton.setEnabled(activeFlight || (markerSelected && marker != null && approach == null && following));
        gimbalButton.setEnabled(activeFlight || (markerSelected && marker != null));
        String followText = following ? "云台随动 开" : "云台随动 关";
        if (!followText.contentEquals(gimbalButton.getText())) gimbalButton.setText(followText);
        if (marker == null) {
            markerSelected = false;
            if (approach != null) {
                stopApproach();
                writeLog("ground_approach_marker_lost", null);
            }
            approachButton.setEnabled(false);
            overheadStatus.setText("地面靶标 · 等待识别 · " + flightStatus);
            return;
        }
        approachButton.setEnabled(markerSelected && !activeFlight);
        if (approach != null) {
            approach.update(SystemClock.elapsedRealtime());
            overheadStatus.setText(String.format(Locale.ROOT,
                "8 m 仿真预演 · 水平误差 %.2f m · %s", approach.distance(),
                approach.complete() ? "已居中 2 秒" : "靠近中"));
        } else {
            overheadStatus.setText(String.format(Locale.ROOT, "地面靶标 · %s · 横向 %+.1f%%  纵向 %+.1f%%\n%s",
                markerSelected ? "已点选" : "请点选蓝框", (marker.x() - .5) * 100,
                (marker.y() - .5) * 100, flightStatus));
        }
    }

    private void observeOverhead(JSONObject frame, long receivedNs, boolean direct) {
        if (!overheadEnabled) return;
        if (groundMode) {
            observeGroundMarker();
            return;
        }
        if (!direct || !"live".equals(frame.optString("mode"))) {
            resetOverhead("等待实时流畅预览");
            return;
        }
        long now = SystemClock.elapsedRealtime();
        if (now - lastPitchRequest >= 1000) {
            lastPitchRequest = now;
            radio.requestGimbalPitch();
        }
        Double pitch = radio.actualGimbalPitch();
        JSONObject target = frame.optJSONObject("locked");
        JSONArray box = target == null ? null : target.optJSONArray("box");
        JSONArray source = frame.optJSONArray("source_size");
        JSONArray area = frame.optJSONArray("content_box");
        if (awaitingSelection || !"tracking".equals(frame.optString("state"))
                || target == null || !"person".equals(target.optString("kind"))
                || box == null || source == null || area == null) {
            resetOverhead(pitch == null ? "等待人员锁定 · 俯仰未收到回读"
                : String.format(Locale.ROOT, "等待人员锁定 · 俯仰 %.1f°", pitch));
            return;
        }
        double x = OverheadCheck.axisError(box.optDouble(0), box.optDouble(2), source.optDouble(0),
            area.optDouble(0), area.optDouble(2));
        double y = OverheadCheck.axisError(box.optDouble(1), box.optDouble(3), source.optDouble(1),
            area.optDouble(1), area.optDouble(3));
        double age = frame.optDouble("source_age_ms")
            + Math.max(0, frame.optDouble("rc_request_ms") - frame.optDouble("board_wait_ms"))
            + millis(SystemClock.elapsedRealtimeNanos() - receivedNs);
        if (!(age >= 0 && age <= OverheadCheck.MAX_AGE_MS) || !Double.isFinite(x) || !Double.isFinite(y)) {
            resetOverhead("目标观测过期或画面坐标无效");
            return;
        }
        long held = overhead.observe(now, x, y, age, pitch);
        boolean passed = held >= OverheadCheck.HOLD_MS;
        String angle = pitch == null ? "未收到回读" : String.format(Locale.ROOT, "%.1f°", pitch);
        String status = String.format(Locale.ROOT, "正上方观测 · 俯仰 %s  ·  横向 %+.1f%%  纵向 %+.1f%%  ·  %s",
            angle, 100 * x, 100 * y, passed ? "画面与俯仰达标" : "等待达标");
        overheadStatus.setText(status);
        if (passed != overheadPassed || now - lastOverheadAudit >= 1000) {
            JSONObject observation = detail("seq", frame.optLong("seq"));
            try {
                observation.put("x_fraction", x);
                observation.put("y_fraction", y);
                observation.put("actual_pitch_deg", pitch == null ? JSONObject.NULL : pitch);
                observation.put("age_ms", Math.round(age));
                observation.put("image_and_pitch_pass", passed);
            } catch (org.json.JSONException invalid) {
                throw new IllegalStateException(invalid);
            }
            writeLog("overhead_observation", observation);
            lastOverheadAudit = now;
        }
        overheadPassed = passed;
    }

    private void followGimbal(JSONObject frame, long receivedNs) {
        if (!gimbalEnabled || !foreground || awaitingSelection || groundMode) return;
        if (!controlPreviewReady() || !"live".equals(frame.optString("mode"))
                || frameAge(frame,receivedNs)>GimbalFollow.MAX_FRAME_AGE_MS) {
            gimbalButton.setText("云台已启用 · 等待观测");
            return;
        }
        String state = frame.optString("state");
        String label = !"tracking".equals(state) ? "云台等待锁定"
            : (!yawRejected && radio.actualGimbalYaw() != null ? "双轴随动 开" : "俯仰随动 开");
        if (!label.contentEquals(gimbalButton.getText())) gimbalButton.setText(label);
        if (!"tracking".equals(state)) return;
        long now = SystemClock.elapsedRealtime();
        if (now - lastGimbalRead >= 650) {
            lastGimbalRead = now;
            radio.requestGimbalPitch();
        }
        long sequence = frame.optLong("seq", -1);
        if (gimbalBusy || now < skipGimbalUntil
                || now - lastGimbalStep < GimbalFollow.MIN_COMMAND_INTERVAL_MS
                || sequence <= lastGimbalSequence) return;
        JSONObject target = frame.optJSONObject("locked");
        JSONArray box = target == null ? null : target.optJSONArray("box");
        JSONArray source = frame.optJSONArray("source_size");
        JSONArray content = frame.optJSONArray("content_box");
        if (box == null || box.length() != 4 || source == null || content == null) return;
        double age=frameAge(frame,receivedNs);
        final double errorX=OverheadCheck.axisError(box.optDouble(0),box.optDouble(2),source.optDouble(0),content.optDouble(0),content.optDouble(2));
        final double errorY=OverheadCheck.axisError(box.optDouble(1),box.optDouble(3),source.optDouble(1),content.optDouble(1),content.optDouble(3));
        double opticalGain = CameraControl.gain(radio.wideLensConfirmed(),radio.zoomLensConfirmed(),radio.zoomRatio());
        double degrees = GimbalFollow.pitchErrorStep(errorY,age)*opticalGain;
        Double yawBefore = radio.actualGimbalYaw();
        Double pitchBefore = radio.actualGimbalPitch();
        double yaw = (yawRejected || (pitchBefore != null && pitchBefore < -83) ? 0
            : GimbalFollow.yawStep(errorX, age, yawBefore)) * opticalGain;
        if (degrees == 0 && yaw == 0) return;
        gimbalBusy = true;
        lastGimbalSequence = sequence;
        lastGimbalStep = now;
        long command = ++gimbalCommand;
        radio.stepGimbal(degrees, yaw, error -> runOnUiThread(() -> {
            if (command != gimbalCommand || !gimbalBusy) return;
            gimbalBusy = false;
            JSONObject result = detail("pitch_deg", degrees);
            try {
                result.put("seq", sequence);
                result.put("age_ms", Math.round(age));
                result.put("optical_gain",opticalGain);
                result.put("error_model","image_center");
                result.put("actual_pitch_before_deg", pitchBefore == null ? JSONObject.NULL : pitchBefore);
                result.put("yaw_deg", yaw);
                result.put("actual_body_yaw_before_deg", yawBefore == null ? JSONObject.NULL : yawBefore);
                if (Double.isFinite(errorX)) result.put("center_x", .5 + errorX);
                result.put("center_y", Math.round((.5+errorY)*1000)/1000.0);
                result.put("error", error == null ? JSONObject.NULL : error);
            } catch (org.json.JSONException invalid) {
                throw new IllegalStateException(invalid);
            }
            writeLog("gimbal_pitch", result);
            if (error != null) {
                if (yaw == 0) stopGimbalWithError(error);
                else {
                    yawRejected = true;
                    if (followingFlight()) radio.observeUavFlight(null, null, 0, 0);
                    else radio.stopUavFlight("云台左右指令被拒绝");
                    writeLog("gimbal_yaw_rejected", detail("error", error));
                    android.widget.Toast.makeText(this, "云台左右指令被拒绝 · " + error,
                        android.widget.Toast.LENGTH_SHORT).show();
                }
            } else gimbalButton.postDelayed(() -> recordGimbalResponse(command, sequence, pitchBefore, yawBefore), 245);
        }));
        gimbalButton.postDelayed(() -> {
            if (command == gimbalCommand && gimbalBusy) {
                gimbalBusy = false;
                stopGimbalWithError("云台响应超时");
            }
        }, 1100);
    }

    private void recordGimbalResponse(long command, long sequence, Double before, Double yawBefore) {
        Double after = radio.actualGimbalPitch();
        Double yawAfter = radio.actualGimbalYaw();
        JSONObject measured = detail("seq", sequence);
        try {
            measured.put("superseded", gimbalCommand != command);
            measured.put("actual_pitch_deg", after == null ? JSONObject.NULL : after);
            if (before != null && after != null) measured.put("actual_delta_deg", after - before);
            measured.put("actual_body_yaw_deg", yawAfter == null ? JSONObject.NULL : yawAfter);
            if (yawBefore != null && yawAfter != null) measured.put("actual_yaw_delta_deg", yawAfter - yawBefore);
        } catch (org.json.JSONException invalid) {
            throw new IllegalStateException(invalid);
        }
        writeLog("gimbal_response", measured);
    }

    private void stopGimbalWithError(String error) {
        if (!gimbalEnabled) return;
        if (followingFlight()) {
            gimbalEnabled = false;
            uavFlightReady = false;
            radio.observeUavFlight(null, null, 0, 0);
            gimbalButton.setText("云台故障 · 跟飞悬停等待");
        } else setGimbalFollow(false, error);
        android.widget.Toast.makeText(this, "云台随动已关闭 · " + error,
            android.widget.Toast.LENGTH_SHORT).show();
    }

    private void settings() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(24), 0, dp(24), 0);
        EditText url = new EditText(this);
        url.setSingleLine();
        url.setHint("http://妙算3地址:8765");
        url.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        url.setText(address);
        EditText key = new EditText(this);
        key.setSingleLine();
        key.setHint("连接码");
        key.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        key.setText(token);
        box.addView(url);
        box.addView(key);
        new AlertDialog.Builder(this).setTitle("连接妙算 3").setView(box)
            .setNegativeButton("取消", null)
            .setPositiveButton("保存并连接", (dialog, which) -> {
                String value = url.getText().toString().trim().replaceAll("/+$", "");
                try {
                    URL parsed = new URL(value);
                    if (!parsed.getProtocol().equals("http") || parsed.getHost().isEmpty()
                            || parsed.getUserInfo() != null || !parsed.getFile().isEmpty()
                            || parsed.getRef() != null) throw new IllegalArgumentException();
                } catch (Exception invalid) {
                    status.setText("地址应为 http://IP:端口");
                    return;
                }
                address = value;
                token = key.getText().toString().trim();
                preferences.edit().putString("address", address).putString("token", token).apply();
                reconnect();
            }).show();
    }

    private HttpURLConnection open(String base, String key, String path) throws Exception {
        HttpURLConnection request = (HttpURLConnection) new URL(base + path).openConnection();
        request.setConnectTimeout(2500);
        request.setReadTimeout(3500);
        request.setInstanceFollowRedirects(false);
        request.setRequestProperty("Authorization", "Bearer " + key);
        return request;
    }

    private void reconnect() {
        setGimbalFollow(false, "重新连接");
        int generation = ++connection;
        HttpURLConnection old = stream;
        if (old != null) new Thread(old::disconnect, "close-stream").start();
        preview.update(null, null);
        status.setText("连接中…");
        final String base = address;
        final String key = token;
        new Thread(() -> readFrames(generation, base, key), "field-preview").start();
    }

    private static final class PreviewPacket {
        final JSONObject frame;
        final Bitmap image;
        final long received;

        PreviewPacket(JSONObject frame, Bitmap image, long received) {
            this.frame = frame;
            this.image = image;
            this.received = received;
        }
    }

    private static double millis(long nanos) {
        return nanos / 1_000_000.0;
    }

    private static int validHeader(int size) {
        if (size < 2 || size > 65536) throw new IllegalStateException("画面元数据异常");
        return size;
    }

    private static int validJpeg(JSONObject frame) throws Exception {
        int size = frame.getInt("jpeg_bytes");
        if (size < 1 || size > 2000000) throw new IllegalStateException("画面长度异常");
        return size;
    }

    private static PreviewPacket decodeRadio(byte[] payload, long received) throws Exception {
        if (payload.length < 4) throw new IllegalStateException("画面数据不足");
        int header = validHeader(ByteBuffer.wrap(payload).getInt());
        int offset = 4 + header;
        if (offset > payload.length) throw new IllegalStateException("画面元数据不足");
        JSONObject frame = new JSONObject(new String(payload, 4, header, StandardCharsets.UTF_8));
        int size = validJpeg(frame);
        if (size != payload.length - offset) throw new IllegalStateException("画面数据长度不符");
        return new PreviewPacket(frame, BitmapFactory.decodeByteArray(payload, offset, size), received);
    }

    private static PreviewPacket decodeHttp(InputStream packet) throws Exception {
        try (DataInputStream input = new DataInputStream(packet)) {
            byte[] header = new byte[validHeader(input.readInt())];
            input.readFully(header);
            JSONObject frame = new JSONObject(new String(header, StandardCharsets.UTF_8));
            byte[] jpeg = new byte[validJpeg(frame)];
            input.readFully(jpeg);
            long received = SystemClock.elapsedRealtimeNanos();
            return new PreviewPacket(frame, BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length), received);
        }
    }

    private static boolean sameGeometry(JSONObject frame, int[] video) {
        JSONArray content = frame.optJSONArray("content_box");
        if (video == null || video[0] <= 0 || video[1] <= 0 || content == null || content.length() != 4)
            return false;
        double height = content.optDouble(3) - content.optDouble(1);
        double width = content.optDouble(2) - content.optDouble(0);
        return height > 0 && width > 0 && Math.abs(width * video[1] / (height * video[0]) - 1) < .025;
    }

    private void readFrames(int generation, String base, String key) {
        long sequence = -1;
        String previousError = "";
        long lastFrame = SystemClock.elapsedRealtime();
        boolean metadataSupported = true;
        long geometryRetry = 0;
        boolean previousDirect = false;
        String previousWarmup = "";
        boolean warmupLogged = false;
        ZoomControlStream zoomStream=new ZoomControlStream();
        while (connection == generation) {
            if (awaitingSelection) {
                zoomStream.reset();
                // Do not publish pre-selection observations while the command is in flight.
                SystemClock.sleep(25);
                continue;
            }
            if (nativeReviewOnly) {
                zoomStream.reset();
                SystemClock.sleep(120);
                continue;
            }
            HttpURLConnection request = null;
            try {
                final int code;
                InputStream packet = null;
                byte[] radioPacket = null;
                FieldLink.Reply timing = null;
                long requestStarted = SystemClock.elapsedRealtimeNanos();
                long radioReceived = 0;
                boolean direct = metadataSupported && nativeReady()
                    && SystemClock.elapsedRealtime() >= geometryRetry;
                // No bitmap is displayed during wide startup. Never treat these
                // observations as control-ready before geometry is established.
                boolean warmup=radio!=null && metadataSupported && preferNative && !direct
                    && !radio.zoomLensConfirmed();
                boolean compact=radio!=null && metadataSupported && !direct && !warmup
                    && zoomStream.useMetadata(SystemClock.elapsedRealtime(),
                        CameraControl.threeX(radio.zoomLensConfirmed(),radio.zoomRatio()));
                if (direct != previousDirect) sequence = -1;
                previousDirect = direct;
                if (radio == null) {
                    request = open(base, key, "/frame?after=" + sequence);
                    stream = request;
                    if (connection != generation) return;
                    code = request.getResponseCode();
                    if (code == 200) packet = request.getInputStream();
                } else {
                    // Use the existing ground batch as soon as the wide lens is
                    // confirmed. The board can warm the same detector before the
                    // video surface is ready, without publishing UI observations.
                    boolean groundBatch = groundPriority && (direct || (warmup && radio.wideLensConfirmed()));
                    FieldLink.Reply reply = radio.exchange(
                        direct || compact || warmup ? 5 : 1, sequence, groundBatch ? 1 : 0);
                    timing = reply;
                    code = reply.status;
                    radioReceived = SystemClock.elapsedRealtimeNanos();
                    if (code == 200) radioPacket = reply.payload;
                }
                if ((direct || compact || warmup) && (code == 400 || code == 404)) {
                    metadataSupported = false;
                    zoomStream.reset();
                    writeLog("native_metadata_unsupported", null);
                    continue;
                }
                if (code == 204) {
                    if (compact) zoomStream.reset();
                    if (SystemClock.elapsedRealtime() - lastFrame > 2200) {
                        streamStatus(generation, "已连接，等待相机画面", true);
                        sequence = -1;
                    }
                    continue;
                }
                if (code != 200) throw new IllegalStateException("HTTP " + code);
                PreviewPacket decoded;
                boolean compactPaired;
                if (warmup) {
                    zoomStream.reset();
                    JSONObject meta=new JSONObject(new String(radioPacket, StandardCharsets.UTF_8));
                    if (!meta.optBoolean("camera_live", false) || !"live".equals(meta.optString("mode")))
                        throw new java.io.IOException("热启动仅接受实时相机观测");
                    sequence=meta.getLong("seq");
                    if (!warmupLogged && meta.optBoolean("ground_priority")) {
                        warmupLogged = true;
                        writeLog("native_ground_warmup", detail("seq", sequence));
                    }
                    lastFrame=SystemClock.elapsedRealtime();
                    String message=lastNativeFrame==0 ? "等待相机原生画面" : "原生预览 · 等待画幅确认";
                    if (!message.equals(previousWarmup)) streamStatus(generation,message,true);
                    previousWarmup=message;
                    continue;
                }
                previousWarmup="";
                if (compact) {
                    JSONObject meta=new JSONObject(new String(radioPacket, StandardCharsets.UTF_8));
                    compactPaired=zoomStream.observeMetadata(meta,
                        CameraControl.threeX(radio.zoomLensConfirmed(),radio.zoomRatio()) && sameGeometry(meta,radio.videoSize()));
                    meta.put("preview_transport","control_metadata");
                    meta.put("paired_zoom_reference",compactPaired);
                    meta.put("mop_metadata_bytes",radioPacket.length);
                    decoded=new PreviewPacket(meta,null,radioReceived);
                } else if (direct) {
                    compactPaired=false;
                    JSONObject meta = new JSONObject(new String(radioPacket, StandardCharsets.UTF_8));
                    int[] video = radio.videoSize();
                    if (!sameGeometry(meta, video)) {
                        JSONObject reason = detail("source", meta.optJSONArray("content_box"));
                        if (video != null) reason.put("native", new JSONArray(video));
                        writeLog("native_geometry_mismatch", reason);
                        geometryRetry = SystemClock.elapsedRealtime() + 3000;
                        continue;
                    }
                    meta.put("preview_transport", "native");
                    meta.put("native_video_size", new JSONArray(video));
                    meta.put("mop_metadata_bytes", radioPacket.length);
                    decoded = new PreviewPacket(meta, null, radioReceived);
                } else {
                    compactPaired=false;
                    decoded = radioPacket == null ? decodeHttp(packet) : decodeRadio(radioPacket, radioReceived);
                    if (decoded.image == null) throw new IllegalStateException("JPEG 解码失败");
                    decoded.image.prepareToDraw();
                    decoded.frame.put("preview_transport", "jpeg");
                    if (radio != null && radio.zoomLensConfirmed() &&
                            !"r3_guard_border".equals(decoded.frame.optString("detector_profile"))) {
                        streamStatus(generation, "妙算未加载长焦检测模型", true);
                        SystemClock.sleep(500);
                        continue;
                    }
                    if (radio!=null) zoomStream.observeJpeg(decoded.frame,SystemClock.elapsedRealtime(),
                        CameraControl.threeX(radio.zoomLensConfirmed(),radio.zoomRatio())
                            && sameGeometry(decoded.frame,radio.videoSize()));
                }
                long decodeDone = SystemClock.elapsedRealtimeNanos();
                JSONObject frame = decoded.frame;
                if (radio != null && (!frame.optBoolean("camera_live",false) || !"live".equals(frame.optString("mode"))))
                    throw new java.io.IOException("来源未确认为实时相机，已停用识别框与跟随");
                sequence = frame.getLong("seq");
                lastFrame = SystemClock.elapsedRealtime();
                if (!previousError.isEmpty()) writeLog("link_restored", null);
                previousError = "";
                if (radio != null) {
                    if (timing!=null) frame.put("lock_ms",timing.lockMs).put("write_ms",timing.writeMs)
                        .put("header_ms",timing.headerMs).put("body_ms",timing.bodyMs);
                    frame.put("rc_lens", radio.cameraLens());
                    frame.put("rc_zoom_ratio", radio.zoomRatio());
                    // Application payload, excluding transport headers and retransmissions.
                    if (radioPacket != null) frame.put("rc_payload_bytes",radioPacket.length);
                    frame.put("rc_compact_requested",compact);
                    frame.put("rc_metadata_supported",metadataSupported);
                    frame.put("rc_geometry_match",sameGeometry(frame,radio.videoSize()));
                    frame.put("rc_fixed_three_x",CameraControl.threeX(radio.zoomLensConfirmed(),radio.zoomRatio()));
                    int[] nativeSize = radio.videoSize();
                    if (nativeSize != null) frame.put("native_video_size", new JSONArray(nativeSize));
                    frame.put("gimbal_pitch_deg", radio.actualGimbalPitch());
                    frame.put("gimbal_body_yaw_deg", radio.actualGimbalYaw());
                    frame.put("recording", recordingRequested);
                }
                frame.put("rc_request_ms", millis(decoded.received - requestStarted));
                frame.put("rc_decode_ms", millis(decodeDone - decoded.received));
                if (connection != generation) return;
                runOnUiThread(() -> {
                    if (connection != generation || nativeReviewOnly) return;
                    try {
                        // The reader thread may still be serializing frame. Keep it read-only.
                        double queueMs = millis(SystemClock.elapsedRealtimeNanos()-decodeDone);
                        writeLog("frame_consumed",detail("seq",frame.optLong("seq",-1))
                            .put("board_id",frame.optString("board_id"))
                            .put("decoded_at_monotonic_ns",frame.optLong("decoded_at_monotonic_ns",-1))
                            .put("age_ms",frameAge(frame,decoded.received))
                            .put("ui_queue_ms",queueMs));
                    } catch (Exception ignored) { }
                    observeControlPreview(frame,decoded.received,direct,compactPaired);
                    if (radio!=null && preferNative) {
                        // Never cover the live texture with a delayed detector bitmap.
                        // Rendering a paired zoom overlay does not grant direct control.
                        boolean aligned = frame.has("native_video_size") && sameGeometry(frame,radio.videoSize())
                            && lastNativeFrame>0 && SystemClock.elapsedRealtime()-lastNativeFrame<900
                            && (direct || (radio.zoomLensConfirmed() && (!compact || compactPaired)));
                        double age = frameAge(frame,decoded.received);
                        preview.updateNative(aligned && age>=0 && age<400 ? frame : null,age);
                    } else if (direct) {
                        double transport = Math.max(0, frame.optDouble("rc_request_ms", 0)
                            - frame.optDouble("board_wait_ms", 0));
                        double age = frame.optDouble("source_age_ms", 400) + transport;
                        preview.updateNative(frame, age);
                    } else if (!compact) preview.update(frame, decoded.image);
                    followGimbal(frame,decoded.received);
                    observeOverhead(frame, decoded.received, direct);
                    observeUavPreview(frame, decoded.received, direct);
                    autoFrame(frame,decoded.received);
                    if (!compact) preview.firstDrawReceived = decoded.received;
                    String label = frameStatus(frame);
                    if (!label.contentEquals(status.getText())) status.setText(label);
                });
                writeLog("frame", frame);
            } catch (Exception failure) {
                if (connection != generation) return;
                String message = failure.getMessage();
                if (message == null) message = failure.getClass().getSimpleName();
                if (!message.equals(previousError)) writeLog("link_error", detail("message", message));
                previousError = message;
                previousWarmup = "";
                zoomStream.reset();
                streamStatus(generation, "连接异常 · " + message, true);
                sequence = -1;
                SystemClock.sleep(750);
            } finally {
                if (request != null) request.disconnect();
            }
        }
    }

    private String frameStatus(JSONObject frame) {
        String state = frame.optString("state");
        String label = "待选择";
        if ("tracking".equals(state)) label = "跟踪中";
        if ("unconfirmed".equals(state)) label = "重新确认中";
        if ("lost".equals(state)) label = "目标丢失，请重新点选";
        String mode = radio!=null && preferNative
            ? (radio.videoSize()==null ? "原生预览 · 等待尺寸" : "原生预览")
            : "ZOOM_CAMERA".equals(frame.optString("rc_lens")) ? "长焦同步识别"
            : "native".equals(frame.optString("preview_transport"))
            ? "流畅预览" : ("live".equals(frame.optString("mode")) ? "同步预览" : "回放");
        return mode + " · " + label + "\n" + frame.optInt("count") + " 个目标 · "
            + Math.round(frame.optDouble("compute_ms", 0)) + " ms"
            + (frame.optJSONArray("uav_proposals") != null && frame.optJSONArray("uav_proposals").length()>0
                ? " · " + frame.optJSONArray("uav_proposals").length() + " 条线索" : "");
    }

    private void streamStatus(int generation, String message, boolean clear) {
        runOnUiThread(() -> {
            if (connection != generation) return;
            status.setText(message);
            if(clear) cancelAuto();
            if (clear) {
                setGimbalFollow(false, "图传中断");
                clearUavPreview();
                if (groundMode) {
                    radio.stopMannequinFlight("图传链路中断");
                    markerSelected = false;
                    stopApproach();
                    approachButton.setEnabled(false);
                }
                resetOverhead("等待图传");
            }
            if (clear && preview.directVideo && nativeReady()) preview.updateNative(null, 0);
            else if (clear) preview.update(null, null);
        });
    }

    private boolean followingFlight() {
        return radio != null && radio.uavFlightActive();
    }

    private void send(String action, JSONObject body) {
        cancelAuto();
        if (groundMode && "clear".equals(action)) {
            radio.stopMannequinFlight("解除靶标锁定");
            radio.setMannequinFollow(false);
            markerSelected = false;
            stopApproach();
            approachButton.setEnabled(false);
            preview.invalidate();
            return;
        }
        if ((radio == null && token.isEmpty()) || awaitingSelection) return;
        int generation = connection;
        String base = address;
        String key = token;
        awaitingSelection = true;
        clearUavPreview();
        preview.resetBoxMotion();
        resetOverhead("等待重新确认");
        if ("clear".equals(action)) setGimbalFollow(false, "解除锁定");
        else skipGimbalUntil = SystemClock.elapsedRealtime() + 500;
        writeLog(action + "_request", body);
        commands.execute(() -> {
            HttpURLConnection request = null;
            try {
                final int code;
                if (radio == null) {
                    request = open(base, key, "/" + action);
                    request.setRequestMethod("POST");
                    request.setDoOutput(true);
                    request.setRequestProperty("Content-Type", "application/json");
                    byte[] data = body.toString().getBytes(StandardCharsets.UTF_8);
                    request.setFixedLengthStreamingMode(data.length);
                    try (OutputStream output = request.getOutputStream()) { output.write(data); }
                    code = request.getResponseCode();
                } else {
                    code = radio.exchange("clear".equals(action) ? 3 : 2,
                        body.optLong("seq", -1), body.optInt("id", -1)).status;
                }
                JSONObject result = detail("http", code);
                writeLog(action + "_reply", result);
                if (code != 200) runOnUiThread(() -> {
                    if (connection == generation) android.widget.Toast.makeText(this,
                        "画面已更新，请重新点选目标", android.widget.Toast.LENGTH_SHORT).show();
                });
            } catch (Exception failure) {
                writeLog(action + "_error", detail("type", failure.getClass().getSimpleName()));
            } finally {
                if (request != null) request.disconnect();
                runOnUiThread(() -> {
                    awaitingSelection = false;
                    skipGimbalUntil = SystemClock.elapsedRealtime() + 250;
                });
            }
        });
    }

    private static String targetLabel(String kind) {
        if ("person".equals(kind)) return "人";
        if (ImageFollow.vehicle(kind)) return "车辆";
        if ("uav".equals(kind)) return "无人机";
        if ("fire hydrant".equals(kind)) return "消防栓";
        return kind;
    }

    private static JSONObject detail(String key, Object value) {
        JSONObject object = new JSONObject();
        try { object.put(key, value); } catch (Exception impossible) { throw new IllegalArgumentException(impossible); }
        return object;
    }

    private synchronized void writeLog(String event, JSONObject detail) {
        try (FileOutputStream output = new FileOutputStream(log, true)) {
            JSONObject entry = new JSONObject();
            entry.put("time_ms", System.currentTimeMillis());
            entry.put("elapsed_ns", SystemClock.elapsedRealtimeNanos());
            entry.put("event", event);
            if (detail != null) entry.put("detail", detail);
            output.write((entry.toString() + "\n").getBytes(StandardCharsets.UTF_8));
        } catch (Exception failure) {
            android.util.Log.e("UDTA", "Writing session log failed", failure);
        }
    }

    private void toggleRecording() {
        if (recordingRequested) {
            stopRecording("手动结束");
            return;
        }
        File folder = new File(log.getParentFile(), log.getName() + "-camera-" + (++recordingNumber));
        try {
            radio.startRecording(folder);
            recordingFolder = folder;
            recordingRequested = true;
            recordButton.setText("停止录像");
            writeLog("record_start", detail("directory", folder.getName()));
            recordButton.postDelayed(this::showRecordingState, 1000);
        } catch (java.io.IOException failure) {
            status.setText(failure.getMessage());
            writeLog("record_error", detail("reason", failure.getMessage()));
        }
    }

    private void showRecordingState() {
        if (!recordingRequested) return;
        if (radio.recordingFinished()) {
            stopRecording(radio.recordingStatus());
            return;
        }
        recordButton.setContentDescription(radio.recordingStatus());
        recordButton.postDelayed(this::showRecordingState, 1000);
    }

    private void stopRecording(String reason) {
        radio.stopRecording();
        recordingRequested = false;
        recordButton.setText("录像");
        JSONObject ended = detail("reason", reason);
        try { ended.put("directory", recordingFolder.getName()); } catch (Exception ignored) { }
        writeLog("record_stop", ended);
    }

    private void pickLogDestination() {
        if (radio != null && !radio.recordingFinished()) {
            android.widget.Toast.makeText(this, "请先停止录像并等待保存", android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        File[] sessions = log.getParentFile().listFiles((dir, name) -> name.endsWith(".jsonl"));
        if (sessions == null || sessions.length == 0) return;
        java.util.Arrays.sort(sessions, java.util.Comparator.comparing(File::getName).reversed());
        String[] labels = new String[sessions.length];
        for (int i = 0; i < sessions.length; i++)
            labels[i] = sessions[i].equals(log) ? "当前会话 " + sessions[i].getName() : sessions[i].getName();
        new AlertDialog.Builder(this).setTitle("导出日志和原始录像").setItems(labels, (dialog, which) -> {
            exportSession = sessions[which];
            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            intent.setType("application/zip");
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.putExtra(Intent.EXTRA_TITLE, exportSession.getName().replace(".jsonl", ".zip"));
            startActivityForResult(intent, EXPORT);
        }).show();
    }

    private File exportSession;
    private final ExecutorService exports = Executors.newSingleThreadExecutor();

    private static void addZipFile(ZipOutputStream archive, File file, String archiveName,
                                   long byteLimit) throws java.io.IOException {
        archive.putNextEntry(new ZipEntry(archiveName));
        try (InputStream input = new FileInputStream(file)) {
            byte[] buffer = new byte[64 * 1024];
            long remaining = byteLimit;
            while (remaining > 0) {
                int count = input.read(buffer, 0, (int) Math.min(remaining, buffer.length));
                if (count < 0) throw new java.io.EOFException(file.getName());
                archive.write(buffer, 0, count);
                remaining -= count;
            }
        }
        archive.closeEntry();
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != EXPORT || result != RESULT_OK || data == null || exportSession == null) return;
        Uri uri = data.getData();
        File selected = exportSession;
        long logSize;
        synchronized (this) { logSize = selected.length(); }
        exports.execute(() -> {
            try (OutputStream output = getContentResolver().openOutputStream(uri, "wt")) {
                if (output == null) throw new IllegalStateException("Destination unavailable");
                try (ZipOutputStream archive = new ZipOutputStream(new BufferedOutputStream(output, 128 * 1024))) {
                    archive.setLevel(0);
                    addZipFile(archive, selected, selected.getName(), logSize);
                    File[] folders = selected.getParentFile().listFiles((dir, name) ->
                        name.startsWith(selected.getName() + "-camera-"));
                    if (folders != null) for (File dir : folders) {
                        File[] files = dir.listFiles(File::isFile);
                        if (files != null) for (File file : files)
                            addZipFile(archive, file, dir.getName() + "/" + file.getName(), file.length());
                    }
                }
                writeLog("export_complete", detail("session", selected.getName()));
                runOnUiThread(() -> android.widget.Toast.makeText(this, "采集包已导出",
                    android.widget.Toast.LENGTH_SHORT).show());
            } catch (Exception failure) {
                writeLog("export_error", detail("reason", failure.getClass().getSimpleName()));
                runOnUiThread(() -> android.widget.Toast.makeText(this, "采集包导出失败",
                    android.widget.Toast.LENGTH_SHORT).show());
            }
        });
    }

    @Override protected void onDestroy() {
        if (radio != null) {
            radio.setAudit(null);
            radio.closeTelemetry();
        }
        commands.shutdown();
        exports.shutdown();
        renderAudit.shutdown();
        writeLog("session_close", null);
        super.onDestroy();
    }

    private final class Preview extends View {
        private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final RectF imageArea = new RectF();
        private final RectF visibleArea = new RectF();
        private JSONObject frame;
        private Bitmap image;
        private long firstDrawReceived;
        private boolean directVideo;
        private long overlayExpires;
        private final BoxMotion boxMotion = new BoxMotion();
        private String motionKind;

        Preview() { super(FieldVision.this); setContentDescription("实时画面，点选目标"); }

        void update(JSONObject packet, Bitmap bitmap) {
            if (radio!=null && preferNative) {
                updateNative(null,0);
                return;
            }
            resetBoxMotion();
            setPacket(packet, bitmap);
            directVideo = false;
        }

        private void setPacket(JSONObject packet, Bitmap bitmap) {
            frame = packet;
            image = bitmap;
            firstDrawReceived = 0;
            invalidate();
        }

        void updateNative(JSONObject packet, double age) {
            long now = SystemClock.elapsedRealtime();
            long remainingMs = Math.max(0, (long) (400 - age));
            if (!directVideo || awaitingSelection || overheadEnabled || packet == null
                    || !"tracking".equals(packet.optString("state"))) resetBoxMotion();
            else {
                JSONObject target = packet.optJSONObject("locked");
                JSONArray box = target == null ? null : target.optJSONArray("box");
                if (box == null || box.length() != 4) resetBoxMotion();
                else {
                    String kind = target.optString("kind");
                    if (!kind.equals(motionKind)) resetBoxMotion();
                    motionKind = kind;
                    boxMotion.update(now, age, box.optDouble(0), box.optDouble(1),
                        box.optDouble(2), box.optDouble(3));
                }
            }
            setPacket(packet, null);
            directVideo = true;
            overlayExpires = now + remainingMs;
            if (packet!=null) postInvalidateDelayed(remainingMs + 1);
        }

        void resetBoxMotion() {
            boxMotion.reset();
            motionKind = null;
        }

        private boolean stale() {
            return directVideo && SystemClock.elapsedRealtime() >= overlayExpires;
        }

        private RectF rect(JSONArray box) {
            return rect(box, 0, 0);
        }

        private RectF rect(JSONArray box, double dx, double dy) {
            if (box == null || box.length() != 4) return null;
            float w = imageArea.width(), h = imageArea.height();
            double x0 = 0, y0 = 0, scaleX = 1, scaleY = 1;
            if (directVideo) {
                JSONArray content = frame.optJSONArray("content_box");
                JSONArray source = frame.optJSONArray("source_size");
                if (content == null || source == null) return null;
                double cw = content.optDouble(2) - content.optDouble(0);
                double ch = content.optDouble(3) - content.optDouble(1);
                if (!(cw > 0 && ch > 0)) return null;
                x0 = content.optDouble(0) / cw;
                y0 = content.optDouble(1) / ch;
                scaleX = source.optDouble(0) / cw;
                scaleY = source.optDouble(1) / ch;
            }
            return new RectF(imageArea.left + (float)((box.optDouble(0) + dx) * scaleX - x0) * w,
                imageArea.top + (float)((box.optDouble(1) + dy) * scaleY - y0) * h,
                imageArea.left + (float)((box.optDouble(2) + dx) * scaleX - x0) * w,
                imageArea.top + (float)((box.optDouble(3) + dy) * scaleY - y0) * h);
        }

        @Override protected void onDraw(Canvas canvas) {
            if (nativeReviewOnly) return;
            long drawStart = SystemClock.elapsedRealtimeNanos();
            if (!directVideo) canvas.drawColor(Color.rgb(5, 11, 17));
            if (!directVideo && (image == null || frame == null)) {
                ink.setColor(Color.LTGRAY);
                ink.setTextSize(dp(15));
                ink.setTextAlign(Paint.Align.CENTER);
                canvas.drawText("等待妙算 3 画面", getWidth() / 2f, getHeight() / 2f, ink);
                ink.setTextAlign(Paint.Align.LEFT);
                return;
            }
            if (frame == null || stale()) return;
            JSONArray source = frame.optJSONArray("native_video_size");
            int videoWidth = directVideo ? source.optInt(0) : image.getWidth();
            int videoHeight = directVideo ? source.optInt(1) : image.getHeight();
            if (videoWidth <= 0 || videoHeight <= 0) return;
            float scale = Math.min(getWidth() / (float) videoWidth, getHeight() / (float) videoHeight);
            float w = videoWidth * scale, h = videoHeight * scale;
            visibleArea.set((getWidth() - w) / 2, (getHeight() - h) / 2,
                (getWidth() + w) / 2, (getHeight() + h) / 2);
            imageArea.set(visibleArea);
            canvas.save();
            canvas.clipRect(visibleArea);
            if (!directVideo) canvas.drawBitmap(image, null, imageArea, ink);
            if (overheadEnabled) {
                ink.setColor(Color.WHITE);
                ink.setStyle(Paint.Style.STROKE);
                ink.setStrokeWidth(dp(1));
                float dx = (float) OverheadCheck.CENTER_LIMIT * w;
                float dy = (float) OverheadCheck.CENTER_LIMIT * h;
                canvas.drawRect(imageArea.centerX() - dx, imageArea.centerY() - dy,
                    imageArea.centerX() + dx, imageArea.centerY() + dy, ink);
                ink.setStyle(Paint.Style.FILL);
            }
            if (groundMode) {
                GroundMarker marker = freshMarker();
                if (marker != null) drawBox(canvas, markerRect(marker), markerSelected ? GOLD : BLUE,
                    markerSelected ? "已点选靶标" : "地面靶标", dp(3));
                if (approach != null) drawApproach(canvas);
                canvas.restore();
                return;
            }
            JSONArray partial=frame.optJSONArray("partial_visual_box");
            if (partial!=null && partial.length()==4 && "unconfirmed".equals(frame.optString("state"))
                    && frame.optJSONObject("locked")==null && "uav".equals(frame.optString("selected_kind")))
                drawBox(canvas,rect(partial),Color.rgb(230,170,70),"边缘线索 · 未锁定",dp(1));
            JSONArray objects = frame.optJSONArray("objects");
            {
                JSONArray proposals = frame.optJSONArray("uav_proposals");
                if (proposals != null) for (int i=0;i<proposals.length();i++) {
                    JSONObject p=proposals.optJSONObject(i);
                    JSONArray box=p==null ? null : p.optJSONArray("box");
                    if (box == null) continue;
                    boolean conflict=conflictsWithHydrant(p,objects);
                    boolean reentry=reentryProposal(p);
                    if ((showUavProposals || conflict || reentry) && !confirmedProposal(p,objects))
                        drawBox(canvas,rect(box),Color.rgb(230,170,70),
                            (reentry?"重入候选":conflict?"待核实无人机":"待核实")+" #"+(p.optInt("id")+1),dp(1));
                }
            }
            if (objects != null) for (int i = 0; i < objects.length(); i++) {
                JSONObject item = objects.optJSONObject(i);
                if (item == null || hideConflictingHydrant(item)) continue;
                String kind = item.optString("kind");
                drawBox(canvas, rect(item.optJSONArray("box")), "uav".equals(kind) ? GREEN : BLUE,
                    targetLabel(kind) + " " + Math.round(item.optDouble("score") * 100) + "%", dp(2));
            }
            JSONObject locked = frame.optJSONObject("locked");
            if (locked != null) {
                long now = SystemClock.elapsedRealtime();
                boolean compensate = directVideo && !overheadEnabled;
                RectF box = compensate
                    ? rect(locked.optJSONArray("box"), boxMotion.offsetX(now), boxMotion.offsetY(now))
                    : rect(locked.optJSONArray("box"));
                if (box != null && compensate && boxMotion.animating(now)) postInvalidateOnAnimation();
                drawBox(canvas, box, GOLD,
                    "已锁定 · " + targetLabel(locked.optString("kind")), dp(3));
            }
            canvas.restore();
            if (firstDrawReceived != 0 && !renderAudit.isShutdown()) {
                long received = firstDrawReceived;
                firstDrawReceived = 0;
                long drawEnd = SystemClock.elapsedRealtimeNanos();
                long seq = frame.optLong("seq");
                renderAudit.execute(() -> {
                    JSONObject timing = detail("seq", seq);
                    try {
                        timing.put("draw_ms", millis(drawEnd - drawStart));
                        timing.put("receive_to_draw_ms", millis(drawEnd - received));
                    } catch (org.json.JSONException invalid) {
                        throw new IllegalStateException(invalid);
                    }
                    writeLog("frame_render", timing);
                });
            }
        }

        private RectF markerRect(GroundMarker marker) {
            float w = imageArea.width(), h = imageArea.height();
            return new RectF(imageArea.left + (float) marker.left * w, imageArea.top + (float) marker.top * h,
                imageArea.left + (float) marker.right * w, imageArea.top + (float) marker.bottom * h);
        }

        private void drawApproach(Canvas canvas) {
            float cx = imageArea.centerX(), cy = imageArea.centerY();
            float w = imageArea.width() * .76f, h = imageArea.height() * .65f;
            ink.setColor(Color.rgb(15, 33, 45));
            canvas.drawRect(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2, ink);
            ink.setColor(Color.WHITE);
            ink.setTextSize(dp(17));
            canvas.drawText("仿真预演 · 离地 8 m · 俯角 90°", cx - w / 2 + dp(16), cy - h / 2 + dp(28), ink);
            canvas.drawLine(cx - dp(15), cy, cx + dp(15), cy, ink);
            canvas.drawLine(cx, cy - dp(15), cx, cy + dp(15), ink);
            ink.setColor(GOLD);
            canvas.drawCircle(cx + (float) approach.xError() * w, cy + (float) approach.yError() * h, dp(7), ink);
        }

        private void drawBox(Canvas canvas, RectF rect, int color, String label, float width) {
            if (rect == null) return;
            ink.setColor(color);
            ink.setStyle(Paint.Style.STROKE);
            ink.setStrokeWidth(width);
            canvas.drawRoundRect(rect, dp(3), dp(3), ink);
            ink.setStyle(Paint.Style.FILL);
            ink.setTextSize(dp(12));
            float height = dp(20), y = Math.max(Math.max(0, imageArea.top), rect.top - height);
            canvas.drawRect(rect.left, y, rect.left + ink.measureText(label) + dp(12), y + height, ink);
            ink.setColor(Color.rgb(6, 16, 25));
            canvas.drawText(label, rect.left + dp(6), y + dp(14), ink);
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            if (event.getAction() == MotionEvent.ACTION_DOWN) return true;
            if (event.getAction() != MotionEvent.ACTION_UP || nativeReviewOnly || frame == null || stale()) return false;
            if (!imageArea.contains(event.getX(), event.getY())) return true;
            performClick();
            if (groundMode) {
                GroundMarker marker = freshMarker();
                if (approach == null && marker != null && markerRect(marker).contains(event.getX(), event.getY())) {
                    markerSelected = true;
                    approachButton.setEnabled(true);
                    writeLog("ground_marker_selected", null);
                    invalidate();
                }
                return true;
            }
            JSONArray objects = frame.optJSONArray("objects");
            JSONObject best = null;
            double bestDistance = Double.POSITIVE_INFINITY;
            if (objects != null) for (int i = 0; i < objects.length(); i++) {
                JSONObject item = objects.optJSONObject(i);
                if (item == null || hideConflictingHydrant(item)) continue;
                boolean uav = "uav".equals(item.optString("kind"));
                RectF box = rect(item.optJSONArray("box"));
                if (box == null) continue;
                float cx = box.centerX(), cy = box.centerY();
                boolean exact = box.contains(event.getX(), event.getY());
                if (uav) box.inset(-dp(14), -dp(14));
                if (!box.contains(event.getX(), event.getY())) continue;
                double distance = Math.hypot(cx - event.getX(), cy - event.getY()) + (exact ? 0 : dp(24));
                if (distance < bestDistance) { best = item; bestDistance = distance; }
            }
            JSONObject pending=null;
            JSONArray proposals=frame.optJSONArray("uav_proposals");
            if (proposals!=null) for (int i=0;i<proposals.length();i++) {
                JSONObject p=proposals.optJSONObject(i);
                if (p==null || (!showUavProposals && !reentryProposal(p) && !conflictsWithHydrant(p,objects))
                        || confirmedProposal(p,objects)) continue;
                RectF box=rect(p.optJSONArray("box"));
                if (box==null) continue;
                double distance=Math.hypot(box.centerX()-event.getX(),box.centerY()-event.getY());
                box.inset(-dp(14),-dp(14));
                if (box.contains(event.getX(),event.getY()) && distance<bestDistance) {
                    pending=p;best=null;bestDistance=distance;
                }
            }
            if (pending!=null) { inspectProposal(pending);return true; }
            if (best != null) {
                JSONObject payload = detail("seq", frame.optLong("seq"));
                try { payload.put("id", best.getInt("id")); }
                catch (Exception invalid) { return true; }
                send("select", payload);
            }
            return true;
        }

        private boolean reentryProposal(JSONObject proposal) {
            return "live".equals(frame.optString("mode"))
                && "uav".equals(frame.optString("selected_kind"))
                && "unconfirmed".equals(frame.optString("state"))
                && proposal.optBoolean("reentry_hint",true)
                && proposal.optDouble("score",0)>=.35;
        }

        private boolean confirmedProposal(JSONObject proposal, JSONArray objects) {
            JSONArray proposalBox=proposal.optJSONArray("box");
            if (proposalBox==null || objects==null) return false;
            for (int i=0;i<objects.length();i++) {
                JSONObject object=objects.optJSONObject(i);
                if (object!=null && "uav".equals(object.optString("kind"))
                        && proposalBox.toString().equals(String.valueOf(object.optJSONArray("box")))) return true;
            }
            return false;
        }

        private boolean hideConflictingHydrant(JSONObject object) {
            if (!"fire hydrant".equals(object.optString("kind"))) return false;
            JSONArray proposals=frame.optJSONArray("uav_proposals");
            if (proposals==null) return false;
            for (int i=0;i<proposals.length();i++) {
                JSONObject proposal=proposals.optJSONObject(i);
                if (proposal!=null && DetectionConflict.overlapOfSmaller(
                        proposal.optJSONArray("box"),object.optJSONArray("box"))>=.65) return true;
            }
            return false;
        }

        private boolean conflictsWithHydrant(JSONObject proposal,JSONArray objects) {
            if (proposal==null || objects==null) return false;
            for (int i=0;i<objects.length();i++) {
                JSONObject object=objects.optJSONObject(i);
                if (object!=null && "fire hydrant".equals(object.optString("kind"))
                        && DetectionConflict.overlapOfSmaller(proposal.optJSONArray("box"),
                            object.optJSONArray("box"))>=.65) return true;
            }
            return false;
        }

        private void inspectProposal(JSONObject proposal) {
            if (proposalDialog!=null || awaitingSelection || radio==null
                    || radio.mannequinFlightActive()
                    || radio.uavFlightActive() && !reentryProposal(proposal)) return;
            if (frame.optInt("protocol",0)<3) {
                android.widget.Toast.makeText(FieldVision.this,"请先更新妙算复核服务",0).show();return;
            }
            long seq=frame.optLong("seq",-1);
            int id=proposal.optInt("id",-1);
            JSONArray box=proposal.optJSONArray("box");
            if (seq<0 || id<0 || box==null) return;
            JSONArray available=frame.optJSONArray("uav_proposals");
            if (available==null || available.length()>128) return;
            java.util.ArrayList<JSONObject> choices=new java.util.ArrayList<>();
            choices.add(proposal);
            if (showUavProposals && !radio.uavFlightActive() && !reentryProposal(proposal)) {
                for (int j=0;j<available.length();j++) {
                    JSONObject p=available.optJSONObject(j);
                    if (p!=null && p.optInt("id",-1)!=id && !confirmedProposal(p,frame.optJSONArray("objects"))
                            && !reentryProposal(p)) choices.add(p);
                }
            }
            int[] ids=new int[choices.size()];
            for (int j=0;j<ids.length;j++) ids[j]=choices.get(j).optInt("id",-1);
            final PreviewSelection.Review review;
            try {
                review=new PreviewSelection.Review(frame.optString("board_id"),seq,SystemClock.elapsedRealtime(),ids);
            } catch (IllegalArgumentException invalid) { return; }
            boolean flightAtTap=radio.uavFlightActive();
            int generation=connection;
            String lens=radio.cameraLens();
            Double zoom=radio.zoomRatio();
            setGimbalFollow(false,"复核待确认线索");
            awaitingSelection=true;
            commands.execute(() -> {
                try {
                    FieldLink.Reply reply=radio.exchange(1,-2-seq,0);
                    if (reply.status!=200) throw new IllegalStateException("参考图已过期");
                    PreviewPacket inspected=decodeRadio(reply.payload,SystemClock.elapsedRealtimeNanos());
                    if (inspected.image==null || inspected.frame.optLong("seq",-1)!=seq
                            || !inspected.frame.optBoolean("review_only",false))
                        throw new IllegalStateException("参考图未对应，请更新妙算服务");
                    Bitmap full=inspected.image;
                    if (!review.valid(inspected.frame.optString("board_id"),SystemClock.elapsedRealtime()))
                        throw new IllegalStateException("参考帧会话不一致或过期");
                    JSONArray returned=inspected.frame.getJSONArray("uav_proposals");
                    RectF[] regions=new RectF[128];
                    for (JSONObject item : choices) {
                        int key=item.getInt("id");
                        JSONObject original=returned.getJSONObject(key);
                        JSONArray coords=original.getJSONArray("box");
                        if (original.getInt("id")!=key || coords.length()!=4 ||
                                !coords.toString().equals(item.getJSONArray("box").toString()))
                            throw new IllegalStateException("线索不一致");
                        RectF region=new RectF((float)coords.getDouble(0),(float)coords.getDouble(1),
                            (float)coords.getDouble(2),(float)coords.getDouble(3));
                        if (!(region.left>=0 && region.top>=0 && region.right<=1 && region.bottom<=1
                                && region.width()>0 && region.height()>0))
                            throw new IllegalStateException("线索越界");
                        regions[key]=region;
                    }
                    runOnUiThread(() -> {
                        if (generation!=connection || !foreground) return;
                        ImageView view=new ImageView(FieldVision.this);
                        view.setScaleType(ImageView.ScaleType.FIT_CENTER);
                        // A source-resolution image must not push the confirmation
                        // buttons off the RC's landscape display.
                        LinearLayout reviewContent=new LinearLayout(FieldVision.this);
                        reviewContent.setOrientation(LinearLayout.VERTICAL);
                        reviewContent.addView(view,new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            Math.max(dp(96),getResources().getDisplayMetrics().heightPixels/3)));
                        AlertDialog dialog=new AlertDialog.Builder(FieldVision.this).setTitle("核对冻结画面")
                            .setMessage("确认后仅开始图像跟踪。自动飞行需另行授权。")
                            .setNeutralButton(review.count()>1?"下一处":null,null)
                            .setView(reviewContent).setNegativeButton("取消",null)
                            .setPositiveButton("确认为无人机",(d,which)-> {
                                if (radio==null || frame==null || radio.mannequinFlightActive()
                                        || flightAtTap!=radio.uavFlightActive()) return;
                                Double currentZoom=radio.zoomRatio();
                                boolean sameZoom=zoom==null ? currentZoom==null : currentZoom!=null && Math.abs(zoom-currentZoom)<.1;
                                if (generation!=connection || !foreground || lens==null || !lens.equals(radio.cameraLens()) || !sameZoom
                                        || !review.valid(frame.optString("board_id"),SystemClock.elapsedRealtime())) {
                                    android.widget.Toast.makeText(FieldVision.this,"参考图已过期，请重新点选",0).show();return;
                                }
                                JSONObject payload=detail("seq",seq);
                                try { payload.put("id",review.wireId()).put("proposal",review.current())
                                    .put("review_ms",SystemClock.elapsedRealtime()-review.requested);
                                } catch (Exception invalid) { return; }
                                writeLog("manual_uav_confirmed",payload);
                                send("select",payload);
                            }).create();
                        proposalDialog=dialog;
                        dialog.setOnDismissListener(d -> proposalDialog=null);
                        dialog.show();
                        Runnable render=() -> {
                            RectF region=regions[review.current()];
                            int w=full.getWidth(), h=full.getHeight();
                            int x=Math.max(0,(int)((region.left-.05)*w));
                            int y=Math.max(0,(int)((region.top-.05)*h));
                            int endX=Math.min(w,(int)Math.ceil((region.right+.05)*w));
                            int endY=Math.min(h,(int)Math.ceil((region.bottom+.05)*h));
                            Bitmap crop=Bitmap.createBitmap(full,x,y,endX-x,endY-y)
                                .copy(Bitmap.Config.ARGB_8888,true);
                            Paint outline=new Paint();
                            outline.setStyle(Paint.Style.STROKE);
                            outline.setColor(Color.rgb(255,180,48));
                            outline.setStrokeWidth(1.5f);
                            new Canvas(crop).drawRect(region.left*w-x-2,region.top*h-y-2,
                                region.right*w-x+2,region.bottom*h-y+2,outline);
                            view.setImageBitmap(crop);
                            dialog.setTitle("线索 #"+(review.current()+1)+" · "+Math.round(region.width()*w)
                                +" × "+Math.round(region.height()*h)+" px");
                        };
                        render.run();
                        if (review.count()>1) dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                            if (frame==null || !review.valid(frame.optString("board_id"),SystemClock.elapsedRealtime())) return;
                            review.next();
                            render.run();
                            JSONObject event=detail("seq",seq);
                            try { event.put("proposal",review.current()); } catch (Exception ignored) { return; }
                            writeLog("proposal_switched",event);
                        });
                        view.postDelayed(() -> {
                            if (proposalDialog==dialog) {
                                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
                                dialog.setMessage("参考图已过期，请取消后重新点选。");
                            }
                        },Math.max(0,review.requested+6000-SystemClock.elapsedRealtime()));
                    });
                    writeLog("proposal_inspected",detail("seq",seq).put("proposal",id));
                } catch (Exception error) {
                    writeLog("proposal_inspection_error",detail("reason",error.getMessage()));
                    runOnUiThread(() -> android.widget.Toast.makeText(FieldVision.this,"参考图不可用，请重新点选",0).show());
                } finally { runOnUiThread(() -> awaitingSelection=false); }
            });
        }

        @Override public boolean performClick() { super.performClick(); return true; }
    }
}
