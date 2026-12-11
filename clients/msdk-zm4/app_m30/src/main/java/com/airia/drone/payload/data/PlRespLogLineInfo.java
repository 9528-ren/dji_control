package com.airia.drone.payload.data;

import java.util.List;

/**
 * {
 *     "ret": 0,                      // 0-成功，非0-失败
 *     "p_size": 10                    // 当前页的item数量
 *     "list": [
 *         {
 *             "name": "10kVXX线",          // 线路名称
 *         },
 *         {
 *             "name": "10kVXX线",          // 线路名称
 *         },
 *     ]
 * }
 */
public class PlRespLogLineInfo extends PlBaseResp {
    private Integer p_size;
    private List<LineInfo> list;

    public PlRespLogLineInfo() {}

    public Integer getP_size() {
        return p_size;
    }

    public void setP_size(Integer p_size) {
        this.p_size = p_size;
    }

    public List<LineInfo> getList() {
        return list;
    }

    public void setList(List<LineInfo> list) {
        this.list = list;
    }

    @Override
    public String toString() {
        return "PlRespLogLineInfo{" +
                "ret=" + ret +
                ", p_size=" + p_size +
                ", list=" + list +
                '}';
    }

    public static class LineInfo {
        private String name;

        public LineInfo() {}

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        @Override
        public String toString() {
            return "LineInfo{" +
                    "name='" + name + '\'' +
                    '}';
        }
    }
}