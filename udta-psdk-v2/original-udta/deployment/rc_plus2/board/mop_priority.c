#include "dji_liveview.h"
#include "dji_mop_channel.h"
#include "dji_error.h"

#include <arpa/inet.h>
#include <errno.h>
#include <inttypes.h>
#include <poll.h>
#include <pthread.h>
#include <signal.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/socket.h>
#include <sys/stat.h>
#include <sys/time.h>
#include <sys/un.h>
#include <time.h>
#include <unistd.h>

enum { PIPELINE_ID = 6470, MAGIC = 0x55445441, DEFAULT_CHUNK = 1024,
       MAX_CHUNK = 16384, MAX_PACKET = 2080000, REPLY_HEADER_SIZE = 12 };
static volatile sig_atomic_t exiting;
static pthread_mutex_t video_lock = PTHREAD_MUTEX_INITIALIZER;
static int video_fd = -1;
static int video_failed;

static void stop_bridge(int sig)
{
    (void)sig;
    exiting = 1;
}

static uint32_t read_u32(const uint8_t *data)
{
    uint32_t value;
    memcpy(&value, data, sizeof(value));
    return ntohl(value);
}

static void deliver_video(E_DjiLiveViewCameraPosition position, const uint8_t *data, uint32_t size)
{
    (void)position;
    pthread_mutex_lock(&video_lock);
    if (video_fd >= 0 && !video_failed) {
        while (size) {
            ssize_t sent = send(video_fd, data, size, MSG_NOSIGNAL);
            if (sent <= 0) {
                video_failed = 1;
                break;
            }
            size -= (uint32_t)sent;
            data += sent;
        }
    }
    pthread_mutex_unlock(&video_lock);
}

static void run_camera(int peer)
{
    struct timeval timeout = { .tv_usec = 150000 };
    setsockopt(peer, SOL_SOCKET, SO_SNDTIMEO, &timeout, sizeof(timeout));
    pthread_mutex_lock(&video_lock);
    video_fd = peer;
    video_failed = 0;
    pthread_mutex_unlock(&video_lock);
    T_DjiReturnCode init = DjiLiveview_Init();
    T_DjiReturnCode start = init;
    if (!init) {
        start = DjiLiveview_StartStream(1, 0, deliver_video);
    }
    printf("mop_camera_init=0x%" PRIx64 " start=0x%" PRIx64 "\n", (uint64_t)init, (uint64_t)start);
    if (!start) {
        DjiLiveview_RequestIntraframeFrameData(1, 0);
        struct pollfd watch = { .fd = peer, .events = POLLIN };
        while (!exiting) {
            int state = poll(&watch, 1, 200);
            pthread_mutex_lock(&video_lock);
            int failed = video_failed;
            pthread_mutex_unlock(&video_lock);
            if (state != 0 || failed) break;
        }
        DjiLiveview_StopStream(1, 0);
    }
    if (!init) DjiLiveview_Deinit();
    pthread_mutex_lock(&video_lock);
    video_fd = -1;
    pthread_mutex_unlock(&video_lock);
}

static void *camera_worker(void *argument)
{
    int listener = *(int *)argument;
    struct pollfd event = { .fd = listener, .events = POLLIN };
    while (!exiting) {
        if (poll(&event, 1, 250) <= 0) continue;
        int peer = accept(listener, NULL, NULL);
        if (peer < 0) continue;
        run_camera(peer);
        close(peer);
    }
    return NULL;
}

static int camera_socket(const char *name)
{
    struct sockaddr_un address = { .sun_family = AF_UNIX };
    if (strlen(name) >= sizeof(address.sun_path)) {
        errno = ENAMETOOLONG;
        return -1;
    }
    strcpy(address.sun_path, name);
    int fd = socket(AF_UNIX, SOCK_STREAM, 0);
    if (fd < 0) return -1;
    if (bind(fd, (struct sockaddr *)&address, sizeof(address))) {
        close(fd);
        return -1;
    }
    if (listen(fd, 1)) {
        close(fd);
        unlink(name);
        return -1;
    }
    return fd;
}

static int full_send(int fd, const char *data, size_t remaining)
{
    while (remaining) {
        ssize_t sent = send(fd, data, remaining, MSG_NOSIGNAL);
        if (sent <= 0) return -1;
        remaining -= (size_t)sent;
        data += sent;
    }
    return 0;
}

static int fetch(const char *method, const char *url, const char *body, const char *token,
                 uint8_t *packet, uint32_t *length)
{
    int fd = socket(AF_INET, SOCK_STREAM, 0);
    if (fd < 0) return 503;
    struct sockaddr_in address = {
        .sin_family = AF_INET,
        .sin_port = htons(8765),
        .sin_addr.s_addr = htonl(INADDR_LOOPBACK),
    };
    struct timeval timeout = { .tv_sec = 3 };
    setsockopt(fd, SOL_SOCKET, SO_SNDTIMEO, &timeout, sizeof(timeout));
    setsockopt(fd, SOL_SOCKET, SO_RCVTIMEO, &timeout, sizeof(timeout));
    int status = 503;
    if (connect(fd, (struct sockaddr *)&address, sizeof(address))) goto end;
    char header[512];
    int n = snprintf(header, sizeof(header),
                     "%s %s HTTP/1.0\r\nHost: localhost\r\nAuthorization: Bearer %s\r\n"
                     "Connection: close\r\nContent-Type: application/json\r\nContent-Length: %zu\r\n\r\n",
                     method, url, token, strlen(body));
    if (n < 0 || (size_t)n >= sizeof(header) ||
        full_send(fd, header, (size_t)n) || full_send(fd, body, strlen(body))) goto end;

    size_t used = 0;
    while (used < MAX_PACKET) {
        ssize_t got = recv(fd, packet + used, MAX_PACKET - used, 0);
        if (got < 0) goto end;
        if (!got) break;
        used += (size_t)got;
    }
    if (!used || used == MAX_PACKET) goto end;
    packet[used] = '\0';
    char *payload = strstr((char *)packet, "\r\n\r\n");
    int reply;
    if (!payload || sscanf((char *)packet, "HTTP/%*s %d", &reply) != 1) goto end;
    payload += 4;
    size_t count = used - (size_t)(payload - (char *)packet);
    status = reply;
    if (status == 200) {
        memmove(packet, payload, count);
        *length = (uint32_t)count;
    }
end:
    close(fd);
    return status;
}

static double clock_ms(void)
{
    struct timespec now;
    clock_gettime(CLOCK_MONOTONIC, &now);
    return now.tv_sec * 1000.0 + now.tv_nsec / 1000000.0;
}

static int send_mop(T_DjiMopChannelHandle peer, uint8_t *data, uint32_t length, uint32_t chunk)
{
    while (length) {
        uint32_t requested = length < chunk ? length : chunk;
        uint32_t sent = 0;
        T_DjiReturnCode result = DjiMopChannel_SendData(peer, data, requested, &sent);
        if (result || !sent || sent > requested) {
            printf("mop_send_error=0x%" PRIx64 " requested=%u sent=%u\n",
                   (uint64_t)result, requested, sent);
            return -1;
        }
        length -= sent;
        data += sent;
    }
    return 0;
}

static void serve_peer(T_DjiMopChannelHandle peer, const char *token,
                       uint8_t *packet, uint32_t chunk, int control)
{
    uint8_t request[20];
    unsigned preview_count = 0;
    while (!exiting) {
        uint32_t used = 0;
        while (used < sizeof(request) && !exiting) {
            uint32_t received = 0;
            double recv_at=clock_ms();
            T_DjiReturnCode result = DjiMopChannel_RecvData(peer, request + used,
                                                            sizeof(request) - used, &received);
            if(control || result || !received)
                printf("peer10 %d %.3f %.3f %" PRIx64 " %u %u\n",control,recv_at,clock_ms(),(uint64_t)result,received,used);
            // A quiet command channel routinely reaches the SDK receive deadline.
            // Never continue a partial request, an SDK close or a fast error loop.
            if (control && result == DJI_ERROR_SYSTEM_MODULE_CODE_TIMEOUT &&
                used == 0 && received == 0 && !exiting && clock_ms() - recv_at >= 100.0) {
                printf("idle10 %d %.3f\n",control,clock_ms());
                continue;
            }
            if (result || !received || received > sizeof(request) - used) return;
            used += received;
        }
        if (exiting || used != sizeof(request) || read_u32(request) != MAGIC) return;
        uint32_t operation = read_u32(request + 4);
        uint64_t bits = (uint64_t)read_u32(request + 8) << 32 | read_u32(request + 12);
        int64_t sequence;
        memcpy(&sequence, &bits, sizeof(sequence));
        int32_t item = (int32_t)read_u32(request + 16);
        char path[80], body[96];
        uint32_t length = 0;
        int status = 400;
        double started = clock_ms();
        // Batch metadata only. Commands and paired images are never repeated.
        int repeats = 1;
        if (operation == 6 && sequence >= 2000000000LL && sequence < 2000010000LL
                && item >= 1 && item <= 12) {
            operation = 5;
            repeats = item;
        }
        for (int frame = 0; frame < repeats && !exiting; ++frame) {
            length = 0;
            started = clock_ms();
        if (operation!=4 && (control ? (operation!=2 && operation!=3) : (operation==2 || operation==3))) return;
        switch (operation) {
            case 1:
            case 5:
                snprintf(path, sizeof(path), "/%s?after=%" PRId64,
                         operation == 5 ? "metadata" : "frame", sequence);
                status = fetch("GET", path, "", token, packet, &length);
                break;
            case 2:
                snprintf(body, sizeof(body), "{\"seq\":%" PRId64 ",\"id\":%" PRId32 "}", sequence, item);
                status = fetch("POST", "/select", body, token, packet, &length);
                break;
            case 3:
                if (sequence<=0 || item<0) return;
                snprintf(body,sizeof(body),"{\"request\":%" PRId64 ",\"epoch\":%" PRId32 "}", sequence,item);
                status = fetch("POST", "/clear", body, token, packet, &length);
                break;
            case 4:
                status = 200;
                printf("mop_ping received\n");
                break;
        }
        uint32_t reply[3] = {htonl(MAGIC), htonl((uint32_t)status), htonl(length)};
        if (length) memmove(packet + sizeof(reply), packet, length);
        memcpy(packet, reply, sizeof(reply));
        double send_started = clock_ms();
        if (send_mop(peer, packet, (uint32_t)sizeof(reply) + length, chunk)) return;
        if (operation == 5 || control)
            printf("trace6 %u %" PRId64 " %.3f %.3f %.3f %u %d\n",
                   operation, sequence, started, send_started, clock_ms(),length,status);
        if ((operation == 1 || operation == 5) && status == 200 && (++preview_count % 12 == 1)) {
            printf("mop_frame bytes=%u op=%u fetch_ms=%.2f send_ms=%.2f\n", length, operation,
                   send_started - started, clock_ms() - send_started);
        }
        if ((operation != 1 && operation != 5) || status >= 400) {
            printf("mop_reply op=%u status=%d bytes=%u\n", operation, status, length);
        }
        if (repeats>1) ++sequence;
        }
    }
}

static void *command_loop(void *arg) {
    T_DjiMopChannelHandle listener = NULL;
    T_DjiReturnCode rc = DjiMopChannel_Create(&listener, DJI_MOP_CHANNEL_TRANS_RELIABLE);
    if (!rc) rc = DjiMopChannel_Bind(listener, PIPELINE_ID+(int)(intptr_t)arg);
    printf("control_listen=%" PRIx64 "\n", (uint64_t)rc);
    uint8_t *packet = rc ? NULL : malloc(MAX_PACKET + REPLY_HEADER_SIZE + 1);
    while (packet && !exiting) {
        T_DjiMopChannelHandle peer = NULL;
        if (DjiMopChannel_Accept(listener,&peer)) { usleep(100000); continue; }
        serve_peer(peer,getenv("UDTA_FIELD_CODE"),packet,1024,(int)(intptr_t)arg);
        DjiMopChannel_Close(peer);
        DjiMopChannel_Destroy(peer);
    }
    if(listener) { DjiMopChannel_Close(listener); DjiMopChannel_Destroy(listener); }
    free(packet);
    return NULL;
}

int Udta_RunLiveviewProbe(int argc, char **argv)
{
    if (argc != 2) return 2;
    const char *socket_path = argv[1];
    const char *token = getenv("UDTA_FIELD_CODE");
    if (!token || strlen(token) < 8 || strlen(token) > 128 || strpbrk(token, "\r\n")) return 2;
    uint32_t chunk = DEFAULT_CHUNK;
    const char *requested_chunk = getenv("UDTA_MOP_CHUNK");
    if (requested_chunk) {
        char *end = NULL;
        long value = strtol(requested_chunk, &end, 10);
        if (end == requested_chunk || *end || value < DEFAULT_CHUNK || value > MAX_CHUNK) {
            fprintf(stderr, "Invalid UDTA_MOP_CHUNK\n");
            return 2;
        }
        chunk = (uint32_t)value;
    }
    uint8_t *packet = malloc(MAX_PACKET + REPLY_HEADER_SIZE + 1);
    if (!packet) return 3;
    int video_listener = camera_socket(socket_path);
    if (video_listener < 0) {
        perror("video socket");
        free(packet);
        return 3;
    }
    struct sigaction stop = { .sa_handler = stop_bridge };
    sigemptyset(&stop.sa_mask);
    sigaction(SIGTERM, &stop, NULL);
    sigaction(SIGINT, &stop, NULL);

    pthread_t worker;
    int worker_started = 0;
    T_DjiMopChannelHandle listener = NULL;
    T_DjiReturnCode result = DjiMopChannel_Init();
    if (!result) result = DjiMopChannel_Create(&listener, DJI_MOP_CHANNEL_TRANS_RELIABLE);
    if (!result) result = DjiMopChannel_Bind(listener, PIPELINE_ID);
    printf("mop_listen=0x%" PRIx64 " channel=%d chunk=%u\n", (uint64_t)result, PIPELINE_ID, chunk);
    if (result) goto end;
    if (pthread_create(&worker, NULL, camera_worker, &video_listener)) goto end;
    worker_started = 1;
    for (intptr_t port=1;port<=2;port++) {
        pthread_t control;
        if (pthread_create(&control,NULL,command_loop,(void*)port)) goto end;
        pthread_detach(control);
    }
    while (!exiting) {
        T_DjiMopChannelHandle peer = NULL;
        result = DjiMopChannel_Accept(listener, &peer);
        if (result) {
            if (!exiting) usleep(100000);
            continue;
        }
        puts("mop_client_connected");
        serve_peer(peer, token, packet, chunk,0);
        DjiMopChannel_Close(peer);
        DjiMopChannel_Destroy(peer);
        puts("mop_client_closed");
    }
end:
    exiting = 1;
    if (worker_started) pthread_join(worker, NULL);
    if (listener) {
        DjiMopChannel_Close(listener);
        DjiMopChannel_Destroy(listener);
    }
    close(video_listener);
    unlink(socket_path);
    free(packet);
    return worker_started ? 0 : 4;
}
