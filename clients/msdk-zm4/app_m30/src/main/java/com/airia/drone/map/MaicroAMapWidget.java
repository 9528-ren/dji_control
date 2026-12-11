package com.airia.drone.map;

import android.content.Context;
import android.location.Location;
import android.os.Bundle;
import android.os.Environment;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.constraintlayout.widget.ConstraintLayout;

import com.airia.drone.R;
import com.airia.drone.application.App;
import com.airia.drone.core.AiriaDroneController;
import com.airia.drone.data.AiriaDroneStatus;
import com.airia.drone.ui.view.TowerMarkView;
import com.amap.api.location.AMapLocation;
import com.amap.api.location.AMapLocationClient;
import com.amap.api.location.AMapLocationClientOption;
import com.amap.api.location.AMapLocationListener;
import com.amap.api.maps.AMap;
import com.amap.api.maps.AMapOptions;
import com.amap.api.maps.CameraUpdateFactory;
import com.amap.api.maps.CoordinateConverter;
import com.amap.api.maps.MapView;
import com.amap.api.maps.MapsInitializer;
import com.amap.api.maps.UiSettings;
import com.amap.api.maps.model.BitmapDescriptor;
import com.amap.api.maps.model.BitmapDescriptorFactory;
import com.amap.api.maps.model.LatLng;
import com.amap.api.maps.model.Marker;
import com.amap.api.maps.model.MarkerOptions;
import com.amap.api.maps.model.MyLocationStyle;
import com.amap.api.maps.model.Polyline;
import com.amap.api.maps.model.PolylineOptions;
import com.fczw.aipatrol.data.TaskInfo;
import com.fczw.aipatrol.data.TowerPointData;
import com.fczw.aipatrol.data.status.MaicroWorkState;
import com.fczw.aipatrol.data.status.TaskMode;
import com.fczw.aipatrol.data.status.TowerInspectStatus;
import com.fczw.aipatrol.util.AiriaThreadPoolManager;
import com.fczw.aipatrol.util.LocationUtils;
import com.fczw.aipatrol.wp.WayPointKit;
import com.tencent.mars.xlog.Log;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import dji.v5.utils.common.LogUtils;

public class MaicroAMapWidget extends ConstraintLayout implements View.OnTouchListener, AMapLocationListener {
    private static final String TAG = "MaicroAMapWidget";
    private MapView mMapView;
    private AMap aMap;
    private MyLocationStyle myLocationStyle;
    private Context mContext;
    private int maicroWorkState = MaicroWorkState.MAICRO_WORK_STATE_IDLE.state;

    private MarkerOptions markerOption;
    private List<Marker> markers = new ArrayList<>();
    private List<LatLng> latLngList;
    private CoordinateConverter converter;
    private boolean isMapMini = true;
    private boolean isTouching = false;
    private Polyline flightPathLine, updatePolyline;
    private onMarkerClickCallback onMarkerClickCallback;
    private LatLng currentDroneLatLng = new LatLng(32.0273749, 118.9158037);
    public LatLng currentRemoteLatLng = new LatLng(32.0273749, 118.9158037);
    private TowerMarkView towerMarkView;
    UiSettings uiSettings;
    private Marker droneMarker = null;

    private boolean isFirstToCenter = true;
    private int currentTaskMode = 0;

    private String currentWpTowerName;

    public MaicroAMapWidget(Context context) {
        super(context);
        initView(context);
    }

    public MaicroAMapWidget(Context context, AttributeSet attrs) {
        super(context, attrs);
        initView(context);
    }

    public MaicroAMapWidget(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        initView(context);
    }

    public void initView(@NonNull Context context) {
        View mapView = inflate(context, R.layout.maicro_widget_map, this);
        mMapView = mapView.findViewById(R.id.maicro_amap_view);
        initRCLocation(context);
    }

    public void setOnMarkerClickCallback(onMarkerClickCallback onMarkerClickCallback) {
        this.onMarkerClickCallback = onMarkerClickCallback;
    }

    @Override
    public boolean onTouch(View v, MotionEvent event) {
        switch (event.getAction()) {
            case MotionEvent.ACTION_DOWN:
                isTouching = true;
                break;

            case MotionEvent.ACTION_UP:
                isTouching = false;
                break;

            case MotionEvent.ACTION_MOVE:
            default:
                break;
        }
        return true;
    }

    public void initAMap(Context context, boolean isMapMini) {
        this.mContext = context;
        this.isMapMini = isMapMini;
        //指定离线地图存放路径
        MapsInitializer.sdcardDir = Environment.getExternalStorageDirectory().getAbsolutePath() + "/fczw/aipatrol/aMap/offline";
        File offline = new File(MapsInitializer.sdcardDir);
        if (!offline.exists()) {
            offline.mkdirs();
        }
        /*AiriaThreadPoolManager.execute(new Runnable() {
            @Override
            public void run() {
                FileUtil.copyAssetsDirToSDCard(context, "aMap", Environment.getExternalStorageDirectory().getAbsolutePath() + "/fczw/aipatrol");
            }
        });*/
        aMap = mMapView.getMap();

        // 显示实时交通状况
        aMap.setTrafficEnabled(true);
        //地图模式可选类型：MAP_TYPE_NORMAL,MAP_TYPE_SATELLITE,MAP_TYPE_NIGHT
        aMap.setMapType(AMap.MAP_TYPE_NORMAL);
        uiSettings = aMap.getUiSettings();
        uiSettings.setZoomPosition(AMapOptions.ZOOM_POSITION_RIGHT_CENTER);
        uiSettings.setMyLocationButtonEnabled(false);
        uiSettings.setZoomControlsEnabled(!isMapMini);
        uiSettings.setLogoBottomMargin(-50);
        uiSettings.setAllGesturesEnabled(!isMapMini);
        aMap.setOnMarkerClickListener(new AMap.OnMarkerClickListener() {
            @Override
            public boolean onMarkerClick(Marker marker) {
                if (maicroWorkState == MaicroWorkState.MAICRO_WORK_STATE_MAP.state) {
                    if (onMarkerClickCallback != null) {
                        Log.i(TAG, "onMarkerClick getIcons:" + marker.getIcons());
                        if (!marker.getIcons().get(0).equals(BitmapDescriptorFactory.fromResource(R.mipmap.icon_map_tower_orange_pd))) {

                            marker.setIcon(BitmapDescriptorFactory.fromResource(R.mipmap.icon_map_tower_orange_pd));

                            onMarkerClickCallback.onMarkerClick(marker, true);
                        } else {

                            marker.setIcon(BitmapDescriptorFactory.fromResource(R.mipmap.icon_map_tower_blue_pd));

                            onMarkerClickCallback.onMarkerClick(marker, false);
                        }
                    }
                }
                return true;
            }
        });
//        INaviInfoCallback iNaviInfoCallback = new INaviInfoCallback() {
//            @Override
//            public void onInitNaviFailure() {
//
//            }
//
//            @Override
//            public void onGetNavigationText(String s) {
//
//            }
//
//            @Override
//            public void onLocationChange(AMapNaviLocation aMapNaviLocation) {
//
//            }
//
//            @Override
//            public void onArriveDestination(boolean b) {
//
//            }
//
//            @Override
//            public void onStartNavi(int i) {
//
//            }
//
//            @Override
//            public void onCalculateRouteSuccess(int[] ints) {
//
//            }
//
//            @Override
//            public void onCalculateRouteFailure(int i) {
//
//            }
//
//            @Override
//            public void onStopSpeaking() {
//
//            }
//
//            @Override
//            public void onReCalculateRoute(int i) {
//
//            }
//
//            @Override
//            public void onExitPage(int i) {
//
//            }
//
//            @Override
//            public void onStrategyChanged(int i) {
//
//            }
//
//            @Override
//            public void onArrivedWayPoint(int i) {
//
//            }
//
//            @Override
//            public void onMapTypeChanged(int i) {
//
//            }
//
//            @Override
//            public void onNaviDirectionChanged(int i) {
//
//            }
//
//            @Override
//            public void onDayAndNightModeChanged(int i) {
//
//            }
//
//            @Override
//            public void onBroadcastModeChanged(int i) {
//
//            }
//
//            @Override
//            public void onScaleAutoChanged(boolean b) {
//
//            }
//
//            @Override
//            public View getCustomMiddleView() {
//                return null;
//            }
//
//            @Override
//            public View getCustomNaviView() {
//                return null;
//            }
//
//            @Override
//            public View getCustomNaviBottomView() {
//                return null;
//            }
//        };

//         aMap.setOnInfoWindowClickListener(new AMap.OnInfoWindowClickListener() {
//            @Override
//            public void onInfoWindowClick(Marker marker) {
//                Log.i(TAG, "onInfoWindowClick marker:" + marker);
//                if (onMarkerClickCallback == null && marker != null && marker.getPosition() != null) {
//                    LatLng targetLatLng = getGdGps(marker.getPosition());
//                    LatLng peopleLatlng = new LatLng(currentRemoteLatLng.latitude, currentRemoteLatLng.longitude);
//                    Log.i(TAG, "当前位置坐标" + peopleLatlng + "--》" + "目标位置坐标" + targetLatLng);
//                    AmapNaviParams params = new AmapNaviParams(new Poi("我的位置", peopleLatlng, ""), null, new Poi(marker.getSnippet() + marker.getTitle(), targetLatLng, ""), AmapNaviType.DRIVER);
//                    params.setUseInnerVoice(true);
//                    AmapNaviPage.getInstance().showRouteActivity(context, params, iNaviInfoCallback);
//                    marker.hideInfoWindow();
//                }
//            }
//        });

        //myLocationStyle = new MyLocationStyle();

//        myLocationStyle.myLocationType(MyLocationStyle.LOCATION_TYPE_SHOW);//只定位一次。
//        myLocationStyle.myLocationType(MyLocationStyle.LOCATION_TYPE_LOCATE);//定位一次，且将视角移动到地图中心点。
//        myLocationStyle.myLocationType(MyLocationStyle.LOCATION_TYPE_FOLLOW);//连续定位、且将视角移动到地图中心点，定位蓝点跟随设备移动。（1秒1次定位）
//        myLocationStyle.myLocationType(MyLocationStyle.LOCATION_TYPE_MAP_ROTATE);//连续定位、且将视角移动到地图中心点，地图依照设备方向旋转，定位点会跟随设备移动。（1秒1次定位）
//        myLocationStyle.myLocationType(MyLocationStyle.LOCATION_TYPE_LOCATION_ROTATE);//连续定位、且将视角移动到地图中心点，定位点依照设备方向旋转，并且会跟随设备移动。（1秒1次定位）默认执行此种模式。
//        //以下三种模式从5.1.0版本开始提供
//        myLocationStyle.myLocationType(MyLocationStyle.LOCATION_TYPE_LOCATION_ROTATE_NO_CENTER);//连续定位、蓝点不会移动到地图中心点，定位点依照设备方向旋转，并且蓝点会跟随设备移动。
//        myLocationStyle.myLocationType(MyLocationStyle.LOCATION_TYPE_FOLLOW_NO_CENTER);//连续定位、蓝点不会移动到地图中心点，并且蓝点会跟随设备移动。
//        myLocationStyle.myLocationType(MyLocationStyle.LOCATION_TYPE_MAP_ROTATE_NO_CENTER);//连续定位、蓝点不会移动到地图中心点，地图依照设备方向旋转，并且蓝点会跟随设备移动
//        myLocationStyle.interval(15000);
//        myLocationStyle.myLocationIcon(BitmapDescriptorFactory.fromResource(R.mipmap.ic_location_remote_mini));
//        myLocationStyle.strokeColor(Color.TRANSPARENT);// 设置圆形的边框颜色
//        myLocationStyle.radiusFillColor(Color.TRANSPARENT);// 设置圆形的填充颜色
//        myLocationStyle.strokeWidth(0.0f);// 设置圆形的边框粗细
        //设置定位蓝点的Style
//        aMap.setMyLocationStyle(myLocationStyle);
        // 设置为true表示启动显示定位蓝点，false表示隐藏定位蓝点并不进行定位，默认是false
//        aMap.setMyLocationEnabled(true);
        aMap.setOnMyLocationChangeListener(new AMap.OnMyLocationChangeListener() {
            @Override
            public void onMyLocationChange(Location location) {
                Log.i(TAG, "onMyLocationChange:" + location.toString());
                if (!LocationUtils.rightInChina(location.getLatitude(), location.getLongitude())) {
                    Log.i(TAG, "定位11");
                    currentRemoteLatLng = new LatLng(27.690469167, 102.16560267);//构造一个位置四川凉山
                } else {
                    Log.i(TAG, "定位22");
                    currentRemoteLatLng = new LatLng(location.getLatitude(), location.getLongitude());
                }
            }
        });
    }

    /**
     * Calling this method from the corresponding method in your activity is required for Google Maps.
     */
    public void onCreate(@Nullable Bundle saveInstanceState) {
        if (mMapView != null) {
            mMapView.onCreate(saveInstanceState);
        }
    }

    /**
     * Calling this method from the corresponding method in your activity is required for Google Maps.
     */
    public void onResume() {
        if (mMapView != null) {
            mMapView.onResume();
        }
        updateDroneMarker(currentDroneLatLng, true);
    }

    /**
     * Calling this method from the corresponding method in your activity is required for Google Maps.
     */
    public void onPause() {
        if (mMapView != null) {
            mMapView.onPause();
        }
    }

    /**
     * Calling this method from the corresponding method in your activity is required for Google Maps.
     */
    public void onDestroy() {
        if (locationClient != null) {
            locationClient.stopLocation();//停止定位
            locationClient.onDestroy();//销毁定位客户端，同时销毁本地定位服务
            locationClient = null;
        }
        releaseMarkers();
        releaseAddMarkerLine();
        converter = null;
        if (droneMarker != null) {
            droneMarker.destroy();
        }
        if (rcMarker != null) {
            rcMarker.destroy();
        }
        if (aMap != null) {
            aMap.clear();
            aMap.removecache();
        }
        if (mMapView != null) {
            try {
                mMapView.onDestroy();
            } catch (NullPointerException e) {
                LogUtils.e(TAG, "Error while attempting MapView.onDestroy(), ignoring exception" + e);
            }
        }
        if (mContext != null) {
            mContext = null;
        }
    }

    /**
     * Calling this method from the corresponding method in your activity is required for Google Maps.
     */
    public void onSaveInstanceState(@Nullable Bundle bundle) {
        if (mMapView != null) {
            mMapView.onSaveInstanceState(bundle);
        }
    }

    /**
     * Calling this method from the corresponding method in your activity is required for Google Maps.
     */
    public void onLowMemory() {
        if (mMapView != null) {
            mMapView.onLowMemory();
        }
    }

    public MapView getMapView() {
        return mMapView;
    }

    public AMap getAMap() {
        return aMap;
    }

    public LatLng getGdGps(LatLng o) {
        if (converter == null) {
            converter = new CoordinateConverter(App.getInstance().getApplication());
        }
        // CoordType.GPS 待转换坐标类型
        converter.from(CoordinateConverter.CoordType.GPS);
        // sourceLatLng待转换坐标点 LatLng类型
        converter.coord(o);
        // 执行转换操作
        return converter.convert();
    }

    /**
     * 显示航线管理选中航线的杆塔
     *
     * @param chosenTowerPointData 航线管理选中航线的杆塔
     */
    public void showChosenPointFileMapMarkers(List<TowerPointData> chosenTowerPointData) {
        releaseMarkers();
        for (int i = 0; i < chosenTowerPointData.size(); i++) {
            TowerPointData towerPointDatum = chosenTowerPointData.get(i);
            markerOption = new MarkerOptions().position(towerPointDatum.getTowerLatLng())
                    .title(towerPointDatum.getTowerName())
                    .snippet(towerPointDatum.getLineName())
                    .infoWindowEnable(false)
                    .anchor(0.5F, 0.5F)
                    .setGps(true)
                    .draggable(false);
            markerOption.icon(createMarkerIcon(towerPointDatum.getLineName() + towerPointDatum.getTowerName(), TowerInspectStatus.TOWER_NOT_INSPECT.status));
            if (towerPointDatum.isFinished()) {
                markerOption.icon(createMarkerIcon(towerPointDatum.getLineName() + towerPointDatum.getTowerName(), TowerInspectStatus.TOWER_INSPECTED.status));
            }
            Marker marker = aMap.addMarker(markerOption);
            if (marker != null) {
                markers.add(marker);
                Log.i(TAG, "添加位置坐标" + marker.getPosition());
            }
        }
        aMap.moveCamera(CameraUpdateFactory.newLatLngZoom(getGdGps(chosenTowerPointData.get(0).getTowerLatLng()), 16));
    }

    /**
     * 显示任务界面绑定的精细化巡检任务的杆塔详情，并用连接线连接；未巡检的显示蓝标，巡检完的显示绿标
     *
     * @param chosenTowerPointData 该任务关联的线路杆塔
     */
    public void showChosenTaskMapMarkers(List<TowerPointData> chosenTowerPointData) {
        releaseMarkers();
        for (int i = 0; i < chosenTowerPointData.size(); i++) {
            TowerPointData towerPointDatum = chosenTowerPointData.get(i);
            markerOption = new MarkerOptions().position(towerPointDatum.getTowerLatLng())
                    .title(towerPointDatum.getTowerName())
                    .snippet(towerPointDatum.getLineName())
                    .infoWindowEnable(false)
                    .anchor(0.5F, 0.5F)
                    .setGps(true)
                    .draggable(false);
            markerOption.icon(createMarkerIcon(towerPointDatum.getLineName() + towerPointDatum.getTowerName(), TowerInspectStatus.TOWER_NOT_INSPECT.status));
            if (towerPointDatum.isFinished()) {
                markerOption.icon(createMarkerIcon(towerPointDatum.getLineName() + towerPointDatum.getTowerName(), TowerInspectStatus.TOWER_INSPECTED.status));
            }
            Marker marker = aMap.addMarker(markerOption);
            if (marker != null) {
                markers.add(marker);
                Log.i(TAG, "添加位置坐标" + marker.getPosition());
            }
        }
        if (chosenTowerPointData.size() > 1) {
            latLngList = new ArrayList<>();
            for (TowerPointData tpd : chosenTowerPointData) {
                latLngList.add(getGdGps(tpd.getTowerLatLng()));
            }
            PolylineOptions polylineOptions = new PolylineOptions()
                    .addAll(latLngList)
                    .color(mContext.getResources().getColor(R.color.red))
                    .width(5);
            if (flightPathLine == null) {
                flightPathLine = aMap.addPolyline(polylineOptions);
            } else {
                flightPathLine.setPoints(latLngList);
            }
        }
    }

    /**
     * 地图选塔时显示的所有关联的航线
     *
     * @param chosenTowerPointData 任务关联航线或本地航线
     */
    public void showAllWaypointMapMarkers(List<TowerPointData> chosenTowerPointData, int maicroWorkState) {
        this.maicroWorkState = maicroWorkState;
        releaseMarkers();
        for (int i = 0; i < chosenTowerPointData.size(); i++) {
            TowerPointData towerPointDatum = chosenTowerPointData.get(i);
            markerOption = new MarkerOptions()
                    .position(towerPointDatum.getTowerLatLng())
                    .title(towerPointDatum.getTowerName())
                    .snippet(towerPointDatum.getLineName())
                    .infoWindowEnable(false)
                    .anchor(0.5F, 0.5F)
                    .setGps(true)
                    .draggable(false);
            markerOption.icon(createMarkerIcon(towerPointDatum.getLineName() + towerPointDatum.getTowerName(), TowerInspectStatus.TOWER_NOT_INSPECT.status));
            if (towerPointDatum.isFinished()) {
                markerOption.icon(createMarkerIcon(towerPointDatum.getLineName() + towerPointDatum.getTowerName(), TowerInspectStatus.TOWER_INSPECTED.status));
            }
            Marker marker = aMap.addMarker(markerOption);
            if (marker != null) {
                markers.add(marker);
                Log.i(TAG, "添加位置坐标" + marker.getPosition());
            }
        }
    }


    /**
     * 显示任务已经巡检的杆塔
     * 1. 航点任务：已经巡检过的显示绿标，未巡检的显示蓝标
     * 2. 采点任务：已经巡检过的显示绿标，未巡检的显示蓝标
     *
     * @param taskInfo 关联的任务
     */
    public void showTaskMapMarkers(TaskInfo taskInfo, int maicroWorkState) {
        this.maicroWorkState = maicroWorkState;
        currentTaskMode = taskInfo.getTask_mode();
        releaseMarkers();
        for (int i = 0; i < taskInfo.getTowerPointDataList().size(); i++) {
            TowerPointData towerPointData = taskInfo.getTowerPointDataList().get(i);
            markerOption = new MarkerOptions().position(towerPointData.getTowerLatLng())
                    .title(towerPointData.getTowerName())
                    .snippet(towerPointData.getLineName())
                    .infoWindowEnable(false)
                    .anchor(0.5F, 0.5F)
                    .setGps(true)
                    .draggable(false);
            markerOption.icon(createMarkerIcon(towerPointData.getLineName() + towerPointData.getTowerName(), TowerInspectStatus.TOWER_NOT_INSPECT.status));
            if (taskInfo.getTask_mode() == TaskMode.TASK_MODE_WP.mode) {
                if (towerPointData.isFinished()) {
                    markerOption.icon(createMarkerIcon(towerPointData.getLineName() + towerPointData.getTowerName(), TowerInspectStatus.TOWER_INSPECTED.status));
                }
            }
            if (taskInfo.getTask_mode() == TaskMode.TASK_MODE_POINT_RECORDER.mode) {
                if (towerPointData.getCollected()) {
                    markerOption.icon(createMarkerIcon(towerPointData.getLineName() + towerPointData.getTowerName(), TowerInspectStatus.TOWER_INSPECTED.status));
                }
            }
            if (taskInfo.getTask_mode() == TaskMode.TASK_MODE_AI_NAV.mode || TaskMode.isAITask(taskInfo.getTask_mode())) {
                markerOption.icon(createMarkerIcon(towerPointData.getLineName() + towerPointData.getTowerName(), TowerInspectStatus.TOWER_INSPECTED.status));
            }
            Marker marker = aMap.addMarker(markerOption);
            if (marker != null) {
                markers.add(marker);
                Log.i(TAG, "添加位置坐标" + marker.getPosition());
            }
        }
    }

    public void addMapTowerMarkers(TowerPointData towerPointDatum) {
        markerOption = new MarkerOptions().position(towerPointDatum.getTowerLatLng())
                .title(towerPointDatum.getTowerName())
                .snippet(towerPointDatum.getLineName())
                .infoWindowEnable(false)
                .anchor(0.5F, 0.5F)
                .setGps(true)
                .draggable(false);
        markerOption.icon(createMarkerIcon(towerPointDatum.getLineName() + towerPointDatum.getTowerName(), TowerInspectStatus.TOWER_INSPECTING.status));
        Marker marker = aMap.addMarker(markerOption);
        if (marker != null) {
            markers.add(marker);
            Log.i(TAG, "添加位置坐标" + marker.getPosition());
        }
        if (markers.size() > 1) {
            latLngList = new ArrayList<>();
            latLngList.add(getGdGps(markers.get(markers.size() - 1).getPosition()));
            latLngList.add(getGdGps(markers.get(markers.size() - 2).getPosition()));
            PolylineOptions polylineOptions = new PolylineOptions()
                    .addAll(latLngList)
                    .color(mContext.getResources().getColor(R.color.green_2AD80C))
                    .width(5);
            if (updatePolyline == null) {
                updatePolyline = aMap.addPolyline(polylineOptions);
            } else {
                updatePolyline.setPoints(latLngList);
            }
            markers.get(markers.size() - 2).setIcon(createMarkerIcon(markers.get(markers.size() - 2).getSnippet() + markers.get(markers.size() - 2).getTitle(), TowerInspectStatus.TOWER_INSPECTED.status));
        }
        refreshMarkersVisible();
    }

    //刷新航点任务已经巡检完的杆塔
    public void updateWpFinishTower(TowerPointData towerPointDatum) {
        if (markers == null || markers.isEmpty()) {
            return;
        }
        Log.i(TAG, "refreshWpFinishTower towerName:" + towerPointDatum.getTowerName());
        for (int i = 0; i < markers.size(); i++) {
            Marker marker = markers.get(i);
            if (marker != null && LocationUtils.distanceBetween(marker.getPosition().latitude, marker.getPosition().longitude, towerPointDatum.getTowerLatLng().latitude, towerPointDatum.getTowerLatLng().longitude) < 0.5) {
                Log.i(TAG, "refreshWpFinishTower marker:" + marker.getTitle());
                marker.setIcon(createMarkerIcon(towerPointDatum.getLineName() + towerPointDatum.getTowerName(), TowerInspectStatus.TOWER_INSPECTED.status));
                if (isMapMini) {
                    marker.setVisible(true);
                }
            }
        }
    }

    public void updateWpInspectingTower() {
        if (markers == null || markers.isEmpty()) {
            return;
        }
        if (WayPointKit.Companion.getInstance().getCurrentTaskDataBean() != null) {
            String towerName = WayPointKit.Companion.getInstance().getCurrentTaskDataBean().getTowerName();
            if (currentWpTowerName != null && currentWpTowerName.equals(towerName)) {
                Log.i(TAG, "updateWpInspectingTower 属于同一杆塔:" + towerName);
                return;
            }
            if (currentWpTowerName != null) {
                for (int i = 0; i < markers.size(); i++) {
                    Marker marker = markers.get(i);
                    if (marker.getTitle().equals(currentWpTowerName)) {
                        Log.i(TAG, "updateWpInspectingTower INSPECTED towerName:" + marker.getTitle());
                        marker.setIcon(createMarkerIcon(marker.getSnippet() + marker.getTitle(), TowerInspectStatus.TOWER_INSPECTED.status));
                    }
                }
            }
            for (int i = 0; i < markers.size(); i++) {
                Marker marker = markers.get(i);
                if (marker != null && marker.getTitle().equals(towerName)) {
                    Log.i(TAG, "updateWpInspectingTower INSPECTING towerName:" + marker.getTitle());
                    currentWpTowerName = towerName;
                    marker.setIcon(createMarkerIcon(marker.getSnippet() + marker.getTitle(), TowerInspectStatus.TOWER_INSPECTING.status));
                    if (isMapMini) {
                        marker.setVisible(true);
                    }
                }
            }
        }
    }

    private BitmapDescriptor createMarkerIcon(String title, int icon) {
        towerMarkView = new TowerMarkView(mContext);
        towerMarkView.setContent(title, icon);
        return BitmapDescriptorFactory.fromView(towerMarkView);
    }

    /**
     * 移除所有航点和连线
     */
    public void releaseMarkers() {
        if (markers != null && !markers.isEmpty()) {
            for (int i = 0; i < markers.size(); i++) {
                if (markers.get(i) != null) {
                    markers.get(i).destroy();
                }
            }
            markers.clear();
        }
        if (flightPathLine != null) {
            flightPathLine.remove();
            flightPathLine = null;
        }
    }

    public void releaseAddMarkerLine() {
        if (updatePolyline != null) {
            updatePolyline.remove();
            updatePolyline = null;
        }
    }

    public void moveCamera() {
        if (AiriaDroneController.INSTANCE.isInSimulation()) {
            aMap.moveCamera(CameraUpdateFactory.newLatLngZoom(new LatLng(AiriaDroneStatus.getDroneStatus().latitude, AiriaDroneStatus.getDroneStatus().longitude), 15));
        } else {
            Location phoneLocation = aMap.getMyLocation();
            if (phoneLocation != null) {
                aMap.moveCamera(CameraUpdateFactory.newLatLngZoom(new LatLng(currentRemoteLatLng.latitude, currentRemoteLatLng.longitude), 15));
            }
        }
//        aMap.moveCamera(CameraUpdateFactory.newCameraPosition(new CameraPosition(getGdGps(currentLatLng), 16, 0, 0)));
    }

    public void setMapMini(boolean isMapMini) {
        this.isMapMini = isMapMini;
//        myLocationStyle.myLocationIcon(BitmapDescriptorFactory.fromResource(R.mipmap.ic_location_remote_mini));
        //       aMap.setMyLocationStyle(myLocationStyle);
        uiSettings.setAllGesturesEnabled(!isMapMini);
        refreshMarkersVisible();
    }

//    @Override
//    public boolean onInterceptTouchEvent(MotionEvent ev) {
//        return isMapMini ? true : super.onInterceptTouchEvent(ev);
//    }

    public void refreshMarkersVisible() {
        if (markers != null && !markers.isEmpty()) {
            for (int i = 0; i < markers.size(); i++) {
                markers.get(i).setClickable(!isMapMini);
            }
            if (currentTaskMode == TaskMode.TASK_MODE_WP.mode || currentTaskMode == TaskMode.TASK_MODE_WP_TONG_DAO.mode) {
                if (markers.size() > 1) {
                    for (int i = 1; i < markers.size(); i++) {
                        markers.get(i).setVisible(!isMapMini);
                    }
                }
            } else {
                if (markers.size() > 2) {
                    for (int i = 0; i < markers.size() - 2; i++) {
                        markers.get(i).setVisible(!isMapMini);
                    }
                }
            }

        }
        if (flightPathLine != null) {
            flightPathLine.setVisible(!isMapMini);
        }
        if (droneMarker != null) {
            droneMarker.setClickable(!isMapMini);
        }
        if (rcMarker != null) {
            rcMarker.setClickable(!isMapMini);
        }
    }

    public void setHead() {
        if (droneMarker != null) {
            droneMarker.setRotateAngle((float) -AiriaDroneStatus.getDroneStatus().aircraftYaw);
            if (LocationUtils.rightInChina(AiriaDroneStatus.getDroneStatus().latitude, AiriaDroneStatus.getDroneStatus().longitude)) {
                currentDroneLatLng = new LatLng(AiriaDroneStatus.getDroneStatus().latitude, AiriaDroneStatus.getDroneStatus().longitude);
            }
            droneMarker.setPosition(currentDroneLatLng);
            //Log.i(TAG, "更新无人机位置 latitude:" + currentDroneLatLng.latitude + " longitude：" + currentDroneLatLng.longitude);
            if (isMapMini) {
                aMap.moveCamera(CameraUpdateFactory.newLatLngZoom(getGdGps(currentDroneLatLng), 16));
            } else {
                if (isFirstToCenter) {
                    isFirstToCenter = false;
                    aMap.moveCamera(CameraUpdateFactory.newLatLngZoom(getGdGps(currentDroneLatLng), 20));
                }
            }
        }
    }

    public void updateDroneMarker(LatLng latLng, boolean isMoveCamera) {
        updateDroneMarker(latLng, isMoveCamera, 20f);
    }

    public void updateDroneMarker(LatLng latLng, boolean isMoveCamera, float cameraScale) {
        if (AiriaDroneController.isAircraftConnect()) {
            AiriaThreadPoolManager.execute(() -> {
                if (LocationUtils.rightInChina(AiriaDroneStatus.getDroneStatus().latitude, AiriaDroneStatus.getDroneStatus().longitude)) {
                    Log.i(TAG, "定位33");
                    Log.i(TAG, "updateDroneMarker AiriaDroneStatus latitude:" + AiriaDroneStatus.getDroneStatus().latitude + " longitude：" + AiriaDroneStatus.getDroneStatus().longitude);
                    currentDroneLatLng = new LatLng(AiriaDroneStatus.getDroneStatus().latitude, AiriaDroneStatus.getDroneStatus().longitude);
                } else if (latLng != null && LocationUtils.rightInChina(latLng.latitude, latLng.longitude)) {
                    Log.i(TAG, "定位44");
                    Log.i(TAG, "updateDroneMarker latLng latitude:" + latLng.latitude + " longitude：" + latLng.longitude);
                    currentDroneLatLng = latLng;
                } else {
                    Log.i(TAG, "定位55");
                    Log.i(TAG, "updateDroneMarker currentRemoteLatLng latitude:" + currentRemoteLatLng.latitude + " longitude：" + currentRemoteLatLng.longitude);
                    currentDroneLatLng = currentRemoteLatLng;
                }
                if (droneMarker == null) {
                    MarkerOptions aircraftMarkerOption = new MarkerOptions()
                            .position(currentDroneLatLng)
                            .infoWindowEnable(true)
                            .setGps(true)
                            .zIndex(100)
                            .anchor(0.5F, 0.5F)
                            .draggable(false);
                    aircraftMarkerOption.icon(BitmapDescriptorFactory.fromResource(R.mipmap.ic_location_aircraft));
                    droneMarker = aMap.addMarker(aircraftMarkerOption);
                } else {
                    droneMarker.setPosition(currentDroneLatLng);
                }
                if (isMoveCamera) {
                    if (isMapMini) {
                        aMap.moveCamera(CameraUpdateFactory.newLatLngZoom(getGdGps(currentDroneLatLng), 16));
                    } else {
                        aMap.moveCamera(CameraUpdateFactory.newLatLngZoom(getGdGps(currentDroneLatLng), cameraScale));
                    }
                }
                updateDroneAndRemoteLine(currentRemoteLatLng, currentDroneLatLng);
            });
        }
    }

    public void updateRemoteMarker(LatLng latLng, boolean isMoveCamera) {
        AiriaThreadPoolManager.execute(() -> {
            if (rcMarker == null) {
                rc_markerOptions = new MarkerOptions()
                        .position(currentRemoteLatLng)
                        .infoWindowEnable(true)
                        .setGps(true)
                        .zIndex(100)
                        .anchor(0.5F, 0.5F)
                        .draggable(false);
                rc_markerOptions.icon(BitmapDescriptorFactory.fromResource(R.mipmap.ic_location_remote));
                rcMarker = aMap.addMarker(rc_markerOptions);
            } else {
                rcMarker.setPosition(currentRemoteLatLng);
            }
            if (isMoveCamera) {
                if (isMapMini) {
                    aMap.moveCamera(CameraUpdateFactory.newLatLngZoom(getGdGps(currentRemoteLatLng), 16));
                } else {
                    aMap.moveCamera(CameraUpdateFactory.newLatLngZoom(getGdGps(currentRemoteLatLng), 15));
                }
            }
            updateDroneAndRemoteLine(currentRemoteLatLng, currentDroneLatLng);
        });
    }

    private Polyline droneRemotePolyline;

    private void updateDroneAndRemoteLine(LatLng remoteLocation, LatLng droneLocation) {
//画飞机到遥控器的线

        //        List<LatLng> latLngList = new ArrayList<>();
//        latLngList.add(remoteLocation);
//        latLngList.add(droneLocation);
//
//        PolylineOptions polylineOptions = new PolylineOptions()
//                .addAll(latLngList)
//                .color(mContext.getResources().getColor(R.color.color_BF1C1D1D))
//                .width(5);
//        if (droneRemotePolyline == null) {
//            droneRemotePolyline = aMap.addPolyline(polylineOptions);
//        } else {
//            droneRemotePolyline.setPoints(latLngList);
//        }
    }

    public interface onMarkerClickCallback {
        void onMarkerClick(Marker marker, boolean isSelect);
    }

    @Override
    public void onLocationChanged(AMapLocation aMapLocation) {
        try {
            if (aMapLocation != null) {
                currentRemoteLatLng = new LatLng(aMapLocation.getLatitude(), aMapLocation.getLongitude());
                Log.i(TAG, "遥控器位置改变-- " + aMapLocation.getLatitude() + "  " + aMapLocation.getLongitude());
            } else {
                currentRemoteLatLng = new LatLng(27.690469167, 102.16560267);
                Log.i(TAG, "定位失败11  ");
            }
            if (rcMarker == null) {
                rc_markerOptions = new MarkerOptions()
                        .position(currentRemoteLatLng)
                        .infoWindowEnable(true)
                        .setGps(true)
                        .zIndex(100)
                        .anchor(0.5F, 0.5F)
                        .draggable(false);
                rc_markerOptions.icon(BitmapDescriptorFactory.fromResource(R.mipmap.ic_location_remote));
                rcMarker = aMap.addMarker(rc_markerOptions);
            } else {
                rcMarker.setPosition(currentRemoteLatLng);
            }
            if (isFirst) {
                isFirst = false;
                aMap.moveCamera(CameraUpdateFactory.newLatLngZoom(currentRemoteLatLng, 15));
            }
            updateDroneAndRemoteLine(currentRemoteLatLng, currentDroneLatLng);
        } catch (Exception e) {
            Log.i(TAG, "定位操作失败  " + e);
        }
    }

    private AMapLocationClient locationClient;
    private AMapLocationClientOption clientOption;
    private Marker rcMarker;
    private MarkerOptions rc_markerOptions;
    private boolean isFirst = true;

    private void initRCLocation(Context context) {
        try {
            //初始化定位
            locationClient = new AMapLocationClient(context);
            //初始化AMapLocationClientOption对象
            clientOption = new AMapLocationClientOption();
            //设置定位监听
            locationClient.setLocationListener(this);
            //设置定位模式为AMapLocationMode.Hight_Accuracy，高精度模式。
            clientOption.setLocationMode(AMapLocationClientOption.AMapLocationMode.Hight_Accuracy);
            clientOption.setInterval(5000);
            //给定位客户端对象设置定位参数
            locationClient.setLocationOption(clientOption);
            //启动定位
            locationClient.startLocation();
            Log.i(TAG, "开启定位成功");
        } catch (Exception e) {
            Log.i(TAG, "开启定位失败  " + e);
        }
    }
}
