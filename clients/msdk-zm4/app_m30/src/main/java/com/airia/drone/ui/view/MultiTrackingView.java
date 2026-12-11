package com.airia.drone.ui.view;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.text.TextUtils;
import android.view.View;

import androidx.annotation.ColorInt;
import androidx.annotation.Nullable;

import cn.maicro.util.Result;
import cn.maicro.util.ResultConvertUtil;
import dji.v5.ux.core.util.DisplayUtil;


public class MultiTrackingView extends View {
    private Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private String mDescription;
    private Boolean mIsTarget;
    private Boolean mIsTowerDevice;
    private Boolean mIsDefect;
    private Boolean mIsDaoxian;
    private Boolean mIsTargetTower;

    public MultiTrackingView(Context context) {
        super(context);
    }

    public void setParam(@Nullable Result result, boolean isTarget, boolean isTargetTower) {
        String temp = null;
        if (result == null ||
                TextUtils.isEmpty(temp = ResultConvertUtil.getTagFromLabel(result))) {
            return;
        }
        mDescription = temp;
        mIsTarget = isTarget;
        mIsTargetTower = isTargetTower;
        mIsTowerDevice = ResultConvertUtil.isTowerDevice(result);
        mIsDefect = ResultConvertUtil.isDefectResult(result);
        mIsDaoxian = ResultConvertUtil.isDaoxian(result);

        postInvalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (!paramValid()) {
            return;
        }

        int viewWidth = getWidth();
        int viewHeight = getHeight();

        int color = mapColor();

        // 绘制矩形框
        mPaint.setStyle(Paint.Style.STROKE);
        mPaint.setColor(color);
        float strokeWidth = DisplayUtil.dipToPx(getContext(), 1.5F);
        float halfStrokeWidth = strokeWidth / 2F;
        mPaint.setStrokeWidth(strokeWidth);
        //导线和非目标框都画虚线
        if(mIsDaoxian || !(mIsDefect || mIsTarget || mIsTowerDevice || mIsTargetTower)) {
            // 设置虚线效果
            float dashWidth = DisplayUtil.dipToPx(getContext(), 5F);
            float dashGap = DisplayUtil.dipToPx(getContext(), 3F);
            mPaint.setPathEffect(new android.graphics.DashPathEffect(new float[]{dashWidth, dashGap}, 0));
        }
        float cornerSize = DisplayUtil.dipToPx(getContext(), 10F);
        canvas.drawRoundRect(halfStrokeWidth, halfStrokeWidth, viewWidth - strokeWidth, viewHeight - strokeWidth, cornerSize, cornerSize, mPaint);
        // 重置路径效果，避免影响后续绘制
        mPaint.setPathEffect(null);

        // 绘制文字
        mPaint.setStyle(Paint.Style.FILL);
        mPaint.setColor(color);
        mPaint.setTextSize(DisplayUtil.spToPx(getContext(), 11F));

        float centerX = viewWidth / 2F;
        float centerY = viewHeight / 2F;
        float textWidth = mPaint.measureText(mDescription);
        Paint.FontMetrics metrics = mPaint.getFontMetrics();
        float textHeight = metrics.descent - metrics.ascent;
        canvas.drawText(mDescription, centerX - textWidth / 2F, centerY + textHeight / 2 - metrics.descent, mPaint);
    }

    private String transformDes2Vertical() {
        char[] charArray = mDescription.toCharArray();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < charArray.length - 1; i++) {
            sb.append(charArray[i]).append("\n");
        }
        sb.append(charArray[charArray.length - 1]);
        return sb.toString();
    }

    private @ColorInt int mapColor() {
        if (mIsDefect) {
            // 红色
            return Color.parseColor("#AAFF0000");
        } else if (mIsTarget) {
            // 蓝色
            return Color.parseColor("#037BFF");
        } else if (mIsDaoxian) {
            // 黄色
            return Color.parseColor("#88FFB51D");
        } else if (mIsTowerDevice) {
            // 紫色
            return Color.parseColor("#6221BF");
        } else if (mIsTargetTower) {
            //青蓝色
            return Color.parseColor("#ff00d8ff");
        }
        // 绿色
        return Color.parseColor("#8800FF00");
    }

    private boolean paramValid() {
        return (mIsTarget != null && mIsDefect != null && !TextUtils.isEmpty(mDescription));
    }
}