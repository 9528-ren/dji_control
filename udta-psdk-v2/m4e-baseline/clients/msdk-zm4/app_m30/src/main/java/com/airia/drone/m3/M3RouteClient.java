package com.airia.drone.m3;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import org.json.JSONObject;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/** Main-thread route session; reconnect performs read-only handshake/status queries. */
public final class M3RouteClient {
    public interface Listener { void onRouteChanged(); }
    private static final M3RouteClient INSTANCE = new M3RouteClient();
    public static M3RouteClient get() { return INSTANCE; }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private final Map<String, String> pending = new LinkedHashMap<>();
    private final Runnable tick = this::poll;
    private boolean connected, protocolReady, inFlight, uncertain, unsupported;
    private String queuedOperation;
    private long queuedAt;
    private long stateAt;
    private RouteSnapshot snapshot;
    private String notice = "正在连接妙算 MOP…";

    private M3RouteClient() {
        M3WidgetController.INSTANCE.registerStatusListener((state, detail) -> {
            boolean now = state == M3WidgetController.ConnState.CONNECTED;
            if (now != connected) {
                connected = now; protocolReady = false; unsupported = false; stateAt = 0;
                if (!now) {
                    queuedOperation = null;
                    uncertain |= !pending.isEmpty();
                    notice = "MOP 未就绪；当前结果待确认";
                }
                schedule(0);
            }
            changed();
        }, true, true);
    }

    public void attach(Listener listener) {
        listeners.addIfAbsent(listener);
        if (!M3WidgetController.INSTANCE.isPayloadConnected()) M3WidgetController.INSTANCE.connect();
        schedule(0); listener.onRouteChanged();
    }
    public void detach(Listener listener) {
        listeners.remove(listener);
        if (listeners.isEmpty() && pending.isEmpty()) handler.removeCallbacks(tick);
    }
    public RouteSnapshot snapshot() { return snapshot; }
    public String notice() { return notice; }
    public boolean linked() { return connected && protocolReady; }
    public boolean current() { return linked() && snapshot != null && SystemClock.elapsedRealtime() - stateAt < 4500; }
    public boolean canEdit() { return current() && !snapshot.busy && pending.isEmpty() && queuedOperation == null; }
    public boolean canRecord() { return canEdit() && snapshot.rtkFixed && snapshot.fileOk && snapshot.points.size() < 100; }
    public boolean canStart() { return canEdit() && snapshot.planValid && snapshot.startReady; }
    public boolean canStop() { return linked() && !"ROUTE_STOP".equals(queuedOperation) && !pending.containsValue("ROUTE_STOP"); }
    public boolean uncertain() { return uncertain && !pending.isEmpty(); }

    public void refresh() { unsupported = false; schedule(0); }
    private void changed() { for (Listener listener : listeners) listener.onRouteChanged(); }
    private void schedule(long delay) {
        handler.removeCallbacks(tick);
        if (!listeners.isEmpty() || !pending.isEmpty()) handler.postDelayed(tick, delay);
    }

    private void poll() {
        if (inFlight || !connected || unsupported) { changed(); schedule(1000); return; }
        if (queuedOperation != null) {
            String next = queuedOperation; queuedOperation = null;
            if (!"ROUTE_STOP".equals(next) && SystemClock.elapsedRealtime() - queuedAt > 1500) {
                notice = "通信等待过久，此次操作未发送"; changed(); schedule(0); return;
            }
            action(next); return;
        }
        String operation = protocolReady ? "ROUTE_STATUS" : "ROUTE_HELLO";
        inFlight = true;
        M3WidgetController.sendRouteRequest(RouteWire.newId(), operation, (received, body) -> {
            inFlight = false;
            try {
                if (!received) throw new IllegalStateException(body);
                JSONObject json = new JSONObject(body);
                if (!json.optBoolean("ok")) {
                    if ("unsupported_protocol".equals(json.optString("error"))) {
                        unsupported = true;
                        notice = "妙算端仍是旧版 MOP 接口，请先部署配套航线反馈补丁";
                    } else notice = errorMessage(json.optString("error"));
                    protocolReady = false; stateAt = 0;
                } else if ("ROUTE_HELLO".equals(operation)) {
                    protocolReady = json.getInt("protocol") == 1
                            && "aircraft_rtk".equals(json.getString("record_mode"))
                            && "ordered_polyline".equals(json.getString("route_mode"));
                    notice = protocolReady ? "已识别航线接口，读取航点…" : "航线接口版本不匹配";
                } else {
                    RouteSnapshot next = new RouteSnapshot(json);
                    if (snapshot != null && !snapshot.session.equals(next.session) && !pending.isEmpty()) {
                        uncertain = true; notice = "妙算程序已重启，旧请求结果未知，请核对后解除待确认";
                    }
                    snapshot = next; stateAt = SystemClock.elapsedRealtime();
                    for (Iterator<Map.Entry<String, String>> it = pending.entrySet().iterator(); it.hasNext();) {
                        Map.Entry<String, String> item = it.next();
                        JSONObject receipt = next.receipt(item.getKey());
                        if (receipt != null && item.getValue().equals(receipt.optString("command"))) {
                            String phase = receipt.optString("phase");
                            if (RouteSnapshot.terminal(phase)) {
                                notice = ("DONE".equals(phase) ? "已处理：" : "未完成：") + receipt.optString("message");
                                it.remove();
                            }
                        } else if (uncertain) {
                            notice = "未找到该请求的完成回执；先核对航点与飞机状态，再解除待确认";
                        }
                    }
                    if (pending.isEmpty()) uncertain = false;
                }
            } catch (Exception e) {
                stateAt = 0;
                notice = received ? "收到的航线状态不完整，请刷新并核对两端版本"
                        : "状态未确认：" + (body.startsWith("NOT_SENT:") ? body.substring(9) : body);
            }
            changed();
            schedule(queuedOperation != null || "ROUTE_HELLO".equals(operation) ? 0 : 1000);
        });
    }

    public void action(String operation) {
        boolean allowed = "ROUTE_STOP".equals(operation) ? canStop()
                : "ROUTE_RECORD".equals(operation) ? canRecord()
                : "ROUTE_START".equals(operation) ? canStart()
                : "ROUTE_CLEAR".equals(operation) && canEdit();
        if (!allowed) { notice = "当前状态不接受此操作，请先刷新并核对状态"; changed(); schedule(1000); return; }
        if (inFlight) {
            queuedOperation = operation; queuedAt = SystemClock.elapsedRealtime();
            notice = "请求等待当前通信结束后发送"; changed(); return;
        }
        sendAction(operation);
    }

    private void sendAction(String operation) {
        if (!linked()) { notice = "MOP 未就绪，命令未发送"; changed(); return; }
        String id = RouteWire.newId();
        pending.put(id, operation); inFlight = true;
        notice = "正在发送请求…"; changed();
        M3WidgetController.sendRouteRequest(id, operation, (received, body) -> {
            inFlight = false;
            try {
                if (!received) {
                    // The transport distinguishes definite local rejection from uncertain delivery.
                    if (body.startsWith("NOT_SENT:")) {
                        pending.remove(id); notice = body.substring(9);
                    } else { uncertain = true; notice = body; }
                } else {
                    JSONObject json = new JSONObject(body);
                    if (!json.getBoolean("ok")) {
                        pending.remove(id); notice = errorMessage(json.optString("error"));
                    } else if ("ACCEPTED".equals(json.optString("phase"))) {
                        notice = "请求已投递，正在查询实际执行结果…";
                    } else { uncertain = true; notice = "收到未知回执，等待状态查询"; }
                }
            } catch (Exception e) { uncertain = true; notice = "回执无法解析，等待状态查询"; }
            changed(); schedule(0);
        });
    }

    /** Explicit UI acknowledgement only. Does not cancel or re-send a command. */
    public void acknowledgeUnknown() {
        if (!current() || snapshot.busy || inFlight || !uncertain()) return;
        pending.clear(); uncertain = false;
        notice = "已解除 App 待确认状态；未发送、重发或取消任何飞行命令";
        changed(); schedule(0);
    }

    private static String errorMessage(String code) {
        if ("unsupported_protocol".equals(code)) return "妙算端需要配套航线反馈补丁";
        if ("busy_or_no_route_or_id_conflict".equals(code)) return "当前任务状态不接受此请求，请刷新并核对是否有正在执行的航线";
        if ("unknown_operation".equals(code)) return "妙算未识别此航线操作，请核对两端版本";
        return "妙算拒绝了此次请求，请刷新状态并核对两端版本";
    }
}
