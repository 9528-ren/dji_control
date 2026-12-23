#include "backend_api.h"
#include "detector.h"
#include "identity_track.h"
#include "r3_cuda_client.h"
#include "uav_search.h"
#include "uav_verification.h"

#include <algorithm>
#include <array>
#include <future>
#include <chrono>
#include <cstring>
#include <filesystem>
#include <memory>
#include <mutex>
#include <stdexcept>
#include <deque>
#include <opencv2/imgproc.hpp>

extern "C" {
#include <libavcodec/avcodec.h>
#include <libswscale/swscale.h>
}

namespace {
using namespace udta;
thread_local std::string error;

uint64_t now_ms() {
    return std::chrono::duration_cast<std::chrono::milliseconds>(
        std::chrono::steady_clock::now().time_since_epoch()).count();
}

std::optional<IdentityKind> kind(int class_id) {
    switch(class_id) {
    case 0:return IdentityKind::Person;
    case 2:return IdentityKind::Car;
    case 5:return IdentityKind::Bus;
    case 7:return IdentityKind::Truck;
    case UDTA_UAV_CLASS:return IdentityKind::Uav;
    default:return std::nullopt;
    }
}

int class_id(IdentityKind k) {
    switch(k) {
    case IdentityKind::Person:return 0;
    case IdentityKind::Car:return 2;
    case IdentityKind::Truck:return 7;
    case IdentityKind::Bus:return 5;
    case IdentityKind::Uav:return UDTA_UAV_CLASS;
    }
    return -1;
}

struct Decoder {
    AVCodecContext* codec=nullptr;
    AVCodecParserContext* parser=nullptr;
    AVFrame* frame=nullptr;
    AVFrame* latest=nullptr;
    SwsContext* scaler=nullptr;

    Decoder() {
        try {
            const auto* implementation=avcodec_find_decoder(AV_CODEC_ID_H264);
            if(!implementation) throw std::runtime_error("Missing H.264 decoder");
            codec=avcodec_alloc_context3(implementation);
            frame=av_frame_alloc();
            latest=av_frame_alloc();
            if(!codec||!frame||!latest) throw std::runtime_error("Decoder allocation");
            codec->pkt_timebase={1,1000};
            codec->thread_count=2;
            codec->thread_type=FF_THREAD_SLICE;
            if(avcodec_open2(codec,implementation,nullptr)<0) throw std::runtime_error("Opening H.264 decoder");
            reset();
        } catch(...) {
            close();
            throw;
        }
    }
    ~Decoder() {close();}
    void close() {
        if(parser) av_parser_close(parser);
        parser=nullptr;
        avcodec_free_context(&codec);
        av_frame_free(&frame);
        av_frame_free(&latest);
        sws_freeContext(scaler);
        scaler=nullptr;
    }
    void reset() {
        if(parser) av_parser_close(parser);
        parser=av_parser_init(AV_CODEC_ID_H264);
        avcodec_flush_buffers(codec);
        av_frame_unref(latest);
        if(!parser) throw std::runtime_error("H.264 parser allocation");
    }
};

struct Candidate {
    uint64_t id;
    IdentityObservation observation;
    bool review_only=false;
};
struct SeedFrame {
    uint64_t stamp;
    cv::Mat image;
    std::vector<Candidate> boxes;
};

struct Review {
    SeedFrame seed;
    std::array<uint8_t,UDTA_REVIEW_SIZE*UDTA_REVIEW_SIZE> pixels{};
    unsigned served=0;
};

Review pin_review(const SeedFrame& frame,const Candidate& candidate) {
    const auto& box=candidate.observation.box;
    const auto size=std::max(24,int(std::ceil(1.7*std::max(box.width,box.height))));
    const int x=std::max(0,int(std::floor(box.x+(box.width-size)/2)));
    const int y=std::max(0,int(std::floor(box.y+(box.height-size)/2)));
    const cv::Rect crop(x,y,std::min(size,frame.image.cols-x),std::min(size,frame.image.rows-y));
    cv::Mat sample;
    cv::resize(frame.image(crop),sample,{UDTA_REVIEW_SIZE,UDTA_REVIEW_SIZE},0,0,cv::INTER_LINEAR);
    auto map=[&](double v,int span){return std::clamp(int(v*UDTA_REVIEW_SIZE/span),0,UDTA_REVIEW_SIZE-1);};
    cv::rectangle(sample,{map(box.x-x,crop.width),map(box.y-y,crop.height)},
                  {map(box.br().x-x,crop.width),map(box.br().y-y,crop.height)},{0,185,255},1);
    Review review{SeedFrame{frame.stamp,frame.image,{candidate}}};
    for(int row=0;row<sample.rows;++row) for(int col=0;col<sample.cols;++col) {
        const auto color=sample.at<cv::Vec3b>(row,col);
        review.pixels[row*sample.cols+col]=(color[2]&0xe0)|((color[1]>>3)&0x1c)|(color[0]>>6);
    }
    return review;
}

bool use_cuda_letrack() {
    const auto* setting=std::getenv("UDTA_LETRACK_CUDA");
    if(setting&&std::strcmp(setting,"0")&&std::strcmp(setting,"1"))
        throw std::invalid_argument("UDTA_LETRACK_CUDA must be 0 or 1");
    return R3CudaClient::configured()&&(!setting||std::strcmp(setting,"0")!=0);
}

struct Backend {
    explicit Backend(const std::filesystem::path& p)
        : coco((p/"person.onnx").c_str(),DetectorSource::Coco),
          cuda_letrack(use_cuda_letrack()),
          cuda(R3CudaClient::configured()
               ? std::make_unique<R3CudaClient>(cuda_letrack?p.string():std::string{}) : nullptr),
          predictor(cuda_letrack?nullptr:
               std::make_unique<LeTrack>((p/"letrack_cold.onnx").c_str(),(p/"letrack_warm.onnx").c_str())),
          tracker(cuda_letrack?static_cast<TrackPredictor&>(*cuda):static_cast<TrackPredictor&>(*predictor)) {
        if(!cuda){
            search=std::make_unique<UavSearch>((p/"primary_one_to_one.onnx").c_str(),(p/"detector.onnx").c_str());
            verifier=std::make_unique<UavVerification>((p/"public_verifier.onnx").c_str());
        }
    }
    Detector coco;
    bool cuda_letrack;
    std::unique_ptr<R3CudaClient> cuda;
    std::unique_ptr<UavSearch> search;
    std::unique_ptr<UavVerification> verifier;
    std::unique_ptr<LeTrack> predictor;
    IdentityTrack tracker;
    Decoder decoder;
    std::mutex commands;
    std::deque<SeedFrame> history;
    uint64_t chosen=0,pending_id=0,next_id=0,last_scan=0,last_stamp=0,last_uav_sweep=0;
    std::optional<SeedFrame> pending_seed;
    std::optional<Review> review;
    std::deque<SeedFrame> review_history;
    bool clear=false;
    unsigned quick=0;

    void publish(UdtaNativeFrame& result,const Candidate& target,double gain,int x,int y) {
        if(result.count>=UDTA_MAX_BOXES) return;
        const auto& b=target.observation.box;
        const cv::Rect2d mapped((b.x-x)/gain,(b.y-y)/gain,b.width/gain,b.height/gain);
        const auto clipped=mapped&cv::Rect2d(0,0,result.width,result.height);
        if(clipped.width<2||clipped.height<2) return;
        result.boxes[result.count++]={target.id,target.review_only?UDTA_REVIEW_CLASS:class_id(target.observation.kind),
            float(clipped.x+clipped.width/2),float(clipped.y+clipped.height/2),
            float(clipped.width),float(clipped.height),float(target.observation.score)};
    }

    void infer(const cv::Mat& input,uint64_t stamp,UdtaNativeFrame& result) {
        result={};
        if(stamp==0||stamp<=last_stamp) return;
        last_stamp=stamp;
        last_scan=now_ms();
        const double gain=std::min(1280./input.cols,960./input.rows);
        const cv::Size size{static_cast<int>(std::nearbyint(input.cols*gain)),
                            static_cast<int>(std::nearbyint(input.rows*gain))};
        if(size.width<16||size.height<16) throw std::runtime_error("Unsupported UDTA image aspect ratio");
        const cv::Rect content((1280-size.width)/2,(960-size.height)/2,size.width,size.height);
        cv::Mat image=cv::Mat::zeros(960,1280,CV_8UC3);
        cv::resize(input,image(content),size);
        std::optional<SeedFrame> seed;
        uint64_t target_id=0;
        {
            const std::lock_guard<std::mutex> lock(commands);
            if(clear) {
                tracker.clear();
                chosen=0;
                clear=false;
            }
            if(pending_seed) {
                seed=std::move(pending_seed);
                target_id=pending_id;
                pending_seed.reset();
                pending_id=0;
                chosen=target_id;
                history.clear();
                review_history.clear();
                review.reset();
            }
        }
        const double task_seconds=stamp/1000.;
        if(seed){
            const auto& candidate=seed->boxes.front();
            // A frozen crop supplies appearance only. Start identity association
            // at confirmation, and publish only a fresh detector-backed result.
            const auto selected_at=candidate.review_only?task_seconds-.001:seed->stamp/1000.;
            tracker.select(seed->image,candidate.observation,selected_at);
        }
        // A stale visual selection must release the discovery stream even when
        // the pilot has not started a flight mission.
        if(tracker.selected()&&tracker.last_confirmed()->kind==IdentityKind::Uav&&
           task_seconds-tracker.confirmed_at()>UDTA_UAV_SELECTION_LOSS_MS/1000.){
            const std::lock_guard<std::mutex> lock(commands);
            tracker.clear();
            chosen=0;
            last_uav_sweep=0;
            quick=0;
        }
        const auto selected=tracker.last_confirmed();
        const bool selected_uav=selected&&selected->kind==IdentityKind::Uav;
        std::vector<IdentityObservation> detections;
        std::vector<IdentityObservation> review_proposals;
        std::vector<Detection> fixed;
        std::future<std::vector<UavCandidate>> discovery;
        if(cuda&&!selected&&quick==0){
            discovery=std::async(std::launch::async,[&]{
                return cuda->search(image,content,R3CudaClient::Mode::Discovery,stamp+500);
            });
        }
        if(!selected_uav) for(const auto& d:coco.detect(image)) {
            const auto k=kind(d.class_id);
            if(k) detections.push_back({*k,d.box,d.confidence});
            if(d.confidence>=.60 && (d.class_id==9||d.class_id==10||d.class_id==11||
               d.class_id==12||d.class_id==13))fixed.push_back(d);
        }

        std::vector<Detection> proposals;
        if(selected_uav) {
            const bool recovery=tracker.searching()&&task_seconds-tracker.confirmed_at()>.75&&stamp-last_uav_sweep>=900;
            if(recovery) last_uav_sweep=stamp;
            if(cuda){
                const auto mode=recovery?R3CudaClient::Mode::Recovery:R3CudaClient::Mode::Selected;
                for(const auto& d:cuda->search(image,content,mode,stamp+500,selected->box))proposals.push_back(d.detection);
            }else{
                proposals=recovery?search->scan(image,content):search->scan_selected(image,content,selected->box);
            }
            for(const auto& d:proposals) detections.push_back({IdentityKind::Uav,d.box,d.confidence});
        } else if(!selected) {
            if(quick>0) --quick;
            else {
                const auto reviewed=discovery.valid()?discovery.get():verifier->verify(image,content,search->scan(image,content));
                for(const auto& d:reviewed) {
                    proposals.push_back(d.detection);
                    if(d.detection.confidence<.05||
                       std::min(d.detection.box.width,d.detection.box.height)<3)continue;
                    const auto overlaps_fixture=[&](const Detection& fixture){
                        const double overlap=(fixture.box&d.detection.box).area();
                        return overlap/std::max(1.,fixture.box.area()+d.detection.box.area()-overlap)>=.42;
                    };
                    if(std::any_of(fixed.begin(),fixed.end(),overlaps_fixture))continue;
                    auto& eligible=d.verified?detections:review_proposals;
                    eligible.push_back({IdentityKind::Uav,d.detection.box,d.detection.confidence});
                }
                if(proposals.empty()||std::any_of(detections.begin(),detections.end(),
                    [](const auto& d){return d.kind==IdentityKind::Person;})) quick=3;
            }
        }

        result.width=input.cols;
        result.height=input.rows;
        result.capture_ms=stamp;
        for(auto& detection:detections)detection.box&=cv::Rect2d(content);
        detections.erase(std::remove_if(detections.begin(),detections.end(),[](const auto& d){
            return d.box.width<2||d.box.height<2;
        }),detections.end());
        if(tracker.selected()) {
            result.selected_id=chosen;
            const auto locked=tracker.update(image,detections,task_seconds);
            if(locked) publish(result,{chosen,*locked},gain,content.x,content.y);
            return;
        }

        SeedFrame available{stamp,image,{}};
        for(const auto& candidate:detections) {
            Candidate record{++next_id,candidate};
            const int previous_count=result.count;
            publish(result,record,gain,content.x,content.y);
            if(result.count>previous_count) available.boxes.push_back(std::move(record));
            if(result.count>=UDTA_MAX_BOXES) break;
        }
        SeedFrame reviewable{stamp,image,{}};
        for(auto& proposal:review_proposals){
            if(result.count>=UDTA_MAX_BOXES)break;
            proposal.box&=cv::Rect2d(content);
            if(proposal.box.width<3||proposal.box.height<3)continue;
            Candidate record{++next_id,proposal,true};
            const int prior=result.count;
            publish(result,record,gain,content.x,content.y);
            if(result.count>prior)reviewable.boxes.push_back(std::move(record));
        }
        const std::lock_guard<std::mutex> lock(commands);
        if(!reviewable.boxes.empty())review_history.push_back(std::move(reviewable));
        while(!review_history.empty()&&(review_history.size()>16||stamp-review_history.front().stamp>8000))
            review_history.pop_front();
        history.push_back(std::move(available));
        while(history.size()>6||history.front().stamp+450<stamp) history.pop_front();
    }
};

void receive(Backend& backend) {
    auto& dec=backend.decoder;
    const auto now=now_ms();
    while(avcodec_receive_frame(dec.codec,dec.frame)==0) {
        const auto* frame=dec.frame;
        if(frame->width<1||frame->width>4096||frame->height<1||frame->height>2160)
            throw std::runtime_error("Invalid decoded frame size");
        if(frame->best_effort_timestamp<=0) continue;
        const auto stamp=static_cast<uint64_t>(frame->best_effort_timestamp);
        if(stamp>now||now-stamp>450||stamp<=backend.last_stamp)continue;
        if(dec.latest->buf[0] && dec.latest->best_effort_timestamp>=frame->best_effort_timestamp)
            continue;
        av_frame_unref(dec.latest);
        av_frame_move_ref(dec.latest,dec.frame);
    }
}

void detect_latest(Backend& backend,UdtaNativeFrame& out){
    auto& dec=backend.decoder;
    const auto now=now_ms();
    auto* frame=dec.latest;
    if(!frame->buf[0]||(backend.last_scan&&now-backend.last_scan<100))return;
    const auto stamp=static_cast<uint64_t>(frame->best_effort_timestamp);
    if(stamp>now||now-stamp>450){
        av_frame_unref(frame);
        return;
    }
    cv::Mat image(frame->height,frame->width,CV_8UC3);
    dec.scaler=sws_getCachedContext(dec.scaler,frame->width,frame->height,AVPixelFormat(frame->format),
        frame->width,frame->height,AV_PIX_FMT_BGR24,SWS_FAST_BILINEAR,nullptr,nullptr,nullptr);
    if(!dec.scaler)throw std::runtime_error("H.264 color conversion");
    uint8_t* dst[]={image.data,nullptr,nullptr,nullptr};
    int stride[]={static_cast<int>(image.step),0,0,0};
    const int rows=sws_scale(dec.scaler,frame->data,frame->linesize,0,frame->height,dst,stride);
    av_frame_unref(frame);
    if(rows!=image.rows)throw std::runtime_error("Incomplete H.264 frame");
    backend.infer(image,stamp,out);
}

template<typename F> int checked(F action) {
    try {return action();}
    catch(const std::exception& e) {error=e.what();return -1;}
    catch(...) {error="UDTA native backend failure";return -1;}
}
}  // namespace

extern "C" int udta_vision_abi(){return UDTA_VISION_ABI;}
extern "C" void* udta_vision_create(const char* directory){
    try {if(directory&&*directory)return new Backend(directory);}
    catch(const std::exception& e){error=e.what();}
    catch(...){error="UDTA model initialization";}
    return nullptr;
}
extern "C" void udta_vision_destroy(void* context){delete static_cast<Backend*>(context);}
extern "C" const char* udta_vision_error(void*){return error.c_str();}

extern "C" int udta_vision_bgr(void* context,const uint8_t* data,int width,int height,
                                uint64_t stamp,UdtaNativeFrame* out) {
    if(!context||!data||!out||width<1||width>4096||height<1||height>2160)return -1;
    return checked([&]{
        static_cast<Backend*>(context)->infer(cv::Mat(height,width,CV_8UC3,const_cast<uint8_t*>(data)),stamp,*out);
        return out->width?0:1;
    });
}

extern "C" int udta_vision_push_h264(void* context,const uint8_t* bytes,unsigned size,uint64_t stamp) {
    if(!context||!bytes||!size||size>2*1024*1024)return -1;
    return checked([&]{
        auto& backend=*static_cast<Backend*>(context);
        auto& dec=backend.decoder;
        std::vector<uint8_t> padded(size+AV_INPUT_BUFFER_PADDING_SIZE);
        std::memcpy(padded.data(),bytes,size);
        auto* cursor=padded.data();
        int remaining=static_cast<int>(size),zero=0;
        while(remaining>0) {
            uint8_t* packet_data=nullptr;
            int packet_size=0;
            const int used=av_parser_parse2(dec.parser,dec.codec,&packet_data,&packet_size,cursor,
                                           remaining,stamp,stamp,0);
            if(used<0) throw std::runtime_error("H.264 parse failure");
            if(!used&&!packet_size) break;
            cursor+=used;
            remaining-=used;
            if(packet_size>0) {
                AVPacket packet{};
                packet.data=packet_data;packet.size=packet_size;
                packet.pts=dec.parser->pts;packet.dts=dec.parser->dts;
                int ret=avcodec_send_packet(dec.codec,&packet);
                if(ret==AVERROR(EAGAIN)) {receive(backend);ret=avcodec_send_packet(dec.codec,&packet);}
                if(ret<0&&ret!=AVERROR_INVALIDDATA) throw std::runtime_error("H.264 decode failure");
                receive(backend);
            }
            if(used) zero=0;
            else if(++zero>8) throw std::runtime_error("H.264 parser made no progress");
        }
        return 0;
    });
}

extern "C" int udta_vision_detect_latest(void* context,UdtaNativeFrame* out) {
    if(!context||!out)return -1;
    return checked([&]{
        *out={};
        detect_latest(*static_cast<Backend*>(context),*out);
        return out->width?0:1;
    });
}

extern "C" int udta_vision_h264(void* context,const uint8_t* bytes,unsigned size,
                                 uint64_t stamp,UdtaNativeFrame* out) {
    if(!out||udta_vision_push_h264(context,bytes,size,stamp)!=0)return -1;
    return udta_vision_detect_latest(context,out);
}

extern "C" int udta_vision_select(void* context,uint64_t id,int expected_class,uint64_t now) {
    if(!context||!id)return -1;
    return checked([&]{
        auto& backend=*static_cast<Backend*>(context);
        const std::lock_guard<std::mutex> lock(backend.commands);
        if(backend.pending_seed||backend.chosen) return 1;
        for(const auto& frame:backend.history) {
            if(now<frame.stamp||now-frame.stamp>450) continue;
            const auto found=std::find_if(frame.boxes.begin(),frame.boxes.end(),
                                          [&](const Candidate& value){return value.id==id && class_id(value.observation.kind)==expected_class;});
            if(found!=frame.boxes.end()){
                backend.pending_seed=SeedFrame{frame.stamp,frame.image,{*found}};
                backend.pending_id=id;
                backend.clear=false;
                return 0;
            }
        }
        return 1;
    });
}

extern "C" int udta_vision_review(void* context,uint64_t id,uint64_t now,int chunk,uint8_t* out){
    if(!context||!id||!out||chunk<0||chunk>=UDTA_REVIEW_CHUNKS)return -1;
    return checked([&]{
        auto& backend=*static_cast<Backend*>(context);
        const std::lock_guard<std::mutex> lock(backend.commands);
        if(backend.chosen||backend.pending_seed||backend.clear)return 1;
        if(chunk==0){
            for(const auto& frame:backend.review_history){
                if(now<frame.stamp||now-frame.stamp>8000)continue;
                const auto candidate=std::find_if(frame.boxes.begin(),frame.boxes.end(),
                    [id](const Candidate& box){return box.id==id;});
                if(candidate==frame.boxes.end())continue;
                if(!backend.review||backend.review->seed.boxes.front().id!=id)
                    backend.review=pin_review(frame,*candidate);
                break;
            }
        }
        auto& review=backend.review;
        if(!review||review->seed.boxes.front().id!=id||now<review->seed.stamp||
           now-review->seed.stamp>8000)return 1;
        std::memcpy(out,review->pixels.data()+chunk*UDTA_REVIEW_CHUNK,UDTA_REVIEW_CHUNK);
        review->served|=1U<<chunk;
        return 0;
    });
}

extern "C" int udta_vision_confirm_review(void* context,uint64_t id,uint64_t now){
    if(!context||!id)return -1;
    return checked([&]{
        auto& backend=*static_cast<Backend*>(context);
        const std::lock_guard<std::mutex> lock(backend.commands);
        auto& review=backend.review;
        if(backend.chosen||backend.pending_seed||backend.clear||!review||
           review->seed.boxes.front().id!=id||review->served!=(1U<<UDTA_REVIEW_CHUNKS)-1||
           now<review->seed.stamp||now-review->seed.stamp>8000)return 1;
        backend.pending_seed=std::move(review->seed);
        backend.pending_id=id;
        review.reset();
        return 0;
    });
}

extern "C" void udta_vision_clear(void* context){
    if(!context)return;
    auto& backend=*static_cast<Backend*>(context);
    const std::lock_guard<std::mutex> lock(backend.commands);
    backend.clear=true;
    backend.pending_seed.reset();
    backend.history.clear();
    backend.review_history.clear();
    backend.review.reset();
}
extern "C" void udta_vision_reset(void* context){
    if(!context)return;
    auto& backend=*static_cast<Backend*>(context);
    udta_vision_clear(context);
    checked([&]{backend.decoder.reset();backend.last_stamp=0;backend.last_scan=0;backend.last_uav_sweep=0;return 0;});
}

extern "C" void udta_vision_reset_decoder(void* context){
    if(!context)return;
    checked([&]{static_cast<Backend*>(context)->decoder.reset();return 0;});
}
