#pragma once
#include <chrono>
#include <cstdio>
#include <functional>
#include <future>
#include <mutex>
#include <string>
#include "vehicle/CameraTargetRange.h"

namespace maicro {
// At most one asynchronous, read-only camera query. No laser toggle or motion.
class CameraRangeProbe {
 public:
  ~CameraRangeProbe(){Stop();}
  const char *Start(const std::string &request,std::function<CameraTargetRange()> read) {
    std::lock_guard<std::mutex> lock(mutex_);
    if(request==request_)return "OK";
    if(worker_.valid()&&worker_.wait_for(std::chrono::milliseconds(0))!=std::future_status::ready)return "busy";
    if(lastRequestMs_&&Now()-lastRequestMs_<250)return "range_rate_limit";
    request_=request;lastRequestMs_=Now();available_=false;
    try{worker_=std::async(std::launch::async,[read]{try{return read();}catch(...){return CameraTargetRange{};}});}
    catch(...){sample_={};available_=true;}
    return "OK";
  }
  std::string Status(const std::string &request) {
    std::lock_guard<std::mutex> lock(mutex_);
    if(request!=request_)return "RANGE,"+request+",UNKNOWN";
    if(!available_){
      if(!worker_.valid()||worker_.wait_for(std::chrono::milliseconds(0))!=std::future_status::ready)
        return "RANGE,"+request+",READING";
      sample_=worker_.get();available_=true;
    }
    const auto now=Now();
    const bool stale=sample_.receivedMs&&(now<sample_.receivedMs||now-sample_.receivedMs>1500);
    char row[384];
    std::snprintf(row,sizeof(row),",%lld,%d,%u,%.2f,%.5f,%.5f,%d,%.9f,%.9f,%.2f,%lld,RECEIPT_TIME_ONLY",
        static_cast<long long>(sample_.sdkResult),sample_.enabled?1:0,static_cast<unsigned>(sample_.exception),
        sample_.distance,sample_.screenX,sample_.screenY,sample_.HasCoordinates()?1:0,
        sample_.latitude,sample_.longitude,sample_.altitude,
        sample_.receivedMs&&now>=sample_.receivedMs?static_cast<long long>(now-sample_.receivedMs):-1LL);
    return "RANGE,"+request+","+(stale?"STALE":sample_.State())+row;
  }
  void Stop(){std::lock_guard<std::mutex> lock(mutex_);if(worker_.valid())worker_.wait();}
  static uint64_t Now(){return std::chrono::duration_cast<std::chrono::milliseconds>(std::chrono::steady_clock::now().time_since_epoch()).count();}
 private:
  std::mutex mutex_;
  std::string request_;
  std::future<CameraTargetRange> worker_;
  CameraTargetRange sample_;
  bool available_=false;
  uint64_t lastRequestMs_=0;
};
} // namespace maicro
