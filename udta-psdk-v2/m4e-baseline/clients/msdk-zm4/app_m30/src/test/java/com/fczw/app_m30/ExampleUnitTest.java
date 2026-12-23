package com.fczw.app_m30;

import org.junit.Test;

import static org.junit.Assert.*;

import java.nio.ByteBuffer;
import java.util.Set;
import java.util.HashSet;
import java.util.List;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.nio.ByteOrder;
import com.airia.drone.payload.util.PlUtil;


/**
 * Example local unit test, which will execute on the development machine (host).
 *
 * @see <a href="http://d.android.com/tools/testing">Testing documentation</a>
 */
public class ExampleUnitTest {
    private Set<String> mSelectFiles = new HashSet<>();

    public static byte[] intToByteArray(int number, boolean reverse) {
        // 使用 ByteBuffer 来进行转换
        ByteBuffer buffer = ByteBuffer.allocate(Integer.BYTES);
        if (reverse) {
            buffer.order(ByteOrder.LITTLE_ENDIAN);
        }
        buffer.putInt(number);
        return buffer.array();
    }
    
    @Test
    public void test111() {
        String s = "100";
        byte[] raw = new byte[s.length()];
        System.arraycopy(s.getBytes(), 0, raw, 0, s.length());
        System.out.println(PlUtil.bytesToHexStringNoReverse(raw));

        ByteBuffer buffer = ByteBuffer.allocate(s.length());
        buffer.order(ByteOrder.BIG_ENDIAN);
        buffer.put(s.getBytes());
        System.out.println(PlUtil.bytesToHexStringNoReverse(buffer.array()));
    }
        

    @Test
    public void test11() {
        mSelectFiles.add("10kV测试线_#0");
        mSelectFiles.add("10kV测试线_#02");
        mSelectFiles.add("10kV测试线_003");
        mSelectFiles.add("10kV测试线_5");
        mSelectFiles.add("10kV测试线_#6");
        mSelectFiles.add("10kV测试线_#07");
        mSelectFiles.add("10kV测试线_#8");
        mSelectFiles.add("10kV测试线_#009");
        mSelectFiles.add("10kV测试线_#010");
        mSelectFiles.add("10kV测试线_#012");
        System.out.println(parseSelectedFile());
    }

    private String parseSelectedFile() {
        Set<String> lineNameSet = new HashSet<>();
        for (String item : mSelectFiles) {
            int index = item.indexOf("_");
            String lineName = item.substring(0, index);
            lineNameSet.add(lineName);
        }
        if (lineNameSet.size() > 1) {
            return null;
        }

        String tempLineName = lineNameSet.iterator().next();

        List<String> towerNameList = new ArrayList<>();
        for (String item : mSelectFiles) {
            int index = item.indexOf("_");
            String towerName = item.substring(index + 1);
            if (towerName.startsWith("#")) {
                towerName = towerName.substring(1);
            }
            towerNameList.add(towerName);
        }
        List<String> specialTowerNameList = new ArrayList<>();
        for (String item : towerNameList) {
            try {
                Integer.parseInt(item);
            } catch (NumberFormatException e) {
                specialTowerNameList.add(item);
            }
        }
        StringBuilder mResSb = new StringBuilder();
        // 升序排列
        List<String> normalTowerNameListRaw = new ArrayList<>();
        for (String item : towerNameList) {
            if (!specialTowerNameList.contains(item)) {
                normalTowerNameListRaw.add(item);
            }
        }
        List<Integer> normalTowerNameList = new ArrayList<>();
        for (String item : normalTowerNameListRaw) {
            normalTowerNameList.add(Integer.parseInt(item));
        }
        Collections.sort(normalTowerNameList);

        Map<Integer, String> normalTowerNameMap = new HashMap<>();
        for (int i = 0; i < normalTowerNameListRaw.size(); i++) {
            String item = normalTowerNameListRaw.get(i);
            int itemInt = Integer.parseInt(item);
            normalTowerNameMap.put(itemInt, item);
        }

        int lstTowerNo = -1;
        String lstTowerNoDes = null;
        int tempStartTowerNo = -1;
        for (int i = 0; i < normalTowerNameList.size(); i++) {
            int item = normalTowerNameList.get(i);
            String itemDes = normalTowerNameMap.get(item);
            if (lstTowerNo < 0) {
                tempStartTowerNo = item;
                mResSb.append(itemDes);
            } else {
                if (item == lstTowerNo + 1) {
                    // 连续
                    if (i == normalTowerNameList.size() - 1) {
                        mResSb.append("_").append(itemDes);
                    }
                } else {
                    if (lstTowerNo == tempStartTowerNo) {
                        mResSb.append(",").append(itemDes);
                        tempStartTowerNo = item;
                    } else {
                        mResSb.append("_").append(lstTowerNoDes)
                                .append(",").append(itemDes);
                        tempStartTowerNo = item;
                    }
                }
            }
            lstTowerNo = item;
            lstTowerNoDes = itemDes;
        }

        for (String item : specialTowerNameList) {
            if (mResSb.length() == 0) {
                mResSb.append(item);
            } else {
                mResSb.append(",").append(item);
            }
        }
        return String.format("%s,%s", tempLineName, mResSb.toString());
    }

    @Test
    public void addition_isCorrect() {
        assertEquals(4, 2 + 2);
        for (int i = 0;i < 13;i++) {
            System.out.println("filter: " + filter());
        }
    }

    @Test
    public void short2ByteArray() {
        short[] rawArray = new short[]{
                30, 50,
                100, 101,
                201, 202, 203,
                301,
                401,
                501, 502,
        701, 702};

        for (short item : rawArray) {
            ByteBuffer buffer = ByteBuffer.allocate(2);
            buffer.putShort(item);
            byte[] byteArray = buffer.array();
            System.out.printf("%d:", item);
            for (byte b : byteArray) {
                System.out.printf("%02X", b);
            }
            System.out.println();
        }
    }

    // 每FILTER_PARENT_COUNT个点，取FILTER_CHILD_COUNT个点
    private static final int FILTER_CHILD_COUNT = 4;
    private static final int FILTER_PARENT_COUNT = 4;

    private static int sFilterParentCount = 0;
    private static int sFilterChildCount = 0;

    private static boolean filter() {
        boolean filter = true;
        if (sFilterChildCount < FILTER_CHILD_COUNT) {
            filter = false;
        }
        sFilterChildCount++;
        sFilterParentCount++;
        if (sFilterParentCount == FILTER_PARENT_COUNT) {
            sFilterChildCount = 0;
            sFilterParentCount = 0;
        }
        return filter;
    }
}