#include <cassert>
#include <iostream>
#include <vector>
#include <opencv2/core.hpp>
#include "../runtime/manual_roi/RoiApi.h"
extern "C" {
#include <libavcodec/avcodec.h>
}
int main(){
 void*r=m3_roi_create();assert(r);M3RoiSnapshot s{};cv::RNG random(123);
 cv::Mat texture(48,48,CV_8UC3);random.fill(texture,cv::RNG::UNIFORM,0,255);
 auto image=[&](int x,bool target=true){cv::Mat frame(240,320,CV_8UC3,cv::Scalar(16,16,16));if(target)texture.copyTo(frame(cv::Rect(x,96,48,48)));return frame;};
 auto frame=image(100);assert(!m3_roi_bgr(r,frame.data,320,240,1000));assert(!m3_roi_get(r,&s));
 assert(m3_roi_set(r,s.frame,124.f/320,.5f,48.f/320,.2f,1500)==-2); // stale preview
 assert(m3_roi_set(r,s.frame,.1f,.1f,.1f,.1f,1000)==-4); // featureless background
 assert(!m3_roi_set(r,s.frame,124.f/320,.5f,48.f/320,.2f,1000));
 uint64_t token=0;
 for(int i=1;i<=8;i++){frame=image(100+i*2);assert(!m3_roi_bgr(r,frame.data,320,240,1000+i*100));assert(!m3_roi_get(r,&s));assert(s.state==1);if(!token)token=s.token;assert(token==s.token);assert(std::abs(s.x-(124+i*2)/320.f)<.02f);}
 assert(s.frames>=3&&s.stamp-s.since>=300);
 frame=image(0,false);m3_roi_bgr(r,frame.data,320,240,1900);m3_roi_get(r,&s);assert(s.state==2);
 frame=image(116);m3_roi_bgr(r,frame.data,320,240,2000);m3_roi_get(r,&s);assert(s.state==2); // no automatic identity switch/reacquisition
 m3_roi_reset(r);m3_roi_get(r,&s);assert(!s.frame);
 // Exercise the real H.264 decoder and partial-packet parser, not only a BGR shortcut.
 const AVCodec*c=avcodec_find_encoder_by_name("libx264");assert(c);
 AVCodecContext*enc=avcodec_alloc_context3(c);enc->width=320;enc->height=240;enc->pix_fmt=AV_PIX_FMT_YUV420P;enc->time_base={1,10};enc->framerate={10,1};enc->gop_size=10;enc->max_b_frames=0;
 AVDictionary*options=nullptr;av_dict_set(&options,"preset","ultrafast",0);av_dict_set(&options,"tune","zerolatency",0);assert(!avcodec_open2(enc,c,&options));av_dict_free(&options);
 AVFrame*f=av_frame_alloc();f->format=enc->pix_fmt;f->width=enc->width;f->height=enc->height;assert(!av_frame_get_buffer(f,32));
 for(int i=0;i<10;i++){assert(!av_frame_make_writable(f));for(int y=0;y<240;y++)for(int x=0;x<320;x++)f->data[0][y*f->linesize[0]+x]=(x+y+i)%220+16;
  for(int y=0;y<120;y++){std::fill(f->data[1]+y*f->linesize[1],f->data[1]+y*f->linesize[1]+160,128);std::fill(f->data[2]+y*f->linesize[2],f->data[2]+y*f->linesize[2]+160,128);}f->pts=i;assert(!avcodec_send_frame(enc,f));
  AVPacket*p=av_packet_alloc();while(avcodec_receive_packet(enc,p)==0){for(int offset=0;offset<p->size;offset+=53){const int n=std::min(53,p->size-offset);assert(!m3_roi_h264(r,p->data+offset,n,3000+i*100));}av_packet_unref(p);}av_packet_free(&p);
 }
 assert(!m3_roi_get(r,&s)&&s.frame>0&&s.width==320&&s.height==240);
 av_frame_free(&f);avcodec_free_context(&enc);m3_roi_destroy(r);
 std::cout<<"MANUAL_REGION_TEST_OK: BGR, motion, stable identity, loss, texture, stale preview, real chunked H264\n";
}
