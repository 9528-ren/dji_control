package com.airia.drone.payload.view.data;

import androidx.annotation.NonNull;

public class PlShootPointInfo {
    public static final int TYPE_NONE = -1;
    public static final int TYPE_OBS = 0;
    public static final int TYPE_TOWER = 1;

    private double lat = 181.0;
    private double lng = 181.0;
    private double absAlt = 0.0;
    private int type = TYPE_NONE;
    private String name;

    public PlShootPointInfo() {}

    public static PlShootPointInfo buildEmpty() {
        return new PlShootPointInfo();
    }

    public void update(@NonNull PlShootPointInfo other) {
        this.lat = other.lat;
        this.lng = other.lng;
        this.absAlt = other.absAlt;
        this.type = other.type;
        this.name = other.name;
    }

    public boolean valid() {
        return (type != TYPE_NONE && Math.abs(lat) < 181 && Math.abs(lng) < 181);
    }

    public double getLat() {
        return lat;
    }
    
    public double getLng() {
        return lng;
    }
    
    public double getAbsAlt() {
        return absAlt;
    }
    
    public int getType() {
        return type;
    }
    
    public String getName() {
        return name;
    }

    public void setLat(double lat) {
        this.lat = lat;
    }
    
    public void setLng(double lng) {
        this.lng = lng;
    }
    
    public void setAbsAlt(double absAlt) {
        this.absAlt = absAlt;
    }
    
    public void setType(int type) {
        this.type = type;
    }
    
    public void setName(String name) {
        this.name = name;
    }

    @Override
    public String toString() {
        return "PlShootPointInfo{" +
                "lat=" + lat +
                ", lng=" + lng +
                ", absAlt=" + absAlt +
                ", type=" + type +
                ", name='" + name + '\'' +
                '}';
    }
    
}
