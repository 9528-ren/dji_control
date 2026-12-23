package com.airia.drone.openGL;


import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.opengl.GLSurfaceView;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;

import com.airia.drone.R;
import com.airia.drone.payload.core.DynamicFloatArray;
import com.tencent.mars.xlog.Log;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public class PcGLSurfaceView extends GLSurfaceView implements ScaleGestureDetector.OnScaleGestureListener {
    private static final String TAG = "MyGLSurfaceView";
    public static final int SCALE_MODE_INVALID = -1;
    public static final int SCALE_MODE_NONE = 0;
    public static final int SCALE_MODE_SMALL = 1;
    public static final int SCALE_MODE_LARGE = 2;

    private final float TOUCH_SCALE_FACTOR = 0.3f;

    private float mPreviousY;
    private float mPreviousX;
    private int mXAngle;
    private int mYAngle;
    private float mTotalXTrans;
    private float mTotalYTrans;

    private PcGLRender mGLRender;

    private int mRatioWidth = 0;
    private int mRatioHeight = 0;

    private ScaleGestureDetector mScaleGestureDetector;
    private float mPreScale = 1.0f;
    private float mCurScale = 1.0f;
    private long mLastMultiTouchTime;

    public PcGLSurfaceView(Context context) {
        this(context, (AttributeSet) null);
    }

    public PcGLSurfaceView(Context context, AttributeSet attrs) {
        super(context, attrs);
        this.setEGLContextClientVersion(3);
        mGLRender = new PcGLRender(this);
        /*If no setEGLConfigChooser method is called,
        then by default the view will choose an RGB_888 surface with a depth buffer depth of at least 16 bits.*/
        setEGLConfigChooser(8, 8, 8, 8, 16, 0);
        getHolder().setFormat(PixelFormat.TRANSLUCENT);
        setZOrderOnTop(true);
        setRenderer(mGLRender);
        setRenderMode(RENDERMODE_WHEN_DIRTY);
        setPreserveEGLContextOnPause(true);
        mScaleGestureDetector = new ScaleGestureDetector(context, this);
    }

    public PcGLSurfaceView(Context context, AttributeSet attrs, int defStyleAttr) {
        this(context,attrs);
    }

    private int mScaleMode = SCALE_MODE_INVALID;

    public boolean setScaleMode(int scaleMode) { 
        if (getWidth() < 1 || getHeight() < 1) {
            return false;
        }
        mScaleMode = scaleMode;

        setPivotX(0);
        setPivotY(getHeight());

        switch (scaleMode) {
            case SCALE_MODE_NONE:
                setTranslationX(-getWidth() * 2);
                break;
            case SCALE_MODE_SMALL:
                setScaleX(1.0F);
                setScaleY(1.0F);

                setTranslationX(0);
                setTranslationY(0);
                setBackgroundColor(Color.parseColor("#B2242424"));
                break;
            case SCALE_MODE_LARGE:
                setScaleX(2.5F);
                setScaleY(1.5F);
                setTranslationX((getScreenWidth() / 2) - (getWidth()*2.5f / 2f));
                Log.i(TAG, "setScaleMode: SCALE_MODE_LARGE getY():" + getY()+", getTranslationY():" + getTranslationY()+",(getScreenHeight() / 2):" + (getScreenHeight() / 2)+",(getHeight()*1.5f / 2):" + (getHeight()*1.5f / 2));
                setTranslationY((getScreenHeight() / 2) - (getHeight()*1.5f / 2)-getY()+150);
                setBackgroundColor(Color.parseColor("#B2242424"));
                break;
            default:
                break;
        }
        return true;
    }

    public int getScaleMode() {
        return mScaleMode;
    }

    /**
     * 获取屏幕宽度
     * @return 屏幕宽度（像素）
     */
    public int getScreenWidth() {
        return getContext().getResources().getDisplayMetrics().widthPixels;
    }

    /**
     * 获取屏幕高度
     * @return 屏幕高度（像素）
     */
    public int getScreenHeight() {
        return getContext().getResources().getDisplayMetrics().heightPixels;
    }

    public void clear() {
        mGLRender.clear();
    }

    public void addPointCloudData(float[] xyz, float[] rgb) {
        mGLRender.addPointCloudData(xyz, rgb);
    }

    public void addPointCloudData(DynamicFloatArray xyz, DynamicFloatArray rgb) {
        mGLRender.addPointCloudData(xyz, rgb);
    }

    public void setPcFilePath(String path) {
        mGLRender.setPcFilePath(path);
    }

    @Override
    protected void onAttachedToWindow() {
        mGLRender.init();
        super.onAttachedToWindow();
    }

    @Override
    protected void onDetachedFromWindow() {
        mGLRender.unInit();
        super.onDetachedFromWindow();
    }

    private boolean mFixFov;

    public void setFixFov(boolean fixFov) {
        mFixFov = fixFov;
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (mFixFov) {
            return false;
        }
        return super.dispatchTouchEvent(event);
    } 

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getPointerCount() == 1) {
//            consumeTouchEvent(e);
            final int action = e.getActionMasked();
            float x = e.getX();
            float y = e.getY();

            switch (action) {
                case MotionEvent.ACTION_MOVE:
                    // 仅当没有缩放操作且单点触控时处理旋转
                    if (System.currentTimeMillis() - mLastMultiTouchTime < 200) {
                        return true;
                    }
                    if (!mScaleGestureDetector.isInProgress()) {
                        float dy = y - mPreviousY;
                        float dx = x - mPreviousX;
                        if (Math.abs(dx) < 1) {
                            dx = 0;
                        }
                        if (Math.abs(dy) < 1) {
                            dy = 0;
                        }
                        mTotalXTrans += dx;
                        mTotalYTrans += dy;
                        //                        mYAngle += dx * TOUCH_SCALE_FACTOR;
                        //                        mXAngle += dy * TOUCH_SCALE_FACTOR;
                        mYAngle = (int) (mTotalXTrans * TOUCH_SCALE_FACTOR);
                        mXAngle = (int) (mTotalYTrans * TOUCH_SCALE_FACTOR);

                        mGLRender.updateTransformMatrix(-mXAngle, mYAngle, mCurScale, mCurScale);
                        requestRender();
                    }
                    break;
            }
            mPreviousY = y;
            mPreviousX = x;
        } else {
            mScaleGestureDetector.onTouchEvent(e);
        }

        return true;
    }

/*    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int height = MeasureSpec.getSize(heightMeasureSpec);

        if (0 == mRatioWidth || 0 == mRatioHeight) {
            setMeasuredDimension(width, height);
        } else {
            if (width < height * mRatioWidth / mRatioHeight) {
                setMeasuredDimension(width, width * mRatioHeight / mRatioWidth);
            } else {
                setMeasuredDimension(height * mRatioWidth / mRatioHeight, height);
            }
        }
    }

    public void setAspectRatio(int width, int height) {
        Log.d(TAG, "setAspectRatio() called with: width = [" + width + "], height = [" + height + "]");
        if (width < 0 || height < 0) {
            throw new IllegalArgumentException("Size cannot be negative.");
        }

        mRatioWidth = width;
        mRatioHeight = height;
        requestLayout();
    }*/

//    public MyGLRender getGLRender() {
//        return mGLRender;
//    }

    @Override
    public boolean onScale(ScaleGestureDetector detector) {
        float scaleFactor = detector.getScaleFactor();
        mCurScale *= scaleFactor;
        mCurScale = Math.max(0.3f, Math.min(mCurScale, 15.0f));

        mGLRender.updateTransformMatrix(-mXAngle, mYAngle, mCurScale, mCurScale);
        requestRender();
        return true;
    }

    @Override
    public boolean onScaleBegin(ScaleGestureDetector detector) {
        return true;
    }

    @Override
    public void onScaleEnd(ScaleGestureDetector detector) {
        mPreScale = mCurScale;
        mLastMultiTouchTime = System.currentTimeMillis();
    }

    /*public void consumeTouchEvent(MotionEvent e) {
        dealClickEvent(e);
        float touchX = -1, touchY = -1;
        switch (e.getAction()) {
            case MotionEvent.ACTION_MOVE:
                touchX = e.getX();
                touchY = e.getY();
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                touchX = -1;
                touchY = -1;
                break;
            default:
                break;
        }

        //滑动、触摸
        mGLRender.setTouchLoc(touchX, touchY);
        requestRender();

        //点击
        switch (e.getAction()) {
            case MotionEvent.ACTION_MOVE:
                //touchX = e.getX();
                //touchY = e.getY();
                break;
            case MotionEvent.ACTION_UP:
                break;
            case MotionEvent.ACTION_CANCEL:
                break;
            default:
                break;
        }
    }*/

/*    public void dealClickEvent(MotionEvent e) {
        float touchX = -1, touchY = -1;
        touchX = e.getX();
        touchY = e.getY();
        mGLRender.setTouchLoc(touchX, touchY);
    }*/
}
