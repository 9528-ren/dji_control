package com.airia.drone.payload.gl;

import java.util.List;
import android.content.Context;
import android.opengl.GLSurfaceView;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import com.tencent.mars.xlog.Log;

public class PointCloudView extends GLSurfaceView {
    private static final String TAG = "PointCloudView";

    private PointCloudRenderer renderer;
    private ScaleGestureDetector scaleDetector;
    private float lastX, lastY;
    private long lastMultiTouchTime;

    public PointCloudView(Context context) {
        super(context);
        init(context);
    }

    public PointCloudView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    private void init(Context context) {
        setEGLContextClientVersion(3);
        setPreserveEGLContextOnPause(true);
        
        // 初始化缩放手势检测器
        scaleDetector = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector detector) {
                // 缩放因子：<1 缩小，>1 放大
                float scaleFactor = detector.getScaleFactor();
                
                // 限制缩放范围
                scaleFactor = Math.max(0.5f, Math.min(scaleFactor, 2.0f));
                
                // 处理缩放
                renderer.zoom(scaleFactor);
                requestRender();
                return true;
            }

            @Override
            public boolean onScaleBegin(ScaleGestureDetector detector) {
                return true;
            }

            @Override
            public void onScaleEnd(ScaleGestureDetector detector) {
                lastMultiTouchTime = System.currentTimeMillis();
            }
        });
    }

    public void setPointCloud(List<PointCloudParser.Point> points) {
        renderer = new PointCloudRenderer(getContext(), points);
        setRenderer(renderer);
        setRenderMode(GLSurfaceView.RENDERMODE_WHEN_DIRTY);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getPointerCount() == 1) {
            final int action = event.getActionMasked();
            float x = event.getX();
            float y = event.getY();
    
            switch (action) {
                case MotionEvent.ACTION_MOVE:
                    // 仅当没有缩放操作且单点触控时处理旋转
                    if (System.currentTimeMillis() - lastMultiTouchTime < 200) {
                        return true;
                    }
                    if (!scaleDetector.isInProgress()) {
                        float dx = x - lastX;
                        float dy = y - lastY;
                        if (Math.abs(dx) < 1) {
                            dx = 0;
                        }
                        if (Math.abs(dy) < 1) {
                            dy = 0;
                        }
                        renderer.rotate(-dx, dy);
                        requestRender();
                    }
                    break;
            }
            
            lastX = x;
            lastY = y;
        } else {
            scaleDetector.onTouchEvent(event);
        }
        
        return true;
    }
    
    // 设置视图模式
    public void setViewMode(PointCloudRenderer.ViewMode mode) {
        if (renderer != null) {
            renderer.setViewMode(mode);
            requestRender();
        }
    }
    
    // 获取当前视图模式
    public PointCloudRenderer.ViewMode getViewMode() {
        return renderer != null ? renderer.getViewMode() : PointCloudRenderer.ViewMode.FREE;
    }
}