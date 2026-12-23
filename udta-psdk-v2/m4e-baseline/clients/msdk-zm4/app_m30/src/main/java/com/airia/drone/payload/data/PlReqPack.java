package com.airia.drone.payload.data;

import com.tencent.mars.xlog.Log;

import java.nio.ByteBuffer;

public class PlReqPack {
    private byte[] zhentou = {(byte) 0xAA, (byte) 0xBB,(byte) 0xCC, (byte) 0xDD,(byte) 0xEE, (byte) 0xFF};

    private byte[] bagnum = new byte[4];
    private byte[] bagid = new byte[8];
    private byte[] bagoffest = new byte[4];
    private byte[] bagcontent;
    private byte[] baglength = new byte[4];

    public byte[] getBaglength() {
        return baglength;
    }

    public PlReqPack() {
    }

    public PlReqPack(int bagnum, long bagid, int bagoffest, byte[] bagcontent, int baglength) {
        this.bagnum = intToByteArray(bagnum);
        this.bagid = longToByteArray(bagid);
        this.bagoffest = intToByteArray(bagoffest);
        this.bagcontent = bagcontent;
        this.baglength = intToByteArray(baglength);
    }

    public void setBaglength(int baglength) {
        this.baglength = intToByteArray(baglength);
    }

    public byte[] getZhentou() {
        return zhentou;
    }

    public void setZhentou(byte[] zhentou) {
        this.zhentou = zhentou;
    }

    public byte[] getBagnum() {
        return bagnum;
    }

    public void setBagnum(int bagnum) {
        this.bagnum = intToByteArray(bagnum);
    }

    public byte[] getBagid() {
        return bagid;
    }

    public void setBagid(long bagid) {
        this.bagid = longToByteArray(bagid);
    }

    public byte[] getBagoffest() {
        return bagoffest;
    }

    public void setBagoffest(int bagoffest) {
        this.bagoffest = intToByteArray(bagoffest);
    }

    public byte[] getBagcontent() {
        return bagcontent;
    }

    public void setBagcontent(byte[] bagcontent) {
        this.bagcontent = bagcontent;
    }

    public static byte[] longToByteArray(long number) {
        // 使用 ByteBuffer 来进行转换
        ByteBuffer buffer = ByteBuffer.allocate(Long.BYTES);
        buffer.putLong(number);
        return buffer.array();
    }

    public static byte[] intToByteArray(int number) {
        // 使用 ByteBuffer 来进行转换
        ByteBuffer buffer = ByteBuffer.allocate(Integer.BYTES);
        buffer.putInt(number);
        return buffer.array();
    }

    public byte[] reverseByteArray(byte[] array) {
        int length = array.length;
        byte[] reversedArray = new byte[length];

        for (int i = 0; i < length; i++) {
            reversedArray[i] = array[length - 1 - i];
        }
        return reversedArray;
    }

    /**
     * 数据多分包
     *
     * @return
     */
    public byte[] getall() {
        byte[] mergedArray = new byte[zhentou.length + baglength.length + bagnum.length + bagid.length + bagoffest.length + bagcontent.length + 1];
        System.arraycopy(zhentou, 0, mergedArray, 0, zhentou.length);
        System.arraycopy(reverseByteArray(baglength), 0, mergedArray, zhentou.length, baglength.length);
        System.arraycopy(reverseByteArray(bagnum), 0, mergedArray, zhentou.length + baglength.length, bagnum.length);
        System.arraycopy(reverseByteArray(bagid), 0, mergedArray, zhentou.length + baglength.length + bagnum.length, bagid.length);
        System.arraycopy(reverseByteArray(bagoffest), 0, mergedArray, zhentou.length + baglength.length + bagnum.length + bagid.length, bagoffest.length);

        byte[] respFlag = {0};
        System.arraycopy(reverseByteArray(respFlag), 0, mergedArray, zhentou.length + baglength.length + bagnum.length + bagid.length + bagoffest.length, respFlag.length);
        System.arraycopy(bagcontent, 0, mergedArray, zhentou.length + baglength.length + bagnum.length + bagid.length + bagoffest.length + respFlag.length, bagcontent.length);
        /* Log.i("AiriaFlightController", bytesToHexString(mergedArray) + " zhentou " + bytesToHexString(zhentou) + " 包长 "
                + bytesToHexString(baglength) + " 包总数 " + bytesToHexString(bagnum) + " 包id " + bytesToHexString(bagid) + " 包偏移 "
                + bytesToHexString(bagoffest) + " 包内容 " + bytesToHexString(bagcontent));
        Log.i("AiriaFlightController", bytesToHexString(mergedArray) + " zhentou " + zhentou.length + " 包长 "
                + baglength.length + " 包总数 " + bagnum.length + " 包id " + bagid.length + " 包偏移 "
                + bagoffest.length + " 包内容 " + bagcontent.length); */
        return mergedArray;

    }


    private static String bytesToHexString(byte[] bytes) {
        StringBuilder hexStringBuilder = new StringBuilder();
        for (byte b : bytes) {
            hexStringBuilder.append(String.format("%02X", b));
        }
        return hexStringBuilder.toString();
    }

}
