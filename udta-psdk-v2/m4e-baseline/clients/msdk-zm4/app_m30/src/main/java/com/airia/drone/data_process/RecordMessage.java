package com.airia.drone.data_process;

import android.os.Environment;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;

import rx.Observable;
import rx.schedulers.Schedulers;

public class RecordMessage {

    //向指定文件追加信息
    private static String TIME, TIME_AI;

    private static void writeContentToFile(String filePath, String content, boolean append) {
        Observable.create((Observable.OnSubscribe<Integer>) subscriber -> {
                    subscriber.onNext(1);
                    subscriber.onCompleted();
                }).observeOn(Schedulers.io())
                .subscribeOn(Schedulers.io())
                .subscribe(integer -> {
                    File file = new File(filePath);
                    try {
                        File parentFile = file.getParentFile();
                        if (!parentFile.exists()) {
                            parentFile.mkdirs();
                        }
                        if (!file.exists()) {
                            file.createNewFile();
                        }
                        FileWriter writer = new FileWriter(file, append);
                        writer.append(content);
                        writer.flush();
                        writer.close();
                    } catch (IOException e) {
                        e.printStackTrace();
                    }
                });

    }

    private static String TEXT_NAME = "", TEXT_NAME_AI = "";
    private static final SimpleDateFormat SDF = new SimpleDateFormat("yyyy-MM-dd");
    private static final SimpleDateFormat SDF_DETAIL = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS");
    private static Date date, date_AI;

    public static void recordBasicMessageLog(String content) {
        if (!DataConfiguration.need_to_collect) {
            return;
        }
        date = new Date();
        TEXT_NAME = SDF.format(date) + ".csv";
        TIME = SDF_DETAIL.format(date);
        if(!new File(Environment.getExternalStorageDirectory().getAbsolutePath()
                + "/fczw/recordLog/" + TEXT_NAME).exists()){
            writeContentToFile(Environment.getExternalStorageDirectory().getAbsolutePath() + "/fczw/recordLog/" + TEXT_NAME,
                    " 时间,左摇杆H,左摇杆V,右摇杆H,右摇杆V,云台俯仰,云台偏航,云台相对偏航,机头偏航,焦距,视角" + "\n",
                    true);
        }
        writeContentToFile(Environment.getExternalStorageDirectory().getAbsolutePath()
                        + "/fczw/recordLog/" + TEXT_NAME,
                " " + TIME + "," + content + "\n",
                true);
    }

    public static void recordidentifyResultLog(String content) {
        if (!DataConfiguration.need_to_collect) {
            return;
        }
        date_AI = new Date();
        TEXT_NAME_AI = SDF.format(date_AI) + "_result.csv";
        TIME_AI = SDF_DETAIL.format(date_AI);
        if(!new File(Environment.getExternalStorageDirectory().getAbsolutePath() + "/fczw/recordLog/" + TEXT_NAME_AI).exists()){
            writeContentToFile(Environment.getExternalStorageDirectory().getAbsolutePath() + "/fczw/recordLog/" + TEXT_NAME_AI,
                    " 时间,x1,y1,x2,y2,宽,高,score,label"  + "\n",
                    true);
        }
        //开头加空格使得时间显示完全
        writeContentToFile(Environment.getExternalStorageDirectory().getAbsolutePath() + "/fczw/recordLog/" + TEXT_NAME_AI,
                " " + TIME_AI + "," + content + "\n",
                true);
    }
}
