package com.fczw.aipatrol.util;

import android.content.Context;

import com.amap.api.services.core.LatLonPoint;
import com.amap.api.services.geocoder.GeocodeQuery;
import com.amap.api.services.geocoder.GeocodeResult;
import com.amap.api.services.geocoder.GeocodeSearch;
import com.amap.api.services.geocoder.RegeocodeQuery;
import com.amap.api.services.geocoder.RegeocodeResult;
import com.amap.api.services.weather.LocalWeatherForecastResult;
import com.amap.api.services.weather.LocalWeatherLiveResult;
import com.amap.api.services.weather.WeatherSearch;
import com.amap.api.services.weather.WeatherSearchQuery;
import com.tencent.mars.xlog.Log;

import java.util.concurrent.atomic.AtomicBoolean;

public class WeatherAndGeocodeSearcher {
    private WeatherSearch mWeatherSearch;

    public String getCityRegion() {
        return cityRegion;
    }

    public void setCityRegion(String cityRegion) {
        this.cityRegion = cityRegion;
    }

    private String cityRegion = "nj";

    private GeocodeSearch mGeocodeSearch;

    public RegeocodeResult getmRegeocodeResult() {
        return mRegeocodeResult;
    }

    private RegeocodeResult mRegeocodeResult;

    public LocalWeatherLiveResult getmLocalWeatherLiveResult() {
        return mLocalWeatherLiveResult;
    }

    private LocalWeatherLiveResult mLocalWeatherLiveResult;
    private static WeatherAndGeocodeSearcher INSTANCE = new WeatherAndGeocodeSearcher();
    private AtomicBoolean isWeatherSearching = new AtomicBoolean(false);
    private AtomicBoolean isGeocodeSearching = new AtomicBoolean(false);


    private WeatherAndGeocodeSearcher() {
    }

    public void unregister() {
        if (mWeatherSearch != null) {
            mWeatherSearch.setOnWeatherSearchListener(null);
        }
        mWeatherSearch = null;
        if (mGeocodeSearch != null) {
            mGeocodeSearch.setOnGeocodeSearchListener(null);
        }
        mGeocodeSearch = null;
    }

    public void register() {
        if (mWeatherSearch != null) {
            mWeatherSearch.setOnWeatherSearchListener(new WeatherSearch.OnWeatherSearchListener() {
                @Override
                public void onWeatherLiveSearched(LocalWeatherLiveResult localWeatherLiveResult, int i) {
                    INSTANCE.mLocalWeatherLiveResult = localWeatherLiveResult;
                    INSTANCE.isWeatherSearching.set(false);
                }

                @Override
                public void onWeatherForecastSearched(LocalWeatherForecastResult localWeatherForecastResult, int i) {

                }
            });
        }
        if (mGeocodeSearch != null) {
            mGeocodeSearch.setOnGeocodeSearchListener(new GeocodeSearch.OnGeocodeSearchListener() {
                @Override
                public void onRegeocodeSearched(RegeocodeResult regeocodeResult, int i) {
                    INSTANCE.mRegeocodeResult = regeocodeResult;
                    INSTANCE.isGeocodeSearching.set(false);

                }

                @Override
                public void onGeocodeSearched(GeocodeResult geocodeResult, int i) {

                }
            });
        }
    }

    public static WeatherAndGeocodeSearcher getInstance() {
        return INSTANCE;
    }

    public static void init(Context context) {
        INSTANCE.mWeatherSearch = new WeatherSearch(context);
        INSTANCE.mGeocodeSearch = new GeocodeSearch(context);
    }

    public RegeocodeResult fetchRegeocode(LatLonPoint latLonPoint) {
        if (isGeocodeSearching.compareAndSet(false, true)) {
            RegeocodeQuery query = new RegeocodeQuery(latLonPoint, 200, GeocodeSearch.AMAP);
            if (mGeocodeSearch == null) {
                return null;
            }
            mGeocodeSearch.getFromLocationAsyn(query);
            while (isGeocodeSearching.get()) {
                try {
                    Thread.sleep(100);
                } catch (InterruptedException e) {
                    Log.e("", "获取地理信息过程中被中断");
                    isGeocodeSearching.set(false);
                    return null;
                }
            }
            return mRegeocodeResult;
        } else {
            return null;
        }
    }

    public LocalWeatherLiveResult fetchWeather(String cityName) {
        if (isWeatherSearching.compareAndSet(false, true)) {
            //检索参数为城市和天气类型，实况天气为WEATHER_TYPE_LIVE、天气预报为WEATHER_TYPE_FORECAST
            WeatherSearchQuery mWeatherSearchQuery = new WeatherSearchQuery(cityName, WeatherSearchQuery.WEATHER_TYPE_LIVE);
            if(mWeatherSearch==null){
                return null;
            }
            mWeatherSearch.setQuery(mWeatherSearchQuery);
            mWeatherSearch.searchWeatherAsyn(); //异步搜索
            while (isWeatherSearching.get()) {
                try {
                    Thread.sleep(100);
                } catch (InterruptedException e) {
                    Log.e("", "获取天气过程中被中断");
                    isWeatherSearching.set(false);
                    return null;
                }
            }
            return mLocalWeatherLiveResult;
        } else {
            return null;
        }
    }
}
