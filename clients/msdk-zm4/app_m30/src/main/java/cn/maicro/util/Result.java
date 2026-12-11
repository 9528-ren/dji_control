package cn.maicro.util;


import android.graphics.PointF;
import android.graphics.RectF;

import com.tencent.mars.xlog.Log;

import java.util.List;

public class Result {
    public static final int FILTER_TARGET_PREFERENCE_NEAR_AND_BIG = 0;
    public static final int FILTER_TARGET_PREFERENCE_LEFT = 1;
    public static final int FILTER_TARGET_PREFERENCE_RIGHT = 2;
    public static final int FILTER_TARGET_PREFERENCE_CENTER_Y = 3;

    public int x1;
    public int y1;
    public int x2;
    public int y2;
    private Float centerX;
    private Float centerY;
    private Float width;
    private Float height;

    public float getArea() {
        return (x2 - x1) * (y2 - y1);
    }

    public boolean valid() {
        return (x1 < x2 && y1 < y2);
    }

    public void setCenterX(Float centerX) {
        this.centerX = centerX;
    }

    public void setCenterY(Float centerY) {
        this.centerY = centerY;
    }

    public void setWidth(Float width) {
        this.width = width;
    }

    public void setHeight(Float height) {
        this.height = height;
    }

    public void turnRight() {
        int tempWidth = (x2 - x1);
        x1 = x2;
        x2 += tempWidth;
        centerX = (x1 + x2) / 2.0F;
    }

    public void turnLeft() {
        int tempWidth = (x2 - x1);
        x2 = x1;
        x1 -= tempWidth;
        centerX = (x1 + x2) / 2.0F;
    }

    public float getCenterX() {
        centerX = (x1 + x2) / 2.0f;
        return centerX;
    }

    public float getCenterY() {
        centerY = (y1 + y2) / 2.0f;
        return centerY;
    }

    public float getCorrectCenterY() {
        return getCorrectCenterY(false);
    }

    /**
     * 任意回路杆塔，均能获取到较为合适的‘centerY’
     */
    public float getCorrectCenterY(/*是否垂直于塔头*/boolean perpendicular2Tower) {
        if (perpendicular2Tower) {
            return (y1 + getHeight());
        }
        return (y1 + getWidth());
    }

    public float getWidth() {
        width = (float) x2 - x1;
        return width;
    }

    public float getHeight() {
        height = (float) y2 - y1;
        return height;
    }

    public String toShortString() {
        return "RectF(" + x1 + ", " + y1 + ", "
                + x2 + ", " + y2 + ")";
    }

    public long detectTime;
    /*
     * 值信度
     * 0-1  越高越精确
     */
    public float score;

    /**
     * 以下定义废弃
     * 0	导线测,
     * 1      横担测,
     * 2     绝缘子,
     * 3    地线-直通塔,
     * 4     地线-耐张塔
     * 5      塔号牌
     * 6      塔头
     * 7      塔身,
     * 8      塔基,
     * 9     塔全貌
     * 10    地线
     * 11    塔顶
     * 12    中心
     * 13: 杆塔-倾斜
     * 14: 杆塔-正常
     * 15: 杆头-破损
     * 16: 杆头-正常
     * 17 - 绝缘子-破损
     * 18 - 绝缘子-闪络
     * 19 - 绝缘子-老化
     * 20 - 绝缘子-污秽
     * 21 - 塔顶关键点
     * 22 绝缘子
     * 30 - 塔头连接件
     * 31	隔离开关
     * 32	柱上开关
     * 33	藤曼
     * 34	变压器
     * 35	跌落式避雷器
     * 36	跌落式熔断器
     * 41	塔脚
     * 42	支撑绝缘子
     * 43	隔离开关
     * 44	避雷器
     * 45	塔头-O型
     * 46	塔头-单横
     * 47	塔头-双横
     * 48	塔头-三横
     * 49	塔头-四横
     * 50	塔头-部分
     * 51	塔头-上字型
     */

    public int label;


    //分类id，目前塔头分类id=0，绝缘子分类id=1
    public int subId = -1;
    //分类目标子类label。详细对应见cn.maicro.util.ResultConvertUtil
    public int subLabel = -1;
    public float subScore = 0;
    public boolean iskeyPoint = false;
    public Double slopeDegree;
    public Arrow slopArrow;
    public boolean isManualSet = false;

    public List<PointF> pointFList = null;

    public boolean isBiggerThan(Result maxResult) {
        if (width * height > maxResult.width * maxResult.height) {
            return true;
        }
        return false;
    }

    public boolean isCenterXThan(Result result, int width) {
        float centerx1 = (float) (x1 + x2) / 2;
        float centerx2 = (float) (result.x1 + result.x2) / 2;
        boolean closerToCenterX = false;

        if (Math.abs(centerx1 - width / 2f) <= Math.abs(centerx2 - width / 2f)) {
            closerToCenterX = true;
        }
        return closerToCenterX;
    }

    public static class Arrow {
        public float startX, startY, endX, endY;
        public float length;

        @Override
        public String toString() {
            return "Arrow{" +
                    "startX=" + startX +
                    ", startY=" + startY +
                    ", endX=" + endX +
                    ", endY=" + endY +
                    '}';
        }

        public Arrow(float startX, float startY, float endX, float endY) {
            this.startX = startX;
            this.startY = startY;
            this.endX = endX;
            this.endY = endY;
//            length = (float) Math.sqrt((startX - endX) * (startX - endX) + (startY - endY) * (startY - endY));
        }


        public Arrow(float startX, float startY, float endX, float endY, float length) {
            this.startX = startX;
            this.startY = startY;
            this.endX = endX;
            this.endY = endY;
            this.length = length;
        }

        public boolean isValid() {
            return Math.abs(endX - startX) > 2 || Math.abs(endY - startY) > 2;
        }
    }


    public Result() {
    }

    public Result(int left, int top, int right, int bottom, float score, int label) {
        this.x1 = left;
        this.y1 = top;
        this.x2 = right;
        this.y2 = bottom;
        this.score = score;
        this.label = label;
    }

    public RectF getRect() {
        return new RectF(x1, y1, x2, y2);
    }

    public int getLabel() {
        return label;
    }

    public Double getSlopeDegree() {
        return slopeDegree;
    }

    public boolean closerToCameraThan(Result result) {
        if (result == null || label != result.label) {
            return false;
        }
        return result.getWidth() * result.getHeight() < getHeight() * getWidth();
    }

    public boolean isTargetRectCrossCenterXOfView(int width, int tolerance) {
        int centerX = width / 2;
        return (x1 - tolerance) < centerX && (x2 + tolerance) > centerX;
    }

    /**
     * 目标框X方向是否横跨中心
     *
     * @param width
     * @return
     */
    public boolean isTargetRectCrossCenterXOfView(int width) {
        return x1 < (width / 2.0F) && x2 > (width / 2.0F);
    }

    /**
     * 目标框Y方向是否竖跨中心
     *
     * @param height
     * @return
     */
    public boolean isTargetRectCrossCenterYOfView(int height) {
        return y1 < height / 2 && y2 > height / 2;
    }

    /**
     * 获取目标框的面积大小
     *
     * @return
     */
    public int getTargetRectArea() {
        return (y2 - y1) * (x2 - x1);
    }


    /**
     * 计算得到目标框中心与画面中心的距离
     *
     * @param width
     * @param height
     * @return
     */
    public double getTargetRectCenterDistanceToViewCenter(int width, int height) {
        float centerXOffset = (x1 + x2) / 2.0f - width / 2.0f;
        float centerYOffset = (y1 + y2) / 2.0f - height / 2.0f;
        return Math.sqrt(centerXOffset * centerXOffset + centerYOffset * centerYOffset);
    }


    public double getCenterDistanceToResultCenter(Result result) {
        float centerXOffset = (x1 + x2) / 2.0f - result.getCenterX();
        float centerYOffset = (y1 + y2) / 2.0f - result.getCenterY();
        return Math.sqrt(centerXOffset * centerXOffset + centerYOffset * centerYOffset);
    }

    /**
     * 请注意：此方法不可轻易修改
     * ！！！！！********
     * ****手动辅助优先级高于自动识别
     * ！！！！！******
     * 目标框靠近横向中心，并且比对比框更靠下 =》 离飞机更近
     *
     * @param result
     * @param width
     * @return
     */
    public boolean notOnEdgeAndCloserToBottomThan(Result result, int width) {
        if (result == null || label != result.label) {
            return false;
        }
        if (!isManualSet && result.isManualSet) {
            return true;
        }
        float centerx1 = (float) (x1 + x2) / 2;
        float centerx2 = (float) (result.x1 + result.x2) / 2;
        boolean closerToCenterX = false;

        if (Math.abs(centerx1 - (float) width / 2) <= Math.abs(centerx2 - (float) width / 2) &&
                Math.abs(centerx1 - width / 2.0) < 220) {
            if (Math.abs(centerx1 - centerx2) < 60) {
                closerToCenterX = score > result.score;
            } else {
                closerToCenterX = true;
            }
        }

        boolean closerToBottom = (y1 + y2) / 2 >= (result.y1 + result.y2) / 2;
        return closerToBottom && closerToCenterX;
    }

    public boolean horizontal() {
        return (width / height > 0.9);
    }

    public boolean notOnEdgeAndCloserToCenterYThan(Result result, int preferLabel, int width, int height, int filterTargetPreference, boolean ignoreLabel) {
        if (result == null ||
                (!ignoreLabel && label != result.label)) {
            return false;
        }
        if (!isManualSet && result.isManualSet) {
            return true;
        }
        float centery1 = (float) (y1 + y2) / 2;
        float centery2 = (float) (result.y1 + result.y2) / 2;
        float centerx1 = (float) (x1 + x2) / 2;
        float centerx2 = (float) (result.x1 + result.x2) / 2;

        if (filterTargetPreference == FILTER_TARGET_PREFERENCE_LEFT ||
                filterTargetPreference == FILTER_TARGET_PREFERENCE_RIGHT) {
            // 如果centerY差不多，优先选择[偏好侧]的框
            if (Math.abs(centery1 - centery2) < 50 && (!ignoreLabel && label == preferLabel)) {
                return (filterTargetPreference == FILTER_TARGET_PREFERENCE_LEFT) ? centerx1 < centerx2 : centerx1 > centerx2;
            }
        }

        if (filterTargetPreference == FILTER_TARGET_PREFERENCE_NEAR_AND_BIG) {
            float crtArea = getRectArea();
            float otherArea = result.getRectArea();
            if (diffLarge(crtArea, otherArea, 0.2F)) {
                return (crtArea > otherArea);
            }
            return Math.abs(centerX - width / 2.0F) < Math.abs(result.centerX - width / 2.0F);
        }

        boolean closerToCenterY = false;

        float offsetY1 = centery1 - (float) height / 2;
        float offsetY2 = centery2 - (float) height / 2;

        // y轴分布在同侧：选择更偏向于y中心的
        if (Math.abs(offsetY1) <= Math.abs(offsetY2) &&
                Math.abs(offsetY1) < 220) {
            if (Math.abs(centery1 - centery2) < 60) {
                if (diffLarge(score, result.score, 0.4F)) {
                    closerToCenterY = score > result.score;
                } else {
                    closerToCenterY = true;
                }
            } else {
                closerToCenterY = true;
            }
        } else if ((offsetY1 > 0 && offsetY2 < 0) || (offsetY1 < 0 && offsetY2 > 0)) {
            // 如果 2 者分布在中心点 上下侧，
            // 如果 2 者距离中心点的差距不是特别大，
            // 则进行面积比较
            if (!diffLarge(Math.abs(offsetY1), Math.abs(offsetY2), 0.25F)) {
                return getRectArea() > result.getRectArea();
            }
        }

        return closerToCenterY;
    }

    private float getRectArea() {
        return width * height;
    }

    private boolean diffLarge(float one, float after, float tolerance) {
        return ((1 - (Math.min(one, after) / Math.max(one, after))) / 2.0F) > tolerance;
    }

    public boolean notOnEdgeAndCloserToTopThan(Result result, int width) {
        if (result == null || label != result.label) {
            return false;
        }
        if (!isManualSet && result.isManualSet) {
            return true;
        }
        float centerx1 = (float) (x1 + x2) / 2;
        float centerx2 = (float) (result.x1 + result.x2) / 2;
        boolean closerToCenterX = false;

        if (Math.abs(centerx1 - (float) width / 2) <= Math.abs(centerx2 - (float) width / 2) &&
                Math.abs(centerx1 - width / 2.0) < 220) {
            if (Math.abs(centerx1 - centerx2) < 60) {
                closerToCenterX = score > result.score;
            } else {
                closerToCenterX = true;
            }
        }

        boolean closerToTop = (y1 + y2) / 2 <= (result.y1 + result.y2) / 2;
        return closerToTop && closerToCenterX;
    }

    //更靠近中心的结果
    public boolean CloserToCenterThan(Result result, int bitmapWidth, int bitmapHeight) {
        if (result == null || label != result.label) {
            return false;
        }
        if (!isManualSet && result.isManualSet) {
            return true;
        }

        float centerYOffset1 = (y1 + y2) / 2 - bitmapHeight / 2.0f;
        float centerXOffset1 = (x1 + x2) / 2 - bitmapWidth / 2.0f;
        float centerYOffset2 = (result.y1 + result.y2) / 2 - bitmapHeight / 2.0f;
        float centerXOffset2 = (result.x1 + result.x2) / 2 - bitmapWidth / 2.0f;

        float centerDiffer1=centerYOffset1*centerYOffset1+centerXOffset1*centerXOffset1;
        float centerDiffer2=centerYOffset2*centerYOffset2+centerXOffset2*centerXOffset2;

        return centerDiffer1<centerDiffer2;
    }

    /**
     * 是否包住了对比框
     *
     * @param result
     * @return
     */
    public boolean containRect(Result result) {
        if (result == null) {
            return false;
        }
        boolean b1 = x1 < result.x1 && y1 < result.y1 && x2 > result.x2 && y2 > result.y2;
        return b1;
    }

    public boolean isValid() {
        return (x2 - x1) != 0 && (y2 - y1) != 0;
    }

    /**
     * 目标框是否与对比框的中心位置接近，如果否，对比框不可信
     *
     * @param result
     * @return
     */
    public boolean isCenterCloseTo(Result result) {
        Log.i("Patrol@Result", "isAvailable result: " + result);
        if (result == null) {
            return false;
        }
        double towerTopCenterX = result.getCenterX();
        double towerTopCenterY = result.getCenterY();
        double centerXOffset = (getCenterX() - towerTopCenterX);
        double centerYOffset = (getCenterY() - towerTopCenterY);
        double centerOffset = Math.sqrt(centerXOffset * centerXOffset + centerYOffset * centerYOffset);
        Log.i("Patrol@Result", "isAvailable centerOffset: " + centerOffset);
        return centerOffset < 50;   // M30 WIDE centerOffset 大概 < 40
    }
    /**
     * 比较谁更靠近屏幕中心
     *
     * @param cResult 对比结果
     * @return true: 当前对象更靠近中心
     */
    public boolean isCenterCloseToScreenCenter(Result cResult,int bitmapWidth,int bitmapHeight) {
        if (cResult == null) {
            return false;
        }
        float centerXOffset = (float) (getCenterX() - bitmapWidth / 2);
        float centerYOffset = (float) (getCenterY() - bitmapHeight / 2);
        double centerOffset = Math.sqrt(centerXOffset * centerXOffset + centerYOffset * centerYOffset);
        float centerXOffsetC = (float) (cResult.getCenterX() - bitmapWidth / 2);
        float centerYOffsetC = (float) (cResult.getCenterY() - bitmapHeight / 2);
        double centerOffsetC = Math.sqrt(centerXOffsetC * centerXOffsetC + centerYOffsetC * centerYOffsetC);


        return centerOffset<centerOffsetC;
    }

    public boolean hasOverlapWith(Result result) {
        if (result == null || label != result.label) {
            return false;
        }
        float centerx1 = (x1 + x2) / 2;
        float centery1 = (y1 + y2) / 2;
        float w1 = x2 - x1;
        float h1 = y2 - y1;

        float centerx2 = (result.x1 + result.x2) / 2;
        float centery2 = (result.y1 + result.y2) / 2;
        float w2 = result.x2 - result.x1;
        float h2 = result.y2 - result.y1;
        return Math.abs(centerx1 - centerx2) < (w1 + w2) / 2 && Math.abs(centery1 - centery2) < (h1 + h2) / 2;

    }

    public boolean isTowerTop() {
        return Math.abs(width - height) > 80;
    }

    public double yDistanceTo(Result otherPoint) {
        return Math.abs(otherPoint.getCenterY() - getCenterY());
    }

    @Override
    public String toString() {
        return "BaseResult{" +
                "label=" + label +
                ", centerX=" + getCenterX() +
                ", centerY=" + getCenterY() +
                ", width=" + getWidth() +
                ", height=" + getHeight() +
                ", x1=" + x1 +
                ", y1=" + y1 +
                ", x2=" + x2 +
                ", y2=" + y2 +
                ", detectTime=" + detectTime +
                ", score=" + score +
                ", subId=" + subId +
                ", subLabel=" + subLabel +
                ", subScore=" + subScore +
                ", iskeyPoint=" + iskeyPoint +
                ", slopeDegree=" + slopeDegree +
                ", slopArrow=" + slopArrow +
                ", isManualSet=" + isManualSet +
                '}';
    }

//    public boolean isAwayFromEdgeAndBigEnough() {
//        return 50 < x1 && x2 < 900 && 50 < y1 && y2 < 700 && (width > 250 || height > 250);
//    }
}

