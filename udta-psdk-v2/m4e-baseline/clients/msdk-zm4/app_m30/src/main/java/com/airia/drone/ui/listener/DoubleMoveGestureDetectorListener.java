package com.airia.drone.ui.listener;

import android.util.Log;
import android.view.GestureDetector;
import android.view.MotionEvent;

/**
 * @ClassName DoubleMoveGestureDetectorListener
 * @Description TODO
 * @Date 2024/6/6 19:54
 */
public class DoubleMoveGestureDetectorListener extends GestureDetector.SimpleOnGestureListener {

    private static final String TAG = "DoubleMoveGestureDetectorListener";

    @Override
    public boolean onDoubleTapEvent(MotionEvent e) {
        Log.i(TAG,"onDoubleTapEvent"+e);
        return super.onDoubleTapEvent(e);
    }
}
