#pragma once
#include <stdint.h>
// CPU image tracker, independent of the detector's private GPU ABI.
struct M3RoiSnapshot {
 uint64_t frame,stamp,token,since;
 int width,height,state,frames; // 0 preview, 1 tracking, 2 lost
 float x,y,w,h,score;
};
extern "C" {
 void* m3_roi_create();
 void m3_roi_destroy(void*);
 void m3_roi_reset(void*);
 int m3_roi_bgr(void*,const uint8_t*,int,int,uint64_t);
 int m3_roi_h264(void*,const uint8_t*,int,uint64_t);
 int m3_roi_get(void*,M3RoiSnapshot*);
 int m3_roi_set(void*,uint64_t,float,float,float,float,uint64_t);
}
