package com.fczw.aipatrol.autopilot.peiwang.stage;

import com.fczw.aipatrol.util.AiriaThreadPoolManager;

import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import com.tencent.mars.xlog.Log;

public class SpeedCommandController {
    private static final String TAG = "SpeedCommandController";
    private final double targetFrequencyHz;
    private final AtomicReference<SpeedCommand> latestCommand;

    private ScheduledExecutorService scheduler;
    private ScheduledFuture<?> frequencyControlTask;
    
    public SpeedCommandController() {
        this(12.5);
    }
    
    /**
     * 构造函数
     * @param targetFrequencyHz 目标频率（Hz）
     */
    public SpeedCommandController(double targetFrequencyHz) {
        this.targetFrequencyHz = targetFrequencyHz;
        this.latestCommand = new AtomicReference<>(null);
    }

    public void start() {
        // 创建调度器和工作者线程池
        this.scheduler = AiriaThreadPoolManager.getScheduledExecutorService(
            1, "SpeedCommandSmoother-Scheduler"
        );

        // 计算采样间隔（毫秒）
        long sampleIntervalMs = (long)(1000.0 / targetFrequencyHz);
        
        // 启动定时采样任务
        frequencyControlTask = scheduler.scheduleAtFixedRate(
            this::executeCommand,
            0, // 初始延迟
            sampleIntervalMs,
            TimeUnit.MILLISECONDS
        );
    }

    public void stop() {
        // 取消定时任务
        if (frequencyControlTask != null) {
            frequencyControlTask.cancel(true);
            frequencyControlTask = null;
        }

        // 关闭线程池
        try {
            if (scheduler != null) {
                AiriaThreadPoolManager.shutdownThreadPoolNow(scheduler);
                scheduler = null;
            }
        } catch (Exception e) {}

        latestCommand.set(null);
    }

    private ExecuteCommandCallback executeCommandCallback;

    public void setExecuteCommandCallback(ExecuteCommandCallback callback) {
        executeCommandCallback = callback;
    }
    
    private long lstSubmitTime = -1L;

    public void submit(
        double speedRight,
        double speedForward,
        double speedYawCounterClockWise,
        double speedUpward
    ) {
        long crtTime = System.currentTimeMillis();
        Log.i(TAG, "submit: %s", crtTime - lstSubmitTime);
        lstSubmitTime = crtTime;
        SpeedCommand command = new SpeedCommand(
            speedRight,
            speedForward,
            speedYawCounterClockWise,
            speedUpward
        );
        
        latestCommand.set(command);
    }

    private void executeCommand() {
        try {
            // 获取队列中的所有命令，只保留最新的
            SpeedCommand speedCommand = latestCommand.get();
            if (speedCommand != null) {
                double speedRight = speedCommand.getSpeedRight();
                double speedForward = speedCommand.getSpeedForward();
                double speedYawCounterClockWise = speedCommand.getSpeedYawCounterClockWise();
                double speedUpward = speedCommand.getSpeedUpward();
                executeCommandCallback.onExecute(speedRight, speedForward, speedYawCounterClockWise, speedUpward);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    // 速度命令数据类
    public static class SpeedCommand {
        private final double speedRight;
        private final double speedForward;
        private final double speedYawCounterClockWise;
        private final double speedUpward;
        private final long timestamp;
        
        public SpeedCommand(
            double speedRight,
            double speedForward,
            double speedYawCounterClockWise,
            double speedUpward
        ) {
            this(speedRight, speedForward, speedYawCounterClockWise, speedUpward, System.currentTimeMillis());
        }
        
        public SpeedCommand(
            double speedRight,
            double speedForward,
            double speedYawCounterClockWise,
            double speedUpward,
            long timestamp
        ) {
            this.speedRight = speedRight;
            this.speedForward = speedForward;
            this.speedYawCounterClockWise = speedYawCounterClockWise;
            this.speedUpward = speedUpward;
            this.timestamp = timestamp;
        }
        
        public double getSpeedRight() {
            return speedRight;
        }
        
        public double getSpeedForward() {
            return speedForward;
        }
        
        public double getSpeedYawCounterClockWise() {
            return speedYawCounterClockWise;
        }
        
        public double getSpeedUpward() {
            return speedUpward;
        }
        
        public long getTimestamp() {
            return timestamp;
        }
    }

    public interface ExecuteCommandCallback {
        void onExecute(double speedRight, double speedForward, double speedYawCounterClockWise, double speedUpward);
    }
}