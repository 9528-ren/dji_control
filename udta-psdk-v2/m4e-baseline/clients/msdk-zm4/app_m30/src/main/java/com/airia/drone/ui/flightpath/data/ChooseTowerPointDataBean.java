package com.airia.drone.ui.flightpath.data;

import com.fczw.aipatrol.data.TowerPointData;

import java.io.Serializable;

public class ChooseTowerPointDataBean implements Serializable {
    /**
     * 索引值
     */
    public int position;
    /**
     * 选择后，索引值
     */
    public int selectPosition;
    /**
     * 航迹文件数据
     */
    public TowerPointData towerPointData;
}
