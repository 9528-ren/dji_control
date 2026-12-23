package com.airia.drone.ui.adapter;

import android.graphics.Rect;
import android.view.View;

import androidx.recyclerview.widget.RecyclerView;

/**
 * @ClassName GridSpacingItemDecoration
 * @Description RecyclerView 网格布局间隔
 * @Author marydeng
 * @Date 2023/6/26 11:03
 * @Version 1.0
 */
public class GridSpacingItemDecoration extends RecyclerView.ItemDecoration {
    private int horizontalSpacing;
    private int verticalSpacing;

    public GridSpacingItemDecoration(int horizontalSpacing, int verticalSpacing) {
        this.horizontalSpacing = horizontalSpacing;
        this.verticalSpacing = verticalSpacing;
    }

    @Override
    public void getItemOffsets(Rect outRect, View view, RecyclerView parent, RecyclerView.State state) {
        outRect.right = horizontalSpacing;
        outRect.bottom = verticalSpacing;
    }
}
