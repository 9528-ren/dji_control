package cn.maicro.ai;

import org.jetbrains.annotations.NotNull;

public class SnpeEnv {

    public static boolean init(@NotNull String path){
        System.loadLibrary("snpe_env_jni");
        return setAdspLibPath(path);
    }

    static native boolean setAdspLibPath(@NotNull String path);

}