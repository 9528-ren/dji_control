#include "dji_mop_channel.h"

#include <inttypes.h>
#include <stdio.h>
#include <string.h>

enum { FIELD_PIPELINE_ID = 6470 };

static int report(const char *stage, T_DjiReturnCode result)
{
    printf("mop_%s=0x%" PRIx64 "\n", stage, (uint64_t) result);
    fflush(stdout);
    return result != DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS;
}

int Udta_RunLiveviewProbe(int argc, char **argv)
{
    if (argc != 2 || (strcmp(argv[1], "bind") && strcmp(argv[1], "echo"))) {
        return 2;
    }
    if (report("init", DjiMopChannel_Init())) {
        return 3;
    }

    T_DjiMopChannelHandle listener = NULL;
    if (report("create", DjiMopChannel_Create(&listener, DJI_MOP_CHANNEL_TRANS_RELIABLE))) {
        return 4;
    }
    int failed = report("bind", DjiMopChannel_Bind(listener, FIELD_PIPELINE_ID));
    if (!failed && !strcmp(argv[1], "echo")) {
        T_DjiMopChannelHandle peer = NULL;
        failed = report("accept", DjiMopChannel_Accept(listener, &peer));
        if (!failed) {
            uint8_t message[128];
            uint32_t received = 0;
            failed = report("receive", DjiMopChannel_RecvData(peer, message, sizeof(message), &received));
            if (!failed && received) {
                uint32_t sent = 0;
                failed = report("send", DjiMopChannel_SendData(peer, message, received, &sent));
                failed |= sent != received;
            }
            DjiMopChannel_Close(peer);
            DjiMopChannel_Destroy(peer);
        }
    }
    if (!failed) {
        DjiMopChannel_Close(listener);
    }
    DjiMopChannel_Destroy(listener);
    return failed ? 5 : 0;
}
