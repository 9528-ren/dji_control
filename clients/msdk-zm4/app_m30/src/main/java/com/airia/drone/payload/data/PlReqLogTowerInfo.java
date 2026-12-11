package com.airia.drone.payload.data;

/**
 * {
 *     "p_num": 0,                      // 页数，从 0 开始
 *     "p_size": 10,                    // 每页个数
 *     "line_name": "10kVXX线",         // 线路名称
 *     "keyword": ""                    // 筛选符合关键字的
 *     "time_span": [,1774261080]       // 筛选符合某个时间区间（秒级）的
 * }
 */
public class PlReqLogTowerInfo {
    private Integer p_num;
    private Integer p_size;
    private String line_name;
    private String keyword;
    private String time_span;

    public PlReqLogTowerInfo() {}

    public Integer getP_num() {
        return p_num;
    }

    public void setP_num(Integer p_num) {
        this.p_num = p_num;
    }

    public Integer getP_size() {
        return p_size;
    }

    public void setP_size(Integer p_size) {
        this.p_size = p_size;
    }

    public String getLine_name() {
        return line_name;
    }

    public void setLine_name(String line_name) {
        this.line_name = line_name;
    }

    public String getKeyword() {
        return keyword;
    }

    public void setKeyword(String keyword) {
        this.keyword = keyword;
    }

    public String getTime_span() {
        return time_span;
    }

    public void setTime_span(String time_span) {
        this.time_span = time_span;
    }

    @Override
    public String toString() {
        return "PlReqLogTowerInfo{" +
                "p_num=" + p_num +
                ", p_size=" + p_size +
                ", line_name='" + line_name + '\'' +
                ", keyword='" + keyword + '\'' +
                ", time_span='" + time_span + '\'' +
                '}';
    }
}