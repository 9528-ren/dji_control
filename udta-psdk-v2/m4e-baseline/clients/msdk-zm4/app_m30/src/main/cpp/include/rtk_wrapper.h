#pragma once
#include "rtk_type.h"

void maicroRTKInit(const char* host, int port, const char* usr,
                   const char* passwd, const char* mnt, RTK_DATA_CB resultCb,
                   RTK_EVENT_CB eventCb, void* obj);

void maicroRTKDeInit(void);

void maicroRTKRawDataFeed(const char* data, int len);

T_MaicroRtkPosition QueryMaicroRtkPos(void);
