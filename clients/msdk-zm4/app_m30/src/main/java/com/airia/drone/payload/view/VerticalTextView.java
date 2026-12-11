package com.airia.drone.payload.view;

import android.content.Context;
import android.graphics.Canvas;
import android.text.TextPaint;
import android.util.AttributeSet;
import android.widget.TextView;

public class VerticalTextView extends TextView {
    // 构造方法，支持布局文件和代码创建
    public VerticalTextView(Context context) {
        super(context);
    }

    public VerticalTextView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public VerticalTextView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        TextPaint paint = getPaint();
        paint.setColor(getCurrentTextColor());
        paint.drawableState = getDrawableState();
        
        // 获取文字内容
        String text = getText().toString();
        // 获取文字大小和行高
        float textSize = getTextSize();
        float lineSpace = getLineSpacingExtra(); // 行间距
        
        // 起始绘制坐标（可根据需要调整）
        float x = getPaddingLeft();
        float y = getPaddingTop() + textSize;

        // 逐字绘制，实现竖排
        for (int i = 0; i < text.length(); i++) {
            String c = String.valueOf(text.charAt(i));
            canvas.drawText(c, x, y, paint);
            // 每绘制一个字，y坐标向下移动（文字大小 + 行间距）
            y += textSize + lineSpace;
        }
    }

    // 重写测量方法，适配竖排后的尺寸
    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        // 获取文字内容
        String text = getText().toString();
        // 计算竖排后的宽度和高度
        int width = (int) getTextSize() + getPaddingLeft() + getPaddingRight();
        int height = (int) (text.length() * (getTextSize() + getLineSpacingExtra())) 
                + getPaddingTop() + getPaddingBottom();
        // 设置测量后的尺寸
        setMeasuredDimension(width, height);
    }
}
