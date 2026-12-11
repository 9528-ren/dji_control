package com.fczw.aipatrol.data;

import android.graphics.RectF;

import cn.maicro.util.Result;

import com.airia.drone.application.App;
import com.airia.drone.data.AiriaDroneStatus;
import com.fczw.aipatrol.autopilot.AiProvider;
import com.fczw.aipatrol.autopilot.LineParamData;
import com.fczw.aipatrol.autopilot.peiwang.PeiwangTaskManager;
import com.fczw.aipatrol.autopilot.shudian.jijian.data.JiJianTowerPartShootSetting;
import com.fczw.aipatrol.autopilot.shudian.jijian.data.JiJianTowerSideLocationAndHead;
import com.fczw.aipatrol.autopilot.shudian.kuaixun.data.KuaiXunTowerHeadAndSideLocation;
import com.tencent.mars.xlog.Log;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class LineTowerTaskData {
    public static final String TAG = "Patrol@LineTowerTaskData";

    //是否在线任务
    private boolean isOnLineTask = true;

    public boolean isOnLineTask() {
        return isOnLineTask;
    }

    public void setOnLineTask(boolean onLineTask) {
        isOnLineTask = onLineTask;
    }

    private final String downloadFileName = "";

    private List<PeiWangLineAndTowerPatch> peiWangLineAndTowerPatchList = new ArrayList<>();

    public static String addSharpIfNotExist(String raw) {
        if (raw == null || raw.isEmpty()) {
            return raw;
        }
        return raw.startsWith("#") ? raw : "#" + raw;
    }

    public void setOrUpdatePeiWangLineAndTowerPatchList(List<PeiWangLineAndTowerPatch> patchList) {
        if (patchList == null || patchList.isEmpty()) {
            return;
        }
        for (int i = 0; i < patchList.size(); i++) {
            PeiWangLineAndTowerPatch tmp = patchList.get(i);
            boolean containsLine = false;
            for (int j = 0; j < peiWangLineAndTowerPatchList.size(); j++) {
                if (peiWangLineAndTowerPatchList.get(j).lineName.equals(tmp.lineName)) {
                    peiWangLineAndTowerPatchList.get(j).towerName = tmp.towerName;
                    peiWangLineAndTowerPatchList.get(j).increaseTowerNo = tmp.increaseTowerNo;
                    containsLine = true;
                }
            }
            if (!containsLine) {
                peiWangLineAndTowerPatchList.add(tmp);
            }
        }
        PeiwangTaskManager.saveLinePatch(peiWangLineAndTowerPatchList);
    }

    public List<PeiWangLineAndTowerPatch> getPeiWangLineAndTowerPatchList() {
        return peiWangLineAndTowerPatchList;
    }

    /**
     * AI巡检多次任务执行时已经执行的拍照个数
     */
    private int lastPhotoIndexInTask = 0;
    /**
     * AI巡检多次任务执行时已经执行的杆塔个数
     */
    private int lastTowerIndexInTask = 0;

    /**
     * 线路名称
     */
    private String lineName;
    /**
     * 电压等级：kV
     */
    private int voltage;
    /**
     * 场景ID: 1 - 输电   2 - 配电  3 - 基建
     */
    private int scene_id;

    /**
     * 杆塔编号
     */
    private String tower_no;
    /**
     * 杆塔经度
     */
    private double longitude;
    /**
     * 杆塔纬度
     */
    private double latitude;
    /**
     * 杆塔海拔高度：mm
     */
    private int altitude;

    /**
     * 任务名称
     */
    private String taskName;

    /**
     * 任务模式：1 - 精细巡检；2 - 航线踩点；3 - AI自主巡检
     */
    private int mode;

    /**
     * 线路名称列表
     */
    private List<String> lineNames;

    /**
     * 杆塔名称列表
     */
    private List<String> towerNames;

    /**
     * 杆塔数目
     */
    private int towerCount = 0;
    /**
     * 杆塔No命名规则是否为升序
     */
    private boolean towerNoOrderIncreasing = true;
    /**
     * 当前杆塔名称序号
     */
    private long currentTowerNumber = -1;

    public static String getNextTowerName(String towerName, boolean isTowerNoOrderIncreasing) {
        int step = isTowerNoOrderIncreasing ? 1 : -1;
        long currentTowerNumber = getCurrentTowerStepNumber(towerName) == -99 ? -99 : getCurrentTowerStepNumber(towerName) + step;
        return getTpdTowerName(towerName, currentTowerNumber);
    }

    /**
     * 获取当前杆塔号的排序的number  #001 --->1; #001-2  --->2
     *
     * @param towerName 当前杆塔号
     * @return
     */
    public static long getCurrentTowerStepNumber(String towerName) {
        long currentTowerNumber = -99;
        try {
            if (towerName.contains("-")) {
                currentTowerNumber = Long.parseLong(towerName.substring(towerName.lastIndexOf("-") + 1));
            } else if (towerName.contains(App.APPEND_STR)) {
                currentTowerNumber = Long.parseLong(towerName.substring(towerName.lastIndexOf(App.APPEND_STR) + App.APPEND_STR.length()));
            } else if (towerName.contains("+")) {
                currentTowerNumber = Long.parseLong(towerName.substring(towerName.lastIndexOf("+") + 1));
            } else if (towerName.contains("—")) {// 横杆
                currentTowerNumber = Long.parseLong(towerName.substring(towerName.lastIndexOf("—") + 1));
            } else if (towerName.contains(" ")) {// 空格
                currentTowerNumber = Long.parseLong(towerName.substring(towerName.lastIndexOf(" ") + 1));
            } else {
                String cleaned = towerName.replace("#", "");
                if (cleaned.matches("^0+$")) {
                    currentTowerNumber = 0;
                } else {
                    currentTowerNumber = Long.parseLong(cleaned.replaceAll("^(0+)", ""));
                }
            }
        } catch (Exception e) {
            Log.printErrStackTrace(TAG, e, "分支线路序号解析异常");
        }
        return currentTowerNumber;
    }

    /**
     * 设置下一基杆塔的杆塔号
     *
     * @param towerName
     * @param lineTowerTaskData
     */
    public static void setNextTowerName(String towerName, LineTowerTaskData lineTowerTaskData) {
        String[] tempArray = towerName.split("_");
        if (tempArray.length < 2) {
            int step = lineTowerTaskData.isTowerNoOrderIncreasing() ? 1 : -1;
            lineTowerTaskData.setCurrentTowerNumber(getCurrentTowerStepNumber(towerName) == -99 ? -99 : getCurrentTowerStepNumber(towerName) + step);
            lineTowerTaskData.getTmpNavTpd().setTowerName(getTpdTowerName(towerName, lineTowerTaskData.getCurrentTowerNumber()));
            lineTowerTaskData.getTmpNavTpd().setNextTowerName(getNextTowerName(lineTowerTaskData.getTmpNavTpd().getTowerName(), lineTowerTaskData.isTowerNoOrderIncreasing()));
        } else {
            String towerNameCrt = tempArray[0];
            String towerNameNext = tempArray[1];

            int step = lineTowerTaskData.isTowerNoOrderIncreasing() ? 1 : -1;
            lineTowerTaskData.setCurrentTowerNumber(getCurrentTowerStepNumber(towerNameCrt) == -99 ? -99 : getCurrentTowerStepNumber(towerNameCrt) + step);
            String towerNameCrtNext = getTpdTowerName(towerNameCrt, lineTowerTaskData.getCurrentTowerNumber());
            long towerNoNextNext = getCurrentTowerStepNumber(towerNameNext) == -99 ? -99 : getCurrentTowerStepNumber(towerNameNext) + step;
            String towerNameNextNext = getTpdTowerName(towerNameNext, towerNoNextNext);

            lineTowerTaskData.getTmpNavTpd().setTowerName(towerNameCrtNext);
            lineTowerTaskData.getTmpNavTpd().setNextTowerName(towerNameNextNext);
        }
    }

    public static void setChannelName(TowerPointData getTowerPointData, TowerPointData setTowerPointData) {
        if (getTowerPointData != null && setTowerPointData != null) {
            String res = String.format("%s_%s", getTowerPointData.getTowerName(), getTowerPointData.getNextTowerName());
            setTowerPointData.setChannelTowerName(res);
        }
    }

    /**
     * 通过原有的杆塔名和现在的排序no，设置杆塔名
     *
     * @param towerName          原有的杆塔名
     * @param currentTowerNumber 排序no
     * @return 修改后的杆塔名
     */
    public static String getTpdTowerName(String towerName, long currentTowerNumber) {
        String tpdTowerName;
        if (currentTowerNumber == -99) {
            tpdTowerName = towerName;
        } else {
            if (towerName.contains("-")) {
                tpdTowerName = towerName.substring(0, towerName.lastIndexOf("-")) + "-" + currentTowerNumber;
            } else if (towerName.contains(App.APPEND_STR)) {
                tpdTowerName = towerName.substring(0, towerName.lastIndexOf(App.APPEND_STR)) + App.APPEND_STR + currentTowerNumber;
            } else if (towerName.contains("+")) {
                tpdTowerName = towerName.substring(0, towerName.lastIndexOf("+")) + "+" + currentTowerNumber;
            } else {
                tpdTowerName = String.format(Locale.CHINESE, "#%03d", currentTowerNumber);
            }
        }
        return tpdTowerName;
    }

    /**
     * 配网拍照的TaskDataBean列表
     */
    private List<TaskDataBean> peiwangShotTaskDataBeanList = new ArrayList<>();

    /**
     * 配网AI导航当前塔数据
     */
    private TowerPointData tmpNavTpd = null;


    //当前多回路的杆塔点位数据
    private List<TowerPointData> currentTowerPointDataList = new ArrayList<>();

    public List<TowerPointData> getCurrentTowerPointDataList() {
        return currentTowerPointDataList;
    }

    /**
     * 任务id
     */
    private long task_id;
    /**
     * 任务No
     */
    private String task_no;
    /**
     * 任务文件上传Bucket
     */
    private String task_media_bucket;

    /**
     * 第一张照片MediaIndex
     */
    private Integer startMediaIndex = -1;
    /**
     * 最后一张照片MediaIndex
     */
    private Integer endMediaIndex = -1;
    /**
     * 照片数量，因为记录的MediaIndex可能是不连续的
     */
    private Integer photoCount = 0;
    private String uploadFileName = "";
    /**
     * 下载的照片数量
     */
    private Integer downloadPhotoCount;

    /**
     * 上传的照片数量
     */
    private Integer uploadPhotoCount;

    /**
     * 下载的照片存放文件夹
     */
    private String photoFolderPath;

    /**
     * preview截图的照片存放文件夹
     */
    private String previewPhotoFolderPath;

    private String currentPreviewPhotoFolder;

    /**
     * 照片MediaIndex以_分割的字符串
     */
    private String otherTypeImageArray = "";

    /**
     * 照片详细信息列表
     */
    private List<PhotoInfo> photoInfoList;

    /**
     * 拍摄面编号： 1- 正面  2 - 左侧面  3 - 右侧面  4 - 反面
     */
    private int photoSideNumber;
    /**
     * 当前飞机状态
     */
    private AiriaDroneStatus currentTowerDroneLocation;
    /**
     * 飞机在塔上方时距离塔顶的距离
     */
    private double heightToTowerTop;
    /**
     * 塔顶中心长边宽度
     */
    private double towerTopCenterWidth;
    /**
     * 塔顶中心短边高度
     */
    private double towerTopCenterHeight;
    /**
     * 塔相对高
     */
    private double currentTowerRelativeHeight;
    /**
     * 塔绝对高
     */
    private double currentTowerAbsoluteHeight;

    /**
     * 塔头的高度
     */
    private double towerHeadHeight;

    /**
     * 是否为转角塔
     */
    private boolean isCornerTower;
    /**
     * 塔顶中心的识别结果
     */
    private Result towerTopCenterResult;
    /**
     * 电线前进方向坐标角度
     */
    private double upwardAverageAngle = 90;
    /**
     * 电线后退方向坐标角度
     */
    private double downwardAverageAngle = -90;

    /**
     * 电线前进方向机头角度
     */
    private Double forwardMoveDirectionAngle = null;
    /**
     * 电线后退方向机头角度
     */
    private Double backwardMoveDirectionAngle = null;

    /**
     * 电线前进方向导线的拍摄云台俯仰角度
     */
    private Float forwardGimbalPitch = null;
    /**
     * 电线后退方向导线的拍摄云台俯仰角度
     */
    private Float backwardGimbalPitch = null;

    //基建输电塔的前后左右指定距离的拍摄点位和朝向塔的机头目标角度，根据这个点位移动到相应位置即可开始某一边的三段拍照
    private JiJianTowerSideLocationAndHead
            forwardTowerSideLocationAndHead = null,
            backwardTowerSideLocationAndHead = null,
            leftTowerSideLocationAndHead = null,
            rightTowerSideLocationAndHead = null;

    // 基建输电塔的上中下指定拍摄位置的相对高度和云台俯仰角
    private JiJianTowerPartShootSetting topPartShootSetting = null, middleAndBottomPartShootSetting = null;

    /* 下一基塔方向的机头航向角度 */
    private double nextTowerDirectionAngle = -200;

    /* 上一基塔方向的机头航向角度 */
    private double preTowerDirectionAngle = -200;

    /* 下一基塔方向的机头航向角度列表 */
    private List<Double> nextTowerDirectionAngleList = new ArrayList<>();
    /**
     * 快巡输电塔的指定拍照点位和角度以及前进和后退导线角度
     */
    private KuaiXunTowerHeadAndSideLocation towerHeadAndSideLocation = null;

    /**
     * 照片dirNo以_分割的字符串
     */
    private String imageDirNoArray = "";

    /**
     * 照片fileNo以_分割的字符串
     */
    private String imageFileNoArray = "";

    /**
     * 配网AI导航中上一级塔新增的安全点和拍照点
     */
    private List<PointSimpleData> preTowerExtraPoints = new ArrayList<>();

    /**
     * 配网AI导航中下一级塔新增的安全点和拍照点
     */
    private List<PointSimpleData> nextTowerExtraPoints = new ArrayList<>();

    /**
     * 配网AI导航中当前塔塔顶生成的安全点和拍照点
     */
    private List<PointSimpleData> currentTowerAIPoints = new ArrayList<>();

    /**
     * 配网AI导航中下一级塔新生成的TaskDataBean
     */
    private List<TaskDataBean> nextTowerExtraTaskDataBeans = new ArrayList<>();

    /**
     * 配网AI导航中上一级杆塔信息保留，用于上一级塔添加点时填充信息
     */
    private TowerPointData preTowerPointData;

    //配网AI导航中上一级杆塔多回路的杆塔点位数据
    private List<TowerPointData> preTowerPointDataList = new ArrayList<>();

    public List<TowerPointData> getPreTowerPointDataList() {
        return preTowerPointDataList;
    }

    /**
     * 配网AI导航中新生成杆塔的航迹文件地址
     */
    private List<String> newTowerFilePathList = new ArrayList<>();

    /**
     * 配网AI导航所有塔数据
     */
    private List<TowerPointData> totalTowerPointDataList = new ArrayList<>();
    /**
     * 配网AI导航所有塔数据
     */
    private List<TowerPointData> totalTaskTowerPointDataList = new ArrayList<>();

    public List<String> getNewTowerFilePathList() {
        return newTowerFilePathList;
    }

    private List<LineParamData.LineTowerData> paramLineTowerDataList = new ArrayList<>();

    public List<LineParamData.LineTowerData> getParamLineTowerDataList() {
        return paramLineTowerDataList;
    }

    public void setParamLineTowerDataList(List<LineParamData.LineTowerData> paramLineTowerDataList) {
        this.paramLineTowerDataList = paramLineTowerDataList;
    }

    /**
     * 参数化航点模式进行飞塔
     */
    private boolean isWayPointFlyToTower = false;

    public boolean isWayPointFlyToTower() {
        return isWayPointFlyToTower;
    }

    public void setWayPointFlyToTower(boolean wayPointFlyToTower) {
        isWayPointFlyToTower = wayPointFlyToTower;
    }

    //记录线路杆塔信息，用于保存照片记录
    private List<LineTowerPhotoInfo> lineTowerPhotoInfoList = new ArrayList<>();

    public List<LineTowerPhotoInfo> getLineTowerPhotoInfoList() {
        return lineTowerPhotoInfoList;
    }

    public void setLineTowerPhotoInfoList(List<LineTowerPhotoInfo> lineTowerPhotoInfoList) {
        this.lineTowerPhotoInfoList = lineTowerPhotoInfoList;
    }

    /**
     * 当前杆塔的序号
     */
    private int currentTowerIndex = 0;

    /**
     * 当前杆塔在任务杆塔列表中的序号
     */
    private int currentTaskTowerIndex = 0;

    /**
     * 离起始位置最近的杆塔的序号
     */
    private int nearestTowerIndex = 0;

    public int getCurrentTowerIndex() {
        return currentTowerIndex;
    }

    public void setCurrentTowerIndex(int currentTowerIndex) {
        this.currentTowerIndex = currentTowerIndex;
    }

    public int getNearestTowerIndex() {
        return nearestTowerIndex;
    }

    public void setNearestTowerIndex(int nearestTowerIndex) {
        this.nearestTowerIndex = nearestTowerIndex;
    }

    public List<TowerPointData> getTotalTaskTowerPointDataList() {
        return totalTaskTowerPointDataList;
    }

    public int getCurrentTaskTowerIndex() {
        return currentTaskTowerIndex;
    }

    public void setCurrentTaskTowerIndex(int currentTaskTowerIndex) {
        this.currentTaskTowerIndex = currentTaskTowerIndex;
    }

    public List<TaskDataBean> getPeiwangShotTaskDataBeanList() {
        return peiwangShotTaskDataBeanList;
    }

    public long getCurrentTowerNumber() {
        return currentTowerNumber;
    }

    public void setCurrentTowerNumber(long currentTowerNumber) {
        this.currentTowerNumber = currentTowerNumber;
    }

    public TowerPointData getTmpNavTpd() {
        return tmpNavTpd;
    }

    public void setTmpNavTpd(TowerPointData tmpNavTpd) {
        this.tmpNavTpd = tmpNavTpd;
    }

    public boolean isTowerNoOrderIncreasing() {
        return towerNoOrderIncreasing;
    }

    public void setTowerNoOrderIncreasing(boolean towerNoOrderIncreasing) {
        this.towerNoOrderIncreasing = towerNoOrderIncreasing;
    }

    public double getNextTowerDirectionAngle() {
        return nextTowerDirectionAngle;
    }

    public void setNextTowerDirectionAngle(double nextTowerDirectionAngle) {
        this.nextTowerDirectionAngle = nextTowerDirectionAngle;
    }

    public JiJianTowerSideLocationAndHead getForwardTowerSideLocationAndHead() {
        return forwardTowerSideLocationAndHead;
    }

    public void setForwardTowerSideLocationAndHead(JiJianTowerSideLocationAndHead forwardTowerSideLocationAndHead) {
        this.forwardTowerSideLocationAndHead = forwardTowerSideLocationAndHead;
    }

    public JiJianTowerSideLocationAndHead getBackwardTowerSideLocationAndHead() {
        return backwardTowerSideLocationAndHead;
    }

    public void setBackwardTowerSideLocationAndHead(JiJianTowerSideLocationAndHead backwardTowerSideLocationAndHead) {
        this.backwardTowerSideLocationAndHead = backwardTowerSideLocationAndHead;
    }

    public JiJianTowerSideLocationAndHead getLeftTowerSideLocationAndHead() {
        return leftTowerSideLocationAndHead;
    }

    public void setLeftTowerSideLocationAndHead(JiJianTowerSideLocationAndHead leftTowerSideLocationAndHead) {
        this.leftTowerSideLocationAndHead = leftTowerSideLocationAndHead;
    }

    public JiJianTowerSideLocationAndHead getRightTowerSideLocationAndHead() {
        return rightTowerSideLocationAndHead;
    }

    public void setRightTowerSideLocationAndHead(JiJianTowerSideLocationAndHead rightTowerSideLocationAndHead) {
        this.rightTowerSideLocationAndHead = rightTowerSideLocationAndHead;
    }

    public JiJianTowerPartShootSetting getTopPartShootSetting() {
        return topPartShootSetting;
    }

    public void setTopPartShootSetting(JiJianTowerPartShootSetting topPartShootSetting) {
        this.topPartShootSetting = topPartShootSetting;
    }

    public JiJianTowerPartShootSetting getMiddleAndBottomPartShootSetting() {
        return middleAndBottomPartShootSetting;
    }

    public void setMiddleAndBottomPartShootSetting(JiJianTowerPartShootSetting middleAndBottomPartShootSetting) {
        this.middleAndBottomPartShootSetting = middleAndBottomPartShootSetting;
    }

    public KuaiXunTowerHeadAndSideLocation getTowerHeadAndSideLocation() {
        return towerHeadAndSideLocation;
    }

    public void setTowerHeadAndSideLocation(KuaiXunTowerHeadAndSideLocation towerHeadAndSideLocation) {
        this.towerHeadAndSideLocation = towerHeadAndSideLocation;
    }

    public double getUpwardAverageAngle() {
        return upwardAverageAngle;
    }

    public void setUpwardAverageAngle(double upwardAverageAngle) {
        this.upwardAverageAngle = upwardAverageAngle;
    }

    public double getDownwardAverageAngle() {
        return downwardAverageAngle;
    }

    public void setDownwardAverageAngle(double downwardAverageAngle) {
        this.downwardAverageAngle = downwardAverageAngle;
    }

    public Double getForwardMoveDirectionAngle() {
        return forwardMoveDirectionAngle;
    }

    public void setForwardMoveDirectionAngle(Double forwardMoveDirectionAngle) {
        this.forwardMoveDirectionAngle = forwardMoveDirectionAngle;
    }

    public Double getBackwardMoveDirectionAngle() {
        return backwardMoveDirectionAngle;
    }

    public void setBackwardMoveDirectionAngle(Double backwardMoveDirectionAngle) {
        this.backwardMoveDirectionAngle = backwardMoveDirectionAngle;
    }

    public Float getForwardGimbalPitch() {
        return forwardGimbalPitch;
    }

    public void setForwardGimbalPitch(Float forwardGimbalPitch) {
        this.forwardGimbalPitch = forwardGimbalPitch;
    }

    public Float getBackwardGimbalPitch() {
        return backwardGimbalPitch;
    }

    public void setBackwardGimbalPitch(Float backwardGimbalPitch) {
        this.backwardGimbalPitch = backwardGimbalPitch;
    }

    public Result getTowerTopCenterResult() {
        return towerTopCenterResult;
    }

    public void setTowerTopCenterResult(Result towerTopCenterResult) {
        this.towerTopCenterResult = towerTopCenterResult;
    }

    public void resetDataFlag() {
        startMediaIndex = -1;
        endMediaIndex = -1;
        photoFolderPath = null;
        previewPhotoFolderPath = null;
        photoCount = 0;
        downloadPhotoCount = 0;
        uploadPhotoCount = 0;
        uploadFileName = "";
        otherTypeImageArray = "";
    }


    public String getOtherTypeImageArray() {
        return otherTypeImageArray;
    }

    public void setOtherTypeImageArray(String otherTypeImageArray) {
        this.otherTypeImageArray = otherTypeImageArray;
    }

    public String getUploadFileName() {
        return uploadFileName;
    }

    public void setUploadFileName(String uploadFileName) {
        this.uploadFileName = uploadFileName;
    }

    public int getPhotoCount() {
        return photoCount;
    }

    public void setPhotoCount(int photoCount) {
        this.photoCount = photoCount;
    }

    public String getPreviewPhotoFolderPath() {
        return previewPhotoFolderPath;
    }

    public void setPreviewPhotoFolderPath(String previewPhotoFolderPath) {
        this.previewPhotoFolderPath = previewPhotoFolderPath;
    }

    public String getCurrentPreviewPhotoFolder() {
        return currentPreviewPhotoFolder;
    }

    public void setCurrentPreviewPhotoFolder(String currentPreviewPhotoFolder) {
        this.currentPreviewPhotoFolder = currentPreviewPhotoFolder;
    }

    public String getPhotoFolderPath() {
        return photoFolderPath;
    }

    public void setPhotoFolderPath(String photoFolderPath) {
        this.photoFolderPath = photoFolderPath;
    }

    public int getStartMediaIndex() {
        return startMediaIndex;
    }

    public void setStartMediaIndex(int startMediaIndex) {
        this.startMediaIndex = startMediaIndex;
    }

    public int getEndMediaIndex() {
        return endMediaIndex;
    }

    public void setEndMediaIndex(int endMediaIndex) {
        this.endMediaIndex = endMediaIndex;
    }

    public int getDownloadPhotoCount() {
        return downloadPhotoCount;
    }

    public void setDownloadPhotoCount(int downloadPhotoCount) {
        this.downloadPhotoCount = downloadPhotoCount;
    }

    public int getUploadPhotoCount() {
        return uploadPhotoCount;
    }

    public void setUploadPhotoCount(int uploadPhotoCount) {
        this.uploadPhotoCount = uploadPhotoCount;
    }

    public String getLineName() {
        return lineName;
    }

    public void setLineName(String lineName) {
        this.lineName = lineName;
    }

    public int getVoltage() {
        return voltage;
    }

    public void setVoltage(int voltage) {
        this.voltage = voltage;
    }

    public int getScene_id() {
        return scene_id;
    }

    public void setScene_id(int scene_id) {
        this.scene_id = scene_id;
    }

    public List<String> getLineNames() {
        return lineNames;
    }

    public void setLineNames(List<String> lineNames) {
        this.lineNames = lineNames;
    }

    public String getTower_no() {
        return tower_no;
    }

    public void setTower_no(String tower_no) {
        this.tower_no = tower_no;
    }

    public double getLongitude() {
        return longitude;
    }

    public void setLongitude(double longitude) {
        this.longitude = longitude;
    }

    public double getLatitude() {
        return latitude;
    }

    public void setLatitude(double latitude) {
        this.latitude = latitude;
    }

    public int getAltitude() {
        return altitude;
    }

    public void setAltitude(int altitude) {
        this.altitude = altitude;
    }

    public String getTaskName() {
        return taskName;
    }

    public void setTaskName(String taskName) {
        this.taskName = taskName;
    }

    public int getMode() {
        return mode;
    }

    public void setMode(int mode) {
        this.mode = mode;
    }

    public List<String> getTowerNames() {
        return towerNames;
    }

    public void setTowerNames(List<String> towerNames) {
        this.towerNames = towerNames;
    }

    public int getTowerCount() {
        return towerCount;
    }

    public void setTowerCount(int towerCount) {
        this.towerCount = towerCount;
    }

    public long getTask_id() {
        return task_id;
    }

    public void setTask_id(long task_id) {
        this.task_id = task_id;
    }

    public String getTask_no() {
        return task_no;
    }

    public void setTask_no(String task_no) {
        this.task_no = task_no;
    }

    public String getTask_media_bucket() {
        return task_media_bucket;
    }

    public void setTask_media_bucket(String task_media_bucket) {
        this.task_media_bucket = task_media_bucket;
    }

    public List<PhotoInfo> getPhotoInfoList() {
        if (photoInfoList == null) {
            photoInfoList = new ArrayList<>();
        }
        return photoInfoList;
    }

    public void setPhotoInfoList(List<PhotoInfo> photoInfoList) {
        this.photoInfoList = photoInfoList;
    }

    public List<PointSimpleData> getPreTowerExtraPoints() {
        return preTowerExtraPoints;
    }

    public void setPreTowerExtraPoints(List<PointSimpleData> preTowerExtraPoints) {
        this.preTowerExtraPoints = preTowerExtraPoints;
    }

    public List<PointSimpleData> getNextTowerExtraPoints() {
        return nextTowerExtraPoints;
    }

    public void setNextTowerExtraPoints(List<PointSimpleData> towerExtraPoints) {
        this.nextTowerExtraPoints = towerExtraPoints;
    }

    public List<PointSimpleData> getCurrentTowerAIPoints() {
        return currentTowerAIPoints;
    }

    public void setCurrentTowerAIPoints(List<PointSimpleData> currentTowerAIPoints) {
        this.currentTowerAIPoints = currentTowerAIPoints;
    }

    public List<TaskDataBean> getNextTowerExtraTaskDataBeans() {
        return nextTowerExtraTaskDataBeans;
    }

    public TowerPointData getPreTowerPointData() {
        return preTowerPointData;
    }

    public void setPreTowerPointData(TowerPointData preTowerPointData) {
        TowerPointData towerPointData = new TowerPointData();
        towerPointData.setTowerFile(preTowerPointData.getTowerFile());
        towerPointData.setLineName(preTowerPointData.getLineName());
        towerPointData.setTowerName(preTowerPointData.getTowerName());
        towerPointData.setTowerLat(preTowerPointData.getTowerLat());
        towerPointData.setTowerLon(preTowerPointData.getTowerLon());
        towerPointData.setName(preTowerPointData.getName()); // 补采的点位会用到这个作为照片名称MediaName的线路杆塔名
        towerPointData.setNextTowerName(preTowerPointData.getNextTowerName());
        towerPointData.setChannelTowerName(preTowerPointData.getChannelTowerName());
        this.preTowerPointData = towerPointData;
    }

    public void resetExtraPointsInfo() {
        preTowerPointData = null;
        preTowerExtraPoints.clear();
        nextTowerExtraPoints.clear();
        nextTowerExtraTaskDataBeans.clear();
    }

    public List<TowerPointData> getTotalTowerPointDataList() {
        return totalTowerPointDataList;
    }

    public void updatePhotoInfoList(int isPanorama, int photoRowIndex, int photoColumnIndex, double aircraftHead,
                                    String towerDirection, int maxColumn, RectF panoramaRectF, int isSuperResolution, int isKeyShot, PhotoInfo.KeyShotRect keyShotRectF) {
        PhotoInfo photoInfo = new PhotoInfo();
        photoInfo.setPanorama(isPanorama);
        photoInfo.setPhotoRowIndex(photoRowIndex);
        photoInfo.setPhotoColumnIndex(photoColumnIndex);
        photoInfo.setAircraftHead(aircraftHead);
        photoInfo.setTowerDirection(towerDirection);
        photoInfo.setMax_column(maxColumn);
        PhotoInfo.PanoramaRect panoramaRect = new PhotoInfo.PanoramaRect();
        if (panoramaRectF != null) {
            panoramaRect.setX(panoramaRectF.left / AiProvider.getINSTANCE().getBitmapWH().width);
            panoramaRect.setY(panoramaRectF.top / AiProvider.getINSTANCE().getBitmapWH().height);
            panoramaRect.setX1(panoramaRectF.right / AiProvider.getINSTANCE().getBitmapWH().width);
            panoramaRect.setY1(panoramaRectF.bottom / AiProvider.getINSTANCE().getBitmapWH().height);
        }
        photoInfo.setPanoramaRect(panoramaRect);
        photoInfo.setIsSuperResolution(isSuperResolution);
        photoInfo.setIsKeyShot(isKeyShot);
        PhotoInfo.KeyShotRect keyShotRect = new PhotoInfo.KeyShotRect();
        if (keyShotRectF != null) {
            keyShotRect.x = keyShotRectF.getX();
            keyShotRect.y = keyShotRectF.getY();
        }
        photoInfo.setKeyShotRect(keyShotRect);
        Log.i(TAG, "updatePhotoInfoList :" + photoInfo.toString());
        getPhotoInfoList().add(photoInfo);
    }

    public int getPhotoSideNumber() {
        return photoSideNumber;
    }

    public void setPhotoSideNumber(int photoSideNumber) {
        this.photoSideNumber = photoSideNumber;
    }


    public AiriaDroneStatus getCurrentTowerDroneLocation() {
        return currentTowerDroneLocation;
    }

    public void setCurrentTowerDroneLocation(AiriaDroneStatus currentTowerDroneLocation) {
        this.currentTowerDroneLocation = currentTowerDroneLocation;
    }

    public double getHeightToTowerTop() {
        return heightToTowerTop;
    }

    public void setHeightToTowerTop(double heightToTowerTop) {
        this.heightToTowerTop = heightToTowerTop;
    }

    public double getTowerTopCenterWidth() {
        return towerTopCenterWidth;
    }

    public void setTowerTopCenterWidth(double towerTopCenterWidth) {
        this.towerTopCenterWidth = towerTopCenterWidth;
    }

    public double getTowerTopCenterHeight() {
        return towerTopCenterHeight;
    }

    public void setTowerTopCenterHeight(double towerTopCenterHeight) {
        this.towerTopCenterHeight = towerTopCenterHeight;
    }

    public double getCurrentTowerRelativeHeight() {
        return currentTowerRelativeHeight;
    }

    public void setCurrentTowerRelativeHeight(double currentTowerRelativeHeight) {
        this.currentTowerRelativeHeight = currentTowerRelativeHeight;
    }

    public double getCurrentTowerAbsoluteHeight() {
        return currentTowerAbsoluteHeight;
    }

    public void setCurrentTowerAbsoluteHeight(double currentTowerAbsoluteHeight) {
        this.currentTowerAbsoluteHeight = currentTowerAbsoluteHeight;
    }

    public double getTowerHeadHeight() {
        return towerHeadHeight;
    }

    public void setTowerHeadHeight(double towerHeadHeight) {
        this.towerHeadHeight = towerHeadHeight;
    }

    public boolean isCornerTower() {
        return isCornerTower;
    }

    public void setCornerTower(boolean cornerTower) {
        isCornerTower = cornerTower;
    }

    public String getImageDirNoArray() {
        return imageDirNoArray;
    }

    public void setImageDirNoArray(String imageDirNoArray) {
        this.imageDirNoArray = imageDirNoArray;
    }

    public String getImageFileNoArray() {
        return imageFileNoArray;
    }

    public void setImageFileNoArray(String imageFileNoArray) {
        this.imageFileNoArray = imageFileNoArray;
    }

    @Override
    public String toString() {
        return "LineTowerTaskData{" +
                "downloadFileName='" + downloadFileName + '\'' +
                ", peiWangLineAndTowerPatchList=" + peiWangLineAndTowerPatchList +
                ", lastPhotoIndexInTask=" + lastPhotoIndexInTask +
                ", lastTowerIndexInTask=" + lastTowerIndexInTask +
                ", lineName='" + lineName + '\'' +
                ", voltage=" + voltage +
                ", scene_id=" + scene_id +
                ", tower_no='" + tower_no + '\'' +
                ", longitude=" + longitude +
                ", latitude=" + latitude +
                ", altitude=" + altitude +
                ", taskName='" + taskName + '\'' +
                ", mode=" + mode +
                ", lineNames=" + lineNames +
                ", towerNames=" + towerNames +
                ", towerCount=" + towerCount +
                ", towerNoOrderIncreasing=" + towerNoOrderIncreasing +
                ", currentTowerNumber=" + currentTowerNumber +
                ", peiwangShotTaskDataBeanList=" + peiwangShotTaskDataBeanList +
                ", tmpNavTpd=" + tmpNavTpd +
                ", task_id=" + task_id +
                ", task_no='" + task_no + '\'' +
                ", task_media_bucket='" + task_media_bucket + '\'' +
                ", startMediaIndex=" + startMediaIndex +
                ", endMediaIndex=" + endMediaIndex +
                ", photoCount=" + photoCount +
                ", uploadFileName='" + uploadFileName + '\'' +
                ", downloadPhotoCount=" + downloadPhotoCount +
                ", uploadPhotoCount=" + uploadPhotoCount +
                ", photoFolderPath='" + photoFolderPath + '\'' +
                ", previewPhotoFolderPath='" + previewPhotoFolderPath + '\'' +
                ", otherTypeImageArray='" + otherTypeImageArray + '\'' +
                ", photoInfoList=" + photoInfoList +
                ", photoSideNumber=" + photoSideNumber +
                ", currentTowerDroneLocation=" + currentTowerDroneLocation +
                ", heightToTowerTop=" + heightToTowerTop +
                ", towerTopCenterWidth=" + towerTopCenterWidth +
                ", towerTopCenterHeight=" + towerTopCenterHeight +
                ", currentTowerRelativeHeight=" + currentTowerRelativeHeight +
                ", currentTowerAbsoluteHeight=" + currentTowerAbsoluteHeight +
                ", towerHeadHeight=" + towerHeadHeight +
                ", isCornerTower=" + isCornerTower +
                ", towerTopCenterResult=" + towerTopCenterResult +
                ", upwardAverageAngle=" + upwardAverageAngle +
                ", downwardAverageAngle=" + downwardAverageAngle +
                ", forwardMoveDirectionAngle=" + forwardMoveDirectionAngle +
                ", backwardMoveDirectionAngle=" + backwardMoveDirectionAngle +
                ", forwardTowerSideLocationAndHead=" + forwardTowerSideLocationAndHead +
                ", backwardTowerSideLocationAndHead=" + backwardTowerSideLocationAndHead +
                ", leftTowerSideLocationAndHead=" + leftTowerSideLocationAndHead +
                ", rightTowerSideLocationAndHead=" + rightTowerSideLocationAndHead +
                ", topPartShootSetting=" + topPartShootSetting +
                ", middleAndBottomPartShootSetting=" + middleAndBottomPartShootSetting +
                ", nextTowerDirectionAngle=" + nextTowerDirectionAngle +
                ", preTowerDirectionAngle=" + preTowerDirectionAngle +
                ", nextTowerDirectionAngleList=" + nextTowerDirectionAngleList +
                ", towerHeadAndSideLocation=" + towerHeadAndSideLocation +
                ", imageDirNoArray='" + imageDirNoArray + '\'' +
                ", imageFileNoArray='" + imageFileNoArray + '\'' +
                ", preTowerExtraPoints=" + preTowerExtraPoints +
                ", nextTowerExtraPoints=" + nextTowerExtraPoints +
                ", nextTowerExtraTaskDataBeans=" + nextTowerExtraTaskDataBeans +
                ", preTowerPointData=" + preTowerPointData +
                ", newTowerFilePathList=" + newTowerFilePathList +
                ", totalTowerPointDataList=" + totalTowerPointDataList +
                ", lineTowerPhotoInfoList=" + lineTowerPhotoInfoList +
                '}';
    }

    public double getPreTowerDirectionAngle() {
        return preTowerDirectionAngle;
    }

    public void setPreTowerDirectionAngle(double preTowerDirectionAngle) {
        this.preTowerDirectionAngle = preTowerDirectionAngle;
    }

    public List<Double> getNextTowerDirectionAngleList() {
        return nextTowerDirectionAngleList;
    }

    public void setNextTowerDirectionAngleList(List<Double> nextTowerDirectionAngleList) {
        this.nextTowerDirectionAngleList = nextTowerDirectionAngleList;
    }

    public int getLastPhotoIndexInTask() {
        return lastPhotoIndexInTask;
    }

    public void setLastPhotoIndexInTask(int lastPhotoIndexInTask) {
        this.lastPhotoIndexInTask = lastPhotoIndexInTask;
    }

    public int getLastTowerIndexInTask() {
        return lastTowerIndexInTask;
    }

    public void setLastTowerIndexInTask(int lastTowerIndexInTask) {
        this.lastTowerIndexInTask = lastTowerIndexInTask;
    }


    //判断每基杆塔是否走到预写下一基杆塔信息步骤
    private boolean isUpdateNextTower = true;

    public boolean isUpdateNextTower() {
        return isUpdateNextTower;
    }

    public void setUpdateNextTower(boolean updateNextTower) {
        isUpdateNextTower = updateNextTower;
    }

    public static class PhotoInfo {
        /**
         * 是否是全景图：0 - 否  1 - 是
         */
        private int isPanorama;
        /**
         * 照片行index
         */
        private int photoRowIndex;
        /**
         * 照片列index
         */
        private int photoColumnIndex;
        /**
         * 飞机朝向
         */
        private double aircraftHead;
        /**
         * 塔方向 N（北） E（东） W（西） S（南）
         */
        private String towerDirection;
        /**
         * 最大列数
         */
        private int max_column;
        /**
         * 塔全貌框范围，指目标范围在广角画面上的占比框 [l,t,r,b]范围为[0-1,0-1,0-1,0-1]
         */
        private PanoramaRect panoramaRect;
        /**
         * 是否为超清矩阵拍照 0 - 否  1 - 是
         */
        private int isSuperResolution;

        /**
         * 外层目录编号 ps：DJI_202212141413_038中的38
         */
        private String dirNo;

        /**
         * 超清矩阵拍照的文件夹编号， ps：DJI_20221214141817_0003_SUPR 中的3
         */
        private String superNo;

        /**
         * 照片的编号 ps：DJI_20221214141808_0001_T.JPG(1_T)  DJI_20221214141834_0001_SUPR.JPG(1_SUPR)
         */
        private String fileNo;

        /**
         * 是否为补拍关键点位照片 ：0 - 否  1 - 是
         */
        private int isKeyShot;

        /**
         * 人工辅助补拍框，为当前面全景框的所在位置占比。
         */
        private KeyShotRect keyShotRect;


        public int isPanorama() {
            return isPanorama;
        }

        public void setPanorama(int panorama) {
            isPanorama = panorama;
        }

        public int getPhotoRowIndex() {
            return photoRowIndex;
        }

        public void setPhotoRowIndex(int photoRowIndex) {
            this.photoRowIndex = photoRowIndex;
        }

        public int getPhotoColumnIndex() {
            return photoColumnIndex;
        }

        public void setPhotoColumnIndex(int photoColumnIndex) {
            this.photoColumnIndex = photoColumnIndex;
        }

        public double getAircraftHead() {
            return aircraftHead;
        }

        public void setAircraftHead(double aircraftHead) {
            this.aircraftHead = aircraftHead;
        }

        public String getTowerDirection() {
            return towerDirection;
        }

        public void setTowerDirection(String towerDirection) {
            this.towerDirection = towerDirection;
        }

        public int getMax_column() {
            return max_column;
        }

        public void setMax_column(int max_column) {
            this.max_column = max_column;
        }

        public PanoramaRect getPanoramaRect() {
            return panoramaRect;
        }

        public void setPanoramaRect(PanoramaRect panoramaRect) {
            this.panoramaRect = panoramaRect;
        }

        public int isSuperResolution() {
            return isSuperResolution;
        }

        public void setIsSuperResolution(int isSuperResolution) {
            this.isSuperResolution = isSuperResolution;
        }

        public String getDirNo() {
            return dirNo;
        }

        public void setDirNo(String dirNo) {
            this.dirNo = dirNo;
        }

        public String getSuperNo() {
            return superNo;
        }

        public void setSuperNo(String superNo) {
            this.superNo = superNo;
        }

        public String getFileNo() {
            return fileNo;
        }

        public void setFileNo(String fileNo) {
            this.fileNo = fileNo;
        }

        public int isKeyShot() {
            return isKeyShot;
        }

        public void setIsKeyShot(int isKeyShot) {
            this.isKeyShot = isKeyShot;
        }

        public KeyShotRect getKeyShotRect() {
            return keyShotRect;
        }

        public void setKeyShotRect(KeyShotRect keyShotRect) {
            this.keyShotRect = keyShotRect;
        }

        @Override
        public String toString() {
            if (isPanorama == 0) {
                if (isKeyShot == 1) {
                    return "PhotoInfo{" +
                            "isPanorama=" + isPanorama +
                            ", isKeyShot=" + isKeyShot +
                            ", keyShotRect=" + keyShotRect +
                            ", panoramaRect=" + panoramaRect +
                            ", dirNo=" + dirNo +
                            ", superNo=" + superNo +
                            ", fileNo=" + fileNo +
                            ", photoRowIndex=" + photoRowIndex +
                            ", photoColumnIndex=" + photoColumnIndex +
                            ", isSuperResolution=" + isSuperResolution +
                            ", aircraftHead=" + aircraftHead +
                            ", towerDirection='" + towerDirection + '\'' +
                            ", max_column=" + max_column +
                            '}';
                } else {
                    return "PhotoInfo{" +
                            "isPanorama=" + isPanorama +
                            ", isSuperResolution=" + isSuperResolution +
                            ", isKeyShot=" + isKeyShot +
                            ", dirNo=" + dirNo +
                            ", superNo=" + superNo +
                            ", fileNo=" + fileNo +
                            ", photoRowIndex=" + photoRowIndex +
                            ", photoColumnIndex=" + photoColumnIndex +
                            ", aircraftHead=" + aircraftHead +
                            ", towerDirection='" + towerDirection + '\'' +
                            ", max_column=" + max_column +
                            ", panoramaRect=" + panoramaRect +
                            ", keyShotRect=" + keyShotRect +
                            '}';
                }

            } else {
                return "PhotoInfo{" +
                        "isPanorama=" + isPanorama +
                        ", isSuperResolution=" + isSuperResolution +
                        ", panoramaRect=" + panoramaRect +
                        ", max_column=" + max_column +
                        ", dirNo=" + dirNo +
                        ", superNo=" + superNo +
                        ", fileNo=" + fileNo +
                        ", photoRowIndex=" + photoRowIndex +
                        ", photoColumnIndex=" + photoColumnIndex +
                        ", aircraftHead=" + aircraftHead +
                        ", towerDirection='" + towerDirection + '\'' +
                        ", isKeyShot=" + isKeyShot +
                        ", keyShotRect=" + keyShotRect +
                        '}';
            }
        }

        /**
         * [x,y,x1,y1]范围为[0-1,0-1,0-1,0-1]
         */
        public static class PanoramaRect {
            private float x;
            private float y;
            private float x1;
            private float y1;

            public float getX() {
                return x;
            }

            public void setX(float x) {
                this.x = x;
            }

            public float getY() {
                return y;
            }

            public void setY(float y) {
                this.y = y;
            }

            public float getX1() {
                return x1;
            }

            public void setX1(float x1) {
                this.x1 = x1;
            }

            public float getY1() {
                return y1;
            }

            public void setY1(float y1) {
                this.y1 = y1;
            }

            @Override
            public String toString() {
                return "PanoramaRect{" +
                        "x=" + x +
                        ", y=" + y +
                        ", x1=" + x1 +
                        ", y1=" + y1 +
                        '}';
            }
        }

        /**
         * [x,y]范围为[0-1,0-1]
         */
        public static class KeyShotRect {
            private float x;
            private float y;

            public float getX() {
                return x;
            }

            public void setX(float x) {
                this.x = x;
            }

            public float getY() {
                return y;
            }

            public void setY(float y) {
                this.y = y;
            }

            @Override
            public String toString() {
                return "KeyShotRect{" +
                        "centerX=" + x +
                        ", centerY=" + y +
                        '}';
            }
        }
    }

}
