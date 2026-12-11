package com.fczw.aipatrol.autopilot.peiwang.data

data class BaseAngles(val currentHead: Double,
                      val currentAntiHead: Double,
                      val nextTowerDirectionAngle: Double,
                      val nextAntiAngle: Double,
                      val preTowerDirectionAngle: Double,
                      val preAntiAngle: Double)
