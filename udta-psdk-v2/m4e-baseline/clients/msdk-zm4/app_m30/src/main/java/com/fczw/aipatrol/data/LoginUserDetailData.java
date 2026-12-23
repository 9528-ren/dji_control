package com.fczw.aipatrol.data;

public class LoginUserDetailData {
    public String phone;
    public String account;

    public String email;
    public String name;
    private String ps;

    public Integer status;
    public String token;

    public Integer userLevel;
    public Integer deviceStatus;
    public String deviceStatusInfo;

    public String department;
    public String company;
    public Long authorizeStartTime;
    public Long authorizeEndTime;

    public String photoInBase64;

    /**
     * 场景ID: 1 - 输电   2 - 配电  3 - 基建
     */
    public int sceneId;

    public String sceneName;

    public LoginUserDetailData() {
    }

    public String getP() {
        return ps;
    }

    public int getSceneId() {
        return sceneId;
    }

    public String getSceneName() {
        return sceneName;
    }

    public LoginUserDetailData(String account, String password, String name,
                               String company, Long authorizeEndTime, String token, int sceneId, String sceneName) {
        this.account = account;
        this.ps = password;
        this.name = name;
        this.company = company;
        this.authorizeEndTime = authorizeEndTime;
        this.token = token;
        this.sceneId = sceneId;
        this.sceneName = sceneName;
    }
}
