package com.airia.drone.ui.dialog;

/*
 *  描述：    自定义Dialog
 */

import android.app.Dialog;
import android.content.Context;
import android.content.res.Resources;
import android.graphics.Point;
import android.os.Build;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;

import com.airia.drone.application.App;
import com.tencent.mars.xlog.Log;

public class CustomDialog extends Dialog {
    private static final int sScreenWidth;
    private static final int sScreenHeight;
    private static final int sScreenRealHeight;
    private int width, height, gravity, x, y;
    private Window window;

    static {
        Resources res = App.getInstance().getApplication().getResources();
        DisplayMetrics displayMetrics = res.getDisplayMetrics();
        sScreenWidth = displayMetrics.widthPixels;
        sScreenHeight = displayMetrics.heightPixels;
        WindowManager wm = (WindowManager) App.getInstance().getApplication().getSystemService(Context.WINDOW_SERVICE);
        Point point = new Point();
        wm.getDefaultDisplay().getRealSize(point);
        sScreenRealHeight = point.y;
    }

    public static int ratioOfWidth(float ratio) {
        return (int) (sScreenWidth * ratio);
    }

    public static int ratioOfHeight(float ratio) {
        return (int) (sScreenHeight * ratio);
    }

    public static int ratioOfRealHeight(float ratio) {
        return (int) (sScreenRealHeight * ratio);
    }

    public CustomDialog(Context context, int layout, int style) {
        this(context, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT, layout, style, Gravity.CENTER, -1, -1);
    }

    //定义模板2
    public CustomDialog(Context context, int layout, int style, int gravity) {
        this(context, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT, layout, style, gravity, -1, -1);
    }

    public CustomDialog(Context context, int width, int height, int layout, int style) {
        this(context, width, height, layout, style, Gravity.CENTER, -1, -1);
    }

    public CustomDialog(Context context, int width, int height, int layout, int style, int gravity) {
        this(context, width, height, layout, style, gravity, -1, -1);
    }

    //定义模板1
    public CustomDialog(Context context, int layout, int style, float x, float y) {
        this(context, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT, layout, style, Gravity.CENTER, x, y);
    }

    //定义模板2
    public CustomDialog(Context context, int layout, int style, int gravity, float x, float y) {
        this(context, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT, layout, style, gravity, x, y);
    }

    public CustomDialog(Context context, int width, int height, int layout, int style, float x, float y) {
        this(context, width, height, layout, style, Gravity.CENTER, x, y);
    }

    //定义属性
    public CustomDialog(Context context, int width, int height, int layout, int style, int gravity, float x, float y) {
        super(context, style);

        //设置属性
        setContentView(layout);

        window = getWindow();
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                if (window != null) {
                    window.getDecorView().setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        if (window != null) {
            WindowManager.LayoutParams layoutParams = window.getAttributes();
            layoutParams.width = width;
            layoutParams.height = height;
            layoutParams.gravity = gravity;
            if (x > 0) {
                layoutParams.x = (int) x;
            }
            if (y > 0) {
                layoutParams.y = (int) y;
            }
            window.setAttributes(layoutParams);
        }
        this.width = width;
        this.height = height;
        this.x = (int) x;
        this.y = (int) y;
        this.gravity = gravity;
        Log.i("CustomDialog", "width:" + width + "height:" + height + "x:" + x + "y:" + y);

    }

    /**
     * focusNotAle和 handleHideNavigation用来处理全屏dialog的显示
     * dialog的高度如果上方有margin则用sScreenRealHeight-margin；如果全屏则可以用WindowManager.LayoutParams.MATCH_PARENT
     * 调用方式如下
     * @Override public void show() {
     * focusNotAle();
     * super.show();
     * handleHideNavigation();
     * }
     */
    public void focusNotAle() {
        window.setFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
    }

    public void handleHideNavigation() {
        if (window != null) {
            WindowManager.LayoutParams params = window.getAttributes();
            fullScreenImmersive(window.getDecorView());
            window.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
            params.height = height;
            params.y = y;
            window.setAttributes(params);
        }
    }

    private void fullScreenImmersive(View view) {
        int uiOptions = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_FULLSCREEN;
        view.setSystemUiVisibility(uiOptions);
    }
}
