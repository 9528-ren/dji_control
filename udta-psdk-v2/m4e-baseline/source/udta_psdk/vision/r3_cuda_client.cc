#include "r3_cuda_client.h"

#include <cerrno>
#include <cmath>
#include <cstdlib>
#include <signal.h>
#include <spawn.h>
#include <stdexcept>
#include <sys/socket.h>
#include <sys/wait.h>
#include <poll.h>
#include <unistd.h>

extern char** environ;

namespace udta {
namespace {
constexpr uint32_t kMagic = 0x34524455; // "UDR4" on little endian ARM64/x86-64.
struct Request {
    uint32_t deadline_low, deadline_high;
    int32_t mode, left, top, right, bottom;
    float x, y, width, height;
};
struct Header { uint32_t magic, count, compute_ms; };
struct Box { float left, top, right, bottom, score; uint32_t verified; };
static_assert(sizeof(Request)==44&&sizeof(Header)==12&&sizeof(Box)==24);

const char* required(const char* name) {
    const auto* value=std::getenv(name);
    if(!value||!*value) throw std::runtime_error(std::string("Missing ")+name);
    return value;
}
}

bool R3CudaClient::configured() {
    const auto* script=std::getenv("UDTA_R3_WORKER");
    return script&&*script;
}

R3CudaClient::R3CudaClient(const std::string& tracking_models) {
    const auto* script=required("UDTA_R3_WORKER");
    const auto* manifest=required("UDTA_R3_MANIFEST");
    const auto* assets=required("UDTA_R3_ACCEL_DIRECTORY");
    const auto* python=std::getenv("UDTA_R3_PYTHON");
    if(!python||!*python) python="/usr/bin/python3";
    int pair[2];
    if(socketpair(AF_UNIX,SOCK_STREAM|SOCK_CLOEXEC,0,pair)!=0)
        throw std::runtime_error("Opening R3 worker channel");
    posix_spawn_file_actions_t actions;
    int rc=posix_spawn_file_actions_init(&actions);
    if(!rc){
        rc=posix_spawn_file_actions_adddup2(&actions,pair[1],STDIN_FILENO);
        if(!rc) rc=posix_spawn_file_actions_adddup2(&actions,pair[1],STDOUT_FILENO);
        const char* args[]{python,"-B",script,manifest,"--acceleration-directory",assets,
                           tracking_models.empty()?nullptr:"--tracking-model-directory",
                           tracking_models.c_str(),nullptr};
        if(!rc) rc=posix_spawn(&worker_,python,&actions,nullptr,const_cast<char* const*>(args),environ);
        posix_spawn_file_actions_destroy(&actions);
    }
    ::close(pair[1]);
    channel_=pair[0];
    try {
        if(rc!=0) throw std::runtime_error("Starting R3 worker");
        Header ready{};
        transfer(&ready,sizeof(ready),false,Clock::now()+std::chrono::seconds(90));
        if(ready.magic!=kMagic||ready.count!=0||ready.compute_ms!=0)
            throw std::runtime_error("Invalid R3 worker startup message");
    } catch(...) {
        close();
        throw;
    }
}

void R3CudaClient::initialize(const cv::Mat& rgb,cv::Rect2d box) {
    if(!search(rgb,{0,0,rgb.cols,rgb.rows},Mode::TrackInitialize,0,box).empty())
        throw std::runtime_error("Unexpected LETrack initialization response");
}

cv::Rect2d R3CudaClient::track(const cv::Mat& rgb) {
    const auto result=search(rgb,{0,0,rgb.cols,rgb.rows},Mode::TrackUpdate,0);
    if(result.size()!=1)throw std::runtime_error("Missing CUDA LETrack prediction");
    return result.front().detection.box;
}

R3CudaClient::~R3CudaClient() { close(); }

void R3CudaClient::close() noexcept {
    if(channel_>=0) ::close(channel_);
    channel_=-1;
    if(worker_>0) {
        int status;
        if(waitpid(worker_,&status,WNOHANG)==0){
            kill(worker_,SIGKILL);
            while(waitpid(worker_,&status,0)<0&&errno==EINTR){}
        }
    }
    worker_=-1;
}

void R3CudaClient::transfer(void* data,size_t size,bool sending,Clock::time_point deadline) {
    auto* cursor=static_cast<uint8_t*>(data);
    while(size){
        const auto remaining=std::chrono::duration_cast<std::chrono::milliseconds>(deadline-Clock::now()).count();
        if(remaining<=0) throw std::runtime_error("R3 worker deadline");
        pollfd fd{channel_,static_cast<short>(sending?POLLOUT:POLLIN),0};
        const int ready=poll(&fd,1,static_cast<int>(remaining));
        if(ready<0&&errno==EINTR) continue;
        if(ready<=0) throw std::runtime_error("R3 worker deadline");
        const auto n=sending?send(channel_,cursor,size,MSG_DONTWAIT|MSG_NOSIGNAL)
                            :recv(channel_,cursor,size,MSG_DONTWAIT);
        if(n<0&&(errno==EINTR||errno==EAGAIN||errno==EWOULDBLOCK)) continue;
        if(n<=0) throw std::runtime_error("R3 worker disconnected");
        cursor+=n;
        size-=static_cast<size_t>(n);
    }
}

std::vector<UavCandidate> R3CudaClient::search(const cv::Mat& image,cv::Rect content,Mode mode,
                                               uint64_t deadline_ms,cv::Rect2d tracked) {
    if(channel_<0) throw std::runtime_error("R3 worker is unavailable");
    if(image.cols!=1280||image.rows!=960||image.type()!=CV_8UC3||!image.isContinuous())
        throw std::invalid_argument("Invalid R3 worker canvas");
    try {
        const auto deadline=Clock::now()+std::chrono::seconds(2);
        Request req{static_cast<uint32_t>(deadline_ms),static_cast<uint32_t>(deadline_ms>>32),
                    static_cast<int32_t>(mode),content.x,content.y,content.br().x,content.br().y,
                    float(tracked.x),float(tracked.y),float(tracked.width),float(tracked.height)};
        transfer(&req,sizeof(req),true,deadline);
        // send() does not modify the caller's pixels.
        transfer(const_cast<uint8_t*>(image.ptr()),image.total()*image.elemSize(),true,deadline);
        Header response{};
        transfer(&response,sizeof(response),false,deadline);
        if(response.magic!=kMagic||response.count>128) throw std::runtime_error("Invalid R3 worker response");
        std::vector<Box> boxes(response.count);
        transfer(boxes.data(),boxes.size()*sizeof(Box),false,deadline);
        std::vector<UavCandidate> result;
        for(const auto& b:boxes){
            if(!std::isfinite(b.left)||!std::isfinite(b.top)||!std::isfinite(b.right)||
               !std::isfinite(b.bottom)||!std::isfinite(b.score)||b.verified>1||
               b.right<=b.left||b.bottom<=b.top||b.score<0||b.score>1)continue;
            const cv::Rect2d rect(b.left,b.top,b.right-b.left,b.bottom-b.top);
            result.push_back({{rect,b.score,0},mode==Mode::Discovery,b.verified==1});
        }
        return result;
    } catch(...) {
        close();
        throw;
    }
}
} // namespace udta
