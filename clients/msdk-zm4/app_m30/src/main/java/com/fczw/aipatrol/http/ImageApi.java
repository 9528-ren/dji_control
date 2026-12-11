package com.fczw.aipatrol.http;

import okhttp3.RequestBody;
import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.POST;

public interface ImageApi {

    @POST("images/upload")
    Call<ResponseBody> uploadFile(@Body RequestBody part);
}
