package com.fczw.aipatrol.data;

public class VerifyCodeInfo {
    private String img_base64;
    private String chptcha_id;

    public VerifyCodeInfo() {}

    public String getImg_base64() {
        return img_base64;
    }

    public void setImg_base64(String img_base64) {
        this.img_base64 = img_base64;
    }

    public String getChptcha_id() {
        return chptcha_id;
    }

    public void setChptcha_id(String chptcha_id) {
        this.chptcha_id = chptcha_id;
    }
}
