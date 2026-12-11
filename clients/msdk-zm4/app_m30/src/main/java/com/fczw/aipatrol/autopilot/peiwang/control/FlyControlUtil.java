package com.fczw.aipatrol.autopilot.peiwang.control;

import com.tencent.mars.xlog.Log;

public class FlyControlUtil {

    /** 获取安全刹车距离 参考公式：v² = u² + 2a */
    public static double getBreakingDistance(
            double speedCrt,
            double deceleration,
            double reactionTime
    ) {
        // 1. 计算反应距离
        double reactionDistance = speedCrt * reactionTime;

        // 2. 计算刹车距离 (v² = u² + 2as => s = v²/2a)
        double brakingDistance =
                deceleration > 0 ? (speedCrt * speedCrt) / (2 * deceleration) : 0.0;

        // 3. 总安全距离 = 反应距离 + 刹车距离
        return reactionDistance + brakingDistance;
    }

    public static double computeSafeVxByBraking(double availableDist, double decX, double reactionTime) {
        double safetyFactor = 0.8;
        double safeDistance = availableDist * safetyFactor;

        if (safeDistance <= 0) return 0.0;
        double a = 1.0;
        double b = 2 * decX * reactionTime;
        double c = -2 * decX * safeDistance;
        double delta = b * b - 4 * a * c;
        if (delta < 0) return 0.0;
        double v = (-b + Math.sqrt(delta)) / (2 * a);
        return Math.max(0.0, v);
    }
}
