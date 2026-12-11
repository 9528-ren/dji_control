package rtk;

public class MaicroRtkPosition {
    private double lon;
    private double lat;
    private double alt;
    private int posQuality;     // 0: 无效；4: 固定解；5: 浮点解
    private int numSatellites;  // 搜星数量
    private double latStd;      // 纬度误差均方差
    private double lonStd;      // 经度误差均方差
    private double altStd;      // 高程误差均方差
    private String timeStamp;

    // Getter 和 Setter 方法
    public double getLon() {
        return lon;
    }

    public void setLon(double lon) {
        this.lon = lon;
    }

    public double getLat() {
        return lat;
    }

    public void setLat(double lat) {
        this.lat = lat;
    }

    public double getAlt() {
        return alt;
    }

    public void setAlt(double alt) {
        this.alt = alt;
    }

    public int getPosQuality() {
        return posQuality;
    }

    public void setPosQuality(int posQuality) {
        this.posQuality = posQuality;
    }

    public int getNumSatellites() {
        return numSatellites;
    }

    public void setNumSatellites(int numSatellites) {
        this.numSatellites = numSatellites;
    }

    public double getLatStd() {
        return latStd;
    }

    public void setLatStd(double latStd) {
        this.latStd = latStd;
    }

    public double getLonStd() {
        return lonStd;
    }

    public void setLonStd(double lonStd) {
        this.lonStd = lonStd;
    }

    public double getAltStd() {
        return altStd;
    }

    public void setAltStd(double altStd) {
        this.altStd = altStd;
    }

    public String getTimeStamp() {
        return timeStamp;
    }

    public void setTimeStamp(String timeStamp) {
        this.timeStamp = timeStamp;
    }

    public void build(double lon, double lat, double alt, int posQuality, int numSatellites, double latStd, double lonStd, double altStd, String timeStamp) {
        this.lon = lon;
        this.lat = lat;
        this.alt = alt;
        this.posQuality = posQuality;
        this.numSatellites = numSatellites;
        this.latStd = latStd;
        this.lonStd = lonStd;
        this.altStd = altStd;
        this.timeStamp = timeStamp;
    }

    @Override
    public String toString() {
        return "MaicroRtkPosition{" +
                "lon=" + lon +
                ", lat=" + lat +
                ", alt=" + alt +
                ", posQuality=" + posQuality +
                ", numSatellites=" + numSatellites +
                ", latStd=" + latStd +
                ", lonStd=" + lonStd +
                ", altStd=" + altStd +
                ", timeStamp='" + timeStamp + '\'' +
                '}';
    }
}