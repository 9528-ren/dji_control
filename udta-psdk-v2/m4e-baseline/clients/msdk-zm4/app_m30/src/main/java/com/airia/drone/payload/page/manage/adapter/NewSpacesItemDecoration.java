package com.airia.drone.payload.page.manage.adapter;

import android.graphics.Rect;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

public class NewSpacesItemDecoration extends RecyclerView.ItemDecoration{
    private final int viewWidth;
    private final int spanCount;
    public NewSpacesItemDecoration(int spanCount, int viewWidth) {

        this.viewWidth = viewWidth;
        this.spanCount = spanCount;
    }


    @Override
    public void getItemOffsets(@NonNull Rect outRect, @NonNull View view, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
        int position = parent.getChildAdapterPosition(view);
        int column = position / spanCount;
        int width = parent.getWidth() / spanCount;
        int spacing = (width - viewWidth) / 2;

        int itemCount = parent.getAdapter().getItemCount() -1 ;
        int last = itemCount / spanCount;

        if (spacing > 0) {
            outRect.left = spacing;
            outRect.top = spacing;

            if (column == last) {
                outRect.bottom = spacing;
            }

        }
    }
}
