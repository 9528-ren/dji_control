package com.airia.drone.m3;

/**
 * 航线/路由请求的回调接口(Java SAM 接口)。
 * 
 * 用于 M3WidgetController.sendRouteRequest 的第三个参数,
 * 使 Java lambda (received, body) -> {...} 能正确映射为 void 返回类型。
 */
public interface RouteCallback {
    /**
     * @param received true=收到服务端响应, false=超时或链路不可用
     * @param body     响应内容(received=true)或错误描述(received=false)
     */
    void onResponse(boolean received, String body);
}
