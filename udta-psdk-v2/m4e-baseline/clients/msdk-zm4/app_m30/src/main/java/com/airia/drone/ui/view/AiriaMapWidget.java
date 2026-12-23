package com.airia.drone.ui.view;//package com.airia.drone.ui.view;
//
//import android.animation.ValueAnimator;
//import android.animation.ValueAnimator.AnimatorUpdateListener;
//import android.content.Context;
//import android.content.DialogInterface;
//import android.content.res.Resources;
//import android.graphics.Bitmap;
//import android.graphics.BitmapFactory;
//import android.graphics.drawable.ColorDrawable;
//import android.graphics.drawable.Drawable;
//import android.graphics.drawable.GradientDrawable;
//import android.graphics.drawable.ShapeDrawable;
//import android.os.Bundle;
//import android.os.Handler;
//import android.text.TextUtils;
//import android.util.AttributeSet;
//import android.view.MotionEvent;
//import android.view.View;
//import android.view.ViewGroup;
//import android.view.View.OnClickListener;
//import android.view.View.OnTouchListener;
//import android.view.animation.LinearInterpolator;
//import android.widget.Button;
//import android.widget.ImageView;
//import android.widget.RelativeLayout;
//
//import androidx.annotation.AnyThread;
//import androidx.annotation.ColorInt;
//import androidx.annotation.NonNull;
//import androidx.annotation.StyleRes;
//import androidx.annotation.VisibleForTesting;
//import androidx.appcompat.app.AlertDialog;
//import androidx.appcompat.app.AlertDialog.Builder;
//import androidx.core.graphics.ColorUtils;
//
//import com.airia.drone.R;
//import com.amap.api.maps.model.LatLng;
//import com.dji.mapkit.amap.provider.AMapProvider;
//import com.dji.mapkit.core.Mapkit;
//import com.dji.mapkit.core.MapkitOptions;
//import com.dji.mapkit.core.camera.DJICameraUpdate;
//import com.dji.mapkit.core.camera.DJICameraUpdateFactory;
//import com.dji.mapkit.core.exceptions.MapkitInitializerException;
//import com.dji.mapkit.core.maps.DJIMap;
//import com.dji.mapkit.core.maps.DJIMapViewInternal;
//import com.dji.mapkit.core.maps.DJIMap.OnMarkerClickListener;
//import com.dji.mapkit.core.maps.DJIMapView.OnDJIMapReadyCallback;
//import com.dji.mapkit.core.models.DJIBitmapDescriptor;
//import com.dji.mapkit.core.models.DJIBitmapDescriptorFactory;
//import com.dji.mapkit.core.models.DJICameraPosition;
//import com.dji.mapkit.core.models.DJILatLng;
//import com.dji.mapkit.core.models.DJILatLngBounds;
//import com.dji.mapkit.core.models.annotations.DJICircle;
//import com.dji.mapkit.core.models.annotations.DJICircleOptions;
//import com.dji.mapkit.core.models.annotations.DJIMarker;
//import com.dji.mapkit.core.models.annotations.DJIMarkerOptions;
//import com.dji.mapkit.core.models.annotations.DJIPolygon;
//import com.dji.mapkit.core.models.annotations.DJIPolygonOptions;
//import com.dji.mapkit.core.models.annotations.DJIPolyline;
//import com.dji.mapkit.core.models.annotations.DJIPolylineOptions;
//
//import com.dji.mapkit.mapbox.provider.MapboxProvider;
//
//import dji.common.error.DJIError;
//import dji.common.flightcontroller.flyzone.CustomUnlockZone;
//import dji.common.flightcontroller.flyzone.FlyZoneCategory;
//import dji.common.flightcontroller.flyzone.FlyZoneInformation;
//import dji.common.flightcontroller.flyzone.FlyZoneState;
//import dji.common.flightcontroller.flyzone.FlyZoneType;
//import dji.common.flightcontroller.flyzone.SubFlyZoneInformation;
//import dji.common.flightcontroller.flyzone.SubFlyZoneShape;
//import dji.common.flightcontroller.flyzone.UnlockedZoneGroup;
//import dji.common.flightcontroller.flyzone.FlyZoneState.Callback;
//import dji.common.model.LocationCoordinate2D;
//import dji.common.useraccount.UserAccountState;
//import dji.common.util.CommonCallbacks.CompletionCallback;
//import dji.common.util.CommonCallbacks.CompletionCallbackWith;
//import dji.internal.geofeature.flyforbid.Utils;
//import dji.keysdk.DJIKey;
//import dji.keysdk.FlightControllerKey;
//import dji.keysdk.GimbalKey;
//import dji.keysdk.ProductKey;
//import dji.log.DJILog;
//import dji.sdk.flightcontroller.FlyZoneManager;
//import dji.sdk.sdkmanager.DJISDKManager;
//import dji.sdk.useraccount.UserAccountManager;
//import dji.ux.R.color;
//import dji.ux.R.drawable;
//import dji.ux.R.id;
//import dji.ux.R.layout;
//import dji.ux.R.string;
//import dji.ux.R.style;
//import dji.ux.base.FrameLayoutWidget;
//import dji.ux.d.a;
//import dji.ux.model.base.BaseWidgetAppearances;
//
//import java.text.ParseException;
//import java.text.SimpleDateFormat;
//import java.util.ArrayList;
//import java.util.Date;
//import java.util.HashMap;
//import java.util.HashSet;
//import java.util.Iterator;
//import java.util.List;
//import java.util.Locale;
//import java.util.Map;
//import java.util.Set;
//
//public class AiriaMapWidget extends FrameLayoutWidget implements OnTouchListener, OnClickListener {
//    private static final int FLIGHT_ANIM_DURATION = 130;
//    private static final int ROTATION_ANIM_DURATION = 100;
//    private static final int AIRCRAFT_MARKER_ELEVATION = 7;
//    private static final int GIMBAL_MARKER_ELEVATION = 6;
//    private static final int HOME_MARKER_ELEVATION = 5;
//    private static final int INVALID_COORDINATE = 181;
//    private static final String TAG = "MapWidget";
//    private static final String HOME_MARKER = "homemarker";
//    private static final String AIRCRAFT_MARKER = "aircraftmarker";
//    private static final String GIMBAL_YAW_MARKER = "gimbalyawmarker";
//    private static final String MAP_TYPE_HERE = "here";
//    private static final String MAP_TYPE_GOOGLE = "google";
//    private static final String MAP_TYPE_AMAP = "amap";
//    private static final String MAP_TYPE_MAPBOX = "mapbox";
//    private DJIMap map;
//    private DJIMapViewInternal mapView;
//    private DJIMarker aircraftMarker;
//    private DJIMarker homeMarker;
//    @VisibleForTesting
//    protected DJIMarker gimbalYawMarker;
//    private Bitmap homeBitmap;
//    private float homeIconAnchorX;
//    private float homeIconAnchorY;
//    private boolean isHomeVisible;
//    private Bitmap aircraftBitmap;
//    private Bitmap towerBitmap;
//    private float aircraftIconAnchorX;
//    private float aircraftIconAnchorY;
//    private float aircraftMarkerHeading;
//    private Bitmap gimbalYawBitmap;
//    private boolean isGimbalYawVisible;
//    private OnMarkerClickListener onMarkerClickListener;
//    private DJIPolyline flightPathLine;
//    private DJIPolyline homeLine;
//    private List<DJILatLng> flightPathPoints;
//    private boolean homeDirectionEnabled;
//    @ColorInt
//    private int homeDirectionColor;
//    private float homeDirectionWidth;
//    private boolean flightPathEnabled;
//    @ColorInt
//    private int flightPathColor;
//    private float flightPathWidth;
//    private Map<String, DJICircle> zoneCircleMap;
//    private Map<String, DJIPolygon> zonePolygonMap;
//    private Map<Integer, FlyZoneInformation> flyZoneMarkerInformationMap;
//    private Map<String, DJIMarker> flyZoneLockedMarkerMap;
//    private Map<String, DJIMarker> flyZoneUnlockedMarkerMap;
//    private boolean isFlyZoneUnlockingEnabled;
//    private DJIBitmapDescriptor selfUnlockedImg;
//    private float selfUnlockedImgXAnchor;
//    private float selfUnlockedImgYAnchor;
//    @ColorInt
//    private int selfUnlockColor;
//    private int selfUnlockAlpha;
//    private DJIBitmapDescriptor selfLockedImg;
//    private float selfLockedImgXAnchor;
//    private float selfLockedImgYAnchor;
//    private boolean queryingFlyZones;
//    private boolean flyZoneManagerInitialized;
//    private AlertDialog alertDialog;
//    private Set<FlyZoneCategory> visibleFlyZoneSet;
//    private Map<FlyZoneCategory, Integer> flyZoneColorMap;
//    private Map<FlyZoneCategory, Integer> flyZoneAlphaMap;
//    private float flyZoneBorderWidth;
//    @ColorInt
//    private int maximumHeightColor;
//    private int maximumHeightAlpha;
//    private boolean customUnlockZonesVisibility;
//    private String flightControllerSerialNumber;
//    private DJIBitmapDescriptor customUnlockEnabledImg;
//    private float customUnlockImgEnabledXAnchor;
//    private float customUnlockImgEnabledYAnchor;
//    private DJIBitmapDescriptor customUnlockSentToAircraftImg;
//    private float customUnlockSentToAircraftImgXAnchor;
//    private float customUnlockSentToAircraftImgYAnchor;
//    private Map<Integer, CustomUnlockZone> customUnlockZonesOnAircraft;
//    private Set<DJIMarker> customUnlockMarkersSet;
//    private Set<DJICircle> customUnlockCircleSet;
//    @ColorInt
//    private int customUnlockColor;
//    private int customUnlockColorAlpha;
//    @ColorInt
//    private int customUnlockSentToAircraftColor;
//    private int customUnlockSentToAircraftColorAlpha;
//    @ColorInt
//    private int customUnlockEnabledColor;
//    private int customUnlockEnabledColorAlpha;
//    @StyleRes
//    private int alertDialogTheme;
//    private AiriaMapWidget.MapCenterLock mapCenterLockMode;
//    private int centerRefreshCounter;
//    private boolean isAutoFrameMapBounds;
//    private boolean isTouching;
//    private DJIKey aircraftLatitudeKey;
//    private DJIKey aircraftLongitudeKey;
//    private DJIKey aircraftHeadingKey;
//    private DJIKey homeLatitudeKey;
//    private DJIKey homeLongitudeKey;
//    private DJIKey gimbalYawKey;
//    private DJIKey connectionKey;
//    private DJIKey flightControllerSerialNumberKey;
//    private double aircraftLat;
//    private double aircraftLng;
//    private float aircraftHeading;
//    private double homeLat;
//    private double homeLng;
//    private float gimbalHeading;
//    private boolean isFlyZoneLegendVisible;
//    private RelativeLayout legendRelativeLayout;
//    private ImageView warningLegend;
//    private ImageView enhancedWarningLegend;
//    private ImageView authorizedLegend;
//    private ImageView restrictedLegend;
//    private ImageView selfUnlockLegend;
//    private ImageView customUnlockLegend;
//    private ImageView customUnlockOnAircraftLegend;
//    private ImageView customUnlockEnabledLegend;
//    private boolean isLoginIndicatorVisible;
//    private Button buttonLogin;
//
//    public AiriaMapWidget(Context var1) {
//        this(var1, (AttributeSet) null, 0);
//    }
//
//    public AiriaMapWidget(Context var1, AttributeSet var2) {
//        this(var1, var2, 0);
//    }
//
//    public AiriaMapWidget(Context var1, AttributeSet var2, int var3) {
//        super(var1, var2, var3);
//        this.homeIconAnchorX = 0.5F;
//        this.homeIconAnchorY = 0.5F;
//        this.isHomeVisible = true;
//        this.aircraftIconAnchorX = 0.5F;
//        this.aircraftIconAnchorY = 0.5F;
//        this.isGimbalYawVisible = true;
//        this.flightPathPoints = new ArrayList();
//        this.homeDirectionEnabled = true;
//        this.homeDirectionColor = -16711936;
//        this.homeDirectionWidth = 5.0F;
//        this.flightPathEnabled = true;
//        this.flightPathColor = -1;
//        this.flightPathWidth = 5.0F;
//        this.zoneCircleMap = new HashMap();
//        this.zonePolygonMap = new HashMap();
//        this.flyZoneMarkerInformationMap = new HashMap();
//        this.flyZoneLockedMarkerMap = new HashMap();
//        this.flyZoneUnlockedMarkerMap = new HashMap();
//        this.isFlyZoneUnlockingEnabled = true;
//        this.selfUnlockedImgXAnchor = 0.5F;
//        this.selfUnlockedImgYAnchor = 0.5F;
//        this.selfUnlockAlpha = 26;
//        this.selfLockedImgXAnchor = 0.5F;
//        this.selfLockedImgYAnchor = 0.5F;
//        this.queryingFlyZones = false;
//        this.flyZoneManagerInitialized = false;
//        this.flyZoneBorderWidth = 5.0F;
//        this.maximumHeightAlpha = 26;
//        this.customUnlockZonesVisibility = false;
//        this.customUnlockImgEnabledXAnchor = 0.5F;
//        this.customUnlockImgEnabledYAnchor = 0.5F;
//        this.customUnlockSentToAircraftImgXAnchor = 0.5F;
//        this.customUnlockSentToAircraftImgYAnchor = 0.5F;
//        this.customUnlockZonesOnAircraft = new HashMap();
//        this.customUnlockMarkersSet = new HashSet();
//        this.customUnlockCircleSet = new HashSet();
//        this.customUnlockColorAlpha = 26;
//        this.customUnlockSentToAircraftColorAlpha = 26;
//        this.customUnlockEnabledColorAlpha = 26;
//        this.alertDialogTheme = style.MapWidgetTheme;
//        this.mapCenterLockMode = AiriaMapWidget.MapCenterLock.AIRCRAFT;
//        this.centerRefreshCounter = 201;
//        this.isAutoFrameMapBounds = false;
//        this.isTouching = false;
//        this.aircraftLat = 181.0D;
//        this.aircraftLng = 181.0D;
//        this.homeLat = 181.0D;
//        this.homeLng = 181.0D;
//        this.gimbalHeading = 0.0F;
//        this.isFlyZoneLegendVisible = false;
//        this.isLoginIndicatorVisible = false;
//    }
//
//    private void initUserLoginStatus() {
//        this.buttonLogin = (Button) this.findViewById(id.button_user_log_in);
//        this.buttonLogin.setOnClickListener(this);
//    }
//
//    private void initLegend() {
//        this.legendRelativeLayout = (RelativeLayout) this.findViewById(id.legend_relativeLayout);
//        this.warningLegend = (ImageView) this.findViewById(id.image_legend_warning_zone);
//        this.enhancedWarningLegend = (ImageView) this.findViewById(id.image_legend_enhanced_warning_zone);
//        this.authorizedLegend = (ImageView) this.findViewById(id.image_legend_authorized_zone);
//        this.restrictedLegend = (ImageView) this.findViewById(id.image_legend_restricted_zone);
//        this.selfUnlockLegend = (ImageView) this.findViewById(id.image_legend_self_unlock_zone);
//        this.customUnlockLegend = (ImageView) this.findViewById(id.image_legend_custom_unlock_zone);
//        this.customUnlockOnAircraftLegend = (ImageView) this.findViewById(id.image_legend_custom_unlock_aircraft_zone);
//        this.customUnlockEnabledLegend = (ImageView) this.findViewById(id.image_legend_custom_unlock_enabled_zone);
//    }
//
//    private Map<String, DJIMarker> towerMaps = new HashMap<>();
//    private int towerFirstIndex = 8;
//
//    public void addTower(String name, DJILatLng location) {
//        removeTower(name);
//        String[] x = name.split("_");
//        if (x.length < 2) {
//            return;
//        }
//        DJIMarkerOptions var2 = (new DJIMarkerOptions()).position(location).icon(DJIBitmapDescriptorFactory.fromBitmap(this.towerBitmap)).title(x[1]).zIndex(towerFirstIndex++).setInfoWindowEnable(true);
//        towerMaps.put(name, map.addMarker(var2));
//    }
//
//    public void showTower(String name) {
//        DJIMarker djiMarker = towerMaps.get(name);
//        if (djiMarker != null) {
//            djiMarker.showInfoWindow();
//        }
//    }
//
//    public void removeTower(String name) {
//        DJIMarker djiMarker = towerMaps.get(name);
//        if (djiMarker != null) {
//            djiMarker.hideInfoWindow();
//            djiMarker.remove();
//            towerMaps.remove(name);
//        }
//    }
//
//
//    private void updateAircraftLocation() {
//        if (this.map != null) {
//            DJILatLng var1;
//            var1 = new DJILatLng(this.aircraftLat, this.aircraftLng);
//            DJIMarker var2;
//            if ((var2 = this.aircraftMarker) != null) {
//                this.animateAircraftMarker(var1, var2.getPosition());
//                this.updateFlightPath();
//            } else if (var1.isAvailable()) {
//                this.initAircraftOnMap(var1);
//            }
//
//            if (DJISDKManager.getInstance().getFlyZoneManager() != null && !this.flyZoneManagerInitialized) {
//                this.flyZoneManagerInitialized = true;
//                DJISDKManager.getInstance().getFlyZoneManager().setFlyZoneStateCallback(new Callback() {
//                    @AnyThread
//                    @Override
//                    public void onUpdate(@NonNull FlyZoneState var1) {
//                        if (AiriaMapWidget.this.visibleFlyZoneSet != null && !AiriaMapWidget.this.visibleFlyZoneSet.isEmpty()) {
//                            AiriaMapWidget.this.post(new Runnable() {
//                                @Override
//                                public void run() {
//                                    AiriaMapWidget.this.getFlyZones();
//                                }
//                            });
//                        }
//
//                    }
//                });
//            }
//
//        }
//    }
//
//    private void animateAircraftMarker(final DJILatLng var1, final DJILatLng var2) {
//        ValueAnimator var10000 = ValueAnimator.ofFloat(new float[]{0.0F, 1.0F});
//        var10000.setDuration(130L);
//        var10000.setInterpolator(new LinearInterpolator());
//        var10000.addUpdateListener(new AnimatorUpdateListener() {
//            @Override
//            public void onAnimationUpdate(ValueAnimator var1x) {
//                float var6 = var1x.getAnimatedFraction();
//                double var2x;
//                double var4 = (var1.getLatitude() - var2.getLatitude()) * (var2x = (double) var6) + var2.getLatitude();
//                var2x = (var1.getLongitude() - var2.getLongitude()) * var2x + var2.getLongitude();
//                DJILatLng var7;
//                DJILatLng var10000 = var7 = new DJILatLng(var4, var2x);
//                if (var10000.isAvailable()) {
//                    if (AiriaMapWidget.this.aircraftMarker != null) {
//                        AiriaMapWidget.this.aircraftMarker.setPosition(var7);
//                    }
//
//                    DJIMarker var8;
//                    if ((var8 = AiriaMapWidget.this.gimbalYawMarker) != null) {
//                        var8.setPosition(var7);
//                    }
//                }
//
//                AiriaMapWidget.this.updateCameraPosition(-1, true);
//                AiriaMapWidget.this.updateHomeDirection();
//            }
//        });
//        var10000.start();
//    }
//
//    private void setAircraftHeading() {
//        DJIMap var1;
//        if ((var1 = this.map) != null) {
//            if (this.aircraftMarker != null) {
//                this.rotateAircraftMarker(this.aircraftHeading - var1.getCameraPosition().bearing);
//            } else {
//                this.initAircraftOnMap(new DJILatLng(this.aircraftLat, this.aircraftLng));
//            }
//
//            this.aircraftMarkerHeading = this.aircraftHeading - this.map.getCameraPosition().bearing;
//        }
//    }
//
//    private void setGimbalHeading() {
//        DJIMap var1;
//        if ((var1 = this.map) != null) {
//            if (this.gimbalYawMarker != null) {
//                this.rotateGimbalMarker(this.gimbalHeading + this.aircraftHeading - var1.getCameraPosition().bearing);
//            }
//
//        }
//    }
//
//    private void animateAircraftHeading(final float var1, final float var2) {
//        DJIMap var3;
//        if ((var3 = this.map) != null && this.aircraftMarker != null) {
//            ValueAnimator var10002 = ValueAnimator.ofFloat(new float[]{this.aircraftMarkerHeading, this.aircraftHeading - var3.getCameraPosition().bearing});
//            var10002.setDuration(100L);
//            var10002.setInterpolator(new LinearInterpolator());
//            var10002.addUpdateListener(new AnimatorUpdateListener() {
//                public void onAnimationUpdate(ValueAnimator var1x) {
//                    float var3 = var1x.getAnimatedFraction();
//                    float t = (var2 - var1) * var3;
//                    AiriaMapWidget.this.rotateAircraftMarker(t);
//                }
//            });
//            var10002.start();
//            this.aircraftMarkerHeading = this.aircraftHeading - this.map.getCameraPosition().bearing;
//        }
//    }
//
//    private void rotateAircraftMarker(float var1) {
//        DJIMarker var2;
//        if ((var2 = this.aircraftMarker) != null) {
//            var2.setRotation(var1);
//        }
//
//    }
//
//    private void rotateGimbalMarker(float var1) {
//        DJIMarker var2;
//        if ((var2 = this.gimbalYawMarker) != null) {
//            var2.setRotation(var1);
//        }
//    }
//
//    private void initAircraftOnMap(DJILatLng var1) {
//        if (this.map != null && var1.isAvailable()) {
//            DJIMarkerOptions var2 = (new DJIMarkerOptions()).position(var1).icon(DJIBitmapDescriptorFactory.fromBitmap(this.aircraftBitmap)).title("aircraftmarker").zIndex(7);
//            this.aircraftMarker = this.map.addMarker(var2);
//            DJIMarkerOptions var3 = (new DJIMarkerOptions()).position(var1).icon(DJIBitmapDescriptorFactory.fromBitmap(this.gimbalYawBitmap)).zIndex(6).title("gimbalyawmarker").visible(this.isGimbalYawVisible);
//            this.gimbalYawMarker = this.map.addMarker(var3);
//            String var5 = "added aircraft marker to map at (" + var1.getLatitude() + "," + var1.getLongitude() + ")";
//            Object[] var4 = new Object[0];
//            DJILog.d("MapWidget", var5, var4);
//            this.updateFlightPath();
//            this.setAircraftHeading();
//            this.updateCameraPosition(16, false);
//        }
//    }
//
//    private void initHomeOnMap(DJILatLng var1) {
//        if (this.map != null && var1.isAvailable()) {
//            DJIMarkerOptions var2 = (new DJIMarkerOptions()).position(var1).icon(DJIBitmapDescriptorFactory.fromBitmap(this.homeBitmap)).title("homemarker").zIndex(5).visible(this.isHomeVisible);
//            homeMarker = map.addMarker(var2);
//            String var4 = "added home marker to map at (" + var1.getLatitude() + "," + var1.getLongitude() + ")";
//            Object[] var3 = new Object[0];
//            DJILog.d("MapWidget", var4, var3);
//            updateCameraPosition(16, false);
//        }
//    }
//
//    private void updateHomeLocation() {
//        DJILatLng var1;
//        var1 = new DJILatLng(this.homeLat, this.homeLng);
//        if (this.map != null && var1.isAvailable()) {
//            DJIMarker var2;
//            if ((var2 = this.homeMarker) != null) {
//                var2.setPosition(var1);
//                this.updateCameraPosition(-1, true);
//                this.updateHomeDirection();
//            } else {
//                this.initHomeOnMap(var1);
//            }
//
//            Set var3;
//            if ((var3 = this.visibleFlyZoneSet) != null && !var3.isEmpty()) {
//                this.getFlyZones();
//            }
//
//            this.updateHomeCountry();
//        }
//    }
//
//    private void updateHomeCountry() {
//        Mapkit.inMacau(Utils.isInMacau());
//        Mapkit.inHongKong(Utils.isInHongKong());
//        Mapkit.inMainlandChina(Utils.isInChina());
//    }
//
//    private void handleLoginIndicatorVisibility() {
//        if (this.isLoginIndicatorVisible) {
//            this.buttonLogin.setVisibility(VISIBLE);
//        } else {
//            this.buttonLogin.setVisibility(GONE);
//        }
//
//        if (UserAccountState.AUTHORIZED == this.getCurrentDJIAccountLoginState()) {
//            this.buttonLogin.setText(this.getResources().getString(string.user_log_out_button));
//        } else {
//            this.buttonLogin.setText(this.getResources().getString(string.user_log_in_button));
//        }
//
//    }
//
//    private UserAccountState getCurrentDJIAccountLoginState() {
//        return UserAccountManager.getInstance().getUserAccountState();
//    }
//
//    private void initDefaultFlyZoneColors() {
//        this.flyZoneColorMap = new HashMap();
//        this.flyZoneColorMap.put(FlyZoneCategory.WARNING, this.getResources().getColor(color.zone_warning));
//        this.flyZoneColorMap.put(FlyZoneCategory.ENHANCED_WARNING, this.getResources().getColor(color.zone_warning_enhanced));
//        this.flyZoneColorMap.put(FlyZoneCategory.AUTHORIZATION, this.getResources().getColor(color.zone_authorization));
//        this.flyZoneColorMap.put(FlyZoneCategory.RESTRICTED, this.getResources().getColor(color.zone_restricted));
//        this.flyZoneAlphaMap = new HashMap();
//        this.flyZoneAlphaMap.put(FlyZoneCategory.WARNING, 26);
//        this.flyZoneAlphaMap.put(FlyZoneCategory.ENHANCED_WARNING, 26);
//        this.flyZoneAlphaMap.put(FlyZoneCategory.AUTHORIZATION, 26);
//        this.flyZoneAlphaMap.put(FlyZoneCategory.RESTRICTED, 26);
//        this.maximumHeightColor = this.getResources().getColor(color.zone_altitude);
//        this.selfUnlockColor = this.getResources().getColor(color.unlocked_border);
//        this.customUnlockColor = this.getResources().getColor(color.custom_unlock_not_sent);
//        this.customUnlockSentToAircraftColor = this.getResources().getColor(color.custom_unlock_sent);
//        this.customUnlockEnabledColor = this.getResources().getColor(color.custom_unlock_enabled);
//    }
//
//    private void initFlyZoneLegend() {
//        this.updateFlyZoneLegend();
//        this.updateLegendColor(this.selfUnlockLegend, this.selfUnlockColor);
//        this.updateLegendColor(this.customUnlockLegend, this.customUnlockColor);
//        this.updateLegendColor(this.customUnlockOnAircraftLegend, this.customUnlockSentToAircraftColor);
//        this.updateLegendColor(this.customUnlockEnabledLegend, this.customUnlockEnabledColor);
//    }
//
//    private void updateFlyZoneLegend() {
//        this.updateLegendColor(this.warningLegend, (Integer) this.flyZoneColorMap.get(FlyZoneCategory.WARNING));
//        this.updateLegendColor(this.enhancedWarningLegend, (Integer) this.flyZoneColorMap.get(FlyZoneCategory.ENHANCED_WARNING));
//        this.updateLegendColor(this.authorizedLegend, (Integer) this.flyZoneColorMap.get(FlyZoneCategory.AUTHORIZATION));
//        this.updateLegendColor(this.restrictedLegend, (Integer) this.flyZoneColorMap.get(FlyZoneCategory.RESTRICTED));
//    }
//
//    private void updateLegendColor(ImageView var1, int var2) {
//        Drawable var3;
//        if ((var3 = var1.getBackground()) instanceof ShapeDrawable) {
//            ((ShapeDrawable) var3).getPaint().setColor(var2);
//        } else if (var3 instanceof GradientDrawable) {
//            ((GradientDrawable) var3).setColor(var2);
//        } else if (var3 instanceof ColorDrawable) {
//            ((ColorDrawable) var3).setColor(var2);
//        }
//
//    }
//
//    private void verifyUserAndGetCustomUnlockZones() {
//        this.hideCustomUnlockZones();
//        if (this.customUnlockZonesVisibility) {
//            UserAccountState var1;
//            if ((var1 = this.getCurrentDJIAccountLoginState()) == UserAccountState.AUTHORIZED) {
//                this.getCustomUnlockZones();
//            } else if (var1 != UserAccountState.NOT_LOGGED_IN && var1 != UserAccountState.TOKEN_OUT_OF_DATE) {
//                this.showSingleButtonDialog(this.getResources().getString(string.error), this.getResources().getString(string.custom_fly_zone_unauthorized_msg));
//            } else {
//                this.showUserLoginRequirementForCustomUnlockPopup();
//            }
//        }
//
//    }
//
//    private void getCustomUnlockZones() {
//        final FlyZoneManager var1;
//        if ((var1 = DJISDKManager.getInstance().getFlyZoneManager()) != null) {
//            var1.getLoadedUnlockedZoneGroups(new CompletionCallbackWith<List<UnlockedZoneGroup>>() {
//
//                @Override
//                public void onSuccess(final List<UnlockedZoneGroup> var1x) {
//                    Iterator var3 = var1x.iterator();
//
//                    while (var3.hasNext()) {
//                        UnlockedZoneGroup var2 = (UnlockedZoneGroup) var3.next();
//                        if (AiriaMapWidget.this.flightControllerSerialNumber != null && AiriaMapWidget.this.flightControllerSerialNumber.equals(var2.getSn())) {
//                            var1.getCustomUnlockZonesFromAircraft(new CompletionCallbackWith<List<CustomUnlockZone>>() {
//                                @Override
//                                public void onSuccess(List<CustomUnlockZone> var1xx) {
//                                    AiriaMapWidget.this.customUnlockZonesOnAircraft = new HashMap();
//                                    Iterator var3 = var1xx.iterator();
//
//                                    while (var3.hasNext()) {
//                                        CustomUnlockZone var2 = (CustomUnlockZone) var3.next();
//                                        AiriaMapWidget.this.customUnlockZonesOnAircraft.put(var2.getID(), var2);
//                                    }
//
//                                    AiriaMapWidget.this.getHandler().post(new Runnable() {
//                                        @Override
//                                        public void run() {
//                                            Iterator var1xx = var2.getCustomUnlockZones().iterator();
//
//                                            while (var1xx.hasNext()) {
//                                                CustomUnlockZone var2 = (CustomUnlockZone) var1xx.next();
//                                                if (AiriaMapWidget.this.customUnlockZonesOnAircraft.containsKey(var2.getID())) {
//                                                    AiriaMapWidget var10000 = AiriaMapWidget.this;
//                                                    var10000.drawCustomUnlockFlyZones((CustomUnlockZone) var10000.customUnlockZonesOnAircraft.get(var2.getID()), true);
//                                                } else {
//                                                    AiriaMapWidget.this.drawCustomUnlockFlyZones(var2, false);
//                                                }
//                                            }
//
//                                        }
//                                    });
//                                }
//
//                                public void onFailure(DJIError var1xx) {
//                                    String var10001 = "FlyZone Error: " + var1xx.getDescription();
//                                    Object[] var2 = new Object[0];
//                                    DJILog.e("MapWidget", var10001, var2);
//                                    AiriaMapWidget.this.getHandler().post(new Runnable() {
//                                        public void run() {
//                                            Iterator var1xx = var1x.iterator();
//
//                                            while (var1xx.hasNext()) {
//                                                CustomUnlockZone var2 = (CustomUnlockZone) var1xx.next();
//                                                AiriaMapWidget.this.drawCustomUnlockFlyZones(var2, false);
//                                            }
//
//                                        }
//                                    });
//                                }
//                            });
//                            break;
//                        }
//                    }
//
//                }
//
//                public void onFailure(DJIError var1x) {
//                    String var10000 = "FlyZone Error: " + var1x.getDescription();
//                    Object[] var2 = new Object[0];
//                    DJILog.e("MapWidget", var10000, var2);
//                }
//            });
//        }
//
//    }
//
//    private void showUserLoginRequirementForCustomUnlockPopup() {
//        Builder var1;
//        Builder var10002 = var1 = new Builder(super.context, this.alertDialogTheme);
//        var1.setTitle(this.getResources().getString(string.app_alert));
//        var1.setMessage(this.getResources().getString(string.custom_fly_zone_login_requirement));
//        var1.setNegativeButton(this.getResources().getString(string.app_cancel), new android.content.DialogInterface.OnClickListener() {
//            @Override
//            public void onClick(DialogInterface var1, int var2) {
//                var1.cancel();
//            }
//        });
//        var10002.setPositiveButton(this.getResources().getString(string.user_log_in_button), new android.content.DialogInterface.OnClickListener() {
//            @Override
//            public void onClick(DialogInterface var1, int var2) {
//                UserAccountManager.getInstance().logIntoDJIUserAccount(AiriaMapWidget.this.getContext(), new CompletionCallbackWith<UserAccountState>() {
//                    @Override
//                    public void onSuccess(final UserAccountState var1) {
//                        AiriaMapWidget.this.getHandler().post(new Runnable() {
//                            @Override
//                            public void run() {
//                                if (var1 == UserAccountState.AUTHORIZED) {
//                                    AiriaMapWidget.this.getCustomUnlockZones();
//                                } else {
//                                    AiriaMapWidget var10000 = AiriaMapWidget.this;
//                                    var10000.showSingleButtonDialog(var10000.getResources().getString(string.error), AiriaMapWidget.this.getResources().getString(string.fly_zone_login_failed));
//                                }
//
//                            }
//                        });
//                    }
//
//                    @Override
//                    public void onFailure(DJIError var1) {
//                        AiriaMapWidget var10000 = AiriaMapWidget.this;
//                        var10000.showSingleButtonDialog(var10000.getResources().getString(string.error), AiriaMapWidget.this.getResources().getString(string.fly_zone_login_failed_error));
//                    }
//                });
//            }
//        });
//        this.alertDialog = var10002.create();
//        this.alertDialog.show();
//    }
//
//    private void hideCustomUnlockZones() {
//        Set var1;
//        Iterator var2;
//        if ((var1 = this.customUnlockCircleSet) != null) {
//            var2 = var1.iterator();
//
//            while (var2.hasNext()) {
//                ((DJICircle) var2.next()).remove();
//            }
//
//            this.customUnlockCircleSet = new HashSet();
//        }
//
//        if ((var1 = this.customUnlockMarkersSet) != null) {
//            var2 = var1.iterator();
//
//            while (var2.hasNext()) {
//                ((DJIMarker) var2.next()).remove();
//            }
//
//            this.customUnlockMarkersSet = new HashSet();
//        }
//
//    }
//
//    private void getFlyZones() {
//        FlyZoneManager var1 = DJISDKManager.getInstance().getFlyZoneManager();
//        DJILatLng var2;
//        var2 = new DJILatLng(this.homeLat, this.homeLng);
//        Set var3;
//        if (!this.queryingFlyZones && var1 != null && (var3 = this.visibleFlyZoneSet) != null && !var3.isEmpty() && DJISDKManager.getInstance().getProduct() != null && this.map != null && var2.isAvailable()) {
//            this.flyZoneMarkerInformationMap = new HashMap();
//            this.queryingFlyZones = true;
//            DJISDKManager.getInstance().getFlyZoneManager().getFlyZonesInSurroundingArea(new CompletionCallbackWith<ArrayList<FlyZoneInformation>>() {
//                @AnyThread
//                @Override
//                public void onSuccess(final ArrayList<FlyZoneInformation> var1) {
//                    if (UserAccountManager.getInstance().getUserAccountState() == UserAccountState.AUTHORIZED) {
//                        DJISDKManager.getInstance().getFlyZoneManager().getUnlockedFlyZonesForAircraft(new CompletionCallbackWith<List<FlyZoneInformation>>() {
//                            @AnyThread
//                            @Override
//                            public void onSuccess(final List<FlyZoneInformation> var1x) {
//                                (new Handler(getContext().getMainLooper())).post(new Runnable() {
//                                    @Override
//                                    public void run() {
//                                        HashSet var1xx;
//                                        var1xx = new HashSet();
//                                        Iterator var2 = var1x.iterator();
//
//                                        while (var2.hasNext()) {
//                                            var1xx.add(((FlyZoneInformation) var2.next()).getFlyZoneID());
//                                        }
//
//                                        var2 = var1.iterator();
//
//                                        while (var2.hasNext()) {
//                                            FlyZoneInformation var3;
//                                            if (!var1xx.contains((var3 = (FlyZoneInformation) var2.next()).getFlyZoneID())) {
//                                                var1x.add(var3);
//                                            }
//                                        }
//
//                                        AiriaMapWidget.this.drawFlyZones((ArrayList) var1x);
//                                    }
//                                });
//                                AiriaMapWidget.this.queryingFlyZones = false;
//                            }
//
//                            @AnyThread
//                            @Override
//                            public void onFailure(DJIError var1x) {
//                                (new Handler(getContext().getMainLooper())).post(new Runnable() {
//                                    @Override
//                                    public void run() {
//                                        AiriaMapWidget.this.drawFlyZones(var1);
//                                    }
//                                });
//                                AiriaMapWidget.this.queryingFlyZones = false;
//                            }
//                        });
//                    } else {
//                        (new Handler(getContext().getMainLooper())).post(new Runnable() {
//                            @Override
//                            public void run() {
//                                AiriaMapWidget.this.drawFlyZones(var1);
//                            }
//                        });
//                        AiriaMapWidget.this.queryingFlyZones = false;
//                    }
//
//                }
//
//                @AnyThread
//                @Override
//                public void onFailure(DJIError var1) {
//                    String var10001 = "FlyZone Error: " + var1.getDescription();
//                    Object[] var2 = new Object[0];
//                    DJILog.e("MapWidget", var10001, var2);
//                    AiriaMapWidget.this.queryingFlyZones = false;
//                }
//            });
//        }
//    }
//
//    private void drawCustomUnlockFlyZones(CustomUnlockZone var1, boolean var2) {
//        boolean var10000 = var2;
//        DJILatLng var5;
//        var5 = new DJILatLng(var1.getCenter().getLatitude(), var1.getCenter().getLongitude());
//        final DJICircleOptions var6 = (new DJICircleOptions()).radius(var1.getRadius()).center(var5).strokeWidth(this.flyZoneBorderWidth);
//        if (var10000) {
//            CustomUnlockZone var3 = var1;
//            final DJIMarkerOptions var4 = (new DJIMarkerOptions()).position(new DJILatLng(var1.getCenter().getLatitude(), var1.getCenter().getLongitude())).title(String.valueOf(var1.getID()));
//            if (var3.isEnabled()) {
//                var6.strokeColor(this.customUnlockEnabledColor).fillColor(ColorUtils.setAlphaComponent(this.customUnlockEnabledColor, this.customUnlockEnabledColorAlpha));
//                var4.icon(this.customUnlockEnabledImg).anchor(this.customUnlockImgEnabledXAnchor, this.customUnlockImgEnabledYAnchor);
//            } else {
//                var6.strokeColor(this.customUnlockSentToAircraftColor).fillColor(ColorUtils.setAlphaComponent(this.customUnlockSentToAircraftColor, this.customUnlockSentToAircraftColorAlpha));
//                var4.icon(this.customUnlockSentToAircraftImg).anchor(this.customUnlockSentToAircraftImgXAnchor, this.customUnlockSentToAircraftImgYAnchor);
//            }
//
//            this.getHandler().post(new Runnable() {
//                @Override
//                public void run() {
//                    DJIMarker var1 = AiriaMapWidget.this.map.addMarker(var4);
//                    AiriaMapWidget.this.customUnlockMarkersSet.add(var1);
//                }
//            });
//        } else {
//            var6.strokeColor(this.customUnlockColor).fillColor(ColorUtils.setAlphaComponent(this.customUnlockColor, this.customUnlockColorAlpha));
//        }
//
//        this.getHandler().post(new Runnable() {
//            @Override
//            public void run() {
//                DJICircle var1;
//                if ((var1 = AiriaMapWidget.this.map.addSingleCircle(var6)) != null) {
//                    AiriaMapWidget.this.customUnlockCircleSet.add(var1);
//                }
//
//            }
//        });
//    }
//
//    private void drawFlyZones(ArrayList<FlyZoneInformation> var1) {
//        if (this.map != null) {
//            this.hideFlyZones();
//            Iterator var12 = var1.iterator();
//
//            while (true) {
//                FlyZoneInformation var2;
//                do {
//                    if (!var12.hasNext()) {
//                        return;
//                    }
//
//                    var2 = (FlyZoneInformation) var12.next();
//                } while (!this.visibleFlyZoneSet.contains(var2.getCategory()));
//
//                boolean var3;
//                if (var2.getCategory() == FlyZoneCategory.AUTHORIZATION) {
//                    var3 = true;
//                } else {
//                    var3 = false;
//                }
//
//                boolean var4;
//                if (var2.getUnlockEndTime() != null) {
//                    var4 = true;
//                } else {
//                    var4 = false;
//                }
//
//                if (var4) {
//                    String var10003 = "yyyy-MM-dd HH:mm:ss";
//                    SimpleDateFormat var10002 = new SimpleDateFormat(var10003);
//                    try {
//                        var4 = var10002.parse(var2.getUnlockEndTime()).after(new Date());
//                    } catch (ParseException e) {
//                        e.printStackTrace();
//                        var4 = false;
//                    }
//                }
//
//                String var5 = String.valueOf(var2.getFlyZoneID());
//                LocationCoordinate2D var6 = var2.getCoordinate();
//                double var7 = var2.getRadius();
//                DJILatLng var9;
//                var9 = new DJILatLng(var6.getLatitude(), var6.getLongitude());
//                if (var2.getFlyZoneType() == FlyZoneType.CIRCLE) {
//                    DJICircleOptions var16;
//                    DJICircleOptions var22 = var16 = new DJICircleOptions();
//                    var16 = var22.radius(var7).center(var9);
//                    int var17;
//                    if (var4) {
//                        var17 = this.selfUnlockColor;
//                    } else {
//                        var17 = this.getFlyZoneColor(var2.getCategory());
//                    }
//
//                    var16 = var16.strokeColor(var17).strokeWidth(this.flyZoneBorderWidth);
//                    if (var4) {
//                        var17 = this.selfUnlockColor;
//                    } else {
//                        var17 = this.getFlyZoneColor(var2.getCategory());
//                    }
//
//                    int var8;
//                    if (var4) {
//                        var8 = this.selfUnlockAlpha;
//                    } else {
//                        var8 = this.getFlyZoneAlpha(var2.getCategory());
//                    }
//
//                    var16 = var16.fillColor(ColorUtils.setAlphaComponent(var17, var8));
//                    DJICircle var18;
//                    if ((var18 = this.map.addSingleCircle(var16)) != null) {
//                        this.zoneCircleMap.put(var5, var18);
//                    }
//                }
//
//                DJIMarkerOptions var13;
//                DJIMarker var14;
//                if (var4) {
//                    var13 = (new DJIMarkerOptions()).position(new DJILatLng(var2.getCoordinate().getLatitude(), var2.getCoordinate().getLongitude())).icon(this.selfUnlockedImg).title(var5).anchor(this.selfUnlockedImgXAnchor, this.selfUnlockedImgYAnchor);
//                    if (this.isFlyZoneUnlockingEnabled && this.visibleFlyZoneSet.contains(var2.getCategory())) {
//                        var4 = true;
//                    } else {
//                        var4 = false;
//                    }
//
//                    var13 = var13.visible(var4);
//                    var14 = this.map.addMarker(var13);
//                    if (this.flyZoneLockedMarkerMap.containsKey(var5)) {
//                        ((DJIMarker) this.flyZoneLockedMarkerMap.get(var5)).remove();
//                        this.flyZoneLockedMarkerMap.remove(var5);
//                    }
//
//                    this.flyZoneUnlockedMarkerMap.put(var5, var14);
//                } else if (var3) {
//                    var13 = (new DJIMarkerOptions()).position(new DJILatLng(var2.getCoordinate().getLatitude(), var2.getCoordinate().getLongitude())).icon(this.selfLockedImg).title(var5).anchor(this.selfLockedImgXAnchor, this.selfLockedImgYAnchor);
//                    if (this.isFlyZoneUnlockingEnabled && this.visibleFlyZoneSet.contains(var2.getCategory())) {
//                        var4 = true;
//                    } else {
//                        var4 = false;
//                    }
//
//                    var13 = var13.visible(var4);
//                    var14 = this.map.addMarker(var13);
//                    if (this.flyZoneUnlockedMarkerMap.containsKey(var5)) {
//                        ((DJIMarker) this.flyZoneUnlockedMarkerMap.get(var5)).remove();
//                        this.flyZoneUnlockedMarkerMap.remove(var5);
//                    }
//
//                    this.flyZoneLockedMarkerMap.put(var5, var14);
//                }
//
//                this.drawSubFlyZones(var2);
//                this.flyZoneMarkerInformationMap.put(var2.getFlyZoneID(), var2);
//            }
//        }
//    }
//
//    private void drawSubFlyZones(FlyZoneInformation var1) {
//        if (var1.getSubFlyZones() != null) {
//            SubFlyZoneInformation[] var2;
//            int var3 = (var2 = var1.getSubFlyZones()).length;
//
//            for (int var4 = 0; var4 < var3; ++var4) {
//                SubFlyZoneInformation var5;
//                Object[] var10;
//                String var16;
//                if ((var5 = var2[var4]).getShape() == SubFlyZoneShape.CYLINDER) {
//                    LocationCoordinate2D var12 = var5.getCenter();
//                    double var14 = var5.getRadius();
//                    DJILatLng var9;
//                    var9 = new DJILatLng(var12.getLatitude(), var12.getLongitude());
//                    DJICircleOptions var13;
//                    DJICircleOptions var10001 = var13 = new DJICircleOptions();
//                    var13 = var10001.radius(var14).center(var9).fillColor(ColorUtils.setAlphaComponent(this.getFlyZoneColor(var1.getCategory()), this.getFlyZoneAlpha(var1.getCategory()))).strokeWidth(this.flyZoneBorderWidth).strokeColor(this.getFlyZoneColor(var1.getCategory()));
//                    if (var5.getMaxFlightHeight() != 0) {
//                        var13.fillColor(ColorUtils.setAlphaComponent(this.maximumHeightColor, this.maximumHeightAlpha)).strokeColor(this.maximumHeightColor);
//                    }
//
//                    DJICircle var15;
//                    if ((var15 = this.map.addSingleCircle(var13)) != null) {
//                        this.zoneCircleMap.put(var1.getFlyZoneID() + "_" + var5.getAreaID(), var15);
//                    } else {
//                        var16 = "Invalid flyzone not added to map: " + var1.getFlyZoneID() + "_" + var5.getAreaID();
//                        var10 = new Object[0];
//                        DJILog.e("MapWidget", var16, var10);
//                    }
//                } else if (var5.getShape() == SubFlyZoneShape.POLYGON) {
//                    List var10000 = var5.getVertices();
//                    DJIPolygonOptions var6;
//                    var6 = new DJIPolygonOptions();
//                    Iterator var7 = var10000.iterator();
//
//                    while (var7.hasNext()) {
//                        LocationCoordinate2D var8 = (LocationCoordinate2D) var7.next();
//                        var6.add(new DJILatLng(var8.getLatitude(), var8.getLongitude()));
//                    }
//
//                    var6.fillColor(ColorUtils.setAlphaComponent(this.getFlyZoneColor(var1.getCategory()), this.getFlyZoneAlpha(var1.getCategory())));
//                    var6.strokeWidth(this.flyZoneBorderWidth).strokeColor(this.getFlyZoneColor(var1.getCategory()));
//                    if (var5.getMaxFlightHeight() != 0) {
//                        var6.fillColor(ColorUtils.setAlphaComponent(this.maximumHeightColor, this.maximumHeightAlpha)).strokeColor(this.maximumHeightColor);
//                    }
//
//                    DJIPolygon var11;
//                    if ((var11 = this.map.addPolygon(var6)) != null) {
//                        this.zonePolygonMap.put(var1.getFlyZoneID() + "_" + var5.getAreaID(), var11);
//                    } else {
//                        var16 = "Invalid flyzone not added to map: " + var1.getFlyZoneID() + "_" + var5.getAreaID();
//                        var10 = new Object[0];
//                        DJILog.e("MapWidget", var16, var10);
//                    }
//                }
//            }
//        }
//
//    }
//
//    private void verifyUserAndUnlock(FlyZoneInformation var1) {
//        UserAccountState var2;
//        if ((var2 = UserAccountManager.getInstance().getUserAccountState()) == UserAccountState.AUTHORIZED) {
//            this.unlockFlyZone(var1);
//        } else if (var2 != UserAccountState.NOT_LOGGED_IN && var2 != UserAccountState.TOKEN_OUT_OF_DATE) {
//            this.showSingleButtonDialog(this.getResources().getString(string.error), this.getResources().getString(string.fly_zone_unlock_failed_unauthorized));
//        } else {
//            this.showUserLoginRequirementForSelfUnlockPopup(var1);
//        }
//
//    }
//
//    private void unlockFlyZone(final FlyZoneInformation var1) {
//        Builder var2;
//        Builder var10002 = var2 = new Builder(super.context, this.alertDialogTheme);
//        var2.setTitle(this.getResources().getString(string.fly_zone_unlock_zone, new Object[]{var1.getName()}));
//        var2.setMessage(this.getResources().getString(string.fly_zone_unlock_confirmation));
//        var2.setCancelable(false);
//        var2.setNegativeButton(this.getResources().getString(string.app_cancel), new android.content.DialogInterface.OnClickListener() {
//            @Override
//            public void onClick(DialogInterface var1, int var2) {
//                var1.cancel();
//            }
//        });
//        var10002.setPositiveButton(this.getResources().getString(string.fly_zone_unlock), new android.content.DialogInterface.OnClickListener() {
//            @Override
//            public void onClick(DialogInterface var1x, int var2) {
//                ArrayList var3;
//                ArrayList var10000 = var3 = new ArrayList();
//                var10000.add(var1.getFlyZoneID());
//                DJISDKManager.getInstance().getFlyZoneManager().unlockFlyZones(var3, new CompletionCallback() {
//                    @Override
//                    public void onResult(final DJIError var1x) {
//                        (new Handler(getContext().getMainLooper())).post(new Runnable() {
//                            @Override
//                            public void run() {
//                                if (var1x == null) {
//                                    AiriaMapWidget.this.getFlyZones();
//                                } else {
//                                    AiriaMapWidget var10000 = AiriaMapWidget.this;
//                                    var10000.showSingleButtonDialog(var10000.getResources().getString(string.error), var1x.getDescription());
//                                }
//
//                            }
//                        });
//                    }
//                });
//            }
//        });
//        this.alertDialog = var10002.create();
//        this.alertDialog.show();
//    }
//
//    private void showSingleButtonDialog(String var1, String var2) {
//        Builder var3;
//        Builder var10002 = var3 = new Builder(super.context, this.alertDialogTheme);
//        var3.setTitle(var1);
//        var3.setMessage(var2);
//        var3.setCancelable(false);
//        var10002.setPositiveButton(this.getResources().getString(string.app_ok), new android.content.DialogInterface.OnClickListener() {
//            @Override
//            public void onClick(DialogInterface var1, int var2) {
//                var1.cancel();
//            }
//        });
//        this.alertDialog = var10002.create();
//        this.alertDialog.show();
//    }
//
//    private void hideFlyZones() {
//        if (this.map != null) {
//            Iterator var1 = this.zoneCircleMap.values().iterator();
//
//            while (var1.hasNext()) {
//                ((DJICircle) var1.next()).remove();
//            }
//
//            this.zoneCircleMap.clear();
//            var1 = this.zonePolygonMap.values().iterator();
//
//            while (var1.hasNext()) {
//                ((DJIPolygon) var1.next()).remove();
//            }
//
//            this.zonePolygonMap.clear();
//            var1 = this.flyZoneLockedMarkerMap.values().iterator();
//
//            while (var1.hasNext()) {
//                ((DJIMarker) var1.next()).remove();
//            }
//
//            this.flyZoneLockedMarkerMap.clear();
//            var1 = this.flyZoneUnlockedMarkerMap.values().iterator();
//
//            while (var1.hasNext()) {
//                ((DJIMarker) var1.next()).remove();
//            }
//
//            this.flyZoneUnlockedMarkerMap.clear();
//        }
//    }
//
//    private void sendCustomUnlockZonesToAircraft() {
//        DJISDKManager.getInstance().getFlyZoneManager().syncUnlockedZoneGroupToAircraft(new CompletionCallback() {
//            public void onResult(final DJIError var1) {
//                AiriaMapWidget.this.getHandler().post(new Runnable() {
//                    public void run() {
//                        DJIError var1x;
//                        if ((var1x = var1) == null) {
//                            AiriaMapWidget.this.verifyUserAndGetCustomUnlockZones();
//                        } else {
//                            String var10000 = var1x.toString();
//                            Object[] var2 = new Object[0];
//                            DJILog.e("MapWidget", var10000, var2);
//                        }
//
//                    }
//                });
//            }
//        });
//    }
//
//    private void updateHomeDirection() {
//        DJILatLng var1;
//        var1 = new DJILatLng(this.homeLat, this.homeLng);
//        if (this.aircraftMarker != null && this.map != null && var1.isAvailable()) {
//            if (this.homeDirectionEnabled) {
//                if (this.homeLine != null) {
//                    ArrayList var2;
//                    ArrayList var10001 = var2 = new ArrayList();
//                    var2.add(this.aircraftMarker.getPosition());
//                    var10001.add(var1);
//                    this.homeLine.setPoints(var2);
//                } else {
//                    AiriaMapWidget var10000 = this;
//                    AiriaMapWidget var5 = this;
//                    DJIPolylineOptions var3 = (new DJIPolylineOptions()).add(this.aircraftMarker.getPosition()).add(var1).color(this.homeDirectionColor).width(this.homeDirectionWidth);
//                    var10000.homeLine = var5.map.addPolyline(var3);
//                }
//            } else {
//                DJIPolyline var4;
//                if ((var4 = this.homeLine) != null) {
//                    var4.remove();
//                    this.homeLine = null;
//                }
//            }
//
//        }
//    }
//
//    private void updateFlightPath() {
//        DJIMarker var1;
//        if ((var1 = this.aircraftMarker) != null) {
//            DJILatLng var3 = var1.getPosition();
//            if (this.flightPathPoints.size() >= 2) {
//                List var10000 = this.flightPathPoints;
//                DJILatLng var2;
//                if (Math.abs((var2 = (DJILatLng) var10000.get(var10000.size() - 1)).getLatitude() - var3.getLatitude()) > 5.0E-6D || Math.abs(var2.getLongitude() - var3.getLongitude()) > 5.0E-6D) {
//                    this.flightPathPoints.add(var3);
//                }
//            } else {
//                this.flightPathPoints.add(var3);
//                this.flightPathPoints.add(var3);
//            }
//
//            this.refreshFlightPath();
//        }
//    }
//
//    private void refreshFlightPath() {
//        if (this.aircraftMarker != null && this.map != null) {
//            DJIPolyline var1;
//            if (this.flightPathEnabled) {
//                if ((var1 = this.flightPathLine) == null) {
//                    AiriaMapWidget var10000 = this;
//                    AiriaMapWidget var10001 = this;
//                    DJIPolylineOptions var2 = (new DJIPolylineOptions()).addAll(this.flightPathPoints).color(this.flightPathColor).width(this.flightPathWidth);
//                    var10000.flightPathLine = var10001.map.addPolyline(var2);
//                } else {
//                    var1.setPoints(this.flightPathPoints);
//                }
//            } else if ((var1 = this.flightPathLine) != null) {
//                var1.remove();
//                this.flightPathLine = null;
//            }
//
//        }
//    }
//
//    private void postInit(AiriaMapWidget.OnMapReadyListener var1) {
//        this.updateHomeLocation();
//        this.updateAircraftLocation();
//        Set var2;
//        if ((var2 = this.visibleFlyZoneSet) != null && !var2.isEmpty()) {
//            this.getFlyZones();
//        }
//
//        if (var1 != null) {
//            var1.onMapReady(this.getMap());
//        }
//
//        this.map.setOnMarkerClickListener(new OnMarkerClickListener() {
//            @Override
//            public boolean onMarkerClick(DJIMarker var1) {
//                String var2 = var1.getTitle();
//                if (!TextUtils.isEmpty(var2) && !"gimbalyawmarker".equals(var2) && !"aircraftmarker".equals(var2) && !"homemarker".equals(var2)) {
//                    FlyZoneInformation flyZoneInformation = null;
//                    int var3 = 0;
//                    try {
//                        var3 = Integer.parseInt(var2);
//                    } catch (NumberFormatException e) {
//                        e.printStackTrace();
//                        return false;
//                    }
//                    flyZoneInformation = flyZoneMarkerInformationMap.get(var3);
//                    if (flyZoneInformation != null) {
//                        if (flyZoneLockedMarkerMap.containsKey(var2)) {
//                            verifyUserAndUnlock(flyZoneInformation);
//                        } else {
//                            showSingleButtonDialog(flyZoneInformation.getName(), getResources().getString(string.fly_zone_unlock_end_time, flyZoneInformation.getUnlockEndTime()));
//                        }
//                    } else {
//                        CustomUnlockZone customUnlockZone = customUnlockZonesOnAircraft.get(var3);
//                        if (customUnlockZone != null) {
//                            if (customUnlockZone.isEnabled()) {
//                                verifyUserAndDisable();
//                            } else {
//                                verifyUserAndEnable(customUnlockZone);
//                            }
//                        } else {
//                            DJILog.d(TAG, "Marker title is not a valid fly zone id");
//                        }
//                    }
//                }
//                if (onMarkerClickListener != null) {
//                    onMarkerClickListener.onMarkerClick(var1);
//                }
//                return true;
//            }
//        });
//    }
//
//    private void showUserLoginRequirementForSelfUnlockPopup(final FlyZoneInformation var1) {
//        Builder var2;
//        Builder var10002 = var2 = new Builder(super.context, this.alertDialogTheme);
//        var2.setTitle(this.getResources().getString(string.app_alert));
//        var2.setMessage(this.getResources().getString(string.self_fly_zone_login_requirement));
//        var2.setNegativeButton(this.getResources().getString(string.app_cancel), new android.content.DialogInterface.OnClickListener() {
//            @Override
//            public void onClick(DialogInterface var1, int var2) {
//                var1.cancel();
//            }
//        });
//        var10002.setPositiveButton(this.getResources().getString(string.user_log_in_button), new android.content.DialogInterface.OnClickListener() {
//            @Override
//            public void onClick(DialogInterface var1x, int var2) {
//                UserAccountManager.getInstance().logIntoDJIUserAccount(AiriaMapWidget.this.getContext(), new CompletionCallbackWith<UserAccountState>() {
//                    @Override
//                    public void onSuccess(final UserAccountState var1x) {
//                        AiriaMapWidget.this.getHandler().post(new Runnable() {
//                            @Override
//                            public void run() {
//                                if (var1x == UserAccountState.AUTHORIZED) {
//                                    AiriaMapWidget.this.unlockFlyZone(var1);
//                                    AiriaMapWidget.this.handleLoginIndicatorVisibility();
//                                } else {
//                                    AiriaMapWidget var1xx = AiriaMapWidget.this;
//                                    var1xx.showSingleButtonDialog(var1xx.getResources().getString(string.error), AiriaMapWidget.this.getResources().getString(string.fly_zone_login_failed));
//                                }
//
//                            }
//                        });
//                    }
//
//                    @Override
//                    public void onFailure(DJIError var1x) {
//                        AiriaMapWidget.this.getHandler().post(new Runnable() {
//                            public void run() {
//                                AiriaMapWidget var10000 = AiriaMapWidget.this;
//                                var10000.showSingleButtonDialog(var10000.getResources().getString(string.error), AiriaMapWidget.this.getResources().getString(string.fly_zone_login_failed_error));
//                            }
//                        });
//                    }
//                });
//            }
//        });
//        this.alertDialog = var10002.create();
//        this.alertDialog.show();
//    }
//
//    private void verifyUserAndDisable() {
//        UserAccountState var1;
//        if ((var1 = UserAccountManager.getInstance().getUserAccountState()) == UserAccountState.AUTHORIZED) {
//            this.disableCustomUnlockFlyZone();
//        } else if (var1 != UserAccountState.NOT_LOGGED_IN && var1 != UserAccountState.TOKEN_OUT_OF_DATE) {
//            this.showSingleButtonDialog(this.getResources().getString(string.error), this.getResources().getString(string.custom_fly_zone_unauthorized_msg));
//        } else {
//            UserAccountManager.getInstance().logIntoDJIUserAccount(this.getContext(), new CompletionCallbackWith<UserAccountState>() {
//                @Override
//                public void onSuccess(final UserAccountState var1) {
//                    AiriaMapWidget.this.getHandler().post(new Runnable() {
//                        @Override
//                        public void run() {
//                            if (var1 == UserAccountState.AUTHORIZED) {
//                                AiriaMapWidget.this.disableCustomUnlockFlyZone();
//                            } else {
//                                AiriaMapWidget var10000 = AiriaMapWidget.this;
//                                var10000.showSingleButtonDialog(var10000.getResources().getString(string.error), AiriaMapWidget.this.getResources().getString(string.fly_zone_login_failed));
//                            }
//
//                        }
//                    });
//                }
//
//                @Override
//                public void onFailure(DJIError var1) {
//                    AiriaMapWidget.this.getHandler().post(new Runnable() {
//                        @Override
//                        public void run() {
//                            AiriaMapWidget var10000 = AiriaMapWidget.this;
//                            var10000.showSingleButtonDialog(var10000.getResources().getString(string.error), AiriaMapWidget.this.getResources().getString(string.fly_zone_login_failed));
//                        }
//                    });
//                }
//            });
//        }
//
//    }
//
//    private void disableCustomUnlockFlyZone() {
//        FlyZoneManager var10000 = DJISDKManager.getInstance().getFlyZoneManager();
//        CompletionCallback var1;
//        var1 = new CompletionCallback() {
//            @Override
//            public void onResult(final DJIError var1) {
//                AiriaMapWidget.this.getHandler().post(new Runnable() {
//                    @Override
//                    public void run() {
//                        if (var1 == null) {
//                            AiriaMapWidget.this.verifyUserAndGetCustomUnlockZones();
//                        } else {
//                            AiriaMapWidget var10000 = AiriaMapWidget.this;
//                            var10000.showSingleButtonDialog(var10000.getResources().getString(string.app_alert), AiriaMapWidget.this.getResources().getString(string.custom_fly_zone_disable_failed));
//                        }
//
//                    }
//                });
//            }
//        };
//        var10000.enableCustomUnlockZone((CustomUnlockZone) null, var1);
//    }
//
//    private void verifyUserAndEnable(final CustomUnlockZone var1) {
//        UserAccountState var2;
//        if ((var2 = this.getCurrentDJIAccountLoginState()) == UserAccountState.AUTHORIZED) {
//            this.verifyCustomUnlockFlyZoneCanBeEnabled(var1);
//        } else if (var2 != UserAccountState.NOT_LOGGED_IN && var2 != UserAccountState.TOKEN_OUT_OF_DATE) {
//            this.showSingleButtonDialog(this.getResources().getString(string.error), this.getResources().getString(string.custom_fly_zone_unauthorized_msg));
//        } else {
//            UserAccountManager.getInstance().logIntoDJIUserAccount(this.getContext(), new CompletionCallbackWith<UserAccountState>() {
//                @Override
//                public void onSuccess(final UserAccountState var1x) {
//                    AiriaMapWidget.this.getHandler().post(new Runnable() {
//                        @Override
//                        public void run() {
//                            if (var1x == UserAccountState.AUTHORIZED) {
//                                AiriaMapWidget.this.verifyCustomUnlockFlyZoneCanBeEnabled(var1);
//                            } else {
//                                AiriaMapWidget var10000 = AiriaMapWidget.this;
//                                var10000.showSingleButtonDialog(var10000.getResources().getString(string.error), AiriaMapWidget.this.getResources().getString(string.fly_zone_login_failed));
//                            }
//
//                        }
//                    });
//                }
//
//                @Override
//                public void onFailure(DJIError var1x) {
//                    AiriaMapWidget.this.getHandler().post(new Runnable() {
//                        @Override
//                        public void run() {
//                            AiriaMapWidget var10000 = AiriaMapWidget.this;
//                            var10000.showSingleButtonDialog(var10000.getResources().getString(string.error), AiriaMapWidget.this.getResources().getString(string.fly_zone_error_unidentified));
//                        }
//                    });
//                }
//            });
//        }
//
//    }
//
//    private void verifyCustomUnlockFlyZoneCanBeEnabled(final CustomUnlockZone var1) {
//        boolean var2 = false;
//        String var3 = "";
//        Iterator var4 = this.customUnlockZonesOnAircraft.values().iterator();
//
//        while (var4.hasNext()) {
//            CustomUnlockZone var5;
//            if ((var5 = (CustomUnlockZone) var4.next()).isEnabled()) {
//                var2 = true;
//                var3 = var5.getName();
//                break;
//            }
//        }
//
//        if (var2) {
//            Builder var6;
//            Builder var10002 = var6 = new Builder(super.context, this.alertDialogTheme);
//            var6.setTitle(this.getResources().getString(string.fly_zone_warning));
//            var6.setMessage(this.getResources().getString(string.custom_fly_zone_duplicate, new Object[]{var3, var1.getName()}));
//            var6.setCancelable(false);
//            var6.setNegativeButton(this.getResources().getString(string.app_cancel), new android.content.DialogInterface.OnClickListener() {
//                @Override
//                public void onClick(DialogInterface var1, int var2) {
//                    var1.cancel();
//                }
//            });
//            var10002.setPositiveButton(this.getResources().getString(string.fly_zone_unlock), new android.content.DialogInterface.OnClickListener() {
//                @Override
//                public void onClick(DialogInterface var1x, int var2) {
//                    AiriaMapWidget.this.enableCustomUnlockFlyZone(var1);
//                }
//            });
//            this.alertDialog = var10002.create();
//            this.alertDialog.show();
//        } else {
//            this.enableCustomUnlockFlyZone(var1);
//        }
//
//    }
//
//    private void enableCustomUnlockFlyZone(CustomUnlockZone var1) {
//        DJISDKManager.getInstance().getFlyZoneManager().enableCustomUnlockZone(var1, new CompletionCallback() {
//            @Override
//            public void onResult(final DJIError var1) {
//                AiriaMapWidget.this.getHandler().post(new Runnable() {
//                    @Override
//                    public void run() {
//                        if (var1 == null) {
//                            AiriaMapWidget.this.verifyUserAndGetCustomUnlockZones();
//                        } else {
//                            AiriaMapWidget var10000 = AiriaMapWidget.this;
//                            var10000.showSingleButtonDialog(var10000.getResources().getString(string.app_alert), AiriaMapWidget.this.getResources().getString(string.custom_fly_zone_enable_failed));
//                        }
//
//                    }
//                });
//            }
//        });
//    }
//
//    private void handleLoginButtonClick() {
//        if (this.getCurrentDJIAccountLoginState() == UserAccountState.AUTHORIZED) {
//            this.handleUserLogout();
//        } else {
//            this.handleUserLogin();
//        }
//
//    }
//
//    private void handleUserLogin() {
//        UserAccountManager.getInstance().logIntoDJIUserAccount(this.getContext(), new CompletionCallbackWith<UserAccountState>() {
//            @Override
//            public void onSuccess(UserAccountState var1) {
//                AiriaMapWidget var10001 = AiriaMapWidget.this;
//                var10001.showSingleButtonDialog(var10001.getResources().getString(string.app_alert), AiriaMapWidget.this.getResources().getString(string.user_log_in_successful));
//                AiriaMapWidget.this.getHandler().post(new Runnable() {
//                    @Override
//                    public void run() {
//                        AiriaMapWidget.this.handleLoginIndicatorVisibility();
//                    }
//                });
//            }
//
//            @Override
//            public void onFailure(DJIError var1) {
//                AiriaMapWidget var10000 = AiriaMapWidget.this;
//                var10000.showSingleButtonDialog(var10000.getResources().getString(string.error), AiriaMapWidget.this.getResources().getString(string.user_log_action_failed));
//            }
//        });
//    }
//
//    private void handleUserLogout() {
//        Builder var1;
//        Builder var10002 = var1 = new Builder(super.context, this.alertDialogTheme);
//        var1.setTitle(this.getResources().getString(string.app_alert));
//        var1.setMessage(this.getResources().getString(string.user_log_out_confirmation));
//        var1.setCancelable(false);
//        var1.setNegativeButton(this.getResources().getString(string.app_cancel), new android.content.DialogInterface.OnClickListener() {
//            @Override
//            public void onClick(DialogInterface var1, int var2) {
//                var1.cancel();
//            }
//        });
//        var10002.setPositiveButton(this.getResources().getString(string.app_yes), new android.content.DialogInterface.OnClickListener() {
//            @Override
//            public void onClick(DialogInterface var1, int var2) {
//                UserAccountManager.getInstance().logoutOfDJIUserAccount(new CompletionCallback() {
//                    @Override
//                    public void onResult(final DJIError var1) {
//                        AiriaMapWidget.this.getHandler().post(new Runnable() {
//                            @Override
//                            public void run() {
//                                String var1x;
//                                String var2;
//                                if (var1 == null) {
//                                    var1x = AiriaMapWidget.this.getResources().getString(string.app_alert);
//                                    var2 = AiriaMapWidget.this.getResources().getString(string.user_log_out_successful);
//                                    AiriaMapWidget.this.showCustomUnlockZones(false);
//                                } else {
//                                    var1x = AiriaMapWidget.this.getResources().getString(string.error);
//                                    var2 = AiriaMapWidget.this.getResources().getString(string.user_log_action_failed);
//                                }
//
//                                AiriaMapWidget.this.showSingleButtonDialog(var1x, var2);
//                                AiriaMapWidget.this.handleLoginIndicatorVisibility();
//                                AiriaMapWidget.this.getFlyZones();
//                            }
//                        });
//                    }
//                });
//            }
//        });
//        this.alertDialog = var10002.create();
//        this.alertDialog.show();
//    }
//
//    private void updateCameraPosition(int var1, boolean var2) {
//        ++this.centerRefreshCounter;
//        if (this.homeMarker == null) {
//            this.updateHomeLocation();
//        }
//
//        if (this.aircraftMarker == null) {
//            this.updateAircraftLocation();
//        }
//
//        if (this.centerRefreshCounter > 200) {
//            this.centerRefreshCounter = 0;
//            this.setMapCenter(this.mapCenterLockMode, (float) var1, var2);
//        }
//
//    }
//
//    private void setMapCenter(AiriaMapWidget.MapCenterLock var1, float var2, boolean var3) {
//        if (!this.isTouching) {
//            if (var2 == -1.0F) {
//                var2 = this.map.getCameraPosition().zoom;
//            }
//
//            DJICameraUpdate var4 = null;
//            float var5 = this.map.getCameraPosition().getBearing();
//            DJICameraPosition var6 = null;
//            if (MapCenterLock.AIRCRAFT == var1 && this.aircraftMarker != null) {
//                var6 = (new com.dji.mapkit.core.models.DJICameraPosition.Builder()).bearing(var5).target(this.aircraftMarker.getPosition()).zoom(var2).build();
//            } else if (MapCenterLock.HOME == var1 && this.homeMarker != null) {
//                var6 = (new com.dji.mapkit.core.models.DJICameraPosition.Builder()).bearing(var5).target(this.homeMarker.getPosition()).zoom(var2).build();
//            }
//
//            if (var6 != null) {
//                var4 = DJICameraUpdateFactory.newCameraPosition(var6);
//            }
//
//            if (var4 != null) {
//                if (var3) {
//                    this.map.animateCamera(var4);
//                } else {
//                    this.map.moveCamera(var4);
//                }
//            }
//
//            this.autoFrameMapBounds();
//        }
//
//    }
//
//    private void autoFrameMapBounds() {
//        if (this.isAutoFrameMapBounds) {
//            ArrayList var1;
//            var1 = new ArrayList();
//            if (this.homeMarker != null && this.aircraftMarker != null) {
//                double var2 = 2.0E-4D;
//                AiriaMapWidget.MapCenterLock var4;
//                double var6;
//                double var13;
//                if ((var4 = this.mapCenterLockMode) == AiriaMapWidget.MapCenterLock.AIRCRAFT) {
//                    var1.add(new DJILatLng(this.aircraftLat, this.aircraftLng));
//                    if ((var13 = this.homeLat) > this.aircraftLat) {
//                        var13 += var2;
//                    } else {
//                        var13 -= var2;
//                    }
//
//                    if ((var6 = this.homeLng) > this.aircraftLng) {
//                        var2 += var6;
//                    } else {
//                        var2 = var6 - var2;
//                    }
//
//                    var1.add(new DJILatLng(var13, var2));
//                    var1.add(new DJILatLng((var6 = this.aircraftLat) - (var13 - var6), (var13 = this.aircraftLng) - (var2 - var13)));
//                } else if (var4 == AiriaMapWidget.MapCenterLock.HOME) {
//                    var1.add(new DJILatLng(this.homeLat, this.homeLng));
//                    if ((var13 = this.aircraftLat) > this.homeLat) {
//                        var13 += var2;
//                    } else {
//                        var13 -= var2;
//                    }
//
//                    if ((var6 = this.aircraftLng) > this.homeLng) {
//                        var2 += var6;
//                    } else {
//                        var2 = var6 - var2;
//                    }
//
//                    var1.add(new DJILatLng(var13, var2));
//                    var1.add(new DJILatLng((var6 = this.homeLat) - (var13 - var6), (var13 = this.homeLng) - (var2 - var13)));
//                } else if (var4 == AiriaMapWidget.MapCenterLock.NONE) {
//                    if ((var13 = this.aircraftLat) > (var6 = this.homeLat)) {
//                        var13 += var2;
//                        var6 -= var2;
//                    } else {
//                        var13 -= var2;
//                        var6 += var2;
//                    }
//
//                    double var10001;
//                    double var8;
//                    double var10;
//                    if ((var8 = this.aircraftLng) > (var10 = this.homeLng)) {
//                        var10001 = var2;
//                        var2 += var8;
//                        var8 = var10 - var10001;
//                    } else {
//                        var10001 = var2;
//                        var2 = var8 - var2;
//                        var8 = var10 + var10001;
//                    }
//
//                    var1.add(new DJILatLng(var13, var2));
//                    var1.add(new DJILatLng(var6, var8));
//                }
//            } else {
//                if (this.homeMarker != null) {
//                    var1.add(new DJILatLng(this.homeLat, this.homeLng));
//                }
//
//                if (this.aircraftMarker != null) {
//                    var1.add(new DJILatLng(this.aircraftLat, this.aircraftLng));
//                }
//            }
//
//            if (var1.size() > 0) {
//                AiriaMapWidget var10000 = this;
//                DJILatLngBounds var12 = DJILatLngBounds.fromLatLngs(var1);
//                var10000.map.animateCamera(DJICameraUpdateFactory.newLatLngBounds(var12, 0, 100));
//            }
//
//        }
//    }
//
//    @Override
//    public void initKey() {
//        this.aircraftLatitudeKey = FlightControllerKey.create(FlightControllerKey.AIRCRAFT_LOCATION_LATITUDE);
//        this.aircraftLongitudeKey = FlightControllerKey.create(FlightControllerKey.AIRCRAFT_LOCATION_LONGITUDE);
//        this.aircraftHeadingKey = FlightControllerKey.create(FlightControllerKey.COMPASS_HEADING);
//        this.homeLatitudeKey = FlightControllerKey.create(FlightControllerKey.HOME_LOCATION_LATITUDE);
//        this.homeLongitudeKey = FlightControllerKey.create(FlightControllerKey.HOME_LOCATION_LONGITUDE);
//        this.gimbalYawKey = GimbalKey.create(GimbalKey.YAW_ANGLE_WITH_AIRCRAFT_IN_DEGREE);
//        this.connectionKey = ProductKey.create(ProductKey.CONNECTION);
//        this.flightControllerSerialNumberKey = FlightControllerKey.create(FlightControllerKey.SERIAL_NUMBER);
//        this.addDependentKey(this.aircraftLatitudeKey);
//        this.addDependentKey(this.aircraftLongitudeKey);
//        this.addDependentKey(this.aircraftHeadingKey);
//        this.addDependentKey(this.homeLatitudeKey);
//        this.addDependentKey(this.homeLongitudeKey);
//        this.addDependentKey(this.gimbalYawKey);
//        this.addDependentKey(this.connectionKey);
//        this.addDependentKey(this.flightControllerSerialNumberKey);
//    }
//
//    @Override
//    public void initView(Context var1, AttributeSet var2, int var3) {
//        super.initView(var1, var2, var3);
//        View.inflate(var1, layout.widget_map, this);
//        this.initLegend();
//        this.initUserLoginStatus();
//        if (this.aircraftBitmap == null) {
//            this.aircraftBitmap = BitmapFactory.decodeResource(this.getResources(), drawable.ic_compass_aircraft);
//        }
//
//        if (towerBitmap == null) {
//            this.towerBitmap = BitmapFactory.decodeResource(this.getResources(), R.mipmap-hdpi.icon_map_tower);
//        }
//
//        if (this.homeBitmap == null) {
//            this.homeBitmap = BitmapFactory.decodeResource(this.getResources(), drawable.ic_compass_home);
//        }
//
//        if (this.gimbalYawBitmap == null) {
//            this.gimbalYawBitmap = BitmapFactory.decodeResource(this.getResources(), drawable.ic_map_gimbal_yaw);
//        }
//
//        this.selfUnlockedImg = DJIBitmapDescriptorFactory.fromBitmap(BitmapFactory.decodeResource(this.getResources(), drawable.unlock));
//        this.selfLockedImg = DJIBitmapDescriptorFactory.fromBitmap(BitmapFactory.decodeResource(this.getResources(), drawable.lock));
//        this.customUnlockEnabledImg = DJIBitmapDescriptorFactory.fromBitmap(BitmapFactory.decodeResource(this.getResources(), drawable.unlock));
//        this.customUnlockSentToAircraftImg = DJIBitmapDescriptorFactory.fromBitmap(BitmapFactory.decodeResource(this.getResources(), drawable.lock));
//        this.updateHomeCountry();
//        this.visibleFlyZoneSet = new HashSet();
//        this.initDefaultFlyZoneColors();
//        this.initFlyZoneLegend();
//    }
//
//    @Override
//    public void transformValue(Object var1, DJIKey var2) {
//        if (var2.equals(this.aircraftLatitudeKey)) {
//            this.aircraftLat = (Double) var1;
//        } else if (var2.equals(this.aircraftLongitudeKey)) {
//            this.aircraftLng = (Double) var1;
//        } else if (var2.equals(this.aircraftHeadingKey)) {
//            this.aircraftHeading = (Float) var1;
//        } else if (var2.equals(this.homeLatitudeKey)) {
//            this.homeLat = (Double) var1;
//        } else if (var2.equals(this.homeLongitudeKey)) {
//            this.homeLng = (Double) var1;
//        } else if (var2.equals(this.gimbalYawKey)) {
//            this.gimbalHeading = (Float) var1;
//        } else if (var2.equals(this.flightControllerSerialNumberKey)) {
//            this.flightControllerSerialNumber = (String) var1;
//        }
//
//    }
//
//    @Override
//    protected BaseWidgetAppearances getWidgetAppearances() {
//        return null;
//    }
//
//    @Override
//    public void updateWidget(DJIKey var1) {
//        if (!var1.equals(this.aircraftLatitudeKey) && !var1.equals(this.aircraftLongitudeKey)) {
//            if (var1.equals(this.aircraftHeadingKey)) {
//                DJIMap var2;
//                if ((this.aircraftHeading >= 0.0F && this.aircraftMarkerHeading >= 0.0F || this.aircraftHeading <= 0.0F && this.aircraftMarkerHeading <= 0.0F) && (var2 = this.map) != null) {
//                    this.animateAircraftHeading(this.aircraftMarkerHeading, this.aircraftHeading - var2.getCameraPosition().bearing);
//                } else {
//                    this.setAircraftHeading();
//                }
//            } else {
//                if (var1.equals(this.homeLatitudeKey) || var1.equals(this.homeLongitudeKey)) {
//                    this.updateHomeLocation();
//                    return;
//                }
//
//                if (!var1.equals(this.gimbalYawKey)) {
//                    if (var1.equals(this.connectionKey)) {
//                        this.getFlyZones();
//                    }
//
//                    return;
//                }
//            }
//
//            this.setGimbalHeading();
//        } else {
//            this.updateAircraftLocation();
//        }
//    }
//
//    @Override
//    public void destroy() {
//        this.flyZoneManagerInitialized = false;
//        if (DJISDKManager.getInstance().getFlyZoneManager() != null) {
//            DJISDKManager.getInstance().getFlyZoneManager().setFlyZoneStateCallback((Callback) null);
//        }
//
//        if (aircraftBitmap != null && !aircraftBitmap.isRecycled()) {
//            aircraftBitmap.recycle();
//        }
//        if (towerBitmap != null && !towerBitmap.isRecycled()) {
//            towerBitmap.recycle();
//        }
//        if (gimbalYawBitmap != null && !gimbalYawBitmap.isRecycled()) {
//            gimbalYawBitmap.recycle();
//        }
//        this.visibleFlyZoneSet = null;
//        AlertDialog var1;
//        if ((var1 = this.alertDialog) != null) {
//            var1.cancel();
//            this.alertDialog = null;
//        }
//        towerMaps.clear();
//        map.clear();
//        super.destroy();
//    }
//
//    public void setGimbalAttitudeVisible(boolean var1) {
//        this.isGimbalYawVisible = var1;
//        DJIMarker var2;
//        if ((var2 = this.gimbalYawMarker) != null) {
//            var2.setVisible(var1);
//        }
//
//    }
//
//    public boolean isGimbalAttitudeVisible() {
//        return this.isGimbalYawVisible;
//    }
//
//    public void setAircraftBitmap(Bitmap var1) {
//        this.setAircraftBitmap(var1, this.aircraftIconAnchorX, this.aircraftIconAnchorY);
//    }
//
//    public void setAircraftBitmap(Bitmap var1, float var2, float var3) {
//        this.aircraftIconAnchorX = var2;
//        this.aircraftIconAnchorY = var3;
//        this.aircraftBitmap = var1;
//        if (this.aircraftMarker != null) {
//            DJIBitmapDescriptor var4 = DJIBitmapDescriptorFactory.fromBitmap(this.aircraftBitmap);
//            this.aircraftMarker.setIcon(var4);
//            this.aircraftMarker.setAnchor(this.aircraftIconAnchorX, this.aircraftIconAnchorY);
//            this.setAircraftHeading();
//        }
//
//    }
//
//    public Bitmap getAircraftBitmap() {
//        return this.aircraftBitmap;
//    }
//
//    public void setGimbalAttitudeBitmap(Bitmap var1) {
//        this.gimbalYawBitmap = var1;
//        if (this.gimbalYawMarker != null) {
//            AiriaMapWidget var10000 = this;
//            AiriaMapWidget var10001 = this;
//            DJIBitmapDescriptor var2 = DJIBitmapDescriptorFactory.fromBitmap(this.gimbalYawBitmap);
//            var10001.gimbalYawMarker.setIcon(var2);
//            var10000.setGimbalHeading();
//        }
//
//    }
//
//    public Bitmap getGimbalAttitudeBitmap() {
//        return this.gimbalYawBitmap;
//    }
//
//    public void setHomeVisible(boolean var1) {
//        this.isHomeVisible = var1;
//        DJIMarker var2;
//        if ((var2 = this.homeMarker) != null) {
//            var2.setVisible(var1);
//        }
//
//    }
//
//    public boolean isHomeVisible() {
//        return this.isHomeVisible;
//    }
//
//    public void setHomeBitmap(Bitmap var1) {
//        this.setHomeBitmap(var1, this.homeIconAnchorX, this.homeIconAnchorY);
//    }
//
//    public void setHomeBitmap(Bitmap var1, float var2, float var3) {
//        this.homeBitmap = var1;
//        this.homeIconAnchorX = var2;
//        this.homeIconAnchorY = var3;
//        if (this.homeMarker != null) {
//            DJIBitmapDescriptor var4 = DJIBitmapDescriptorFactory.fromBitmap(var1);
//            this.homeMarker.setIcon(var4);
//            this.homeMarker.setAnchor(this.homeIconAnchorX, this.homeIconAnchorY);
//        }
//
//    }
//
//    public Bitmap getHomeBitmap() {
//        return this.homeBitmap;
//    }
//
//    public void showDJIAccountLoginIndicator(boolean var1) {
//        this.isLoginIndicatorVisible = var1;
//        this.handleLoginIndicatorVisibility();
//    }
//
//    public boolean isDJIAccountLoginIndicatorVisible() {
//        return this.isLoginIndicatorVisible;
//    }
//
//    public void showFlyZoneLegend(boolean var1) {
//        this.isFlyZoneLegendVisible = var1;
//        if (var1) {
//            this.legendRelativeLayout.setVisibility(VISIBLE);
//        } else {
//            this.legendRelativeLayout.setVisibility(GONE);
//        }
//
//    }
//
//    public void setFlyZoneColor(FlyZoneCategory var1, @ColorInt int var2) {
//        this.flyZoneColorMap.put(var1, var2);
//        this.getFlyZones();
//        this.updateFlyZoneLegend();
//    }
//
//    @ColorInt
//    public int getFlyZoneColor(FlyZoneCategory var1) {
//        return (Integer) this.flyZoneColorMap.get(var1);
//    }
//
//    public void setFlyZoneAlpha(FlyZoneCategory var1, int var2) {
//        this.flyZoneAlphaMap.put(var1, var2);
//    }
//
//    public int getFlyZoneAlpha(FlyZoneCategory var1) {
//        return (Integer) this.flyZoneAlphaMap.get(var1);
//    }
//
//    public void setFlyZoneBorderWidth(float var1) {
//        this.flyZoneBorderWidth = var1;
//        this.getFlyZones();
//        if (this.isCustomUnlockZonesVisible()) {
//            this.verifyUserAndGetCustomUnlockZones();
//        }
//
//    }
//
//    public float getFlyZoneBorderWidth() {
//        return this.flyZoneBorderWidth;
//    }
//
//    @ColorInt
//    public int getSelfUnlockColor() {
//        return this.selfUnlockColor;
//    }
//
//    public void setSelfUnlockColor(@ColorInt int var1) {
//        this.selfUnlockColor = var1;
//        this.getFlyZones();
//        this.updateLegendColor(this.selfUnlockLegend, var1);
//    }
//
//    public void setCustomUnlockFlyZoneOverlayColor(@ColorInt int var1) {
//        this.customUnlockColor = var1;
//        this.verifyUserAndGetCustomUnlockZones();
//        this.updateLegendColor(this.customUnlockLegend, var1);
//    }
//
//    public void setCustomUnlockFlyZoneSentToAircraftOverlayColor(@ColorInt int var1) {
//        this.customUnlockSentToAircraftColor = var1;
//        this.verifyUserAndGetCustomUnlockZones();
//        this.updateLegendColor(this.customUnlockOnAircraftLegend, var1);
//    }
//
//    public void setCustomUnlockFlyZoneEnabledOverlayColor(@ColorInt int var1) {
//        this.customUnlockEnabledColor = var1;
//        this.verifyUserAndGetCustomUnlockZones();
//        this.updateLegendColor(this.customUnlockEnabledLegend, var1);
//    }
//
//    @ColorInt
//    public int getCustomUnlockFlyZoneOverlayColor() {
//        return this.customUnlockColor;
//    }
//
//    @ColorInt
//    public int getCustomUnlockFlyZoneSentToAircraftOverlayColor() {
//        return this.customUnlockSentToAircraftColor;
//    }
//
//    @ColorInt
//    public int getCustomUnlockFlyZoneEnabledOverlayColor() {
//        return this.customUnlockEnabledColor;
//    }
//
//    public int getCustomUnlockFlyZoneOverlayAlpha() {
//        return this.customUnlockColorAlpha;
//    }
//
//    public void setCustomUnlockFlyZoneOverlayAlpha(int var1) {
//        this.customUnlockColorAlpha = var1;
//        this.verifyUserAndGetCustomUnlockZones();
//    }
//
//    public int getCustomUnlockFlyZoneSentToAircraftOverlayAlpha() {
//        return this.customUnlockSentToAircraftColorAlpha;
//    }
//
//    public void setCustomUnlockFlyZoneSentToAircraftOverlayAlpha(int var1) {
//        this.customUnlockSentToAircraftColorAlpha = var1;
//        this.verifyUserAndGetCustomUnlockZones();
//    }
//
//    public int getCustomUnlockFlyZoneEnabledOverlayAlpha() {
//        return this.customUnlockEnabledColorAlpha;
//    }
//
//    public void setCustomUnlockFlyZoneEnabledOverlayAlpha(int var1) {
//        this.customUnlockEnabledColorAlpha = var1;
//        this.verifyUserAndGetCustomUnlockZones();
//    }
//
//    public int getSelfUnlockAlpha() {
//        return this.selfUnlockAlpha;
//    }
//
//    public void setSelfUnlockAlpha(int var1) {
//        this.selfUnlockAlpha = var1;
//        this.getFlyZones();
//    }
//
//    @ColorInt
//    public int getMaximumHeightColor() {
//        return this.maximumHeightColor;
//    }
//
//    public void setMaximumHeightColor(@ColorInt int var1) {
//        this.maximumHeightColor = var1;
//        this.getFlyZones();
//    }
//
//    public int getMaximumHeightAlpha() {
//        return this.maximumHeightAlpha;
//    }
//
//    public void setMaximumHeightAlpha(int var1) {
//        this.maximumHeightAlpha = var1;
//        this.getFlyZones();
//    }
//
//    public void showCustomUnlockZones(boolean var1) {
//        this.customUnlockZonesVisibility = var1;
//        this.verifyUserAndGetCustomUnlockZones();
//    }
//
//    public boolean isCustomUnlockZonesVisible() {
//        return this.customUnlockZonesVisibility;
//    }
//
//    public void setFlyZoneVisible(FlyZoneCategory var1, boolean var2) {
//        if (var2) {
//            this.visibleFlyZoneSet.add(var1);
//        } else {
//            this.visibleFlyZoneSet.remove(var1);
//        }
//
//        if (this.visibleFlyZoneSet.size() > 0) {
//            this.getFlyZones();
//        } else {
//            this.hideFlyZones();
//        }
//
//    }
//
//    public boolean isFlyZoneVisible(FlyZoneCategory var1) {
//        return this.visibleFlyZoneSet.contains(var1);
//    }
//
//    public void showAllFlyZones() {
//        this.visibleFlyZoneSet = new HashSet();
//        this.visibleFlyZoneSet.add(FlyZoneCategory.AUTHORIZATION);
//        this.visibleFlyZoneSet.add(FlyZoneCategory.WARNING);
//        this.visibleFlyZoneSet.add(FlyZoneCategory.ENHANCED_WARNING);
//        this.visibleFlyZoneSet.add(FlyZoneCategory.RESTRICTED);
//        this.getFlyZones();
//    }
//
//    public void hideAllFlyZones() {
//        this.visibleFlyZoneSet = new HashSet();
//        this.hideFlyZones();
//    }
//
//    public void setTapToUnlockEnabled(boolean var1) {
//        this.isFlyZoneUnlockingEnabled = var1;
//        Iterator var2 = this.flyZoneLockedMarkerMap.values().iterator();
//
//        while (var2.hasNext()) {
//            ((DJIMarker) var2.next()).setVisible(var1);
//        }
//
//        Iterator var3 = this.flyZoneUnlockedMarkerMap.values().iterator();
//
//        while (var3.hasNext()) {
//            ((DJIMarker) var3.next()).setVisible(var1);
//        }
//
//    }
//
//    public boolean isTapToUnlockEnabled() {
//        return this.isFlyZoneUnlockingEnabled;
//    }
//
//    public void setSelfUnlockedBitmap(Bitmap var1) {
//        this.selfUnlockedImg = DJIBitmapDescriptorFactory.fromBitmap(var1);
//        Map var2;
//        if ((var2 = this.flyZoneUnlockedMarkerMap) != null && !var2.isEmpty()) {
//            Iterator var3 = this.flyZoneUnlockedMarkerMap.values().iterator();
//
//            while (var3.hasNext()) {
//                DJIMarker var10000 = (DJIMarker) var3.next();
//                var10000.setIcon(this.selfUnlockedImg);
//                var10000.setAnchor(this.selfUnlockedImgXAnchor, this.selfUnlockedImgYAnchor);
//            }
//        }
//
//    }
//
//    public void setSelfUnlockedBitmap(Bitmap var1, float var2, float var3) {
//        this.selfUnlockedImgXAnchor = var2;
//        this.selfUnlockedImgYAnchor = var3;
//        this.setSelfUnlockedBitmap(var1);
//    }
//
//    public void setSelfLockedBitmap(Bitmap var1) {
//        this.selfLockedImg = DJIBitmapDescriptorFactory.fromBitmap(var1);
//        Map var2;
//        if ((var2 = this.flyZoneLockedMarkerMap) != null && !var2.isEmpty()) {
//            Iterator var3 = this.flyZoneLockedMarkerMap.values().iterator();
//
//            while (var3.hasNext()) {
//                DJIMarker var10000 = (DJIMarker) var3.next();
//                var10000.setIcon(this.selfLockedImg);
//                var10000.setAnchor(this.selfLockedImgXAnchor, this.selfLockedImgYAnchor);
//            }
//        }
//
//    }
//
//    public void setSelfLockedBitmap(Bitmap var1, float var2, float var3) {
//        this.selfLockedImgXAnchor = var2;
//        this.selfLockedImgYAnchor = var3;
//        this.setSelfLockedBitmap(var1);
//    }
//
//    public void setCustomUnlockEnabledBitmap(Bitmap var1) {
//        this.customUnlockEnabledImg = DJIBitmapDescriptorFactory.fromBitmap(var1);
//        this.verifyUserAndGetCustomUnlockZones();
//    }
//
//    public void setCustomUnlockEnabledBitmap(Bitmap var1, float var2, float var3) {
//        this.customUnlockImgEnabledXAnchor = var2;
//        this.customUnlockImgEnabledYAnchor = var3;
//    }
//
//    public void setCustomUnlockSentToAircraftBitmap(Bitmap var1) {
//        this.customUnlockSentToAircraftImg = DJIBitmapDescriptorFactory.fromBitmap(var1);
//        this.verifyUserAndGetCustomUnlockZones();
//    }
//
//    public void setCustomUnlockSentToAircraftBitmap(Bitmap var1, float var2, float var3) {
//        this.customUnlockSentToAircraftImgXAnchor = var2;
//        this.customUnlockSentToAircraftImgYAnchor = var3;
//        this.setCustomUnlockSentToAircraftBitmap(var1);
//    }
//
//    public void syncCustomUnlockZones() {
//        this.sendCustomUnlockZonesToAircraft();
//    }
//
//    public void setDirectionToHomeVisible(boolean var1) {
//        this.homeDirectionEnabled = var1;
//        this.updateHomeDirection();
//    }
//
//    public boolean isDirectionToHomeVisible() {
//        return this.homeDirectionEnabled;
//    }
//
//    public void setDirectionToHomeColor(@ColorInt int var1) {
//        this.homeDirectionColor = var1;
//        DJIPolyline var2;
//        if (this.homeDirectionEnabled && (var2 = this.homeLine) != null) {
//            var2.setColor(var1);
//        }
//
//    }
//
//    @ColorInt
//    public int getDirectionToHomeColor() {
//        return this.homeDirectionColor;
//    }
//
//    public void setDirectionToHomeWidth(float var1) {
//        this.homeDirectionWidth = var1;
//        DJIPolyline var2;
//        if (this.homeDirectionEnabled && (var2 = this.homeLine) != null) {
//            var2.setWidth(var1);
//        }
//
//    }
//
//    public float getDirectionToHomeWidth() {
//        return this.homeDirectionWidth;
//    }
//
//    public void clearFlightPath() {
//        if (this.flightPathLine != null) {
//            this.flightPathPoints.clear();
//            this.flightPathLine.remove();
//            this.flightPathLine = null;
//            this.updateFlightPath();
//        }
//    }
//
//    public void setFlightPathVisible(boolean var1) {
//        this.flightPathEnabled = var1;
//        this.refreshFlightPath();
//    }
//
//    public boolean isFlightPathVisible() {
//        return this.flightPathEnabled;
//    }
//
//    public void setFlightPathColor(@ColorInt int var1) {
//        this.flightPathColor = var1;
//        DJIPolyline var2;
//        if (this.flightPathEnabled && (var2 = this.flightPathLine) != null) {
//            var2.setColor(this.flightPathColor);
//        }
//
//    }
//
//    @ColorInt
//    public int getFlightPathColor() {
//        return this.flightPathColor;
//    }
//
//    public void setFlightPathWidth(float var1) {
//        this.flightPathWidth = var1;
//        DJIPolyline var2;
//        if (this.flightPathEnabled && (var2 = this.flightPathLine) != null) {
//            var2.setWidth(this.flightPathWidth);
//        }
//
//    }
//
//    public float getFlightPathWidth() {
//        return this.flightPathWidth;
//    }
//
////    public void initHereMap(final AiriaMapWidget.OnMapReadyListener var1) {
////        a.a("here");
////        MapEngine.getInstance().init(new ApplicationContext(super.context), new OnEngineInitListener() {
////            public void onEngineInitializationCompleted(Error var1x) {
////                if (var1x == Error.NONE) {
////                    HereProvider var4;
////                    var4 = new HereProvider.<init>();
////                    MapkitOptions var2 = (new com.dji.mapkit.core.MapkitOptions.Builder()).addMapProvider(4).build();
////                    AiriaMapWidget var10002 = AiriaMapWidget.this;
////                    var10002.mapView = var4.dispatchMapViewRequest(AiriaMapWidget.access$2200(var10002), var2);
////                    AiriaMapWidget var10001 = AiriaMapWidget.this;
////                    var10001.addView((ViewGroup)var10001.mapView, 0);
////                    AiriaMapWidget.this.mapView.getDJIMapAsync(new OnDJIMapReadyCallback() {
////                        public void onDJIMapReady(DJIMap var1x) {
////                            AiriaMapWidget.this.map = var1x;
////                            <undefinedtype> var2;
////                            AiriaMapWidget.this.postInit(var1);
////                        }
////                    });
////                } else if (var1x != null) {
////                    String var10000 = "" + var1x.name();
////                    Object[] var3 = new Object[0];
////                    DJILog.e("MapWidget", var10000, var3);
////                    var10000 = "" + var1x.getDetails();
////                    var3 = new Object[0];
////                    DJILog.e("MapWidget", var10000, var3);
////                    var10000 = "" + var1x.getStackTrace();
////                    var3 = new Object[0];
////                    DJILog.e("MapWidget", var10000, var3);
////                    throw new MapkitInitializerException(var1x.getDetails());
////                }
////
////            }
////        });
////    }
//
////    public void initGoogleMap(final AiriaMapWidget.OnMapReadyListener var1) {
////        a.a("google");
////        GoogleProvider var10004 = new GoogleProvider();
////        MapkitOptions var2 = (new com.dji.mapkit.core.MapkitOptions.Builder()).addMapProvider(1).build();
////        this.mapView = var10004.dispatchMapViewRequest(super.context, var2);
////        this.addView((ViewGroup)this.mapView, 0);
////        this.mapView.getDJIMapAsync(new OnDJIMapReadyCallback() {
////            public void onDJIMapReady(DJIMap var1x) {
////                AiriaMapWidget.this.map = var1x;
////                AiriaMapWidget.this.postInit(var1);
////            }
////        });
////    }
//
//    public void initAMap(final AiriaMapWidget.OnMapReadyListener var1) {
//        a.a("amap");
//        AMapProvider var10004 = new AMapProvider();
//        MapkitOptions var2 = (new com.dji.mapkit.core.MapkitOptions.Builder()).addMapProvider(2).build();
//        this.mapView = var10004.dispatchMapViewRequest(super.context, var2);
//        this.addView((ViewGroup) this.mapView, 0);
//        this.mapView.getDJIMapAsync(new OnDJIMapReadyCallback() {
//            @Override
//            public void onDJIMapReady(DJIMap var1x) {
//                AiriaMapWidget.this.map = var1x;
//                AiriaMapWidget.this.postInit(var1);
//            }
//        });
//    }
//
//    public void initMapboxMap(final AiriaMapWidget.OnMapReadyListener var1, String var2) {
//        a.a("mapbox");
//        Mapkit.mapboxAccessToken(var2);
//        MapboxProvider var10004 = new MapboxProvider();
//        MapkitOptions var3 = (new com.dji.mapkit.core.MapkitOptions.Builder()).addMapProvider(3).build();
//        this.mapView = var10004.dispatchMapViewRequest(super.context, var3);
//        this.addView((ViewGroup) this.mapView, 0);
//        this.mapView.getDJIMapAsync(new OnDJIMapReadyCallback() {
//            @Override
//            public void onDJIMapReady(DJIMap var1x) {
//                AiriaMapWidget.this.map = var1x;
//                AiriaMapWidget.this.postInit(var1);
//            }
//        });
//    }
//
//    @Override
//    public void onClick(View var1) {
//        if (var1.getId() == id.button_user_log_in) {
//            this.handleLoginButtonClick();
//        }
//
//    }
//
//    public void setDialogTheme(@StyleRes int var1) {
//        this.alertDialogTheme = var1;
//    }
//
//    public DJIMap getMap() {
//        return this.map;
//    }
//
//
//    @Override
//    public boolean onTouch(View var1, MotionEvent var2) {
//        int var3;
//        if ((var3 = var2.getAction()) != 0) {
//            if (var3 == 1) {
//                this.isTouching = false;
//            }
//        } else {
//            this.isTouching = true;
//        }
//
//        return true;
//    }
//
//    public void setMapCenterLock(AiriaMapWidget.MapCenterLock var1) {
//        this.mapCenterLockMode = var1;
//        this.setMapCenter(var1, -1.0F, true);
//    }
//
//    public void setOnMarkerClickListener(OnMarkerClickListener var1) {
//        this.onMarkerClickListener = var1;
//    }
//
//    public void setAutoFrameMap(boolean var1) {
//        this.isAutoFrameMapBounds = var1;
//        this.autoFrameMapBounds();
//    }
//
//    public void onCreate(Bundle var1) {
//        DJIMapViewInternal var2;
//        if ((var2 = this.mapView) != null) {
//            var2.onCreate(var1);
//        }
//
//    }
//
//    public void onResume() {
//        DJIMapViewInternal var1;
//        if ((var1 = this.mapView) != null) {
//            var1.onResume();
//        }
//
//    }
//
//    public void onPause() {
//        DJIMapViewInternal var1;
//        if ((var1 = this.mapView) != null) {
//            var1.onPause();
//        }
//
//    }
//
//    public void onDestroy() {
//        DJIMapViewInternal var2;
//        if ((var2 = this.mapView) != null) {
//            try {
//                var2.onDestroy();
//            } catch (NullPointerException var1) {
//                String var10000 = "Error while attempting MapView.onDestroy(), ignoring exception" + var1;
//                Object[] var3 = new Object[0];
//                DJILog.e("MapWidget", var10000, var3);
//            }
//        }
//
//    }
//
//    public void onSaveInstanceState(Bundle var1) {
//        DJIMapViewInternal var2;
//        if ((var2 = this.mapView) != null) {
//            var2.onSaveInstanceState(var1);
//        }
//
//    }
//
//    public void onLowMemory() {
//        DJIMapViewInternal var1;
//        if ((var1 = this.mapView) != null) {
//            var1.onLowMemory();
//        }
//
//    }
//
//    public static enum MapCenterLock {
//        NONE,
//        AIRCRAFT,
//        HOME;
//
//        private MapCenterLock() {
//        }
//    }
//
//    public interface OnMapReadyListener {
//        void onMapReady(@NonNull DJIMap var1);
//    }
//}
//
