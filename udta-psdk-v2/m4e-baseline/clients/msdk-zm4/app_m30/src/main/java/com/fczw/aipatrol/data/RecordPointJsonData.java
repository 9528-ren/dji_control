package com.fczw.aipatrol.data;


import android.text.TextUtils;

import com.airia.drone.application.App;
import com.fczw.aipatrol.util.DateOrTimeFormatUtil;

import java.util.ArrayList;
import java.util.List;

public class RecordPointJsonData {


    /**
     * lineName : {"left1":{"Oper_id":"130019945","TowerNO":"500kV东峰5652线#007","name":"500kV东峰5652线"}}
     * Obj_id : 130012920
     * SafePointlist : {"SafeLeftLongitude":118.80886063474927,"SafeLeftLatitude":31.863571740165163,"SafeRightLatitude":31.863454213610883,"SafeRightLongitude":118.80851496625388,"SafeTopAltitude":58.33,"SafeTopLatitude":31.86348937661075,"SafeTopLongitude":118.80869245177414}
     * TowerPointList : [{"airCraftPitchValue":0,"airCraftRollValue":0,"airCraftYawValue":174.05914684288635,"aircraftAltitude":82.46235943025208,"aircraftGroudAltitude":0,"aircraftLatitude":31.86379789183363,"aircraftLongitude":118.80866032649608,"createTime":"2021-03-17 10:09:13","gimbalPitchValue":-55.000000543931556,"gimbalRollValue":0,"gimbalYawValue":0,"isSharePic":false,"isShoot":true,"opticalZoomFocalLength":88,"pointForLineName":"left1","positionType":3,"rtkFusionHeading":174.05914684288635,"shootPointName":"塔全貌","shootPointType":"默认类型"},{"airCraftPitchValue":0,"airCraftRollValue":0,"airCraftYawValue":179.05914159376366,"aircraftAltitude":68.18197291797256,"aircraftGroudAltitude":0,"aircraftLatitude":31.863711933488787,"aircraftLongitude":118.80869193011065,"createTime":"2021-03-17 10:09:13","gimbalPitchValue":-44.99999647110666,"gimbalRollValue":0,"gimbalYawValue":0,"isSharePic":false,"isShoot":true,"opticalZoomFocalLength":88,"pointForLineName":"left1","positionType":3,"rtkFusionHeading":179.05914159376366,"shootPointName":"塔头","shootPointType":"默认类型"},{"airCraftPitchValue":0,"airCraftRollValue":0,"airCraftYawValue":-165.94084592245767,"aircraftAltitude":31.776014690656023,"aircraftGroudAltitude":0,"aircraftLatitude":31.863746238130812,"aircraftLongitude":118.80877257042349,"createTime":"2021-03-17 10:09:13","gimbalPitchValue":-9.999999822929407,"gimbalRollValue":0,"gimbalYawValue":0,"isSharePic":false,"isShoot":true,"opticalZoomFocalLength":88,"pointForLineName":"left1","positionType":6,"rtkFusionHeading":-165.94084592245767,"shootPointName":"塔身","shootPointType":"默认类型"},{"airCraftPitchValue":0,"airCraftRollValue":0,"airCraftYawValue":-143.44085982946285,"aircraftAltitude":37.82197291797256,"aircraftGroudAltitude":0,"aircraftLatitude":31.86366621375477,"aircraftLongitude":118.80885078925212,"createTime":"2021-03-17 10:09:13","gimbalPitchValue":-45.000001328130075,"gimbalRollValue":0,"gimbalYawValue":0,"isSharePic":false,"isShoot":true,"opticalZoomFocalLength":88,"pointForLineName":"left1","positionType":4,"rtkFusionHeading":-143.44085982946285,"shootPointName":"塔基","shootPointType":"默认类型"},{"airCraftPitchValue":0,"airCraftRollValue":0,"airCraftYawValue":-120.94086402242122,"aircraftAltitude":37.303236,"aircraftGroudAltitude":0,"aircraftLatitude":31.86359928274089,"aircraftLongitude":118.8087442955783,"createTime":"2021-03-17 10:09:13","gimbalPitchValue":0,"gimbalRollValue":0,"gimbalYawValue":0,"isSharePic":false,"isShoot":true,"opticalZoomFocalLength":88,"pointForLineName":"left1","positionType":1,"rtkFusionHeading":-120.94086402242122,"shootPointName":"大金具_小金具_上相小号侧导线侧","shootPointType":"导线绝缘子导线端挂点拍摄点"},{"airCraftPitchValue":0,"airCraftRollValue":0,"airCraftYawValue":-120.94084459432759,"aircraftAltitude":37.683236,"aircraftGroudAltitude":0,"aircraftLatitude":31.863593847345,"aircraftLongitude":118.80880718930666,"createTime":"2021-03-17 10:09:13","gimbalPitchValue":0,"gimbalRollValue":0,"gimbalYawValue":0,"isSharePic":false,"isShoot":true,"opticalZoomFocalLength":88,"pointForLineName":"left1","positionType":1,"rtkFusionHeading":-120.94084459432759,"shootPointName":"绝缘子_上相小号侧","shootPointType":"导线绝缘子全景拍摄点"},{"airCraftPitchValue":0,"airCraftRollValue":0,"airCraftYawValue":-135.94085798910004,"aircraftAltitude":37.983236,"aircraftGroudAltitude":0,"aircraftLatitude":31.86356463781244,"aircraftLongitude":118.80877290659181,"createTime":"2021-03-17 10:09:13","gimbalPitchValue":0,"gimbalRollValue":0,"gimbalYawValue":0,"isSharePic":false,"isShoot":true,"opticalZoomFocalLength":88,"pointForLineName":"left1","positionType":1,"rtkFusionHeading":-135.94085798910004,"shootPointName":"大金具_小金具_上相小号侧横担侧","shootPointType":"导线绝缘子金具端挂点拍摄点"},{"airCraftPitchValue":0,"airCraftRollValue":0,"airCraftYawValue":-120.94084459432759,"aircraftAltitude":34.208735734878545,"aircraftGroudAltitude":0,"aircraftLatitude":31.863549416545652,"aircraftLongitude":118.80881330466289,"createTime":"2021-03-17 10:09:13","gimbalPitchValue":0,"gimbalRollValue":0,"gimbalYawValue":0,"isSharePic":false,"isShoot":true,"opticalZoomFocalLength":88,"pointForLineName":"left1","positionType":1,"rtkFusionHeading":-120.94084459432759,"shootPointName":"大金具_小金具_上相导线侧","shootPointType":"跳线绝缘子金具端拐点拍摄点"},{"airCraftPitchValue":0,"airCraftRollValue":0,"airCraftYawValue":-120.94084459432759,"aircraftAltitude":36.093236,"aircraftGroudAltitude":0,"aircraftLatitude":31.863567343253354,"aircraftLongitude":118.80885053309463,"createTime":"2021-03-17 10:09:13","gimbalPitchValue":0,"gimbalRollValue":0,"gimbalYawValue":0,"isSharePic":false,"isShoot":true,"opticalZoomFocalLength":88,"pointForLineName":"left1","positionType":1,"rtkFusionHeading":-120.94084459432759,"shootPointName":"绝缘子_上相","shootPointType":"跳线绝缘子全景拍摄点"},{"airCraftPitchValue":0,"airCraftRollValue":0,"airCraftYawValue":-120.94083488028076,"aircraftAltitude":38.60873130029297,"aircraftGroudAltitude":0,"aircraftLatitude":31.86355022845027,"aircraftLongitude":118.80881627327896,"createTime":"2021-03-17 10:09:13","gimbalPitchValue":0,"gimbalRollValue":0,"gimbalYawValue":0,"isSharePic":false,"isShoot":true,"opticalZoomFocalLength":88,"pointForLineName":"left1","positionType":1,"rtkFusionHeading":-120.94083488028076,"shootPointName":"大金具_小金具_上相横担侧","shootPointType":"跳线绝缘子跳线端挂点拍摄点"},{"airCraftPitchValue":0,"airCraftRollValue":0,"airCraftYawValue":-105.94084091360195,"aircraftAltitude":38.043236,"aircraftGroudAltitude":0,"aircraftLatitude":31.863513113044586,"aircraftLongitude":118.80881280386606,"createTime":"2021-03-17 10:09:13","gimbalPitchValue":0,"gimbalRollValue":0,"gimbalYawValue":0,"isSharePic":false,"isShoot":true,"opticalZoomFocalLength":88,"pointForLineName":"left1","positionType":1,"rtkFusionHeading":-105.94084091360195,"shootPointName":"大金具_小金具_下相大号侧横担侧","shootPointType":"导线绝缘子金具端挂点拍摄点"},{"airCraftPitchValue":0,"airCraftRollValue":0,"airCraftYawValue":-120.94084459432759,"aircraftAltitude":37.783236,"aircraftGroudAltitude":0,"aircraftLatitude":31.863521096992542,"aircraftLongitude":118.8088550198924,"createTime":"2021-03-17 10:09:13","gimbalPitchValue":0,"gimbalRollValue":0,"gimbalYawValue":0,"isSharePic":false,"isShoot":true,"opticalZoomFocalLength":88,"pointForLineName":"left1","positionType":1,"rtkFusionHeading":-120.94084459432759,"shootPointName":"绝缘子_下相大号侧","shootPointType":"导线绝缘子全景拍摄点"},{"airCraftPitchValue":0,"airCraftRollValue":0,"airCraftYawValue":-120.94084459432759,"aircraftAltitude":37.333236,"aircraftGroudAltitude":0,"aircraftLatitude":31.863471542089737,"aircraftLongitude":118.80882159654347,"createTime":"2021-03-17 10:09:13","gimbalPitchValue":0,"gimbalRollValue":0,"gimbalYawValue":0,"isSharePic":false,"isShoot":true,"opticalZoomFocalLength":88,"pointForLineName":"left1","positionType":1,"rtkFusionHeading":-120.94084459432759,"shootPointName":"大金具_小金具_下相大号侧导线侧","shootPointType":"导线绝缘子导线端挂点拍摄点"},{"airCraftPitchValue":0,"airCraftRollValue":0,"airCraftYawValue":0,"aircraftAltitude":37.11,"aircraftGroudAltitude":0,"aircraftLatitude":31.863498476149427,"aircraftLongitude":118.80887746365431,"createTime":"2021-03-17 10:09:13","gimbalPitchValue":0,"gimbalRollValue":0,"gimbalYawValue":0,"isSharePic":false,"isShoot":false,"opticalZoomFocalLength":0,"pointForLineName":"无回路","positionType":1,"rtkFusionHeading":0,"shootPointName":"拐点","shootPointType":"默认类型"},{"airCraftPitchValue":0,"airCraftRollValue":0,"airCraftYawValue":0,"aircraftAltitude":44.02,"aircraftGroudAltitude":0,"aircraftLatitude":31.863585068769893,"aircraftLongitude":118.80871892854691,"createTime":"2021-03-17 10:09:13","gimbalPitchValue":0,"gimbalRollValue":0,"gimbalYawValue":0,"isSharePic":false,"isShoot":false,"opticalZoomFocalLength":0,"pointForLineName":"无回路","positionType":1,"rtkFusionHeading":0,"shootPointName":"拐点","shootPointType":"默认类型"},{"airCraftPitchValue":0,"airCraftRollValue":0,"airCraftYawValue":-120.94084459432759,"aircraftAltitude":44.243236,"aircraftGroudAltitude":0,"aircraftLatitude":31.8635581346411,"aircraftLongitude":118.80866306142512,"createTime":"2021-03-17 10:09:13","gimbalPitchValue":0,"gimbalRollValue":0,"gimbalYawValue":0,"isSharePic":false,"isShoot":true,"opticalZoomFocalLength":88,"pointForLineName":"left1","positionType":1,"rtkFusionHeading":-120.94084459432759,"shootPointName":"大金具_小金具_中相小号侧导线侧","shootPointType":"导线绝缘子导线端挂点拍摄点"},{"airCraftPitchValue":0,"airCraftRollValue":0,"airCraftYawValue":-120.94084459432759,"aircraftAltitude":44.573236,"aircraftGroudAltitude":0,"aircraftLatitude":31.863551268518364,"aircraftLongitude":118.80872508164998,"createTime":"2021-03-17 10:09:13","gimbalPitchValue":0,"gimbalRollValue":0,"gimbalYawValue":0,"isSharePic":false,"isShoot":true,"opticalZoomFocalLength":88,"pointForLineName":"left1","positionType":1,"rtkFusionHeading":-120.94084459432759,"shootPointName":"绝缘子_中相小号侧","shootPointType":"导线绝缘子全景拍摄点"},{"airCraftPitchValue":0,"airCraftRollValue":0,"airCraftYawValue":-150.94085195577884,"aircraftAltitude":45.413236,"aircraftGroudAltitude":0,"aircraftLatitude":31.86353278305403,"aircraftLongitude":118.80869732492916,"createTime":"2021-03-17 10:09:13","gimbalPitchValue":0,"gimbalRollValue":0,"gimbalYawValue":0,"isSharePic":false,"isShoot":true,"opticalZoomFocalLength":88,"pointForLineName":"left1","positionType":1,"rtkFusionHeading":-150.94085195577884,"shootPointName":"大金具_小金具_中相小号侧横担侧","shootPointType":"导线绝缘子导线端挂点拍摄点"},{"airCraftPitchValue":0,"airCraftRollValue":0,"airCraftYawValue":0,"aircraftAltitude":45.19,"aircraftGroudAltitude":0,"aircraftLatitude":31.86354210698868,"aircraftLongitude":118.80871651733206,"createTime":"2021-03-17 10:09:13","gimbalPitchValue":0,"gimbalRollValue":0,"gimbalYawValue":0,"isSharePic":false,"isShoot":false,"opticalZoomFocalLength":0,"pointForLineName":"无回路","positionType":1,"rtkFusionHeading":0,"shootPointName":"拐点","shootPointType":"默认类型"},{"airCraftPitchValue":0,"airCraftRollValue":0,"airCraftYawValue":0,"aircraftAltitude":45.21,"aircraftGroudAltitude":0,"aircraftLatitude":31.86347782497589,"aircraftLongitude":118.80875824184884,"createTime":"2021-03-17 10:09:13","gimbalPitchValue":0,"gimbalRollValue":0,"gimbalYawValue":0,"isSharePic":false,"isShoot":false,"opticalZoomFocalLength":0,"pointForLineName":"无回路","positionType":1,"rtkFusionHeading":0,"shootPointName":"拐点","shootPointType":"默认类型"},{"airCraftPitchValue":0,"airCraftRollValue":0,"airCraftYawValue":-90.94084694692314,"aircraftAltitude":45.433236,"aircraftGroudAltitude":0,"aircraftLatitude":31.863469310577123,"aircraftLongitude":118.80873917895165,"createTime":"2021-03-17 10:09:13","gimbalPitchValue":0,"gimbalRollValue":0,"gimbalYawValue":0,"isSharePic":false,"isShoot":true,"opticalZoomFocalLength":88,"pointForLineName":"left1","positionType":1,"rtkFusionHeading":-90.94084694692314,"shootPointName":"大金具_小金具_中相大号侧横担侧","shootPointType":"导线绝缘子导线端挂点拍摄点"}]
     * droneType : 精灵4RTK
     * mVersion : PointCloud
     */

    private MRecordPointListBean mRecordPointList;

    public MRecordPointListBean getMRecordPointList() {
        return mRecordPointList;
    }

    public void setMRecordPointList(MRecordPointListBean mRecordPointList) {
        this.mRecordPointList = mRecordPointList;
    }

    public static class MRecordPointListBean {
        /**
         * left1 : {"Oper_id":"130019945","TowerNO":"500kV东峰5652线#007","name":"500kV东峰5652线"}
         */

        private LineNameBean lineName;
        private String Obj_id;
        /**
         * SafeLeftLongitude : 118.80886063474927
         * SafeLeftLatitude : 31.863571740165163
         * SafeRightLatitude : 31.863454213610883
         * SafeRightLongitude : 118.80851496625388
         * SafeTopAltitude : 58.33
         * SafeTopLatitude : 31.86348937661075
         * SafeTopLongitude : 118.80869245177414
         */

        private SafePointlistBean SafePointlist;
        private String droneType;
        private String mVersion;
        /**
         * airCraftPitchValue : 0
         * airCraftRollValue : 0
         * airCraftYawValue : 174.05914684288635
         * aircraftAltitude : 82.46235943025208
         * aircraftGroudAltitude : 0
         * aircraftLatitude : 31.86379789183363
         * aircraftLongitude : 118.80866032649608
         * createTime : 2021-03-17 10:09:13
         * gimbalPitchValue : -55.000000543931556
         * gimbalRollValue : 0
         * gimbalYawValue : 0
         * isSharePic : false
         * isShoot : true
         * opticalZoomFocalLength : 88
         * pointForLineName : left1
         * positionType : 3
         * rtkFusionHeading : 174.05914684288635
         * shootPointName : 塔全貌
         * shootPointType : 默认类型
         */

        private List<TowerPointListBean> TowerPointList;

        public LineNameBean getLineName() {
            return lineName;
        }

        public void setLineName(LineNameBean lineName) {
            this.lineName = lineName;
        }

        public String getObj_id() {
            return Obj_id;
        }

        public void setObj_id(String Obj_id) {
            this.Obj_id = Obj_id;
        }

        public SafePointlistBean getSafePointlist() {
            return SafePointlist;
        }

        public void setSafePointlist(SafePointlistBean SafePointlist) {
            this.SafePointlist = SafePointlist;
        }

        public String getDroneType() {
            return droneType;
        }

        public void setDroneType(String droneType) {
            this.droneType = droneType;
        }

        public String getMVersion() {
            return mVersion;
        }

        public void setMVersion(String mVersion) {
            this.mVersion = mVersion;
        }

        public List<TowerPointListBean> getTowerPointList() {
            return TowerPointList;
        }

        public void setTowerPointList(List<TowerPointListBean> TowerPointList) {
            this.TowerPointList = TowerPointList;
        }

        public static class LineNameBean {
            /**
             * Oper_id : 130019945
             * TowerNO : 500kV东峰5652线#007
             * name : 500kV东峰5652线
             */

            private Left1Bean left1;

            public Left1Bean getLeft1() {
                return left1;
            }

            public void setLeft1(Left1Bean left1) {
                this.left1 = left1;
            }

            public static class Left1Bean {
                private String Oper_id;
                private String TowerNO;
                private String name;

                public String getOper_id() {
                    return Oper_id;
                }

                public void setOper_id(String Oper_id) {
                    this.Oper_id = Oper_id;
                }

                public String getTowerNO() {
                    return TowerNO;
                }

                public void setTowerNO(String TowerNO) {
                    this.TowerNO = TowerNO;
                }

                public String getName() {
                    return name;
                }

                public void setName(String name) {
                    this.name = name;
                }
            }
        }

        public static class SafePointlistBean {
            private double SafeLeftLongitude;
            private double SafeLeftLatitude;
            private double SafeRightLatitude;
            private double SafeRightLongitude;
            private double SafeTopAltitude;
            private double SafeTopLatitude;
            private double SafeTopLongitude;

            public double getSafeLeftLongitude() {
                return SafeLeftLongitude;
            }

            public void setSafeLeftLongitude(double SafeLeftLongitude) {
                this.SafeLeftLongitude = SafeLeftLongitude;
            }

            public double getSafeLeftLatitude() {
                return SafeLeftLatitude;
            }

            public void setSafeLeftLatitude(double SafeLeftLatitude) {
                this.SafeLeftLatitude = SafeLeftLatitude;
            }

            public double getSafeRightLatitude() {
                return SafeRightLatitude;
            }

            public void setSafeRightLatitude(double SafeRightLatitude) {
                this.SafeRightLatitude = SafeRightLatitude;
            }

            public double getSafeRightLongitude() {
                return SafeRightLongitude;
            }

            public void setSafeRightLongitude(double SafeRightLongitude) {
                this.SafeRightLongitude = SafeRightLongitude;
            }

            public double getSafeTopAltitude() {
                return SafeTopAltitude;
            }

            public void setSafeTopAltitude(double SafeTopAltitude) {
                this.SafeTopAltitude = SafeTopAltitude;
            }

            public double getSafeTopLatitude() {
                return SafeTopLatitude;
            }

            public void setSafeTopLatitude(double SafeTopLatitude) {
                this.SafeTopLatitude = SafeTopLatitude;
            }

            public double getSafeTopLongitude() {
                return SafeTopLongitude;
            }

            public void setSafeTopLongitude(double SafeTopLongitude) {
                this.SafeTopLongitude = SafeTopLongitude;
            }
        }

        public static class TowerPointListBean {
            private double airCraftPitchValue;
            private double airCraftRollValue;
            private double airCraftYawValue;
            private double aircraftAltitude;
            private double aircraftGroudAltitude;
            private double aircraftLatitude;
            private double aircraftLongitude;
            private String createTime;
            private double gimbalPitchValue;
            private double gimbalRollValue;
            private double gimbalYawValue;
            private boolean isSharePic;
            private boolean isShoot;
            private Integer opticalZoomFocalLength;
            private String pointForLineName;
            private Integer positionType;
            private double rtkFusionHeading;
            private String shootPointName;
            private String shootPointType;

            public double getAirCraftPitchValue() {
                return airCraftPitchValue;
            }

            public void setAirCraftPitchValue(double airCraftPitchValue) {
                this.airCraftPitchValue = airCraftPitchValue;
            }

            public double getAirCraftRollValue() {
                return airCraftRollValue;
            }

            public void setAirCraftRollValue(double airCraftRollValue) {
                this.airCraftRollValue = airCraftRollValue;
            }

            public double getAirCraftYawValue() {
                return airCraftYawValue;
            }

            public void setAirCraftYawValue(double airCraftYawValue) {
                this.airCraftYawValue = airCraftYawValue;
            }

            public double getAircraftAltitude() {
                return aircraftAltitude;
            }

            public void setAircraftAltitude(double aircraftAltitude) {
                this.aircraftAltitude = aircraftAltitude;
            }

            public double getAircraftGroudAltitude() {
                return aircraftGroudAltitude;
            }

            public void setAircraftGroudAltitude(double aircraftGroudAltitude) {
                this.aircraftGroudAltitude = aircraftGroudAltitude;
            }

            public double getAircraftLatitude() {
                return aircraftLatitude;
            }

            public void setAircraftLatitude(double aircraftLatitude) {
                this.aircraftLatitude = aircraftLatitude;
            }

            public double getAircraftLongitude() {
                return aircraftLongitude;
            }

            public void setAircraftLongitude(double aircraftLongitude) {
                this.aircraftLongitude = aircraftLongitude;
            }

            public String getCreateTime() {
                return createTime;
            }

            public void setCreateTime(String createTime) {
                this.createTime = createTime;
            }

            public double getGimbalPitchValue() {
                return gimbalPitchValue;
            }

            public void setGimbalPitchValue(double gimbalPitchValue) {
                this.gimbalPitchValue = gimbalPitchValue;
            }

            public double getGimbalRollValue() {
                return gimbalRollValue;
            }

            public void setGimbalRollValue(double gimbalRollValue) {
                this.gimbalRollValue = gimbalRollValue;
            }

            public double getGimbalYawValue() {
                return gimbalYawValue;
            }

            public void setGimbalYawValue(double gimbalYawValue) {
                this.gimbalYawValue = gimbalYawValue;
            }

            public boolean isIsSharePic() {
                return isSharePic;
            }

            public void setIsSharePic(boolean isSharePic) {
                this.isSharePic = isSharePic;
            }

            public boolean isIsShoot() {
                return isShoot;
            }

            public void setIsShoot(boolean isShoot) {
                this.isShoot = isShoot;
            }

            public Integer getOpticalZoomFocalLength() {
                return opticalZoomFocalLength;
            }

            public void setOpticalZoomFocalLength(Integer opticalZoomFocalLength) {
                this.opticalZoomFocalLength = opticalZoomFocalLength;
            }

            public String getPointForLineName() {
                return pointForLineName;
            }

            public void setPointForLineName(String pointForLineName) {
                this.pointForLineName = pointForLineName;
            }

            public Integer getPositionType() {
                return positionType;
            }

            public void setPositionType(Integer positionType) {
                this.positionType = positionType;
            }

            public double getRtkFusionHeading() {
                return rtkFusionHeading;
            }

            public void setRtkFusionHeading(double rtkFusionHeading) {
                this.rtkFusionHeading = rtkFusionHeading;
            }

            public String getShootPointName() {
                return shootPointName;
            }

            public void setShootPointName(String shootPointName) {
                this.shootPointName = shootPointName;
            }

            public String getShootPointType() {
                return shootPointType;
            }

            public void setShootPointType(String shootPointType) {
                this.shootPointType = shootPointType;
            }
        }
    }

    public TowerPointData getConvertedTowerPointData(String towerFileName) {
        TowerPointData towerPointData = new TowerPointData();

        if (getMRecordPointList().lineName != null && getMRecordPointList().lineName.getLeft1() != null) {
            towerPointData.setName(getMRecordPointList().lineName.getLeft1().TowerNO);
            towerPointData.setLineName(getMRecordPointList().lineName.getLeft1().getName());
            towerPointData.setTowerName(
                    towerPointData.getName().replace(towerPointData.getLineName(), ""));
        } else {
            towerPointData.setLineName(towerFileName.substring(0, towerFileName.lastIndexOf("线") + 1));
            towerPointData.setTowerName(towerFileName.replace(towerPointData.getLineName(), "").replace(".json", ""));
            towerPointData.setName(towerPointData.getLineName() + App.APPEND_STR + towerPointData.getTowerName());
        }

        towerPointData.setCreatedTime(
                DateOrTimeFormatUtil.getDateAndSecondTmp(System.currentTimeMillis()));
        List<PointSimpleData> pointSimpleDataList = new ArrayList<>();
        for (MRecordPointListBean.TowerPointListBean bean : getMRecordPointList().TowerPointList) {
            PointSimpleData psd = new PointSimpleData();
            if (TextUtils.isEmpty(bean.shootPointType)) {
                psd.setDevicePartName(bean.shootPointName);
            } else {
                psd.setDevicePartName(bean.shootPointType + App.APPEND_STR + bean.shootPointName);
            }
            psd.setShoot(bean.isShoot);
            psd.setHead(bean.airCraftYawValue);
            psd.setLat(bean.aircraftLatitude);
            psd.setLon(bean.aircraftLongitude);
            psd.setAlt(bean.aircraftAltitude);
            psd.setGimbalPitch(bean.gimbalPitchValue);
            pointSimpleDataList.add(psd);
        }
        towerPointData.setWayPointList(pointSimpleDataList);
        return towerPointData;
    }
}
