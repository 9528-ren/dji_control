package com.fczw.aipatrol.autopilot.peiwang.paylaod;

import androidx.annotation.Nullable;
import com.airia.drone.payload.core.PlManager;
import com.airia.drone.payload.data.PlReqDaoxianInfoDetect;
import com.airia.drone.payload.data.PlReqObsInfoDetect;
import com.airia.drone.payload.data.PlReqPathSafety;
import com.airia.drone.payload.data.PlReqPcBroadcastDetect;
import com.airia.drone.payload.data.PlReqSlamInfoDetect;
import com.airia.drone.payload.data.PlReqTowerInfoDetect;
import com.airia.drone.payload.view.data.PlShootPointInfo;

import java.util.List;

public interface PlInteractCallback {
    public static final byte PL_INFO_NONE = 0x00;
    public static final byte PL_INFO_TOWER = 0x01;
    public static final byte PL_INFO_OBS = 0x02;
    public static final byte PL_INFO_SLAM = 0x04;
    public static final byte PL_INFO_LINE = 0x05;

    void plNotifyRecordBag(boolean start);

    String plNotifyDaoxianModeling(int cmd, double[] extra, boolean sync, PlManager.SyncCmdWaitCallback waitCallback);

    String plNotifyChannelModeling(int cmd, int direction, double[] extra, boolean sync, PlManager.SyncCmdWaitCallback waitcallback);

    String plNotifyCheckPathSafety(PlReqPathSafety plReqPathSafety, PlManager.SyncCmdWaitCallback waitcallback);

    String plNotifyFuncTowerInfoDetect(PlReqTowerInfoDetect plReqTowerInfoDetect, PlManager.SyncCmdWaitCallback waitcallback);

    String plNotifyFuncObsInfoDetect(PlReqObsInfoDetect plReqObsInfoDetect, PlManager.SyncCmdWaitCallback waitcallback);

    String plNotifyFuncPcBroadcastDetect(PlReqPcBroadcastDetect plReqPcBroadcastDetect, PlManager.SyncCmdWaitCallback waitcallback);

    String plNotifyFuncSlamInfoDetect(PlReqSlamInfoDetect plReqSlamInfoDetect, PlManager.SyncCmdWaitCallback waitcallback);

    String plNotifyFuncDaoXianInfoDetect(PlReqDaoxianInfoDetect plReqDaoXianInfoDetect, PlManager.SyncCmdWaitCallback waitCallback);

    void plNotifyUpdateInfoView(byte infoType);

    void plNotifyShootPointChanged(@Nullable List<PlShootPointInfo> shootPointInfoList);

    public static boolean infoTypeSet(byte infoType, byte type) {
        return (infoType & type) != 0;
    }

}
