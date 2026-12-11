package com.fczw.aipatrol.autopilot;

import android.os.Environment;

import com.fczw.aipatrol.util.GsonUtil;
import com.tencent.mars.xlog.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

public class LineParamData {
    private final String TAG = "Patrol@LineParamData";

    private static final String LABEL_KV = "kV";
    private static final String LABEL_LINE = "线";

    private static final String LABEL_TOWER = "#";
    private static LineParamData instance = new LineParamData();

    public static LineParamData getInstance() {
        return instance;
    }

    private List<LineTowerData> lineTowerDataList;

    //测试情况才需要加载模拟数据
    private boolean isTest = false;

    public void loadDataFromFile(String lineName, boolean isPd) {
        String parentPath = Environment.getExternalStorageDirectory().getPath() + "/fczw/aipatrol/LineAccounts";
        String targetFilePath = null;
        File file = new File(parentPath);
        if (!file.exists()) {
            file.mkdirs();
        }
        File[] files = file.listFiles();
        if (files != null) {
            for (int i = 0; i < files.length; i++) {
                Log.i(TAG, parentPath + "下子文件详情： 序号" + i + " ,name=" + files[i].getName() +
                        ",type=" + (files[i].isDirectory() ? "文件夹" + Arrays.toString(files[i].list()) : "文件"));
                if (files[i].getName().contains(lineName)) {
                    targetFilePath = files[i].getPath();
                }
            }
        }
        Log.i(TAG, "targetFilePath:" + targetFilePath);
        if (targetFilePath != null) {
            LineParamData.getInstance().getLineTowerDataList().clear();
            try {
                InputStreamReader is = new InputStreamReader(new FileInputStream(targetFilePath), StandardCharsets.UTF_8);//GBK编码格式能解决表格中文乱码的情况
                BufferedReader reader = new BufferedReader(is);
                reader.readLine();//读取每行
                String line;
                while ((line = reader.readLine()) != null) {
                    String[] tokens = line.split(",");
                    Log.i(TAG, "InputStreamReader line -->" + Arrays.toString(tokens));
                    if (isPd) {
                        if (line.contains(lineName)) {
                            try {
                                String name = tokens[1];
                                String[] name_split_kV = name.split(LABEL_KV);
                                String voltage = String.format("%s%s", name_split_kV[0], LABEL_KV);
                                String line_name = name.substring(0, name.length() - 3);
                                if (!line_name.endsWith(LABEL_LINE)) {
                                    line_name = String.format("%s%s", line_name, LABEL_LINE);
                                }
                                String towerName = String.format("%s%s", LABEL_TOWER, tokens[1].substring(tokens[1].length() - 3));
                                String lon = tokens[4];
                                String lat = tokens[5];
                                String alt = String.format(Locale.CHINESE, "%.3f", Float.parseFloat(tokens[6]));
                                TowerType towerType = "杆塔".equals(tokens[2]) ? TowerType.zhi_xian_ta : TowerType.nai_zhang_ta;
                                LineParamData.getInstance().updateAccountLineTowerDataList(voltage, line_name, towerName, lon, lat, alt, towerType);
                            } catch (Exception exception) {
                                Log.printErrStackTrace(TAG, exception, "本地" + lineName + "的台账文件的" + line + "读取异常");
                            }
                        }
                    } else {
                        if (tokens.length > 4) {
                            String voltage = tokens[1];
                            String line_name = tokens[2];
                            String towerName = "#" + tokens[3];
                            String lon = tokens[7];
                            String lat = tokens[8];
                            String alt = tokens[17];
                            TowerType towerType = "直线塔".equals(tokens[5]) ? TowerType.zhi_xian_jiao_gang_ta : TowerType.nai_zhang_jiao_gang_ta;
                            LineParamData.getInstance().updateAccountLineTowerDataList(voltage, line_name, towerName, lon, lat, alt, towerType);
                        }
                    }
                }
            } catch (IOException e) {
                Log.printErrStackTrace(TAG, e, "本地无" + lineName + "的台账文件，读取异常，获取默认线路杆塔数据");
                e.printStackTrace();
                LineParamData.getInstance().updateLocalLineTowerDataList(isPd);
            }
        } else {
            Log.d(TAG, "本地无" + lineName + "的台账文件，获取默认线路杆塔数据");
            LineParamData.getInstance().updateLocalLineTowerDataList(isPd);
        }
    }

    public void updateLocalLineTowerDataList(boolean isPd) {
        if (isTest) {
            if (isPd) {
                updatePdLineTowerDataList(getLineTowerDataList());
            } else {
                updateTestLineTowerDataList(getLineTowerDataList());
//            updateLineTowerDataList(getLineTowerDataList());
            }
        }
    }

    public void updateAccountLineTowerDataList(String voltage, String lineName, String towerName, String lon, String lat, String alt, TowerType towerType) {
        LineTowerData lineTowerData = new LineTowerData();
        lineTowerData.setVoltage(voltage);
        lineTowerData.setLineName(lineName);
        lineTowerData.setTowerName(towerName);
        lineTowerData.setTowerLon(lon);
        lineTowerData.setTowerLat(lat);
        lineTowerData.setTowerAbsolutAlt(alt);
        lineTowerData.setTowerType(towerType);
        lineTowerData.setIndex(getLineTowerDataList().size());
        Log.i(TAG, "updateAccountLineTowerDataList:" + GsonUtil.getJsonString(lineTowerData));
        getLineTowerDataList().add(lineTowerData);
    }

    public void updateAccountLineTowerDataList(LineTowerData lineTowerData) {
        getLineTowerDataList().add(lineTowerData);
    }

    public List<LineTowerData> getLineTowerDataList() {
        if (lineTowerDataList == null) {
            lineTowerDataList = new ArrayList<>();
        }
        return lineTowerDataList;
    }

    public void setLineTowerDataList(List<LineTowerData> lineTowerDataList) {
        this.lineTowerDataList = lineTowerDataList;
    }

    public void updateTestLineTowerDataList(List<LineTowerData> lineTowerDataList) {
        lineTowerDataList.clear();
        LineTowerData lineTowerDataPre = new LineTowerData();
        lineTowerDataPre.setVoltage("220kV");
        lineTowerDataPre.setLineName("220kV研究院测试线");
        lineTowerDataPre.setTowerName("#1");
        lineTowerDataPre.setIndex(0);
        lineTowerDataPre.setTowerLon("118.91938409982698");
        lineTowerDataPre.setTowerLat("32.02833403603538");
        lineTowerDataPre.setTowerAbsolutAlt("78.85784149169922");
        lineTowerDataPre.setTowerType(TowerType.zhi_xian_jiao_gang_ta);
        lineTowerDataList.add(lineTowerDataPre);
        LineTowerData lineTowerData = new LineTowerData();
        lineTowerData.setVoltage("220kV");
        lineTowerData.setLineName("220kV研究院测试线");
        lineTowerData.setTowerName("#2");
        lineTowerData.setIndex(1);
        lineTowerData.setTowerLon("118.92149945570203");
        lineTowerData.setTowerLat("32.03058736071065");
        lineTowerData.setTowerAbsolutAlt("80.54151916503906");
        lineTowerData.setTowerType(TowerType.nai_zhang_jiao_gang_ta);
        lineTowerDataList.add(lineTowerData);
        LineTowerData lineTowerData1 = new LineTowerData();
        lineTowerData1.setVoltage("220kV");
        lineTowerData1.setLineName("220kV研究院测试线");
        lineTowerData1.setTowerName("#3");
        lineTowerData1.setIndex(2);
        lineTowerData1.setTowerLon("118.92305014567104");
        lineTowerData1.setTowerLat("32.032492317349195");
        lineTowerData1.setTowerAbsolutAlt("80.58544921875");
        lineTowerData1.setTowerType(TowerType.nai_zhang_jiao_gang_ta);
        lineTowerDataList.add(lineTowerData1);
        LineTowerData lineTowerData2 = new LineTowerData();
        lineTowerData2.setVoltage("220kV");
        lineTowerData2.setLineName("220kV研究院测试线");
        lineTowerData2.setTowerName("#4");
        lineTowerData2.setIndex(3);
        lineTowerData2.setTowerLon("118.92482743810689");
        lineTowerData2.setTowerLat("32.034415082888536");
        lineTowerData2.setTowerAbsolutAlt("80.66380310058594");
        lineTowerData2.setTowerType(TowerType.nai_zhang_jiao_gang_ta);
        lineTowerDataList.add(lineTowerData2);
        LineTowerData lineTowerData3 = new LineTowerData();
        lineTowerData3.setVoltage("220kV");
        lineTowerData3.setLineName("220kV研究院测试线");
        lineTowerData3.setTowerName("#5");
        lineTowerData3.setIndex(4);
        lineTowerData3.setTowerLon("118.92682719880716");
        lineTowerData3.setTowerLat("32.037222977538946");
        lineTowerData3.setTowerAbsolutAlt("80.89698791503906");
        lineTowerData3.setTowerType(TowerType.nai_zhang_jiao_gang_ta);
        lineTowerDataList.add(lineTowerData3);
    }

    public void updateLineTowerDataList(List<LineTowerData> lineTowerDataList) {
        lineTowerDataList.clear();
        LineTowerData lineTowerDataPre = new LineTowerData();
        lineTowerDataPre.setVoltage("220kV");
        lineTowerDataPre.setIndex(0);
        lineTowerDataPre.setLineName("月永一线");
        lineTowerDataPre.setTowerName("#23");
        lineTowerDataPre.setTowerLon("102.15623488");
        lineTowerDataPre.setTowerLat("27.68389879");
        lineTowerDataPre.setTowerAbsolutAlt("1837.98");
        lineTowerDataPre.setTowerType(TowerType.zhi_xian_jiao_gang_ta);
        lineTowerDataList.add(lineTowerDataPre);
        LineTowerData lineTowerData = new LineTowerData();
        lineTowerData.setVoltage("220kV");
        lineTowerData.setIndex(1);
        lineTowerData.setLineName("月永一线");
        lineTowerData.setTowerName("#24");
        lineTowerData.setTowerLon("102.15997253");
        lineTowerData.setTowerLat("27.67462313");
        lineTowerData.setTowerAbsolutAlt("1728.31");
        lineTowerData.setTowerType(TowerType.nai_zhang_jiao_gang_ta);
        lineTowerDataList.add(lineTowerData);
        LineTowerData lineTowerData1 = new LineTowerData();
        lineTowerData1.setVoltage("220kV");
        lineTowerData1.setIndex(2);
        lineTowerData1.setLineName("月永一线");
        lineTowerData1.setTowerName("#25");
        lineTowerData1.setTowerLon("102.16082632");
        lineTowerData1.setTowerLat("27.67248038");
        lineTowerData1.setTowerAbsolutAlt("1746.82");
        lineTowerData1.setTowerType(TowerType.zhi_xian_jiao_gang_ta);
        lineTowerDataList.add(lineTowerData1);
        LineTowerData lineTowerData2 = new LineTowerData();
        lineTowerData2.setVoltage("220kV");
        lineTowerData2.setIndex(3);
        lineTowerData2.setLineName("月永一线");
        lineTowerData2.setTowerName("#26");
        lineTowerData2.setTowerLon("102.16236579");
        lineTowerData2.setTowerLat("27.66865064");
        lineTowerData2.setTowerAbsolutAlt("1760.14");
        lineTowerData2.setTowerType(TowerType.zhi_xian_jiao_gang_ta);
        lineTowerDataList.add(lineTowerData2);
        LineTowerData lineTowerData3 = new LineTowerData();
        lineTowerData3.setVoltage("220kV");
        lineTowerData3.setIndex(4);
        lineTowerData3.setLineName("月永一线");
        lineTowerData3.setTowerName("#27");
        lineTowerData3.setTowerLon("102.16342785");
        lineTowerData3.setTowerLat("27.66600846");
        lineTowerData3.setTowerAbsolutAlt("1760.54");
        lineTowerData3.setTowerType(TowerType.zhi_xian_jiao_gang_ta);
        lineTowerDataList.add(lineTowerData3);
        LineTowerData lineTowerData4 = new LineTowerData();
        lineTowerData4.setVoltage("220kV");
        lineTowerData4.setIndex(5);
        lineTowerData4.setLineName("月永一线");
        lineTowerData4.setTowerName("#28");
        lineTowerData4.setTowerLon("102.16672079");
        lineTowerData4.setTowerLat("27.65778648");
        lineTowerData4.setTowerAbsolutAlt("1517.97");
        lineTowerData4.setTowerType(TowerType.nai_zhang_jiao_gang_ta);
        lineTowerDataList.add(lineTowerData4);
        LineTowerData lineTowerData5 = new LineTowerData();
        lineTowerData5.setVoltage("220kV");
        lineTowerData5.setIndex(6);
        lineTowerData5.setLineName("月永一线");
        lineTowerData5.setTowerName("#29");
        lineTowerData5.setTowerLon("102.16666386");
        lineTowerData5.setTowerLat("27.65389437");
        lineTowerData5.setTowerAbsolutAlt("1534.85");
        lineTowerData5.setTowerType(TowerType.zhi_xian_jiao_gang_ta);
        lineTowerDataList.add(lineTowerData5);
        LineTowerData lineTowerData6 = new LineTowerData();
        lineTowerData6.setVoltage("220kV");
        lineTowerData6.setIndex(7);
        lineTowerData6.setLineName("月永一线");
        lineTowerData6.setTowerName("#30");
        lineTowerData6.setTowerLon("102.16660744");
        lineTowerData6.setTowerLat("27.65046922");
        lineTowerData6.setTowerAbsolutAlt("1554.78");
        lineTowerData6.setTowerType(TowerType.nai_zhang_jiao_gang_ta);
        lineTowerDataList.add(lineTowerData6);
        LineTowerData lineTowerData7 = new LineTowerData();
        lineTowerData7.setVoltage("220kV");
        lineTowerData7.setLineName("月永一线");
        lineTowerData7.setTowerName("#31");
        lineTowerData7.setIndex(8);
        lineTowerData7.setTowerLon("102.16779178");
        lineTowerData7.setTowerLat("27.64403753");
        lineTowerData7.setTowerAbsolutAlt("1670.85");
        lineTowerData7.setTowerType(TowerType.zhi_xian_jiao_gang_ta);
        lineTowerDataList.add(lineTowerData7);
        LineTowerData lineTowerData8 = new LineTowerData();
        lineTowerData8.setVoltage("220kV");
        lineTowerData8.setIndex(9);
        lineTowerData8.setLineName("月永一线");
        lineTowerData8.setTowerName("#32");
        lineTowerData8.setTowerLon("102.16797008");
        lineTowerData8.setTowerLat("27.64304765");
        lineTowerData8.setTowerAbsolutAlt("1659.15");
        lineTowerData8.setTowerType(TowerType.zhi_xian_jiao_gang_ta);
        lineTowerDataList.add(lineTowerData8);
        LineTowerData lineTowerData9 = new LineTowerData();
        lineTowerData9.setVoltage("220kV");
        lineTowerData9.setIndex(10);
        lineTowerData9.setLineName("月永一线");
        lineTowerData9.setTowerName("#33");
        lineTowerData9.setTowerLon("102.16865984");
        lineTowerData9.setTowerLat("27.63919765");
        lineTowerData9.setTowerAbsolutAlt("1581.1");
        lineTowerData9.setTowerType(TowerType.nai_zhang_jiao_gang_ta);
        lineTowerDataList.add(lineTowerData9);
        LineTowerData lineTowerData10 = new LineTowerData();
        lineTowerData10.setVoltage("220kV");
        lineTowerData10.setIndex(11);
        lineTowerData10.setLineName("月永一线");
        lineTowerData10.setTowerName("#34");
        lineTowerData10.setTowerLon("102.16697536");
        lineTowerData10.setTowerLat("27.63580785");
        lineTowerData10.setTowerAbsolutAlt("1566.82");
        lineTowerData10.setTowerType(TowerType.nai_zhang_jiao_gang_ta);
        lineTowerDataList.add(lineTowerData10);
        LineTowerData lineTowerDataNext = new LineTowerData();
        lineTowerDataNext.setVoltage("220kV");
        lineTowerDataNext.setLineName("月永一线");
        lineTowerDataNext.setTowerName("#35");
        lineTowerDataNext.setIndex(12);
        lineTowerDataNext.setTowerLon("102.16626824");
        lineTowerDataNext.setTowerLat("27.63080383");
        lineTowerDataNext.setTowerAbsolutAlt("1648.17");
        lineTowerDataNext.setTowerType(TowerType.zhi_xian_jiao_gang_ta);
        lineTowerDataList.add(lineTowerDataNext);
    }

    public void updatePdLineTowerDataList(List<LineTowerData> lineTowerDataList) {
        lineTowerDataList.clear();
        LineTowerData lineTowerDataPre = new LineTowerData();
        lineTowerDataPre.setVoltage("10kV");
        lineTowerDataPre.setLineName("10kV研究院测试线");
        lineTowerDataPre.setTowerName("#001");
        lineTowerDataPre.setIndex(0);
        lineTowerDataPre.setTowerLon("118.91623145641513");
        lineTowerDataPre.setTowerLat("32.026563764503436");
        lineTowerDataPre.setTowerAbsolutAlt("30.825231552124023");
        lineTowerDataPre.setTowerType(TowerType.zhi_xian_ta);
        lineTowerDataList.add(lineTowerDataPre);
        LineTowerData lineTowerData = new LineTowerData();
        lineTowerData.setVoltage("10kV");
        lineTowerData.setLineName("10kV研究院测试线");
        lineTowerData.setTowerName("#002");
        lineTowerData.setIndex(1);
        lineTowerData.setTowerLon("118.91596310767339");
        lineTowerData.setTowerLat("32.02671844240178");
        lineTowerData.setTowerAbsolutAlt("31.83698844909668");
        lineTowerData.setTowerType(TowerType.zhuan_jiao_ta);
        lineTowerDataList.add(lineTowerData);
        LineTowerData lineTowerData1 = new LineTowerData();
        lineTowerData1.setVoltage("10kV");
        lineTowerData1.setLineName("10kV研究院测试线");
        lineTowerData1.setTowerName("#003");
        lineTowerData1.setIndex(2);
        lineTowerData1.setTowerLon("118.91580646475816");
        lineTowerData1.setTowerLat("32.02737884453379");
        lineTowerData1.setTowerAbsolutAlt("30.226526260375977");
        lineTowerData1.setTowerType(TowerType.zhuan_jiao_ta);
        lineTowerDataList.add(lineTowerData1);
        LineTowerData lineTowerData2 = new LineTowerData();
        lineTowerData2.setVoltage("10kV");
        lineTowerData2.setLineName("10kV研究院测试线");
        lineTowerData2.setTowerName("#004");
        lineTowerData2.setIndex(3);
        lineTowerData2.setTowerLon("118.9154925194374");
        lineTowerData2.setTowerLat("32.027519618618136");
        lineTowerData2.setTowerAbsolutAlt("31.52909278869629");
        lineTowerData2.setTowerType(TowerType.zhi_xian_ta);
        lineTowerDataList.add(lineTowerData2);
    }

    public static class LineTowerData {
        private String voltage;
        private String towerName;
        private String lineName;
        private String towerLat;
        private String towerLon;
        private String towerAbsolutAlt;
        private double towerRelativeAlt;
        private TowerType towerType;
        private int index;

        public int getIndex() {
            return index;
        }

        public void setIndex(int index) {
            this.index = index;
        }

        public TowerType getTowerType() {
            return towerType;
        }

        public void setTowerType(TowerType towerType) {
            this.towerType = towerType;
        }

        public String getVoltage() {
            return voltage;
        }

        public void setVoltage(String voltage) {
            this.voltage = voltage;
        }

        public String getTowerName() {
            return towerName;
        }

        public void setTowerName(String towerName) {
            this.towerName = towerName;
        }

        public String getLineName() {
            return lineName;
        }

        public void setLineName(String lineName) {
            this.lineName = lineName;
        }

        public String getTowerLat() {
            return towerLat;
        }

        public void setTowerLat(String towerLat) {
            this.towerLat = towerLat;
        }

        public String getTowerLon() {
            return towerLon;
        }

        public void setTowerLon(String towerLon) {
            this.towerLon = towerLon;
        }

        public String getTowerAbsolutAlt() {
            return towerAbsolutAlt;
        }

        public void setTowerAbsolutAlt(String towerAbsolutAlt) {
            this.towerAbsolutAlt = towerAbsolutAlt;
        }

        public double getTowerRelativeAlt() {
            return towerRelativeAlt;
        }

        public void setTowerRelativeAlt(double towerRelativeAlt) {
            this.towerRelativeAlt = towerRelativeAlt;
        }

        @Override
        public String toString() {
            return "LineTowerData{" +
                    "voltage='" + voltage + '\'' +
                    ", towerName='" + towerName + '\'' +
                    ", lineName='" + lineName + '\'' +
                    ", towerLat='" + towerLat + '\'' +
                    ", towerLon='" + towerLon + '\'' +
                    ", towerAbsolutAlt='" + towerAbsolutAlt + '\'' +
                    ", towerRelativeAlt='" + towerRelativeAlt + '\'' +
                    ", towerType=" + towerType +
                    ", index=" + index +
                    '}';
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (o == null || getClass() != o.getClass()) return false;
            LineTowerData that = (LineTowerData) o;
            return index == that.index;
        }

        @Override
        public int hashCode() {
            return Objects.hash(index);
        }
    }
}
