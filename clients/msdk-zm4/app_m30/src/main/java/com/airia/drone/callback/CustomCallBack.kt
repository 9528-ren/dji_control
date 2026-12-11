package com.airia.drone.callback

/**
 * Copyright：   Airia
 * Author:      JonXhnChn
 * Description: 通用CallBack,定义泛型P,N对应positive及negative
 * History:     2024/7/5
 */
interface CustomCallBack<P, N> {
    /**
     * 同意回调
     *
     * @param any
     */
    fun onPositiveCallBack(any: P)

    /**
     * 否定回调
     *
     * @param any
     */
    fun onNegativeCallBack(any: N)
}