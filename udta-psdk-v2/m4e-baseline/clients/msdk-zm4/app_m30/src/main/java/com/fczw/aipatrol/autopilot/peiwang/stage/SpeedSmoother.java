package com.fczw.aipatrol.autopilot.peiwang.stage;

import com.airia.drone.data.AiriaDroneStatus;
import com.fczw.aipatrol.autopilot.peiwang.control.FlyControlParam;
import com.tencent.mars.xlog.Log;
import dji.sdk.keyvalue.key.FlightControllerKey;
import dji.sdk.keyvalue.key.KeyTools;
import dji.sdk.keyvalue.value.common.Velocity3D;
import dji.v5.manager.KeyManager;

public class SpeedSmoother {
    private static final String TAG = "SpeedSmoother";

    private FlyControlParam mFlyControlParam = FlyControlParam.buildDef();

    private static final double MIN_TIME_STEP = 0.02;
    private static final double MAX_TIME_STEP = 1.0;
    
    private double mLastVx = 0.0;
    private double mLastVy = 0.0;
    private double mLastVz = 0.0;
    private double mLastVyaw = 0.0;
    private long mLastUpdateTimeX = System.currentTimeMillis();
    private long mLastUpdateTimeY = System.currentTimeMillis();
    private long mLastUpdateTimeZ = System.currentTimeMillis();
    private long mLastUpdateTimeYaw = System.currentTimeMillis();

    public FlyControlParam getFlyControlParam() {
        return mFlyControlParam;
    }

    public void setLimit(double maxSpeedXy/* , double maxSpeedZ */) {
        mFlyControlParam.setMaxSpeedX(maxSpeedXy);
        //mFlyControlParam.setMaxSpeedY(maxSpeedXy);
        mFlyControlParam.setMaxSpeedZ(maxSpeedXy);

        Log.i(TAG, "setLimit: " + maxSpeedXy/*  + " " + maxSpeedZ */);
    }
    
    public double[] smoothSpeed(double targetVx/* 前 */, double targetVy/* 右 */, double targetVz, double targetVyaw) {
        long now = System.currentTimeMillis();
        // 分别计算各轴平滑速度（仅受加速度/减速度限制，未限速）
        double smoothedVx = smoothX(targetVx, now);
        double smoothedVy = smoothY(targetVy, now);
        double smoothedVz = smoothZ(targetVz, now);
        double smoothedVyaw = smoothYaw(targetVyaw, now);

        // 限速
        double maxSpeedXy = mFlyControlParam.getMaxSpeedX();
        double maxSpeedZ = mFlyControlParam.getMaxSpeedZ();
        double maxSpeedYaw = mFlyControlParam.getMaxSpeedYaw();

        // XY 联合限速
        double scale = 1.0;
        if (Math.abs(smoothedVx) > maxSpeedXy) {
            scale = maxSpeedXy / Math.abs(smoothedVx);
        }
        if (Math.abs(smoothedVy) > maxSpeedXy) {
            scale = Math.min(maxSpeedXy / Math.abs(smoothedVy), scale);
        }
        if (scale < 1.0) {
            smoothedVx *= scale;
            smoothedVy *= scale;
        }
        
        // Z 轴限速
        smoothedVz = Math.min(Math.max(smoothedVz, -maxSpeedZ), maxSpeedZ);
        // Yaw 轴限速
        smoothedVyaw = Math.max(-maxSpeedYaw, Math.min(smoothedVyaw, maxSpeedYaw));
        
        // 获取各轴实际使用的 dt（用于日志）
        double dtX = Math.min((now - mLastUpdateTimeX) / 1000.0, MAX_TIME_STEP);
        double dtY = Math.min((now - mLastUpdateTimeY) / 1000.0, MAX_TIME_STEP);
        double dtZ = Math.min((now - mLastUpdateTimeZ) / 1000.0, MAX_TIME_STEP);
        double dtYaw = Math.min((now - mLastUpdateTimeYaw) / 1000.0, MAX_TIME_STEP);
        if (dtX <= 0) dtX = MIN_TIME_STEP;
        if (dtY <= 0) dtY = MIN_TIME_STEP;
        if (dtZ <= 0) dtZ = MIN_TIME_STEP;
        if (dtYaw <= 0) dtYaw = MIN_TIME_STEP;

        // 计算实际加速度（用于日志）
        double actualAcceOrDeeX = (smoothedVx - mLastVx) / dtX;
        double actualAcceOrDeeY = (smoothedVy - mLastVy) / dtY;
        double actualAcceOrDeeZ = (smoothedVz - mLastVz) / dtZ;
        double actualAcceOrDeeYaw = (smoothedVyaw - mLastVyaw) / dtYaw;
        
        // 更新状态
        mLastVx = smoothedVx;
        mLastVy = smoothedVy;
        mLastVz = smoothedVz;
        mLastVyaw = smoothedVyaw;
        mLastUpdateTimeX = now;
        mLastUpdateTimeY = now;
        mLastUpdateTimeZ = now;
        mLastUpdateTimeYaw = now;
        
        // 日志输出（包含各轴 dt）
        Log.i(TAG, String.format(
            "smoothSpeed: target=[%.2f, %.2f, %.2f, %.2f], dt=[%.3f,%.3f,%.3f,%.3f], " +
            "smoothed=[%.2f(%.2f), %.2f(%.2f), %.2f(%.2f), %.2f(%.2f)]",
            targetVx, targetVy, targetVz, targetVyaw,
            dtX, dtY, dtZ, dtYaw,
            smoothedVx, actualAcceOrDeeX,
            smoothedVy, actualAcceOrDeeY,
            smoothedVz, actualAcceOrDeeZ,
            smoothedVyaw, actualAcceOrDeeYaw
        ));
        
        return new double[]{smoothedVx, smoothedVy, smoothedVz, smoothedVyaw};







        /* long now = System.currentTimeMillis();
        double dt = Math.min((now - mLastUpdateTimeAll) / 1000.0, MAX_TIME_STEP);
        if (dt <= 0) {
            dt = MIN_TIME_STEP;
        }
        mLastUpdateTimeAll = now;


        // 平滑速度
        double deltaVx = targetVx - mLastVx;
        double deltaVy = targetVy - mLastVy;
        double deltaVz = targetVz - mLastVz;
        double deltaVyaw = targetVyaw - mLastVyaw;

        double maxAccelerationDeltaX = Math.abs(mFlyControlParam.getMaxAccelerationX()) * dt;
        double maxDecelerationDeltaX = Math.abs(mFlyControlParam.getMaxDecelerationX()) * dt;
        double maxAccelerationDeltaY = Math.abs(mFlyControlParam.getMaxAccelerationY()) * dt;
        double maxDecelerationDeltaY = Math.abs(mFlyControlParam.getMaxDecelerationY()) * dt;
        double maxAccelerationDeltaZ = Math.abs(mFlyControlParam.getMaxAccelerationZ()) * dt;
        double maxDecelerationDeltaZ = Math.abs(mFlyControlParam.getMaxDecelerationZ()) * dt;
        double maxAccelerationDeltaYaw = Math.abs(mFlyControlParam.getMaxAccelerationYaw()) * dt;
        double maxDecelerationDeltaYaw = Math.abs(mFlyControlParam.getMaxDecelerationYaw()) * dt;
        
        boolean isAcceleratingX = isAccelerate(deltaVx, mLastVx);
        boolean isAcceleratingY = isAccelerate(deltaVy, mLastVy);
        boolean isAcceleratingZ = isAccelerate(deltaVz, mLastVz);
        boolean isAcceleratingYaw = isAccelerate(deltaVyaw, mLastVyaw);

        double limitDeltaX = (isAcceleratingX ? maxAccelerationDeltaX : maxDecelerationDeltaX);
        double limitDeltaY = (isAcceleratingY ? maxAccelerationDeltaY : maxDecelerationDeltaY);
        double limitDeltaZ = (isAcceleratingZ ? maxAccelerationDeltaZ : maxDecelerationDeltaZ);
        double limitDeltaYaw = isAcceleratingYaw ? maxAccelerationDeltaYaw : maxDecelerationDeltaYaw;
 
        double finalDeltaVx = Math.max(-limitDeltaX, Math.min(deltaVx, limitDeltaX));
        double finalDeltaVy = Math.max(-limitDeltaY, Math.min(deltaVy, limitDeltaY));
        double finalDeltaVz = Math.max(-limitDeltaZ, Math.min(deltaVz, limitDeltaZ));
        double finalDeltaVyaw = Math.max(-limitDeltaYaw, Math.min(deltaVyaw, limitDeltaYaw));
        
        double smoothedVx = mLastVx + finalDeltaVx;
        double smoothedVy = mLastVy + finalDeltaVy;
        double smoothedVz = mLastVz + finalDeltaVz;
        double smoothedVyaw = mLastVyaw + finalDeltaVyaw;

        double maxSpeedXy = mFlyControlParam.getMaxSpeedX();
        double maxSpeedZ = mFlyControlParam.getMaxSpeedZ();
        double maxSpeedYaw = mFlyControlParam.getMaxSpeedYaw();

        // 限速
        double scale = 1.0;
        if (Math.abs(smoothedVx) > maxSpeedXy) {
            scale = maxSpeedXy / Math.abs(smoothedVx);
        }
        if (Math.abs(smoothedVy) > maxSpeedXy) {
            scale = Math.min(maxSpeedXy / Math.abs(smoothedVy), scale);
        } 
        if (scale < 1.0) {
            smoothedVx *= scale;
            smoothedVy *= scale;
        }
        
        smoothedVz = Math.min(Math.max(smoothedVz, -maxSpeedZ), maxSpeedZ);

        smoothedVyaw = Math.max(-maxSpeedYaw, Math.min(smoothedVyaw, maxSpeedYaw));
        

        double actualAcceOrDeeX = (smoothedVx - mLastVx) / dt;
        double actualAcceOrDeeY = (smoothedVy - mLastVy) / dt;
        double actualAcceOrDeeZ = (smoothedVz - mLastVz) / dt;
        double actualAcceOrDeeYaw = (smoothedVyaw - mLastVyaw) / dt;

        mLastVx = smoothedVx;
        mLastVy = smoothedVy;
        mLastVz = smoothedVz;
        mLastVyaw = smoothedVyaw;

        Log.i(TAG, String.format(
            "smoothSpeed: target=[%.2f, %.2f, %.2f, %.2f], smoothed=[%.2f(%s%s), %.2f(%s%s), %.2f(%s%s), %.2f(%s%s)]",
            targetVx, targetVy, targetVz, targetVyaw,
            smoothedVx, getAccelerateDecelerateString(isAcceleratingX), actualAcceOrDeeX,
            smoothedVy, getAccelerateDecelerateString(isAcceleratingY), actualAcceOrDeeY,
            smoothedVz, getAccelerateDecelerateString(isAcceleratingZ), actualAcceOrDeeZ,
            smoothedVyaw, getAccelerateDecelerateString(isAcceleratingYaw), actualAcceOrDeeYaw
        ));
        
        return new double[]{smoothedVx, smoothedVy, smoothedVz, smoothedVyaw}; */
    }

    private double smoothX(double targetVx, long now) {
        double dt = Math.min((now - mLastUpdateTimeX) / 1000.0, MAX_TIME_STEP);
        if (dt <= 0) dt = MIN_TIME_STEP;
        double deltaV = targetVx - mLastVx;
        boolean accelerating = isAccelerate(deltaV, mLastVx);
        double limitDelta = (accelerating ? Math.abs(mFlyControlParam.getMaxAccelerationX()) : Math.abs(mFlyControlParam.getMaxDecelerationX())) * dt;
        double finalDelta = Math.max(-limitDelta, Math.min(deltaV, limitDelta));
        double res = mLastVx + finalDelta;

        Log.i(TAG, String.format(
                "smoothSpeedX: target=[%.2f], smoothed=[%.2f(%s%s)]",
                targetVx, res, getAccelerateDecelerateString(accelerating), finalDelta));

        return res;
    }
    
    private double smoothY(double targetVy, long now) {
        double dt = Math.min((now - mLastUpdateTimeY) / 1000.0, MAX_TIME_STEP);
        if (dt <= 0) dt = MIN_TIME_STEP;
        double deltaV = targetVy - mLastVy;
        boolean accelerating = isAccelerate(deltaV, mLastVy);
        double limitDelta = (accelerating ? Math.abs(mFlyControlParam.getMaxAccelerationY()) : Math.abs(mFlyControlParam.getMaxDecelerationY())) * dt;
        double finalDelta = Math.max(-limitDelta, Math.min(deltaV, limitDelta));
        double res = mLastVy + finalDelta;
        Log.i(TAG, String.format(
                "smoothSpeedY: target=[%.2f], smoothed=[%.2f(%s%s)]",
                targetVy, res, getAccelerateDecelerateString(accelerating), finalDelta));

        return res;
    }
    
    private double smoothZ(double targetVz, long now) {
        double dt = Math.min((now - mLastUpdateTimeZ) / 1000.0, MAX_TIME_STEP);
        if (dt <= 0) dt = MIN_TIME_STEP;
        double deltaV = targetVz - mLastVz;
        boolean accelerating = isAccelerate(deltaV, mLastVz);
        double limitDelta = (accelerating ? Math.abs(mFlyControlParam.getMaxAccelerationZ()) : Math.abs(mFlyControlParam.getMaxDecelerationZ())) * dt;
        double finalDelta = Math.max(-limitDelta, Math.min(deltaV, limitDelta));
        double res = mLastVz + finalDelta;
        Log.i(TAG, String.format(
                "smoothSpeedZ: target=[%.2f], smoothed=[%.2f(%s%s)]",
                targetVz, res, getAccelerateDecelerateString(accelerating), finalDelta));

        return res;
    }
    
    private double smoothYaw(double targetVyaw, long now) {
        double dt = Math.min((now - mLastUpdateTimeYaw) / 1000.0, MAX_TIME_STEP);
        if (dt <= 0) dt = MIN_TIME_STEP;
        double deltaV = targetVyaw - mLastVyaw;
        boolean accelerating = isAccelerate(deltaV, mLastVyaw);
        double limitDelta = (accelerating ? Math.abs(mFlyControlParam.getMaxAccelerationYaw()) : Math.abs(mFlyControlParam.getMaxDecelerationYaw())) * dt;
        double finalDelta = Math.max(-limitDelta, Math.min(deltaV, limitDelta));
        double res = mLastVyaw + finalDelta;
        Log.i(TAG, String.format(
                "smoothSpeedYaw: target=[%.2f], smoothed=[%.2f(%s%s)]",
                targetVyaw, res, getAccelerateDecelerateString(accelerating), finalDelta));

        return res;
    }

    /* private static final double SPEED_DEAD_ZONE = 0.05;
    private static final double HYSTERESIS_FACTOR = 0.8; */

    private boolean isAccelerate(double deltaV, double lastV) {
        return Math.signum(deltaV) == Math.signum(lastV) || lastV == 0;


        /* boolean isAcceleratingX;
        if (Math.abs(mLastVx) < SPEED_DEAD_ZONE) {
            // 死区内：根据目标速度方向判定
            isAcceleratingX = Math.abs(targetVx) > SPEED_DEAD_ZONE * HYSTERESIS_FACTOR;
        } else {
            // 死区外：正常判定
            isAcceleratingX = Math.signum(deltaVx) == Math.signum(mLastVx);
        } */
    }

    public void reset2Zero() {
        mLastVx = 0.0;
        mLastVy = 0.0;
        mLastVz = 0.0;
        mLastVyaw = 0.0;

        long now = System.currentTimeMillis();
        mLastUpdateTimeX = now;
        mLastUpdateTimeY = now;
        mLastUpdateTimeZ = now;
        mLastUpdateTimeYaw = now;
        Log.i(TAG, "reset2Zero: vx=0, vy=0, vz=0, vyaw=0");
    }
    
    public void reset() {
        Velocity3D velocity3D = KeyManager.getInstance().getValue(KeyTools.createKey(FlightControllerKey.KeyAircraftVelocity));
        if (velocity3D != null && velocity3D.getX() != null && velocity3D.getY() != null && velocity3D.getZ() != null) {
            double worldXNow = velocity3D.getX();
            double worldYNow = velocity3D.getY();
            double worldZNow = -velocity3D.getZ();
            double yawNow = AiriaDroneStatus.getDroneStatus().aircraftYaw;
            
            double[] bodySpeed = convertWorldToBodySpeed(worldXNow, worldYNow, worldZNow, yawNow);
            
            mLastVx = bodySpeed[0];
            mLastVy = bodySpeed[1];
            mLastVz = bodySpeed[2];
            mLastVyaw = 0.0;

            long now = System.currentTimeMillis();
            mLastUpdateTimeX = now;
            mLastUpdateTimeY = now;
            mLastUpdateTimeZ = now;
            mLastUpdateTimeYaw = now;
            Log.i(TAG, "reset speed: %s, %s, %s", mLastVx, mLastVy, mLastVz);
        }
    }

    public double smoothAndUpdateVx(double vx) {
        long now = System.currentTimeMillis();
        double smoothedX = smoothX(vx, now);

        double maxSpeedX = mFlyControlParam.getMaxSpeedX();
        smoothedX = Math.min(Math.max(smoothedX, -maxSpeedX), maxSpeedX);

        mLastVx = smoothedX;
        mLastUpdateTimeX = now;
        
        return smoothedX;
    }
    public double smoothAndUpdateVy(double vy) {
        long now = System.currentTimeMillis();
        double smoothedY = smoothY(vy, now);

        double maxSpeedY = mFlyControlParam.getMaxSpeedY();
        smoothedY = Math.min(Math.max(smoothedY, -maxSpeedY), maxSpeedY);

        mLastVy = smoothedY;
        mLastUpdateTimeY = now;

        return smoothedY;
    }
    public double smoothAndUpdateVz(double vz) {
        long now = System.currentTimeMillis();
        double smoothedZ = smoothZ(vz, now);

        double maxSpeedZ = mFlyControlParam.getMaxSpeedZ();
        smoothedZ = Math.min(Math.max(smoothedZ, -maxSpeedZ), maxSpeedZ);

        mLastVz = smoothedZ;
        mLastUpdateTimeZ = now;
        
        return smoothedZ;
    }

    public double smoothAndUpdateVyaw(double yaw) {
        long now = System.currentTimeMillis();
        double smoothedYaw = smoothYaw(yaw, now);

        double maxSpeedYaw = mFlyControlParam.getMaxSpeedYaw();
        smoothedYaw = Math.min(Math.max(smoothedYaw, -maxSpeedYaw), maxSpeedYaw);

        mLastVyaw = smoothedYaw;
        mLastUpdateTimeYaw = now;
        
        return smoothedYaw;
    }

    public double smoothAndPeekVx(double vx) {
        long now = System.currentTimeMillis();
        double smoothedX = smoothX(vx, now);

        double maxSpeedX = mFlyControlParam.getMaxSpeedX();
        smoothedX = Math.min(Math.max(smoothedX, -maxSpeedX), maxSpeedX);

        return smoothedX;
    }

    public double smoothAndPeekVy(double vy) {
        long now = System.currentTimeMillis();
        double smoothedY = smoothY(vy, now);

        double maxSpeedY = mFlyControlParam.getMaxSpeedY();
        smoothedY = Math.min(Math.max(smoothedY, -maxSpeedY), maxSpeedY);

        return smoothedY;
    }

    public double smoothAndPeekVz(double vz) {
        long now = System.currentTimeMillis();
        double smoothedZ = smoothZ(vz, now);

        double maxSpeedZ = mFlyControlParam.getMaxSpeedZ();
        smoothedZ = Math.min(Math.max(smoothedZ, -maxSpeedZ), maxSpeedZ);

        return smoothedZ;
    }

    public double smoothAndPeekVyaw(double yaw) {
        long now = System.currentTimeMillis();
        double smoothedYaw = smoothYaw(yaw, now);

        double maxSpeedYaw = mFlyControlParam.getMaxSpeedYaw();
        smoothedYaw = Math.min(Math.max(smoothedYaw, -maxSpeedYaw), maxSpeedYaw);

        return smoothedYaw;
    }

    public double lstVx() {
        return mLastVx;
    }

    public double lstVy() {
        return mLastVy;
    }

    public double lstVz() {
        return mLastVz;
    }

    public double lstVyaw() {
        return mLastVyaw;
    }

    // 将世界坐标系速度转换为机身坐标系速度
    // 坐标系说明：
    // 北东地（NED）坐标系：X轴指向北，Y轴指向东，Z轴指向地
    // 机身坐标系：X轴指向机头前方，Y轴指向机身右侧，Z轴指向机身下方

    // 北东地(NED)坐标系：X轴指向北，Y轴指向东，Z轴指向地
    // 机身坐标系：X轴指向机头前方，Y轴指向机身右侧，Z轴指向机身下方
    // 转换公式：bodyX = worldX * cos(yaw) + worldY * sin(yaw)
    //          bodyY = -worldX * sin(yaw) + worldY * cos(yaw)
    //          bodyZ = worldZ (垂直方向不变)
    private double[] convertWorldToBodySpeed(double worldX, double worldY, double worldZ, double yawDegrees) {
        double yawRad = Math.toRadians(yawDegrees);
        double cosYaw = Math.cos(yawRad);
        double sinYaw = Math.sin(yawRad);
        
        double bodyX = worldX * cosYaw + worldY * sinYaw;
        double bodyY = -worldX * sinYaw + worldY * cosYaw;
        double bodyZ = worldZ;
        
        return new double[]{bodyX, bodyY, bodyZ};
    }

    private String getAccelerateDecelerateString(boolean accelerate) {
        return (accelerate ? "+" : "-");
    }
}