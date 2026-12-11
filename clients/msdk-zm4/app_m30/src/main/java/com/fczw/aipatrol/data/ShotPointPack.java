package com.fczw.aipatrol.data;

public class ShotPointPack {
    //预览图
    public String ApreviewFile;

    //是否在航线编辑确认过程中被软删除
    public boolean Bdeleted = false;

    public long indexInDji;

    //照片大小，精准筛选
    public long fileSize;

    //v4回调的照片创建时间
    public long timeCreated;

    //V5回调的照片创建时间
    public String timeString;

    //回调发生时记录的app时间，粗筛用
    public long recordTime;
    public long shootTime;

    public Integer imageType;
    public Integer dirNo;
    public Integer fileNo;

    @Override
    public String toString() {
        return "ShotPointPack{" +
                "ApreviewFile='" + ApreviewFile + '\'' +
                ", Bdeleted=" + Bdeleted +
                ", indexInDji=" + indexInDji +
                ", fileSize=" + fileSize +
                ", timeCreated=" + timeCreated +
                ", timeString='" + timeString + '\'' +
                ", recordTime=" + recordTime +
                ", shootTime=" + shootTime +
                ", imageType=" + imageType +
                ", dirNo=" + dirNo +
                ", fileNo=" + fileNo +
                '}';
    }
}
