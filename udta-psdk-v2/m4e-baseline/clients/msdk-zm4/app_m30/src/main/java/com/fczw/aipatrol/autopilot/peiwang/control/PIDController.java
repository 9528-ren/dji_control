package com.fczw.aipatrol.autopilot.peiwang.control;

/**
 * PID控制器实现
 */
public class PIDController {
    private double kp;          // 比例系数
    private double ki;          // 积分系数
    private double kd;          // 微分系数
    private double maxOutput;   // 最大输出限制
    private double minOutput;   // 最小输出限制
    private double maxIntegral; // 积分项限幅
    private double prevError;   // 上一次误差
    private double integral;    // 积分项
    private double prevDTerm;   // 上一次的D项值，用于低通滤波
    private double setpoint;    // 目标值
    private long lastTime;      // 上次更新时间
    private double deadband = 0.0; // 死区范围，当误差绝对值小于此值时，输出为0
    private static final double D_FILTER_ALPHA = 0.2; // 低通滤波系数 (0.0 - 1.0)，值越小滤波效果越强

    public PIDController(double kp, double ki, double kd) {
        this.kp = kp;
        this.ki = ki;
        this.kd = kd;
        reset();
    }
    
    /**
     * 设置死区范围
     * @param deadband 死区大小，当误差绝对值小于此值时，输出为0
     */
    public void setDeadband(double deadband) {
        this.deadband = Math.abs(deadband);
    }
    
    /**
     * 获取当前死区设置
     * @return 当前死区大小
     */
    public double getDeadband() {
        return deadband;
    }

    // 黄金法则：积分限幅 ≈ (输出限幅 / Ki)
    public void setLimit(double minOutput, double maxOutput, double maxIntegral) {
        this.minOutput = minOutput;
        this.maxOutput = maxOutput;
        //this.maxIntegral = maxIntegral;
        this.maxIntegral = maxOutput / ki;
    }

    /**
     * 设置目标值
     */
    public void setSetpoint(double setpoint) {
        this.setpoint = setpoint;
    }

    public double update(double currentValue) {
        return update(currentValue, null);
    }

    /**
     * 更新PID控制器
     * @param currentValue 当前值
     * @return 控制输出
     */
    public double update(double currentValue, CalOffsetCallback callback) {
        // 计算时间间隔
        long now = System.currentTimeMillis();
        double dt = (now - lastTime) / 1000.0; // 转换为秒
        if (dt <= 0) {
            dt = 0.01; // 默认10ms
        }
        lastTime = now;

        // 计算误差
        final double error;
        if (callback == null) {
            error = setpoint - currentValue;
        } else {
            error = callback.calOffset(setpoint, currentValue);
        }
        
        // 如果在死区内，直接返回0
        if (Math.abs(error) < deadband) {
            // 重置积分项，防止积分饱和
            integral = 0;
            return 0;
        }

        // 比例项
        double pTerm = kp * error;

        // 积分项（带抗饱和）
        integral += error * dt;
        // 积分限幅
        if (maxIntegral > 0) {
            integral = Math.max(-maxIntegral, Math.min(integral, maxIntegral));
        }
        double iTerm = ki * integral;

        // 微分项（带防微分冲击和低通滤波）
        double dTerm = 0;
        if (dt > 0) {
            double rawDTerm = (error - prevError) / dt;
            // 应用低通滤波器
            if (prevDTerm == 0) {
                // 第一次计算，直接使用当前值
                dTerm = kd * rawDTerm;
            } else {
                // 应用一阶低通滤波: filtered = alpha * new + (1 - alpha) * previous
                dTerm = kd * (D_FILTER_ALPHA * rawDTerm + (1 - D_FILTER_ALPHA) * (prevDTerm / kd));
            }
            prevDTerm = dTerm; // 保存滤波后的值供下次使用
        }
        prevError = error;

        // 计算输出
        double output = pTerm + iTerm + dTerm;

        // 输出限幅
        return Math.max(minOutput, Math.min(output, maxOutput));
    }

    /**
     * 重置控制器状态
     */
    public void reset() {
        integral = 0;
        prevError = 0;
        prevDTerm = 0;
        lastTime = System.currentTimeMillis();
    }

    // Getter和Setter方法
    public void setKp(double kp) { this.kp = kp; }
    public void setKi(double ki) { this.ki = ki; }
    public void setKd(double kd) { this.kd = kd; }
    public double getKp() { return kp; }
    public double getKi() { return ki; }
    public double getKd() { return kd; }

    public interface CalOffsetCallback {
        double calOffset(double setpoint, double currentValue);
    }
}
