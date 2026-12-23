package com.fczw.aipatrol.http;


import com.airia.drone.update.data.UpdateDataReq;
import com.airia.drone.update.data.UpdateDataResp;

import java.util.Map;

import io.reactivex.Observable;
import okhttp3.MultipartBody;
import okhttp3.RequestBody;
import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.GET;
import retrofit2.http.Header;
import retrofit2.http.Multipart;
import retrofit2.http.POST;
import retrofit2.http.Part;
import retrofit2.http.PartMap;
import retrofit2.http.Path;
import retrofit2.http.Query;
import retrofit2.http.Streaming;
import retrofit2.http.Url;

public interface UserApi {

    @POST("login")
    Call<ResponseBody> login(@Body RequestBody body);

    @GET("logout")
    Call<ResponseBody> logout(@Header("Authorization") String Authorization);

    @GET("captcha")
    Call<ResponseBody> getLoginVerifyCode();

    /**
     * 获取任务列表
     *
     * @param Authorization 鉴权
     * @param next_id
     * @param scene_id      场景Id
     * @return
     */
    @GET("tasks")
    Call<ResponseBody> getTaskInfoList(@Header("Authorization") String Authorization,
                                       @Query("next_id") int next_id, @Query("scene_id") int scene_id);

    @GET("media/{mediaID}")
    Call<ResponseBody> downloadTowerFile(@Header("Authorization") String Authorization,
                                         @Path("mediaID") String mediaID);

    @Multipart
    @POST("bucket/{bucket}/media")
    Call<ResponseBody> uploadFile(@Header("Authorization") String Authorization, @Part MultipartBody.Part pointFile, @Path("bucket") String bucket);

    @GET("workline")
    Call<ResponseBody> getWorkLine(@Header("Authorization") String Authorization);

    @GET("workline/{lineID}/towers")
    Call<ResponseBody> getNearbyTowers(@Header("Authorization") String Authorization,
                                       @Path("lineID") int lineID,
                                       @Query("lat") double latitude,
                                       @Query("lng") double longitude,
                                       @Query("radius") double radius);

    @POST("tasks/{taskNO}/files")
    Call<ResponseBody> reportTowerPointFileUploaded(@Header("Authorization") String Authorization,
                                                    @Path("taskNO") String taskNO, @Body RequestBody body);


    @POST("lines/{lineId}/towers/{towerId}")
    Call<ResponseBody> reportTowerPointFileUploaded(@Header("Authorization") String Authorization,
                                                    @Path("lineId") long lineId, @Path("towerId") long towerId, @Body RequestBody body);

    @POST("lines/{lineId}/towers")
    Call<ResponseBody> reportTowerPointFileUploaded(@Header("Authorization") String Authorization,
                                                    @Path("lineId") long lineId, @Body RequestBody body);

    @POST("tasks/active")
    Call<ResponseBody> activeTask(@Header("Authorization") String Authorization, @Body RequestBody body);

    @POST("tasks/finish")
    Call<ResponseBody> finishTask(@Header("Authorization") String Authorization, @Body RequestBody body);

    @POST("drones/trajectory")
    Call<ResponseBody> reportStatus(@Header("Authorization") String Authorization,
                                    @Body RequestBody body);

    /**
     * 上报巡检图片
     *
     * @param Authorization
     * @param taskNo
     * @param body
     * @return
     */
    @POST("tasks/{taskNO}/images")
    Call<ResponseBody> uploadTaskData(@Header("Authorization") String Authorization,
                                      @Path("taskNO") String taskNo, @Body RequestBody body);

    /**
     * 场景列表
     *
     * @return
     */
    @GET("scenes")
    Call<ResponseBody> scenes();

    /**
     * 线路列表
     *
     * @param Authorization
     * @param scene_id
     * @return
     */
    @GET("line/getLineList")
    Call<ResponseBody> lines(@Header("Authorization") String Authorization,
                             @Query("scene_id") int scene_id);

    /**
     * 创建线路
     *
     * @param Authorization
     * @param body
     * @return
     */
    @POST("lines")
    Call<ResponseBody> createLine(@Header("Authorization") String Authorization,
                                  @Body RequestBody body);

    /**
     * 创建线路杆塔
     *
     * @param Authorization
     * @param lineID
     * @param body
     * @return
     */
    @POST("lines/{lineID}/towers")
    Call<ResponseBody> createLineTower(@Header("Authorization") String Authorization,
                                       @Path("lineID") String lineID, @Body RequestBody body);

    /**
     * 更新线路杆塔
     *
     * @param Authorization
     * @param lineID
     * @param body
     * @return
     */
    @POST("lines/{lineID}/towers/{towerID}")
    Call<ResponseBody> updateLineTower(@Header("Authorization") String Authorization,
                                       @Path("lineID") String lineID, @Path("towerID") String towerID, @Body RequestBody body);

    /**
     * 创建任务
     *
     * @param Authorization
     * @param body
     * @return
     */
    @POST("tasks")
    Call<ResponseBody> createTask(@Header("Authorization") String Authorization,
                                  @Body RequestBody body);

    /*    */

    /**
     * 创建任务
     *
     * @param Authorization
     * @param body
     * @return
     *//*
    @POST("tasks/{taskNO}/towers")
    Call<ResponseBody> updateTask(@Header("Authorization") String Authorization, @Path("taskNO") String task_no,
                                  @Body RequestBody body);*/
    @POST("tower/finish")
    Call<ResponseBody> towerFinish(@Header("Authorization") String Authorization, @Body RequestBody body);


    /**
     * 无人机心跳
     *
     * @param Authorization
     * @param snNo
     * @return
     */
    @GET("drones/{snNo}/{model}/heartbeat")
    Call<ResponseBody> heartbeat(@Header("Authorization") String Authorization, @Path("snNo") String snNo, @Path("model") String model);

    /**
     * 上报无人机航迹
     *
     * @param Authorization
     * @param snNo
     * @param body
     * @return
     */
    @POST("drones/{snNo}/trajectory")
    Call<ResponseBody> reportStatus(@Header("Authorization") String Authorization, @Path("snNo") String snNo,
                                    @Body RequestBody body);


    /**
     * 下载文件
     */
    @GET
    Call<ResponseBody> downloadFile(@Url String url);

    @POST("upload/route_file")
    Call<ResponseBody> uploadRouteFile(@Header("Authorization") String Authorization, @Body RequestBody part);

    @Multipart
    @POST("upload/route_file")
    Call<ResponseBody> uploadRouteFile(@Header("Authorization") String Authorization, @Part MultipartBody.Part file, @PartMap Map<String, RequestBody> requestBodyMap);

    @POST("upload/image_check")
    Call<ResponseBody> uploadTaskImageCheck(@Header("Authorization") String Authorization,@Body RequestBody body);

    @Multipart
    @POST("upload/image")
    Call<ResponseBody> uploadTaskImage(@Header("Authorization") String Authorization, @Part MultipartBody.Part file, @PartMap Map<String, RequestBody> requestBodyMap);


    //检查版本更新
    @POST("app_release/version/check")
    Observable<UpdateDataResp> version_check(@Header("Authorization") String Authorization, @Body UpdateDataReq req);

    /**
     * 获取软件类别列表
     */
    @GET("api/v1/app/categories")
    Call<ResponseBody> getCategories(@Header("X-App-Key") String appKey,
                                     @Header("X-Timestamp") String timestamp,
                                     @Header("X-Signature") String signature);

    /**
     * 获取某类别最新版本
     */
    @GET("api/v1/app/categories/{code}/latest")
    Call<ResponseBody> getLatestVersion(@Header("X-App-Key") String appKey,
                                        @Header("X-Timestamp") String timestamp,
                                        @Header("X-Signature") String signature,
                                        @Path("code") String code);

    /**
     * 获取某类别版本列表（最新5个）
     */
    @GET("api/v1/app/categories/{code}/versions")
    Call<ResponseBody> getVersions(@Header("X-App-Key") String appKey,
                                   @Header("X-Timestamp") String timestamp,
                                   @Header("X-Signature") String signature,
                                   @Path("code") String code);

    /**
     * 通过带签名的下载链接下载软件包文件
     */
    @Streaming
    @GET
    Call<ResponseBody> downloadAppPackage(@Header("X-App-Key") String appKey,
                                          @Header("X-Timestamp") String timestamp,
                                          @Header("X-Signature") String signature,
                                          @Url String url);
}
