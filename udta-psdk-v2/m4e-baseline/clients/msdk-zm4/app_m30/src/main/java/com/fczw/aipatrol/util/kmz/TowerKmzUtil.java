package com.fczw.aipatrol.util.kmz;

import android.text.TextUtils;

import com.airia.drone.application.App;
import com.airia.drone.core.AiriaAircraft;
import com.airia.drone.core.AiriaCamera;
import com.airia.drone.core.AiriaDroneController;
import com.fczw.aipatrol.data.PointSimpleData;
import com.fczw.aipatrol.util.DateOrTimeFormatUtil;
import com.fczw.aipatrol.util.FileUtil;
import com.fczw.aipatrol.util.GsonUtil;
import com.fczw.aipatrol.util.PointDistanceUtil;
import com.tencent.mars.xlog.Log;

import org.dom4j.Document;
import org.dom4j.DocumentHelper;
import org.dom4j.Element;
import org.dom4j.io.OutputFormat;
import org.dom4j.io.XMLWriter;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FileWriter;
import java.io.IOException;
import java.io.Writer;
import java.text.DecimalFormat;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import dji.sdk.keyvalue.value.camera.CameraType;
import dji.sdk.keyvalue.value.camera.CameraVideoStreamSourceType;
import dji.sdk.keyvalue.value.product.ProductType;
import dji.v5.common.utils.GpsUtils;


public class TowerKmzUtil {
    private static final String TAG = "Patrol@TowerKmzUtil";

    public static String createKmzNoMissionId(String filePath, String lineName, List<PointSimpleData> pointSimpleDataList,
                                              boolean heightRelative,
                                              double takeoffAlt, double flySpeed,
                                              boolean isHeadAlongWayLine, boolean isGimbalAlongWayLine,
                                              boolean needAIContrast, boolean needThermal, String finishAction, boolean isGimbalManual) {
        FileUtil.printLongText(TAG, "createKmz pointSimpleDataList :" + GsonUtil.getJsonString(pointSimpleDataList));
        if (pointSimpleDataList == null || pointSimpleDataList.isEmpty()) {
            Log.d(TAG, "createKmz pointSimpleDataList isEmpty");
            return null;
        }
        String firstMediaName = "";
        for (int i = 0; i < pointSimpleDataList.size(); i++) {
            if (pointSimpleDataList.get(i).getShoot() &&
                    !TextUtils.isEmpty(pointSimpleDataList.get(i).getMediaName())) {
                firstMediaName = pointSimpleDataList.get(i).getMediaName();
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
            createTemplate(templateFileName, pointSimpleDataList, heightRelative, takeoffAlt, flySpeed,
                    isHeadAlongWayLine, isGimbalAlongWayLine, needAIContrast, needThermal, finishAction, isGimbalManual);
        } catch (Exception e) {
            Log.printErrStackTrace(TAG, e, "createTemplate fail ");
            return null;
        }
        String waylinesFileName = wpmz_path + "/" + "waylines.wpml";
        try {
            createWaylines(waylinesFileName, pointSimpleDataList, heightRelative, takeoffAlt, flySpeed,
                    isHeadAlongWayLine, isGimbalAlongWayLine, needAIContrast, needThermal, finishAction, isGimbalManual);
        } catch (Exception e) {
            Log.printErrStackTrace(TAG, e, "create waylines fail ");
            return null;
        }
        String line_folder = lineName == null ? firstMediaName.split(App.APPEND_STR)[0] : lineName;

//        File kmz_line_file = new File(filePath + line_folder);
//        if (!kmz_line_file.exists()) {
//            kmz_line_file.mkdirs();
//        }
        String kmz_path = filePath + line_folder + ".kmz";
        Log.d(TAG, "createKmz kmz_path :" + kmz_path);
        if (zipDirectory(wpmz_path, kmz_path)) {
            FileUtil.deleteDirWithFile(new File(tower_path));
            return kmz_path;
        } else {
            return null;
        }
    }

    /**
     * @param filePath
     * @param pointSimpleDataList
     * @param heightRelative
     * @param missionId
     * @param takeoffAlt
     * @param flySpeed
     * @param isHeadAlongWayLine   飞机沿航线前进过程中，机头是否沿着飞机前进方向
     * @param isGimbalAlongWayLine 飞机沿航线前进过程中，云台是否沿着飞机前进方向朝向正前方
     * @param needAIContrast
     * @param needThermal
     * @return
     */
    public static String createKmz(String filePath, String lineName, List<PointSimpleData> pointSimpleDataList, boolean heightRelative,
                                   @NotNull String missionId, double takeoffAlt, double flySpeed,
                                   boolean isHeadAlongWayLine, boolean isGimbalAlongWayLine,
                                   boolean needAIContrast, boolean needThermal, String finishAction, boolean isGimbalManual) {
        FileUtil.printLongText(TAG, "createKmz pointSimpleDataList :" + GsonUtil.getJsonString(pointSimpleDataList));
        if (pointSimpleDataList == null || pointSimpleDataList.isEmpty()) {
            Log.d(TAG, "createKmz pointSimpleDataList isEmpty");
            return null;
        }
        String firstMediaName = "";
        for (int i = 0; i < pointSimpleDataList.size(); i++) {
            if (pointSimpleDataList.get(i).getShoot() &&
                    !TextUtils.isEmpty(pointSimpleDataList.get(i).getMediaName())) {
                firstMediaName = pointSimpleDataList.get(i).getMediaName();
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
            createTemplate(templateFileName, pointSimpleDataList, heightRelative, takeoffAlt, flySpeed,
                    isHeadAlongWayLine, isGimbalAlongWayLine, needAIContrast, needThermal, finishAction, isGimbalManual);
        } catch (Exception e) {
            Log.printErrStackTrace(TAG, e, "createTemplate fail ");
            return null;
        }
        String waylinesFileName = wpmz_path + "/" + "waylines.wpml";
        try {
            createWaylines(waylinesFileName, pointSimpleDataList, heightRelative, takeoffAlt, flySpeed,
                    isHeadAlongWayLine, isGimbalAlongWayLine, needAIContrast, needThermal, finishAction, isGimbalManual);
        } catch (Exception e) {
            Log.printErrStackTrace(TAG, e, "create waylines fail ");
            return null;
        }
        String line_folder = lineName == null ? firstMediaName.split(App.APPEND_STR)[0] : lineName;
        String kmz_line_folder = "/" + line_folder + "/" + DateOrTimeFormatUtil.getTimeNameTmp(System.currentTimeMillis());
        File kmz_line_file = new File(filePath + kmz_line_folder);
        if (!kmz_line_file.exists()) {
            kmz_line_file.mkdirs();
        }
        String kmz_path = filePath + kmz_line_folder + "/" + line_folder + App.APPEND_STR + DateOrTimeFormatUtil.getTimeNameTmp(System.currentTimeMillis()) + App.APPEND_STR + missionId + ".kmz";
        Log.d(TAG, "createKmz kmz_path :" + kmz_path);
        if (zipDirectory(wpmz_path, kmz_path)) {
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
     * @param isHeadAlongWayLine   机头航向角是否跟随航线，跟随航线即增加动作转动，自定义则在两点飞行之中执行。
     * @param isGimbalAlongWayLine 转动云台角度是否在飞行过程中实现
     * @throws Exception
     */
    public static void createTemplate(String filename, List<PointSimpleData> pointSimpleDataList,
                                      boolean heightRelative, double takeoffAlt, double flySpeed,
                                      boolean isHeadAlongWayLine, boolean isGimbalAlongWayLine, boolean needAIContrast, boolean needThermal, String finishAction, boolean isGimbalManual) throws Exception {
        Element root = DocumentHelper.createElement("kml");
        Document document = DocumentHelper.createDocument(root);
        document.setXMLEncoding("UTF-8");
        root.addNamespace("xmlns", "http://www.opengis.net/kml/2.2");
        root.addNamespace("wpml", "http://www.dji.com/wpmz/1.0.4");
        Element documentElement = root.addElement("Document");
        documentElement.addElement("wpml:createTime").addText(Long.toString(System.currentTimeMillis()));
        documentElement.addElement("wpml:updateTime").addText(Long.toString(System.currentTimeMillis()));
        addMissionConfig(documentElement, takeoffAlt, flySpeed, finishAction);
        addTemplateFolder(documentElement, pointSimpleDataList, heightRelative, takeoffAlt, flySpeed, isHeadAlongWayLine, isGimbalAlongWayLine, needAIContrast, needThermal, isGimbalManual);
        try {
            Writer fileWriter = new FileWriter(filename);
            //换行
            OutputFormat format = new OutputFormat();
            format.setEncoding("UTF-8");
            format.setNewlines(true);
            format.setNewLineAfterDeclaration(false);//声明之后加不加多余换行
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


    public static void createWaylines(String filename, List<PointSimpleData> pointSimpleDataList,
                                      boolean heightRelative, double takeoffAlt, double flySpeed,
                                      boolean isHeadAlongWayLine, boolean isGimbalAlongWayLine,
                                      boolean needAIContrast, boolean needThermal, String finishAction, boolean isGimbalManual) throws Exception {
        Element root = DocumentHelper.createElement("kml");
        Document document = DocumentHelper.createDocument(root);
        document.setXMLEncoding("UTF-8");
        root.addNamespace("xmlns", "http://www.opengis.net/kml/2.2");
        root.addNamespace("wpml", "http://www.dji.com/wpmz/1.0.4");
        Element documentElement = root.addElement("Document");
        addMissionConfig(documentElement, takeoffAlt, flySpeed, finishAction);
        addWaylinesFolder(documentElement, pointSimpleDataList, heightRelative, flySpeed, isHeadAlongWayLine,
                isGimbalAlongWayLine, needAIContrast, needThermal, isGimbalManual);
        try {
            Writer fileWriter = new FileWriter(filename);
            //换行
            OutputFormat format = new OutputFormat();
            format.setEncoding("UTF-8");
            format.setNewlines(true);
            format.setNewLineAfterDeclaration(false);//声明之后加不加多余换行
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
        missionConfigElement.addElement("wpml:exitOnRCLost").addText("executeLostAction");//失控是否继续执行航线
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
                payloadValue = "66";
                break;
            case M3T:
                payloadValue = "67";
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
    private static void addTemplateFolder(Element documentElement, List<PointSimpleData> pointSimpleDataList,
                                          boolean heightRelative, double takeoffAlt, double flySpeed,
                                          boolean isHeadAlongWayLine, boolean isGimbalAlongWayLine, boolean needAIContrast,
                                          boolean needThermal, boolean isGimbalManual) {
        Element folderElement = documentElement.addElement("Folder");
        folderElement.addElement("wpml:templateType").addText("waypoint");
        folderElement.addElement("wpml:templateId").addText("0");

        Element waylineCoordinateSysParamElement = folderElement.addElement("wpml:waylineCoordinateSysParam");
        waylineCoordinateSysParamElement.addElement("wpml:coordinateMode").addText("WGS84");
        if (heightRelative) {
            waylineCoordinateSysParamElement.addElement("wpml:heightMode")
                    .addText("relativeToStartPoint"); // EGM96 海拔高度 / relativeToStartPoint 相对点高度
        } else {
            waylineCoordinateSysParamElement.addElement("wpml:heightMode")
                    .addText("EGM96"); // EGM96 海拔高度 / relativeToStartPoint 相对点高度
        }

        folderElement.addElement("wpml:autoFlightSpeed").addText(String.valueOf(flySpeed));
        folderElement.addElement("wpml:caliFlightEnable").addText("0");
        if (isGimbalManual) {
            folderElement.addElement("wpml:gimbalPitchMode").addText("manual");
        } else {
            folderElement.addElement("wpml:gimbalPitchMode").addText("usePointSetting");
        }

        /**
         * globalWaypointHeadingParam 默认都是跟随航线这一种
         */
        Element globalWaypointHeadingParamElement = folderElement.addElement("wpml:globalWaypointHeadingParam");
        globalWaypointHeadingParamElement.addElement("wpml:waypointHeadingMode").addText("followWayline");
        globalWaypointHeadingParamElement.addElement("wpml:waypointHeadingAngle").addText("0");
        globalWaypointHeadingParamElement.addElement("wpml:waypointPoiPoint").addText("0.000000,0.000000,0.000000");


        if (isGimbalManual) {
            folderElement.addElement("wpml:globalWaypointTurnMode").addText("toPointAndPassWithContinuityCurvature");
        } else {
            folderElement.addElement("wpml:globalWaypointTurnMode").addText("toPointAndStopWithDiscontinuityCurvature");
        }
        folderElement.addElement("wpml:globalUseStraightLine").addText("1");

        addTemplatePlacemark(folderElement, pointSimpleDataList, heightRelative, isHeadAlongWayLine, isGimbalAlongWayLine, needAIContrast, needThermal, isGimbalManual);

        Element payloadParamElement = folderElement.addElement("wpml:payloadParam");
        payloadParamElement.addElement("wpml:payloadPositionIndex").addText(isGimbalManual ? "0" : (needThermal ? "1" : "0"));
        if (AiriaAircraft.isM30Series()) {
            payloadParamElement.addElement("wpml:imageFormat").addText("wide,ir,zoom");
        }
    }

    private static void addWaylinesFolder(Element documentElement,
                                          List<PointSimpleData> pointSimpleDataList, boolean heightRelative, double flySpeed,
                                          boolean isHeadAlongWayLine, boolean isGimbalAlongWayLine,
                                          boolean needAIContrast, boolean needThermal, boolean isGimbalManual) {
        Element folderElement = documentElement.addElement("Folder");
        folderElement.addElement("wpml:templateId").addText("0");
        if (heightRelative) {
            folderElement.addElement("wpml:executeHeightMode").addText("relativeToStartPoint");
        } else {
            folderElement.addElement("wpml:executeHeightMode").addText("WGS84");
        }
        folderElement.addElement("wpml:waylineId").addText("0");
        double totalDistance = PointDistanceUtil.getTotalDistance(pointSimpleDataList);
        DecimalFormat df = new DecimalFormat("#.##########"); // 保留10位小数
        String formattedValue = df.format(totalDistance);
        folderElement.addElement("wpml:distance").addText(String.valueOf(formattedValue));//航线长度
        folderElement.addElement("wpml:duration").addText(String.valueOf(60.0));//预计时间
        folderElement.addElement("wpml:autoFlightSpeed").addText(String.valueOf(flySpeed));
        addWaylinesPlacemark(folderElement, pointSimpleDataList, heightRelative, flySpeed, isHeadAlongWayLine, isGimbalAlongWayLine, needAIContrast, needThermal, isGimbalManual);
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
     * @param pointSimpleDataList
     */
    private static void addTemplatePlacemark(Element folderElement, List<PointSimpleData> pointSimpleDataList,
                                             boolean heightRelative, boolean isHeadAlongWayLine, boolean isGimbalAlongWayLine, boolean needAIContrast, boolean needThermal, boolean isGimbalManual) {
        int actionGroupId = 0;
        for (int i = 0; i < pointSimpleDataList.size(); i++) {
            Element placeMarkElement = folderElement.addElement("Placemark");
            addPoint(placeMarkElement, pointSimpleDataList.get(i));

            placeMarkElement.addElement("wpml:index").addText(Integer.toString(i));
            placeMarkElement.addElement("wpml:useGlobalHeight").addText("0");

            if (heightRelative) {
                placeMarkElement.addElement("wpml:ellipsoidHeight")
                        .addText(Double.toString(pointSimpleDataList.get(i).getRelativeAlt()));
                placeMarkElement.addElement("wpml:height").addText(Double.toString(pointSimpleDataList.get(i).getRelativeAlt()));
            } else {
                placeMarkElement.addElement("wpml:ellipsoidHeight")
                        .addText(Double.toString(pointSimpleDataList.get(i).getAlt()));  ////椭球高
                placeMarkElement.addElement("wpml:height").addText(Double.toString(GpsUtils.egm96Altitude(pointSimpleDataList.get(i).getAlt(), pointSimpleDataList.get(i).getLat(), pointSimpleDataList.get(i).getLon()))); //海拔高
            }

            /**
             * 航向角跟随航线时用useGlobalHeadingParam = 1，否则增加smooth参数
             */
            if (isHeadAlongWayLine) {
                placeMarkElement.addElement("wpml:useGlobalHeadingParam").addText("1");
            } else {
                addSmoothWaypointHeadingParam(placeMarkElement, pointSimpleDataList.get(i));
            }
            /**
             * 航点无速度时用useGlobalSpeed = 1
             */
            if (pointSimpleDataList.get(i).getSpeed() == null) {
                placeMarkElement.addElement("wpml:useGlobalSpeed").addText("1");
            } else {
                placeMarkElement.addElement("wpml:waypointSpeed").addText(Float.toString(pointSimpleDataList.get(i).getSpeed()));
            }
            placeMarkElement.addElement("wpml:useGlobalTurnParam").addText("1");
            if (!isGimbalManual) {
                /**
                 * 云台角度跟随航线时角度为0否则用航点云台角度
                 */
                if (isGimbalAlongWayLine) {
                    placeMarkElement.addElement("wpml:gimbalPitchAngle").addText("0");
                } else {
                    placeMarkElement.addElement("wpml:gimbalPitchAngle")
                            .addText(Double.toString(pointSimpleDataList.get(i).getGimbalPitch()));
                }
                if (pointSimpleDataList.get(i).getShoot()) {
                    addTemplateActionGroup(placeMarkElement, pointSimpleDataList.get(i), i, actionGroupId,
                            isHeadAlongWayLine, isGimbalAlongWayLine, needAIContrast, needThermal);
                    actionGroupId++;
                }
            } else {
                placeMarkElement.addElement("wpml:useStraightLine").addText("0");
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
     * @param pointSimpleDataList
     * @param flySpeed
     * @param isHeadAlongWayLine
     * @param isGimbalAlongWayLine
     */
    private static void addWaylinesPlacemark(Element folderElement, List<PointSimpleData> pointSimpleDataList,
                                             boolean heightRelative, double flySpeed, boolean isHeadAlongWayLine, boolean isGimbalAlongWayLine,
                                             boolean needAIContrast, boolean needThermal, boolean isGimbalManual) {
        /*int actionGroupId = pointSimpleDataList.get(0).getShoot() ? 1 : 0;*/
        int actionGroupId = 0;
        int shootSize = 0;
        for (int i = 0; i < pointSimpleDataList.size(); i++) {
            if (pointSimpleDataList.get(i).getShoot()) {
                shootSize++;
            }
        }
        Log.i(TAG, "addWaylinesPlacemark shootSize:" + shootSize);
        /*int evenlyRotateGroupId = shootSize + 1;*/
        int evenlyRotateGroupId = shootSize;
        for (int i = 0; i < pointSimpleDataList.size(); i++) {
            Element placeMarkElement = folderElement.addElement("Placemark");
            addPoint(placeMarkElement, pointSimpleDataList.get(i));

            placeMarkElement.addElement("wpml:index").addText(Integer.toString(i));
            placeMarkElement.addElement("wpml:executeHeight")
                    .addText(Double.toString(heightRelative ? pointSimpleDataList.get(i).getRelativeAlt() : pointSimpleDataList.get(i).getAlt()));
            placeMarkElement.addElement("wpml:waypointSpeed")
                    .addText(pointSimpleDataList.get(i).getSpeed() == null ? String.valueOf(flySpeed) : Float
                            .toString(pointSimpleDataList.get(i).getSpeed()));
            /**
             * 航向角的参数根据跟随航线或自定义相应添加对应参数。
             */
            if (isHeadAlongWayLine) {
                addFollowWaypointHeadingParam(placeMarkElement);
            } else {
                addSmoothWaypointHeadingParam(placeMarkElement, pointSimpleDataList.get(i));
            }
            placeMarkElement.addElement("wpml:useStraightLine").addText("1");
            Element waypointTurnParamElement = placeMarkElement.addElement("wpml:waypointTurnParam");
            if (isGimbalManual) {
                waypointTurnParamElement.addElement("wpml:waypointTurnMode")
                        .addText("toPointAndPassWithContinuityCurvature");
                waypointTurnParamElement.addElement("wpml:waypointTurnDampingDist").addText("0");
            } else {
                waypointTurnParamElement.addElement("wpml:waypointTurnMode")
                        .addText("toPointAndStopWithDiscontinuityCurvature");
//            placeMarkElement.addElement("wpml:gimbalPitchAngle").addText(String.valueOf(pointSimpleDataList.get(i).getGimbalPitch()));
                if (shootSize > 0) {
                    if (pointSimpleDataList.get(i).getShoot()) {
                        addWaylinesReachPointActionGroup(placeMarkElement, pointSimpleDataList.get(i), i, actionGroupId++,
                                isHeadAlongWayLine, isGimbalAlongWayLine, needAIContrast, needThermal);
                    }
                } else {
                    if (i == 0) {
                        addWaylinesReachPointNoActionGroup(placeMarkElement, pointSimpleDataList.get(i));
                    }
                }

                if (i < pointSimpleDataList.size() - 1) {
                    addWaylinesGimbalEvenlyRotateActionGroup(placeMarkElement, i, evenlyRotateGroupId++,
                            pointSimpleDataList.get(i + 1), isGimbalAlongWayLine);
                }
            }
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
     * 自定义航向角
     * waypointHeadingMode 飞行器偏航角模式 followWayline：沿航线方向 / manually：手动控制 / fixed：锁定当前偏航角 / smoothTransition：自定义
     * waypointHeadingAngle  飞行器偏航角度
     * waypointHeadingPathMode  clockwise：顺时针旋转飞行器偏航角 / counterClockwise：逆时针旋转飞行器偏航角 / followBadArc：沿最短路径旋转飞行器偏航角
     *
     * @param placeMarkElement
     * @param pointSimpleData
     */
    private static void addSmoothWaypointHeadingParam(Element placeMarkElement, PointSimpleData pointSimpleData) {
        Element waypointHeadingParamElement = placeMarkElement.addElement("wpml:waypointHeadingParam");
        waypointHeadingParamElement.addElement("wpml:waypointHeadingMode").addText("smoothTransition");
        waypointHeadingParamElement.addElement("wpml:waypointHeadingAngle").addText(Double.toString(pointSimpleData
                .getHead()));
        waypointHeadingParamElement.addElement("wpml:waypointPoiPoint").addText("0.000000,0.000000,0.000000");
        waypointHeadingParamElement.addElement("wpml:waypointHeadingPathMode")
                .addText(pointSimpleData.isClockWise() ? "clockwise" : "counterClockwise");
//                .addText("followBadArc");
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
     * @param pointSimpleData
     * @param i
     * @param actionGroupId
     */
    private static void addTemplateActionGroup(Element placeMarkElement, PointSimpleData pointSimpleData, int i,
                                               int actionGroupId, boolean isHeadAlongWayLine, boolean isGimbalAlongWayLine, boolean needAIContrast, boolean needThermal) {
        Element actionGroupElement = placeMarkElement.addElement("wpml:actionGroup");
        actionGroupElement.addElement("wpml:actionGroupId").addText(Integer.toString(actionGroupId));
        actionGroupElement.addElement("wpml:actionGroupStartIndex").addText(Integer.toString(i));
        actionGroupElement.addElement("wpml:actionGroupEndIndex").addText(Integer.toString(i));
        actionGroupElement.addElement("wpml:actionGroupMode").addText("sequence");

        Element actionTriggerElement = actionGroupElement.addElement("wpml:actionTrigger");
        actionTriggerElement.addElement("wpml:actionTriggerType").addText("reachPoint");
        if (pointSimpleData.getShoot()) {
            if (isHeadAlongWayLine) {
                addRotateYawAction(actionGroupElement, 0, pointSimpleData);
            }
            if (isGimbalAlongWayLine || (i == 0 && needAIContrast)) {
                addGimbalRotateAction(actionGroupElement, 0, pointSimpleData);
            }
            if (pointSimpleData.getFocalLength() != null &&
                    needZoom(pointSimpleData)) {
                addZoomAction(actionGroupElement, 0, pointSimpleData);
            }
            if (needAIContrast) {
                addTakePhotoAction(actionGroupElement, 0, pointSimpleData, needThermal);
            }
            addHoverActionBeforeShoot(actionGroupElement, 0, pointSimpleData);
            if (pointSimpleData.getActionType() == null) {
                addTakePhotoAction(actionGroupElement, 0, pointSimpleData, needThermal);
                if (needAIContrast && pointSimpleData.getSubPointList() != null && !pointSimpleData.getSubPointList().isEmpty()) {
                    addHoverAction(actionGroupElement, 0, 2.22f);
                } else {
                    addHoverAction(actionGroupElement, 0, 0.72f);
                }
            } else if (pointSimpleData.getActionType() == 1) {
                // TODO: 2022/9/1 添加开始录制动作
            } else if (pointSimpleData.getActionType() == 2) {
                // TODO: 2022/9/1 添加停止录制动作
            }
            Log.i(TAG, "addTemplateActionGroup :" + pointSimpleData.getSubPointList());
            if (pointSimpleData.getSubPointList() != null && !pointSimpleData.getSubPointList().isEmpty()) {
                for (int j = 0; j < pointSimpleData.getSubPointList().size(); j++) {
                    addRotateYawAction(actionGroupElement, 0, pointSimpleData.getSubPointList().get(j));
                    addGimbalRotateAction(actionGroupElement, 0, pointSimpleData.getSubPointList().get(j));
                    if (pointSimpleData.getSubPointList().get(j).getFocalLength() != null &&
                            needZoom(pointSimpleData.getSubPointList().get(j))) {
                        addZoomAction(actionGroupElement, 0, pointSimpleData.getSubPointList().get(j));
                    }
                    if (needAIContrast) {
                        addTakePhotoAction(actionGroupElement, 0, pointSimpleData.getSubPointList().get(j), needThermal);
                    }
                    //注意这里需要用调整后的时间
                    addHoverActionBeforeShoot(actionGroupElement, 0, pointSimpleData);
                    if (pointSimpleData.getActionType() == null) {
                        addTakePhotoAction(actionGroupElement, 0, pointSimpleData.getSubPointList().get(j), needThermal);
                        if (needAIContrast && j < pointSimpleData.getSubPointList().size() - 1) {
                            addHoverAction(actionGroupElement, 0, 2.22f);
                        } else {
                            addHoverAction(actionGroupElement, 0, 0.72f);
                        }
                    } else if (pointSimpleData.getActionType() == 1) {
                        // TODO: 2022/9/1 添加开始录制动作
                    } else if (pointSimpleData.getActionType() == 2) {
                        // TODO: 2022/9/1 添加停止录制动作
                    }
                }
            }
        }
    }

    /**
     * waylines的 actionId从0递增
     *
     * @param placeMarkElement
     * @param pointSimpleData
     * @param i
     * @param actionGroupId
     */
    private static void addWaylinesReachPointActionGroup(Element placeMarkElement, PointSimpleData pointSimpleData,
                                                         int i, int actionGroupId,
                                                         boolean isHeadAlongWayLine, boolean isGimbalAlongWayLine,
                                                         boolean needAIContrast, boolean needThermal) {
        Log.i(TAG, "addWaylinesReachPointActionGroup actionGroupId:" + actionGroupId);
        Element actionGroupElement = placeMarkElement.addElement("wpml:actionGroup");
        actionGroupElement.addElement("wpml:actionGroupId").addText(Integer.toString(actionGroupId));
        actionGroupElement.addElement("wpml:actionGroupStartIndex").addText(Integer.toString(i));
        actionGroupElement.addElement("wpml:actionGroupEndIndex").addText(Integer.toString(i));
        actionGroupElement.addElement("wpml:actionGroupMode").addText("sequence");

        Element actionTriggerElement = actionGroupElement.addElement("wpml:actionTrigger");
        actionTriggerElement.addElement("wpml:actionTriggerType").addText("reachPoint");
        int actionId = 0;
        if (pointSimpleData.getShoot()) {
            if (isHeadAlongWayLine) {
                addRotateYawAction(actionGroupElement, actionId++, pointSimpleData);
            }
            //测试发现如果进行AI对比时，第一个点很容易云台没到位就拍了第一张无辅助的图
            if (isGimbalAlongWayLine || (i == 0 && needAIContrast)) {
                addGimbalRotateAction(actionGroupElement, actionId++, pointSimpleData);
            }
            if (pointSimpleData.getFocalLength() != null && needZoom(pointSimpleData)) {
                addZoomAction(actionGroupElement, actionId++, pointSimpleData);
            }
            if (needAIContrast) {
                addTakePhotoAction(actionGroupElement, actionId++, pointSimpleData, needThermal);
            }
            addHoverActionBeforeShoot(actionGroupElement, actionId++, pointSimpleData);
            if (pointSimpleData.getActionType() == null) {
                addTakePhotoAction(actionGroupElement, actionId++, pointSimpleData, needThermal);
                if (needAIContrast && pointSimpleData.getSubPointList() != null && !pointSimpleData.getSubPointList().isEmpty()) {
                    addHoverAction(actionGroupElement, actionId++, 2.22f);
                } else {
                    addHoverAction(actionGroupElement, actionId++, 0.72f);
                }
            } else if (pointSimpleData.getActionType() == 1) {
                // TODO: 2022/9/1 添加开始录制动作

            } else if (pointSimpleData.getActionType() == 2) {
                // TODO: 2022/9/1 添加停止录制动作
            }
            Log.i(TAG, "addWaylinesReachPointActionGroup getSubPointList:" + pointSimpleData.getSubPointList());
            if (pointSimpleData.getSubPointList() != null && !pointSimpleData.getSubPointList().isEmpty()) {
                for (int j = 0; j < pointSimpleData.getSubPointList().size(); j++) {
                    addRotateYawAction(actionGroupElement, actionId++, pointSimpleData.getSubPointList().get(j));
                    addGimbalRotateAction(actionGroupElement, actionId++, pointSimpleData.getSubPointList().get(j));
                    if (pointSimpleData.getFocalLength() != null && needZoom(pointSimpleData)) {
                        addZoomAction(actionGroupElement, actionId++, pointSimpleData.getSubPointList().get(j));
                    }
                    if (needAIContrast) {
                        addTakePhotoAction(actionGroupElement, actionId++, pointSimpleData.getSubPointList().get(j), needThermal);
                    }
                    addHoverActionBeforeShoot(actionGroupElement, actionId++, pointSimpleData);
                    if (pointSimpleData.getActionType() == null) {
                        addTakePhotoAction(actionGroupElement, actionId++, pointSimpleData.getSubPointList().get(j), needThermal);
                        if (needAIContrast && j < pointSimpleData.getSubPointList().size() - 1) {
                            addHoverAction(actionGroupElement, actionId++, 2.22f);
                        } else {
                            addHoverAction(actionGroupElement, actionId++, 0.72f);
                        }
                    } else if (pointSimpleData.getActionType() == 1) {
                        // TODO: 2022/9/1 添加开始录制动作
                    } else if (pointSimpleData.getActionType() == 2) {
                        // TODO: 2022/9/1 添加停止录制动作
                    }
                }
            }
            if (i == 0) {
                addWaylineGimbalRotateAction(actionGroupElement, actionId, pointSimpleData, isGimbalAlongWayLine);
            }
        }
    }

    /**
     * waylines的如果没有拍照点，则需要将第一个点加上云台转动0度的动作
     *
     * @param placeMarkElement
     * @param pointSimpleData
     */
    private static void addWaylinesReachPointNoActionGroup(Element placeMarkElement, PointSimpleData pointSimpleData) {
        Log.i(TAG, "addWaylinesReachPointNoActionGroup");
        Element actionGroupElement = placeMarkElement.addElement("wpml:actionGroup");
        actionGroupElement.addElement("wpml:actionGroupId").addText("0");
        actionGroupElement.addElement("wpml:actionGroupStartIndex").addText("0");
        actionGroupElement.addElement("wpml:actionGroupEndIndex").addText("0");
        actionGroupElement.addElement("wpml:actionGroupMode").addText("sequence");

        Element actionTriggerElement = actionGroupElement.addElement("wpml:actionTrigger");
        actionTriggerElement.addElement("wpml:actionTriggerType").addText("reachPoint");
        addWaylineGimbalRotateAction(actionGroupElement, 0, pointSimpleData, true);
    }

    /**
     * 拍照动作
     * actionActuatorFunc  动作类型   takePhoto：单拍 / startRecord：开始录像 / stopRecord：结束录像 / focus：对焦 / zoom：变焦
     * customDirName：创建新文件夹 / gimbalRotate：旋转云台 / rotateYaw：飞行器偏航 / hover：悬停等待
     * <p>
     * fileSuffix   拍摄照片文件后缀
     * <p>
     * useGlobalPayloadLensIndex   如果有红外照片就为1，否则为0
     * payloadLensIndex    wide,ir,zoom  三种照片模式
     *
     * @param actionGroupElement
     * @param actionId
     * @param pointSimpleData
     */
    private static void addTakePhotoAction(Element actionGroupElement, int actionId, PointSimpleData pointSimpleData, boolean needThermal) {
        Element actionElement = actionGroupElement.addElement("wpml:action");
        actionElement.addElement("wpml:actionId").addText(Integer.toString(actionId));
        actionElement.addElement("wpml:actionActuatorFunc").addText("takePhoto");
        Element actionActuatorFuncParamElement = actionElement.addElement("wpml:actionActuatorFuncParam");
        actionActuatorFuncParamElement.addElement("wpml:fileSuffix").addText(pointSimpleData.getDevicePartName());
        actionActuatorFuncParamElement.addElement("wpml:payloadPositionIndex").addText("0");
//        if (AiriaAircraft.isM30Series()) {
//            actionActuatorFuncParamElement.addElement("wpml:useGlobalPayloadLensIndex").addText("1");
//            actionActuatorFuncParamElement.addElement("wpml:payloadLensIndex").addText("wide,ir,zoom");
//        } else {
        if (CameraVideoStreamSourceType.INFRARED_CAMERA.name().equals(pointSimpleData.getCameraSource())) {
            actionActuatorFuncParamElement.addElement("wpml:useGlobalPayloadLensIndex").addText("1");
            actionActuatorFuncParamElement.addElement("wpml:payloadLensIndex").addText("ir");
        } else {
            actionActuatorFuncParamElement.addElement("wpml:useGlobalPayloadLensIndex").addText(needThermal ? "1" : "0");
            actionActuatorFuncParamElement.addElement("wpml:payloadLensIndex").addText(
                    CameraVideoStreamSourceType.ZOOM_CAMERA.name().equals(pointSimpleData.getCameraSource()) ?
                            (needThermal ? "ir,zoom" : "zoom") : (needThermal ? "ir,wide" : "wide"));
        }
//        }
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
     * 拍照前悬停动作
     *
     * @param actionGroupElement
     * @param actionId
     * @param pointSimpleData
     */
    private static void addHoverActionBeforeShoot(Element actionGroupElement, int actionId,
                                                  PointSimpleData pointSimpleData) {
        Element actionElement = actionGroupElement.addElement("wpml:action");
        actionElement.addElement("wpml:actionId").addText(Integer.toString(actionId));
        actionElement.addElement("wpml:actionActuatorFunc").addText("hover");
        Element actionActuatorFuncParamElement = actionElement.addElement("wpml:actionActuatorFuncParam");
        actionActuatorFuncParamElement.addElement("wpml:hoverTime")
                .addText(String.format(Locale.CHINESE, "%.2f", pointSimpleData.getWaitTimeBeforeShoot() / 1000.0));
    }

    /**
     * 相机变焦动作
     * focalLength  变焦焦距  单位mm，24mm为一倍
     *
     * @param actionGroupElement
     * @param actionId
     * @param pointSimpleData
     */
    private static void addZoomAction(Element actionGroupElement, int actionId, PointSimpleData pointSimpleData) {
        Element actionElement = actionGroupElement.addElement("wpml:action");
        actionElement.addElement("wpml:actionId").addText(Integer.toString(actionId));
        actionElement.addElement("wpml:actionActuatorFunc").addText("zoom");
        Element actionActuatorFuncParamElement = actionElement.addElement("wpml:actionActuatorFuncParam");
        actionActuatorFuncParamElement.addElement("wpml:focalLength").addText(
                pointSimpleData.getFocalLength() == null ? "48" : Integer.toString(pointSimpleData.getFocalLength()));
        actionActuatorFuncParamElement.addElement("wpml:payloadPositionIndex").addText("0");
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
     * @param pointSimpleData
     */
    private static void addGimbalRotateAction(Element actionGroupElement, int actionId,
                                              PointSimpleData pointSimpleData) {
        Element actionElement = actionGroupElement.addElement("wpml:action");
        actionElement.addElement("wpml:actionId").addText(Integer.toString(actionId));
        actionElement.addElement("wpml:actionActuatorFunc").addText("gimbalRotate");
        Element actionActuatorFuncParamElement = actionElement.addElement("wpml:actionActuatorFuncParam");
        actionActuatorFuncParamElement.addElement("wpml:gimbalRotateMode").addText("absoluteAngle");
        actionActuatorFuncParamElement.addElement("wpml:gimbalPitchRotateEnable").addText("1");
        actionActuatorFuncParamElement.addElement("wpml:gimbalPitchRotateAngle")
                .addText(Double.toString(pointSimpleData.getGimbalPitch()));
        actionActuatorFuncParamElement.addElement("wpml:gimbalRollRotateEnable").addText("0");
        actionActuatorFuncParamElement.addElement("wpml:gimbalRollRotateAngle").addText("0");
        actionActuatorFuncParamElement.addElement("wpml:gimbalYawRotateEnable").addText("0");
        actionActuatorFuncParamElement.addElement("wpml:gimbalYawRotateAngle").addText("0");
        actionActuatorFuncParamElement.addElement("wpml:gimbalRotateTimeEnable").addText("0");
        actionActuatorFuncParamElement.addElement("wpml:gimbalRotateTime").addText("0.1");
        actionActuatorFuncParamElement.addElement("wpml:payloadPositionIndex").addText("0");
    }

    /**
     * Wayline第一个航点的航点间转云台方法，并且有gimbalHeadingYawBase属性值为aircraft，相对飞行器机头转动坐标系 。
     * 如果为跟随航点模式则角度为0否则为航点角度
     *
     * @param actionGroupElement
     * @param actionId
     * @param pointSimpleData
     * @param isGimbalAlongWayLine
     */
    private static void addWaylineGimbalRotateAction(Element actionGroupElement, int actionId,
                                                     PointSimpleData pointSimpleData, boolean isGimbalAlongWayLine) {
        Element actionElement = actionGroupElement.addElement("wpml:action");
        actionElement.addElement("wpml:actionId").addText(Integer.toString(actionId));
        actionElement.addElement("wpml:actionActuatorFunc").addText("gimbalRotate");
        Element actionActuatorFuncParamElement = actionElement.addElement("wpml:actionActuatorFuncParam");
        actionActuatorFuncParamElement.addElement("wpml:gimbalHeadingYawBase").addText("aircraft");
        actionActuatorFuncParamElement.addElement("wpml:gimbalRotateMode").addText("absoluteAngle");
        actionActuatorFuncParamElement.addElement("wpml:gimbalPitchRotateEnable").addText("1");
        if (isGimbalAlongWayLine) {
            actionActuatorFuncParamElement.addElement("wpml:gimbalPitchRotateAngle")
                    .addText("0");
        } else {
            actionActuatorFuncParamElement.addElement("wpml:gimbalPitchRotateAngle")
                    .addText(Double.toString(pointSimpleData.getGimbalPitch()));
        }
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
     * @param pointSimpleData
     * @param isGimbalAlongWayLine
     */
    private static void addWaylinesGimbalEvenlyRotateActionGroup(Element placeMarkElement, int i,
                                                                 int evenlyRotateGroupId,
                                                                 PointSimpleData pointSimpleData, boolean isGimbalAlongWayLine) {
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
        if (isGimbalAlongWayLine) {
            actionActuatorFuncParamElement.addElement("wpml:gimbalPitchRotateAngle").addText("0");
        } else {
            actionActuatorFuncParamElement.addElement("wpml:gimbalPitchRotateAngle").addText(Double.toString(pointSimpleData.getGimbalPitch()));
        }
        actionActuatorFuncParamElement.addElement("wpml:payloadPositionIndex").addText("0");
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

    public static boolean zipDirectory(String directoryToZip, String zipFileName) {
        ZipOutputStream zipOut = null;
        try {
            zipOut = new ZipOutputStream(new FileOutputStream(zipFileName));
            File dir = new File(directoryToZip);
            zipDirectory(dir, dir.getName(), zipOut);
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        } finally {
            if (zipOut != null) {
                try {
                    zipOut.close();
                } catch (IOException e) {
                }
            }
        }
        return true;
    }

    private static void zipDirectory(File dir, String basePath, ZipOutputStream zipOut) throws IOException {
        File[] files = dir.listFiles();
        if (files != null) {
            for (File file : files) {
                if (file.isDirectory()) {
                    String path = basePath + File.separator + file.getName();
                    zipDirectory(file, path, zipOut);
                } else {
                    ZipEntry zipEntry = new ZipEntry(basePath + File.separator + file.getName());
                    zipOut.putNextEntry(zipEntry);

                    try (FileInputStream fis = new FileInputStream(file)) {
                        byte[] bytesIn = new byte[4096];
                        int read = 0;
                        while ((read = fis.read(bytesIn)) != -1) {
                            zipOut.write(bytesIn, 0, read);
                        }
                    }
                }
            }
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

    private static boolean needZoom(PointSimpleData pointSimpleData) {
        return TextUtils.isEmpty(pointSimpleData.getCameraSource()) ||
                CameraVideoStreamSourceType.ZOOM_CAMERA.name().equals(pointSimpleData.getCameraSource());
    }


}
