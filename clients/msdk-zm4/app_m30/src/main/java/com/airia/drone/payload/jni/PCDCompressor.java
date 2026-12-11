package com.airia.drone.payload.jni;

import java.util.ArrayList;
import java.util.List;

public class PCDCompressor {
    private long nativeHandle;

    static {
        System.loadLibrary("pcd_compressor");
    }

    public PCDCompressor() {
        nativeHandle = createNativeObject();
    }

    /**
     * Compress a list of 3D points with RGB color into a byte array
     * @param points List of 3D points with RGB color
     * @return Compressed byte array, or null if compression failed
     */
    public byte[] compress(List<PointXYZRGB> points) {
        if (points == null || points.isEmpty()) {
            return new byte[0];
        }
        return nativeCompress(nativeHandle, points);
    }

    /**
     * Decompress a byte array into a list of 3D points with RGB color
     * @param data Compressed byte array
     * @return List of decompressed 3D points, or empty list if decompression failed
     */
    public List<PointXYZRGB> decompress(byte[] data) {
        if (data == null || data.length == 0) {
            return new ArrayList<>();
        }
        return nativeDecompress(nativeHandle, data);
    }

    public void decompress(String filePath, int pointNumPerCallback, DecompressDataCallback callback) {
        nativeDecompressFile(nativeHandle, filePath, pointNumPerCallback, callback);
    }

    @Override
    protected void finalize() throws Throwable {
        try {
            if (nativeHandle != 0) {
                destroyNativeObject(nativeHandle);
                nativeHandle = 0;
            }
        } finally {
            super.finalize();
        }
    }

    // Native methods
    private native long createNativeObject();
    private native void destroyNativeObject(long handle);
    private native byte[] nativeCompress(long handle, List<PointXYZRGB> points);
    private native List<PointXYZRGB> nativeDecompress(long handle, byte[] data);
    private native void nativeDecompressFile(long handle, String filePath, int pointNumPerCallback, DecompressDataCallback callback);
}