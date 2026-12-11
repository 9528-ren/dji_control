package com.airia.drone.openGL;

import android.app.Activity;
import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.airia.drone.payload.core.DynamicFloatArray;
import com.tencent.mars.xlog.Log;

import com.fczw.aipatrol.util.ToastUtils;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;

public class PcFileUtil {
    private static final String TAG = "FileUtil";
    private static final float COLOR_PARSE_NUM = 255;
    // 每FILTER_PARENT_COUNT个点，取FILTER_CHILD_COUNT个点
    private static final int FILTER_CHILD_COUNT = 1;
    private static final int FILTER_PARENT_COUNT = 3;
    private static final String PARAM_SPLIT_CHAR = " ";
    private static PcFileUtil instance = new PcFileUtil();

    public static PcFileUtil getInstance() {
        return instance;
    }

    public static ArrayList<Float> readPointCloudColor(Activity activity, String fileName) {
        ArrayList<Float> list = new ArrayList<>();
        BufferedReader buffReader = null;
        InputStream inputStream = null;
        InputStreamReader fileReader = null;
        try {
            inputStream = activity.getAssets().open(fileName);
            fileReader = new InputStreamReader(inputStream);
            buffReader = new BufferedReader(fileReader);
            String str = null;
            while ((str = buffReader.readLine()) != null) {
                String[] strs = str.split(",");
                if (strs.length == 3) {
                    for (String s : strs) {
                        int value = Integer.parseInt(s);
                        list.add(value/COLOR_PARSE_NUM);
                    }
                } else {
                    list.add(0.0f);
                    list.add(0.0f);
                    list.add(0.0f);
                }
            }

        } catch (IOException e) {
            e.printStackTrace();
        } finally {
            try {
                if (inputStream != null) {
                    inputStream.close();
                    inputStream = null;
                }
                if (fileReader != null) {
                    fileReader.close();
                    fileReader = null;
                }
                if (buffReader != null) {
                    buffReader.close();
                    buffReader = null;
                }
            } catch (Exception e) {
            }
        }
        return list;
    }
    public static DynamicFloatArray readPointCloudColor(Context context, String fileName,int loop) {
        resetFilter();
        /*float add = 0.01f * loop;
        if (add>1.0f){
            add = add - (int)add;
        }*/
        DynamicFloatArray list = new DynamicFloatArray();
        BufferedReader buffReader = null;
        InputStream inputStream = null;
        InputStreamReader fileReader = null;
        try {
            //inputStream = context.getAssets().open(fileName);
            fileReader = new InputStreamReader(new FileInputStream(fileName)/*inputStream*/, "gb2312");
            buffReader = new BufferedReader(fileReader);
            String str = null;
            while ((str = buffReader.readLine()) != null) {
                if (filter()) {
                    continue;
                }
                String[] strs = str.split(PARAM_SPLIT_CHAR);
                if (strs.length == 6) {
                    for (int i = 3; i < strs.length; i++) {
                        int value = Integer.parseInt(strs[i]);
                        /*if (i == 0){
                            list.add(value/COLOR_PARSE_NUM + add);
                        }else{
                            list.add(value/COLOR_PARSE_NUM);
                        }*/
                        list.append(value/COLOR_PARSE_NUM);
                    }

                } else {
                    list.append(0f);
                    list.append(0f);
                    list.append(0f);
                }
            }
        } catch (IOException e) {
            e.printStackTrace();
        } finally {
            try {
                if (inputStream != null) {
                    inputStream.close();
                    inputStream = null;
                }
                if (fileReader != null) {
                    fileReader.close();
                    fileReader = null;
                }
                if (buffReader != null) {
                    buffReader.close();
                    buffReader = null;
                }
            } catch (Exception e) {
            }
        }
        return list;
    }
    public static ArrayList<Float> readPointCloud(Activity activity, String fileName, float[] bounds) {
        float maxX = Float.MIN_VALUE;
        float maxY = Float.MIN_VALUE;
        float maxZ = Float.MIN_VALUE;
        float minX = Float.MAX_VALUE;
        float minY = Float.MAX_VALUE;
        float minZ = Float.MAX_VALUE;
        ArrayList<Float> list = new ArrayList<>();
        BufferedReader buffReader = null;
        InputStream inputStream = null;
        InputStreamReader fileReader = null;
        try {
            inputStream = activity.getAssets().open(fileName);
            fileReader = new InputStreamReader(inputStream);
            buffReader = new BufferedReader(fileReader);
            String str = null;
//            float[] doubles = new float[3];
            while ((str = buffReader.readLine()) != null) {
                String[] strs = str.split(" ");
                if (strs.length == 6) {
                    for (int i = 0; i < 3; i++) {
                        Float value = Float.parseFloat(strs[i]);
                        list.add(value);
                        if (i == 0) {
                            maxX = Math.max(maxX,value);
                            minX = Math.min(minX,value);
                        } else if (i == 1) {
                            maxY = Math.max(maxY,value);
                            minY = Math.min(minY,value);
                        } else if (i == 2) {
                            maxZ = Math.max(maxZ,value);
                            minZ = Math.min(minZ,value);
                        }
                    }

                } else {
                    list.add(0.0f);
                    list.add(0.0f);
                    list.add(0.0f);
                }
            }

        } catch (IOException e) {
            e.printStackTrace();
        } finally {
            try {
                if (inputStream != null) {
                    inputStream.close();
                    inputStream = null;
                }
                if (fileReader != null) {
                    fileReader.close();
                    fileReader = null;
                }
                if (buffReader != null) {
                    buffReader.close();
                    buffReader = null;
                }
            } catch (Exception e) {
            }
        }
        bounds[0] = minX;
        bounds[1] = minY;
        bounds[2] = minZ;
        bounds[3] = maxX;
        bounds[4] = maxY;
        bounds[5] = maxZ;
        return list;
    }

    public static int getDecimalPlaceCount(double number) {
        String numberAsString = Double.toString(number); // Convert double to string
        if (numberAsString.indexOf('.') < 0) {
            return 0; // No decimal places if there's no dot
        }
        return numberAsString.length() - numberAsString.indexOf('.') - 1;
    }

    public static boolean xyzValid(float raw) {
        return Math.abs(raw) > 0.1;
    }

    public static void readPointCloud(@NonNull String fileName, @NonNull DynamicFloatArray xyzList, @NonNull DynamicFloatArray rgbList) {
        resetFilter();

        BufferedReader buffReader = null;
        InputStream inputStream = null;
        InputStreamReader fileReader = null;
        try {
            long fileSize = new File(fileName).length();
            boolean shouldFilter = false;
            // 10M以上文件，需要过滤，提升渲染效率
            if (fileSize > 10 * 1024 * 1024) {
                shouldFilter = true;
            }
            //inputStream = context.getAssets().open(fileName);
            fileReader = new InputStreamReader(/*inputStream*/new FileInputStream(fileName), "gb2312");
            buffReader = new BufferedReader(fileReader);
            double[] xyz = new double[3];
            String str = null;
//            float[] doubles = new float[3];
            boolean firstLine = true;
            while ((str = buffReader.readLine()) != null) {
                if (firstLine) {
                    Log.i(TAG, "read xyz in file, first line: %s", str);
                    firstLine = false;
                }
                if (shouldFilter && filter()) {
                    continue;
                }
                String[] strs = str.split(PARAM_SPLIT_CHAR);
                int length = strs.length;
                if (length > 2) {
                    float x, y, z;
                    if (/*getDecimalPlaceCount(Double.parseDouble(strs[0])) > 2*/false) {
                        // 经纬度坐标
                        double WGSlat = Double.parseDouble(strs[0]);
                        double WGSlon = Double.parseDouble(strs[1]);
                        double WGSalt = Double.parseDouble(strs[2]);
                        latLonToXYZ(WGSlat, WGSlon, WGSalt, xyz);
                        x = (float) xyz[0];
                        y = (float) xyz[1];
                        z = (float) xyz[2];
                    } else {
                        // xyz坐标
                        x = Float.parseFloat(strs[0]);
                        y = Float.parseFloat(strs[1]);
                        z = Float.parseFloat(strs[2]);
                    }
                    if (xyzValid(x) && xyzValid(y) && xyzValid(z)) {
                        xyzList.append(x);
                        xyzList.append(y);
                        xyzList.append(z);

                        rgbList.append((length > 3 ? Integer.parseInt(strs[3]) : 255) / COLOR_PARSE_NUM);
                        rgbList.append((length > 4 ? Integer.parseInt(strs[4]) : 255) / COLOR_PARSE_NUM);
                        rgbList.append((length > 5 ? Integer.parseInt(strs[5]) : 255) / COLOR_PARSE_NUM);
                    }
                }
            }
        } catch (IOException e) {
            e.printStackTrace();
            Log.i(TAG, "readPointCloudWGS84 error: %s", e.getLocalizedMessage());
        } finally {
            try {
                if (inputStream != null) {
                    inputStream.close();
                    inputStream = null;
                }
                if (fileReader != null) {
                    fileReader.close();
                    fileReader = null;
                }
                if (buffReader != null) {
                    buffReader.close();
                    buffReader = null;
                }
            } catch (Exception e) {}
        }
        // 如果点云数量偏小，需要扩充
        xyzList.enlargeIfNesesssary(2000);
        rgbList.enlargeIfNesesssary(2000);
    }

    private static final int SEGMENT_SIZE = 10_000;

    public interface ReadPcFileCallback {
        void onGetPcSegment(@NonNull DynamicFloatArray xyz, @NonNull DynamicFloatArray rgb);
    }

    public static void readPointCloudWithCallback(@NonNull String fileName, long duration, @Nullable ReadPcFileCallback callback) {
        DynamicFloatArray xyzList = null;
        DynamicFloatArray rgbList = null;

        BufferedReader buffReader = null;
        InputStream inputStream = null;
        InputStreamReader fileReader = null;
        try {
            //inputStream = context.getAssets().open(fileName);
            fileReader = new InputStreamReader(/*inputStream*/new FileInputStream(fileName), "gb2312");
            buffReader = new BufferedReader(fileReader);
            double[] xyz = new double[3];
            String str = null;
//            float[] doubles = new float[3];
            boolean firstLine = true;

            long lineCount = 0;
            while ((str = buffReader.readLine()) != null) {
                if (firstLine) {
                    Log.i(TAG, "read xyz in file, first line: %s", str);
                    firstLine = false;
                }
                String[] strs = str.split(PARAM_SPLIT_CHAR);
                int length = strs.length;
                if (length > 2) {
                    float x, y, z;
                    if (/*getDecimalPlaceCount(Double.parseDouble(strs[0])) > 2*/false) {
                        // 经纬度坐标
                        double WGSlat = Double.parseDouble(strs[0]);
                        double WGSlon = Double.parseDouble(strs[1]);
                        double WGSalt = Double.parseDouble(strs[2]);
                        latLonToXYZ(WGSlat, WGSlon, WGSalt, xyz);
                        x = (float) xyz[0];
                        y = (float) xyz[1];
                        z = (float) xyz[2];
                    } else {
                        // xyz坐标
                        x = Float.parseFloat(strs[0]);
                        y = Float.parseFloat(strs[1]);
                        z = Float.parseFloat(strs[2]);
                    }
                    if (xyzValid(x) && xyzValid(y) && xyzValid(z)) {
                        if (xyzList == null) {
                            xyzList = new DynamicFloatArray(SEGMENT_SIZE + 1);
                        }
                        if (rgbList == null) {
                            rgbList = new DynamicFloatArray(SEGMENT_SIZE + 1);
                        }
                        xyzList.append(x);
                        xyzList.append(y);
                        xyzList.append(z);

                        rgbList.append((length > 3 ? Integer.parseInt(strs[3]) : 255) / COLOR_PARSE_NUM);
                        rgbList.append((length > 4 ? Integer.parseInt(strs[4]) : 255) / COLOR_PARSE_NUM);
                        rgbList.append((length > 5 ? Integer.parseInt(strs[5]) : 255) / COLOR_PARSE_NUM);

                        lineCount++;
                    }
                }

                if (lineCount > SEGMENT_SIZE) {
                    if (callback != null) {
                        callback.onGetPcSegment(xyzList, rgbList);
                    }

                    xyzList = null;
                    rgbList = null;
                    lineCount = 0;

                    try {
                        Thread.currentThread().sleep(duration);
                    } catch (Exception e) {}
                }
            }

            if (lineCount > 0) {
                if (callback != null) {
                    callback.onGetPcSegment(xyzList, rgbList);
                }

                xyzList = null;
                rgbList = null;
                lineCount = 0;
            }
        } catch (IOException e) {
            e.printStackTrace();
            Log.i(TAG, "readPointCloudWGS84 error: %s", e.getLocalizedMessage());
        } finally {
            try {
                if (inputStream != null) {
                    inputStream.close();
                    inputStream = null;
                }
                if (fileReader != null) {
                    fileReader.close();
                    fileReader = null;
                }
                if (buffReader != null) {
                    buffReader.close();
                    buffReader = null;
                }
            } catch (Exception e) {}
        }
    }


    public static DynamicFloatArray readPointCloudWGS84(Context context, String fileName) {
        resetFilter();
        float maxX = -Float.MAX_VALUE;
        //Log.e("dianyun","maxX init" + maxX);
        float maxY = -Float.MAX_VALUE;
        float maxZ = -Float.MAX_VALUE;
        float minX = Float.MAX_VALUE;
        float minY = Float.MAX_VALUE;
        float minZ = Float.MAX_VALUE;
        DynamicFloatArray list = new DynamicFloatArray();
        BufferedReader buffReader = null;
        InputStream inputStream = null;
        InputStreamReader fileReader = null;
        try {
            //inputStream = context.getAssets().open(fileName);
            fileReader = new InputStreamReader(/*inputStream*/new FileInputStream(fileName), "gb2312");
            buffReader = new BufferedReader(fileReader);
            double[] xyz = new double[3];
            String str = null;
//            float[] doubles = new float[3];
            boolean firstLine = true;
            while ((str = buffReader.readLine()) != null) {
                if (firstLine) {
                    Log.i(TAG, "read xyz in file, first line: %s", str);
                    firstLine = false;
                }
                if (filter()) {
                    continue;
                }
                String[] strs = str.split(PARAM_SPLIT_CHAR);
                if (strs.length == 6) {
                    if (getDecimalPlaceCount(Double.parseDouble(strs[0])) > 2){ //经纬度坐标
                        double WGSlat = Double.parseDouble(strs[0]);
                        double WGSlon = Double.parseDouble(strs[1]);
                        double WGSalt = Double.parseDouble(strs[2]);
                        latLonToXYZ(WGSlat, WGSlon, WGSalt, xyz);
                        list.append((float) xyz[0]);
                        list.append((float) xyz[1]);
                        list.append((float) xyz[2]);
                    }else {//xyz坐标
                        for (int i = 0; i < 3; i++){
                            xyz[i] = Double.parseDouble(strs[i]);
                        }
                        list.append((float) xyz[0]);
                        list.append((float) xyz[1]);
                        list.append((float) xyz[2]);
                    }
                    //Log.e("dianyun","xyz[0]" + xyz[0] + "xyz[1]" + xyz[1] + "xyz[2]" + xyz[2]);

                    for (int i = 0; i < xyz.length; i++) {
                        Float value = (float) xyz[i];
                        if (i == 0) {
                            maxX = Math.max(maxX,value);
                            minX = Math.min(minX,value);
                            //Log.e("dianyun", "maxX " + maxX + " minX " + minX + " value " + value);
                        } else if (i == 1) {
                            maxY = Math.max(maxY,value);
                            minY = Math.min(minY,value);
                        } else if (i == 2) {
                            maxZ = Math.max(maxZ,value);
                            minZ = Math.min(minZ,value);
                        }
                    }
                    //Log.e("dianyun", "maxX" + maxX + "minX" + minX  + "maxY" + maxY + "minY" + minY  + "maxZ" + maxZ + "minZ" + minZ);
                } else {
                    list.append(0.0f);
                    list.append(0.0f);
                    list.append(0.0f);
                }
            }
        } catch (IOException e) {
            e.printStackTrace();
            Log.i(TAG, "readPointCloudWGS84 error: %s", e.getLocalizedMessage());
        } finally {
            try {
                if (inputStream != null) {
                    inputStream.close();
                    inputStream = null;
                }
                if (fileReader != null) {
                    fileReader.close();
                    fileReader = null;
                }
                if (buffReader != null) {
                    buffReader.close();
                    buffReader = null;
                }
            } catch (Exception e) {
            }
        }
        /*bounds[0] = minX;
        bounds[1] = minY;
        bounds[2] = minZ;
        bounds[3] = maxX;
        bounds[4] = maxY;
        bounds[5] = maxZ;*/
        return list;
    }

    private static final double a = 6378137.0; // 半长轴
    private static final double b = 6356752.3142; // 半短轴
    private static final double f = 1 / 298.257223563; // 扁率
    private static final double e2 = 1 - (b * b) / (a * a); // 第一偏心率平方

    public static void utmToLatLon(double easting, double northing, int zoneNumber, char zoneLetter, double[] latLon) {
        // UTM to Lat/Lon conversion
        // Reference: https://en.wikipedia.org/wiki/Universal_Transverse_Mercator_coordinate_system

        if (easting < 160000 || easting > 840000) {
            throw new IllegalArgumentException("Easting out of range");
        }
        if (northing < 0 || northing > 10000000) {
            throw new IllegalArgumentException("Northing out of range");
        }

        double k0 = 0.9996;
        double x = easting - 500000.0;
        double y = northing;

        // Adjust for southern hemisphere
        if (zoneLetter == 'S') {
            y -= 10000000.0;
        }

        // Compute the meridian convergence and scale factor on the central meridian
        double M = y / k0;
        double mu = M / (a * (1 - f) * (1 - f) / 2);

        double phi1Rad = mu + ((3 * e2) / 8 - 3 * e2 * e2 / 16) * Math.sin(2 * mu) +
                ((15 * e2 * e2) / 16 - 45 * e2 * e2 * e2 / 32) * Math.sin(4 * mu) +
                (35 * e2 * e2 * e2 / 48) * Math.sin(6 * mu);

        double phi1 = phi1Rad * (180 / Math.PI);
        double N1 = a / Math.sqrt(1 - e2 * Math.pow(Math.sin(phi1Rad), 2));
        double T1 = Math.pow(Math.tan(phi1Rad), 2);
        double C1 = e2 * Math.pow(Math.cos(phi1Rad), 2) / (1 - e2);
        double R1 = a * (1 - e2) / Math.pow(1 - e2 * Math.pow(Math.sin(phi1Rad), 2), 1.5);
        double D = x / (N1 * k0);

        double lonRad = D - ((1 - T1 + C1) * Math.pow(D, 3) / 6) +
                ((5 - 18 * T1 + T1 * T1 + 72 * C1 - 58 * e2) * Math.pow(D, 5) / 120);
        double latRad = phi1Rad - ((1 - C1) * Math.sin(phi1Rad) * Math.pow(D, 2) / 2) +
                ((1 - C1) * (5 - T1 + 9 * C1 + 4 * C1 * C1) * Math.pow(Math.sin(phi1Rad), 3) * Math.pow(D, 4) / 24);

        latLon[0] = latRad * (180 / Math.PI);
        latLon[1] = (lonRad + (zoneNumber - 1) * 6 - 180) * (180 / Math.PI);
    }

    public static void latLonToXYZ(double lat, double lon, double alt, double[] xyz) {
        double latRad = lat * Math.PI / 180.0;
        double lonRad = lon * Math.PI / 180.0;

        double N = a / Math.sqrt(1 - e2 * Math.pow(Math.sin(latRad), 2));
        xyz[0] = (N + alt) * Math.cos(latRad) * Math.cos(lonRad) ;
        xyz[1] = (N + alt) * Math.cos(latRad) * Math.sin(lonRad);
        xyz[2] = (N * (1 - e2) + alt) * Math.sin(latRad);
    }

    private static int sFilterParentCount = 0;
    private static int sFilterChildCount = 0;

    public static void resetFilter() {
        sFilterChildCount = 0;
        sFilterParentCount = 0;
    }

    public static boolean filter() {
        boolean filter = true;
        if (sFilterChildCount < FILTER_CHILD_COUNT) {
            filter = false;
        }
        sFilterChildCount++;
        sFilterParentCount++;
        if (sFilterParentCount == FILTER_PARENT_COUNT) {
            resetFilter();
        }
        return filter;
    }
}
