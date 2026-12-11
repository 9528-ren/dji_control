package com.fczw.aipatrol.util;

import android.os.Environment;
import android.os.StatFs;

public class StorageUtil {

    /**
     * 获取设备剩余空间（以GB为单位，并保留两位小数）
     *
     * @return 剩余空间（GB）
     */
    public static double getAvailableStorageSpaceInGB() {
        String path = Environment.getExternalStorageDirectory().getPath();
        StatFs statFs = new StatFs(path);
        long availableBlocks = statFs.getAvailableBlocksLong();
        long blockSize = statFs.getBlockSizeLong();

        // 转换为字节
        long availableBytes = availableBlocks * blockSize;

        // 转换为GB（注意1GB = 1024^3 字节）
        double availableGB = availableBytes / (1024.0 * 1024.0 * 1024.0);

//        // 保留两位小数
//        String formattedGB = String.format("%.2f", availableGB);

        return availableGB;
    }

}