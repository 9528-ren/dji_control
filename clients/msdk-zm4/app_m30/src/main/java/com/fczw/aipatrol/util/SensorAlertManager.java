package com.fczw.aipatrol.util;

import android.content.Context;
import com.airia.drone.payload.data.PlRespDeviceInfo;
import com.tencent.mars.xlog.Log;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 传感器告警通知管理器
 * <p>
 * 功能：
 * - 根据设备信息中的 sensor 字段，自动添加/移除传感器异常告警通知
 * - 支持常驻告警通知的显示和自动清理
 */
public class SensorAlertManager {
    private static final String TAG = "SensorAlertManager";

    private static SensorAlertManager instance;

    private NotificationMsgPanel notificationPanel;
    private Context context;

    private Map<String, Long> activeAlertIds = new HashMap<>();
    private Map<Long, String> msgIdToSensorMap = new HashMap<>();
    private Set<String> lastAbnormalSensors = new HashSet<>();

    private SensorAlertManager() {
    }

    public static synchronized SensorAlertManager getInstance() {
        if (instance == null) {
            instance = new SensorAlertManager();
        }
        return instance;
    }

    public void init(Context context, NotificationMsgPanel panel) {
        this.context = context;
        this.notificationPanel = panel;
        // 注册消息移除监听
        if (panel != null) {
            panel.addOnMsgRemovedListener(new NotificationMsgPanel.OnMsgRemovedListener() {
                @Override
                public void onMsgRemoved(long msgId) {
                    // 当消息被移除时（无论是手动关闭还是自动移除），清理对应的传感器记录
                    String sensorName = msgIdToSensorMap.remove(msgId);
                    if (sensorName != null) {
                        activeAlertIds.remove(sensorName);
                        Log.i(TAG, "onMsgRemoved: cleaned up sensor=" + sensorName + ", msgId=" + msgId);
                    }
                }
            });
        }
    }

    /**
     * 更新传感器状态并同步告警通知
     *
     * @param deviceInfo 设备信息
     */
    public void updateSensorAlerts(PlRespDeviceInfo deviceInfo) {
        if (deviceInfo == null || deviceInfo.getSensor() == null || deviceInfo.getSensor().length == 0) {
            Log.i(TAG, "updateSensorAlerts: device info or sensor is empty");
            clearAllAlerts();
            return;
        }

        Map<String, Boolean> sensorStatus = deviceInfo.parseSensorStatus();
        Set<String> currentAbnormalSensors = new HashSet<>();

        for (Map.Entry<String, Boolean> entry : sensorStatus.entrySet()) {
            if (entry.getValue()) {
                currentAbnormalSensors.add(entry.getKey());
            }
        }

        Set<String> toRemove = new HashSet<>(lastAbnormalSensors);
        toRemove.removeAll(currentAbnormalSensors);

        Set<String> toAdd = new HashSet<>(currentAbnormalSensors);
        toAdd.removeAll(lastAbnormalSensors);

        for (String sensorName : toRemove) {
            removeAlert(sensorName);
        }

        for (String sensorName : toAdd) {
            addAlert(sensorName);
        }

        lastAbnormalSensors.clear();
        lastAbnormalSensors.addAll(currentAbnormalSensors);

        Log.i(TAG, "updateSensorAlerts: abnormal sensors=" + currentAbnormalSensors);
    }

    /**
     * 添加传感器异常告警
     */
    private void addAlert(String sensorName) {
        if (notificationPanel == null) {
            Log.w(TAG, "addAlert: notification panel is null");
            return;
        }

        if (activeAlertIds.containsKey(sensorName)) {
            Log.i(TAG, "addAlert: alert already exists for " + sensorName);
            return;
        }

        String alertText = getSensorAlertText(sensorName);
        // 创建一个包装的 NotificationMsg，其移除时会同步清理 activeAlertIds
        NotificationMsg msg = new NotificationMsg.Builder()
                .text(alertText)
                .type(NotificationMsg.MsgType.PERSISTENT)
                .level(NotificationMsg.DangerLevel.WARNING)
                .build();
        long msgId = notificationPanel.addMsg(msg);

        if (msgId > 0) {
            activeAlertIds.put(sensorName, msgId);
            msgIdToSensorMap.put(msgId, sensorName);
            Log.i(TAG, "addAlert: added alert for " + sensorName + ", msgId=" + msgId);
        }
    }

    /**
     * 移除传感器异常告警
     */
    private void removeAlert(String sensorName) {
        if (notificationPanel == null) {
            Log.w(TAG, "removeAlert: notification panel is null");
            return;
        }

        Long msgId = activeAlertIds.remove(sensorName);
        if (msgId != null && msgId > 0) {
            notificationPanel.removeMsg(msgId);
            Log.i(TAG, "removeAlert: removed alert for " + sensorName + ", msgId=" + msgId);
        }
    }

    /**
     * 清除所有传感器告警
     */
    public void clearAllAlerts() {
        // 创建副本避免 ConcurrentModificationException
        List<String> sensorNames = new ArrayList<>(activeAlertIds.keySet());
        for (String sensorName : sensorNames) {
            Long msgId = activeAlertIds.remove(sensorName);
            if (msgId != null) {
                msgIdToSensorMap.remove(msgId);
            }
            if (notificationPanel != null && msgId != null && msgId > 0) {
                notificationPanel.removeMsg(msgId);
            }
        }
        activeAlertIds.clear();
        msgIdToSensorMap.clear();
        lastAbnormalSensors.clear();
    }

    /**
     * 获取传感器告警文本
     */
    private String getSensorAlertText(String sensorName) {
        switch (sensorName) {
            case PlRespDeviceInfo.SENSOR_RADAR:
                return "⚠️ 雷达传感器异常";
            case PlRespDeviceInfo.SENSOR_IMU:
                return "⚠️ IMU传感器异常";
            case PlRespDeviceInfo.SENSOR_IMAGE:
                return "⚠️ 图像传感器异常";
            case PlRespDeviceInfo.SENSOR_GPS:
                return "⚠️ GPS传感器异常";
            case PlRespDeviceInfo.SENSOR_DJI_IMU:
                return "⚠️ 大疆IMU传感器异常";
            case PlRespDeviceInfo.SENSOR_RTK:
                return "⚠️ RTK传感器异常";
            default:
                return "⚠️ " + sensorName + "传感器异常";
        }
    }

    public void release() {
        if (notificationPanel != null) {
            notificationPanel.removeOnMsgRemovedListener(null);
        }
        clearAllAlerts();
        notificationPanel = null;
        context = null;
        instance = null;
    }
}
