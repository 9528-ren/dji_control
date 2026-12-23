package cn.maicro.type;

import com.airia.drone.R;

public enum MaicroVoice {

    mission_pause(R.raw.mission_pause, "任务已暂停执行"),
    mission_resume(R.raw.mission_resume, "任务已继续执行"),
    not_use_rtk(R.raw.not_use_rtk, "当前未使用RTK计算航线，请注意安全"),
    start_detour(R.raw.start_detour, "前方有障碍，开始绕障"),
    serious_warn(R.raw.serious_warn, "严重告警，请尽快操作无人机返航"),

    start_record_point(R.raw.start_record_point, "进入采点模式"),
    success_check(R.raw.success_check, "记点成功"),
    fail_to_record_point(R.raw.fail_check, "打点失败"),
    point_file_save(R.raw.point_file_save, "航迹文件保存成功"),
    point_file_upload_fail(R.raw.point_file_upload_fail, "航迹文件上传失败"),
    point_file_upload_succeed(R.raw.point_file_upload_succeed, "航迹文件上传成功"),
    point_too_close(R.raw.point_too_close, "航点过近"),
    record_waypoint(R.raw.record_waypoint, "记录中转航点"),
    rtk_fail_pause(R.raw.rtk_fail_pause, "RTK不正常，任务将暂停"),
    rtk_ok_resume(R.raw.rtk_ok_resume, "RTK恢复正常，任务将继续"),
    rtk_sensor_error(R.raw.rtk_sensor_error, "RTK信号差"),
    safe_point_add_succeed(R.raw.safe_point_add_succeed, "安全点添加成功"),
    shot_point_add_succeed(R.raw.shot_point_add_succeed, "拍照点添加成功"),
    no_more_than_four_photos(R.raw.no_more_than_four_photos, "一个点位最多四张照片"),
    no_record_on_ground(R.raw.no_record_on_ground, "不允许在地面上打点"),

    find_the_safe_shot_location_jijian(R.raw.find_the_safe_shot_location_jijian, "当前准备计算导线方向和安全位置"),
    find_tower_height_jijian(R.raw.find_tower_height_jijian, "当前准备计算杆塔高度信息"),
    fly_to_tower_back_jijian(R.raw.fly_to_tower_back_jijian, "当前准备飞往杆塔后方安全拍照位置"),
    fly_to_tower_front_jijian(R.raw.fly_to_tower_front_jijian, "当前准备飞往杆塔前方安全拍照位置"),
    fly_to_tower_left_jijian(R.raw.fly_to_tower_left_jijian, "当前准备飞往杆塔左方安全拍照位置"),
    fly_to_tower_right_jijian(R.raw.fly_to_tower_right_jijian, "当前准备飞往杆塔右方安全拍照位置"),
    fly_to_tower_top_center(R.raw.fly_to_tower_top_center, "当前准备飞往杆塔正上方"),
    notify_help_touch_key_point_for_detail_shot(R.raw.notify_help_touch_key_point_for_detail_shot, "请协助点击关键点连接件位置来补拍"),
    move_to_safe_place(R.raw.move_to_safe_place, "协助将画面中心定位锚点拖到可安全下降位置"),
    help_tower_body_to_center(R.raw.help_tower_body_to_center, "请协助调整塔身范围框居中"),
    help_tower_to_center(R.raw.help_tower_to_center, "请协助调整塔全貌范围框居中"),

    goto_tower_back(R.raw.goto_tower_back, "当前准备飞往杆塔后侧"),
    goto_tower_front(R.raw.goto_tower_front, "当前准备飞往杆塔前侧"),
    goto_tower_left(R.raw.goto_tower_left, "当前准备飞往杆塔左侧"),
    goto_tower_right(R.raw.goto_tower_right, "当前准备飞往杆塔右侧"),
    goto_tower_next(R.raw.goto_tower_next, "当前准备飞往拍摄通道位置"),
    help_rect_tower_head(R.raw.help_rect_tower_head, "未识别到塔头，请手动协助从塔顶中心拉框来框选出塔头"),
    lead_to_the_tower(R.raw.lead_to_the_tower, "无法确定杆塔位置，请手动短按屏幕上的目标塔头协助"),
    notify_start_take_off_to_safe_alt(R.raw.notify_start_take_off_to_safe_alt, "请注意，准备起飞前往安全高度"),
    notify_enter_peiwang_shot_preparation_stage(R.raw.notify_enter_peiwang_shot_preparation_stage, "请注意，准备进入姿态位置调整阶段"),
    notify_enter_peiwang_shot_stage(R.raw.notify_enter_peiwang_shot_stage, "请注意，准备进入拍照阶段"),
    notify_fly_down_check(R.raw.notify_fly_down_check, "请注意，准备进入下降来识别导线方向，注意安全"),
    notify_fly_down_shot(R.raw.notify_fly_down_shot, "请注意，准备进入下降来看清塔顶部件，注意安全"),
    notify_fly_to_safe_alt(R.raw.notify_fly_to_safe_alt, "请注意，准备飞到安全高度"),
    notify_flying_to_tower(R.raw.notify_flying_to_tower, "请注意，准备飞向杆塔"),
    notify_short_fly_down(R.raw.notify_short_fly_down, "准备下降，注意安全"),
    notify_fly_over_forward_obstacle(R.raw.warn_fly_over_forward_obstacle, "前方 10 米内有障碍物，即将上升避开"),
    alert_adjust_uav_pos_to_shoot_tower_no(R.raw.alert_adjust_uav_pos_to_shoot_tower_no, "注意，即将调整塔号牌拍摄位置"),

    tower_choose_direction(R.raw.tower_choose_direction, "当前杆塔存在分叉，请划出前进方向"),
    tower_face_direction(R.raw.tower_face_direction, "请划出杆塔正面朝向"),
    tower_next_direction(R.raw.tower_next_direction, "请划出下一基塔所在方向"),
    line_data_export_succeed(R.raw.line_data_export_succeed, "线路数据已导出完成"),
    line_data_export_fail(R.raw.export_line_data_fail, "线路数据导出失败"),
    alert_delete_points_file(R.raw.alert_delete_points_file, "请谨慎操作，删除航迹后不可恢复"),
    alert_quick_fly_down(R.raw.alert_quick_fly_down, "快速下降警报"),
    alert_full_speed_fly(R.raw.notify_full_speed_fly, "高速飞行，注意安全"),
    create_line_error(R.raw.create_line_error, "线路创建错误"),
    peiwang_change_branch_notify(R.raw.peiwang_change_branch_notify, "请等待切换线路"),
    export_line_data_fail(R.raw.export_line_data_fail, "导出线路数据失败"),
    //    two_point(R.raw.two_point, "两个航点的距离不能小于0.6米"),
    upload_line_data_succeed(R.raw.upload_line_data_succeed, "离线上传线路数据成功"),
    ai_low_battery(R.raw.ai_low_battery, "AI导航电量低"),
    ai_speed_control_failed(R.raw.ai_speed_control_failed, "AI速度控制失败"),
    select_next_direction(R.raw.select_next_direction, "请确认或者划出飞行方向"),
    ai_shoot_fail(R.raw.ai_shoot_fail, "拍照失败，请检查设备"),
    select_forward_direction(R.raw.select_forward_direction, "请确认或者划出出线方向"),
    select_backward_direction(R.raw.select_backward_direction, "请确认或者划出入线方向"),
    click_on_the_target_point(R.raw.click_on_the_target_point, "请辅助点选目标"),
    task_finish_wp_go_home(R.raw.task_finish_wp_go_home, "原航线返航"),
    manual_add_point_confirm(R.raw.manual_add_point_confirm, "请确认是否添加手动补拍"),
    start_manual_collect_tower_confirm(R.raw.start_manual_collect_tower_confirm, "请确认是否进入人工采塔阶段"),
    finish_current_tower_collect(R.raw.finish_current_tower_collect, "请先结束当前杆塔采集"),
    finish_manual_collect_tower_confirm(R.raw.finish_manual_collect_tower_confirm, "请确认是否进入人工采塔阶段"),
    be_careful_to_go_up(R.raw.be_careful_to_go_up, "请注意，即将上升，注意安全"),

    modeling_adjust_alt(R.raw.modeling_adjust_alt, "调整建模高度"),
    modeling_start_daoxian(R.raw.modeling_start_daoxian, "开始导线建模"),
    modeling_start_channel(R.raw.modeling_start_channel, "开始通道建模"),
    modeling_cal_tower_alt(R.raw.modeling_cal_tower_alt, "计算杆塔高度"),
    modeling_cal_tower_height(R.raw.modeling_cal_tower_height, "计算杆塔呼高"),
    modeling_pl_error(R.raw.modeling_pl_error, "盒子连接已断开"),
    modeling_algorithm_error(R.raw.modeling_algorithm_error, "算法状态异常"),
    modeling_multi_line_hint(R.raw.modeling_multi_line_hint, "检测到多条线路，请确认或选择"),
    pl_rtk_invalid(R.raw.pl_rtk_invalid, "RTK未连接"),
    pl_invalid(R.raw.pl_invalid, "盒子未连接")
    ;


    public int rawId;
    public String description;

    MaicroVoice(int rawId, String description) {
        this.rawId = rawId;
        this.description = description;
    }
}
