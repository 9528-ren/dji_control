package com.fczw.aipatrol.util;

import android.os.Environment;
import android.text.TextUtils;

import com.fczw.aipatrol.data.ShotPointPack;
import com.tencent.mars.xlog.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

public class MaicroTowerPointAndPhotoRecorder {
    private static final String TAG = "MTPAPRecorder";
    private static MaicroTowerPointAndPhotoRecorder instance = new MaicroTowerPointAndPhotoRecorder();
    private File recordFile;
    private BlockingQueue<ShotPointPack> shotPointDataPackQueue = new LinkedBlockingQueue<>();
    private long lineNumber;
    private final String SPILT_TAG = " &&: ";


    //取出队列头部元素，获取当前ShotPointPack对象；如果队列为空，则新建一个ShotPointPack加入队列中并取出来
    public ShotPointPack getCurrentShotPointPack() {
        ShotPointPack tmp = shotPointDataPackQueue.peek();
        if (tmp == null) {
            tmp = new ShotPointPack();
            shotPointDataPackQueue.offer(tmp);
        }
        return tmp;
    }

    private final String folderPath = Environment.getExternalStorageDirectory().getAbsolutePath() +
            "/fczw/PhotoRecord/";

    private MaicroTowerPointAndPhotoRecorder() {
    }

    public static MaicroTowerPointAndPhotoRecorder getInstance() {
        return instance;
    }

    private boolean appendToFile(String content) {
        FileOutputStream fileOutputStream = null;
        try {
            fileOutputStream = new FileOutputStream(recordFile);
            fileOutputStream.write((content + "\n").getBytes("UTF-8"));
            fileOutputStream.flush();
            fileOutputStream.close();
            return true;
        } catch (IOException e) {
            e.printStackTrace();
        } finally {
            try {
                if (fileOutputStream != null) {
                    fileOutputStream.close();
                }
            } catch (IOException e) {
                e.printStackTrace();
            }
        }
        return false;
    }

    public static void writePhotoInfo(int mediaIndex, long fileSize, long timeCreated) {
        ShotPointPack tmp = instance.getCurrentShotPointPack();
        tmp.fileSize = fileSize;
        tmp.timeCreated = timeCreated;
        tmp.indexInDji = mediaIndex;
        tmp.recordTime = System.currentTimeMillis();
        Log.i(TAG, "writePhotoInfo :" + tmp);
        instance.shotPointDataPackQueue.poll();
    }


    /**
     * 完善照片信息：取出队列头部元素，完善照片信息，将该元素移除队列
     *
     * @param mediaIndex
     * @param fileSize
     * @param timeString
     * @param imageType
     * @param dirNo
     * @param fileNo
     */
    public static void writePhotoInfo(int mediaIndex, long fileSize, String timeString,
                                      int imageType, int dirNo, int fileNo) {
        ShotPointPack tmp = instance.getCurrentShotPointPack();
        if (tmp.shootTime < 1 || (tmp.shootTime < System.currentTimeMillis() && System.currentTimeMillis() - tmp.shootTime < 8_000)) {
            tmp.fileSize = fileSize;
            tmp.timeCreated = 0;
            tmp.timeString = timeString;
            tmp.indexInDji = mediaIndex;
            tmp.imageType = imageType;
            tmp.dirNo = dirNo;
            tmp.fileNo = fileNo;
            tmp.recordTime = System.currentTimeMillis();
            Log.i(TAG, "writePhotoInfo:" + tmp);
            instance.shotPointDataPackQueue.poll();
        } else {
            Log.i(TAG, "writePhotoInfo fail 时间不匹配，剔除" + instance.shotPointDataPackQueue.poll());
            writePhotoInfo(mediaIndex, fileSize, timeString, imageType, dirNo, fileNo);
        }
    }

    /**
     * 记录照片截图，并在必要时创建新的pack
     * 这里需要注意的是，可能会有连续preview才有第一个的PhotoInfo回调（单点多拍）
     *
     * @param previewFilePath
     * @return
     */
    public static ShotPointPack writePreview(String previewFilePath) {
        ShotPointPack tmp = instance.getCurrentShotPointPack();
        if (TextUtils.isEmpty(tmp.ApreviewFile)) {
            tmp.ApreviewFile = previewFilePath;
            tmp.shootTime = System.currentTimeMillis();
        } else {
            ShotPointPack tmp1 = new ShotPointPack();
            tmp1.ApreviewFile = previewFilePath;
            tmp.shootTime = System.currentTimeMillis();
            instance.shotPointDataPackQueue.offer(tmp1);
        }
        Log.i(TAG, "writePreview :" + tmp);
        return tmp;
    }

    public static boolean init() {
        File parentFolder = new File(instance.folderPath);
        if (!parentFolder.exists()) {
            boolean b = parentFolder.mkdirs();
            if (!b) {
                Log.e(TAG, "init: create folder path fail ,path= " + instance.folderPath);
                return false;
            }
        }
        instance.recordFile = new File(instance.folderPath +
                DateOrTimeFormatUtil.getDateAndSecondTmp(System.currentTimeMillis()) + ".txt");
        if (!instance.recordFile.exists()) {
            boolean b = false;
            try {
                b = instance.recordFile.createNewFile();
            } catch (IOException e) {
                e.printStackTrace();
            }
            if (b) {
                Log.e(TAG, "init: create file  fail ,path= " + instance.recordFile.getAbsolutePath());
                return false;
            }
        } else {


        }
        return true;
    }


}
