#pragma once
#include <atomic>
#include <cstdio>
#include <functional>
#include <memory>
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
      if(manual_)return;
      if(!desired_&&!boxDesired_)return;
      const auto stamp=r.captureMs?r.captureMs:now;
      if(now<stamp||now-stamp>1200)return;
      const auto frame=tracks_.Update(r,stamp);
      std::string line="VDET,"+std::to_string(frame.epoch)+","+std::to_string(frame.frame)+","+std::to_string(now-stamp)+","+std::to_string(frame.width)+","+std::to_string(frame.height)+","+std::to_string(frame.boxes.size());
      for(const auto&b:frame.boxes){char buf[144];snprintf(buf,sizeof(buf),",%llu,%d,%d,%d,%d,%d,%d",(unsigned long long)b.id,b.klass,(int)(b.x*10000),(int)(b.y*10000),(int)(b.w*10000),(int)(b.h*10000),(int)(b.confidence*100));line+=buf;}
      if(boxes_)boxes_(line+"\n");
    });
    vision_->SetRegionCallback([this](const M3RoiSnapshot&s){
      const auto now=FollowNowMs();if(!s.frame||now<s.stamp)return;
      if(s.frame==regionFrame_)return;regionFrame_=s.frame;
      char buf[256];snprintf(buf,sizeof(buf),"RFRAME,%llu,%llu,%llu,%d,%d,%d,%llu,%.5f,%.5f,%.5f,%.5f,%.3f,%d,%llu\n",
        (unsigned long long)epoch_.load(),(unsigned long long)s.frame,(unsigned long long)(now-s.stamp),s.width,s.height,s.state,(unsigned long long)s.token,s.x,s.y,s.w,s.h,s.score,s.frames,(unsigned long long)(s.since&&s.stamp>=s.since?s.stamp-s.since:0));
      if(boxes_)boxes_(buf);
      if(manual_)tracks_.UpdateManual(epoch_,s.token,s.stamp,s.frame,s.width,s.height,s.x,s.y,s.w,s.h,s.score,s.state==1&&s.frames>=3&&s.since&&s.stamp-s.since>=300);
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
        // Parameterized gimbal tasks must use the same main camera as the App.
        // Falling back to FPV would pair its image with another camera's pitch.
        const int rc=taskV3_?vision_->Start(DJI_LIVEVIEW_CAMERA_POSITION_NO_1,DJI_LIVEVIEW_CAMERA_SOURCE_DEFAULT):vision_->StartWithFallback(DJI_LIVEVIEW_CAMERA_SOURCE_DEFAULT);
        if(token!=generation_||(!desired_&&!boxDesired_&&!observation_.Active())){vision_->Pause();return;}
        reconState_=rc?-1:1;boxState_=reconState_.load();Publish(rc?"DETECT_ERROR":"DETECT_READY");
      }else {reconState_=-1;vision_->Pause();tracks_.Reset(++epoch_,desiredClass_.load());Publish("DETECT_STOPPED");}
    });
  }
  bool IsDesired()const{return desired_.load();}
  void Enable(bool enabled){
    manual_=false;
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
  const char*Recon(float heading,const FollowSettings&s,float searchLimit=0,float searchSpeed=1.f,int targetClass=0,float cameraPitch=0,VisionNavigationPolicy policy=VisionNavigationPolicy::FusedPosition){
    if(!vision_||!flight_)return "follow_unavailable";
    if(flight_->IsTrackRunning()||flight_->IsBoxSearching()||flight_->IsVisualFollowing())return "busy";
    if(searchLimit>0&&!vision_->SupportsSearchClass(targetClass))return "target_catalog_mismatch";
    manual_=false;taskV3_=s.liveSpeed!=nullptr;desiredClass_=targetClass;boxDesired_=false;
    ReconRequest request;request.heading=heading;request.targetClass=targetClass;request.cameraPitch=cameraPitch;request.navigation=policy;request.liveSpeed=s.liveSpeed;request.translate=searchLimit>0;
    if(request.translate){request.searchLimitM=searchLimit;request.searchSpeed=searchSpeed;}

    auto once=std::make_shared<std::atomic<bool>>(false);
    request.beginDetection=[this,once]{if(once->exchange(true))return;desired_=true;reconState_=0;const auto token=++generation_;control_.Post(3,token);};
    request.detectionState=[this]{return desired_?reconState_.load():-1;};
    const char*error=flight_->RequestVisualRecon(request,s);
    request.beginDetection(); // Detection starts on task entry, including a preflight rejection preview.
    return error;
  }
  const char*TaskStart(const VisionTaskSettings&s){
    if(!s.Valid())return "task_args";
    if(!flight_||flight_->IsTrackRunning()||flight_->IsBoxSearching()||flight_->IsVisualFollowing())return "busy";
    if(event_)event_("TRK,TASK_EVT,POLICY,"+std::string(s.kind==VisionTaskSettings::PHOTO||s.kind==VisionTaskSettings::ROI_PHOTO?"PHOTO":"FOLLOW")+","+(s.navigation==VisionNavigationPolicy::FloatOrFix?"1":"0")+"\n");
    if(s.Manual()){
      const auto roi=vision_->Region().Snapshot();const auto now=FollowNowMs();
      if(!manual_||s.roiEpoch!=epoch_||s.roiToken!=roi.token||roi.state!=1||roi.frames<3||!roi.since||roi.stamp<roi.since||roi.stamp-roi.since<300||now<roi.stamp||now-roi.stamp>400)return "roi_stale";
      liveSpeed_.Set(s.speed);const char*e=nullptr;
      if(s.kind==VisionTaskSettings::ROI_PHOTO){
        BoxSearchSettings b;b.heading=s.heading;b.speed=s.speed;b.limitM=s.limitM;b.targetClass=-2;b.manualEpoch=s.roiEpoch;b.manualId=s.roiToken;b.navigation=s.navigation;b.liveSpeed=&liveSpeed_;
        e=flight_->RequestBoxSearch(b,[]{},[this]{return desired_&&vision_->IsRunning()?1:-1;});
      }else{
        FollowSettings f;f.speed=s.speed;f.heightFraction=s.heightFraction;f.liveSpeed=&liveSpeed_;f.requireNavigation=true;f.navigation=s.navigation;f.targetClass=-2;f.limitM=s.limitM;
        e=flight_->RequestVisualFollow(s.roiEpoch,s.roiToken,f);
      }
      if(!e)taskV3_=true;return e;
    }
    manual_=false;liveSpeed_.Set(s.speed);
    const char*error=nullptr;
    if(s.kind==VisionTaskSettings::PHOTO){
      BoxSearchSettings b;b.heading=s.heading;b.speed=s.speed;b.targetClass=s.targetClass;b.limitM=s.limitM;
      b.cameraPitch=s.cameraPitch;b.navigation=s.navigation;b.approachFraction=s.heightFraction;b.liveSpeed=&liveSpeed_;
      error=BoxSearch(b);
    }else{
      FollowSettings f;f.speed=s.speed;f.heightFraction=s.heightFraction;f.liveSpeed=&liveSpeed_;
      error=Recon(s.heading,f,s.limitM,s.speed,s.targetClass,s.cameraPitch,s.navigation);
    }
    if(!error)taskV3_=true;return error;
  }
  bool ManualAvailable()const{return vision_&&vision_->Region().Ready();}
  const char*RegionSet(uint64_t epoch,uint64_t frame,float x,float y,float w,float h){
    if(!ManualAvailable())return "roi_backend_unavailable";
    if(flight_->IsTrackRunning()||flight_->IsBoxSearching()||flight_->IsVisualFollowing())return "busy";
    if(vision_->CurrentPosition()!=DJI_LIVEVIEW_CAMERA_POSITION_NO_1)return "roi_camera_mismatch";
    if(epoch!=epoch_)return "stream_changed";
    const int rc=vision_->Region().Set(frame,x,y,w,h,FollowNowMs());
    if(rc)return rc==-4?"roi_low_texture":rc==-3?"roi_too_small":rc==-2?"roi_frame_stale":"roi_args";
    manual_=true;desired_=true;desiredClass_=-2;tracks_.Reset(epoch_,-2);return nullptr;
  }
  const char*TaskSpeed(float speed){
    if(!taskV3_||!flight_||(!flight_->IsVisualFollowing()&&!flight_->IsBoxSearching()))return "task_inactive";
    if(!liveSpeed_.Set(speed))return "task_speed";
    if(event_)event_("TRK,TASK_EVT,SPEED,"+std::to_string(speed)+"\n");
    return nullptr;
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
    manual_=false;taskV3_=s.liveSpeed!=nullptr;desiredClass_=s.targetClass;const auto boxToken=++boxRequest_;
    ReconRequest request;
    auto once=std::make_shared<std::atomic<bool>>(false);
    request.beginDetection=[this,boxToken,once]{if(boxToken!=boxRequest_||once->exchange(true))return;boxDesired_=true;boxState_=0;const auto token=++generation_;control_.Post(3,token);};
    request.detectionState=[this,boxToken]{return boxToken==boxRequest_?boxState_.load():-1;};
    const char*error=flight_->RequestBoxSearch(s,request.beginDetection,request.detectionState);
    request.beginDetection(); // A rejected motion request can still show detection for manual recovery.
    return error;
  }
  // OK,BOX,<state>,<heading>,<flown>,<limit>,<id>,<detail>
  std::string BoxStatus()const{
    const auto s=flight_->GetBoxSearchStatus();
    char head[64];snprintf(head,sizeof(head),"%s,%.1f,%.1f,%.1f,",s.state.c_str(),s.heading,s.flownM,s.limitM);
    return std::string(head)+std::to_string(s.id)+","+s.detail;
  }
  // BOX_GO: 仅 WAIT_CONFIRM 悬停等待时放行接近拍照; 其余状态拒绝, 不改任何在飞语义。
  const char*BoxGo(){
    if(!flight_)return "vision_unavailable";
    if(!flight_->IsBoxSearching())return "box_inactive";
    if(flight_->GetBoxSearchStatus().state!="WAIT_CONFIRM")return "box_not_waiting";
    return flight_->ConfirmBoxSearch()?nullptr:"box_not_waiting";
  }
  // BOX_PAUSE / BOX_RESUME: 只动任务暂停标志, 不改检测流与在飞语义;
  // 暂停中仍要求 BOX_STAT 续租, 失联保护(3.5s 租约)照常刹停。
  const char*BoxPause(){
    if(!flight_)return "vision_unavailable";
    if(!flight_->IsBoxSearching())return "box_inactive";
    return flight_->PauseBoxSearch()?nullptr:"box_not_pausable";
  }
  const char*BoxResume(){
    if(!flight_)return "vision_unavailable";
    if(!flight_->IsBoxSearching())return "box_inactive";
    return flight_->ResumeBoxSearch()?nullptr:"box_not_paused";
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
  std::atomic<bool>manual_{false},taskV3_{false};uint64_t regionFrame_=0;
  LiveVisionSpeed liveSpeed_;
  TargetObservation observation_;std::atomic<uint64_t>observationEpoch_{0};
};
} // namespace maicro
