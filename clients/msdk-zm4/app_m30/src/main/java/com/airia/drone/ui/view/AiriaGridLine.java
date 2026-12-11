//package com.airia.drone.ui.view;
//
//import android.content.Context;
//import android.graphics.Canvas;
//import android.graphics.Paint;
//import android.util.AttributeSet;
//
//import com.airia.drone.core.AiriaAircraft;
//
//import dji.common.bus.UXSDKEventBus;
//import dji.keysdk.DJIKey;
//import dji.thirdparty.rx.android.schedulers.AndroidSchedulers;
//import dji.thirdparty.rx.functions.Action1;
//import dji.thirdparty.rx.subscriptions.CompositeSubscription;
//import dji.ux.R.color;
//import dji.ux.base.SimpleFrameLayoutWidget;
//import dji.ux.internal.Events.GridOverlayEvent;
//import dji.ux.widget.FPVOverlayWidget;
//
//public class AiriaGridLine extends SimpleFrameLayoutWidget implements Action1<GridOverlayEvent> {
//    private static final int DISABLED = 0;
//    private static final int NUM_LINES = 4;
//    private static final int LINE_WIDTH = 1;
//
//    private int rowsCount = 8, columnCount = 12;
//    private Paint paint;
//    private FPVOverlayWidget.GridOverlayType type;
//    private int gridWidth;
//    private int gridHeight;
//    private CompositeSubscription subscription;
//
//    public AiriaGridLine(Context var1) {
//        this(var1, (AttributeSet) null, 0);
//    }
//
//    public AiriaGridLine(Context var1, AttributeSet var2) {
//        this(var1, var2, 0);
//    }
//
//    public AiriaGridLine(Context var1, AttributeSet var2, int var3) {
//        super(var1, var2, var3);
//        this.type = FPVOverlayWidget.GridOverlayType.NONE;
//        this.gridHeight = 0;
//        this.gridWidth = 0;
//        this.setVisibility(GONE);
//    }
//
//    public void setType(FPVOverlayWidget.GridOverlayType var1) {
//        if (this.type != var1) {
//            this.type = var1;
//            if (var1 == FPVOverlayWidget.GridOverlayType.NONE) {
//                this.setVisibility(GONE);
//            } else {
//                this.setVisibility(VISIBLE);
//            }
//
//            this.invalidate();
//        }
//
//    }
//
//    public FPVOverlayWidget.GridOverlayType getType() {
//        return this.type;
//    }
//
//    public void adjustAspectRatio(int var1, int var2) {
//        if (var1 > 0 && var2 > 0) {
//            this.gridWidth = var1;
//            this.gridHeight = var2;
//        } else {
//            this.gridWidth = 0;
//            this.gridHeight = 0;
//        }
//        if (AiriaAircraft.getUseLens(false) >= 0) {
//            rowsCount = 15;
//            columnCount = 15;
//        }
//        this.invalidate();
//    }
//
//    @Override
//    public void initView(Context var1, AttributeSet var2, int var3) {
//        if (!this.isInEditMode()) {
//            this.setWillNotDraw(false);
//            this.paint = new Paint();
//            this.paint.setAntiAlias(true);
//            this.paint.setColor(this.getResources().getColor(color.grid_line));
//            this.paint.setStrokeWidth(1.0F);
//        }
//    }
//
//    @Override
//    protected void onAttachedToWindow() {
//        super.onAttachedToWindow();
//        if (!this.isInEditMode()) {
//            this.subscription = new CompositeSubscription();
//            this.subscription.add(UXSDKEventBus.getInstance().register(GridOverlayEvent.class).observeOn(AndroidSchedulers.mainThread()).subscribe(this));
//        }
//    }
//
//    @Override
//    protected void onDetachedFromWindow() {
//        CompositeSubscription var1;
//        if ((var1 = this.subscription) != null && !var1.isUnsubscribed()) {
//            this.subscription.unsubscribe();
//        }
//
//        super.onDetachedFromWindow();
//    }
//
//
//    @Override
//    protected void onDraw(Canvas var1) {
//        if (this.gridHeight != 0 && this.gridWidth != 0) {
//            float var10000 = (float) this.getMeasuredWidth();
//            float var2 = (float) this.getMeasuredHeight() - 1.0F;
//            float var3;
//            int var4;
//            if ((var4 = (int) (((var3 = var10000 - 1.0F) - (float) this.gridWidth) / 2.0F)) < 0) {
//                var4 = 0;
//            }
//
//            int var5;
//            if ((var5 = (int) ((var2 - (float) this.gridHeight) / 2.0F)) < 0) {
//                var5 = 0;
//            }
//
//            if (this.type != FPVOverlayWidget.GridOverlayType.NONE) {
//                float var10;
//                float var6 = ((var10 = var2 - (var2 = (float) var5)) - var2) / rowsCount;
//
//                float var7;
//                for (var7 = var2; var7 <= var10; var7 += var6) {
//                    float var8;
//                    var1.drawLine(var8 = (float) var4, var7, var3 - var8, var7, this.paint);
//                }
//
//                float var9;
//                var6 = ((var9 = var3 - (var3 = (float) var4)) - var3) / columnCount;
//
//                for (var7 = var3; var7 <= var9; var7 += var6) {
//                    var1.drawLine(var7, var2, var7, var10, this.paint);
//                }
//
//                if (this.type == FPVOverlayWidget.GridOverlayType.PARALLEL_DIAGONAL) {
//                    var1.drawLine(var3, var2, var9, var10, this.paint);
//                    var1.drawLine(var3, var10, var9, var2, this.paint);
//                }
//            }
//
//        }
//    }
//
//
//    @Override
//    public void call(GridOverlayEvent var1) {
//        if (var1.getIndex() == super.keyIndex) {
//            this.setType(var1.getType());
//        }
//
//    }
//
//    @Override
//    public void initKey() {
//    }
//
//    @Override
//    public void transformValue(Object var1, DJIKey var2) {
//    }
//}
//
