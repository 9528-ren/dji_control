package cn.maicro.util;


import com.fczw.aipatrol.data.PreviewImageTimeAndIndexData;
import com.fczw.aipatrol.data.TaskDataBean;
import com.fczw.aipatrol.db.TaskFinishRecord;

import java.util.List;

/**
 * 本类主要集中处理航点任务过程中的任务处理记录
 * 1.收集待用的TaskDataBean的列表
 * 2.拍照时关联taskDataBean
 * 3.截图关联到TaskDataBean
 * 4.照片生成时关联taskDataBean
 * 5.任务结束后更新任务记录到数据库
 */
public class WpMissionRecordHandler {
    //本次任务记录
    private TaskFinishRecord tmpTaskFinishRecord;

    //每一架次飞行的截图存放位置和拍过的照片index的记录，需要注意，一个任务可能需要多个架次才能飞完
    private PreviewImageTimeAndIndexData currentPreviewImageTimeAndIndexData;

    //当前关联拍照点记录，可用于拍照发生后确定正在进行的拍照点的TaskDataBean
    private TaskDataBean currentTaskDataBean;

    //上一个未处理的拍照点记录，这里需要说明下：拍照状态与生成照片的回调并不一定能顺序发生
    private TaskDataBean cachePreTaskDataBean;

    private List<TaskDataBean> finishedTaskDataBeanList;

    //截图存放目录
    private String previewFolderPath;

    public void setTotalTaskDataBeanList(List<TaskDataBean> taskDataBeanList) {

    }


}
