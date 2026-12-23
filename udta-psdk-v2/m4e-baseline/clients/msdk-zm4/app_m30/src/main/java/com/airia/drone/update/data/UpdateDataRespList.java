package com.airia.drone.update.data;

import com.google.gson.annotations.SerializedName;

import java.io.Serializable;
import java.util.List;

public class UpdateDataRespList implements Serializable {
    public int code;
    public boolean err;
    @SerializedName(value = "msg", alternate = {"message"})
    public String msg;
    public String req_id;
    public List<UpdateDataResp.UpdateDetail> data;
}