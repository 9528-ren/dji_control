package com.fczw.aipatrol.autopilot.peiwang.stage;

public class TargetMoveConfig {
        /**
     * 最大预估飞行距离，无人机单块电池最大不会超过此距离
     */
    public static final int MAX_ESTIMATED_DISTANCE = 10_000;

    private float gimbalPitchWhenForward;
    private float speedLimit;
    private double estimatedDistance;
    private boolean rotateUavYawBeforeMove;
    private boolean smoothSpeed;

    private TargetMoveConfig(Builder builder) {
        this.gimbalPitchWhenForward = builder.gimbalPitchWhenForward;
        this.speedLimit = builder.speedLimit;
        this.estimatedDistance = builder.estimatedDistance;
        this.rotateUavYawBeforeMove = builder.rotateUavYawBeforeMove;
        this.smoothSpeed = builder.smoothSpeed;
    }

    public float getGimbalPitchWhenForward() {
        return gimbalPitchWhenForward;
    }

    public float getSpeedLimit() {
        return speedLimit;
    }

    public double getEstimatedDistance() {
        return estimatedDistance;
    }

    public boolean isRotateUavYawBeforeMove() {
        return rotateUavYawBeforeMove;
    }

    public boolean isSmoothSpeed() {
        return smoothSpeed;
    }

    public static class Builder {
        private float gimbalPitchWhenForward = 0.0F;
        private float speedLimit = Integer.MAX_VALUE;
        private double estimatedDistance = MAX_ESTIMATED_DISTANCE;
        private boolean rotateUavYawBeforeMove = true;
        private boolean smoothSpeed = false;

        public Builder smoothSpeed(boolean smoothSpeed) {
            this.smoothSpeed = smoothSpeed;
            return this;
        }

        public Builder gimbalPitchWhenForward(float gimbalPitchWhenForward) {
            this.gimbalPitchWhenForward = gimbalPitchWhenForward;
            return this;
        }

        public Builder speedLimit(float speedLimit) {
            this.speedLimit = speedLimit;
            return this;
        }

        public Builder estimatedDistance(double estimatedDistance) {
            this.estimatedDistance = estimatedDistance;
            return this;
        }

        public Builder rotateUavYawBeforeMove(boolean rotateUavYawBeforeMove) {
            this.rotateUavYawBeforeMove = rotateUavYawBeforeMove;
            return this;
        }

        public TargetMoveConfig build() {
            return new TargetMoveConfig(this);
        }
    }
}
