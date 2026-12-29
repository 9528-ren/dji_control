#pragma once
#include <dlfcn.h>
#include <cstdlib>
#include <string>
#include "vision/RoiApi.h"
namespace maicro {
class ManualRegion {
 public:
 ManualRegion(){const char*root=std::getenv("M3_FOLLOW_RUNTIME_ROOT");if(!root)return;
  lib_=dlopen((std::string(root)+"/lib/libm3_roi_tracker.so").c_str(),RTLD_NOW|RTLD_LOCAL);if(!lib_)return;
  create_=(decltype(create_))dlsym(lib_,"m3_roi_create");destroy_=(decltype(destroy_))dlsym(lib_,"m3_roi_destroy");
  reset_=(decltype(reset_))dlsym(lib_,"m3_roi_reset");bgr_=(decltype(bgr_))dlsym(lib_,"m3_roi_bgr");h264_=(decltype(h264_))dlsym(lib_,"m3_roi_h264");get_=(decltype(get_))dlsym(lib_,"m3_roi_get");set_=(decltype(set_))dlsym(lib_,"m3_roi_set");
  if(create_&&destroy_&&reset_&&bgr_&&h264_&&get_&&set_)handle_=create_();
 }
 ~ManualRegion(){if(handle_)destroy_(handle_);if(lib_)dlclose(lib_);}
 bool Ready()const{return handle_;}
 void Reset(){if(handle_)reset_(handle_);}
 void Bgr(const uint8_t*d,int w,int h,uint64_t t){if(handle_)bgr_(handle_,d,w,h,t);}
 void H264(const uint8_t*d,int n,uint64_t t){if(handle_)h264_(handle_,d,n,t);}
 M3RoiSnapshot Snapshot()const{M3RoiSnapshot s{};if(handle_)get_(handle_,&s);return s;}
 int Set(uint64_t frame,float x,float y,float w,float h,uint64_t now){return handle_?set_(handle_,frame,x,y,w,h,now):-5;}
 private:
 void*lib_=nullptr,*handle_=nullptr;void*(*create_)()=nullptr;void(*destroy_)(void*)=nullptr;void(*reset_)(void*)=nullptr;
 int(*bgr_)(void*,const uint8_t*,int,int,uint64_t)=nullptr;int(*h264_)(void*,const uint8_t*,int,uint64_t)=nullptr;
 int(*get_)(void*,M3RoiSnapshot*)=nullptr;int(*set_)(void*,uint64_t,float,float,float,float,uint64_t)=nullptr;
};
}
