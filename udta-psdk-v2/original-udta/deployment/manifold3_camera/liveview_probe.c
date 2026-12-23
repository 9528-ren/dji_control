#include "dji_gimbal_manager.h"
#include "dji_liveview.h"

#include <inttypes.h>
#include <pthread.h>
#include <signal.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>
#include <unistd.h>

static pthread_mutex_t capture_lock = PTHREAD_MUTEX_INITIALIZER;
static FILE *capture;
static size_t bytes_saved;
static uint32_t chunks_saved;
static int write_failed;
static volatile sig_atomic_t stop_requested;

static void request_stop(int signal_number)
{
    (void)signal_number;
    stop_requested = 1;
}

static int recenter_gimbal(void)
{
    T_DjiReturnCode init = DjiGimbalManager_Init();
    printf("gimbal_init=0x%" PRIx64 "\n", (uint64_t)init);
    if (init != DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) {
        return 6;
    }
    T_DjiReturnCode reset = DjiGimbalManager_Reset(DJI_MOUNT_POSITION_PAYLOAD_PORT_NO1,
                                                    DJI_GIMBAL_RESET_MODE_PITCH_AND_YAW);
    printf("gimbal_recenter=0x%" PRIx64 "\n", (uint64_t)reset);
    if (reset == DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) {
        struct timespec settle = { .tv_sec = 2 };
        nanosleep(&settle, NULL);
    }
    DjiGimbalManager_Deinit();
    return reset == DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS ? 0 : 7;
}

static void receive_video(E_DjiLiveViewCameraPosition position, const uint8_t *data,
                          uint32_t length)
{
    (void)position;
    if (!data || !length) {
        return;
    }
    pthread_mutex_lock(&capture_lock);
    if (capture && !write_failed) {
        size_t written = fwrite(data, 1, length, capture);
        if (!chunks_saved && written == length) {
            puts("video_receiving=1");
            fflush(stdout);
        }
        bytes_saved += written;
        chunks_saved++;
        write_failed = written != length;
    }
    pthread_mutex_unlock(&capture_lock);
}

int Udta_RunLiveviewProbe(int argc, char **argv)
{
    if (argc >= 2 && strcmp(argv[1], "--recenter") == 0) {
        int status = recenter_gimbal();
        if (status || argc == 2) {
            return status;
        }
        --argc;
        ++argv;
    }
    if (argc < 4 || argc > 6 || argv[1][0] < '0' || argv[1][0] > '7' || argv[1][1]
        || argv[2][0] < '0' || argv[2][0] > '3' || argv[2][1]) {
        fprintf(stderr, "Usage: %s <position 0-7> <source 0-3> <output.es> [seconds|--continuous [stop-file]]\n", argv[0]);
        return 2;
    }
    long seconds = 7;
    int continuous = argc >= 5 && strcmp(argv[4], "--continuous") == 0;
    if (continuous) {
        struct sigaction stop_action = { .sa_handler = request_stop };
        sigemptyset(&stop_action.sa_mask);
        sigaction(SIGTERM, &stop_action, NULL);
        sigaction(SIGINT, &stop_action, NULL);
        struct sigaction pipe_action = { .sa_handler = SIG_IGN };
        sigemptyset(&pipe_action.sa_mask);
        sigaction(SIGPIPE, &pipe_action, NULL);
    } else if (argc >= 5) {
        char *end;
        seconds = strtol(argv[4], &end, 10);
        if (*end || seconds < 1 || seconds > 300) {
            fputs("Capture duration must be between 1 and 300 seconds.\n", stderr);
            return 2;
        }
    }
    E_DjiLiveViewCameraPosition position = atoi(argv[1]);
    E_DjiLiveViewCameraSource source = atoi(argv[2]);
    capture = fopen(argv[3], "wb");
    if (!capture) {
        perror("open video output");
        return 3;
    }

    if (continuous) {
        setvbuf(capture, NULL, _IONBF, 0);
    }

    puts("calling_liveview_init");
    fflush(stdout);
    T_DjiReturnCode result = DjiLiveview_Init();
    printf("liveview_init=0x%" PRIx64 "\n", (uint64_t)result);
    if (result != DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) {
        fclose(capture);
        return 4;
    }

    result = DjiLiveview_StartStream(position, source, receive_video);
    printf("start_stream=0x%" PRIx64 " position=%d source=%d\n",
           (uint64_t)result, position, source);
    int legacy = result != DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS;
    if (legacy) {
        result = DjiLiveview_StartH264Stream(position, source, receive_video);
        printf("start_h264_stream=0x%" PRIx64 "\n", (uint64_t)result);
    }
    fflush(stdout);
    if (result != DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) {
        fclose(capture);
        DjiLiveview_Deinit();
        return 4;
    }

    T_DjiReturnCode keyframe = DjiLiveview_RequestIntraframeFrameData(position, source);
    printf("request_keyframe=0x%" PRIx64 "\n", (uint64_t)keyframe);
    fflush(stdout);
    struct timespec duration = { .tv_sec = 1 };
    for (long elapsed = 0; !stop_requested && (continuous || elapsed < seconds); elapsed++) {
        if (argc == 6 && access(argv[5], F_OK) == 0) {
            break;
        }
        nanosleep(&duration, NULL);
    }
    T_DjiReturnCode stop = legacy ? DjiLiveview_StopH264Stream(position, source)
                                 : DjiLiveview_StopStream(position, source);
    DjiLiveview_Deinit();

    pthread_mutex_lock(&capture_lock);
    write_failed |= fclose(capture) != 0;
    capture = NULL;
    printf("callback_chunks=%" PRIu32 " bytes_saved=%zu stop_stream=0x%" PRIx64 "\n",
           chunks_saved, bytes_saved, (uint64_t)stop);
    int status = bytes_saved > 0 && !write_failed && stop == DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS ? 0 : 5;
    pthread_mutex_unlock(&capture_lock);
    return status;
}
