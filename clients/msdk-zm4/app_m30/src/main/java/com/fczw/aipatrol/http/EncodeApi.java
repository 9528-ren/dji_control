package com.fczw.aipatrol.http;

import okhttp3.RequestBody;
import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.POST;

public interface EncodeApi {
    /**
     * H265 开始推流
     * @param part
     * @return
     */
    @POST("/maicro/video/app/on_publish")
    Call<ResponseBody> reportOnPublish(@Body RequestBody part);

    /**
     * H265 结束推流
     * @param part
     * @return
     */
    @POST("/maicro/video/app/on_unpublish")
    Call<ResponseBody> reportOnUnPublish(@Body RequestBody part);
}
