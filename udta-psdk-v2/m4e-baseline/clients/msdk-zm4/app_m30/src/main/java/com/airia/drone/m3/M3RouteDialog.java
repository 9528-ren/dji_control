package com.airia.drone.m3;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.Locale;

/** Java route panel hosted in the existing Activity: no manifest or Gradle changes. */
public final class M3RouteDialog extends Dialog implements M3RouteClient.Listener {
    private final M3RouteClient client = M3RouteClient.get();
    private TextView status, summary, points, result;
    private RouteSketchView sketch;
    private Button record, clear, start, stop, unlock;
    public M3RouteDialog(Activity activity) { super(activity); }
    private int dp(int value) { return Math.round(value * getContext().getResources().getDisplayMetrics().density); }

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout root = column(); root.setPadding(dp(16), dp(12), dp(16), dp(12)); root.setBackgroundColor(Color.rgb(14, 19, 28));
        LinearLayout header = row();
        TextView title = text("航点与航线", 21); title.setTypeface(null, Typeface.BOLD);
        header.addView(title, new LinearLayout.LayoutParams(0, dp(48), 1));
        Button close = button("关闭", Color.rgb(50, 62, 78)); close.setOnClickListener(v -> dismiss());
        header.addView(close, new LinearLayout.LayoutParams(dp(88), dp(48))); root.addView(header);
        status = text("正在读取妙算状态…", 14); root.addView(status);
        root.addView(text("记录飞机当前 RTK 位置 · 按记录顺序连接 · 支持 2–100 个航点", 12));
        summary = text("航点数量待确认", 14); summary.setPadding(0, dp(8), 0, dp(8)); root.addView(summary);

        LinearLayout body = row();
        sketch = new RouteSketchView(getContext());
        body.addView(sketch, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.1f));
        ScrollView list = new ScrollView(getContext()); list.setFillViewport(true);
        points = text("读取中…", 12); points.setPadding(dp(12), dp(8), dp(4), dp(8)); points.setTypeface(Typeface.MONOSPACE);
        list.addView(points); body.addView(list, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        root.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        result = text("", 13); result.setMinHeight(dp(46)); result.setMaxLines(3); result.setPadding(0, dp(8), 0, dp(6)); root.addView(result);

        LinearLayout actions = row();
        record = button("记录航点", Color.rgb(21, 116, 97));
        clear = button("清空航点", Color.rgb(75, 85, 101));
        start = button("执行航线", Color.rgb(32, 111, 206));
        stop = button("停止航线", Color.rgb(183, 54, 54));
        for (Button b : new Button[]{record, clear, start, stop}) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(50), 1); lp.setMargins(dp(3), 0, dp(3), 0); actions.addView(b, lp);
        }
        root.addView(actions);
        record.setOnClickListener(v -> client.action("ROUTE_RECORD"));
        clear.setOnClickListener(v -> new AlertDialog.Builder(getContext()).setTitle("清空已保存航点？")
                .setMessage("将清空妙算上的整条航点列表。")
                .setNegativeButton("取消", null).setPositiveButton("清空", (d, w) -> client.action("ROUTE_CLEAR")).show());
        start.setOnClickListener(v -> {
            RouteSnapshot s = client.snapshot(); if (s == null) return;
            new AlertDialog.Builder(getContext()).setTitle("执行当前航线？")
                    .setMessage(String.format(Locale.CHINA, "从飞机当前悬停位置出发，依次经过 %d 个航点。\n速度 %.1f m/s，保持执行时高度，终点不自动降落。", s.points.size(), s.speed))
                    .setNegativeButton("取消", null).setPositiveButton("执行", (d, w) -> client.action("ROUTE_START")).show();
        });
        stop.setOnClickListener(v -> client.action("ROUTE_STOP"));
        LinearLayout footer = row();
        Button refresh = button("刷新状态", Color.rgb(50, 62, 78)); refresh.setOnClickListener(v -> client.refresh());
        footer.addView(refresh, new LinearLayout.LayoutParams(0, dp(40), 1));
        unlock = button("解除待确认", Color.rgb(91, 73, 39));
        unlock.setOnClickListener(v -> new AlertDialog.Builder(getContext()).setTitle("已核对当前状态？")
                .setMessage("确认飞机实际状态与航点列表后，解除 App 的待确认状态。此操作不会取消或重发旧命令。")
                .setNegativeButton("返回核对", null).setPositiveButton("已核对", (d, w) -> client.acknowledgeUnknown()).show());
        footer.addView(unlock, new LinearLayout.LayoutParams(0, dp(40), 1)); root.addView(footer);
        setContentView(root);
        Window window = getWindow();
        if (window != null) { window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT)); window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT); }
        setCanceledOnTouchOutside(false);
    }

    @Override protected void onStart() { super.onStart(); client.attach(this); }
    @Override protected void onStop() { client.detach(this); super.onStop(); }
    @Override public void onRouteChanged() {
        if (status == null) return;
        RouteSnapshot s = client.snapshot();
        status.setText(client.current() ? "MOP 已连接 · 状态已更新" : "MOP / 航线状态待确认");
        status.setTextColor(client.current() ? Color.rgb(70, 217, 169) : Color.rgb(255, 188, 86));
        result.setText(client.notice());
        if (s != null) {
            String state = s.routeRequested ? "航线进行中" : s.busy ? "工作线程忙" : "空闲";
            summary.setText(String.format(Locale.CHINA, "%d 个已保存航点 · %s · RTK %s", s.points.size(), state, s.rtkFixed ? "固定解" : "未就绪"));
            StringBuilder info = new StringBuilder();
            if (!client.current()) info.append("以下为上次查询结果\n\n");
            if (!s.fileOk) info.append("航点文件异常：").append(s.fileError).append('\n');
            else if (s.points.isEmpty()) info.append("尚无航点。飞机到达选定位置后，点击“记录航点”。\n");
            if (s.routeRequested) info.append(String.format(Locale.CHINA, "当前目标 P%d / %d，剩余约 %.1f m\n\n", s.target, s.total, s.remaining));
            for (int i = 0; i < s.points.size(); i++) {
                RouteSnapshot.Point point = s.points.get(i);
                info.append(String.format(Locale.US, "P%d\n纬度 %.10f\n经度 %.10f\n\n", i + 1, point.latitude, point.longitude));
            }
            if (!s.routeRequested) {
                if (s.planValid) info.append(String.format(Locale.CHINA, "含当前位置至 P1：约 %.1f m\n", s.length));
                else info.append("航线校验：").append(s.planError).append('\n');
                if (!s.startReady) info.append("执行条件：已起飞悬停、RTK 固定解、飞行模式与遥测有效。\n");
            }
            if (!s.message.isEmpty()) info.append("\n妙算反馈：\n").append(s.message);
            points.setText(info.toString()); sketch.setSnapshot(s);
        }
        enabled(record, client.canRecord()); enabled(clear, client.canEdit());
        enabled(start, client.canStart()); enabled(stop, client.canStop());
        unlock.setVisibility(client.uncertain() ? View.VISIBLE : View.GONE);
    }
    private void enabled(Button button, boolean value) { button.setEnabled(value); button.setAlpha(value ? 1f : 0.4f); }
    private LinearLayout column() { LinearLayout v = new LinearLayout(getContext()); v.setOrientation(LinearLayout.VERTICAL); return v; }
    private LinearLayout row() { LinearLayout v = new LinearLayout(getContext()); v.setOrientation(LinearLayout.HORIZONTAL); v.setGravity(Gravity.CENTER_VERTICAL); return v; }
    private TextView text(String value, int size) { TextView v = new TextView(getContext()); v.setText(value); v.setTextSize(size); v.setTextColor(Color.rgb(222, 230, 241)); v.setGravity(Gravity.CENTER_VERTICAL); return v; }
    private Button button(String label, int color) { Button v = new Button(getContext()); v.setText(label); v.setTextSize(14); v.setTextColor(Color.WHITE); v.setBackgroundColor(color); v.setPadding(dp(6), 0, dp(6), 0); return v; }
}
