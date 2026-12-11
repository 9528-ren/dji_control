package com.fczw.aipatrol.autopilot.peiwang.data

data class DiagonalShotConfig(
    val shotDistanceToTowerInM: Double,
    val moveDistanceInMeters: Double,
    val channelHeightOffset: Double,
    val channelPitchAngle: Double,
    val channelAngleOffset: Double,
    val daoXianAngleOffset: Double
)
