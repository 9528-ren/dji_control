package com.fczw.aipatrol.util;

import android.util.Log;

import androidx.exifinterface.media.ExifInterface;

import com.airia.drone.application.App;
import com.airia.photo.PRT;

import java.io.IOException;

/**
 * @ClassName JPGExifUtil
 * @Description JPG照片添加属性
 * @Date 2024/10/12 15:39
 */
public class JPGExifUtil {

    //TAG必须是ExifInterface内部定义的
    public static void saveExif(String photoPath,String tag,String value) throws IOException {
        ExifInterface exif = new ExifInterface(photoPath);
        exif.setAttribute(tag, value);
        exif.saveAttributes();
    }

     /*       PRT.initLib();
    boolean initCompress = PRT.getInstance().initCompress(FileUtil.copyAssertLic(App.getInstance().getApplication()), 4) == 0;
    String result = PRT.getInstance().doRz("sdcard/1.jpg", "sdcard/2.maicro");
        Log.i(TAG, "result=" + result + ",initCompress=" + initCompress);

      */
}
