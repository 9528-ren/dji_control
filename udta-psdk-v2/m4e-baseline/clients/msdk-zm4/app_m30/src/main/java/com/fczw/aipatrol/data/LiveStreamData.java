package com.fczw.aipatrol.data;

import com.airia.drone.application.App;
import com.fczw.aipatrol.util.FileUtil;
import com.fczw.aipatrol.util.GsonUtil;

import java.io.File;
import java.io.Serializable;

public class LiveStreamData implements Serializable {
    public static final String streamConfigPath =
            App.getInstance().getApplication().getCacheDir() + "/config/streamConfig.txt";
    /**
     * GB28181是否打开
     */
    private boolean enableGb28181;
    /**
     * SIP服务器地址
     */
    private String sipIpAddress;
    /**
     * SIP服务器端口
     */
    private String sipPort;
    /**
     * SIP服务器ID
     */
    private String sipId;
    /**
     * SIP用户认证ID
     */
    private String sipUserAuthId;
    /**
     * SIP用户认证密码
     */
    private String sipUserAuth;
    /**
     * SIP本地端口
     */
    private String sipLocalPort;
    /**
     * 视频通道一编码ID
     */
    private String channel1Id;
    /**
     * 视频通道二编码ID
     */
    private String channel2Id;
    /**
     * 是否将RTMP推流开关打开
     */
    private boolean enableRtmp;
    /**
     * h264RTMP地址
     */
    private String h264RtmpLink;
    /**
     * h265RTMP地址
     */
    private String h265RtmpLink;
    private String h264RtmpParam;
    private String h265RtmpParam;
    /**
     * h264码率
     */
    private String h264BiteRate;
    /**
     * h265码率
     */
    private String h265BiteRate;
    /**
     * 视频流宽度
     */
    private int videoWidth;
    /**
     * 视频流高度
     */
    private int videoHeight;
    /**
     * 视频类型  “video/avc”  “video/hevc”
     */
    private String mimeType;
    /**
     * 视频尺寸下拉列表Index
     */
    private int liveVideoChosenId;
    /**
     * h265开启/停止推流时发送信令的地址
     */
    private String publishLink;
    /**
     * 是否是本地主动推流
     */
    private boolean isInitiative;

    public static LiveStreamData getDefault() {
        //默认外网
        String data = "{\"enableGb28181\":false,\"enableRtmp\":false,\"h264BiteRate\":\"2000\",\"h264RtmpLink\":\"47.122.5.188:1935\",\"h265BiteRate\":\"1000\",\"h265RtmpLink\":\"47.122.5.188:1935\",\"liveVideoChosenId\":0,\"mimeType\":\"video/avc\",\"publishLink\":\"maicro-vc.nat300.top\",\"videoHeight\":1080,\"videoWidth\":1920,\"isInitiative\":false}";
        //60.216.51.122
        //String data = "{\"enableGb28181\":false,\"enableRtmp\":false,\"h264BiteRate\":\"8000\",\"h264RtmpLink\":\"a654c7c123660d65.natapp.cc:42006\",\"h265BiteRate\":\"2000\",\"h265RtmpLink\":\"60.216.51.122:244\",\"liveVideoChosenId\":0,\"mimeType\":\"video/hevc\",\"publishLink\":\"60.216.51.122:245\",\"videoHeight\":1080,\"videoWidth\":1920,"isInitiative":false}";
        //172.10.40.69
//        String data = "{\"enableGb28181\":false,\"enableRtmp\":false,\"h264BiteRate\":\"8000\",\"h264RtmpLink\":\"172.10.40.63:1935\",\"h265BiteRate\":\"2000\",\"h265RtmpLink\":\"172.10.40.69:1935\",\"liveVideoChosenId\":0,\"mimeType\":\"video/hevc\",\"publishLink\":\"172.10.40.69:9001\",\"videoHeight\":1080,\"videoWidth\":1920,"isInitiative":false}";

        return GsonUtil.fromJson(data, LiveStreamData.class);
    }

    public static LiveStreamData readStreamFileData() {
        String result = FileUtil.readContentFromFile(new File(streamConfigPath));
        if ("".equals(result)) {
            return getDefault();
        }
        return GsonUtil.fromJson(result, LiveStreamData.class);
    }

    public static boolean writeStreamFile(LiveStreamData liveStreamData) {
        return FileUtil.writeToFileWithCreateDir(streamConfigPath, GsonUtil.getJsonString(liveStreamData));
    }

    @Override
    public String toString() {
        return "LiveStreamData{" +
                "enableGb28181=" + enableGb28181 +
                ", sipIpAddress='" + sipIpAddress + '\'' +
                ", sipPort='" + sipPort + '\'' +
                ", sipId='" + sipId + '\'' +
                ", sipUserAuthId='" + sipUserAuthId + '\'' +
                ", sipUserAuth='" + sipUserAuth + '\'' +
                ", sipLocalPort='" + sipLocalPort + '\'' +
                ", channel1Id='" + channel1Id + '\'' +
                ", channel2Id='" + channel2Id + '\'' +
                ", enableRtmp=" + enableRtmp +
                ", h264RtmpLink='" + h264RtmpLink + '\'' +
                ", h265RtmpLink='" + h265RtmpLink + '\'' +
                ", h264RtmpParam='" + h264RtmpParam + '\'' +
                ", h265RtmpParam='" + h265RtmpParam + '\'' +
                ", h264BiteRate='" + h264BiteRate + '\'' +
                ", h265BiteRate='" + h265BiteRate + '\'' +
                ", videoWidth=" + videoWidth +
                ", videoHeight=" + videoHeight +
                ", mimeType='" + mimeType + '\'' +
                ", liveVideoChosenId=" + liveVideoChosenId +
                ", publishLink='" + publishLink + '\'' +
                ", isInitiative=" + isInitiative +
                '}';
    }

    public String getH264RtmpParam() {
        return h264RtmpParam;
    }

    public void setH264RtmpParam(String h264RtmpParam) {
        this.h264RtmpParam = h264RtmpParam;
    }

    public String getH265RtmpParam() {
        return h265RtmpParam;
    }

    public void setH265RtmpParam(String h265RtmpParam) {
        this.h265RtmpParam = h265RtmpParam;
    }

    public String getH264BiteRate() {
        return h264BiteRate;
    }

    public void setH264BiteRate(String h264BiteRate) {
        this.h264BiteRate = h264BiteRate;
    }

    public String getH265BiteRate() {
        return h265BiteRate;
    }

    public void setH265BiteRate(String h265BiteRate) {
        this.h265BiteRate = h265BiteRate;
    }

    public String getH264RtmpLink() {
        return h264RtmpLink;
    }

    public void setH264RtmpLink(String h264RtmpLink) {
        this.h264RtmpLink = h264RtmpLink;
    }

    public String getH265RtmpLink() {
        return h265RtmpLink;
    }

    public void setH265RtmpLink(String h265RtmpLink) {
        this.h265RtmpLink = h265RtmpLink;
    }

    public boolean isEnableGb28181() {
        return enableGb28181;
    }

    public void setEnableGb28181(boolean enableGb28181) {
        this.enableGb28181 = enableGb28181;
    }

    public boolean isEnableRtmp() {
        return enableRtmp;
    }

    public void setEnableRtmp(boolean enableRtmp) {
        this.enableRtmp = enableRtmp;
    }

    public String getPublishLink() {
        return publishLink;
    }

    public void setPublishLink(String publishLink) {
        this.publishLink = publishLink;
    }

    public int getLiveVideoChosenId() {
        return liveVideoChosenId;
    }

    public void setLiveVideoChosenId(int liveVideoChosenId) {
        this.liveVideoChosenId = liveVideoChosenId;
    }

    public String getSipIpAddress() {
        return sipIpAddress;
    }

    public void setSipIpAddress(String sipIpAddress) {
        this.sipIpAddress = sipIpAddress;
    }

    public String getSipPort() {
        return sipPort;
    }

    public void setSipPort(String sipPort) {
        this.sipPort = sipPort;
    }

    public String getSipId() {
        return sipId;
    }

    public void setSipId(String sipId) {
        this.sipId = sipId;
    }

    public String getSipUserAuthId() {
        return sipUserAuthId;
    }

    public void setSipUserAuthId(String sipUserAuthId) {
        this.sipUserAuthId = sipUserAuthId;
    }

    public String getSipUserAuth() {
        return sipUserAuth;
    }

    public void setSipUserAuth(String sipUserAuth) {
        this.sipUserAuth = sipUserAuth;
    }

    public String getSipLocalPort() {
        return sipLocalPort;
    }

    public void setSipLocalPort(String sipLocalPort) {
        this.sipLocalPort = sipLocalPort;
    }

    public String getChannel1Id() {
        return channel1Id;
    }

    public void setChannel1Id(String channel1Id) {
        this.channel1Id = channel1Id;
    }

    public String getChannel2Id() {
        return channel2Id;
    }

    public void setChannel2Id(String channel2Id) {
        this.channel2Id = channel2Id;
    }

    public int getVideoWidth() {
        return videoWidth;
    }

    public void setVideoWidth(int videoWidth) {
        this.videoWidth = videoWidth;
    }

    public int getVideoHeight() {
        return videoHeight;
    }

    public void setVideoHeight(int videoHeight) {
        this.videoHeight = videoHeight;
    }

    public String getMimeType() {
        return mimeType;
    }

    public void setMimeType(String mimeType) {
        this.mimeType = mimeType;
    }

    public boolean isInitiative() {
        return isInitiative;
    }

    public void setInitiative(boolean initiative) {
        isInitiative = initiative;
    }
}
