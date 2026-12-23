#pragma once
#include <stdint.h>
#ifdef __cplusplus
extern "C" {
#endif

enum { UDTA_VISION_ABI = 5, UDTA_MAX_BOXES = 32, UDTA_UAV_CLASS = 80,
       UDTA_REVIEW_CLASS = 81, UDTA_REVIEW_SIZE = 96, UDTA_REVIEW_CHUNK = 1024,
       UDTA_REVIEW_CHUNKS = UDTA_REVIEW_SIZE * UDTA_REVIEW_SIZE / UDTA_REVIEW_CHUNK };
enum { UDTA_UAV_SELECTION_LOSS_MS = 1800 };
typedef struct {
    uint64_t id;
    int class_id;
    float cx,cy,width,height,confidence;
} UdtaNativeBox;

typedef struct {
    uint64_t capture_ms, selected_id;
    int width,height,count;
    UdtaNativeBox boxes[UDTA_MAX_BOXES];
} UdtaNativeFrame;

int udta_vision_abi(void);
void* udta_vision_create(const char* model_directory);
void udta_vision_destroy(void* context);
const char* udta_vision_error(void* context);
/* Frame calls return 0 for a result, 1 when no decoded frame is ready, and -1 on error. */
int udta_vision_bgr(void* context, const uint8_t* bgr, int width, int height,
                    uint64_t stamp, UdtaNativeFrame* out);
int udta_vision_h264(void* context, const uint8_t* bytes,unsigned size,
                     uint64_t stamp,UdtaNativeFrame* out);
/* Decode packets in stream order, retaining only the newest decoded frame. */
int udta_vision_push_h264(void* context,const uint8_t* bytes,unsigned size,uint64_t stamp);
int udta_vision_detect_latest(void* context,UdtaNativeFrame* out);
/* Selection returns 0 for an accepted seed, 1 for an unavailable seed, and -1 on error. */
int udta_vision_select(void* context,uint64_t id,int class_id,uint64_t now_ms);
/* Review returns exact-frame RGB332 crop bytes. It never starts tracking. */
int udta_vision_review(void* context,uint64_t id,uint64_t now_ms,int chunk,uint8_t* out);
int udta_vision_confirm_review(void* context,uint64_t id,uint64_t now_ms);
void udta_vision_clear(void* context);
void udta_vision_reset(void* context);
void udta_vision_reset_decoder(void* context);
#ifdef __cplusplus
}
#endif
