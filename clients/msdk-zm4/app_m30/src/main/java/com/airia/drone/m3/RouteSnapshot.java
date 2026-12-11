package com.airia.drone.m3;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Values are confirmed by Manifold, never inferred by counting button presses. */
public final class RouteSnapshot {
    public final String session, message, command, planError, fileError;
    public final boolean busy, routeRequested, fileOk, rtkFixed, freshTelemetry, airborne, startReady, planValid;
    public final int target, total;
    public final double remaining, length, speed;
    public final List<Point> points;
    public final Point aircraft;
    private final JSONArray receipts;

    public static final class Point {
        public final double latitude, longitude;
        public Point(double latitude, double longitude) {
            if (Double.isNaN(latitude) || Double.isInfinite(latitude) || Math.abs(latitude) > 85
                    || Double.isNaN(longitude) || Double.isInfinite(longitude) || Math.abs(longitude) > 180
                    || (latitude == 0 && longitude == 0)) throw new IllegalArgumentException("航点坐标无效");
            this.latitude = latitude; this.longitude = longitude;
        }
    }

    public RouteSnapshot(JSONObject json) throws JSONException {
        if (!json.getBoolean("ok") || json.getInt("protocol") != 1) throw new JSONException("不兼容的航线协议");
        session = json.getString("session");
        message = json.getString("message"); command = json.getString("command");
        busy = json.getBoolean("busy"); routeRequested = json.getBoolean("route_requested");
        fileOk = json.getBoolean("file_ok"); fileError = json.getString("file_error");
        rtkFixed = json.getBoolean("rtk_fixed"); freshTelemetry = json.getBoolean("telemetry_fresh");
        airborne = json.getBoolean("airborne"); startReady = json.getBoolean("start_ready");
        planValid = json.getBoolean("plan_valid"); planError = json.getString("plan_error");
        target = json.getInt("target"); total = json.getInt("total");
        remaining = json.getDouble("remaining"); length = json.getDouble("plan_length");
        speed = json.getDouble("speed");
        JSONArray rows = json.getJSONArray("points");
        if (rows.length() > 100) throw new JSONException("航点数量超过100");
        List<Point> parsed = new ArrayList<>();
        for (int i = 0; i < rows.length(); i++) {
            JSONArray p = rows.getJSONArray(i);
            if (p.length() != 2) throw new JSONException("航点格式无效");
            parsed.add(new Point(p.getDouble(0), p.getDouble(1)));
        }
        points = Collections.unmodifiableList(parsed);
        JSONArray position = json.optJSONArray("position");
        aircraft = position == null ? null : new Point(position.getDouble(0), position.getDouble(1));
        receipts = json.getJSONArray("receipts");
    }

    public JSONObject receipt(String id) {
        for (int i = 0; i < receipts.length(); i++) {
            JSONObject receipt = receipts.optJSONObject(i);
            if (receipt != null && id.equals(receipt.optString("id"))) return receipt;
        }
        return null;
    }

    public static boolean terminal(String phase) {
        return "DONE".equals(phase) || "FAILED".equals(phase) || "CANCELLED".equals(phase);
    }
}
