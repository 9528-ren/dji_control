package com.airia.drone.payload.data;

/**
 * 
 * {
 * "p_num": 0, // 页数，从 0 开始
 * "p_size": 10, // 每页个数
 * "keyword": "", // 筛选符合关键字
 * "time_span": [1774261080,] // 筛选符合某个时间区间（秒级）的
 * }
 */
public class PlReqLogLineInfo {
    private Integer p_num;
    private Integer p_size;
    private String keyword;
    private String time_span;

    public PlReqLogLineInfo() {}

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
        return "PlReqLogLineInfo{" +
                "p_num=" + p_num +
                ", p_size=" + p_size +
                ", keyword='" + keyword + '\'' +
                ", time_span='" + time_span + '\'' +
                '}';
    }
}
