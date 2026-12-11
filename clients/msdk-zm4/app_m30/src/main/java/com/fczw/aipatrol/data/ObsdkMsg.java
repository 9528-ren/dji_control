package com.fczw.aipatrol.data;

import com.fczw.aipatrol.util.GsonUtil;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public class ObsdkMsg {

    /**
     * id : 123
     * type : 1
     * data : 缺陷种类
     * total : 1
     * offset : 1
     */

    private int id;
    private int type;
    private String data;
    private int total;
    private int offset;

    public int getId() {
        return id;
    }

    public void setId(int id) {
        this.id = id;
    }

    public int getType() {
        return type;
    }

    public void setType(int type) {
        this.type = type;
    }

    public String getData() {
        return data;
    }

    public void setData(String data) {
        this.data = data;
    }

    public int getTotal() {
        return total;
    }

    public void setTotal(int total) {
        this.total = total;
    }

    public int getOffset() {
        return offset;
    }

    public void setOffset(int offset) {
        this.offset = offset;
    }


    public static List<ObsdkMsg> getFixedMsgList(int id, int type, String content) {
        ObsdkMsg totalDataObsdkMsg = new ObsdkMsg();
        totalDataObsdkMsg.data = content;
        totalDataObsdkMsg.id = id;
        totalDataObsdkMsg.type = type;
        totalDataObsdkMsg.total = 1;
        totalDataObsdkMsg.offset = 1;
        List<ObsdkMsg> obsdkMsgList = new ArrayList<>();
        String s = GsonUtil.getJsonString(totalDataObsdkMsg);
        if (s.getBytes(StandardCharsets.UTF_8).length <= 100) {
            obsdkMsgList.add(totalDataObsdkMsg);
        } else {
            totalDataObsdkMsg.data = "";
            int emptyDataLength = GsonUtil.getJsonString(totalDataObsdkMsg)
                    .getBytes(StandardCharsets.UTF_8).length;
            int contentDataLength = content.getBytes(StandardCharsets.UTF_8).length;
            int startSubStringIndex = 0;
            int msgLength = emptyDataLength;
            for (int i = 0; i < content.length(); i++) {
                msgLength += String.valueOf(content.charAt(i)).getBytes(StandardCharsets.UTF_8).length;
                if (msgLength > 98) {
                    msgLength = emptyDataLength;
                    ObsdkMsg tmpDataObsdkMsg = new ObsdkMsg();
                    totalDataObsdkMsg.data = content.substring(startSubStringIndex, i + 1);
                    startSubStringIndex = i + 1;
                    totalDataObsdkMsg.id = id + obsdkMsgList.size();
                    totalDataObsdkMsg.type = type;
                    totalDataObsdkMsg.total = 1;
                    totalDataObsdkMsg.offset = 1 + obsdkMsgList.size();
                    obsdkMsgList.add(tmpDataObsdkMsg);
                } else if (i == content.length() - 1) {
                    ObsdkMsg tmpDataObsdkMsg = new ObsdkMsg();
                    totalDataObsdkMsg.data = content.substring(startSubStringIndex, i + 1);
                    totalDataObsdkMsg.id = id + obsdkMsgList.size();
                    totalDataObsdkMsg.type = type;
                    totalDataObsdkMsg.total = 1;
                    totalDataObsdkMsg.offset = 1 + obsdkMsgList.size();
                    obsdkMsgList.add(tmpDataObsdkMsg);
                }
            }
            for (ObsdkMsg obsdkMsg : obsdkMsgList) {
                obsdkMsg.setTotal(obsdkMsgList.size());
            }
        }
        return obsdkMsgList;
    }
}
