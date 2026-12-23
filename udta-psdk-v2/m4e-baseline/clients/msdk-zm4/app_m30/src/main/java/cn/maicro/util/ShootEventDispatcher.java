package cn.maicro.util;

import com.airia.drone.ui.activity.MainActivity;
import com.fczw.aipatrol.wp.PointRecorder;

import cn.maicro.type.MaicroShootType;

public class ShootEventDispatcher {
    private MaicroShootType currentShotType = MaicroShootType.未明确;

    public void setCurrentShotType(MaicroShootType currentShotType) {
        this.currentShotType = currentShotType;
    }

    public MaicroShootType getCurrentShotType() {
        return currentShotType;
    }

    private static ShootEventDispatcher INSTANCE = new ShootEventDispatcher();

    public static ShootEventDispatcher getInstance() {
        return INSTANCE;
    }


    public void handleShooting(MainActivity context, boolean simulationOff) {
        // TODO: 2023/6/19  处理拍照状态的触发事件
        switch (currentShotType) {
            case 航点任务:
                //暂时不处理这个
                break;

            case 采点任务:
                //暂时不处理这个
                PointRecorder.getInstance().recordShotPoint(context, simulationOff);
                break;


            case 配网_AI_补拍照点:

                break;

            case 配网_AI_基础_塔头上侧:
            case 配网_AI_基础_塔头前侧:
            case 配网_AI_基础_塔头右侧:
            case 配网_AI_基础_塔头左侧:
            case 配网_AI_基础_塔头后侧:

                break;

            case 配网_AI_柱上_变压器:
            case 配网_AI_柱上_开关:

                break;

            case 配网_AI_基础_塔头:

                break;

            case 配网_AI_基础_塔全貌:

                break;

            default:

                break;
        }
    }


    public void handleNewPhotoGenerated() {
        // TODO: 2023/6/19 处理新照片的生成后处理

    }


    private ShootEventDispatcher() {
    }
}
