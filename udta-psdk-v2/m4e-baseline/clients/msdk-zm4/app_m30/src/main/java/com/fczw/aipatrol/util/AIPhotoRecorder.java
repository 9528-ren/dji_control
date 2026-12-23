package com.fczw.aipatrol.util;

import android.text.TextUtils;

import com.fczw.aipatrol.data.ShotPointPack;
import com.tencent.mars.xlog.Log;

import java.util.ArrayList;
import java.util.List;

public class AIPhotoRecorder {
    private static final String TAG = "Patrol@AIPhotoRecorder";
    public static List<ShotPointPack> shotPointPacks = new ArrayList<>();

    public static ShotPointPack buildNewData(String content) {
        Log.i(TAG, "buildNewData : " + shotPointPacks.size());
        ShotPointPack shotPointPack = new ShotPointPack();
        shotPointPack.ApreviewFile = content;
        shotPointPacks.add(shotPointPack);
        Log.i(TAG, "ai拍照操作初始化 赋值 " + content + "  " + shotPointPacks.size());
        return shotPointPack;
    }

    public static void writePhotoInfo(int mediaIndex, long fileSize, String timeString,
                                      int imageType, int dirNo, int fileNo, String previewPath) {
        Log.i(TAG, "writePhotoInfo : " + shotPointPacks.size());
        if (shotPointPacks.size() == 0) {
            return;
        }
        ShotPointPack tmp = shotPointPacks.get(0);
        if (tmp != null) {
            Log.i(TAG, "ai拍照更新详细信息之前  " + tmp.ApreviewFile);
            Log.i(TAG,
                    "ai拍照更新详细信息11 timeString:" + timeString + " \n " +
                            "fileSize:" + fileSize + " \n " +
                            "previewPath:" + previewPath + "\n" +
                            "dirNo:" + dirNo + "\n" +
                            "fileNo:" + fileNo + "\n" +
                            "recordTime:" + tmp.recordTime);
            tmp.fileSize = fileSize;
            tmp.timeCreated = 0;
            tmp.timeString = timeString;
            tmp.indexInDji = mediaIndex;
            tmp.imageType = imageType;
            tmp.dirNo = dirNo;
            tmp.fileNo = fileNo;
            tmp.recordTime = System.currentTimeMillis();
            if (!TextUtils.isEmpty(previewPath)) {
                tmp.ApreviewFile = previewPath;
            }
            if (tmp.recordTime == 0) {
                Log.i(TAG, "ai拍照更新详细信息之前  " + tmp.ApreviewFile);
                tmp.fileSize = fileSize;
                tmp.timeCreated = 0;
                tmp.timeString = timeString;
                tmp.indexInDji = mediaIndex;
                tmp.imageType = imageType;
                tmp.dirNo = dirNo;
                tmp.fileNo = fileNo;
                tmp.recordTime = System.currentTimeMillis();
                if (!TextUtils.isEmpty(previewPath)) {
                    tmp.ApreviewFile = previewPath;
                }
                Log.i(TAG, "ai拍照更新详细信息again recordTime:" + tmp.recordTime);
            }
            Log.i(TAG, timeString + "  " + tmp.recordTime + "  " + previewPath);
        } else {
            Log.i(TAG, "ai拍照更新详细信息22 tmp为null ");
        }
        shotPointPacks.remove(0);
        Log.i(TAG, "ai拍照更新详细信息33 此时size  " + shotPointPacks.size());
    }
}
