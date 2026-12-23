package org.udta.fieldvision;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.ReaderException;
import com.google.zxing.Result;
import com.google.zxing.ResultPoint;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;

final class GroundMarkerReader {
    private final QRCodeReader reader = new QRCodeReader();

    GroundMarker read(byte[] yuv, int width, int height, long capturedAt) {
        try {
            PlanarYUVLuminanceSource image = new PlanarYUVLuminanceSource(
                yuv, width, height, 0, 0, width, height, false);
            Result result = reader.decode(new BinaryBitmap(new HybridBinarizer(image)));
            ResultPoint[] points = result.getResultPoints();
            if (!GroundMarker.CODE.equals(result.getText()) || points.length < 3) return null;
            ResultPoint diagonal = new ResultPoint(
                points[0].getX() + points[2].getX() - points[1].getX(),
                points[0].getY() + points[2].getY() - points[1].getY());
            double left = Math.min(Math.min(points[0].getX(), points[2].getX()),
                                   Math.min(points[1].getX(), diagonal.getX()));
            double top = Math.min(Math.min(points[0].getY(), points[2].getY()),
                                  Math.min(points[1].getY(), diagonal.getY()));
            double right = Math.max(Math.max(points[0].getX(), points[2].getX()),
                                    Math.max(points[1].getX(), diagonal.getX()));
            double bottom = Math.max(Math.max(points[0].getY(), points[2].getY()),
                                     Math.max(points[1].getY(), diagonal.getY()));
            if (left < 0 || top < 0 || right >= width || bottom >= height
                    || right - left < 12 || bottom - top < 12) return null;
            return new GroundMarker(left / width, top / height, right / width, bottom / height, capturedAt);
        } catch (ReaderException absent) {
            return null;
        } finally {
            reader.reset();
        }
    }
}
