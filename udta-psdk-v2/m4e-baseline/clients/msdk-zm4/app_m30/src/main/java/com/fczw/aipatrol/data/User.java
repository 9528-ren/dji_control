package com.fczw.aipatrol.data;

import android.os.Build;

import com.airia.drone.application.App;
import com.fczw.aipatrol.util.LocationUtils;

public class User {

    /**
     * username : zhangsan
     * password : 123
     * device_sn : sn-1122032
     * device_model : huawei333
     * longitude : 118.8921
     * latitude : 31.32751
     */

    private String username;
    private String password;
    private String device_sn;
    private String device_model;
    private int scene_id;

    public int getScene_id() {
        return scene_id;
    }

    public void setScene_id(int scene_id) {
        this.scene_id = scene_id;
    }

    public User(String username, String password, int scene_id) {
        this.username = username;
        this.password = password;
        this.device_sn = App.getInstance().getUniqueId();
        this.device_model = Build.MANUFACTURER + " " + Build.MODEL;
        this.scene_id = scene_id;
        if (LocationUtils.getLocation() != null) {
            this.longitude = LocationUtils.getLocation().getLongitude();
            this.latitude = LocationUtils.getLocation().getLatitude();
        }
    }

    private double longitude;
    private double latitude;

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public String getDevice_sn() {
        return device_sn;
    }

    public void setDevice_sn(String device_sn) {
        this.device_sn = device_sn;
    }

    public String getDevice_model() {
        return device_model;
    }

    public void setDevice_model(String device_model) {
        this.device_model = device_model;
    }

    public double getLongitude() {
        return longitude;
    }

    public void setLongitude(double longitude) {
        this.longitude = longitude;
    }

    public double getLatitude() {
        return latitude;
    }

    public void setLatitude(double latitude) {
        this.latitude = latitude;
    }
}
