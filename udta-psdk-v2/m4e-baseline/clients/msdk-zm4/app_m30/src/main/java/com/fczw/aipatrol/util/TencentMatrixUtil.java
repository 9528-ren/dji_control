//package com.fczw.aipatrol.util;
//
//import android.app.Application;
//import android.content.Context;
//
//import com.tencent.mars.xlog.Log;
//import com.tencent.matrix.Matrix;
//import com.tencent.matrix.iocanary.IOCanaryPlugin;
//import com.tencent.matrix.iocanary.config.IOConfig;
//import com.tencent.matrix.memory.canary.MemoryCanaryPlugin;
//import com.tencent.matrix.plugin.Plugin;
//import com.tencent.matrix.plugin.PluginListener;
//import com.tencent.matrix.report.Issue;
//import com.tencent.matrix.trace.TracePlugin;
//import com.tencent.matrix.trace.config.TraceConfig;
//import com.tencent.matrix.util.MatrixLog;
//import com.tencent.mrs.plugin.IDynamicConfig;
//import com.tencent.sqlitelint.SQLiteLint;
//import com.tencent.sqlitelint.SQLiteLintPlugin;
//import com.tencent.sqlitelint.config.SQLiteLintConfig;
//
//import java.io.File;
//import java.util.concurrent.TimeUnit;
//
//public class TencentMatrixUtil {
//
//    public static final String TAG = "fczw_common_MatrixUtil";
//
//
//    //参考文档1：  https://juejin.cn/post/7037741661731946510
//
//    public static void init(Application application) {
//        Matrix.Builder builder = new Matrix.Builder(application); // build matrix
//        builder.pluginListener(new PluginListener() {
//
//            @Override
//            public void onInit(Plugin plugin) {
//                Log.i(TAG, "%s plugin is inited", plugin.getTag());
//            }
//
//            @Override
//            public void onStart(Plugin plugin) {
//                Log.i(TAG, "%s plugin is started", plugin.getTag());
//            }
//
//            @Override
//            public void onStop(Plugin plugin) {
//                Log.i(TAG, "%s plugin is stopped", plugin.getTag());
//            }
//
//            @Override
//            public void onDestroy(Plugin plugin) {
//                Log.i(TAG, "%s plugin is destroyed", plugin.getTag());
//            }
//
//            @Override
//            public void onReportIssue(Issue issue) {
//                Log.i(TAG, "report issue content: %s", issue == null ? "" : issue);
//            }
//        });
//        DynamicConfigImplDemo dynamicConfig = new DynamicConfigImplDemo();
//
//        MemoryCanaryPlugin memoryCanaryPlugin = new MemoryCanaryPlugin();
//        builder.plugin(memoryCanaryPlugin);
////         Configure trace canary.
//        TracePlugin tracePlugin = configureTracePlugin(application, dynamicConfig);
//        builder.plugin(tracePlugin);
//
//        // Configure resource canary.
////        ResourcePlugin resourcePlugin = configureResourcePlugin(dynamicConfig);
////        builder.plugin(resourcePlugin);
//
//        // Configure io canary.
//        IOCanaryPlugin ioCanaryPlugin = configureIOCanaryPlugin(dynamicConfig);
//        builder.plugin(ioCanaryPlugin);
//
//        // Configure SQLite lint plugin.
////        SQLiteLintPlugin sqLiteLintPlugin = configureSQLiteLintPlugin();
////        builder.plugin(sqLiteLintPlugin);
//
////        // Configure battery canary.
////        BatteryMonitorPlugin batteryMonitorPlugin = configureBatteryCanary(this);
////        builder.plugin(batteryMonitorPlugin);
//
//        Matrix.init(builder.build());
//
//        Matrix.with().startAllPlugins();
//
//        MatrixLog.i(TAG, "Matrix configurations done.");
//    }
//
//
//    private static TracePlugin configureTracePlugin(Context context, DynamicConfigImplDemo dynamicConfig) {
//
//        boolean fpsEnable = dynamicConfig.isFPSEnable();
//        boolean traceEnable = dynamicConfig.isTraceEnable();
//        boolean signalAnrTraceEnable = dynamicConfig.isSignalAnrTraceEnable();
//
//        File traceFileDir = new File(context.getApplicationContext().getFilesDir(), "matrix_trace");
//        if (!traceFileDir.exists()) {
//            if (traceFileDir.mkdirs()) {
//                MatrixLog.e(TAG, "failed to create traceFileDir");
//            }
//        }
//
//        File anrTraceFile = new File(traceFileDir, "anr_trace");    // path : /data/user/0/sample.tencent.matrix/files/matrix_trace/anr_trace
//        File printTraceFile = new File(traceFileDir, "print_trace");    // path : /data/user/0/sample.tencent.matrix/files/matrix_trace/print_trace
//
//        TraceConfig traceConfig = new TraceConfig.Builder()
//                .dynamicConfig(dynamicConfig)
//                .enableFPS(fpsEnable)
//                .enableEvilMethodTrace(traceEnable)
//                .enableAnrTrace(traceEnable)
//                .enableStartup(traceEnable)
//                .enableIdleHandlerTrace(traceEnable)                    // Introduced in Matrix 2.0
//                .enableSignalAnrTrace(signalAnrTraceEnable)             // Introduced in Matrix 2.0
//                .anrTracePath(anrTraceFile.getAbsolutePath())
//                .printTracePath(printTraceFile.getAbsolutePath())
//                .splashActivities("sample.tencent.matrix.SplashActivity;")
//                .isDebug(true)
//                .isDevEnv(false)
//                .build();
//
//        //Another way to use SignalAnrTracer separately
//        //useSignalAnrTraceAlone(anrTraceFile.getAbsolutePath(), printTraceFile.getAbsolutePath());
//
//        return new TracePlugin(traceConfig);
//    }
//
////    private ResourcePlugin configureResourcePlugin(Application application, DynamicConfigImplDemo dynamicConfig) {
////        Intent intent = new Intent();
////        ResourceConfig.DumpMode mode = ResourceConfig.DumpMode.MANUAL_DUMP;
////        MatrixLog.i(TAG, "Dump Activity Leak Mode=%s", mode);
////        intent.setClassName(application.getPackageName(), "com.tencent.mm.ui.matrix.ManualDumpActivity");
////        ResourceConfig resourceConfig = new ResourceConfig.Builder()
////                .dynamicConfig(dynamicConfig)
////                .setAutoDumpHprofMode(mode)
////                .setManualDumpTargetActivity(ManualDumpActivity.class.getName())
////                .setManufacture(Build.MANUFACTURER)
////                .build();
////        ResourcePlugin.activityLeakFixer(application);
////
////        return new ResourcePlugin(resourceConfig);
////    }
//
//    private static IOCanaryPlugin configureIOCanaryPlugin(DynamicConfigImplDemo dynamicConfig) {
//        return new IOCanaryPlugin(new IOConfig.Builder()
//                .dynamicConfig(dynamicConfig)
//                .build());
//    }
//
//    private static SQLiteLintPlugin configureSQLiteLintPlugin() {
//        SQLiteLintConfig sqlLiteConfig;
//
//        /*
//         * HOOK模式下，SQLiteLint会自己去获取所有已执行的sql语句及其耗时(by hooking sqlite3_profile)
//         * @see 而另一个模式：SQLiteLint.SqlExecutionCallbackMode.CUSTOM_NOTIFY , 则需要调用 {@link SQLiteLint#notifySqlExecution(String, String, int)}来通知
//         * SQLiteLint 需要分析的、已执行的sql语句及其耗时
//         * @see TestSQLiteLintActivity#doTest()
//         */
//        // sqlLiteConfig = new SQLiteLintConfig(SQLiteLint.SqlExecutionCallbackMode.HOOK);
//
//        sqlLiteConfig = new SQLiteLintConfig(SQLiteLint.SqlExecutionCallbackMode.CUSTOM_NOTIFY);
//        return new SQLiteLintPlugin(sqlLiteConfig);
//    }
//
//    public enum MatrixEnum {
//
//        /*****matrix begin********/
//        // trace
//        clicfg_matrix_trace_fps_enable,
//        clicfg_matrix_trace_care_scene_set,
//        clicfg_matrix_trace_fps_time_slice,
//        clicfg_matrix_trace_load_activity_threshold,
//        clicfg_matrix_trace_evil_method_threshold,
//
//        clicfg_matrix_trace_fps_report_threshold,
//        clicfg_matrix_trace_max_evil_method_stack_num,
//        clicfg_matrix_trace_max_evil_method_try_trim_num,
//        clicfg_matrix_trace_min_evil_method_druration,
//        clicfg_matrix_trace_time_upload_duration,
//
//        clicfg_matrix_fps_dropped_normal,
//        clicfg_matrix_fps_dropped_middle,
//        clicfg_matrix_fps_dropped_high,
//        clicfg_matrix_fps_dropped_frozen,
//        clicfg_matrix_trace_evil_method_enable,
//        clicfg_matrix_trace_startup_enable,
//
//        clicfg_matrix_trace_app_start_up_threshold,
//        clicfg_matrix_trace_fps_frame_fresh_threshold,
//        clicfg_matrix_trace_min_evil_method_run_cnt,
//        clicfg_matrix_trace_min_evil_method_dur_time,
//
//        clicfg_matrix_trace_splash_activity_name,
//
//        //io
//        clicfg_matrix_io_file_io_main_thread_enable,
//        clicfg_matrix_io_main_thread_enable_threshold,
//        clicfg_matrix_io_small_buffer_enable,
//        clicfg_matrix_io_small_buffer_threshold,
//        clicfg_matrix_io_small_buffer_operator_times,
//        clicfg_matrix_io_repeated_read_enable,
//        clicfg_matrix_io_repeated_read_threshold,
//        clicfg_matrix_io_closeable_leak_enable,
//
//        //resource
//        clicfg_matrix_resource_detect_interval_millis,
//        clicfg_matrix_resource_max_detect_times,
//        clicfg_matrix_resource_dump_hprof_enable,
//
//
//        /******matrix end*******/
//    }
//
//    public static final class DynamicConfigImplDemo implements IDynamicConfig {
//        private static final String TAG = "Matrix.DynamicConfigImplDemo";
//
//        public DynamicConfigImplDemo() {
//
//        }
//
//        public boolean isFPSEnable() {
//            return true;
//        }
//
//        public boolean isTraceEnable() {
//            return true;
//        }
//
//        public boolean isSignalAnrTraceEnable() {
//            return true;
//        }
//
//        public boolean isMatrixEnable() {
//            return true;
//        }
//
//        @Override
//        public String get(String key, String defStr) {
//            //TODO here return default value which is inside sdk, you can change it as you wish. matrix-sdk-key in class MatrixEnum.
//
//            // for Activity leak detect
//            if ((ExptEnum.clicfg_matrix_resource_detect_interval_millis.name().equals(key) || ExptEnum.clicfg_matrix_resource_detect_interval_millis_bg.name().equals(key))) {
//                android.util.Log.d("DynamicConfig", "Matrix.ActivityRefWatcher: clicfg_matrix_resource_detect_interval_millis 10s");
//                return String.valueOf(TimeUnit.SECONDS.toMillis(5));
//            }
//
//            if (ExptEnum.clicfg_matrix_resource_max_detect_times.name().equals(key)) {
//                android.util.Log.d("DynamicConfig", "Matrix.ActivityRefWatcher: clicfg_matrix_resource_max_detect_times 5");
//                return String.valueOf(3);
//            }
//
//            return defStr;
//        }
//
//
//        @Override
//        public int get(String key, int defInt) {
//            //TODO here return default value which is inside sdk, you can change it as you wish. matrix-sdk-key in class MatrixEnum.
//
//            if (MatrixEnum.clicfg_matrix_resource_max_detect_times.name().equals(key)) {
//                MatrixLog.i(TAG, "key:" + key + ", before change:" + defInt + ", after change, value:" + 2);
//                return 2;//new value
//            }
//
//            if (MatrixEnum.clicfg_matrix_trace_fps_report_threshold.name().equals(key)) {
//                return 10000;
//            }
//
//            if (MatrixEnum.clicfg_matrix_trace_fps_time_slice.name().equals(key)) {
//                return 12000;
//            }
//
//            return defInt;
//
//        }
//
//        @Override
//        public long get(String key, long defLong) {
//            //TODO here return default value which is inside sdk, you can change it as you wish. matrix-sdk-key in class MatrixEnum.
//            if (MatrixEnum.clicfg_matrix_trace_fps_report_threshold.name().equals(key)) {
//                return 10000L;
//            }
//
//            if (MatrixEnum.clicfg_matrix_resource_detect_interval_millis.name().equals(key)) {
//                MatrixLog.i(TAG, key + ", before change:" + defLong + ", after change, value:" + 2000);
//                return 2000;
//            }
//
//            return defLong;
//        }
//
//
//        @Override
//        public boolean get(String key, boolean defBool) {
//            //TODO here return default value which is inside sdk, you can change it as you wish. matrix-sdk-key in class MatrixEnum.
//
//            return defBool;
//        }
//
//        @Override
//        public float get(String key, float defFloat) {
//            //TODO here return default value which is inside sdk, you can change it as you wish. matrix-sdk-key in class MatrixEnum.
//
//            return defFloat;
//        }
//
//    }
//}
