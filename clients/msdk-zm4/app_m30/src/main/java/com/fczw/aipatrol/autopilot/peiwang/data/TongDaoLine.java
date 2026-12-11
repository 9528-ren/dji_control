package com.fczw.aipatrol.autopilot.peiwang.data;

public class TongDaoLine {
    public double lat;
    public double lon;

    public double angle;

    public double tolerance = 3;

    public boolean strict = false;

    public TongDaoLine(double lat, double lon) {
        this.lat = lat;
        this.lon = lon;
    }

    public TongDaoLine(double lat, double lon, double angle, double tolerance, boolean strict) {
        this.lat = lat;
        this.lon = lon;
        this.angle = angle;
        this.tolerance = tolerance;
        this.strict = strict;
    }

    @Override
    public String toString() {
        return "TongDaoLine{" +
                "lat=" + lat +
                ", lon=" + lon +
                ", angle=" + angle +
                ", tolerance=" + tolerance +
                ", strict=" + strict +
                '}';
    }
}
