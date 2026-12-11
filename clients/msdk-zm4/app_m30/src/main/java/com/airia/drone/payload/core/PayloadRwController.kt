package com.airia.drone.payload.core

import com.airia.drone.payload.data.AiriaCMDType
import com.airia.drone.payload.data.PlError
import com.airia.drone.payload.util.PlUtil
import com.fczw.aipatrol.data.PsdkData
import com.tencent.mars.xlog.Log
import dji.v5.common.callback.CommonCallbacks
import dji.v5.common.error.IDJIError
import dji.v5.manager.aircraft.payload.PayloadCenter
import dji.v5.manager.aircraft.payload.PayloadIndexType
import dji.v5.manager.aircraft.payload.listener.PayloadBasicInfoListener
import dji.v5.manager.aircraft.payload.listener.PayloadDataListener
import dji.v5.manager.interfaces.IPayloadManager
import dji.sdk.keyvalue.value.rtkmobilestation.RTKPositioningSolution
import com.airia.drone.data.AiriaDroneStatus

class PayloadRwController: PlRwControlInterface() {
    companion object {
        private val TAG = PlManager.TAG

        /**
         * payload单次发送最大支持长度，超过这个长度需要分段发送
         * M300 RTK单次最大只能发送100字节。其他支持机型单次最大发送255字节。
         */
        private val MAX_SINLE_MSG_LENGTH = 255 - 5
    }

    private val mPayloadManagerMap = PayloadCenter.getInstance().payloadManager

    private val mPayloadDataListener = PayloadDataListener {
        if (it == null) {
            Log.e(TAG, "pl read data, null")
            return@PayloadDataListener
        }
        val len = it!!.size
        if (len > 0) {
            try {
                //Log.i(TAG,"pl read data, raw: "+ PlUtil.bytesToHexStringNoReverse(it.copyOfRange(0, len)))
                PlReader.parseData(it)
            } catch (e:Exception) {
                e.printStackTrace()
                Log.i(TAG,"pl read data, parse error: " + e.message  /*+ bytesToHexStringNoReverse(data_write.copyOfRange(0, len))*/)
            }
        } else {
            Log.e(TAG, "pl read data, empty")
        }
    }

    private val mPayloadBasicInfoListener = PayloadBasicInfoListener {
        Log.i(TAG, "pl connect changed: $it")
        val connected = it.isConnected
        mConnected.set(connected)
        notifyConnectChanged(connected, null)
    }

    override fun init() {
        super.init()
        getPayloadManager()?.apply {
            addPayloadBasicInfoListener(mPayloadBasicInfoListener)
            addPayloadDataListener(mPayloadDataListener)
        }
    }

    override fun release() {
        getPayloadManager()?.apply {
            removePayloadDataListener(mPayloadDataListener)
            removePayloadBasicInfoListener(mPayloadBasicInfoListener)
        }
        super.release()
    }

    override fun connect() {}

    override fun disconnect() {}

    override fun write(
        doctypeMain: ByteArray,
        bagcontent: ByteArray?,
        reqCallback: ((PlError) -> Unit)?,
        respCallback: ((String?) -> Unit)?
    ) {
        val docTypeMainInt = PlUtil.binaryBytesToInt(
            PlUtil.reverseByteArray(doctypeMain))
        if (!AiriaCMDType.unImportantCmd(docTypeMainInt)) {
            Log.i(TAG, "[$docTypeMainInt]pl send data,\ntype：${PlUtil.bytesToHexStringNoReverse(doctypeMain)}\ncontent：${if (bagcontent == null) "null" else PlUtil.getString(bagcontent,"UTF-8")}")
        }

        val payloadManger = getPayloadManager()
        if (payloadManger == null) {
            reqCallback?.invoke(PlError.NOT_INIT)
            return
        }

        if (!mConnected.get()) {
            reqCallback?.invoke(PlError.NOT_CONNECT)
            return
        }
        var doctype = PlUtil.reverseByteArray(doctypeMain)
        val requestAll = ArrayList<PsdkData>()
        var totalbagconcent: ByteArray
        if (bagcontent == null) {
            totalbagconcent = doctype
        } else {
            totalbagconcent = ByteArray(doctype.size + bagcontent.size)
            System.arraycopy(doctype, 0, totalbagconcent, 0, doctype.size)
            System.arraycopy(bagcontent, 0, totalbagconcent, doctype.size, bagcontent.size)
        }

        if (totalbagconcent.size < (MAX_SINLE_MSG_LENGTH - PlManager.BAG_HEAD_LENGTH)){
            val psdkData1 = PsdkData()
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
                val psdkData1 = PsdkData()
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

        val subPackSize = requestAll.size
        for (i in 0 until subPackSize) {
            val item = requestAll[i]
            val plReqPack = item.getall() + 0.toByte()

            writeInternal(docTypeMainInt, i + 1, subPackSize, plReqPack, reqCallback, respCallback)
        }
    }

    override fun writeRaw(raw: ByteArray,
            reqCallback: ((PlError) -> Unit)?,
            respCallback: ((String?) -> Unit)?) {
        // todo 非resp场景下
        if (!reqInProgress(-1, -1)) {
            writeInternal(-1, -1, -1, raw, reqCallback, respCallback)
        }
    }

    private fun writeInternal(docTypeMainInt: Int, packIndex: Int, packCount: Int,
                    raw: ByteArray,
                    reqCallback: ((PlError) -> Unit)?,
                    respCallback: ((String?) -> Unit)?) {
        if (AiriaCMDType.needRetrySendCmd(docTypeMainInt)) {
            if (!markReq(docTypeMainInt, packIndex)) {
                Log.i(TAG,"[$docTypeMainInt]pl send data[sub_pack: %d/%d], error: %s, length: %s", packIndex, packCount, "dji error", raw.size)
                reqCallback?.invoke(PlError.buildDjiError("dji error"))
                return
            }
        }

        val payloadManger = getPayloadManager()
        if (payloadManger == null) {
            reqCallback?.invoke(PlError.NOT_INIT)
            return
        }
        val start = System.currentTimeMillis()
        payloadManger.sendDataToPayload(raw,
                object : CommonCallbacks.CompletionCallback {
                    override fun onSuccess() {
                        if (AiriaCMDType.needRetrySendCmd(docTypeMainInt)) {
                            removeReq(docTypeMainInt, packIndex)
                        }
                        if (!AiriaCMDType.unImportantCmd(docTypeMainInt)) {
                            Log.i(TAG,"[$docTypeMainInt]pl send data[sub_pack: %d/%d], suc(cost time: %s), length: %s",
                                packIndex, packCount, (System.currentTimeMillis() - start), raw.size)
                        }
                        reqCallback?.invoke(PlError.SUC)
                    }

                    override fun onFailure(error: IDJIError) {
                        Log.i(TAG,"[$docTypeMainInt]pl send data[sub_pack: %d/%d], error: %s, length: %s", packIndex, packCount, error, raw.size)
                        writeInternal(docTypeMainInt, packIndex, packCount, raw, reqCallback, respCallback)
                    }
                })
    }

    private fun getPayloadManager(): IPayloadManager? {
        return mPayloadManagerMap[PayloadIndexType.UP]
    }

    override fun rtkConnected(): Boolean {
        return AiriaDroneStatus.getCopyDroneStatus().isRTKEnabled && AiriaDroneStatus.getDroneStatus().rtkUsed && AiriaDroneStatus.getDroneStatus().rtkPositionSolution == RTKPositioningSolution.FIXED_POINT;
    }
}
