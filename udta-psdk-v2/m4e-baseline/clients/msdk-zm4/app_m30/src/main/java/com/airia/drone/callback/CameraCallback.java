package com.airia.drone.callback;

public interface CameraCallback {
    /**
     * 拍照中状态监听回调
     */
    void shooting();

    /**
     * 生成照片回调接口
     *
     * @param mediaIndex  GeneratedMediaFileInfo的index
     * @param fileSize    GeneratedMediaFileInfo的大小
     * @param timeCreated GeneratedMediaFileInfo的创建时间
     * @param imageType   GeneratedMediaFileInfo的dcf_type:ZOOM,WIDE,INFRARED,SUPER_RESOLUTION
     * @param dirNo       GeneratedMediaFileInfo的上级目录编号
     * @param fileNo      GeneratedMediaFileInfo的该文件的编号
     */
    void onNewPhoto(int mediaIndex, long fileSize, String timeCreated, int imageType, int dirNo, int fileNo);


    /**
     * 生成红外照片回调接口
     *
     * @param mediaIndex  GeneratedMediaFileInfo的index
     * @param fileSize    GeneratedMediaFileInfo的大小
     * @param timeCreated GeneratedMediaFileInfo的创建时间
     * @param imageType   GeneratedMediaFileInfo的dcf_type:ZOOM,WIDE,INFRARED,SUPER_RESOLUTION
     * @param dirNo       GeneratedMediaFileInfo的上级目录编号
     * @param fileNo      GeneratedMediaFileInfo的该文件的编号
     */
    void onNewThermalPhoto(int mediaIndex, long fileSize, String timeCreated, int imageType, int dirNo, int fileNo);


}
