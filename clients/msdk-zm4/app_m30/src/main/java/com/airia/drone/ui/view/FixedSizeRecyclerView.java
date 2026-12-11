package com.airia.drone.ui.view;

import android.content.Context;
import android.util.AttributeSet;

import androidx.recyclerview.widget.RecyclerView;

public class FixedSizeRecyclerView extends RecyclerView {
    private int maxHeight = Integer.MAX_VALUE;

    public FixedSizeRecyclerView(Context context) {
        super(context);
    }

    public FixedSizeRecyclerView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public FixedSizeRecyclerView(Context context, AttributeSet attrs, int defStyle) {
        super(context, attrs, defStyle);
    }

    public void setMaxHeight(int height) {
        maxHeight = height;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        heightSpec = MeasureSpec.makeMeasureSpec(Integer.MAX_VALUE >> 2,
                MeasureSpec.AT_MOST);
        super.onMeasure(widthSpec, heightSpec);
    }
}