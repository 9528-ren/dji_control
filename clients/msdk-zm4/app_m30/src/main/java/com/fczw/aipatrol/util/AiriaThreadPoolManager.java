package com.fczw.aipatrol.util;

import com.tencent.mars.xlog.Log;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * @author borten
 */
public class AiriaThreadPoolManager {

    private static int poolCount = 1;
    private static final Object lock = new Object();

    public static ExecutorService getExecutorService(int threadCount, String namingPattern) {
        if (threadCount == 1) {
            return Executors.newSingleThreadExecutor(
                    new BasicThreadFactory.Builder().namingPattern(namingPattern).daemon(true).build());
        } else {
            return Executors.newFixedThreadPool(threadCount,
                    new BasicThreadFactory.Builder().namingPattern(namingPattern).daemon(true).build());
        }
    }

    private static ExecutorService getExecutorService() {
        synchronized (lock) {
            if (executorService == null || executorService.isShutdown()) {
                executorService = new ThreadPoolExecutor(0, 50,
                        6L, TimeUnit.SECONDS,
                        new SynchronousQueue<Runnable>(),
                        new BasicThreadFactory.Builder().namingPattern("default-cached-pool-%d").daemon(true).build());
            }
            return executorService;
        }
    }


    private static ExecutorService executorService = null;

    public static ScheduledExecutorService getScheduledExecutorService(int coreSize, String namingPattern) {
        poolCount++;
        return new ScheduledThreadPoolExecutor(coreSize,
                new BasicThreadFactory.Builder().namingPattern(namingPattern).daemon(true).build());
    }

    public static Future submit(Runnable command) {
        try {
            return getExecutorService().submit(command);
        } catch (Exception e) {
            e.printStackTrace();
            Log.printErrStackTrace("SUBMIT",e,"提交任务失败");
            return null;
        }
    }

    public static void execute(Runnable command) {
        try {
            getExecutorService().execute(command);
        } catch (Exception e) {
            e.printStackTrace();
            Log.printErrStackTrace("EXECUTE",e,"执行任务失败");
        }
    }

    public static void shutdown() {
        if (executorService != null) {
            executorService.shutdownNow();
        }
    }

    public static void shutdownThreadPoolNow(ExecutorService executorService) {
        if (executorService != null) {
            executorService.shutdownNow();
        }
    }

    public static boolean sleep(long sleepTime) {
        try {
            Thread.sleep(sleepTime);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
        return true;
    }
}
