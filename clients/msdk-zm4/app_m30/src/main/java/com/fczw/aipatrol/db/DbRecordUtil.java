package com.fczw.aipatrol.db;

import android.content.Context;

import com.airia.drone.application.App;
import com.fczw.aipatrol.data.TaskDataBean;
import com.fczw.aipatrol.db.gen.DaoMaster;
import com.fczw.aipatrol.db.gen.DaoSession;
import com.fczw.aipatrol.db.gen.TaskFinishRecordDao;
import com.fczw.aipatrol.util.DateOrTimeFormatUtil;
import com.fczw.aipatrol.util.FileUtil;
import com.fczw.aipatrol.util.GsonUtil;
import com.fczw.authchecklib.CheckClient;
import com.tencent.mars.xlog.Log;

import org.greenrobot.greendao.database.Database;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public class DbRecordUtil {

    private final static String TAG = "DbRecordUtil";
    private static DaoSession daoSession;
    private static TaskFinishRecord nextDownloadRecord = null;
    private static TaskFinishRecord nextUploadRecord = null;
    //原始数据库名称
    public static final String OLD_DB_NAME = "taskRecordM30.db";
    //各项目数据库名称
    public static final String NEW_DB_NAME = "taskRecordV5_ahhn.db";


    public static void init(Context context) {
        String externalDbPath = App.getInstance().getDbFolderPath();
        File dbDir = new File(externalDbPath);
        if (!dbDir.exists()) {
            dbDir.mkdirs();
        }
        String originalPath = "/data/data/com.airia.drone/databases/" + OLD_DB_NAME;
        String originalExternalPath = externalDbPath + OLD_DB_NAME;
        String newPath = externalDbPath + NEW_DB_NAME;
        File newFile = new File(newPath);
        if (!newFile.exists()) {
            try {
                newFile.createNewFile();
            } catch (IOException e) {
                Log.printErrStackTrace(TAG, e, "创建新数据库文件失败");
            }
            if (new File(originalExternalPath).exists()) {
                FileUtil.copyFile(originalExternalPath, newPath);
                Log.i(TAG, "拷贝原外部数据库文件到新的位置");
            } else if (new File(originalPath).exists()) {
                FileUtil.copyFile(originalPath, newPath);
                Log.i(TAG, "拷贝原内部数据库文件到新的位置");
            } else {
                Log.i(TAG, "未有原数据库存在，不做数据处理");
            }
        } else {
            Log.i(TAG, "已有最新项目数据库存在，不再做数据处理");
        }
        if (new File(originalPath).exists()) {
            File file = new File(newPath);
            if (!file.exists()) {

                FileUtil.copyFile(originalPath, newPath);
                Log.i(TAG, "拷贝原数据库文件到新的位置");
            }
        }
        Log.i(TAG, "数据库初始化");
        DaoMaster.DevOpenHelper helper = new DaoMaster.DevOpenHelper(context, externalDbPath + NEW_DB_NAME);
        Database db = helper.getEncryptedWritableDb(CheckClient.getVK());
        DaoMaster daoMaster = new DaoMaster(db);
        daoSession = daoMaster.newSession();
        Log.i(TAG, "数据库初始化成功");

    }

    //存在数据库版本降级等原因造成数据库初始化失败的情况，则先删除已经存在的数据库后再重新初始化
    public static void clearDb2ReInit(Context context) {
        String externalDbPath = App.getInstance().getDbFolderPath();
        String originalPath = "/data/data/com.airia.drone/databases/" + OLD_DB_NAME;
        String originalExternalPath = externalDbPath + OLD_DB_NAME;
        String newPath = externalDbPath + NEW_DB_NAME;
        File originalFile = new File(originalPath);
        File originalExternalFile = new File(originalExternalPath);
        File newFile = new File(newPath);
        if (originalFile.exists()) {
            try {
                File backFile = new File(originalExternalPath.replace(".db",
                        "_backup" + DateOrTimeFormatUtil.getTimeNameTmp(System.currentTimeMillis()) + ".db"));
                backFile.mkdirs();
                FileUtil.copyFile(originalPath, backFile.getAbsolutePath());
            } catch (Exception e) {
                Log.i(TAG, "clearDb2ReInit 备份：" + originalPath + "异常");
            }
            boolean d = originalFile.delete();
            Log.i(TAG, "clearDb2ReInit 删除：" + originalPath + (d ? "成功" : "失败"));
        }
        if (originalExternalFile.exists()) {
            try {
                File backFile = new File(originalExternalPath.replace(".db",
                        "_backup" + DateOrTimeFormatUtil.getTimeNameTmp(System.currentTimeMillis()) + ".db"));
                backFile.mkdirs();
                FileUtil.copyFile(originalExternalPath, backFile.getAbsolutePath());
            } catch (Exception e) {
                Log.i(TAG, "clearDb2ReInit 备份：" + originalExternalPath + "异常");
            }
            boolean d = originalExternalFile.delete();
            Log.i(TAG, "clearDb2ReInit 删除：" + originalExternalPath + (d ? "成功" : "失败"));
        }
        if (newFile.exists()) {
            try {
                File newBackFile = new File(newPath.replace(".db",
                        "_backup" + DateOrTimeFormatUtil.getTimeNameTmp(System.currentTimeMillis()) + ".db"));
                newBackFile.mkdirs();
                FileUtil.copyFile(newPath, newBackFile.getAbsolutePath());
            } catch (Exception e) {
                Log.i(TAG, "clearDb2ReInit 备份：" + newPath + "异常");
            }
            boolean d = newFile.delete();
            Log.i(TAG, "clearDb2ReInit 删除：" + newPath + (d ? "成功" : "失败"));
        }
        init(context);
    }


    public static boolean insertOrReplaceTaskFinishRecord(TaskFinishRecord taskFinishRecord) {
        if (daoSession == null) {
            Log.i(TAG, "数据库 更新数据失败 null session ");
            return false;
        }

        try {
            FileUtil.printLongText(TAG, "数据库更新数据  a taskFinishRecord:"
                    + GsonUtil.getJsonString(taskFinishRecord));
            Log.i(TAG, "insertOrReplace taskFinishRecord result:" + daoSession.insertOrReplace(taskFinishRecord));
            nextDownloadRecord = null;
            nextUploadRecord = null;
            return true;
        } catch (Exception e) {
            Log.printErrStackTrace(TAG, e,
                    " insertOrReplaceTaskFinishRecord " + taskFinishRecord.getTaskNO());
            return false;
        }
    }


    public static boolean removeTaskFinishRecord(TaskFinishRecord taskFinishRecord) {
        if (daoSession == null) {
            Log.i(TAG, "数据库 删除数据失败 null session ");
            return false;
        }

        try {
            FileUtil.printLongText(TAG, "数据库删除数据  a taskFinishRecord:"
                    + GsonUtil.getJsonString(taskFinishRecord));
            daoSession.delete(taskFinishRecord);
            nextDownloadRecord = null;
            nextUploadRecord = null;
            return true;
        } catch (Exception e) {
            Log.printErrStackTrace(TAG, e,
                    " removeTaskFinishRecord " + taskFinishRecord.getTaskNO());
            return false;
        }
    }

    public static void resetOneUploadRecord() {
        try {
            List<TaskFinishRecord> taskFinishRecords = DbRecordUtil.getAllTaskFinishRecord();
            if (!taskFinishRecords.isEmpty()) {
                for (TaskFinishRecord taskFinishRecord : taskFinishRecords) {
                    List<TaskDataBean> taskDataBeanList = taskFinishRecord.returnTaskDataBeanList();
                    boolean isReset = false;
                    for (TaskDataBean dataBean : taskDataBeanList) {
                        if (dataBean.isDownloaded()) {
                            dataBean.setUploaded(false);
                            dataBean.setDownloaded(false);
                            isReset = true;
                        }
                    }

                    taskFinishRecord.setTotalTaskDataList(GsonUtil.getJsonString(taskDataBeanList));
                    DbRecordUtil.insertOrReplaceTaskFinishRecord(taskFinishRecord);
                    if (isReset) {
                        break;
                    }
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public static void resetAllUploadRecord() {
        try {
            List<TaskFinishRecord> taskFinishRecords = DbRecordUtil.getAllTaskFinishRecord();
            if (!taskFinishRecords.isEmpty()) {
                for (TaskFinishRecord taskFinishRecord : taskFinishRecords) {
                    List<TaskDataBean> taskDataBeanList = taskFinishRecord.returnTaskDataBeanList();
                    for (TaskDataBean dataBean : taskDataBeanList) {
                        if (dataBean.isDownloaded()) {
                            dataBean.setUploaded(false);
                            dataBean.setDownloaded(false);
                        }
                    }
                    for (TaskDataBean dataBean : taskDataBeanList) {
                        Log.i(TAG, "resetAllUploadRecord isDownloaded:" + dataBean.isDownloaded() + " isUploaded " + dataBean.isUploaded());
                    }
                    taskFinishRecord.setTotalTaskDataList(GsonUtil.getJsonString(taskDataBeanList));
                    DbRecordUtil.insertOrReplaceTaskFinishRecord(taskFinishRecord);
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public static List<TaskFinishRecord> getAllTaskFinishRecord() {
        if (daoSession == null) {
            return new ArrayList<>();
        }
        try {
            return daoSession.getTaskFinishRecordDao().loadAll();
        } catch (Exception e) {
            Log.printErrStackTrace(TAG, e, " getAllTaskFinishRecord ");
        }
        return new ArrayList<>();
    }

    public static List<TaskFinishRecord> getAllTaskNotWayPointMissionRecord() {
        if (daoSession == null) {
            return new ArrayList<>();
        }
        try {
            return daoSession.getTaskFinishRecordDao().queryBuilder()
                    .where(TaskFinishRecordDao.Properties.Finished.eq(true))
                    .where(TaskFinishRecordDao.Properties.NotWayPointMission.eq(true)).list();
        } catch (Exception e) {
            Log.printErrStackTrace(TAG, e, " getAllTaskNotWayPointMissionRecord ");
        }
        return new ArrayList<>();
    }

    public static TaskFinishRecord queryTaskFinishRecord(String taskNO) {
        if (daoSession == null) {
            return null;
        }
        try {
            List<TaskFinishRecord> taskFinishRecords =
                    daoSession.getTaskFinishRecordDao().queryBuilder()
                            .where(TaskFinishRecordDao.Properties.TaskNO.eq(taskNO)).list();
            if (taskFinishRecords != null && !taskFinishRecords.isEmpty()) {
                return taskFinishRecords.get(0);
            }
        } catch (Exception e) {
            Log.printErrStackTrace(TAG, e, " queryTaskFinishRecord " + taskNO);
        }
        return null;
    }


    public static TaskFinishRecord getNextGridLineTaskFinishRecord() {
        List<TaskFinishRecord> taskFinishRecordList = null;
        try {
            taskFinishRecordList =
                    daoSession.getTaskFinishRecordDao()
                            .queryBuilder()
                            .where(TaskFinishRecordDao.Properties.Finished.eq(true))
                            .where(TaskFinishRecordDao.Properties.NotWayPointMission.eq(true))
                            .where(TaskFinishRecordDao.Properties.LineTowerTaskDataInJsonString.notEq(""))
                            .where(TaskFinishRecordDao.Properties.LineTowerTaskDataInJsonString.isNotNull())
                            .list();
            Log.i(TAG, "查询到覆盖式拍照任务记录，记录总数量为" +
                    (taskFinishRecordList == null ? 0 : taskFinishRecordList.size()));
        } catch (Exception e) {
            Log.printErrStackTrace(TAG, e, " getAllGridLineTaskFinishRecords ");
            return null;
        }
        if (taskFinishRecordList == null || taskFinishRecordList.isEmpty()) {
            return null;
        } else {
            return taskFinishRecordList.get(0);
        }
    }

    /**
     * @param downloadOrUpload true: need download ,false: need upload
     * @return
     */
    public static TaskFinishRecord getNextUnFinishTaskFinishRecord(boolean downloadOrUpload) {
        if (daoSession == null) {
            return null;
        }
        if (downloadOrUpload && nextDownloadRecord != null) {
            return nextDownloadRecord;
        } else if (!downloadOrUpload && nextUploadRecord != null) {
            return nextUploadRecord;
        }
        List<TaskFinishRecord> taskFinishRecordList = null;
        try {
            taskFinishRecordList =
                    daoSession.getTaskFinishRecordDao()
                            .queryBuilder()
                            .where(TaskFinishRecordDao.Properties.Finished.eq(false))
                            .list();
            Log.i(TAG, "查询到任务记录，记录总数量为" +
                    (taskFinishRecordList == null ? 0 : taskFinishRecordList.size()));
        } catch (Exception e) {
            Log.printErrStackTrace(TAG, e, " getAllUnFinishTaskFinishRecords ");
            if (downloadOrUpload) {
                nextDownloadRecord = null;
            } else {
                nextUploadRecord = null;
            }
            return null;
        }

        if (taskFinishRecordList == null || taskFinishRecordList.isEmpty()) {
            nextUploadRecord = null;
            nextDownloadRecord = null;
            return null;
        }
        for (TaskFinishRecord taskFinishRecord : taskFinishRecordList) {
            if (downloadOrUpload && taskFinishRecord.needDownload()) {
                nextDownloadRecord = taskFinishRecord;
                return taskFinishRecord;
            } else if ((!downloadOrUpload) && taskFinishRecord.needUpload()) {
                nextUploadRecord = taskFinishRecord;
                return taskFinishRecord;
            }
        }
        if (downloadOrUpload) {
            nextDownloadRecord = null;
        } else {
            nextUploadRecord = null;
        }
        return null;
    }


}
