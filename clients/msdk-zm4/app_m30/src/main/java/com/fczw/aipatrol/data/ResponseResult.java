package com.fczw.aipatrol.data;

import android.text.TextUtils;

import com.airia.drone.application.App;
import com.fczw.aipatrol.data.status.TaskMode;
import com.tencent.mars.xlog.Log;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class ResponseResult<T> {


    /**
     * code : 200
     * err : false
     * msg : OK
     * data : {"worker_name":"作业人员","worker_avatar":"作业人员头像URL","org_name":"单位组织名称","auth_token":"授权token"}
     */

    private int code;
    private boolean err;
    private String msg;


    /**
     * worker_name : 作业人员
     * worker_avatar : 作业人员头像URL
     * org_name : 单位组织名称
     * auth_token : 授权token
     */

    private DataBean<T> data;


    /**
     * list : [{"task_id":1,"task_no":"任务单号","task_type":"精细巡检","org_name":"单位组织名称","charger_name":"负责人","worker_name":"作业人员","drone_sn":"无人机序列号","started_at":"2021/12/13 09:00","ended_at":"2021/12/13 18:00","task_status":"审批通过","air_lines":[{"line_id":1,"line_name":"线路名称","line_file":"/home/media/1.xml","towers":[{"tower_id":1,"tower_no":"杆塔编号","tower_file":"/home/media/1.xml","longitude":"经度","latitude":"纬度"}]}]}]
     * next_list_id : 6
     */


    public int getCode() {
        return code;
    }

    public void setCode(int code) {
        this.code = code;
    }

    public boolean isErr() {
        return err;
    }

    public void setErr(boolean err) {
        this.err = err;
    }

    public String getMsg() {
        return msg;
    }

    public void setMsg(String msg) {
        this.msg = msg;
    }

    public DataBean<T> getData() {
        return data;
    }

    public void setData(DataBean<T> data) {
        this.data = data;
    }


    public static class DataBean<T> {
        private String worker_name;
        private String worker_avatar;
        private String org_name;
        private String auth_token;
        private String name;

        private String img_notify_url;

        private int next_list_id;

        private int next_id;

        /**
         * media_id : 074dcd877193e4e3f05acb08033316b4
         * media_name : 220kV许清线#18.trl
         */

        private String media_id;
        private String image_id;
        private String sign;
        private String media_name;

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public String getImg_notify_url() {
            return img_notify_url;
        }

        public void setImg_notify_url(String img_notify_url) {
            this.img_notify_url = img_notify_url;
        }

        public String getMedia_id() {
            return media_id;
        }

        public void setMedia_id(String media_id) {
            this.media_id = media_id;
        }

        public String getMedia_name() {
            return media_name;
        }

        public void setMedia_name(String media_name) {
            this.media_name = media_name;
        }

        public void setSign(String sign) {
            this.sign = sign;
        }

        public String getSign() {
            return sign;
        }

        public String getImage_id() {
            return image_id;
        }

        public void setImage_id(String image_id) {
            this.image_id = image_id;
        }

        /**
         * task_id : 1
         * task_no : 任务单号
         * task_type : 精细巡检
         * org_name : 单位组织名称
         * charger_name : 负责人
         * worker_name : 作业人员
         * drone_sn : 无人机序列号
         * started_at : 2021/12/13 09:00
         * ended_at : 2021/12/13 18:00
         * task_status : 审批通过
         * air_lines : [{"line_id":1,"line_name":"线路名称","line_file":"/home/media/1.xml","towers":[{"tower_id":1,"tower_no":"杆塔编号","tower_file":"/home/media/1.xml","longitude":"经度","latitude":"纬度"}]}]
         */

        private List<T> list;

        public int getNext_list_id() {
            return next_list_id;
        }

        public void setNext_list_id(int next_list_id) {
            this.next_list_id = next_list_id;
        }

        public int getNext_id() {
            return next_id;
        }

        public void setNext_id(int next_id) {
            this.next_id = next_id;
        }

        public List<T> getList() {
            return list;
        }

        public void setList(List<T> list) {
            this.list = list;
        }

        public String getWorker_name() {
            return worker_name;
        }

        public void setWorker_name(String worker_name) {
            this.worker_name = worker_name;
        }

        public String getWorker_avatar() {
            return worker_avatar;
        }

        public void setWorker_avatar(String worker_avatar) {
            this.worker_avatar = worker_avatar;
        }

        public String getOrg_name() {
            return org_name;
        }

        public void setOrg_name(String org_name) {
            this.org_name = org_name;
        }

        public String getAuth_token() {
            return auth_token;
        }

        public void setAuth_token(String auth_token) {
            this.auth_token = auth_token;
        }

        public List<TaskInfo> getConvertedTaskInfo() {
            if (list == null || list.isEmpty()) {
                return new ArrayList<>();
            }

            List<TaskInfo> taskInfos = new ArrayList<>();
            for (T o : list) {
                taskInfos.add(((TaskInfoBean) o).getConvertedTaskInfo());
            }
            return taskInfos;
        }

    }


    public static class WorkLineBean {


        /**
         * id : 1
         * name : 220kV东峰线
         * voltage : 550
         */

        private long id;
        private String name;
        private int voltage;

        public long getId() {
            return id;
        }

        public void setId(long id) {
            this.id = id;
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public int getVoltage() {
            return voltage;
        }

        public void setVoltage(int voltage) {
            this.voltage = voltage;
        }
    }


    public static class TowerInfoBean {


        /**
         * id : 1
         * tower_no : #001
         * longitude : 118.91249039
         * latitude : 32.02879403
         * dist : 66.668854m
         */

        private long id;
        private String tower_no;
        private String longitude;
        private String latitude;
        private String dist;

        public long getId() {
            return id;
        }

        public void setId(long id) {
            this.id = id;
        }

        public String getTower_no() {
            return tower_no;
        }

        public void setTower_no(String tower_no) {
            this.tower_no = tower_no;
        }

        public String getLongitude() {
            return longitude;
        }

        public void setLongitude(String longitude) {
            this.longitude = longitude;
        }

        public String getLatitude() {
            return latitude;
        }

        public void setLatitude(String latitude) {
            this.latitude = latitude;
        }

        public String getDist() {
            return dist;
        }

        public void setDist(String dist) {
            this.dist = dist;
        }
    }

    public static class TaskInfoBean {
        private long task_id;
        private String task_no;
        private String task_name;
        private Integer task_mode = 1;
        private String task_mode_str;
        private int scene_id;
        private String scene_name;
        private int source; // 1 平台，2 App
        private int task_status;
        private String task_status_str;
        private Integer created_at;
        private String created_at_str;


        private String org_name;
        private String charger_name;
        private String[] workers;
        private String drone_sn;
        private Integer started_at;
        private Integer ended_at;

        private List<AirLinesBean> task_lines;
        private String started_at_str;
        private String ended_at_str;
        private String media_bucket;

        private String[] shoot_name;

        public TaskInfo getConvertedTaskInfo() {
            TaskInfo taskInfo = new TaskInfo();
            taskInfo.setAreCollectionTask(task_mode == TaskMode.TASK_MODE_POINT_RECORDER.mode);//确定是不是采点任务
            taskInfo.setAssignedWorker(workers);
            taskInfo.setAssignedWorkerLeader(charger_name);
            taskInfo.setPatrolDroneName(drone_sn);
            taskInfo.setScene_id(scene_id);
            taskInfo.setScene_name(scene_name);
            taskInfo.setMedia_bucket(media_bucket);
            taskInfo.setTask_id(task_id);
            taskInfo.setTaskStatus(task_status);
            if (task_lines != null && !task_lines.isEmpty()) {
                List<String> lineNames = new ArrayList<>();
                List<Long> lineIds = new ArrayList<>();
                List<TowerPointData> towerPointDataList = new ArrayList<>();
                List<AirLinesBean.TowersBean> towerList = new ArrayList<>();
                List<String> towerNames = new ArrayList<>();
                List<Long> towerIDs = new ArrayList<>();
                for (int i = 0; i < task_lines.size(); i++) {
                    lineNames.add(task_lines.get(i).line_name);
                    lineIds.add(task_lines.get(i).line_id);
                    if (task_lines.get(i).towers != null && !task_lines.get(i).towers.isEmpty()) {
                        if (source == 1) {
                            taskInfo.setCollectionWithTower(true);
                        }
                        for (AirLinesBean.TowersBean tower : task_lines.get(i).towers) {
                            String fileName = task_mode != TaskMode.TASK_MODE_POINT_RECORDER.mode ? (TextUtils.isEmpty(tower.filename) ? task_lines.get(i).line_name + App.APPEND_STR + tower.tower_no + ".json" : tower.filename) : null;
                            String localFilePath = null;
                            if (task_mode != TaskMode.TASK_MODE_POINT_RECORDER.mode && !TextUtils.isEmpty(fileName)) {
                                localFilePath = App.getInstance().getPointFolderPath() + "/"
                                        + task_lines.get(i).line_name + "/" + fileName;
                            }
                            towerPointDataList.add(new TowerPointData(
                                    tower.tower_no,
                                    task_lines.get(i).line_name,
                                    Double.toString(tower.latitude),
                                    Double.toString(tower.longitude),
                                    fileName,
                                    tower.is_fixed == 1,
                                    localFilePath,
                                    task_lines.get(i).media_bucket, media_bucket, tower.altitude));

                            if (localFilePath != null) {
                                taskInfo.getLocalTowerFilePath().add(localFilePath);
                                taskInfo.getRemoteTowerFilePath().add(tower.file_url);
                            }
                            AirLinesBean.TowersBean towersBean = new AirLinesBean.TowersBean();
                            towersBean.altitude = tower.altitude;
                            towersBean.latitude = tower.latitude;
                            towersBean.longitude = tower.longitude;
                            towersBean.tower_id = tower.tower_id;
                            towersBean.tower_no = tower.tower_no;
                            towerList.add(towersBean);
                            towerIDs.add(tower.tower_id);
                            towerNames.add(tower.tower_no);
                        }
                    }
                }
                taskInfo.setTowerIDs(towerIDs);
                taskInfo.setPatrolTowerNames(towerNames);
                taskInfo.setTowersBeanList(towerList);
                taskInfo.setLineIDs(lineIds);
                taskInfo.setPatrolLineName(lineNames);
                taskInfo.setTowerPointDataList(towerPointDataList);
                Log.i("API", "towerPointDataList:" + towerPointDataList);
            } else {
                Log.i("API", "强制任务完成，由于线路数据为空");
                taskInfo.setFinished(true);
            }
            if ("已取消".equals(task_status_str) || "已完成".equals(task_status_str)) {
                Log.i("API", "强制任务完成，由于任务状态数据");
                taskInfo.setFinished(true);
            }
            taskInfo.setPatrolType(task_mode_str);
            taskInfo.setTaskNO(task_no);
            taskInfo.setTaskEndTimeFormat(ended_at_str);
            taskInfo.setTaskStartTimeFormat(started_at_str);
            taskInfo.setWorkerDepartment(org_name);
            taskInfo.setTask_name(task_name);
            taskInfo.setTask_mode(task_mode);
            /*if (!TextUtils.isEmpty(task_name) &&
                    task_name.contains("AI采塔任务")) {
                taskInfo.setFinished(true);
            }*/
            taskInfo.setSource(source);
            taskInfo.setTaskCreateTimeFormat(created_at_str);
            taskInfo.setShoot_name(shoot_name);
            return taskInfo;
        }

        public long getTask_id() {
            return task_id;
        }

        public void setTask_id(long task_id) {
            this.task_id = task_id;
        }

        public String getTask_no() {
            return task_no;
        }

        public void setTask_no(String task_no) {
            this.task_no = task_no;
        }

        public String getTask_name() {
            return task_name;
        }

        public void setTask_name(String task_name) {
            this.task_name = task_name;
        }

        public String getOrg_name() {
            return org_name;
        }

        public void setOrg_name(String org_name) {
            this.org_name = org_name;
        }

        public String getCharger_name() {
            return charger_name;
        }

        public void setCharger_name(String charger_name) {
            this.charger_name = charger_name;
        }

        public String getDrone_sn() {
            return drone_sn;
        }

        public void setDrone_sn(String drone_sn) {
            this.drone_sn = drone_sn;
        }

        public Integer getStarted_at() {
            return started_at;
        }

        public void setStarted_at(Integer started_at) {
            this.started_at = started_at;
        }

        public Integer getEnded_at() {
            return ended_at;
        }

        public void setEnded_at(Integer ended_at) {
            this.ended_at = ended_at;
        }

        public int getTask_status() {
            return task_status;
        }

        public void setTask_status(int task_status) {
            this.task_status = task_status;
        }

        public String[] getWorkers() {
            return workers;
        }

        public void setWorkers(String[] workers) {
            this.workers = workers;
        }

        public List<AirLinesBean> getTask_lines() {
            return task_lines;
        }

        public void setTask_lines(List<AirLinesBean> task_lines) {
            this.task_lines = task_lines;
        }

        public Integer getTask_mode() {
            return task_mode == null ? 0 : task_mode;
        }

        public void setTask_mode(Integer task_mode) {
            this.task_mode = task_mode;
        }

        public String getTask_mode_str() {
            return task_mode_str;
        }

        public void setTask_mode_str(String task_mode_str) {
            this.task_mode_str = task_mode_str;
        }

        public String getStarted_at_str() {
            return started_at_str;
        }

        public void setStarted_at_str(String started_at_str) {
            this.started_at_str = started_at_str;
        }

        public String getEnded_at_str() {
            return ended_at_str;
        }

        public void setEnded_at_str(String ended_at_str) {
            this.ended_at_str = ended_at_str;
        }

        public int getScene_id() {
            return scene_id;
        }

        public void setScene_id(int scene_id) {
            this.scene_id = scene_id;
        }

        public String getScene_name() {
            return scene_name;
        }

        public void setScene_name(String scene_name) {
            this.scene_name = scene_name;
        }

        public String getMedia_bucket() {
            return media_bucket;
        }

        public void setMedia_bucket(String media_bucket) {
            this.media_bucket = media_bucket;
        }

        public String getTask_status_str() {
            return task_status_str;
        }

        public void setTask_status_str(String task_status_str) {
            this.task_status_str = task_status_str;
        }


        public static class AirLinesBean {
            private long line_id;
            private String line_name;
            /**
             * tower_id : 1
             * tower_no : 杆塔编号
             * tower_file : /home/media/1.xml
             * longitude : 经度
             * latitude : 纬度
             */

            private String media_bucket;
            private List<TowersBean> towers;

            public String getMedia_bucket() {
                return media_bucket;
            }

            public void setMedia_bucket(String media_bucket) {
                this.media_bucket = media_bucket;
            }

            public long getLine_id() {
                return line_id;
            }

            public void setLine_id(long line_id) {
                this.line_id = line_id;
            }

            public String getLine_name() {
                return line_name;
            }

            public void setLine_name(String line_name) {
                this.line_name = line_name;
            }

            public List<TowersBean> getTowers() {
                return towers;
            }

            public void setTowers(List<TowersBean> towers) {
                this.towers = towers;
            }

            public static class TowersBean {
                private long tower_id;
                private String tower_no;
                private double longitude;
                private double latitude;
                private int altitude;
                private String filename;
                private String file_url;
                private String tower_file;
                private String media_id;
                private int is_fixed = 0;//是否校准：0 - 否；1 - 是
                /**
                 * filename :
                 * file_url : http://airia.nat100.top/beta-api/drone/app/v1/bucket/2Dsm7npyxmJpnQVxTZbyy7SsQQW/media/7cba9535bf0d60c94f5da9b5fe8e9bda
                 * file_inner_url : http://172.10.40.63:20086/v1/bucket/2Dsm7npyxmJpnQVxTZbyy7SsQQW/media/7cba9535bf0d60c94f5da9b5fe8e9bda
                 * altitude : 50000
                 */


                private String file_inner_url;

                public int getIs_fixed() {
                    return is_fixed;
                }

                public void setIs_fixed(int is_fixed) {
                    this.is_fixed = is_fixed;
                }

                public long getTower_id() {
                    return tower_id;
                }

                public void setTower_id(long tower_id) {
                    this.tower_id = tower_id;
                }

                public String getTower_no() {
                    return tower_no;
                }

                public void setTower_no(String tower_no) {
                    this.tower_no = tower_no;
                }

                public String getTower_file() {
                    return tower_file;
                }

                public void setTower_file(String tower_file) {
                    this.tower_file = tower_file;
                }

                public String getMedia_id() {
                    return media_id;
                }

                public void setMedia_id(String media_id) {
                    this.media_id = media_id;
                }

                public double getLongitude() {
                    return longitude;
                }

                public void setLongitude(double longitude) {
                    this.longitude = longitude;
                }

                public double getLatitude() {
                    return latitude;
                }

                public void setLatitude(double latitude) {
                    this.latitude = latitude;
                }

                public String getFilename() {
                    return filename;
                }

                public void setFilename(String filename) {
                    this.filename = filename;
                }

                public String getFile_url() {
                    return file_url;
                }

                public void setFile_url(String file_url) {
                    this.file_url = file_url;
                }

                public String getFile_inner_url() {
                    return file_inner_url;
                }

                public void setFile_inner_url(String file_inner_url) {
                    this.file_inner_url = file_inner_url;
                }

                public int getAltitude() {
                    return altitude;
                }

                public void setAltitude(int altitude) {
                    this.altitude = altitude;
                }
            }
        }


    }

    public static class ScenesBean {
        private int id;
        private String name;

        public int getId() {
            return id;
        }

        public void setId(int id) {
            this.id = id;
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

    }

    public static class ImageCheckBean {

        private boolean is_already_uploaded;

        public boolean isIs_already_uploaded() {
            return is_already_uploaded;
        }

        public void setIs_already_uploaded(boolean is_already_uploaded) {
            this.is_already_uploaded = is_already_uploaded;
        }
    }


    public static class LinesBean {

        //创建和获取共有的返回参数
        private long id;
        private long pre_id;
        private int scene_id;
        private String media_bucket;

        //获取线路列表的返回参数
        private String name;
        private int voltage;
        private String scene_name;

        //创建线路时返回的线路名
        private String line_name;


        public LinesBean(long id, String name, int scene_id, String scene_name, String media_bucket) {
            this.id = id;
            this.name = name;
            this.scene_id = scene_id;
            this.scene_name = scene_name;
            this.media_bucket = media_bucket;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (o == null || getClass() != o.getClass()) return false;
            LinesBean linesBean = (LinesBean) o;
            return name.equals(linesBean.getName()) && scene_id == linesBean.scene_id;
        }

        @Override
        public int hashCode() {
            return Objects.hash(name);
        }

        public long getId() {
            return id;
        }

        public void setId(long id) {
            this.id = id;
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public long getPre_id() {
            return pre_id;
        }

        public String getLine_name() {
            return line_name;
        }

        public int getScene_id() {
            return scene_id;
        }

        public void setScene_id(int scene_id) {
            this.scene_id = scene_id;
        }

        public String getScene_name() {
            return scene_name;
        }

        public void setScene_name(String scene_name) {
            this.scene_name = scene_name;
        }

        public String getMedia_bucket() {
            return media_bucket;
        }

        public void setMedia_bucket(String media_bucket) {
            this.media_bucket = media_bucket;
        }

    }
}
