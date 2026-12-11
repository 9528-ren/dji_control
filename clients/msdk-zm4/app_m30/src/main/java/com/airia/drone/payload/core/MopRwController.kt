package com.airia.drone.payload.core

import com.airia.drone.payload.data.AiriaCMDType
import com.airia.drone.payload.data.PlError
import com.airia.drone.payload.data.PlReqPack
import com.airia.drone.payload.util.PlUtil
import com.fczw.aipatrol.util.AiriaThreadPoolManager
import com.tencent.mars.xlog.Log
import dji.sdk.keyvalue.value.mop.PipelineDeviceType
import dji.sdk.keyvalue.value.mop.TransmissionControlType
import dji.v5.common.error.DJIPipeLineError
import dji.v5.manager.mop.DataResult
import dji.v5.manager.mop.PipelineManager
import rtk.MaicroRtkApi
import java.util.concurrent.ExecutorService
import java.util.concurrent.atomic.AtomicBoolean

import com.airia.drone.data.AiriaDroneStatus;
import dji.sdk.keyvalue.value.rtkmobilestation.RTKPositioningSolution;

class MopRwController : PlRwControlInterface() {
    companion object {
        private val TAG = PlManager.TAG

        private val WRITE_ID = 4399

        /**
         * MOP单次发送最大支持长度，超过这个长度需要分段发送
         */
        private val MAX_SINLE_MSG_LENGTH = 255 - 5
    }

    private var mConnecting = AtomicBoolean(false)
    private var mShouldDisconnect = AtomicBoolean(false)

    private var mPlRService: ExecutorService? = null
    private var mPlWService: ExecutorService? = null

    // TODO: 需要根据项目适当调整
    private val mReadBuffer = ByteArray(65535)

    override fun init() {
        super.init()
        mPlRService = AiriaThreadPoolManager.getExecutorService(1, "pl_r_service")
        mPlWService = AiriaThreadPoolManager.getExecutorService(1, "pl_w_service")
    }

    override fun release() {
        super.release()
        MaicroRtkApi.getInstance().close()

        disconnect()

        mPlWService?.apply {
            shutdownNow()
        }
        mPlWService = null
        mPlRService?.apply {
            shutdownNow()
        }
        mPlRService = null
    }

    /** 当前机型在现有部署下是否有 4399 盒体协议对端(M4 系列+妙算3 负载: 没有) */
    private fun isModelWithout4399Peer(): Boolean {
        val model = AiriaDroneStatus.getDroneStatus().model ?: ""
        return model.contains("MATRICE_4")
    }

    override fun connect() {
        if (mPlRService == null || mPlRService!!.isShutdown || mPlRService!!.isTerminated) {
            Log.i(TAG, "pl connect, invoke ignore, not init")
            return
        }
        // 机型闸门: M4 系列在当前部署(妙算3 作外接 PSDK 负载, 仅绑 8888)下没有盒体协议对端。
        // 死通道 4399 的阻塞式 connect 重试会占用 MOP 共享传输线程, 使 8888 通道的 ACK
        // 被饿死而周期 TIMEOUT(实测约 26 秒一次), 故跳过。M30/盒体部署不受影响。
        if (isModelWithout4399Peer()) {
            Log.i(TAG, "pl connect skip: model has no 4399 peer in current deployment")
            return
        }
        if (mConnecting.get() || mConnected.get()) {
            Log.i(TAG, "pl connect, invoke ignore, connecting:$mConnecting, connected:$mConnected")
            return
        }
        mConnecting.set(true)
        mShouldDisconnect.set(false)

        mPlRService?.execute {
            try {
                while (!mShouldDisconnect.get()) {
                    // 循环内复查: 首次 connect 时机型可能还是 UNKNOWN,
                    // 机型信息到达后必须让已在跑的循环退出, 否则死通道持续占用 MOP 线程
                    if (isModelWithout4399Peer()) {
                        Log.i(TAG, "pl connect abort loop: model has no 4399 peer")
                        break
                    }
                    mConnecting.set(true)
                    Log.i(TAG, "pl connect start")
                    val error = PipelineManager.getInstance().connectPipeline(WRITE_ID, PipelineDeviceType.ONBOARD, TransmissionControlType.STABLE)
                    if (error == null) {
                        Log.i(TAG, "pl connect suc: %s", WRITE_ID)
                        Thread.sleep(500)

                        mConnected.set(true)
                        mConnecting.set(false)
                        //MaicroRtkApi.getInstance().initLibUseSavedInfo()
                        notifyConnectChanged(true, null)
                        readInternal(WRITE_ID)
                        Log.i(TAG, "pl connect, try reconnect later: %s", WRITE_ID)
                        mConnected.set(false)
                        mConnecting.set(false)
                        notifyConnectChanged(false, null)
                    } else {
                        Thread.sleep(500)
                        Log.i(TAG, "pl connect error:$error")
                        mConnected.set(false)
                        mConnecting.set(false)
                        notifyConnectChanged(false, null)
                    }

                    //Log.i(TAG_flyline, "添加$write_id 端口" + PipelineManager.getInstance().pipelines.keys)
                }
            } catch (e: Exception) {
                e.printStackTrace()
                Log.e(TAG, "pl connect, java error: " + e?.localizedMessage)
            }
            mConnecting.set(false)
            Log.i(TAG, "pl disconnect end")
        }
    }

    override fun disconnect() {
        mShouldDisconnect.set(true)
        PipelineManager.getInstance().disconnectPipeline(WRITE_ID, PipelineDeviceType.ONBOARD, TransmissionControlType.STABLE)
        Log.i(TAG, "pl disconnect, start: $WRITE_ID")
    }

    override fun write(doctypeMain: ByteArray, bagcontent: ByteArray?,
                       reqCallback: ((PlError) -> Unit)?,
                       respCallback: ((String?) -> Unit)?) {
        val docTypeMainInt = PlUtil.binaryBytesToInt(
            PlUtil.reverseByteArray(doctypeMain))
        if (!AiriaCMDType.unImportantCmd(docTypeMainInt)) {
            val contentDesTemp = if (bagcontent == null) {
                "null"
            } else if (AiriaCMDType.byteCmd(docTypeMainInt)) {
                PlUtil.byteToBinaryString(bagcontent[0]);
            } else {
                PlUtil.getString(bagcontent,"UTF-8")
            }
            Log.i(TAG, "[$docTypeMainInt]pl send data,\ntype：${PlUtil.bytesToHexStringNoReverse(doctypeMain)}\ncontent：${contentDesTemp}")
        }
        if (mPlWService == null || mPlWService!!.isShutdown || mPlWService!!.isTerminated) {
            reqCallback?.invoke(PlError.NOT_INIT)
            return
        }
        mPlWService?.execute {
            if (!mConnected.get()) {
                reqCallback?.invoke(PlError.NOT_CONNECT)
                return@execute
            }
            var doctype = PlUtil.reverseByteArray(doctypeMain)
            val requestAll = ArrayList<PlReqPack>()
            var totalbagconcent: ByteArray
            if (bagcontent == null) {
                totalbagconcent = doctype
            } else {
                totalbagconcent = ByteArray(doctype.size + bagcontent.size)
                System.arraycopy(doctype, 0, totalbagconcent, 0, doctype.size)
                System.arraycopy(bagcontent, 0, totalbagconcent, doctype.size, bagcontent.size)
            }

            if (totalbagconcent.size < (MAX_SINLE_MSG_LENGTH - PlManager.BAG_HEAD_LENGTH)){
                val psdkData1 = PlReqPack()
                psdkData1.setBagnum(1)
                psdkData1.setBagid(mop_bagid)
                psdkData1.setBaglength(PlManager.BAG_HEAD_LENGTH + totalbagconcent.size)
                psdkData1.bagcontent = totalbagconcent
                requestAll.add(psdkData1)
                mop_bagid++
            } else {
                // todo 最后一个包为空的清况处理
                val count = totalbagconcent.size / (MAX_SINLE_MSG_LENGTH - PlManager.BAG_HEAD_LENGTH) + 1
                for (j in 0 until count) {
                    val psdkData1 = PlReqPack()
                    psdkData1.setBagnum(count)
                    psdkData1.setBagid(mop_bagid)
                    if (j == count - 1) {
                        psdkData1.setBaglength(PlManager.BAG_HEAD_LENGTH + totalbagconcent.size - j * (MAX_SINLE_MSG_LENGTH -  PlManager.BAG_HEAD_LENGTH))
                        psdkData1.bagcontent = totalbagconcent.copyOfRange(j * (MAX_SINLE_MSG_LENGTH - PlManager.BAG_HEAD_LENGTH), totalbagconcent.size)
                    } else {
                        psdkData1.setBaglength(MAX_SINLE_MSG_LENGTH)
                        psdkData1.bagcontent = totalbagconcent.copyOfRange(j * (MAX_SINLE_MSG_LENGTH - PlManager.BAG_HEAD_LENGTH), (j + 1) * (MAX_SINLE_MSG_LENGTH - PlManager.BAG_HEAD_LENGTH))
                    }
                    psdkData1.setBagoffest(j)
                    requestAll.add(psdkData1)
                }
                mop_bagid++
            }

            respCallback?.let {
                if (AiriaCMDType.syncCmd(docTypeMainInt)) {
                    val requestContent = bagcontent?.let { PlUtil.getString(it, "UTF-8") }
                    putWaitResp(docTypeMainInt, requestContent, it)
                    Log.i(TAG,"[$docTypeMainInt]pl send data, resp put")
                }
            }

            val start = System.currentTimeMillis()
            val pipeline = PipelineManager.getInstance().pipelines[WRITE_ID]

            val subPackSize = requestAll.size
            for (i in 0 until subPackSize) {
                val item = requestAll[i]
                val plReqPack = PlUtil.end(item.getall())

                val result = pipeline?.writeData(plReqPack)
                if (result?.error == null) {
                    if (!AiriaCMDType.unImportantCmd(docTypeMainInt)) {
                        Log.i(TAG,"[$docTypeMainInt]pl send data[sub_pack: %d/%d], suc(cost time: %s), res:%s",
                            i + 1, subPackSize, (System.currentTimeMillis() - start), result)
                    }
                    reqCallback?.invoke(PlError.SUC)
                } else {
                    Log.i(TAG,"[$docTypeMainInt]pl send data[sub_pack: %d/%d], error: %s", i + 1, subPackSize, result)
                    reqCallback?.invoke(PlError.buildDjiError(result!!.error!!.description()))
                    break
                }
            }
        }
    }

    override fun writeRaw(raw: ByteArray,
            reqCallback: ((PlError) -> Unit)?,
            respCallback: ((String?) -> Unit)?) {
    }

    private fun readInternal(id: Int) {
        try {
            var needBreak = false
            while (true) {
                //Log.i(TAG, "pl read data, waiting")
                val currentTime = System.currentTimeMillis()
                val pipeline = PipelineManager.getInstance().pipelines[WRITE_ID]
                val result = pipeline?.readData(mReadBuffer) ?: DataResult()
                val len = result.length
                //Log.i(TAG, "pl read data, got, length：$len")
                if (len > 0) {
                    try {
                        val data = mReadBuffer.copyOfRange(0, len)
                        //Log.i(TAG, "pl read data, got, length：$len" + "," + /* PlUtil.bytesToHexStringNoReverse(data) + */ " cost " + (System.currentTimeMillis() - currentTime))
                        PlReader.parseData(data)
                    } catch (e:Exception) {
                        e.printStackTrace()
                        Log.i(TAG,"pl read data, parse error: " + e.message  /*+ bytesToHexStringNoReverse(data_write.copyOfRange(0, len))*/)
                    }
                } else if (len == 0) {
                    Log.i(TAG, "pl read data, got, length：$len" + ", cost " + (System.currentTimeMillis() - currentTime))
                } else {
                    Log.e(TAG, "pl read data, dji error，result=$result")
                    if (!DJIPipeLineError.TIMEOUT.equals(result.error?.errorCode())) {
                        //resumeWriteConnect(true)
                        //disconnectMop()
                        needBreak = true
                    }
                }
                Thread.sleep(20)
                if (needBreak) {
                    break
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
            Log.e(TAG, "pl read data, java error: " + e?.localizedMessage)
        }
    }

    override fun rtkConnected(): Boolean {
        return AiriaDroneStatus.getCopyDroneStatus().isRTKEnabled && AiriaDroneStatus.getDroneStatus().rtkUsed && AiriaDroneStatus.getDroneStatus().rtkPositionSolution == RTKPositioningSolution.FIXED_POINT;
    }
}
