package com.fczw.aipatrol.autopilot.peiwang.stage

import cn.maicro.util.Result

/**
 * @ClassName FlyStage
 * @Description 飞行阶段接口类
 * @Author marydeng
 * @Date 2023/8/10 09:07
 * @Version 1.0
 */
interface FlyStage {


    @Throws(java.lang.Exception::class)
    fun enter()

    @Throws(java.lang.Exception::class)
    fun update(
        results: MutableList<Result?>,
        width: Int,
        height: Int,
        detectCostTime:Long
    )

    fun needDrawAIResult():Boolean

    fun getTargetName(): List<String>

    @Throws(java.lang.Exception::class)
    fun done()

    fun isDone(): Boolean

    //退出时的清理操作，可能是：1.异常退出 2.中途退出
    fun onExit()

    //是否回退到视觉找塔阶段
    fun backVisionFlyTower(): Boolean
}