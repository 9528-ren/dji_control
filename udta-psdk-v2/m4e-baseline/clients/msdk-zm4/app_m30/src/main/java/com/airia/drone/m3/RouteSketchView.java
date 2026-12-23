package com.airia.drone.m3;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;
import java.util.ArrayList;
import java.util.List;

/** Coordinate sketch only; never sends coordinates or computes flight commands. */
public final class RouteSketchView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private RouteSnapshot snapshot;
    public RouteSketchView(Context context) { super(context); setBackgroundColor(Color.rgb(20, 28, 40)); }
    public void setSnapshot(RouteSnapshot value) { snapshot = value; invalidate(); }
    private float dp(float value) { return value * getResources().getDisplayMetrics().density; }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        paint.setStyle(Paint.Style.FILL); paint.setTextSize(dp(12)); paint.setColor(Color.rgb(166, 180, 200));
        canvas.drawText("北 ↑   航点顺序示意 · 无地图底图", dp(14), dp(24), paint);
        if (snapshot == null || snapshot.points.isEmpty()) {
            canvas.drawText("尚无已确认航点", dp(20), getHeight() / 2f, paint); return;
        }
        RouteSnapshot.Point origin = snapshot.points.get(0);
        List<double[]> coordinates = new ArrayList<>();
        double minN = 0, maxN = 0, minE = 0, maxE = 0;
        for (RouteSnapshot.Point point : snapshot.points) {
            double[] p = project(origin, point); coordinates.add(p);
            minN = Math.min(minN, p[0]); maxN = Math.max(maxN, p[0]);
            minE = Math.min(minE, p[1]); maxE = Math.max(maxE, p[1]);
        }
        double[] plane = snapshot.aircraft == null ? null : project(origin, snapshot.aircraft);
        // Do not let a stale/far-away aircraft collapse all recorded waypoints into one pixel.
        boolean showPlane = plane != null && Math.hypot(plane[0], plane[1]) < 2500;
        if (showPlane) {
            minN = Math.min(minN, plane[0]); maxN = Math.max(maxN, plane[0]);
            minE = Math.min(minE, plane[1]); maxE = Math.max(maxE, plane[1]);
        }
        double scale = Math.min(Math.max(1, getWidth() - dp(90)) / Math.max(2, maxE - minE),
                Math.max(1, getHeight() - dp(100)) / Math.max(2, maxN - minN));
        double centerE = (minE + maxE) / 2, centerN = (minN + maxN) / 2;
        float cx = getWidth() / 2f, cy = getHeight() / 2f + dp(8);
        Path line = new Path();
        for (int i = 0; i < coordinates.size(); i++) {
            double[] p = coordinates.get(i);
            float x = cx + (float) ((p[1] - centerE) * scale), y = cy - (float) ((p[0] - centerN) * scale);
            if (i == 0) line.moveTo(x, y); else line.lineTo(x, y);
        }
        paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(dp(2)); paint.setColor(Color.rgb(80, 168, 255));
        canvas.drawPath(line, paint); paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < coordinates.size(); i++) {
            double[] p = coordinates.get(i);
            float x = cx + (float) ((p[1] - centerE) * scale), y = cy - (float) ((p[0] - centerN) * scale);
            paint.setColor(i == 0 ? Color.rgb(45, 207, 160) : i == coordinates.size() - 1 ? Color.rgb(255, 178, 70) : Color.rgb(110, 184, 255));
            canvas.drawCircle(x, y, dp(5), paint);
            if (coordinates.size() <= 12 || i == 0 || i == coordinates.size() - 1 || i + 1 == snapshot.target) {
                paint.setTextSize(dp(12)); canvas.drawText("P" + (i + 1), x + dp(8), y - dp(8), paint);
            }
        }
        if (showPlane) {
            float x = cx + (float) ((plane[1] - centerE) * scale), y = cy - (float) ((plane[0] - centerN) * scale);
            paint.setColor(snapshot.rtkFixed ? Color.WHITE : Color.GRAY);
            canvas.drawCircle(x, y, dp(3), paint);
            canvas.drawText("飞机", x + dp(8), y + dp(17), paint);
        }
    }

    public static double[] project(RouteSnapshot.Point origin, RouteSnapshot.Point point) {
        double[] a = ecef(origin), b = ecef(point);
        double x = b[0] - a[0], y = b[1] - a[1], z = b[2] - a[2];
        double lat = Math.toRadians(origin.latitude), lon = Math.toRadians(origin.longitude);
        return new double[]{-Math.sin(lat) * Math.cos(lon) * x - Math.sin(lat) * Math.sin(lon) * y + Math.cos(lat) * z,
                -Math.sin(lon) * x + Math.cos(lon) * y};
    }
    private static double[] ecef(RouteSnapshot.Point p) {
        double lat = Math.toRadians(p.latitude), lon = Math.toRadians(p.longitude), e2 = 6.6943799901413165e-3;
        double radius = 6378137.0 / Math.sqrt(1 - e2 * Math.sin(lat) * Math.sin(lat));
        return new double[]{radius * Math.cos(lat) * Math.cos(lon), radius * Math.cos(lat) * Math.sin(lon),
                radius * (1 - e2) * Math.sin(lat)};
    }
}
