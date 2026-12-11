package com.airia.drone.payload.data;

import java.util.List;

/**
 * {
 *     "ret": 0,                      // 0-成功，非0-失败
 *     "p_size": 10                    // 当前页的item数量
 *     "list": [
 *         {
 *             "name": "#001_#002",
 *         },
 *         {
 *             "name": "#002_#003",          
 *         },
 *     ]
 * }
 */
public class PlRespLogTowerInfo extends PlBaseResp {
    private Integer p_size;
    private List<TowerInfo> list;

    public PlRespLogTowerInfo() {}

    public Integer getP_size() {
        return p_size;
    }

    public void setP_size(Integer p_size) {
        this.p_size = p_size;
    }

    public List<TowerInfo> getList() {
        return list;
    }

    public void setList(List<TowerInfo> list) {
        this.list = list;
    }

    @Override
    public String toString() {
        return "PlRespLogTowerInfo{" +
                "ret=" + ret +
                ", p_size=" + p_size +
                ", list=" + list +
                '}';
    }

    public static class TowerInfo {
        private String name;

        public TowerInfo() {}

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        @Override
        public String toString() {
            return "TowerInfo{" +
                    "name='" + name + '\'' +
                    '}';
        }
    }
}