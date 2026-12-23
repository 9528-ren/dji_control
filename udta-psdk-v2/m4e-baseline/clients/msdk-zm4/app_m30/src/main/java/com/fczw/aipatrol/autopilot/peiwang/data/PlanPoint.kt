package com.fczw.aipatrol.autopilot.peiwang.data

import dji.sdk.keyvalue.value.common.LocationCoordinate2D

/**
 * 计划点位，用于记录初步规划的侧边拍摄点位，包括位置和角度
 */
data class PlanPoint(
    val lat: Double,
    val lng: Double,
    val headToPosition: Double,
    val headToShotDevice: Double,
    val moveDistance: Double,
) {
     fun toPoint(): TowerShootPointLocation {
        return TowerShootPointLocation.getTowerShootPointLocation(
            LocationCoordinate2D(lat, lng),
            headToShotDevice,
            headToPosition,
            moveDistance
        )
    }
}


