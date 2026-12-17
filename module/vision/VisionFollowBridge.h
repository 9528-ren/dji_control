#pragma once
#include <atomic>
#include <cstdio>
#include <functional>
#include <string>
#include <unistd.h>
#include "controller/FlightController.h"
#include "vision/VisionService.h"
#include "vision/VisualTrackStore.h"
#include "vision/TargetObservation.h"
namespace maicro {
// Owns GPU/stream transitions on a separate worker. MOP receive/voice threads
// only enqueue commands and read atomic or short-lock snapshots.
class VisionFollowBridge {
 public:
  using Send=std::function<void(const std::string&)>;
  void Configure(VisionService*v,FlightController*f,Send event,Send boxes){
    vision_=v;flight_=f;event_=std::move(event);boxes_=std::move(boxes);epoch_=FollowNowMs()*1000+(getpid()%1000);
    tracks_.Reset(epoch_,desiredClass_.load());observationEpoch_=epoch_.load()|(uint64_t(1)<<63);flight_->SetVisualTracker(&tracks_);
    flight_->SetFollowEvents([this](const std::string&s){if(event_)event_(s);});
    vision_->SetFollowResultCallback([this](const VisionFrameResult&r){
      const auto now=FollowNowMs();observation_.Update(r,now);
      if(!desired_&&!boxDesired_)return;
      const auto stamp=r.captureMs?r.captureMs:now;
      if(now<stamp||now-stamp>1200)return;
      const auto frame=tracks_.Update(r,stamp);
      std::string line="VDET,"+std::to_string(frame.epoch)+","+std::to_string(frame.frame)+","+std::to_string(now-stamp)+","+std::to_string(frame.width)+","+std::to_string(frame.height)+","+std::to_string(frame.boxes.size());
      for(const auto&b:frame.boxes){char buf[144];snprintf(buf,sizeof(buf),",%llu,%d,%d,%d,%d,%d,%d",(unsigned long long)b.id,b.klass,(int)(b.x*10000),(int)(b.y*10000),(int)(b.w*10000),(int)(b.h*10000),(int)(b.confidence*100));line+=buf;}
      if(boxes_)boxes_(line+"\n");
    });
    control_.Start("vision-control",[this](int cmd){
      const auto token=control_.ExecutingToken();if(token!=generation_)return;
      if(cmd==1){
        if(vision_->IsRunning()&&vision_->HasInference()){reconState_=1;Publish("DETECT_READY");return;}
        tracks_.Reset(++epoch_,desiredClass_.load());Publish("DETECT_STARTING");
        const int rc=vision_->StartWithFallback(DJI_LIVEVIEW_CAMERA_SOURCE_DEFAULT);
        if(token!=generation_||(!desired_&&!boxDesired_&&!observation_.Active())){vision_->Pause();return;}
        reconState_=rc?-1:1;Publish(rc?"DETECT_ERROR":"DETECT_READY");
      }else if(cmd==3){
        vision_->Pause();tracks_.Reset(++epoch_,desiredClass_.load());Publish("DETECT_STARTING");
        const int rc=vision_->StartWithFallback(DJI_LIVEVIEW_CAMERA_SOURCE_DEFAULT);
        if(token!=generation_||(!desired_&&!boxDesired_&&!observation_.Active())){vision_->Pause();return;}
        reconState_=rc?-1:1;boxState_=reconState_.load();Publish(rc?"DETECT_ERROR":"DETECT_READY");
      }else {reconState_=-1;vision_->Pause();tracks_.Reset(++epoch_,desiredClass_.load());Publish("DETECT_STOPPED");}
    });
  }
  bool IsDesired()const{return desired_.load();}
  void Enable(bool enabled){
    if(enabled && flight_ && !flight_->IsBoxSearching() && desiredClass_!=0){
      ++boxRequest_;boxDesired_=false;desiredClass_=0;tracks_.Reset(++epoch_,0);
    }
    desired_=enabled;reconState_=enabled?0:-1;if(!enabled)desiredClass_=0;
    if(flight_&&(!enabled||!(vision_->IsRunning()&&vision_->HasInference())))flight_->RequestVisualFollowStop();
    const auto token=++generation_;control_.Post(enabled||observation_.Active()?1:2,token);
  }
  void Stop(){observation_.Stop();desired_=false;boxDesired_=false;if(flight_)flight_->RequestBoxSearchStop();++generation_;if(flight_)flight_->RequestVisualFollowStop();control_.Stop();}
  const char *Observe(int klass) {
    if(!vision_||!flight_)return "vision_unavailable";
    if(flight_->IsTrackRunning()||flight_->IsVisualFollowing())return "busy";
    const uint64_t epoch=++observationEpoch_;
    if(!observation_.Start(klass,epoch))return "observation_class";
    const auto token=++generation_;control_.Post(1,token);return nullptr;
  }
  void StopObservation() {
    observation_.Stop();
    if(!desired_&&!observation_.Active()){const auto token=++generation_;control_.Post(2,token);}
  }
  std::string ObservationStatus() const {
    return observation_.Status(FollowNowMs(),vision_&&vision_->IsRunning(),vision_&&vision_->HasInference());
  }
  TargetObservation::Framing ObservationFraming(uint64_t epoch, uint64_t id,
                                                 double pitchDegrees) const {
    return observation_.CheckFraming(epoch, id, FollowNowMs(),
        vision_ && vision_->IsRunning() && vision_->HasInference(), pitchDegrees);
  }
  uint64_t Epoch()const{return epoch_;}
  const char*Start(uint64_t epoch,uint64_t id,const FollowSettings&s,uint64_t*lockedIdOut=nullptr){
    if(!vision_||!flight_)return "follow_unavailable";
    if(boxDesired_ || desiredClass_!=0)return "target_class_mismatch";
    if(lockedIdOut)*lockedIdOut=id;
    const bool ready=vision_->IsRunning()&&vision_->HasInference();
    if(epoch!=0&&id!=0){
      if(!ready)return "follow_not_ready";
      return flight_->RequestVisualFollow(epoch,id,s);
    }
    if(ready){
      uint64_t lockedEpoch=0,lockedId=0;
      if(tracks_.SelectBest(epoch,id,FollowNowMs(),lockedEpoch,lockedId)){
        desired_=true;
        if(lockedIdOut)*lockedIdOut=lockedId;
        return flight_->RequestVisualFollow(lockedEpoch,lockedId,s);
      }
    }
    AutoFollowRequest req;
    req.epoch=epoch;req.preferredId=id;
    req.beginDetection=[this]{
      desired_=true;
      if(vision_->IsRunning()&&vision_->HasInference()){reconState_=1;return;}
      reconState_=0;const auto token=++generation_;control_.Post(1,token);
    };
    req.detectionState=[this]{
      if(!desired_)return -1;
      if(vision_->IsRunning()&&vision_->HasInference())return 1;
      return reconState_.load();
    };
    const char*error=flight_->RequestVisualFollowAuto(req,s);
    if(!error){desired_=true;}
    return error;
  }
  const char*Recon(float heading,const FollowSettings&s,float searchLimit=0,float searchSpeed=.3f){
    if(!vision_||!flight_)return "follow_unavailable";
    if(flight_->IsTrackRunning()||flight_->IsBoxSearching()||flight_->IsVisualFollowing())return "busy";
    if(searchLimit>0&&!vision_->SupportsSearchClass(0))return "target_catalog_mismatch";
    desiredClass_=0;boxDesired_=false;
    ReconRequest request;request.heading=heading;request.translate=searchLimit>0;
    if(request.translate){request.searchLimitM=searchLimit;request.searchSpeed=searchSpeed;}

    request.beginDetection=[this]{desired_=true;reconState_=0;const auto token=++generation_;control_.Post(3,token);};
    request.detectionState=[this]{return desired_?reconState_.load():-1;};
    const char*error=flight_->RequestVisualRecon(request,s);
    if(!error){++generation_;reconState_=0;} // obsolete model jobs cannot cancel this newer flight request
    return error;
  }
  std::string Status()const{
    return std::to_string(epoch_.load())+","+(vision_->IsRunning()?"1":"0")+","+(vision_->HasInference()?"1":"0")+","+(flight_->IsVisualFollowing()?"1":"0")+","+std::to_string(tracks_.Selected())+","+vision_->LastError()+","+std::to_string(vision_->FramesDetected());
  }
  // ==================== 找箱拍照全流程 ====================
  // 与 Recon 同构: 飞行请求先占位, 检测流由任务在 SEARCH 相位开始时经
  // beginDetection 启动(cmd3 重启流并按 desiredClass_ 过滤出箱子类)。
  const char*BoxSearch(const BoxSearchSettings&s){
    if(!vision_||!flight_)return "vision_unavailable";
    if(flight_->IsTrackRunning()||flight_->IsVisualFollowing()||flight_->IsBoxSearching())return "busy";
    if(!s.Valid() || !vision_->SupportsSearchClass(s.targetClass))return "target_catalog_mismatch";
    desiredClass_=s.targetClass;const auto boxToken=++boxRequest_;
    ReconRequest request;
    request.beginDetection=[this,boxToken]{if(boxToken!=boxRequest_)return;boxDesired_=true;boxState_=0;const auto token=++generation_;control_.Post(3,token);};
    request.detectionState=[this,boxToken]{return boxToken==boxRequest_?boxState_.load():-1;};
    const char*error=flight_->RequestBoxSearch(s,request.beginDetection,request.detectionState);
    if(!error){++generation_;boxState_=0;} // 作废过期的模型任务, 保护新飞行请求
    else desiredClass_=0;
    return error;
  }
  // OK,BOX,<state>,<heading>,<flown>,<limit>,<id>,<detail>
  std::string BoxStatus()const{
    const auto s=flight_->GetBoxSearchStatus();
    char head[64];snprintf(head,sizeof(head),"%s,%.1f,%.1f,%.1f,",s.state.c_str(),s.heading,s.flownM,s.limitM);
    return std::string(head)+std::to_string(s.id)+","+s.detail;
  }
  void BoxStop(){
    ++boxRequest_;const bool owned=boxDesired_.exchange(false)||(flight_&&flight_->IsBoxSearching());
    if(owned){desiredClass_=0;tracks_.Reset(++epoch_,0);}boxState_=-1;
    if(flight_)flight_->RequestBoxSearchStop();
    // 任务结束后停检测流(与 FOLLOW_DETECT_STOP 同路径); 观测任务独立不受影响。
    if(!desired_&&!observation_.Active()){const auto token=++generation_;control_.Post(2,token);}
  }
 private:
  void Publish(const std::string&stage){if(event_)event_("TRK,FOLLOW_EVT,"+stage+",0,"+std::to_string(epoch_.load())+"\n");}
  VisionService*vision_=nullptr;FlightController*flight_=nullptr;Send event_,boxes_;TaskWorker control_;VisualTrackStore tracks_;
  std::atomic<bool>desired_{false};std::atomic<uint64_t>generation_{0},epoch_{0};
  std::atomic<int>reconState_{-1};
  std::atomic<bool>boxDesired_{false};std::atomic<uint64_t>boxRequest_{0};
  std::atomic<int>desiredClass_{0}; // 轨迹过滤类别: 0=人员(默认), 28=箱子(找箱任务)
  std::atomic<int>boxState_{-1};    // 找箱检测流状态: -1未就绪/0启动中/1就绪
  TargetObservation observation_;std::atomic<uint64_t>observationEpoch_{0};
};
} // namespace maicro
