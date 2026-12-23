package com.fczw.aipatrol.autopilot.peiwang;

import com.fczw.aipatrol.autopilot.peiwang.data.PeiWangShootAndTaskDataPack;
import com.fczw.aipatrol.autopilot.peiwang.data.TowerShotStrategy;
import com.fczw.aipatrol.data.PointSimpleData;
import com.fczw.aipatrol.data.TaskDataBean;
import com.fczw.aipatrol.wp.WayPointKit;

import java.util.ArrayList;
import java.util.List;

import cn.maicro.type.MaicroShootType;

/**
 * 主要负责处理配网AI导航的点位记录
 * 1.飞塔过程中手打安全点
 * 2.飞塔过程中手打拍照点
 * 3.绕塔巡检自动拍照点（塔全貌，塔头，通道等）
 * 4.手动增补点（中途暂停，记录点位，然后继续，这个是复杂场景下的需求）
 * 5.发现通道树障时直接拍照
 *
 * @author chengzhen
 */
public class PeiWangPointManager {

    private static PeiWangPointManager instance = new PeiWangPointManager();
    private MaicroShootType nextMaicroShootType = MaicroShootType.配网_AI_补拍照点;
    private PeiWangShootAndTaskDataPack nextUnFixedPeiWangShootAndTaskDataPack = null;
    private int preTowerId = -1;
    private int curTowerId = -1;

    public int getPreTowerId() {
        return preTowerId;
    }

    public void setPreTowerId(int preTowerId) {
        this.preTowerId = preTowerId;
    }

    public int getCurTowerId() {
        return curTowerId;
    }

    public void setCurTowerId(int curTowerId) {
        this.curTowerId = curTowerId;
    }

    public static PeiWangPointManager getInstance() {
        return instance;
    }

    private List<PeiWangShootAndTaskDataPack> peiWangShootAndTaskDataPackList = new ArrayList<>();

    public static MaicroShootType getNextMaicroShootType() {
        return instance.nextMaicroShootType;
    }

    //在自动拍照前切换至指定的MaicroShootType
    public static void updateNextMaicroShootType(MaicroShootType nextMaicroShootType) {
        instance.nextMaicroShootType = nextMaicroShootType;
    }

    //拍照前或者拍照时添加
    private synchronized static void add(PeiWangShootAndTaskDataPack peiWangShootAndTaskDataPack) {
        instance.peiWangShootAndTaskDataPackList.add(peiWangShootAndTaskDataPack);
        if (!peiWangShootAndTaskDataPack.isFixed && (instance.nextUnFixedPeiWangShootAndTaskDataPack == null || instance.nextUnFixedPeiWangShootAndTaskDataPack.isFixed)) {
            instance.nextUnFixedPeiWangShootAndTaskDataPack = peiWangShootAndTaskDataPack;
        }
    }

    //获取上一个待填充的数据pack
    public synchronized static PeiWangShootAndTaskDataPack getLastUnFixedShootAndTaskDataPack() {
        if (instance.nextUnFixedPeiWangShootAndTaskDataPack == null) {
            return null;
        }
        if (instance.nextUnFixedPeiWangShootAndTaskDataPack != null && !instance.nextUnFixedPeiWangShootAndTaskDataPack.isFixed) {
            return instance.nextUnFixedPeiWangShootAndTaskDataPack;
        } else {
            for (int i = 0; i < instance.peiWangShootAndTaskDataPackList.size(); i++) {
                if (!instance.peiWangShootAndTaskDataPackList.get(i).isFixed) {
                    instance.nextUnFixedPeiWangShootAndTaskDataPack = instance.peiWangShootAndTaskDataPackList.get(i);
                    return instance.nextUnFixedPeiWangShootAndTaskDataPack;
                }
            }
            instance.nextUnFixedPeiWangShootAndTaskDataPack = null;
            return null;
        }
    }


    public static void clear() {
        instance.peiWangShootAndTaskDataPackList.clear();
    }


    public void getTowerPlanPointPackList(PointSimpleData pointSimpleData, TowerShotStrategy towerShotStrategy) {
        add(new PeiWangShootAndTaskDataPack(MaicroShootType.配网_AI_基础_塔头上侧, pointSimpleData.getCopy(), "塔头上侧", new TaskDataBean()));
        double head = pointSimpleData.getHead();
        double sidePitchAngle = -60.0;
        if (towerShotStrategy != null && !towerShotStrategy.flyDown) {
            sidePitchAngle = -70.0;
        }
        if (towerShotStrategy == null || towerShotStrategy.shootRight) {
            PointSimpleData pr = WayPointKit.Companion.getP(pointSimpleData, null, WayPointKit.Companion.getFixAngle(head - 270), sidePitchAngle, WayPointKit.Companion.getFixAngle(head - 270) - 180, 2.1);
            pr.setDevicePartName("塔头右侧");
            add(new PeiWangShootAndTaskDataPack(MaicroShootType.配网_AI_基础_塔头右侧, pr, pr.getDevicePartName(), new TaskDataBean()));
            addShootPoint(towerShotStrategy, pr, pr.getDevicePartName(), MaicroShootType.配网_AI_基础_塔头右侧);
        }

        if (towerShotStrategy == null || towerShotStrategy.shootFront) {
            PointSimpleData pf = WayPointKit.Companion.getP(pointSimpleData, null, head, sidePitchAngle, head - 180, 2.1);
            pf.setDevicePartName("塔头前侧");
            add(new PeiWangShootAndTaskDataPack(MaicroShootType.配网_AI_基础_塔头前侧, pf, pf.getDevicePartName(), new TaskDataBean()));
            addShootPoint(towerShotStrategy, pf, pf.getDevicePartName(), MaicroShootType.配网_AI_基础_塔头前侧);
        }
        if (towerShotStrategy == null || towerShotStrategy.shootLeft) {
            PointSimpleData pl = WayPointKit.Companion.getP(pointSimpleData, null, WayPointKit.Companion.getFixAngle(head - 90), sidePitchAngle, WayPointKit.Companion.getFixAngle(head - 90) - 180, 2.1);
            pl.setDevicePartName("塔头左侧");
            add(new PeiWangShootAndTaskDataPack(MaicroShootType.配网_AI_基础_塔头左侧, pl, pl.getDevicePartName(), new TaskDataBean()));
            addShootPoint(towerShotStrategy, pl, pl.getDevicePartName(), MaicroShootType.配网_AI_基础_塔头左侧);
        }
        if (towerShotStrategy == null || towerShotStrategy.shootBack) {
            PointSimpleData pb = WayPointKit.Companion.getP(pointSimpleData, null, WayPointKit.Companion.getFixAngle(head - 180), sidePitchAngle, WayPointKit.Companion.getFixAngle(head - 180) - 180, 2.1);
            pb.setDevicePartName("塔头后侧");
            add(new PeiWangShootAndTaskDataPack(MaicroShootType.配网_AI_基础_塔头后侧, pb, pb.getDevicePartName(), new TaskDataBean()));
            addShootPoint(towerShotStrategy, pb, pb.getDevicePartName(), MaicroShootType.配网_AI_基础_塔头后侧);
        }
        if (towerShotStrategy == null || towerShotStrategy.shootNextTower) {
            PointSimpleData pn = WayPointKit.Companion.getP(pointSimpleData, null, WayPointKit.Companion.getFixAngle(head - 180), sidePitchAngle, WayPointKit.Companion.getFixAngle(head - 180) - 180, 2.1);
            pn.setDevicePartName("通道");
            add(new PeiWangShootAndTaskDataPack(MaicroShootType.配网_AI_通道_在后侧拍下塔, pn, pn.getDevicePartName(), new TaskDataBean()));
        }
    }


    private void addShootPoint(
            TowerShotStrategy towerShotStrategy
            , PointSimpleData pf,
            String devicePartName,
            MaicroShootType maicroShootType
    ) {
        if (towerShotStrategy != null && towerShotStrategy.towerSideShotCount > 1) {
            pf.setDevicePartName(devicePartName + "1");
            double step = (-24f / towerShotStrategy.towerSideShotCount);
            for (int i = 1; i < towerShotStrategy.towerSideShotCount; i++) {
                PointSimpleData simpleData = pf.getCopy();
                simpleData.setGimbalPitch(pf.getGimbalPitch() + step * i);
                simpleData.setDevicePartName(devicePartName + (i + 1));
                add(new PeiWangShootAndTaskDataPack(maicroShootType, simpleData, simpleData.getDevicePartName(), new TaskDataBean()));
            }
        } else {
            pf.setDevicePartName(devicePartName);
        }
    }

}
