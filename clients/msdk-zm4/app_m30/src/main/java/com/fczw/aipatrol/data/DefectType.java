package com.fczw.aipatrol.data;

import java.util.ArrayList;
import java.util.List;

public enum DefectType {
    UNKNOWN(0, "未知"),
    XIAO_DING_QUE_XIAO_ZI(1, "销钉缺销子"),
    FANG_ZHEN_CHUI_PO_SUN(2, "防震锤破损"),
    FANG_ZHEN_CHUI_HUA_YI(3, "防震锤滑移"),
    JUE_YUAN_ZI_ZI_BAO(4, "绝缘子自爆"),
    NIAO_CHAO(5, "鸟巢"),
    TONG_DAO(6, "通道"),
    XIAN_JIA_SHENG_XIU(7, "线夹生锈"),
    XIAN_JIA_WAI_XIE(8, "线夹歪斜"),
    XIAN_JIA_QUE_DIAN_PIAN(9, "线夹缺垫片"),
    JUE_YUAN_ZI_WU_HUI(10, "绝缘子污秽");

    private static List<DefectType> totalDefectTypes = new ArrayList<>();

    public static List<DefectType> getTotalDefectTypes() {
        if (totalDefectTypes.isEmpty()) {
            totalDefectTypes.add(XIAO_DING_QUE_XIAO_ZI);
            totalDefectTypes.add(FANG_ZHEN_CHUI_PO_SUN);
            totalDefectTypes.add(FANG_ZHEN_CHUI_HUA_YI);
            totalDefectTypes.add(JUE_YUAN_ZI_ZI_BAO);
            totalDefectTypes.add(NIAO_CHAO);
            totalDefectTypes.add(TONG_DAO);
            totalDefectTypes.add(XIAN_JIA_SHENG_XIU);
            totalDefectTypes.add(XIAN_JIA_WAI_XIE);
            totalDefectTypes.add(XIAN_JIA_QUE_DIAN_PIAN);
            totalDefectTypes.add(JUE_YUAN_ZI_WU_HUI);
        }
        return totalDefectTypes;
    }

    public static String[] getTotalDefectTypeNameArray() {
        String[] typeNames = new String[getTotalDefectTypes().size()];
        for (int i = 0; i < getTotalDefectTypes().size(); i++) {
            typeNames[i] = getTotalDefectTypes().get(i).name;
        }
        return typeNames;
    }

    public static DefectType getDefectType(String name) {
        if (name == null) {
            return UNKNOWN;
        }
        for (int i = 0; i < getTotalDefectTypes().size(); i++) {
            if (totalDefectTypes.get(i).name.equals(name)) {
                return totalDefectTypes.get(i);
            }
        }
        return UNKNOWN;
    }

    public int label;
    public String name;

    private DefectType(int label, String name) {
        this.label = label;
        this.name = name;
    }
}
