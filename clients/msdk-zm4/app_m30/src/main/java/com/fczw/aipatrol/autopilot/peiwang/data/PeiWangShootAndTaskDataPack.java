package com.fczw.aipatrol.autopilot.peiwang.data;

import com.fczw.aipatrol.data.PointSimpleData;
import com.fczw.aipatrol.data.TaskDataBean;

import cn.maicro.type.MaicroShootType;

public class PeiWangShootAndTaskDataPack {
    // 拍照点类型
    public MaicroShootType maicroShootType;

    public PointSimpleData pointSimpleData;

    public String devicePartName;

    public boolean isFixed = false;
    public TaskDataBean taskDataBean;

    public PeiWangShootAndTaskDataPack(MaicroShootType maicroShootType, String devicePartName) {
        this.maicroShootType = maicroShootType;
        this.devicePartName = devicePartName;
    }

    public PeiWangShootAndTaskDataPack(MaicroShootType maicroShootType, PointSimpleData pointSimpleData, String devicePartName, TaskDataBean taskDataBean) {
        this.maicroShootType = maicroShootType;
        this.pointSimpleData = pointSimpleData;
        this.devicePartName = devicePartName;
        this.taskDataBean = taskDataBean;
    }
}
