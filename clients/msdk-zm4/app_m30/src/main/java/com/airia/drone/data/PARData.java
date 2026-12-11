package com.airia.drone.data;

import android.graphics.Bitmap;
import android.graphics.PointF;
import android.graphics.RectF;

import com.fczw.aipatrol.util.GsonUtil;
import com.tencent.mars.xlog.Log;

import org.opencv.android.Utils;
import org.opencv.core.Core;
import org.opencv.core.Mat;
import org.opencv.core.Point;
import org.opencv.core.Rect;
import org.opencv.core.Scalar;
import org.opencv.core.Size;
import org.opencv.imgproc.Imgproc;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class PARData {
    private final static String TAG = "PARData";
    public Integer index;
    public int max;
    public PointF maxPosition;

    public int min;
    public PointF minPosition;

    public int average;

    public PointF centerPosition;

    @Override
    public String toString() {
        return "PARData{" +
                "index=" + index +
                ", max=" + max +
                ", maxPosition=" + maxPosition.toString() +
                ", min=" + min +
                ", minPosition=" + minPosition.toString() +
                ", average=" + average +
                ", centerPosition=" + centerPosition.toString() +
                '}';
    }


    public static android.graphics.Point calculateSpotTarget(String tag, Bitmap bitmap, int x, int y) {
        long startTime = System.currentTimeMillis();

        List<Mat> matList = new ArrayList<>();
        Mat ImgIn1 = new Mat();
        Utils.bitmapToMat(bitmap, ImgIn1);
        Log.i(TAG, tag + " 原始尺寸 " + ImgIn1.cols() + "," + ImgIn1.rows());

        Mat ImgIn = new Mat(), ImgY = new Mat(), ImgResize;
        Imgproc.cvtColor(ImgIn1, ImgIn, Imgproc.COLOR_RGBA2BGR);
        ImgIn1.release();
        Imgproc.cvtColor(ImgIn, ImgY, Imgproc.COLOR_BGR2GRAY);
        int Height = ImgIn.rows(), Width = ImgIn.cols();
        int ImgSize = Height * Width;
        //resize(ImgIn, ImgResize, Size(960, 720), 0, 0, INTER_CUBIC);
        int H_tar = 540, W_tar = 720;
        Size dSize = new Size(W_tar * 1.0, H_tar * 1.0);
        ImgResize = new Mat(dSize, ImgIn.type());
        matList.add(ImgIn);
        matList.add(ImgY);
        matList.add(ImgResize);

        Imgproc.resize(ImgIn, ImgResize, ImgResize.size(), 0, 0, Imgproc.INTER_CUBIC);

        Rect eff = new Rect(W_tar / 4, H_tar / 4, W_tar / 2, H_tar / 2);
        Mat EffImg = new Mat(ImgResize, eff);
        matList.add(EffImg);
//        Mat TarBlk = EffImg.clone();
        //imshow("ImgResize", EffImg);
        //waitKey();

        Mat Edge = new Mat();
        Imgproc.Canny(EffImg, Edge, 400, 700, 3);
        matList.add(Edge);
//        imshow("canny", Edge);
        //waitKey();

        Mat Binary = new Mat();
        Mat PadStructure = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, new Size(7, 7));
        Imgproc.dilate(Edge, Binary, PadStructure, new Point(-1, -1));
        Imgproc.erode(Binary, Binary, PadStructure, new Point(-1, -1));
        matList.add(PadStructure);
        matList.add(Binary);


//        imshow("Binary", Binary);
        //waitKey();
        EffImg.setTo(new Scalar(0, 0, 255), Binary);

//        imshow("mask", EffImg);
        //waitKey();

        Mat Mask_Origin = new Mat();
        matList.add(Mask_Origin);
        Rect Origin = new Rect(Width / 4, Height / 4, Width / 2, Height / 2);

        Mat Eff_Origin = new Mat(ImgIn, Origin);
        matList.add(Eff_Origin);
        Mask_Origin = new Mat(new Size(Width / 2, Height / 2), Binary.type());
        Imgproc.resize(Binary, Mask_Origin, Mask_Origin.size(), 0, 0, Imgproc.INTER_CUBIC);
        Imgproc.threshold(Mask_Origin, Binary, 128, 255, Imgproc.THRESH_BINARY);

//        Scalar MeanValue = mean(Eff_Origin, Binary);
        Scalar MeanValue = Core.mean(Eff_Origin, Binary);
//        cout << "BMean = " << MeanValue[0] << ", GMean = " << MeanValue[1] << ", RMean = " << MeanValue[2] << endl;
        Log.i(TAG, tag + "MeanValue" + MeanValue.toString());

        Mat Y_Origin = new Mat(ImgY, Origin);
        Scalar MeanY = Core.mean(Y_Origin, Binary);
        Log.i(TAG, tag + "MeanY " + MeanY.toString());

        Eff_Origin.setTo(new Scalar(0, 0, 255), Binary);
        matList.add(Y_Origin);


//        Mat ImgShow=new Mat();
//        Imgproc.resize(Eff_Origin, ImgShow, new Size((int)(Width * 960.0 / Height), 960), 0, 0, Imgproc.INTER_CUBIC);
//        imshow("Eff_Origin", ImgShow);
        //waitKey();

        int spotIndexlength = x * y;
        float Mean_R_Block[] = new float[spotIndexlength],
                Mean_G_Block[] = new float[spotIndexlength],
                Mean_B_Block[] = new float[spotIndexlength];
        float Mean_Y_Block[] = new float[spotIndexlength];

        int block_w = Width / x, block_h = Height / y;
        int block_size = block_w * block_h;


        for (int i = 0; i < Height; i++) {
            for (int j = 0; j < Width; j++) {
                int index = (i / block_h) * x + (j / block_w);
                Mat.Tuple3<Byte>  bgr=ImgIn.at(Byte.class, i, j).getV3c();
                Mean_R_Block[index] += bgr.get_2().shortValue();
                Mean_G_Block[index] += bgr.get_1().shortValue();
                Mean_B_Block[index] += bgr.get_0().shortValue();
                Mean_Y_Block[index] += ImgY.at(Byte.class, i, j).getV().shortValue();
            }
        }

        int G_Index_sort[] = new int[spotIndexlength], Y_Index_sort[] = new int[spotIndexlength];
        for (int i = 0; i < spotIndexlength; i++) {
            Mean_R_Block[i] = Mean_R_Block[i] / block_size;
            Mean_G_Block[i] = Mean_G_Block[i] / block_size;
            Mean_B_Block[i] = Mean_B_Block[i] / block_size;
            Mean_Y_Block[i] = Mean_Y_Block[i] / block_size;

            //顺便赋值
            G_Index_sort[i] = i;
            Y_Index_sort[i] = i;
        }

        //显示G排序
        sort_increase(Mean_G_Block, G_Index_sort, spotIndexlength);
        Log.i(TAG, tag + " Mean_G_Bloc " + Arrays.toString(Mean_G_Block));
        Log.i(TAG, tag + " Mean_Y_Bloc sort 前 " + Arrays.toString(Mean_Y_Block));
        sort_increase(Mean_Y_Block, Y_Index_sort, spotIndexlength);
        Log.i(TAG, tag + " Mean_Y_Bloc sort 后 " + Arrays.toString(Mean_Y_Block));

        //检索当前YMean与tar（gray128)的index offset,并补偿给tar_spot
        int TowerSrcIdx = 0, TowerDstIdx = 0, StandardIdx = 0;

        //tower
        if (Mean_Y_Block[0] > MeanY.val[0]) {
            TowerSrcIdx = 0;
        } else if (Mean_Y_Block[spotIndexlength - 1] <= MeanY.val[0]) {
            TowerSrcIdx = spotIndexlength - 1;
        } else {
            for (int i = 0; i < spotIndexlength - 1; i++) {
                if (Mean_Y_Block[i] <= MeanY.val[0] && Mean_Y_Block[i + 1] > MeanY.val[0]) {
                    TowerSrcIdx = i;
                    break;
                }
            }
        }

        //二次修正，选择更接近的blockindex
        TowerSrcIdx = (Math.abs(Mean_Y_Block[CLIP(TowerSrcIdx, 0, spotIndexlength - 1)] - MeanY.val[0]) <=
                Math.abs(Mean_Y_Block[CLIP(TowerSrcIdx + 1, 0, spotIndexlength - 1)] - MeanY.val[0])) ? TowerSrcIdx :
                TowerSrcIdx + 1;
        Log.i(TAG, tag + " tar TowerSrcIdx " + StandardIdx);


        //ref
        if (Mean_Y_Block[0] > 128) {
            StandardIdx = 0;    //无参考调整，完全过曝，以中间灰度block作为参考
        } else if (Mean_Y_Block[spotIndexlength - 1] <= 128) {
            StandardIdx = spotIndexlength - 1;    //无参考调整，完全过暗，以中间灰度block作为参考
        } else {
            for (int i = 0; i < spotIndexlength - 1; i++) {
                if (Mean_Y_Block[i] <= 128 && Mean_Y_Block[i + 1] > 128) {
                    StandardIdx = i;        //根据off index调整
                    break;
                }
            }
        }
        StandardIdx = (Math.abs(Mean_Y_Block[CLIP(StandardIdx, 0, spotIndexlength - 1)] - 128) <=
                Math.abs(Mean_Y_Block[CLIP(StandardIdx + 1, 0, spotIndexlength - 1)] - 128)) ? StandardIdx : StandardIdx + 1;
        Log.i(TAG, tag + " tar StandardIdx " + StandardIdx);

        for (Mat mat : matList) {
            mat.release();
        }
        matList.clear();

        //根据当前towerY的index调整
        int TarRow = Y_Index_sort[TowerSrcIdx] / x;
        int TarCol = Y_Index_sort[TowerSrcIdx] % x;
        Log.i(TAG, tag + " tar row " + TarRow + " col " + TarCol);
        Log.i(TAG, tag + "分析耗时: " + (System.currentTimeMillis() - startTime));
        return new android.graphics.Point(TarCol + (12 - x) / 2, TarRow);
    }

    private static int CLIP(int x, int low, int high) {
        return Math.max(Math.min(x, high), (low));
    }


    private static int sort_increase(float[] value, int[] index, int number) {
        float tmp_value = 0;
        int tmp_idx = 0;
        for (int i = number - 1; i > 1; i--) {
            for (int j = 0; j < i; j++) {
                if (value[j] > value[j + 1]) {
                    //exchange value
                    tmp_value = value[j + 1];
                    value[j + 1] = value[j];
                    value[j] = tmp_value;

                    //exchange index
                    tmp_idx = index[j + 1];
                    index[j + 1] = index[j];
                    index[j] = tmp_idx;
                }
            }
        }

        return 0;
    }

    public static PARData calculateMat(String tag, Mat grayMat, int targetL, int targetT, int targetR, int targetB) {
        Mat tmp = new Mat(grayMat, new Rect(targetL, targetT, targetR - targetL, targetB - targetT)),
                dst = new Mat();
        PARData parData = new PARData();
        int av1 = (int) Core.mean(tmp).val[0];
        Imgproc.GaussianBlur(tmp, dst, new Size(75, 75), 0);//高斯模糊
        Core.MinMaxLocResult minMaxLocResult = Core.minMaxLoc(dst);
        minMaxLocResult.minLoc.x += targetL;
        minMaxLocResult.minLoc.y += targetT;
        minMaxLocResult.maxLoc.x += targetL;
        minMaxLocResult.maxLoc.y += targetT;
        Log.d(TAG, tag + "峰谷2：" + GsonUtil.getJsonString(minMaxLocResult) + " ,v=" + av1);
        parData.average = av1;
        parData.max = (int) minMaxLocResult.maxVal;
        parData.maxPosition = new PointF((float) minMaxLocResult.maxLoc.x, (float) minMaxLocResult.maxLoc.y);
        parData.min = (int) minMaxLocResult.minVal;
        parData.minPosition = new PointF((float) minMaxLocResult.minLoc.x, (float) minMaxLocResult.minLoc.y);
        parData.centerPosition = new PointF((targetL + targetR) / 2, (targetT + targetB) / 2);
        dst.release();
        tmp.release();
        return parData;
    }

    public static PARData calculate(String tag, Bitmap src, int targetL, int targetT, int targetR, int targetB) {
        Log.d(TAG, tag + "ca par " + targetL + " " + targetT + " " + targetR + " " + targetB);
        PARData parData = new PARData();
        if (targetL < 0 || targetT < 0 || targetR > src.getWidth() || targetB > src.getHeight()) {
            Mat mat = new Mat(), gray = new Mat(), dst = new Mat();
            Utils.bitmapToMat(src, mat);

            Imgproc.cvtColor(mat, gray, Imgproc.COLOR_RGB2GRAY);
            int av1 = (int) Core.mean(gray).val[0];
            Imgproc.GaussianBlur(gray, dst, new Size(35, 35), 0);//高斯模糊
            Core.MinMaxLocResult minMaxLocResult = Core.minMaxLoc(dst);
            Log.d(TAG, "峰谷1：" + GsonUtil.getJsonString(minMaxLocResult) + " ,v=" + av1);
            parData.average = av1;
            parData.max = (int) minMaxLocResult.maxVal;
            parData.maxPosition = new PointF((float) minMaxLocResult.maxLoc.x, (float) minMaxLocResult.maxLoc.y);
            parData.min = (int) minMaxLocResult.minVal;
            parData.minPosition = new PointF((float) minMaxLocResult.minLoc.x, (float) minMaxLocResult.minLoc.y);
            parData.centerPosition = new PointF(src.getWidth() / 2, src.getHeight() / 2);
            mat.release();
            dst.release();
            gray.release();
            return parData;
        } else {
            Bitmap tb = Bitmap.createBitmap(src, targetL, targetT, targetR - targetL, targetB - targetT);
            Mat mat = new Mat(), gray = new Mat(), dst = new Mat();
            Utils.bitmapToMat(tb, mat);
            Imgproc.cvtColor(mat, gray, Imgproc.COLOR_RGB2GRAY);
            int av1 = (int) Core.mean(gray).val[0];
            Imgproc.GaussianBlur(gray, dst, new Size(75, 75), 0);//高斯模糊
            Core.MinMaxLocResult minMaxLocResult = Core.minMaxLoc(dst);
            minMaxLocResult.minLoc.x += targetL;
            minMaxLocResult.minLoc.y += targetT;
            minMaxLocResult.maxLoc.x += targetL;
            minMaxLocResult.maxLoc.y += targetT;
            Log.d(TAG, "峰谷2：" + GsonUtil.getJsonString(minMaxLocResult) + " ,v=" + av1);
            parData.average = av1;
            parData.max = (int) minMaxLocResult.maxVal;
            parData.maxPosition = new PointF((float) minMaxLocResult.maxLoc.x, (float) minMaxLocResult.maxLoc.y);
            parData.min = (int) minMaxLocResult.minVal;
            parData.minPosition = new PointF((float) minMaxLocResult.minLoc.x, (float) minMaxLocResult.minLoc.y);
            parData.centerPosition = new PointF((targetL + targetR) / 2, (targetT + targetB) / 2);
            mat.release();
            dst.release();
            gray.release();
            if (tb != null && !tb.isRecycled()) {
                tb.recycle();
            }
            return parData;
        }
    }

    public static PARData calculate(String tag, Bitmap bitmap, RectF rectF) {
        return calculate(tag, bitmap, (int) rectF.left, (int) rectF.top, (int) rectF.right, (int) rectF.bottom);
    }

    public static List<PARData> calculate(String tag, Bitmap bitmap, int x, int y) {
        if (bitmap == null || x == 0 || y == 0) {
            return new ArrayList<>();
        }
        if (bitmap.getWidth() % x > 0 || bitmap.getHeight() % y > 0) {
            Log.i("AE_XXX", tag + "分区不完整，无法分析");
            return new ArrayList<>();
        }
        long starTime = System.currentTimeMillis();
        int xOffset = bitmap.getWidth() / x;
        int yOffset = bitmap.getHeight() / y;
        List<PARData> parDataList = new ArrayList<>();
        Mat mat = new Mat(), gray = new Mat();
        Utils.bitmapToMat(bitmap, mat);
        Imgproc.cvtColor(mat, gray, Imgproc.COLOR_RGB2GRAY);
        for (int i = 0; i < x; i++) {
            for (int j = 0; j < y; j++) {
                parDataList.add(calculateMat(tag, gray, i * xOffset, j * yOffset, (i + 1) * xOffset, (j + 1) * yOffset));
                parDataList.get(parDataList.size() - 1).index = parDataList.size() - 1;
            }
        }
        mat.release();
        gray.release();
        Log.d(TAG, tag + " 分区亮度分析耗时" + (System.currentTimeMillis() - starTime));
        return parDataList;
    }

    public static List<PARData> calculateMat(String tag, Mat grayMat, int x, int y) {
        if (grayMat == null || x == 0 || y == 0) {
            return new ArrayList<>();
        }
        if (grayMat.cols() % x > 0 || grayMat.rows() % y > 0) {
            Log.i("AE_XXX", tag + "分区不完整，无法分析");
            return new ArrayList<>();
        }
        long starTime = System.currentTimeMillis();
        int xOffset = grayMat.cols() / x;
        int yOffset = grayMat.rows() / y;
        List<PARData> parDataList = new ArrayList<>();
        for (int i = 0; i < x; i++) {
            for (int j = 0; j < y; j++) {
                parDataList.add(calculateMat(tag, grayMat, i * xOffset, j * yOffset, (i + 1) * xOffset, (j + 1) * yOffset));
                parDataList.get(parDataList.size() - 1).index = parDataList.size() - 1;
            }
        }
        Log.d(TAG, tag + " 分区亮度分析耗时" + (System.currentTimeMillis() - starTime));
        return parDataList;
    }


//    public static PointF getSuitablePointFromBitmap(Bitmap bitmap, int x, int y, int from, int end) {
//        List<PARData> parDataList = calulate(bitmap, x, y);
//        if (!parDataList.isEmpty() && 0 <= from && from <= end && parDataList.size() > end) {
//            List<PARData> selectedParDataList = new ArrayList<>();
//            for (int i = from; i <= end; i++) {
//                selectedParDataList.add(parDataList.get(i));
//            }
//            if (selectedParDataList.size() > 1) {
//                Collections.sort(selectedParDataList, new Comparator<PARData>() {
//                    @Override
//                    public int compare(PARData o1, PARData o2) {
//                        return o1.average - o2.average;
//                    }
//                });
//                int totalAverage=0;
//                for (int i = 0; i < selectedParDataList.size(); i++) {
//                    totalAverage+=selectedParDataList.get(i).average;
//                }
//                int fixAverage=totalAverage/selectedParDataList.size();
//                for (int i = 0; i < selectedParDataList.size(); i++) {
//
//                }
//
//
//            } else {
//
//                return selectedParDataList.get(0).centerPosition;
//            }
//        }
//
//    }

    //图像增强，会额外消耗一些内存和运算时间
    public static Bitmap getBetterBitmap(String tag, int mFrameWidth, int mFrameHeight, Bitmap bitmap) {
        if (bitmap == null || bitmap.isRecycled()) {
            return null;
        }
        Mat mat = new Mat(), dst = new Mat();
        Utils.bitmapToMat(bitmap, mat);
        List<Mat> mats = new ArrayList<>();
        Core.split(mat, mats);
        mat.release();
        Mat rM = mats.get(0);
        Mat gM = mats.get(1);
        Mat bM = mats.get(2);
        double r_avg = (int) (Core.mean(rM).val[0]);
        double g_avg = (int) (Core.mean(gM).val[0]);
        double b_avg = (int) (Core.mean(bM).val[0]);
        double k = (r_avg + g_avg + b_avg) / 3f;
        double kr = k / r_avg;
        double kg = k / g_avg;
        double kb = k / b_avg;
        Mat rM1 = new Mat();
        Mat gM1 = new Mat();
        Mat bM1 = new Mat();

        Core.addWeighted(rM, kr, rM, 0, 0, rM1);
        rM.release();
        mats.set(0, rM1);
        Core.addWeighted(gM, kg, gM, 0, 0, gM1);
        gM.release();
        mats.set(1, gM1);
        Core.addWeighted(bM, kb, bM, 0, 0, bM1);
        bM.release();
        mats.set(2, bM1);
        Core.merge(mats, dst);

        for (Mat tMat : mats) {
            tMat.release();
        }
        Bitmap mCacheBitmap = Bitmap.createBitmap(mFrameWidth, mFrameHeight, Bitmap.Config.ARGB_8888);
        Utils.matToBitmap(dst, mCacheBitmap);
        dst.release();
        return mCacheBitmap;
    }

}


