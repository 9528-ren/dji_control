#include "dji_error.h"
#include "dji_platform.h"
#include "hal_usb_bulk.h"
#include "osal.h"
#include "osal_fs.h"
#include "osal_socket.h"

T_DjiReturnCode UdtaManifold_RegisterPlatform(void)
{
    T_DjiOsalHandler osal = {
        .TaskCreate = Osal_TaskCreate, .TaskDestroy = Osal_TaskDestroy,
        .TaskSleepMs = Osal_TaskSleepMs,
        .MutexCreate = Osal_MutexCreate, .MutexDestroy = Osal_MutexDestroy,
        .MutexLock = Osal_MutexLock, .MutexUnlock = Osal_MutexUnlock,
        .SemaphoreCreate = Osal_SemaphoreCreate, .SemaphoreDestroy = Osal_SemaphoreDestroy,
        .SemaphoreWait = Osal_SemaphoreWait, .SemaphoreTimedWait = Osal_SemaphoreTimedWait,
        .SemaphorePost = Osal_SemaphorePost,
        .Malloc = Osal_Malloc, .Free = Osal_Free, .GetRandomNum = Osal_GetRandomNum,
        .GetTimeMs = Osal_GetTimeMs, .GetTimeUs = Osal_GetTimeUs,
    };
    T_DjiHalUsbBulkHandler usb = {
        .UsbBulkInit = HalUsbBulk_Init, .UsbBulkDeInit = HalUsbBulk_DeInit,
        .UsbBulkWriteData = HalUsbBulk_WriteData, .UsbBulkReadData = HalUsbBulk_ReadData,
        .UsbBulkGetDeviceInfo = HalUsbBulk_GetDeviceInfo,
    };
    T_DjiFileSystemHandler files = {
        .FileOpen = Osal_FileOpen, .FileClose = Osal_FileClose, .FileWrite = Osal_FileWrite,
        .FileRead = Osal_FileRead, .FileSync = Osal_FileSync, .FileSeek = Osal_FileSeek,
        .DirOpen = Osal_DirOpen, .DirClose = Osal_DirClose, .DirRead = Osal_DirRead,
        .Mkdir = Osal_Mkdir, .Unlink = Osal_Unlink, .Rename = Osal_Rename, .Stat = Osal_Stat,
    };
    T_DjiSocketHandler sockets = {
        .Socket = Osal_Socket, .Bind = Osal_Bind, .Close = Osal_Close,
        .UdpSendData = Osal_UdpSendData, .UdpRecvData = Osal_UdpRecvData,
        .TcpListen = Osal_TcpListen, .TcpAccept = Osal_TcpAccept, .TcpConnect = Osal_TcpConnect,
        .TcpSendData = Osal_TcpSendData, .TcpRecvData = Osal_TcpRecvData,
    };

    T_DjiReturnCode result = DjiPlatform_RegOsalHandler(&osal);
    if (result == 0) result = DjiPlatform_RegHalUsbBulkHandler(&usb);
    if (result == 0) result = DjiPlatform_RegFileSystemHandler(&files);
    if (result == 0) result = DjiPlatform_RegSocketHandler(&sockets);
    return result;
}
