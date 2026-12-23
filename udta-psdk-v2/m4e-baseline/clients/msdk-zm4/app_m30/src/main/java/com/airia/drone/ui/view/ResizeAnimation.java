package com.airia.drone.ui.view;

import android.view.View;
import android.view.animation.Animation;
import android.view.animation.Transformation;

import androidx.constraintlayout.widget.ConstraintLayout;

public class ResizeAnimation extends Animation {

    public static final int DURATION = 300;

    private View view;
    private int toHeight;
    private int fromHeight;
    private int toWidth;
    private int fromWidth;

    public ResizeAnimation(View v, int fromWidth, int fromHeight, int toWidth, int toHeight) {
        this.toHeight = toHeight;
        this.toWidth = toWidth;
        this.fromHeight = fromHeight;
        this.fromWidth = fromWidth;
        view = v;
        setDuration(DURATION);
    }

    @Override
    protected void applyTransformation(float interpolatedTime, Transformation t) {
        float height = (toHeight - fromHeight) * interpolatedTime + fromHeight;
        float width = (toWidth - fromWidth) * interpolatedTime + fromWidth;
        ConstraintLayout.LayoutParams p = (ConstraintLayout.LayoutParams) view.getLayoutParams();
        p.height = (int) height;
        p.width = (int) width;
        if (toHeight < fromHeight) {
            p.endToEnd = ConstraintLayout.LayoutParams.PARENT_ID;
            p.bottomToBottom = ConstraintLayout.LayoutParams.PARENT_ID;
        }
        view.setLayoutParams(p);
        view.requestLayout();
    }
}
