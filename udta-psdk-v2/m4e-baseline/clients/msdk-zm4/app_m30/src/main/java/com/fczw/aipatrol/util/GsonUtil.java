package com.fczw.aipatrol.util;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.tencent.mars.xlog.Log;

import java.io.FileWriter;
import java.io.IOException;
import java.lang.reflect.Type;


public class GsonUtil {

    private static Gson gson = new GsonBuilder().create();
    private static Gson prettyGson =
            new GsonBuilder()
                    .setPrettyPrinting()
                    .serializeNulls()
                    .create();

    public static String getJsonString(Object object) {
        try {
            return gson.toJson(object);
        } catch (Exception e) {
            Log.printErrStackTrace("Gson", e, "转化json失败");
            return "JsonError";
        }
    }


    public static <T> T fromJson(String json, Class<T> tClass) {
        return gson.fromJson(json, tClass);
    }

    /**
     * GsonUtil.fromJson(jsonArrayString,
     * new TypeToken<List<String>>() {}.getType());
     *
     * @param json
     * @param tClass
     * @param <T>
     * @return
     */
    public static <T> T fromJson(String json, Type tClass) {
        return gson.fromJson(json, tClass);
    }

    public static String toPrettyFormat(Object jsonObject) {
        return prettyGson.toJson(jsonObject);
    }

    public static void writeObject2File(String outFilename, Object data) {
        Log.i("GsonUtil", "writeObject2File :" + outFilename);
        try (FileWriter writer = new FileWriter(outFilename)) {
            prettyGson.toJson(data, writer);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }
}
