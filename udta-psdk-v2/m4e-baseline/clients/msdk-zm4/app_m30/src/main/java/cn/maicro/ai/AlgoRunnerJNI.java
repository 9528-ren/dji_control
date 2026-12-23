package cn.maicro.ai;

import android.graphics.Bitmap;

import org.jetbrains.annotations.NotNull;

public class AlgoRunnerJNI {
    static {
        System.loadLibrary("c++_shared");
        System.loadLibrary("omp");
        System.loadLibrary("algo_runner_jni");
    }

    public static final String VERSION = AlgoRunnerJNI.Version_get();
    public static final String GIT_HASH = AlgoRunnerJNI.GitHash_get();

   public static native int Init(
            @NotNull long[] algo_hdl,
            @NotNull String lib_path,
            @NotNull byte[] model_data);

    public  static native int Inference(
            long algo_hdl,
            @NotNull WrappedByteArray ai_result_fb,
            @NotNull Bitmap image,
            long infer_flag);

    public static native int Release(long algo_hdl);

    public  static native String AlgoVersion(long algo_hdl);

    public static native String Version_get();

    public static native String GitHash_get();

}


