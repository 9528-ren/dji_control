package com.fczw.aipatrol.util;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Environment;

import com.tencent.mars.xlog.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

public class BitmapUtil {

    static String TAG = "BitmapUtil";

    public static void saveBitmap(Bitmap bitmap, String filePath, int quality) {
        if (bitmap == null) return;
        long startSaveTime = System.currentTimeMillis();
        FileOutputStream out = null;
        try {
            out = new FileOutputStream(filePath);
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out);
            out.flush();
            out.close();
        } catch (Exception e) {
            if (out != null) {
                try {
                    out.close();
                } catch (IOException ioException) {
                    ioException.printStackTrace();
                }
            }
            Log.e(TAG, ": 保存截图失败,耗时" + (System.currentTimeMillis() - startSaveTime) + "，路径" + filePath);
        }
    }

    public static Bitmap scaleBitmap(Bitmap origBitmap, int width, int height){
        return Bitmap.createScaledBitmap(origBitmap, width, height, true);
    }

    public static void saveBitmap(Bitmap bitmap, String filePath) {
        saveBitmap(bitmap, filePath, 100);
    }

    public static Bitmap readBitmap(String filePath) {
        return BitmapFactory.decodeFile(filePath);
    }

    public static void recycleBitmap(Bitmap bitmap) {
        if (bitmap != null && !bitmap.isRecycled()) {
            bitmap.recycle();
        }
    }


    public static long saveRecordBitmap(Bitmap bitmap) {
        long startTime = System.currentTimeMillis();
        saveBitmap(bitmap, recordPath + DateOrTimeFormatUtil.getDateAndSecondTmp(System.currentTimeMillis()) + ".JPG");
        recycleBitmap(bitmap);
        long saveTime = System.currentTimeMillis() - startTime;
        Log.i(TAG, "保存截图成功,耗时 " + saveTime);
        return saveTime;
    }

    private static String recordPath = "";

    public static void createRecordDir(boolean isPd) {
        if (isPd) {
            recordPath = Environment.getExternalStorageDirectory().getPath() + "/fczw/采集/配电/"
                    + DateOrTimeFormatUtil.getDateTmp(System.currentTimeMillis()) + "/";
        } else {
            recordPath = Environment.getExternalStorageDirectory().getPath() + "/fczw/采集/输电/"
                    + DateOrTimeFormatUtil.getDateTmp(System.currentTimeMillis()) + "/";
        }
        File file = new File(recordPath);
        if (!file.exists()) {
            file.mkdirs();
        }
    }

    public static final long getFrameCount() {
        File file = new File(recordPath);
        if (file.exists() && file.isDirectory()) {
            File[] files = file.listFiles();
            if (files != null) {
                return files.length;
            }
        }
        return 0;
    }
}
