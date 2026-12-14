#include <stdio.h>
#include <signal.h>
#include <sys/resource.h>
#include <unistd.h>

#include <condition_variable>
#include <cstdlib>
#include <cstring>
#include <mutex>
#include <string>

#include "MaicroLogger.inl"
#include "mop/SelfUpgrade.h"
#include "pipeline/Pipeline_M3Gimbal.h"
#include "version.h"
#include "vision/ObservationPreview.h"

using namespace maicro;

static void raiseFdLimit() {
  struct rlimit rl;
  if (getrlimit(RLIMIT_NOFILE, &rl) != 0) {
    ::write(2, "[FD] getrlimit failed\n", 22);
    return;
  }
  int old_cur = (int)rl.rlim_cur;
  // **只提软限制, 不动硬限制**: 原实现把 rlim_max 也写成 8192, 而普通用户
  // 降低硬限制不可逆, 且当硬限制本就低于目标值时 setrlimit 会整体失败。
  // PSDK 的 USB bulk + 图传解码要开大量 fd, 默认软限制 1024 会耗尽,
  // 表现为 hal_usb_bulk.c "Too many open files"(errno 24),
  // 进而 DjiLiveview_Init 一直等不到端点而阻塞。
  rlim_t want = 65536;
  if (rl.rlim_max != RLIM_INFINITY && rl.rlim_max < want) {
    want = rl.rlim_max;  // 不得超过硬限制
  }
  rl.rlim_cur = want;
  if (setrlimit(RLIMIT_NOFILE, &rl) == 0) {
    char buf[96];
    int n = snprintf(buf, sizeof(buf), "[FD] limit %d -> %d (max=%ld)\n",
                     old_cur, (int)want,
                     rl.rlim_max == RLIM_INFINITY ? -1L : (long)rl.rlim_max);
    if (n > 0) ::write(2, buf, (size_t)n);
    MAICRO_INFO("fd limit: %d -> %d", old_cur, (int)want);
  } else {
    char buf[96];
    int n = snprintf(buf, sizeof(buf), "[FD] setrlimit failed errno=%d\n", errno);
    if (n > 0) ::write(2, buf, (size_t)n);
    MAICRO_ERROR("fd limit setrlimit failed errno=%d", errno);
  }
}

static bool s_finishFlag = false;
static std::mutex s_finishMutex;
static std::condition_variable s_finishedCond;

static void handleSig(int singal) {
  if (SIGINT == singal || SIGTERM == singal) {
    std::unique_lock<std::mutex> lck(s_finishMutex);
    s_finishFlag = true;
    s_finishedCond.notify_one();
  }
}

static void initLog(const std::string &logFile) {
  maicro::Logger::instance().init("m3_widget_gimbal", logFile.c_str());
}

// 用法: m3_widget_gimbal [配置文件] [日志文件]
int main(int argc, char *argv[]) {
  if (argc > 1 && std::strcmp(argv[1], "--preview-observation") == 0) {
    return observation_preview::Run(argc, argv);
  }

  std::string cfgPath = argc > 1 ? argv[1] : "cfg/m3_gimbal.cfg";
  std::string logFile = argc > 2 ? argv[2] : "log/m3_widget_gimbal.log";

  initLog(logFile);
  raiseFdLimit();

  // 若 App 已上传完新程序(UPG,END 成功), 在这里替换自身并 exec 新程序:
  // 遥控器上点"重启无人机" -> 本程序重新启动 -> 应用更新, 全程不需要登录设备。
  // M400 ROS 桥模式: 不做自升级 exec(控制台经 socket 操控, 升级走部署流程)。
  const char *bridgeSocket = std::getenv("M4E_ROS_BRIDGE_SOCKET");
  if (!bridgeSocket || !*bridgeSocket) {
    maicro::upgrade::ApplyPendingAndExec(argc, argv);
  }

  signal(SIGINT, handleSig);
  signal(SIGTERM, handleSig);
  // 初始化日志
  initLog(logFile);
  MAICRO_INFO("========================================================");
  MAICRO_INFO("M3_Widget_Gimbal task start");
  MAICRO_INFO("  Version: %s", M3_GIMBAL_VERSION);
  MAICRO_INFO("  Config: %s", cfgPath.c_str());
  MAICRO_INFO("  Log: %s", logFile.c_str());
  MAICRO_INFO("========================================================");

  PipelineM3Gimbal *pipeline = new PipelineM3Gimbal(cfgPath);
  if (pipeline->Init()) {
    usleep(5 * 1000 * 100);
    MAICRO_ERROR("pipeline init error, shutdown and retry");
    return -1;
  }

  // 等待信号
  {
    std::unique_lock<std::mutex> lck(s_finishMutex);
    while (!s_finishFlag)
      s_finishedCond.wait(lck);
  }

  MAICRO_INFO("recv exit signal, deinit");
  pipeline->DeInit();
  delete pipeline;
  MAICRO_INFO("Game Over");
  return 0;
}