#include "RoiApi.h"
#include <opencv2/core.hpp>
#include <opencv2/imgproc.hpp>
#include <deque>
#include <mutex>
#include <cmath>
extern "C" {
#include <libavcodec/avcodec.h>
#include <libswscale/swscale.h>
}
struct Roi {
 struct Frame{cv::Mat gray;uint64_t id,stamp;};
 std::mutex mutex;std::deque<Frame> history;cv::Mat pattern;cv::Rect2f box;
 M3RoiSnapshot s{};uint64_t serial=0;
 AVCodecContext*decoder=nullptr;AVCodecParserContext*parser=nullptr;AVFrame*decoded=nullptr;SwsContext*scale=nullptr;
 Roi(){auto*c=avcodec_find_decoder(AV_CODEC_ID_H264);if(!c)return;decoder=avcodec_alloc_context3(c);decoder->thread_count=1;decoder->flags|=AV_CODEC_FLAG_LOW_DELAY;if(avcodec_open2(decoder,c,nullptr)<0){avcodec_free_context(&decoder);return;}parser=av_parser_init(AV_CODEC_ID_H264);decoded=av_frame_alloc();}
 ~Roi(){if(parser)av_parser_close(parser);av_frame_free(&decoded);avcodec_free_context(&decoder);sws_freeContext(scale);}
 void update(const uint8_t*data,int w,int h,int stride,uint64_t stamp,bool gray){
  if(!data||w<16||h<16||w>4096||h>2160)return;
  cv::Mat input(h,w,gray?CV_8UC1:CV_8UC3,const_cast<uint8_t*>(data),stride),image;
  if(gray)image=input.clone();else cv::cvtColor(input,image,cv::COLOR_BGR2GRAY);
  const double ratio=std::min(1.,640./w);cv::resize(image,image,cv::Size(),ratio,ratio,cv::INTER_AREA);
  std::lock_guard<std::mutex>lock(mutex);
  if(s.width&&((s.width!=w)||(s.height!=h))){pattern.release();history.clear();s.state=2;}
  s.width=w;s.height=h;s.stamp=stamp;s.frame=++serial;
  history.push_back({image,s.frame,stamp});while(history.size()>8)history.pop_front();
  if(pattern.empty()||s.state!=1)return;
  const cv::Rect bounds(0,0,image.cols,image.rows);
  auto search=(cv::Rect(box.x-48,box.y-48,box.width+96,box.height+96)&bounds);
  float best=-1;cv::Rect chosen;cv::Mat bestScores;cv::Point peak;
  for(float factor:{.97f,1.f,1.03f}){
   const cv::Size size(std::max(8,int(box.width*factor)),std::max(8,int(box.height*factor)));
   if(size.width>search.width||size.height>search.height)continue;
   cv::Mat tpl,scores;cv::resize(pattern,tpl,size);cv::matchTemplate(image(search),tpl,scores,cv::TM_CCOEFF_NORMED);
   double score;cv::Point at;cv::minMaxLoc(scores,nullptr,&score,nullptr,&at);
   if(std::isfinite(score)&&score>best){best=score;chosen={search.x+at.x,search.y+at.y,size.width,size.height};bestScores=scores;peak=at;}
  }
  s.score=best;
  if(best<.78f||chosen.empty()){s.state=2;return;}
  // A competing distant correlation peak is ambiguous, even if the best is high.
  auto exclude=cv::Rect(peak.x-std::max(4,chosen.width/2),peak.y-std::max(4,chosen.height/2),std::max(8,chosen.width),std::max(8,chosen.height))&cv::Rect(0,0,bestScores.cols,bestScores.rows);
  bestScores(exclude).setTo(-1);double second;cv::minMaxLoc(bestScores,nullptr,&second);
  if(std::isfinite(second)&&second>best-.08){s.state=2;return;}
  box=chosen;s.x=(box.x+box.width/2)/image.cols;s.y=(box.y+box.height/2)/image.rows;s.w=box.width/image.cols;s.h=box.height/image.rows;
  if(!s.frames)s.since=stamp;++s.frames;
  // Keep the original appearance template: no adaptation to background/occluders.
 }
};
extern "C" void*m3_roi_create(){try{return new Roi;}catch(...){return nullptr;}}
extern "C" void m3_roi_destroy(void*p){delete static_cast<Roi*>(p);}
extern "C" void m3_roi_reset(void*p){auto*r=static_cast<Roi*>(p);std::lock_guard<std::mutex>l(r->mutex);r->pattern.release();r->history.clear();r->s={};if(r->decoder)avcodec_flush_buffers(r->decoder);if(r->parser){av_parser_close(r->parser);r->parser=av_parser_init(AV_CODEC_ID_H264);}}
extern "C" int m3_roi_bgr(void*p,const uint8_t*d,int w,int h,uint64_t t){try{static_cast<Roi*>(p)->update(d,w,h,w*3,t,false);return 0;}catch(...){return -1;}}
extern "C" int m3_roi_get(void*p,M3RoiSnapshot*out){if(!p||!out)return -1;auto*r=static_cast<Roi*>(p);std::lock_guard<std::mutex>l(r->mutex);*out=r->s;return out->frame?0:-1;}
extern "C" int m3_roi_set(void*p,uint64_t id,float x,float y,float w,float h,uint64_t now){
 if(!p||!std::isfinite(x)||!std::isfinite(y)||!std::isfinite(w)||!std::isfinite(h)||w<=0||h<=0||w>.6||h>.6||x-w/2<0||x+w/2>1||y-h/2<0||y+h/2>1)return -1;
 auto*r=static_cast<Roi*>(p);std::lock_guard<std::mutex>l(r->mutex);
 for(auto&f:r->history)if(f.id==id){
  if(now<f.stamp||now-f.stamp>400)return -2;
  cv::Rect b(int((x-w/2)*f.gray.cols),int((y-h/2)*f.gray.rows),int(w*f.gray.cols),int(h*f.gray.rows));
  if(b.width<12||b.height<12||((b&cv::Rect(0,0,f.gray.cols,f.gray.rows))!=b))return -3;
  cv::Scalar mean,sd;cv::meanStdDev(f.gray(b),mean,sd);if(sd[0]<8)return -4;
  r->pattern=f.gray(b).clone();r->box=b;r->s.token=++r->serial;r->s.state=1;r->s.frames=0;r->s.since=0;r->s.x=x;r->s.y=y;r->s.w=w;r->s.h=h;r->s.score=1;return 0;
 }return -2;
}
extern "C" int m3_roi_h264(void*p,const uint8_t*d,int n,uint64_t t){
 auto*r=static_cast<Roi*>(p);if(!r||!r->decoder||!r->parser||!r->decoded||n<=0)return -1;
 try{std::vector<uint8_t>padded(d,d+n);padded.resize(n+AV_INPUT_BUFFER_PADDING_SIZE,0);const uint8_t*in=padded.data();int left=n;
 while(left>0){uint8_t*out=nullptr;int size=0;int used=av_parser_parse2(r->parser,r->decoder,&out,&size,in,left,AV_NOPTS_VALUE,AV_NOPTS_VALUE,0);if(used<0)return -1;in+=used;left-=used;if(size){AVPacket packet{};packet.data=out;packet.size=size;packet.pts=t;int rc=avcodec_send_packet(r->decoder,&packet);if(rc<0&&rc!=AVERROR(EAGAIN))return -1;
 while(avcodec_receive_frame(r->decoder,r->decoded)==0){auto*f=r->decoded;if(f->decode_error_flags||(f->flags&AV_FRAME_FLAG_CORRUPT)){std::lock_guard<std::mutex>l(r->mutex);r->s.state=2;continue;}if(f->width<=0||f->height<=0||f->width>4096||f->height>2160)return -1;
  const int w=std::min(640,f->width),h=std::max(16,f->height*w/f->width);std::vector<uint8_t>gray(w*h);uint8_t*dst[]={gray.data(),nullptr,nullptr,nullptr};int stride[]={w,0,0,0};
  r->scale=sws_getCachedContext(r->scale,f->width,f->height,(AVPixelFormat)f->format,w,h,AV_PIX_FMT_GRAY8,SWS_FAST_BILINEAR,nullptr,nullptr,nullptr);if(!r->scale)return -1;
  sws_scale(r->scale,f->data,f->linesize,0,f->height,dst,stride);auto stamp=f->best_effort_timestamp==AV_NOPTS_VALUE?t:(uint64_t)f->best_effort_timestamp;
  r->update(gray.data(),w,h,w,stamp,true);
 }}if(!used&&!size)break;}return 0;}catch(...){return -1;}
}
