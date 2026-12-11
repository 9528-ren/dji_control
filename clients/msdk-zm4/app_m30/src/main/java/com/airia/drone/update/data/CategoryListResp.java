package com.airia.drone.update.data;

import com.google.gson.annotations.SerializedName;
import java.io.Serializable;
import java.util.List;

public class CategoryListResp implements Serializable {
    public int code;
    @SerializedName(value = "msg", alternate = {"message"})
    public String message;
    public List<CategoryBean> data;

    @Override
    public String toString() {
        return "CategoryListResp{" +
                "code=" + code +
                ", message='" + message + '\'' +
                ", data=" + data +
                '}';
    }
}
