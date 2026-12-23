package com.fczw.aipatrol.util;

import android.content.Context;
import android.content.res.AssetManager;
import android.os.storage.StorageManager;
import android.text.TextUtils;

import com.airia.drone.payload.util.PlUtil;
import com.fczw.aipatrol.data.ImageFolderData;
import com.tencent.mars.xlog.Log;

import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.io.FileFilter;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Array;
import java.lang.reflect.Method;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Locale;

public class FileUtil {
    public static final String TAG = "FileUtil";

    public static String getMD5(File file) {
        byte[] buffer = new byte[8192];
        byte[] desc = new byte[16];
        try (InputStream ins = new FileInputStream(file)) {
            MessageDigest md5 = MessageDigest.getInstance("MD5");
            int len;
            while ((len = ins.read(buffer)) != -1) {
                md5.update(buffer, 0, len);
            }
            byte[] source = md5.digest();
            System.arraycopy(source, 0, desc, 0, desc.length);
        } catch (Exception e) {
            Log.e(TAG, e.getMessage());
        }
        return PlUtil.bytesToHexString(desc);
    }

    public static boolean isValidFolder(String path) {
        File localDir = new File(path);
        if (!localDir.exists() || !localDir.isDirectory()) {
            return false;
        }
        File[] files = localDir.listFiles();
        if (files == null || files.length == 0) {
            return false;
        }
        return true;
    }

    public static void deletePath(String path) {
        Log.e(TAG, "清理数据目录：" + path);
        File localDir = new File(path);
        if (!localDir.exists()) {
            return;
        }
        if (localDir.isFile()) {
            Log.e(TAG, "删除" + path + (localDir.delete() ? " 成功" : " 失败"));
            return;
        }
        for (File file : localDir.listFiles()) {
            if (file.isFile()) {
                System.out.println(file.delete());
                Log.e(TAG, "删除" + file.getAbsolutePath() + (localDir.delete() ? " 成功" : " 失败"));
            } else if (file.isDirectory()) {
                deletePath(file.getAbsolutePath());
            }
        }
        Log.e(TAG, "删除" + path + (localDir.delete() ? " 成功" : " 失败"));
    }


    public static boolean CopyAssetsAiLib(@NotNull Context context, @NotNull String assetFileName, @NotNull String newFileName) {
        byte[] data = readAssets(context, assetFileName);
        assert data != null;
        {
            File file = new File(newFileName);
            if (file.exists()) {
                byte[] newFileData = readDataFromFile(newFileName);
                assert newFileData != null;
                if (checkMd5(data, newFileData)) {
                    android.util.Log.d("Util", "Check md5 success");
                    return true;
                }
                android.util.Log.d("Util", "Check md5 failed");
            }
        }

        FileOutputStream fileOutputStream;
        try {
            String directory = newFileName.substring(0, newFileName.lastIndexOf("/"));
            File file = new File(directory);
            if (!file.exists() && !file.mkdirs()) {
                return false;
            }
            fileOutputStream = new FileOutputStream(newFileName);
            fileOutputStream.write(data);
            fileOutputStream.flush();
            fileOutputStream.close();
            return true;
        } catch (IOException e) {
            e.printStackTrace();
            return false;
        }
    }

    public static boolean checkMd5(@NotNull byte[] a, @NotNull byte[] b) {
        if (a.length != b.length) {
            return false;
        }
        try {
            MessageDigest md5 = MessageDigest.getInstance("MD5");
            md5.update(a);
            byte[] aMd5 = md5.digest();
            md5.reset();
            md5.update(b);
            byte[] bMd5 = md5.digest();
            return Arrays.equals(aMd5, bMd5);
        } catch (NoSuchAlgorithmException e) {
            e.printStackTrace();
            return false;
        }
    }

    public static byte[] readDataFromFile(@NotNull String dataFileName) {
        File file = new File(dataFileName);
        if (!file.exists()) {
            return null;
        }
        try {
            FileInputStream inputStream = new FileInputStream(dataFileName);
            byte[] fileData = new byte[inputStream.available()];
            inputStream.read(fileData);
            inputStream.close();
            return fileData;
        } catch (IOException e) {
            e.printStackTrace();
            return null;
        }
    }

    /**
     * Converts a short value to a byte array.
     *
     * @param value The short value to convert.
     * @return A byte array representing the short value.
     */
    public static byte[] shortToBytes(short value) {
        return new byte[]{
                (byte) ((value >> 8) & 0xFF),
                (byte) (value & 0xFF)
        };
    }

    public static short byteArrayToShort(byte[] bytes) {
        if (bytes.length != 2) {
            throw new IllegalArgumentException("Byte array must have length of 2");
        }
        short result = (short) ((bytes[0] << 8) | (bytes[1] & 0xFF));
        return result;
    }

    public static int binaryBytesToDecimal(byte[] bytes) {
        int decimalValue = 0;
        for (byte i : bytes) {
            decimalValue = decimalValue << 8 | (i & 0xFF);
        }
        return decimalValue;
    }



    /**
     * 通过反射调用获取内置存储和外置sd卡根路径(通用)
     *
     * @param mContext    上下文
     * @param is_removale 是否可移除，false返回内部存储路径，true返回外置SD卡路径
     * @return SD卡路径根目录，末尾无'/'
     */
    public static String getStoragePath(Context mContext, boolean is_removale) {
        String path = "";
        //使用getSystemService(String)检索一个StorageManager用于访问系统存储功能。
        StorageManager mStorageManager = (StorageManager) mContext.getSystemService(Context.STORAGE_SERVICE);
        Class<?> storageVolumeClazz = null;
        try {
            storageVolumeClazz = Class.forName("android.os.storage.StorageVolume");
            Method getVolumeList = mStorageManager.getClass().getMethod("getVolumeList");
            Method getPath = storageVolumeClazz.getMethod("getPath");
            Method isRemovable = storageVolumeClazz.getMethod("isRemovable");
            Object result = getVolumeList.invoke(mStorageManager);

            for (int i = 0; i < Array.getLength(result); i++) {
                Object storageVolumeElement = Array.get(result, i);
                path = (String) getPath.invoke(storageVolumeElement);
                boolean removable = (Boolean) isRemovable.invoke(storageVolumeElement);
                if (is_removale == removable) {
                    return path;
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return path;
    }

    public static void sortFilesByName(File[] imgArray) {
        if (imgArray != null && imgArray.length > 1) {
            try {
                Arrays.sort(imgArray, (o1, o2) -> {
                    long diff = o1.getName().compareTo(o2.getName());
                    if (diff > 0) {
                        return 1;
                    } else if (diff == 0) {
                        return 0;
                    } else {
                        return -1;
                    }
                });
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }

    public static void printLongText(String TAG, String content) {
        int lineMaxCount = 2000;
        int length = content.length();
        if (length > lineMaxCount) {
            int line = length / lineMaxCount + 1;
            for (int i = 0; i < line; i++) {
                Log.i(TAG, "\n   " + content.substring(lineMaxCount * i, Math.min(lineMaxCount * (i + 1), length)));
            }
        } else {
            Log.i(TAG, content);
        }
    }

    public static String readContentFromFile(File file) {
        if (!file.exists() || file.isDirectory()) {
            return "";
        }
        FileInputStream fileInputStream = null;
        try {
            fileInputStream
                    = new FileInputStream(file);
            byte[] bytes = new byte[fileInputStream.available()];
            fileInputStream.read(bytes);
            return new String(bytes);
        } catch (IOException e) {
            e.printStackTrace();
        } finally {
            if (fileInputStream != null) {
                try {
                    fileInputStream.close();
                } catch (IOException e) {
                    e.printStackTrace();
                }
            }
        }
        return "";
    }

    public static void createDir(String folderPath) {
        try {
            File file = new File(folderPath);
            if (!file.exists()) {
                if (file.mkdirs()) {
                    Log.i("FCZW_FILE", "创建目录成功" + folderPath);
                } else {
                    Log.i("FCZW_FILE", "创建目录失败" + folderPath);
                    try {
                        File parent = file.getCanonicalFile().getParentFile();
                        Log.i("FCZW_FILE", "创建目录失败" + folderPath + " 父级存在=" + parent.exists());
                    } catch (IOException e) {
                        e.printStackTrace();
                    }
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public static byte[] readAssets(Context context, String assetFileName) {
        if (context == null) {
            return null;
        }
        try {
            InputStream inputStream = context.getAssets().open(assetFileName);
            byte[] modelbytes = new byte[inputStream.available()];
            int ret = inputStream.read(modelbytes);
            inputStream.close();
            return modelbytes;
        } catch (IOException e) {
            e.printStackTrace();
            return null;
        }
    }

    public static boolean writeToFileWithCreateDir(String path, String content) {
        if (content == null || path == null) {
            return false;
        }
        FileOutputStream fileOutputStream = null;
        try {
            String directory = path.substring(0, path.lastIndexOf("/"));
            File file = new File(directory);
            if (!file.exists()) {
                file.mkdirs();
            }
            fileOutputStream = new FileOutputStream(path);
            fileOutputStream.write(content.getBytes("UTF-8"));
            fileOutputStream.flush();
            fileOutputStream.close();
            return true;
        } catch (IOException e) {
            Log.printErrStackTrace("FILE", e, "写入文件失败");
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


    public static boolean writeBytesToFile(String path, byte[] data) {
        if (data == null || path == null) {
            return false;
        }
        FileOutputStream fileOutputStream = null;
        try {
            fileOutputStream = new FileOutputStream(path);
            fileOutputStream.write(data);
            fileOutputStream.flush();
            fileOutputStream.close();
            return true;
        } catch (IOException e) {
            Log.printErrStackTrace("FILE", e, "写入文件失败");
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

    public static List<File> getChildFilesOfFile(String path) {
        File file = new File(path);
        List<File> result = new ArrayList<>();
        if (!file.exists()) {
            return result;
        }
        if (file.isFile()) {
            result.add(file);
        } else {
            File[] files = file.listFiles();
            for (File file1 : files) {
                result.addAll(getChildFilesOfFile(file1.getAbsolutePath()));
            }
        }
        return result;
    }


    public static List<File> showAllFilesWithSuffix(File dir, String suffix) {
        List<File> outPut = new ArrayList<>();

        Deque<File> stack = new ArrayDeque<>();
        stack.push(dir);

        while (!stack.isEmpty()) {
            File currentDir = stack.pop();
            File[] files = currentDir.listFiles();

            if (files != null) {
                for (File f : files) {
                    if (f.isDirectory()) {
                        stack.push(f);
                    } else {
                        if (TextUtils.isEmpty(suffix) || f.getName().endsWith(suffix)) {
                            outPut.add(f);
                        }
                    }
                }
            }
        }
        return outPut;
    }


    public static void copyConfgToPath(Context context, String assetFileName, String dstFolderPath) throws IOException {
        InputStream inputStream = null;
        FileOutputStream fileOutputStream = null;
        try {
            inputStream = context.getAssets().open(assetFileName);
            byte[] modelbytes = new byte[inputStream.available()];
            inputStream.read(modelbytes);
            fileOutputStream = new
                    FileOutputStream(dstFolderPath + assetFileName);
            fileOutputStream.write(modelbytes);
            fileOutputStream.flush();
        } catch (IOException e) {
            Log.printErrStackTrace("config", e, "资源拷贝失败");
        } finally {
            if (inputStream != null) {
                try {
                    inputStream.close();
                } catch (IOException e) {
                    e.printStackTrace();
                }
            }
            if (fileOutputStream != null) {
                try {
                    fileOutputStream.close();
                } catch (IOException e) {
                    e.printStackTrace();
                }
            }

        }

    }

    /**
     * 复制单个文件
     *
     * @param oldPath$Name String 原文件路径+文件名 如：data/user/0/com.test/files/abc.txt
     * @param newPath$Name String 复制后路径+文件名 如：data/user/0/com.test/cache/abc.txt
     * @return <code>true</code> if and only if the file was copied;
     * <code>false</code> otherwise
     */
    public static boolean copyFile(String oldPath$Name, String newPath$Name) {
        try {
            File oldFile = new File(oldPath$Name);
            if (!oldFile.exists()) {
                Log.e("--Method--", "copyFile:  oldFile not exist.");
                return false;
            } else if (!oldFile.isFile()) {
                Log.e("--Method--", "copyFile:  oldFile not file.");
                return false;
            } else if (!oldFile.canRead()) {
                Log.e("--Method--", "copyFile:  oldFile cannot read.");
                return false;
            }
            FileInputStream fileInputStream = null;
            FileOutputStream fileOutputStream = null;
            try {
                fileInputStream = new FileInputStream(oldPath$Name);
                fileOutputStream = new FileOutputStream(newPath$Name);
                byte[] buffer = new byte[1024];
                int byteRead;
                while (-1 != (byteRead = fileInputStream.read(buffer))) {
                    fileOutputStream.write(buffer, 0, byteRead);
                }
                fileInputStream.close();
                fileOutputStream.flush();
                fileOutputStream.close();
            } catch (IOException e) {
                e.printStackTrace();
            } finally {
                if (fileInputStream != null) {
                    fileInputStream.close();
                }
                if (fileOutputStream != null) {
                    fileOutputStream.close();
                }
            }
            return true;
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
    }

    /**
     * 复制文件夹及其中的文件
     *
     * @param oldPath String 原文件夹路径 如：data/user/0/com.test/files
     * @param newPath String 复制后的路径 如：data/user/0/com.test/cache
     * @return <code>true</code> if and only if the directory and files were copied;
     * <code>false</code> otherwise
     */
    public static boolean copyFolder(String oldPath, String newPath) {
        try {
            File newFile = new File(newPath);
            if (!newFile.exists()) {
                if (!newFile.mkdirs()) {
                    Log.e("--Method--", "copyFolder: cannot create directory.");
                    return false;
                }
            }
            File oldFile = new File(oldPath);
            String[] files = oldFile.list();
            File temp;
            for (String file : files) {
                if (oldPath.endsWith(File.separator)) {
                    temp = new File(oldPath + file);
                } else {
                    temp = new File(oldPath + File.separator + file);
                }

                //如果是子文件夹
                if (temp.isDirectory()) {
                    copyFolder(oldPath + "/" + file, newPath + "/" + file);
                } else if (!temp.exists()) {
                    Log.e("--Method--", "copyFolder:  oldFile not exist.");
                    return false;
                } else if (!temp.isFile()) {
                    Log.e("--Method--", "copyFolder:  oldFile not file.");
                    return false;
                } else if (!temp.canRead()) {
                    Log.e("--Method--", "copyFolder:  oldFile cannot read.");
                    return false;
                } else {
                    FileInputStream fileInputStream = null;
                    FileOutputStream fileOutputStream = null;
                    try {
                        fileInputStream = new FileInputStream(temp);
                        fileOutputStream =
                                new FileOutputStream(newPath + "/" + temp.getName());
                        byte[] buffer = new byte[1024];
                        int byteRead;
                        while ((byteRead = fileInputStream.read(buffer)) != -1) {
                            fileOutputStream.write(buffer, 0, byteRead);
                        }
                        fileInputStream.close();
                        fileOutputStream.flush();
                        fileOutputStream.close();
                    } catch (IOException e) {
                        e.printStackTrace();
                    } finally {
                        if (fileInputStream != null) {
                            fileInputStream.close();
                        }
                        if (fileOutputStream != null) {
                            fileOutputStream.close();
                        }
                    }
                }
            }
            return true;
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
    }


    public static List<ImageFolderData> getImageFolderDataList(String previewMediaFolderPath) {
        if (TextUtils.isEmpty(previewMediaFolderPath)) {
            return new ArrayList<>();
        }

        File file = new File(previewMediaFolderPath);
        if (!file.exists() || file.isFile()) {
            return new ArrayList<>();
        }

        File[] files = file.listFiles();
        if (files == null) {
            return new ArrayList<>();
        }

        List<ImageFolderData> totalFolders = new ArrayList<>();
        for (int i = 0; i < files.length; i++) {
            if (files[i].isDirectory()) {
                File[] tmpPhotos = files[i].listFiles(new FileFilter() {
                    @Override
                    public boolean accept(File pathname) {
                        return pathname.getName().toLowerCase(Locale.CHINESE).contains(".jpg");
                    }
                });
                try {
                    Arrays.sort(tmpPhotos, new Comparator<File>() {
                        @Override
                        public int compare(File o1, File o2) {
                            long dif = o1.lastModified() - o2.lastModified();
                            if (dif > 0) {
                                return 1;
                            } else if (dif < 0) {
                                return -1;
                            } else {
                                return 0;
                            }
                        }
                    });
                } catch (Exception e) {
                    e.printStackTrace();
                }
                totalFolders.add(new ImageFolderData(files[i].getName(), tmpPhotos));
            }
        }

        try {
            Collections.sort(totalFolders, new Comparator<ImageFolderData>() {
                @Override
                public int compare(ImageFolderData o1, ImageFolderData o2) {
                    return -o1.folderName.compareTo(o2.folderName);
                }
            });
        } catch (Exception e) {
            e.printStackTrace();
        }
        return totalFolders;
    }

    /**
     * 将assets中的lic文件保存到app私有路径下
     *
     * @return
     */
    public static String copyAssertLic(Context context) {
        AssetManager assetManager = context.getAssets();
        InputStream istr;
        try {
            istr = assetManager.open("maicro_patrol.lic");
            if (istr == null) {
                return null;
            }
            int length = istr.available();
            byte[] model = new byte[length];
            istr.read(model);
            File file = new File(context.getFilesDir(), "maicro_patrol.lic");
            FileOutputStream fos = new FileOutputStream(file);
            fos.write(model);
            fos.flush();
            fos.close();
            istr.close();
            Log.i("TAG", "copyAssertLic :" + file.getAbsolutePath());
            return file.getAbsolutePath();
        } catch (FileNotFoundException e) {
            e.printStackTrace();
        } catch (IOException e) {
            e.printStackTrace();
        }
        return null;
    }

    public static void deleteDirWithFile(File dir) {
        if (dir == null || !dir.exists() || !dir.isDirectory())
            return;
        for (File file : dir.listFiles()) {
            if (file.isFile())
                file.delete(); // 删除所有文件
            else if (file.isDirectory())
                deleteDirWithFile(file); // 递规的方式删除文件夹
        }
        dir.delete();// 删除目录本身
    }

    /**
     * 从assets目录中复制整个文件夹内容,考贝到 /data/data/包名/files/目录中
     *
     * @param context  context
     * @param filePath String  文件路径,如：/assets/aa
     */
    public static void copyAssetsDir2Phone(Context context, String filePath) {
        try {
            String[] fileList = context.getAssets().list(filePath);
            Log.e("copyAssetsDir2Phone", "fileList:" + Arrays.toString(fileList));
            for (String s : fileList) {
                Log.e("copyAssetsDir2Phone", s);
            }
            if (fileList.length > 0) {//如果是目录
                File file = new File(context.getExternalFilesDir(filePath).getAbsolutePath());
//                File file=new File(activity.getFilesDir().getAbsolutePath()+ File.separator+filePath);
                file.mkdirs();//如果文件夹不存在，则递归
                for (String fileName : fileList) {
                    filePath = filePath + File.separator + fileName;

                    copyAssetsDir2Phone(context, filePath);

                    filePath = filePath.substring(0, filePath.lastIndexOf(File.separator));
                    Log.e("copyAssetsDir2Phone", "oldPath" + filePath);
                }
            } else {//如果是文件
                InputStream inputStream = context.getAssets().open(filePath);
                //File file=new File(String.valueOf(activity.getExternalFilesDir(filePath)));
                File file = new File(context.getExternalFilesDir(null).getAbsolutePath() + File.separator + filePath);
                Log.i("copyAssets2Phone", "file:" + file);
                if (!file.exists() || file.length() == 0) {
                    FileOutputStream fos = new FileOutputStream(file);
                    int len = -1;
                    byte[] buffer = new byte[1024];
                    while ((len = inputStream.read(buffer)) != -1) {
                        fos.write(buffer, 0, len);
                    }
                    fos.flush();
                    inputStream.close();
                    fos.close();
                } else {
                }
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    /**
     * 从assets目录中复制整个文件夹内容,考贝到指定目录中
     *
     * @param context       context
     * @param assetsDirName String  文件路径,如：/assets/aa
     * @param sdCardPath    指定目录
     */
    public static void copyAssetsDirToSDCard(Context context, String assetsDirName, String sdCardPath) {
        Log.d(TAG, "copyAssetsDirToSDCard called with: context = [" + context + "], assetsDirName = [" + assetsDirName + "], sdCardPath = [" + sdCardPath + "]");
        try {
            String[] list = context.getAssets().list(assetsDirName);
            if (list.length == 0) {
                InputStream inputStream = context.getAssets().open(assetsDirName);
                byte[] mByte = new byte[1024];
                int bt = 0;
                File file = new File(sdCardPath + File.separator + assetsDirName.substring(assetsDirName.lastIndexOf('/')));
                if (!file.exists()) {
                    file.createNewFile();
                } else {
                    return;
                }
                FileOutputStream fos = new FileOutputStream(file);
                while ((bt = inputStream.read(mByte)) != -1) {
                    fos.write(mByte, 0, bt);
                }
                fos.flush();
                inputStream.close();
                fos.close();
            } else {
                String subDirName = assetsDirName;
                if (assetsDirName.contains("/")) {
                    subDirName = assetsDirName.substring(assetsDirName.lastIndexOf('/') + 1);
                }
                sdCardPath = sdCardPath + File.separator + subDirName;
                File file = new File(sdCardPath);
                if (!file.exists()) file.mkdirs();
                for (String s : list) {
                    copyAssetsDirToSDCard(context, assetsDirName + File.separator + s, sdCardPath);
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public static void listAllFiles(String TAG, String path) {
        File file = new File(path);
        if (!file.exists()) {
            Log.i(TAG, path + "  文件不存在");
        } else {
            if (file.isDirectory()) {
                File[] files = file.listFiles();
                if (files.length == 0) {
                    Log.i(TAG, path + "  文件夹为空");
                } else {
                    Log.i(TAG, "--" + path + "  文件夹");
                    for (File file1 : files) {
                        listAllFiles(TAG, file1.getAbsolutePath());
                    }
                }
            } else {
                Log.i(TAG, "     ---" + path);
            }
        }
    }
}
