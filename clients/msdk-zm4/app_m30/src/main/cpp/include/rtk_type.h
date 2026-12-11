#pragma once
typedef void (*RTK_DATA_CB)(const char* data, int len, void* obj);

/*
 *  事件类型：
 *   1.  网络不可用
 *   2.  账户、密码异常
 *   3.  千寻服务器异常
 *   4.  已连接
 */
typedef void (*RTK_EVENT_CB)(int event, void* obj);

typedef enum {
  MAICRO_RTK_EVENT_RTK_CONNECTED = 0,   // 已连接RTK服务
  MAICRO_RTK_EVENT_RTK_CONNECTING,      // 连接中
  MAICRO_RTK_EVENT_RTK_CONNECT_FAIL,    // 连接失败
  MAICRO_RTK_EVENT_RTK_UNAUTHORIZED,    // 验证失败
  MAICRO_RTK_EVENT_RTK_NARROWING,       // 收敛中
  MAICRO_RTK_EVENT_RTK_DEVICE_OFFLINE,  // 设备未连接

  MAICRO_RTK_EVENT_TOTAL,
} E_MaicroRtkEventID;

typedef struct {
  double lon;
  double lat;
  double alt;
  int posQuality;     // 0无效；4-固定解；5-浮点解
  int numSatellites;  // 搜星数量
  double latStd;      // 纬度误差均方差
  double lonStd;      // 经度误差均方差
  double altStd;      // 高程误差均方差
  unsigned long timeStamp;
} T_MaicroRtkPosition;