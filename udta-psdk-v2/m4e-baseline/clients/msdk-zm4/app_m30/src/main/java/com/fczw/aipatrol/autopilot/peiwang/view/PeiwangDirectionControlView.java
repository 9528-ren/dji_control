package com.fczw.aipatrol.autopilot.peiwang.view;

import android.content.Context;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fczw.aipatrol.autopilot.peiwang.PeiWangNavHandler;
import com.fczw.aipatrol.util.DegreeConvertUtil;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import dji.v5.ux.core.util.DisplayUtil;

public class PeiwangDirectionControlView extends FrameLayout {

    private final int ITEM_VIEW_WIDTH = (int) DisplayUtil.dipToPx(getContext(), 80F);
    private final int ITEM_VIEW_HEIGHT = (int) DisplayUtil.dipToPx(getContext(), 200F);

    public PeiwangDirectionControlView(@NonNull Context context) {
        super(context);
        init();
    }

    public PeiwangDirectionControlView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public PeiwangDirectionControlView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {

    }

    public void clearDirection() {
        clearRunnalbe();
        removeAllViews();
    }

    /**
     * @param preferDirectionList slop degree坐标系
     * @param autoHide
     */
    // slop degree坐标系：
    // 1. 水平向右为 0 度，水平向左为 180/-180 度（上方为正，下方为负）；
    public void showAllDirection(@Nullable List<Double> preferDirectionList, boolean autoHide) {
        if (getWidth() == 0 || getHeight() == 0) {
            return;
        }
        removeAllViews();

        List<Double> directionList = buildDirectionList(preferDirectionList);
        showTowerDirection(preferDirectionList, directionList, autoHide);
    }

    private @NonNull List<Double> buildDirectionList(@Nullable List<Double> preferDirectionList) {
        List<Double> defList = Arrays.asList(0.0, 45.0, 90.0, 135.0, 180.0, -135.0, -90.0, -45.0);
        if (preferDirectionList == null || preferDirectionList.size() == 0) {
            return defList;
        }
        // 1. 添加所有必须角度，如果必须角度里面有靠近的，则移除；
        List<Double> resultList = new ArrayList<>();
        for (Double item : defList) {
            if (directionInArray(item, preferDirectionList, 10) == -1) {
                resultList.add(item);
            }
        }

        return resultList;
    }

    public void showTowerDirection(@Nullable List<Double> preferDirectionList, @NonNull List<Double> directionList, boolean autoHide) {
        if (getWidth() == 0 || getHeight() == 0) {
            return;
        }
        removeAllViews();

        int width = getWidth();
        int height = getHeight();
        for (double item : directionList) {
            showItem(item, true, false, width, height);
        }
        if (preferDirectionList != null) {
            for (double item : preferDirectionList) {
                showItem(item, true, true, width, height);
            }
        }

        clearRunnalbe();
        if (autoHide) {
            postDelayed(mHideRunnable, 3800);
        }
    }

    private int directionInArray(double direction, @NonNull List<Double> array, int tolerance) {
        for (int i = 0;i < array.size();i++) {
            double item = array.get(i);
            double diff = Math.abs(item - direction);
            if (diff < tolerance || Math.abs(diff - 360) < tolerance) {
                return i;
            }
        }
        return -1;
    }

    private void showItem(double item, boolean canEdit, boolean prefer, int width, int height) {
        if (Math.abs(item) < 181 && prefer) {
            int marginBottom = (int) DisplayUtil.dipToPx(getContext(), 80F);
            LayoutParams params = new LayoutParams(ITEM_VIEW_WIDTH, ITEM_VIEW_HEIGHT - marginBottom);
            params.leftMargin = width / 2 - ITEM_VIEW_WIDTH / 2;
            params.topMargin = height / 2 - ITEM_VIEW_HEIGHT;
            params.gravity = Gravity.NO_GRAVITY;
            View view = buildItem(DegreeConvertUtil.slopDegree2ViewDegree((float) item), canEdit, prefer);
            view.setPivotX(ITEM_VIEW_WIDTH / 2);
            view.setPivotY(ITEM_VIEW_HEIGHT);
            view.setTag(item);
            view.setOnClickListener(v -> {
                Double tag = (Double) v.getTag();
                if (tag != null) {
                    PeiWangNavHandler.getInstance().handleManualTargetSlopDegree(tag);

                    clearDirection();
                }
            });
            addView(view, params);
        }
    }

    @Override
    protected void onVisibilityChanged(@NonNull View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility != View.VISIBLE) {
            clearRunnalbe();
        }
    }

    private void clearRunnalbe() {
        removeCallbacks(mHideRunnable);
    }

    private Runnable mHideRunnable = () -> {
        clearDirection();
    };

    private View buildItem(double direction, boolean canEdit, boolean prefer) {
        PeiwangDirectionItemView item = new PeiwangDirectionItemView(getContext());
        item.setDirection((float) direction);
        if (canEdit) {

        } else {
            item.setEnabled(false);
        }
        return item;
    }
}
