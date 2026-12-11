package com.fczw.aipatrol.util;

import android.graphics.Bitmap;
import android.graphics.Color;

import androidx.annotation.NonNull;

import com.amap.api.maps.model.LatLng;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import java.util.EnumMap;
import java.util.Map;

public class QRCodeGenerator {

    public interface QRCodeCallBack {
        void onSuccess(@NonNull Bitmap image);
        void onError(@NonNull Exception e);
    }

    public static void generateQRCodeFromURI(final LatLng latLng, final int width, final int height, final QRCodeCallBack qrCodeCallBack) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    String content = "https://uri.amap.com/marker?position="
                            +latLng.latitude+","
                            +latLng.longitude;
                    // 设置二维码参数
                    Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
                    hints.put(EncodeHintType.CHARACTER_SET, "UTF-8"); // 设置编码
                    hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.H); // 设置容错率
                    hints.put(EncodeHintType.MARGIN, 1); // 设置边距

                    QRCodeWriter qrCodeWriter = new QRCodeWriter();
                    BitMatrix bitMatrix = qrCodeWriter.encode(content, BarcodeFormat.QR_CODE, width, height, hints);

                    int bitmapWidth = bitMatrix.getWidth();
                    int bitmapHeight = bitMatrix.getHeight();
                    Bitmap bitmap = Bitmap.createBitmap(bitmapWidth, bitmapHeight, Bitmap.Config.RGB_565);

                    // 将BitMatrix转换为Bitmap
                    for (int x = 0; x < bitmapWidth; x++) {
                        for (int y = 0; y < bitmapHeight; y++) {
                            bitmap.setPixel(x, y, bitMatrix.get(x, y) ? Color.BLACK : Color.WHITE);
                        }
                    }

                    // 在主线程上调用回调
                    if (qrCodeCallBack != null) {
                        qrCodeCallBack.onSuccess(bitmap);
                    }
                } catch (WriterException e) {
                    e.printStackTrace();
                    // 在主线程上调用回调
                    if (qrCodeCallBack != null) {
                        qrCodeCallBack.onError(e);
                    }
                }
            }
        }).start();
    }
}