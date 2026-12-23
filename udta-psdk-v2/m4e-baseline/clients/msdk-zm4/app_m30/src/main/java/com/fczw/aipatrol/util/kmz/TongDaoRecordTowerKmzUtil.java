package com.fczw.aipatrol.util.kmz;

import android.text.TextUtils;

import com.airia.drone.application.App;
import com.airia.drone.core.AiriaCamera;
import com.airia.drone.core.AiriaDroneController;
import com.fczw.aipatrol.autopilot.shudian.kuaixun.TongDaoRecordData;
import com.fczw.aipatrol.data.PointSimpleData;
import com.fczw.aipatrol.util.FileUtil;
import com.fczw.aipatrol.util.GsonUtil;
import com.tencent.mars.xlog.Log;

import org.dom4j.Document;
import org.dom4j.DocumentHelper;
import org.dom4j.Element;
import org.dom4j.io.OutputFormat;
import org.dom4j.io.XMLWriter;
import org.jetbrains.annotations.NotNull;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FileWriter;
import java.io.IOException;
import java.io.Writer;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import dji.sdk.keyvalue.value.camera.CameraType;
import dji.sdk.keyvalue.value.product.ProductType;


public class TongDaoRecordTowerKmzUtil {
    private static final String TAG = "Patrol@TongDaoRecordTowerKmzUtil";

    /**
     * @param filePath
     * @param tongDaoRecordDataList
     * @param heightRelative
     * @param missionId
     * @param takeoffAlt
     * @param flySpeed
     * @returnl
     */
    public static String createKmz(String filePath, List<TongDaoRecordData> tongDaoRecordDataList, boolean heightRelative,
                                   @NotNull String missionId, double takeoffAlt, double flySpeed, String finishAction) {
        FileUtil.printLongText(TAG, "createKmz tongDaoRecordDataList :" + GsonUtil.getJsonString(tongDaoRecordDataList));
        if (tongDaoRecordDataList == null || tongDaoRecordDataList.isEmpty()) {
            Log.d(TAG, "createKmz tongDaoRecordDataList isEmpty");
            return null;
        }
        String firstMediaName = "";
        for (int i = 0; i < tongDaoRecordDataList.size(); i++) {
            if (tongDaoRecordDataList.get(i).getPointSimpleData().getShoot() &&
                    !TextUtils.isEmpty(tongDaoRecordDataList.get(i).getPointSimpleData().getMediaName())) {
                firstMediaName = tongDaoRecordDataList.get(i).getPointSimpleData().getMediaName();
                break;
            }
        }
        if (TextUtils.isEmpty(firstMediaName)) {
            Log.d(TAG, "cannot get the line and tower name");
            firstMediaName = "基建测试线" + App.APPEND_STR + "#000";
        }
        String tower_path = filePath + "/" + firstMediaName.split(App.APPEND_STR)[0];
        File file = new File(tower_path);
        if (!file.exists()) {
            file.mkdirs();
        }
        Log.d(TAG, "createKmz tower_path :" + tower_path + " 仿真中：" + heightRelative);

        String wpmz_path = tower_path + "/wpmz";
        File file1 = new File(wpmz_path);
        if (!file1.exists()) {
            file1.mkdirs();
        }
        Log.d(TAG, "createKmz wpmz_path :" + wpmz_path);

        String templateFileName = wpmz_path + "/" + "template.kml";
        try {
            createTemplate(templateFileName, tongDaoRecordDataList, heightRelative, takeoffAlt, flySpeed, finishAction);
        } catch (Exception e) {
            Log.printErrStackTrace(TAG, e, "createTemplate fail ");
            return null;
        }
        String waylinesFileName = wpmz_path + "/" + "waylines.wpml";
        try {
            createWaylines(waylinesFileName, tongDaoRecordDataList, takeoffAlt, flySpeed, finishAction);
        } catch (Exception e) {
            Log.printErrStackTrace(TAG, e, "create waylines fail ");
            return null;
        }
        String kmz_path = filePath + "/" + missionId + ".kmz";
        Log.d(TAG, "createKmz kmz_path :" + kmz_path);
        if (zipFolder(wpmz_path, kmz_path)) {
            return kmz_path;
        } else {
            return null;
        }
    }

    /**
     * @param filename
     * @param pointSimpleDataList
     * @param heightRelative
     * @param takeoffAlt
     * @param flySpeed
     * @throws Exception
     */
    public static void createTemplate(String filename, List<TongDaoRecordData> pointSimpleDataList,
                                      boolean heightRelative, double takeoffAlt, double flySpeed, String finishAction) throws Exception {
        Element root = DocumentHelper.createElement("kml");
        Document document = DocumentHelper.createDocument(root);
        document.setXMLEncoding("UTF-8");
        root.addNamespace("xmlns", "http://www.opengis.net/kml/2.2");
        root.addNamespace("wpml", "http://www.dji.com/wpmz/1.0.3");
        Element documentElement = root.addElement("Document");
        documentElement.addElement("wpml:createTime").addText(Long.toString(System.currentTimeMillis()));
        documentElement.addElement("wpml:updateTime").addText(Long.toString(System.currentTimeMillis()));
        addMissionConfig(documentElement, takeoffAlt, flySpeed, finishAction);
        addTemplateFolder(documentElement, pointSimpleDataList, heightRelative, takeoffAlt, flySpeed);
        try {
            Writer fileWriter = new FileWriter(filename);
            //换行
            OutputFormat format = new OutputFormat();
            format.setEncoding("UTF-8");
            format.setNewlines(true);
            // 生成缩进
            format.setIndent(true);
            //dom4j提供了专门写入文件的对象XMLWriter
            XMLWriter xmlWriter = new XMLWriter(fileWriter, format);
            xmlWriter.write(document);
            xmlWriter.flush();
            xmlWriter.close();
        } catch (IOException e) {
            throw e;
        }
    }

    public static void createWaylines(String filename, List<TongDaoRecordData> pointSimpleDataList,
                                      double takeoffAlt, double flySpeed, String finishAction) throws Exception {
        Element root = DocumentHelper.createElement("kml");
        Document document = DocumentHelper.createDocument(root);
        document.setXMLEncoding("UTF-8");
        root.addNamespace("xmlns", "http://www.opengis.net/kml/2.2");
        root.addNamespace("wpml", "http://www.dji.com/wpmz/1.0.0");
        Element documentElement = root.addElement("Document");
        addMissionConfig(documentElement, takeoffAlt, flySpeed, finishAction);
        addWaylinesFolder(documentElement, pointSimpleDataList, flySpeed);
        try {
            Writer fileWriter = new FileWriter(filename);
            //换行
            OutputFormat format = new OutputFormat();
            format.setEncoding("UTF-8");
            format.setNewlines(true);
            // 生成缩进
            format.setIndent(true);
            //dom4j提供了专门写入文件的对象XMLWriter
            XMLWriter xmlWriter = new XMLWriter(fileWriter, format);
            xmlWriter.write(document);
            xmlWriter.flush();
            xmlWriter.close();
        } catch (IOException e) {
            throw e;
        }
    }

    /**
     * 任务飞行配置
     * <p>
     * flyToWaylineMode  飞向首航点模式   safely：安全模式 / pointToPoint：倾斜飞行模式
     * safely：安全模式
     * （M300）飞行器起飞，上升至首航点高度，再平飞至首航点。如果首航点低于起飞点，则起飞后平飞至首航点上方再下降。
     * （M30）飞行器起飞，上升至首航点高度，再平飞至首航点。如果首航点低于“安全起飞高度”，则起飞至“安全起飞高度”后，平飞至首航点上方再下降。注意“安全起飞高度”仅在飞行器未起飞时生效。
     * <p>
     * pointToPoint：倾斜飞行模式
     * （M300）飞行器起飞后，倾斜飞到首航点。
     * （M30）飞行器起飞至“安全起飞高度”，再倾斜爬升至首航点。如果首航点高度低于“安全起飞高度”，则先平飞后下降。注意“安全起飞高度”仅在飞行器未起飞时生效。
     * <p>
     * <p>
     * finishAction    航线结束动作   goHome：返航 / noAction 无动作 / autoLand 原地降落 / gotoFirstWaypoint 飞向航线起始点
     * <p>
     * exitOnRCLost    失控是否继续执行航线     goContinue：继续执行航线 / executeLostAction：退出航线，执行失控动作
     * <p>
     * executeRCLostAction 失控动作类型    goBack：返航 / landing：降落 / hover：悬停
     * <p>
     * takeOffSecurityHeight  安全起飞高度  单位m [1.5, 1500]
     * （高度模式：相对起飞点高度）注：飞行器起飞后，先爬升至该高度，再根据“飞向首航点模式”的设置飞至首航点。
     * ！！！！该元素仅在飞行器未起飞时生效，意味着空中再上传任务时需要考虑添加安全过渡点！！！！
     * <p>
     * globalTransitionalSpeed  全局航线过渡速度  单位m/s，
     * > 0 注：飞行器飞往每条航线首航点的速度。航线任务中断时，飞行器从当前位置恢复至断点的速度
     *
     * <p>
     * <wpml:droneInfo>
     * droneEnumValue   飞行器机型主类型  60 M300 RTK / 67 M30 / 77 Mavic 3
     * droneSubEnumValue  飞行器机型子类型 M300 RTK :0; M30参数： 1 M30T三光 / 0 M30双光;  Mavic 3参数： 1 M3T / 0 M3E
     * <p>
     * <wpml:payloadInfo>
     * payloadEnumValue  负载机型主类型    42（机型：H20）,43（机型：H20T）,50（机型：P1）,52（机型：M30双光相机）,53（机型：M30T三光相机）,61（机型：H20N）,90742（机型：L1）,67（机型：M3T）,66（机型：M3E）
     * payloadSubEnumValue  负载机型子类型   ZENMUSE_P1：0（LENS_24mm）,1（LENS_35mm）,2（LENS_50mm）
     * payloadPositionIndex  负载挂载位置  0：飞行器1号挂载位置。/ 1：飞行器2号挂载位置。 / 2：飞行器3号挂载位置。
     *
     * @param documentElement
     */
    private static void addMissionConfig(Element documentElement, double takeoffAlt, double flySpeed, String finishAction) {
        Element missionConfigElement = documentElement.addElement("wpml:missionConfig");
        missionConfigElement.addElement("wpml:flyToWaylineMode").addText("safely"); //飞向首航点模式
        missionConfigElement.addElement("wpml:finishAction").addText(finishAction);//航线结束动作
        missionConfigElement.addElement("wpml:exitOnRCLost").addText("goContinue");//失控是否继续执行航线
        missionConfigElement.addElement("wpml:executeRCLostAction").addText("hover");//失控动作类型
        missionConfigElement.addElement("wpml:takeOffSecurityHeight").addText(Double.toString(takeoffAlt));//安全起飞高度
        missionConfigElement.addElement("wpml:globalTransitionalSpeed").addText(String.valueOf(flySpeed));//全局航线过渡速度

        Element droneInfoElement = missionConfigElement.addElement("wpml:droneInfo");
        String droneEnumValue = "";
        String droneSubEnumValue = "";
        if (ProductType.M300_RTK.equals(AiriaDroneController.getProductType())) {
            droneEnumValue = "60";
            droneSubEnumValue = "0";
        } else if (CameraType.M30.equals(AiriaCamera.getCameraType())) {
            droneEnumValue = "67";
            droneSubEnumValue = "0";
        } else if (CameraType.M30T.equals(AiriaCamera.getCameraType())) {
            droneEnumValue = "67";
            droneSubEnumValue = "1";
        } else if (CameraType.M3E.equals(AiriaCamera.getCameraType())) {
            droneEnumValue = "77";
            droneSubEnumValue = "0";
        } else if (CameraType.M3T.equals(AiriaCamera.getCameraType())) {
            droneEnumValue = "77";
            droneSubEnumValue = "1";
        }
        droneInfoElement.addElement("wpml:droneEnumValue").addText(droneEnumValue);
        droneInfoElement.addElement("wpml:droneSubEnumValue").addText(droneSubEnumValue);

        Element payloadInfoElement = missionConfigElement.addElement("wpml:payloadInfo");
        String payloadValue = "";
        switch (AiriaCamera.getCameraType()) {
            case ZENMUSE_H20:
                payloadValue = "42";
                break;
            case ZENMUSE_H20T:
                payloadValue = "43";
                break;
            case ZENMUSE_L1:
                payloadValue = "90742";
                break;
            case M30:
                payloadValue = "52";
                break;
            case M30T:
                payloadValue = "53";
                break;
            case ZENMUSE_H20N:
                payloadValue = "61";
                break;
            case ZENMUSE_P1:
                payloadValue = "50";
                break;
            case M3E:
                payloadValue = "67";
                break;
            case M3T:
                payloadValue = "66";
                break;

        }
        payloadInfoElement.addElement("wpml:payloadEnumValue").addText(payloadValue);
        payloadInfoElement.addElement("wpml:payloadSubEnumValue").addText("0");
        payloadInfoElement.addElement("wpml:payloadPositionIndex").addText("0");
    }

    /**
     * templateType 预定义模板类型   waypoint：航点飞行 / mapping2d：建图航拍 /  mapping3d：倾斜摄影 /  mappingStrip：航带飞行
     * templateId   模板ID
     * <p>
     * <wpml:waylineCoordinateSysParam>
     * coordinateMode  经纬度坐标系   WGS84：当前固定使用WGS84坐标系
     * heightMode     航点高程参考平面  EGM96：使用海拔高编辑 / relativeToStartPoint：使用相对点的高度进行编辑 / aboveGroundLevel：使用地形数据，AGL下编辑
     * positioningType 经纬度与高度数据源,非必需元素
     * 注：该元素仅用于标记位置数据来源，不影响实际航线执行。
     * 1.GPS：位置数据采集来源为GPS/BDS/GLONASS/GALILEO等 /
     * 2.RTKBaseStation：采集位置数据时，使用RTK基站进行差分定位
     * 3.QianXun：采集位置数据时，使用千寻网络RTK进行查分定位 /
     * 4.Custom：采集位置数据时，使用自定义网络RTK进行查分定位
     * <p>
     * autoFlightSpeed   全局航线飞行速度
     * globalHeight
     * caliFlightEnable   是否开启标定飞行 0：不开启 / 1：开启
     * <p>
     * gimbalPitchMode   云台俯仰角控制模式
     * 1.manual：手动控制。飞行器从一个航点飞向下一个航点的过程中，支持用户手动控制云台的俯仰角度；若无用户控制，则保持飞离航点时的云台俯仰角度。
     * 2.usePointSetting：依照每个航点设置。飞行器从一个航点飞向下一个航点的过程中，云台俯仰角均匀过渡至下一个航点的俯仰角。
     * <p>
     * globalWaypointHeadingParam 全局偏航角模式参数   默认都是跟随航线
     * 1.manual：手动控制。
     * 2.followWayline 跟随航线
     * <p>
     * globalWaypointTurnMode  全局航点类型（全局航点转弯模式）
     * 1.coordinateTurn：协调转弯，不过点，提前转弯
     * 2.toPointAndStopWithDiscontinuityCurvature：直线飞行，飞行器到点停
     * 3.toPointAndStopWithContinuityCurvature：曲线飞行，飞行器到点停
     * 4.toPointAndPassWithContinuityCurvature：曲线飞行，飞行器过点不停
     * <p>
     * globalUseStraightLine  全局航段轨迹是否尽量贴合直线  0：航段轨迹全程为曲线 / 1：航段轨迹尽量贴合两点连线
     *
     * @param documentElement
     * @param pointSimpleDataList
     */
    private static void addTemplateFolder(Element documentElement, List<TongDaoRecordData> pointSimpleDataList,
                                          boolean heightRelative, double takeoffAlt, double flySpeed) {
        Element folderElement = documentElement.addElement("Folder");
        folderElement.addElement("wpml:templateType").addText("waypoint");
        folderElement.addElement("wpml:templateId").addText("0");

        Element waylineCoordinateSysParamElement = folderElement.addElement("wpml:waylineCoordinateSysParam");
        waylineCoordinateSysParamElement.addElement("wpml:coordinateMode").addText("WGS84");

        waylineCoordinateSysParamElement.addElement("wpml:heightMode")
                .addText("relativeToStartPoint"); // EGM96 海拔高度 / relativeToStartPoint 相对点高度
        waylineCoordinateSysParamElement.addElement("wpml:positioningType").addText("Custom");

        folderElement.addElement("wpml:autoFlightSpeed").addText(String.valueOf(flySpeed));
        folderElement.addElement("wpml:caliFlightEnable").addText("0");
        folderElement.addElement("wpml:gimbalPitchMode").addText("usePointSetting");


        /**
         * globalWaypointHeadingParam 默认都是跟随航线这一种
         */
        Element globalWaypointHeadingParamElement = folderElement.addElement("wpml:globalWaypointHeadingParam");
        globalWaypointHeadingParamElement.addElement("wpml:waypointHeadingMode").addText("followWayline");
        globalWaypointHeadingParamElement.addElement("wpml:waypointHeadingAngle").addText("0");
        globalWaypointHeadingParamElement.addElement("wpml:waypointPoiPoint").addText("0.000000,0.000000,0.000000");
        globalWaypointHeadingParamElement.addElement("wpml:waypointHeadingPoiIndex").addText("0");

        folderElement.addElement("wpml:globalWaypointTurnMode").addText("toPointAndStopWithDiscontinuityCurvature");

        folderElement.addElement("wpml:globalUseStraightLine").addText("1");

        addTemplatePlacemark(folderElement, pointSimpleDataList);

        Element payloadParamElement = folderElement.addElement("wpml:payloadParam");
        payloadParamElement.addElement("wpml:payloadPositionIndex").addText("0");
        payloadParamElement.addElement("wpml:meteringMode").addText("average");
        payloadParamElement.addElement("wpml:dewarpingEnable").addText("0");
        payloadParamElement.addElement("wpml:returnMode").addText("singleReturnStrongest");
        payloadParamElement.addElement("wpml:samplingRate").addText("240000");
        payloadParamElement.addElement("wpml:scanningMode").addText("nonRepetitive");
        payloadParamElement.addElement("wpml:modelColoringEnable").addText("0");
    }

    private static void addWaylinesFolder(Element documentElement, List<TongDaoRecordData> pointSimpleDataList, double flySpeed) {
        Element folderElement = documentElement.addElement("Folder");
        folderElement.addElement("wpml:templateId").addText("0");
        folderElement.addElement("wpml:executeHeightMode").addText("relativeToStartPoint");
        folderElement.addElement("wpml:waylineId").addText("0");
        folderElement.addElement("wpml:autoFlightSpeed").addText(String.valueOf(flySpeed));
        addWaylinesPlacemark(folderElement, pointSimpleDataList, flySpeed);
    }

    /**
     * ellipsoidHeight  全局航线高度（椭球高） 单位m
     * * 注：如果 wpml:height 选用相对起飞点高度，则 wpml:ellipsoidHeight 和 wpml:height 相同；
     * 如果 wpml:height 选用 EGM96 海拔高度或 AGL 相对地面高度，则 wpml:wpml:ellipsoidHeight 由 wpml:height 做相应转换得到。
     * height   全局航线高度（EGM96海拔高/相对起飞点高度/AGL相对地面高度）
     * useGlobalSpeed  是否使用全局飞行速度 * 注：此处的全局飞行速度即“wpml:autoFlightSpeed”  0：不使用 / 1：使用
     * useGlobalTurnParam  是否使用全局航点类型（全局航点转弯模式）  0：不使用 / 1：使用
     * gimbalPitchAngle  航点云台俯仰角
     * useStraightLine 该航段是否贴合直线  0：航段轨迹全程为曲线 / 1：航段轨迹尽量贴合两点连线
     * <p>
     * 注：template文件的actionGroup只包含拍照/悬停动作组，无云台俯仰角；所以actionGroupId在有拍照的航点从0递增
     *
     * @param folderElement
     * @param tongDaoRecordDataList
     */
    private static void addTemplatePlacemark(Element folderElement, List<TongDaoRecordData> tongDaoRecordDataList) {
        int actionGroupId = 0;
        for (int i = 0; i < tongDaoRecordDataList.size(); i++) {
            TongDaoRecordData tongDaoRecordData = tongDaoRecordDataList.get(i);
            Element placeMarkElement = folderElement.addElement("Placemark");
            addPoint(placeMarkElement, tongDaoRecordDataList.get(i).getPointSimpleData());

            placeMarkElement.addElement("wpml:index").addText(Integer.toString(i));
            //由于目前用的是相对起飞点高度，所以椭球高与高度相同，不做转换
            placeMarkElement.addElement("wpml:ellipsoidHeight")
                    .addText(Double.toString(tongDaoRecordData.getPointSimpleData().getRelativeAlt()));
            placeMarkElement.addElement("wpml:height").addText(Double.toString(tongDaoRecordData.getPointSimpleData().getRelativeAlt()));

            if (tongDaoRecordData.isHoverPoint() || tongDaoRecordData.isStartRecord()) {
                placeMarkElement.addElement("wpml:useGlobalTurnParam").addText("1");
            } else {
                Element waypointTurnParamElement = placeMarkElement.addElement("wpml:waypointTurnParam");
                waypointTurnParamElement.addElement("wpml:waypointTurnMode").addText("toPointAndPassWithContinuityCurvature");
                waypointTurnParamElement.addElement("wpml:waypointTurnDampingDist").addText("0");
            }

            /**
             * 航点无速度时用useGlobalSpeed = 1
             */
            if (tongDaoRecordData.getPointSimpleData().getSpeed() == null) {
                placeMarkElement.addElement("wpml:useGlobalSpeed").addText("1");
            } else {
                placeMarkElement.addElement("wpml:waypointSpeed").addText(Float.toString(tongDaoRecordDataList.get(i).getPointSimpleData().getSpeed()));
            }

            placeMarkElement.addElement("wpml:useGlobalHeadingParam").addText("1");
            if (tongDaoRecordData.isHoverPoint()) {
                placeMarkElement.addElement("wpml:gimbalPitchAngle").addText("-90");
            } else {
                placeMarkElement.addElement("wpml:gimbalPitchAngle")
                        .addText(Double.toString(tongDaoRecordData.getPointSimpleData().getGimbalPitch()));
            }

            placeMarkElement.addElement("wpml:useStraightLine").addText("1");
            if (tongDaoRecordData.isHoverPoint() || tongDaoRecordData.isStartRecord() || tongDaoRecordData.isStopRecord()) {
                addTemplateActionGroup(placeMarkElement, tongDaoRecordData, i, actionGroupId);
                actionGroupId++;
            }
        }
    }

    /**
     * executeHeight  航点执行高度  单位 m
     * waypointSpeed  航点飞行速度  单位 m/s
     * waypointTurnDampingDist  航点转弯截距  (0, 航段最大长度]
     * <p>
     * 注：waylines文件的actionGroup
     * 第一个航点的云台俯仰角动作为gimbalRotate，跟随拍照/悬停在一个actionGroup，动作触发类型为reachPoint，如遇到第一个航点无拍照动作则单独为一个actionGroup；
     * 后续航点的云台俯仰角动作添加在上一个航点的动作组中，动作为gimbalEvenlyRotate，动作触发类型为betweenAdjacentPoints；
     * reachPoint类型actionGroupId规则： 从第一个执行动作（拍照/悬停/变焦）的航点从0递增，如果遇到第一个航点无拍照只有云台俯仰角动作，则第一个航点俯仰角actionGroupId=0，第一个拍照的航点actionGroupId也为0
     * betweenAdjacentPoints类型actionGroupId规则：actionGroupId以拍照/悬停/变焦的动作个数+1递增（如三个航点拍照，则从4递增）
     *
     * @param folderElement
     * @param pointSimpleDataList
     * @param flySpeed
     */
    /**
     * 2023-1-12
     * 最新M30T机型的reachPoint类型actionGroupId规则：从第一个执行动作从0递增；而目前我们只有拍照点会加动作（航向角，云台，悬停，拍照等），所以就是拍照点的从0递增。
     * betweenAdjacentPoints类型actionGroupId规则：actionGroupId在reachPoint后继续递增
     * 转云台俯仰角的规则：
     * 第一个航点reachPoint需要在所有动作最后加上该航点的航点间转云台动作，如果跟随航线该角度为0否则为相应的角度；后续的航点云台动作根据相同的规则加上betweenAdjacentPoints
     *
     * @param folderElement
     * @param tongDaoRecordDataList
     * @param flySpeed
     */
    private static void addWaylinesPlacemark(Element folderElement, List<TongDaoRecordData> tongDaoRecordDataList, double flySpeed) {
        int actionGroupId = 0;
        int reachPointSize = 0;
        for (int i = 0; i < tongDaoRecordDataList.size(); i++) {
            if (tongDaoRecordDataList.get(i).isHoverPoint() || tongDaoRecordDataList.get(i).isStartRecord() || tongDaoRecordDataList.get(i).isStopRecord()) {
                reachPointSize++;
            }
        }
        Log.i(TAG, "addWaylinesPlacemark reachPointSize:" + reachPointSize);
        int evenlyRotateGroupId = reachPointSize;
        for (int i = 0; i < tongDaoRecordDataList.size(); i++) {
            TongDaoRecordData tongDaoRecordData = tongDaoRecordDataList.get(i);
            Element placeMarkElement = folderElement.addElement("Placemark");
            addPoint(placeMarkElement, tongDaoRecordData.getPointSimpleData());

            placeMarkElement.addElement("wpml:index").addText(Integer.toString(i));
            placeMarkElement.addElement("wpml:executeHeight")
                    .addText(Double.toString(tongDaoRecordData.getPointSimpleData().getRelativeAlt()));
            placeMarkElement.addElement("wpml:waypointSpeed")
                    .addText(tongDaoRecordData.getPointSimpleData().getSpeed() == null ? String.valueOf(flySpeed) : Float
                            .toString(tongDaoRecordData.getPointSimpleData().getSpeed()));

            addFollowWaypointHeadingParam(placeMarkElement);
            Element waypointTurnParamElement = placeMarkElement.addElement("wpml:waypointTurnParam");
            if (tongDaoRecordData.isHoverPoint() || tongDaoRecordData.isStartRecord() || tongDaoRecordData.isStopRecord() || i == tongDaoRecordDataList.size() - 1) {
                waypointTurnParamElement.addElement("wpml:waypointTurnMode")
                        .addText("toPointAndStopWithDiscontinuityCurvature");
            } else {
                waypointTurnParamElement.addElement("wpml:waypointTurnMode")
                        .addText("toPointAndPassWithContinuityCurvature");
            }
            placeMarkElement.addElement("wpml:useStraightLine").addText("1");
            if (i == 0) {
                if (tongDaoRecordData.isHoverPoint() || tongDaoRecordData.isStartRecord() || tongDaoRecordData.isStopRecord()) {
                    addWaylinesReachPointActionGroup(placeMarkElement, tongDaoRecordDataList.get(i), i, actionGroupId++);
                } else {
                    addWaylinesFirstReachPointNoActionGroup(placeMarkElement, tongDaoRecordData.getPointSimpleData(), i, evenlyRotateGroupId++);
                }
            } else {
                if (tongDaoRecordData.isHoverPoint() || tongDaoRecordData.isStartRecord() || tongDaoRecordData.isStopRecord()) {
                    addWaylinesReachPointActionGroup(placeMarkElement, tongDaoRecordData, i, actionGroupId++);
                }
            }
            if (i < tongDaoRecordDataList.size() - 1) {
                if (tongDaoRecordDataList.get(i + 1).isHoverPoint()) {
                    addWaylinesGimbalEvenlyRotateActionGroup(placeMarkElement, i, evenlyRotateGroupId++, -90);
                } else {
                    addWaylinesGimbalEvenlyRotateActionGroup(placeMarkElement, i, evenlyRotateGroupId++,
                            tongDaoRecordDataList.get(i + 1).getPointSimpleData().getGimbalPitch());
                }

            }
            addWaypointGimbalHeadingParam(placeMarkElement);
        }

    }

    /**
     * coordinates  航点经纬度<经度,纬度>
     *
     * @param placeMarkElement
     * @param pointSimpleData
     */
    private static void addPoint(Element placeMarkElement, PointSimpleData pointSimpleData) {
        Element pointElement = placeMarkElement.addElement("Point");
        pointElement.addElement("coordinates").addText(pointSimpleData.getLon() + "," + pointSimpleData.getLat());
    }

    /**
     * 航向角跟随航线参数设置
     *
     * @param placeMarkElement
     */
    private static void addFollowWaypointHeadingParam(Element placeMarkElement) {
        Element waypointHeadingParamElement = placeMarkElement.addElement("wpml:waypointHeadingParam");
        waypointHeadingParamElement.addElement("wpml:waypointHeadingMode").addText("followWayline");
        waypointHeadingParamElement.addElement("wpml:waypointHeadingAngle").addText("0");
        waypointHeadingParamElement.addElement("wpml:waypointPoiPoint").addText("0.000000,0.000000,0.000000");
        waypointHeadingParamElement.addElement("wpml:waypointHeadingAngleEnable").addText("0");
        waypointHeadingParamElement.addElement("wpml:waypointHeadingPoiIndex").addText("0");
    }

    /**
     * 航向角跟随航线参数设置
     *
     * @param placeMarkElement
     */
    private static void addWaypointGimbalHeadingParam(Element placeMarkElement) {
        Element waypointGimbalHeadingParamElement = placeMarkElement.addElement("wpml:waypointGimbalHeadingParam");
        waypointGimbalHeadingParamElement.addElement("wpml:waypointGimbalPitchAngle").addText("0");
        waypointGimbalHeadingParamElement.addElement("wpml:waypointGimbalYawAngle").addText("0");
    }

    /**
     * actionGroupId  动作组id 从0递增
     * actionGroupStartIndex  动作组开始生效的航点
     * actionGroupEndIndex    动作组结束生效的航点
     * actionGroupMode    动作执行模式   sequence：串行执行。即动作组内的动作依次按顺序执行。
     * <p>
     * actionTriggerType   动作触发器类型    reachPoint：到达航点时执行 / multipleTiming：等时触发 / multipleDistance：等距触发 / betweenAdjacentPoints 航点间执行
     * <p>
     * template的actionId皆为0
     *
     * @param placeMarkElement
     * @param tongDaoRecordData
     * @param i
     * @param actionGroupId
     */
    private static void addTemplateActionGroup(Element placeMarkElement, TongDaoRecordData tongDaoRecordData, int i, int actionGroupId) {
        Element actionGroupElement = placeMarkElement.addElement("wpml:actionGroup");
        actionGroupElement.addElement("wpml:actionGroupId").addText(Integer.toString(actionGroupId));
        actionGroupElement.addElement("wpml:actionGroupStartIndex").addText(Integer.toString(i));
        actionGroupElement.addElement("wpml:actionGroupEndIndex").addText(Integer.toString(i));
        actionGroupElement.addElement("wpml:actionGroupMode").addText("sequence");

        Element actionTriggerElement = actionGroupElement.addElement("wpml:actionTrigger");
        actionTriggerElement.addElement("wpml:actionTriggerType").addText("reachPoint");
        if (tongDaoRecordData.isStartRecord()) {
            addHoverAction(actionGroupElement, 0, 5);
            addStartRecordAction(actionGroupElement, 0, tongDaoRecordData.getPointSimpleData());
        }
        if (tongDaoRecordData.isHoverPoint()) {
            addHoverAction(actionGroupElement, 0, tongDaoRecordData.getHoverTime());
            addRotateYawAction(actionGroupElement, 0, tongDaoRecordData.getPointSimpleData());
            if (!tongDaoRecordData.isEndHoverPoint()) {
                addGimbalRotateAction(actionGroupElement, 0, -10);
                addHoverAction(actionGroupElement, 0, 3);
                addGimbalRotateAction(actionGroupElement, 0, tongDaoRecordData.getPointSimpleData().getGimbalPitch());
                addRotateYawAction(actionGroupElement, 0, tongDaoRecordData.getPointSimpleData());
            }
            addHoverAction(actionGroupElement, 0, 2);
        }
        if (tongDaoRecordData.isStopRecord()) {
            addStopRecordAction(actionGroupElement, 0, tongDaoRecordData.getPointSimpleData());
        }

    }

    /**
     * waylines的 actionId从0递增
     *
     * @param placeMarkElement
     * @param tongDaoRecordData
     * @param i
     * @param actionGroupId
     */
    private static void addWaylinesReachPointActionGroup(Element placeMarkElement, TongDaoRecordData tongDaoRecordData, int i, int actionGroupId) {
        Log.i(TAG, "addWaylinesReachPointActionGroup actionGroupId:" + actionGroupId);
        Element actionGroupElement = placeMarkElement.addElement("wpml:actionGroup");
        actionGroupElement.addElement("wpml:actionGroupId").addText(Integer.toString(actionGroupId));
        actionGroupElement.addElement("wpml:actionGroupStartIndex").addText(Integer.toString(i));
        actionGroupElement.addElement("wpml:actionGroupEndIndex").addText(Integer.toString(i));
        actionGroupElement.addElement("wpml:actionGroupMode").addText("sequence");

        Element actionTriggerElement = actionGroupElement.addElement("wpml:actionTrigger");
        actionTriggerElement.addElement("wpml:actionTriggerType").addText("reachPoint");
        int actionId = 0;
        if (tongDaoRecordData.isStartRecord()) {
            addHoverAction(actionGroupElement, actionId++, 5);
            addStartRecordAction(actionGroupElement, actionId++, tongDaoRecordData.getPointSimpleData());
        }

        if (tongDaoRecordData.isHoverPoint()) {
            addHoverAction(actionGroupElement, actionId++, tongDaoRecordData.getHoverTime());
            addRotateYawAction(actionGroupElement, actionId++, tongDaoRecordData.getPointSimpleData());
            if (!tongDaoRecordData.isEndHoverPoint()) {
                addGimbalRotateAction(actionGroupElement, actionId++, -10);
                addHoverAction(actionGroupElement, actionId++, 3);
                addGimbalRotateAction(actionGroupElement, actionId++, tongDaoRecordData.getPointSimpleData().getGimbalPitch());
                addRotateYawAction(actionGroupElement, actionId++, tongDaoRecordData.getPointSimpleData());
            }
            addHoverAction(actionGroupElement, actionId++, 2);
        }
        if (tongDaoRecordData.isStopRecord()) {
            addStopRecordAction(actionGroupElement, actionId++, tongDaoRecordData.getPointSimpleData());
        }
        if (i == 0) {
            addGimbalRotateAction(actionGroupElement, actionId, tongDaoRecordData.getPointSimpleData().getGimbalPitch());
        }

    }

    /**
     * 航点转航向角动作
     * wpml:aircraftHeading   飞行器目标偏航角（相对于地理北） [-180, 180]
     * wpml:aircraftPathMode   飞行器偏航角转动模式   clockwise：顺时针旋转 / counterClockwise：逆时针旋转
     *
     * @param actionGroupElement
     * @param actionId
     * @param pointSimpleData
     */
    private static void addRotateYawAction(Element actionGroupElement, int actionId, PointSimpleData pointSimpleData) {
        Element actionElement = actionGroupElement.addElement("wpml:action");
        actionElement.addElement("wpml:actionId").addText(Integer.toString(actionId));
        actionElement.addElement("wpml:actionActuatorFunc").addText("rotateYaw");
        Element actionActuatorFuncParamElement = actionElement.addElement("wpml:actionActuatorFuncParam");
        actionActuatorFuncParamElement.addElement("wpml:aircraftHeading").addText(pointSimpleData.getHead().toString());
        actionActuatorFuncParamElement.addElement("wpml:aircraftPathMode").addText(pointSimpleData.isClockWise() ? "clockwise" : "counterClockwise");
    }

    private static void addStartRecordAction(Element actionGroupElement, int actionId, PointSimpleData pointSimpleData) {
        Element actionElement = actionGroupElement.addElement("wpml:action");
        actionElement.addElement("wpml:actionId").addText(Integer.toString(actionId));
        actionElement.addElement("wpml:actionActuatorFunc").addText("startRecord");
        Element actionActuatorFuncParamElement = actionElement.addElement("wpml:actionActuatorFuncParam");
        actionActuatorFuncParamElement.addElement("wpml:fileSuffix").addText(pointSimpleData.getDevicePartName());
        actionActuatorFuncParamElement.addElement("wpml:payloadPositionIndex").addText("0");
        actionActuatorFuncParamElement.addElement("wpml:payloadLensIndex").addText("wide");
        actionActuatorFuncParamElement.addElement("wpml:useGlobalPayloadLensIndex").addText("0");
    }

    private static void addStopRecordAction(Element actionGroupElement, int actionId, PointSimpleData pointSimpleData) {
        Element actionElement = actionGroupElement.addElement("wpml:action");
        actionElement.addElement("wpml:actionId").addText(Integer.toString(actionId));
        actionElement.addElement("wpml:actionActuatorFunc").addText("stopRecord");
        Element actionActuatorFuncParamElement = actionElement.addElement("wpml:actionActuatorFuncParam");
        actionActuatorFuncParamElement.addElement("wpml:fileSuffix").addText(pointSimpleData.getDevicePartName());
        actionActuatorFuncParamElement.addElement("wpml:payloadPositionIndex").addText("0");
        actionActuatorFuncParamElement.addElement("wpml:useGlobalPayloadLensIndex").addText("0");
    }

    /**
     * hoverTime   飞行器悬停等待时间 单位s
     *
     * @param actionGroupElement
     * @param actionId
     */
    private static void addHoverAction(Element actionGroupElement, int actionId, float hoverTimeInS) {
        Element actionElement = actionGroupElement.addElement("wpml:action");
        actionElement.addElement("wpml:actionId").addText(Integer.toString(actionId));
        actionElement.addElement("wpml:actionActuatorFunc").addText("hover");
        Element actionActuatorFuncParamElement = actionElement.addElement("wpml:actionActuatorFuncParam");
        actionActuatorFuncParamElement.addElement("wpml:hoverTime").addText(String.valueOf(hoverTimeInS));
    }

    /**
     * waylines的如果没有拍照点，则需要将第一个点加上云台转动0度的动作
     *
     * @param placeMarkElement
     * @param pointSimpleData
     */
    private static void addWaylinesFirstReachPointNoActionGroup(Element placeMarkElement, PointSimpleData pointSimpleData, int i, int actionGroupId) {
        Log.i(TAG, "addWaylinesFirstReachPointNoActionGroup");
        Element actionGroupElement = placeMarkElement.addElement("wpml:actionGroup");
        actionGroupElement.addElement("wpml:actionGroupId").addText(Integer.toString(actionGroupId));
        actionGroupElement.addElement("wpml:actionGroupStartIndex").addText(Integer.toString(i));
        actionGroupElement.addElement("wpml:actionGroupEndIndex").addText(Integer.toString(i));
        actionGroupElement.addElement("wpml:actionGroupMode").addText("sequence");

        Element actionTriggerElement = actionGroupElement.addElement("wpml:actionTrigger");
        actionTriggerElement.addElement("wpml:actionTriggerType").addText("reachPoint");
        addGimbalRotateAction(actionGroupElement, 0, pointSimpleData.getGimbalPitch());
    }

    /**
     * 航点转云台俯仰角动作
     * gimbalHeadingYawBase  云台偏航角转动坐标系   north：相对地理北 / aircraft：相对飞行器机头
     * gimbalRotateMode      云台转动模式     relativeAngle：相对角度 / absoluteAngle：绝对角度
     * gimbalPitchRotateEnable  是否使能云台Pitch转动  0：不使能 / 1：使能
     * gimbalPitchRotateAngle 云台Pitch转动角度
     * gimbalRollRotateEnable  是否使能云台Roll转动   0：不使能 / 1：使能
     * gimbalRollRotateAngle   云台Roll转动角度
     * gimbalYawRotateEnable   是否使能云台Yaw转动  0：不使能 / 1：使能
     * gimbalYawRotateAngle    云台Yaw转动角度
     * gimbalRotateTimeEnable  是否使能云台转动时间  0：不使能 / 1：使能
     * gimbalRotateTime        云台完成转动用时  单位s
     *
     * @param actionGroupElement
     * @param actionId
     * @param gimbalPitch
     */
    private static void addGimbalRotateAction(Element actionGroupElement, int actionId,
                                              double gimbalPitch) {
        Element actionElement = actionGroupElement.addElement("wpml:action");
        actionElement.addElement("wpml:actionId").addText(Integer.toString(actionId));
        actionElement.addElement("wpml:actionActuatorFunc").addText("gimbalRotate");
        Element actionActuatorFuncParamElement = actionElement.addElement("wpml:actionActuatorFuncParam");
        actionActuatorFuncParamElement.addElement("wpml:gimbalRotateMode").addText("absoluteAngle");
        actionActuatorFuncParamElement.addElement("wpml:gimbalPitchRotateEnable").addText("1");
        actionActuatorFuncParamElement.addElement("wpml:gimbalPitchRotateAngle")
                .addText(Double.toString(gimbalPitch));
        actionActuatorFuncParamElement.addElement("wpml:gimbalRollRotateEnable").addText("0");
        actionActuatorFuncParamElement.addElement("wpml:gimbalRollRotateAngle").addText("0");
        actionActuatorFuncParamElement.addElement("wpml:gimbalYawRotateEnable").addText("0");
        actionActuatorFuncParamElement.addElement("wpml:gimbalYawRotateAngle").addText("0");
        actionActuatorFuncParamElement.addElement("wpml:gimbalRotateTimeEnable").addText("0");
        actionActuatorFuncParamElement.addElement("wpml:gimbalRotateTime").addText("10");
        actionActuatorFuncParamElement.addElement("wpml:payloadPositionIndex").addText("0");
    }


    /**
     * Wayline第二个航点及以后的航点间转云台方法，actionType为betweenAdjacentPoints。
     * 如果为跟随航点模式则角度为0否则为航点角度
     *
     * @param placeMarkElement
     * @param i
     * @param evenlyRotateGroupId
     * @param gimbalPitch
     */
    private static void addWaylinesGimbalEvenlyRotateActionGroup(Element placeMarkElement, int i, int evenlyRotateGroupId, double gimbalPitch) {
        Element actionGroupElement = placeMarkElement.addElement("wpml:actionGroup");
        actionGroupElement.addElement("wpml:actionGroupId").addText(Integer.toString(evenlyRotateGroupId));
        actionGroupElement.addElement("wpml:actionGroupStartIndex").addText(Integer.toString(i));
        actionGroupElement.addElement("wpml:actionGroupEndIndex").addText(Integer.toString(i + 1));
        actionGroupElement.addElement("wpml:actionGroupMode").addText("sequence");

        Element actionTriggerElement = actionGroupElement.addElement("wpml:actionTrigger");
        actionTriggerElement.addElement("wpml:actionTriggerType").addText("betweenAdjacentPoints");
        Element actionElement = actionGroupElement.addElement("wpml:action");
        actionElement.addElement("wpml:actionId").addText("0");
        actionElement.addElement("wpml:actionActuatorFunc").addText("gimbalEvenlyRotate");
        Element actionActuatorFuncParamElement = actionElement.addElement("wpml:actionActuatorFuncParam");
        actionActuatorFuncParamElement.addElement("wpml:gimbalPitchRotateAngle").addText(Double.toString(gimbalPitch));
        actionActuatorFuncParamElement.addElement("wpml:payloadPositionIndex").addText("0");
    }

    /**
     * Zips a file at a location and places the resulting zip file at the toLocation
     * Example: zipFileAtPath("downloads/myfolder", "downloads/myFolder.zip");
     *
     * @param sourcePath 要压缩的文件或文件夹
     * @param zipPath    压缩完成的Zip路径
     * @return
     */
    public static boolean zipFolder(String sourcePath, String zipPath) {
        Log.i(TAG, "zipFolder sourcePath :" + sourcePath + ";zipPath:" + zipPath);
        File sourceFile = new File(sourcePath);
        try {
            ZipOutputStream out = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(zipPath)));
            zipSubFolder(out, sourceFile, sourceFile.getParent().length());
            out.close();
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
        return true;
    }

    /**
     * zip subfolder
     *
     * @param out
     * @param folder
     * @param basePathLength
     */
    private static void zipSubFolder(ZipOutputStream out, File folder,
                                     int basePathLength) {
        Log.i(TAG, "zipSubFolder folder :" + folder.getAbsolutePath());
        final int BUFFER = 4096;
        try {
            File[] fileList = folder.listFiles();
            for (File file : fileList) {
                Log.i(TAG, "zipSubFolder file :" + file.getAbsolutePath());
                if (file.isDirectory()) {
                    zipSubFolder(out, file, basePathLength);
                } else {
                    byte[] data = new byte[BUFFER];
                    String relativePath = file.getPath().substring(basePathLength);
                    BufferedInputStream origin = new BufferedInputStream(new FileInputStream(file.getPath()), BUFFER);
                    ZipEntry entry = new ZipEntry(relativePath);
                    entry.setTime(file.lastModified()); // to keep modification time after unzipping
                    out.putNextEntry(entry);
                    int count;
                    while ((count = origin.read(data, 0, BUFFER)) != -1) {
                        out.write(data, 0, count);
                    }
                    origin.close();
                }
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    /*
     * 将时间转换为时间戳
     */
    public static String dateToStamp(String dateString) {
        String res;
        SimpleDateFormat simpleDateFormat = new SimpleDateFormat("yyyy-MM-dd-HH-mm-ss", Locale.CHINA);
        Date date = null;
        try {
            date = simpleDateFormat.parse(dateString);
        } catch (ParseException e) {
            e.printStackTrace();
        }
        long ts = 0;
        if (date != null) {
            ts = date.getTime();
        }
        res = String.valueOf(ts);
        return res;
    }


}
