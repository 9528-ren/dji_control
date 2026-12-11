package com.fczw.aipatrol.util;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;

import androidx.core.app.ActivityCompat;

import com.tencent.mars.xlog.Log;

import java.util.Arrays;
import java.util.List;

public class LocationUtils {

    private String TAG = "Location";

    public static LocationUtils getInstance() {
        return uniqueInstance;
    }

    private volatile static LocationUtils uniqueInstance;
    private LocationManager locationManager;
    private String locationProvider;
    private Location location;
    private Context mContext;


    private LocationUtils(Context context) {
        mContext = context;
        initLocation();
    }

    public static Location getLocation() {
        if (uniqueInstance == null) {
            return null;
        }
        return uniqueInstance.location;
    }

    //采用Double CheckLock(DCL)实现单例
    public static void init(Context context) {
        if (uniqueInstance == null) {
            synchronized (LocationUtils.class) {
                if (uniqueInstance == null) {
                    uniqueInstance = new LocationUtils(context);
                }
            }
        }
    }

    private void initLocation() {
        //1.获取位置管理器
        locationManager = (LocationManager) mContext.getSystemService(Context.LOCATION_SERVICE);
        //2.获取位置提供器，GPS或是NetWork
        List<String> providers = locationManager.getProviders(true);
        if (providers.contains(LocationManager.NETWORK_PROVIDER)) {
            //如果是网络定位
            Log.d(TAG, "如果是网络定位");
            locationProvider = LocationManager.NETWORK_PROVIDER;
        } else if (providers.contains(LocationManager.GPS_PROVIDER)) {
            //如果是GPS定位
            Log.d(TAG, "如果是GPS定位");
            locationProvider = LocationManager.GPS_PROVIDER;
        } else {
            Log.d(TAG, "没有可用的位置提供器");
            return;
        }
        // 需要检查权限,否则编译报错,想抽取成方法都不行,还是会报错。只能这样重复 code 了。
        if (Build.VERSION.SDK_INT >= 23 &&
                ActivityCompat.checkSelfPermission(mContext, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
                ActivityCompat.checkSelfPermission(mContext, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        if (ActivityCompat.checkSelfPermission(mContext, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED && ActivityCompat.checkSelfPermission(mContext, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        //3.获取上次的位置，一般第一次运行，此值为null
        Location location = locationManager.getLastKnownLocation(locationProvider);
        if (location != null) {
            setLocation(location);
        }
        // 监视地理位置变化，第二个和第三个参数分别为更新的最短时间minTime和最短距离minDistace
        locationManager.requestLocationUpdates(locationProvider, 3_000, 5, locationListener);
    }

    private void setLocation(Location location) {
        this.location = location;
        String address = "纬度：" + location.getLatitude() + "经度：" + location.getLongitude() + " " + location.getAccuracy();
        Log.d(TAG, address);
    }

    //获取经纬度
    public Location showLocation() {
        return location;
    }

    // 移除定位监听
    public static void removeLocationUpdatesListener() {
        if (uniqueInstance == null) {
            return;
        }
        if (uniqueInstance.locationManager != null) {
            uniqueInstance.locationManager.removeUpdates(uniqueInstance.locationListener);
        }
        uniqueInstance = null;
    }

    /**
     * LocationListern监听器
     * 参数：地理位置提供器、监听位置变化的时间间隔、位置变化的距离间隔、LocationListener监听器
     */

    LocationListener locationListener = new LocationListener() {

        /**
         * 当某个位置提供者的状态发生改变时
         */
        @Override
        public void onStatusChanged(String provider, int status, Bundle arg2) {

        }

        /**
         * 某个设备打开时
         */
        @Override
        public void onProviderEnabled(String provider) {

        }

        /**
         * 某个设备关闭时
         */
        @Override
        public void onProviderDisabled(String provider) {

        }

        /**
         * 手机位置发生变动
         */
        @Override
        public void onLocationChanged(Location location) {
            setLocation(location);
        }
    };


    //region Properties
    private static final float MAXIMUM_DISTANCE = 100 * 1000f;
    private static final double MINIMUM_LAT_LONG = 1E-6;
    private static final double MAXIMUM_LATITUDE = 90.0d;
    private static final double MAXIMUM_LONGITUDE = 180.0d;

    /**
     * Find the approximate distance in meters between two given GPS locations
     *
     * @param latitude1  Latitude of the first location
     * @param longitude1 Longitude of the first location
     * @param latitude2  Latitude of the second location
     * @param longitude2 Longitude of the second location
     * @return Distance between given locations in meters
     */
    public static float distanceBetween(final double latitude1,
                                        final double longitude1,
                                        final double latitude2,
                                        final double longitude2) {
        final float[] calculatedResult = new float[2];
        Arrays.fill(calculatedResult, 0.0f);
        Location.distanceBetween(latitude1, longitude1, latitude2, longitude2, calculatedResult);
        if (calculatedResult[0] <= 0 || calculatedResult[0] > MAXIMUM_DISTANCE) {
            calculatedResult[0] = 0;
        }
        return calculatedResult[0];
    }

    public static double distance3d(double latA, double lonA, double altA,
                                    double latB, double lonB, double altB) {
        double dh = distanceBetween(latA, lonA, latB, lonB);
        double vh = Math.abs(altA - altB);
        return Math.sqrt(dh * dh + vh * vh);
    }

    /**
     * Find the approximate distance and the angle between the two given GPS locations
     *
     * @param latitude1  Latitude of the first location
     * @param longitude1 Longitude of the first location
     * @param latitude2  Latitude of the second location
     * @param longitude2 Longitude of the second location
     * @return A float array containing the angle at index 0 and the distance at index 1
     */
    public static float[] calculateAngleAndDistance(final double latitude1,
                                                    final double longitude1,
                                                    final double latitude2,
                                                    final double longitude2) {
        final float[] calculatedResult = new float[2];
        Arrays.fill(calculatedResult, 0.0f);
        final float distance = distanceBetween(latitude1, longitude1, latitude2, longitude2);
        if (distance <= 0) {
            calculatedResult[0] = 0;
        } else {
            final float distance1 = distanceBetween(latitude1, longitude2, latitude2, longitude2);
            double angle = Math.toDegrees(Math.asin(distance1 / distance));
            if (latitude2 > latitude1) {
                if (longitude2 <= longitude1) {
                    angle = 180 - angle;
                }
            } else {
                if (longitude2 <= longitude1) {
                    angle = 180 + angle;
                } else {
                    angle = 360 - angle;
                }
            }

            if (Double.isNaN(angle)) {
                angle = 0.0;
            }
            calculatedResult[0] = (float) angle;
        }
        calculatedResult[1] = distance;

        return calculatedResult;
    }
    //endregion

    public static boolean rightInChina(double lat, double lon) {
        return 3.85D < lat && lat < 53.56D && 73.65D < lon && lon < 135.06D;
    }

}


