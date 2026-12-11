package com.fczw.aipatrol.util;

import android.os.Environment;
import android.os.Process;

import com.airia.drone.BuildConfig;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintStream;

public class CrashHandler implements Thread.UncaughtExceptionHandler {
    private static CrashHandler crashHandler;
    private static final String CRASH_FILE_PATH = Environment.getExternalStorageDirectory().getAbsolutePath()
            + "/airia/uav/crash_log.txt";

    @Override
    public void uncaughtException(Thread thread, Throwable ex) {
        // TODO Auto-generated method stub
        if (crashHandler != null) {
            try {
                //将crash log写入文件
                File file = new File(CRASH_FILE_PATH);
                if (!file.exists()) {
                    File parentFile = file.getParentFile();
                    if (!parentFile.exists()) {
                        parentFile.mkdirs();
                    }
                    file.createNewFile();
                }
                FileOutputStream fileOutputStream = new FileOutputStream(CRASH_FILE_PATH, true);
                PrintStream printStream = new PrintStream(fileOutputStream);

                //加时间
                Throwable timeThrowable = new Throwable(TimeUtil.timeFormat(System.currentTimeMillis(), TimeUtil.TIME_FORMAT2));
                timeThrowable.printStackTrace(printStream);

                Throwable versionThrowable = new Throwable(BuildConfig.VERSION_NAME);
                versionThrowable.printStackTrace(printStream);

                ex.printStackTrace(printStream);
                printStream.flush();
                printStream.close();
                fileOutputStream.close();
            } catch (FileNotFoundException e) {
                e.printStackTrace();
            } catch (IOException e) {
                e.printStackTrace();
            } finally {
                Process.killProcess(Process.myPid());
            }
        }
    }

    //设置默认处理器
    public void init() {
        Thread.setDefaultUncaughtExceptionHandler(this);
    }

    private CrashHandler() {
    }

    //单例
    public static CrashHandler instance() {
        if (crashHandler == null) {
            synchronized (CrashHandler.class) {
                crashHandler = new CrashHandler();
            }
        }
        return crashHandler;
    }
}
