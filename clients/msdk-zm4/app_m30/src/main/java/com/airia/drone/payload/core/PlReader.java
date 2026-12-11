package com.airia.drone.payload.core;

import android.os.Environment;
import androidx.annotation.Nullable;
import com.airia.drone.payload.data.PlRespDaoxianInfo;
import com.airia.drone.payload.jni.PointXYZRGB;
import com.airia.drone.payload.jni.PCDCompressor;

import com.airia.drone.openGL.PcFileUtil;
import com.airia.drone.payload.data.AiriaCMDType;
import com.airia.drone.payload.data.PlBaseResp;
import com.airia.drone.payload.data.PlRespBagControlInfo;
import com.airia.drone.payload.data.PlRespExtractDaoxian;
import com.airia.drone.payload.data.PlRespSlamInfoDetect;
import com.airia.drone.payload.data.PlRespTowerInfo;
import com.airia.drone.payload.data.PlRespWpExecuteInfo;
import com.airia.drone.payload.util.PlUtil;
import com.alibaba.fastjson.JSON;
import com.fczw.aipatrol.util.FileUtil;
import com.fczw.aipatrol.util.ToastUtils;
import com.tencent.mars.xlog.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import rtk.MaicroRtkApi;

public class PlReader {
    private static final String TAG = PlManager.Companion.getTAG() + "[PlReader]";
    public static final String PCD_SUFFIX = ".mcp";
    public static final String PCD_COMPRESSED_FORMAT = "mcp";
    private static byte[] START_FLAG = new byte[]{(byte) 0xAA, (byte) 0xBB, (byte) 0xCC, (byte) 0xDD, (byte) 0xEE, (byte) 0xFF};

    private static Map<ChildId, ByteBuffer> childIdPackMap = new HashMap<>();

    private static int childPackReceived = 0;
    private static int allPackCount = 0;
    private static int fullPackLength = 0;

    private static ChildId crtWaitingRemainingChildPackId = ChildId.buildEmpty();
    private static byte crtWaitingRemainingChildPackRespFlag = -1;


    public static String fileName = "";

    private static String md5_value;

    public static byte[] contentBytes;
    public static int byteindex = 0;
    public static int contentBytesLength = -1;
    // 缺陷信息
    public static final String LINE_INFO = "";
    public static final String CHECK_INFO = "缺陷信息";
    public static final String ORIGIN_PHOTO = "原始照片";
    public static final String PHOTO_FORMAT = ".JPG";

    public static final String LINE_LIST = "线路列表.json";

    public static int isDownload = -1;  //1,下载 2，取消下载
    public static String currentRadarSn = "-1";

    public static final String DEFECT_PATH = "flylineinfo";
    public static final String SAG_PATH = "sag";
    public static String IMG_PATH = "未知路径";

    public static boolean compressedPcd(String path) {
        return path.endsWith("." + PCD_COMPRESSED_FORMAT);
    }

    public static String getDirPath() {
        return Environment.getExternalStorageDirectory().getAbsolutePath() + File.separator + DEFECT_PATH + File.separator;
    }

    public static List<String> listFile(String suffix) {
        List<String> fileList = new ArrayList<>();
        String dirPath = getDirPath();
        File dir = new File(dirPath);
        if (dir.exists() && dir.isDirectory()) {
            File[] parentFileArray = dir.listFiles(pathname -> pathname.isDirectory());
            if (parentFileArray != null && parentFileArray.length > 0) {
                for (File parentFile : parentFileArray) {
                    File[] itemFileArray = parentFile.listFiles(pathname -> pathname.isFile() && pathname.getName().endsWith(suffix));
                    if (itemFileArray != null && itemFileArray.length > 0) {
                        for (File itemFile : itemFileArray) {
                            fileList.add(itemFile.getAbsolutePath());
                        }
                    }
                }
            }
        }
        return fileList;
    }


    // for tcp
    public static void parseData(byte[] raw) throws InterruptedException {
        ByteBuffer rawBuffer = ByteBuffer.wrap(raw);
        rawBuffer.order(ByteOrder.LITTLE_ENDIAN);
        while (rawBuffer.position() < raw.length - 1) {
            if (!crtWaitingRemainingChildPackId.empty()) {
                ByteBuffer byteBuffer = childIdPackMap.get(crtWaitingRemainingChildPackId);
                if (byteBuffer != null) {
                    int packLeft = byteBuffer.remaining();
                    int remaining = rawBuffer.remaining();
                    Log.i(TAG, "%sparse data, wait remaining, need: %s, received: %s", crtWaitingRemainingChildPackId, packLeft, remaining);
                    if (remaining >= packLeft) {
                        // 能够获取完整
                        copyBufferData(rawBuffer, byteBuffer, packLeft);

                        byteBuffer.rewind();
                        //Log.i(TAG, "%sparse data, one child got", crtWaitingRemainingChildPackId);
                        onGetOneChildPack(byteBuffer, crtWaitingRemainingChildPackId.getChildPackId(), crtWaitingRemainingChildPackRespFlag);
                        //Log.i(TAG, String.format("receive one partily(full now) child pack, id: %s, left: %s", crtWaitingRemainingChildPackId, packLeft));

                        crtWaitingRemainingChildPackId.update(-1, -1);
                    } else {
                        // 仍然不能获取完整
                        copyBufferData(rawBuffer, byteBuffer, remaining);
                        //Log.i(TAG, String.format("receive one partily child pack, id: %s, received: %s", crtWaitingRemainingChildPackId, remaining));
                        continue;
                    }
                } else {
                    throw new InterruptedException("crt waiting child pack id find no data: " + crtWaitingRemainingChildPackId);
                }
            }
            if (rawBuffer.remaining() < PlManager.BAG_HEAD_LENGTH) {
                break;
            }
            byte item = rawBuffer.get();
            byte itemNext = rawBuffer.get();
            byte itemNext2 = rawBuffer.get();
            byte itemNext3 = rawBuffer.get();
            byte itemNext4 = rawBuffer.get();
            byte itemNext5 = rawBuffer.get(rawBuffer.position());
            //Log.i(TAG,"头内容" + bytesToHexStringNoReverse(new byte[]{item, itemNext, itemNext2, itemNext3, itemNext4, itemNext5}));
            if (item == START_FLAG[0] && itemNext == START_FLAG[1] && itemNext2 == START_FLAG[2] && itemNext3 == START_FLAG[3] && itemNext4 == START_FLAG[4] && itemNext5 == START_FLAG[5]) {
                rawBuffer.position(rawBuffer.position() + 1);
                //Log.i(TAG,"position7 "+rawBuffer.position());
                // 找到头
                int childPackLength = rawBuffer.getInt() - PlManager.BAG_HEAD_LENGTH;
                //Log.i(TAG,"childPackLength:" + childPackLength);
                if (childPackLength < 1) {
                    //Log.i(TAG, " 当前为空包 crtWaitingRemainingChildPackId" + crtWaitingRemainingChildPackId);
                    rawBuffer.position(rawBuffer.position() + 17); // 包长小于1之后表示空包，跳过剩下17个字节
                    //throw new InterruptedException("invalid pack length: " + childPackLength);
                    continue;
                }
                allPackCount = rawBuffer.getInt();
                long childPackId = rawBuffer.getLong();
                int childPackOffset = rawBuffer.getInt();
                // 0:无需应答，1:需要应答, 2:应答包
                byte respFlag = rawBuffer.get();
                // todo id不同处理
                if (/* childIdList.contains(childPackId) || */
                        (childPackOffset > 0 && childIdPackMap.isEmpty()) ||
                                (childPackOffset == 0 && !childIdPackMap.isEmpty())) {
                    Log.i(TAG, "重复的或者残缺的 childPackId : " + childPackId + "，清除当前包并重新解析");
                    // 重置 rawBuffer 到包头部之后的位置，跳过当前重复包
                    rawBuffer.position(rawBuffer.position() + childPackLength);
                    clearAll();
                    continue;
                }

                int remaining = rawBuffer.remaining();
                if (remaining >= childPackLength) {
                    ChildId childId = ChildId.build(childPackId, childPackOffset);
                    //Log.i(TAG, "%sparse data, one child got", childId);
                    // 能拿到该段完整子包
                    ByteBuffer duplicate = rawBuffer.duplicate();
                    duplicate.limit(duplicate.position() + childPackLength);
                    childIdPackMap.put(childId, duplicate);

                    rawBuffer.position(rawBuffer.position() + childPackLength);

                    onGetOneChildPack(duplicate, childPackId, respFlag);
                    //Log.i(TAG, String.format("receive one full child pack, id: %s, length: %s", childPackId, childPackLength));
                } else {
                    ChildId childId = ChildId.build(childPackId, childPackOffset);
                    Log.i(TAG, "%sparse data, wait remaining, need: %s, received: %s", childId, childPackLength, remaining);

                    byte[] temp = new byte[childPackLength];
                    rawBuffer.get(temp, 0, remaining);
                    ByteBuffer allocate = ByteBuffer.wrap(temp);
                    allocate.order(ByteOrder.LITTLE_ENDIAN);
                    allocate.position(remaining);

                    childIdPackMap.put(childId, allocate);
                    crtWaitingRemainingChildPackId.update(childPackId, childPackOffset);

                    //Log.i(TAG, String.format("receive one partily child pack, id: %s, length: %s, crt received: %s", childPackId, childPackLength, remaining));
                }
            } else {
                Log.i(TAG, "不是AABBCCDDEEFF开头的数据  剩余长度" + rawBuffer.remaining());
            }
        }
    }

    private static void checkAndMakeResp(byte respFlag, long childPackId) {
        if (respFlag != 1) {
            return;
        }

        crtWaitingRemainingChildPackRespFlag = -1;

        byte[] respData = buildRespData(childPackId);
        String respDataHex = PlUtil.bytesToHexStringNoReverse(respData);
        Log.i(TAG, "make resp, childPackId: %s, raw: %s", childPackId, respDataHex);
        PlManager.getInstance().sendRaw(
                respData,
                null,
                null
        );
    }

    private static byte[] buildRespData(long childPackId) {
        byte[] res = new byte[PlManager.BAG_HEAD_LENGTH + 1];
        ByteBuffer resBuffer = ByteBuffer.wrap(res);
        resBuffer.order(ByteOrder.LITTLE_ENDIAN);
        // 帧头
        resBuffer.put(START_FLAG);
        // 包长
        resBuffer.putInt(PlManager.BAG_HEAD_LENGTH);
        // 包总数
        resBuffer.putInt(1);
        // 包id
        resBuffer.putLong(childPackId);
        // 包偏移
        resBuffer.putInt(0);
        // 应答标志
        resBuffer.put((byte) 2);
        // 结束标志
        resBuffer.put((byte) 0);

        resBuffer.rewind();
        return resBuffer.array();
    }

    private static void copyBufferData(ByteBuffer from, ByteBuffer to, int offset) {
        for (int i = 0; i < offset; i++) {
            to.put(from.get());
        }
    }

    private static void onGetOneChildPack(ByteBuffer raw, long childPackId, byte respFlag) {
        childPackReceived++;
        fullPackLength += raw.remaining();

        if (childPackReceived == allPackCount) {
            childPackReceived = 0;

            onGetOneFullPack(childPackId, respFlag);
        }
    }


    /**
     * 截取仿线杆塔信息
     *
     * @param str
     * @return
     */
    private static String extractSubstring(String str) {
        String[] parts = str.split("-");
        if (parts.length > 2) {
            return parts[0] + "-" + parts[1];
        }
        return str;
    }

    /**
     * 截取/之前的数据
     *
     * @param input
     * @return
     */
    private static String removeBeforeSlash(String input) {
        int slashIndex = input.lastIndexOf('/');
        if (slashIndex == -1) {
            return input;
        }
        return input.substring(slashIndex + 1);
    }

    private static void clearAll() {
        fullPackLength = 0;
        childPackReceived = 0;
        childIdPackMap.clear();

        crtWaitingRemainingChildPackId.update(-1, -1);
        allPackCount = 0;
    }

    private static void onGetOneFullPack(long childPackId, byte respFlag) {
        checkAndMakeResp(respFlag, childPackId);

        long start = System.currentTimeMillis();
        byte[] res = new byte[fullPackLength];
        ByteBuffer resBuffer = ByteBuffer.wrap(res);
        resBuffer.order(ByteOrder.LITTLE_ENDIAN);


        // 1. 按 offset 升序排序 childId
        List<Map.Entry<ChildId, ByteBuffer>> sortedEntries = new ArrayList<>(childIdPackMap.entrySet());
        sortedEntries.sort(Comparator.comparingInt(e -> e.getKey().getOffset()));

        // 2. 按顺序拼包
        for (Map.Entry<ChildId, ByteBuffer> entry : sortedEntries) {
            ChildId childId = entry.getKey();
            ByteBuffer item = entry.getValue();
            if (item != null) {
                copyBufferData(item, resBuffer, item.remaining());
            }
        }

        resBuffer.rewind();

        fullPackLength = 0;
        childPackReceived = 0;
        childIdPackMap.clear();

        final int docType = resBuffer.getShort(); //获取命令头
        //Log.i(TAG, "[%s]on get full pack", docType);
        final byte[] docContentRaw = Arrays.copyOfRange(res, 2, res.length);
        final String docContent;
        if (docType == 200 || docType == 801) {
            docContent = PlUtil.bytesToHexStringNoReverse(docContentRaw);
        } else {
            docContent = getString(docContentRaw, "UTF-8");
        }

        if (/*docType != 401 && */docType != 50 && docType != 202) {
            if (docType == 801) {
                // 不用显示全
                // todo 盒子需要精简小数位数 以 减少带宽开销
                Log.i(TAG, "[%s]on get full pack, content: %s", docType,
                        docContent.substring(0, Math.min(30, docContent.length())));
            } else {
                if (docType == 704) {
                    String des = PlRespBagControlInfo.parseRespDes(docContent);
                    ToastUtils.setResultToToast(des);
                }
                if (docType != 200) {
                    Log.i(TAG, "[%s]on get full pack, content: %s", docType, docContent);
                }
            }
        } else {
            Log.i(TAG, "[%s]on get full pack, content length: %s", docType, res.length);
        }

        //osdk = getString(Arrays.copyOfRange(ba, 2, ba.length));
        /*String mopconnect = "";
        if (docType != AiriaCMDType.CMD_600.CMDId || docType != AiriaCMDType.CMD_602.CMDId){
            mopconnect = getString(Arrays.copyOfRange(res, 2, res.length), "UTF-8");
        }

        if (docType != AiriaCMDType.CMD_600.CMDId && docType != AiriaCMDType.CMD_602.CMDId){
            Log.i(TAG, *//*bytesToHexStringNoReverse(res) + *//*" 拼接的数据为 " + " 命令类型" + docType + " 内容 " + mopconnect);
        }*/

        if (docType == 50) {
            try {
                short check = FileUtil.byteArrayToShort(Arrays.copyOfRange(res, 2, 4));
                int len = FileUtil.binaryBytesToDecimal(Arrays.copyOfRange(res, 4, 8));
                byte[] others = Arrays.copyOfRange(res, 8, res.length);
                //Log.i(TAG,"前六位"+bytesToHexStringNoReverse(Arrays.copyOfRange(res, 2, 8)) + "len" + len + "check"+check);
                short refineCheckOut = 0;
                for (int i = 0; i < len; i++) {
                    refineCheckOut ^= others[i];
                }
                //Log.i(TAG_602,"雷达check " + check + "本地check" + refineCheckOut+ "内容 "+ getString(Arrays.copyOfRange(res, 8, res.length), "UTF-8") + "长度"+(res.length-8));
                if (refineCheckOut != check) {
                    Log.i(TAG, "rtk check error: " + check + "本地check" + refineCheckOut);
                    return;
                }
                MaicroRtkApi.getInstance().maicroRTKRawDataFeed(others, res.length - 8);
            } catch (Exception e) {
                e.printStackTrace();
            }
        } else if (docType == 200) {
            parseObsData(docContentRaw);
        } else if (docType == 202) {
            parseBinaryData(resBuffer);
        } else if (docType == 801) {
            parsePcSegment2(docContentRaw);
        } else {
            if (docType == 501) {
                ToastUtils.setResultToToast("航迹上传成功");
            } else if (docType == 101) {
                proTowerInfo(docContent);
            } else if (docType == 105) {
                proLineInfo(docContent);
            } else if (docType == 504) {
                // 航线执行状态通知
                PlRespWpExecuteInfo plRespWpExecuteInfo = JSON.parseObject(docContent, PlRespWpExecuteInfo.class);
                Integer type = plRespWpExecuteInfo.getType();
                Integer param = plRespWpExecuteInfo.getParam();
                String extra = plRespWpExecuteInfo.getExtra();

                if (type == PlRespWpExecuteInfo.TYPE_WP_EXECUTE_STATUS) {
                    if (param != null) {
                        if (param == PlRespWpExecuteInfo.WP_EXECUTE_STATUS_START) {
                            ToastUtils.setResultToToast("航线状态：已开始");
                        } else if (param == PlRespWpExecuteInfo.WP_EXECUTE_STATUS_PAUSE) {
                            ToastUtils.setResultToToast("航线状态：已暂停");
                        } else if (param == PlRespWpExecuteInfo.WP_EXECUTE_STATUS_RESUME) {
                            ToastUtils.setResultToToast("航线状态：已恢复");
                        } else if (param == PlRespWpExecuteInfo.WP_EXECUTE_STATUS_END) {
                            ToastUtils.setResultToToast("航线状态：已结束");
                        } else if (param == PlRespWpExecuteInfo.WP_EXECUTE_STATUS_ABORT) {
                            ToastUtils.setResultToToast("航线状态：已中断");
                        } else if (param == PlRespWpExecuteInfo.WP_EXECUTE_STATUS_GO_HOME) {
                            ToastUtils.setResultToToast("航线状态：已返航");
                        }
                    }
                } else if (type == PlRespWpExecuteInfo.TYPE_ARRIVE_POINT) {
                    // 到达航点
                    ToastUtils.setResultToToast("到达航点: " + param);
                } else if (type == PlRespWpExecuteInfo.TYPE_EXECUTE_ACTION) {
                    // 执行动作
                    String[] action = extra.split(",");
                    if (action != null && action.length > 1) {
                        String wpIndex = action[0];
                        String actionIndex = action[1];
                        ToastUtils.setResultToToast("执行动作: " + wpIndex + "," + actionIndex);
                    }
                }
            } else if (docType == 100) {
                String error = PlBaseResp.parseRespError(AiriaCMDType.getCMDType(docType).CMDDescription, docContent);
                if (error != null) {
                    ToastUtils.setResultToToast(error);
                }
            } else if (docType == 103) {
                String error = PlBaseResp.parseRespError(AiriaCMDType.getCMDType(docType).CMDDescription, docContent);
                if (error != null) {
                    ToastUtils.setResultToToast(error);
                }
            } else if (docType == 703) {
                String des = PlRespSlamInfoDetect.parseRespDes(docContent);
                ToastUtils.setResultToToast(des);
            } else if (docType == 705) {
                String des = PlRespExtractDaoxian.parseRespDes(docContent);
                ToastUtils.setResultToToast(des);
            } else if (docType == 800) {
                String error = PlBaseResp.parseRespError(AiriaCMDType.getCMDType(docType).CMDDescription, docContent);
                if (error != null) {
                    ToastUtils.setResultToToast(error);
                }
            }
            notifyReceiveData(docType, docContent);
        }
    }

    private static void parseObsData(byte[] contentRaw) {
        PlObsDataManager.getInstance().offerObsData(contentRaw);
    }

    private static void parseBinaryData(ByteBuffer buffer) {
        StringBuilder logBuilder = new StringBuilder();
        logBuilder.append(String.format("[%s]", AiriaCMDType.CMD_202.CMDId));

        // 文件属性（uint8）
        byte fileAttribute = buffer.get();
        logBuilder.append("文件属性: ").append(fileAttribute);

        // 任务标识（uint16）
        short taskId = buffer.getShort();
        logBuilder.append("\n").append("任务标识: ").append(taskId);

        // 数据长度（uint32）
        int dataLength = buffer.getInt();
        logBuilder.append("\n").append("数据长度: ").append(dataLength);

        Log.i(TAG, logBuilder.toString());

        if ((int) fileAttribute == 0) {
            // 文件长度（uint32）
            int fileLength = buffer.getInt();
            Log.i(TAG, "[%s]文件长度: %s", AiriaCMDType.CMD_202.CMDId, fileLength);
            //contentBytes = new byte[fileLength];
            // 懒实例化数组，因为有线传输是不需要预创建数组的，避免内存浪费和溢出
            contentBytes = null;
            contentBytesLength = fileLength;
            byteindex = 0;

            byte[] md5 = new byte[16];
            buffer.get(md5);
            md5_value = PlUtil.bytesToHexString(md5);
            Log.i(TAG, "[%s]md5值: %s", AiriaCMDType.CMD_202.CMDId, md5_value);

            // 文件名（字符串，长度由前面的字段指定，这里假设是固定长度或者可以从数据长度中获取）
//            int len = dataLength - 20;
            byte[] fileNameBytes = new byte[buffer.remaining()];
//            if (buffer.remaining() < len){
//                ToastUtils.setResultToToast("数据长度不足，文件名可能出错！");
//                fileNameBytes = new byte[buffer.remaining()];
//            }
            buffer.get(fileNameBytes);
            String originName = new String(fileNameBytes, StandardCharsets.UTF_8).trim(); // 假设文件名是UTF-8编码并可能包含尾部空字符
            if (originName.endsWith(".JPG")) {
                if (originName.contains("/")) {
                    IMG_PATH = originName.split("/")[0];
                }
                fileName = removeBeforeSlash(originName);
            } else {
                fileName = originName;
            }
            Log.i(TAG, "[%s]文件名: %s(raw: %s) IMG_PATH %s", AiriaCMDType.CMD_202.CMDId, fileName, originName, IMG_PATH);

            // 开始新的下载时，清除之前的进度记录
            mLastProgressMap.remove(fileName);

            // 通知开始下载
            notifyFileDownloadProgressChanged(fileName, 0);
        } else if ((int) fileAttribute == 1) {
            if (contentBytesLength > 0) {
                contentBytes = new byte[contentBytesLength];
                contentBytesLength = -1;
            }
            // 有效数据长度（uint32）
            byte[] remainingBytes = new byte[dataLength];
            // 将剩余的字节读取到字节数组中
            buffer.get(remainingBytes);
            //Log.i(TAG_602,"contentBytes " + bytesToHexString(Arrays.copyOfRange(remainingBytes, 0, 100)) + " byte index " + byteindex);

            System.arraycopy(remainingBytes, 0, contentBytes, byteindex, remainingBytes.length);
            byteindex += remainingBytes.length;
            //Log.i(TAG_602,"contentBytes " + bytesToHexString(Arrays.copyOfRange(remainingBytes, 0, 100)) + " byte index " + byteindex);

            // 计算并通知下载进度
            int progress = (int) ((byteindex * 100.0) / contentBytes.length);
            notifyFileDownloadProgressChanged(fileName, progress);
        } else if ((int) fileAttribute == 2) {
            // 是否是有线传输
            boolean transferDataWithLine = (dataLength < 1);
            final boolean emptyFile;
            if (transferDataWithLine) {
                emptyFile = (contentBytesLength < 1);
            } else {
                if (contentBytesLength > 0) {
                    contentBytes = new byte[contentBytesLength];
                    contentBytesLength = -1;
                }
                emptyFile = (contentBytes == null);
            }

            if (emptyFile) {
                notifyFileDownloadEventChanged(fileName, DOWNLOAD_EVENT_FAILED);
                ToastUtils.setResultToToast("文件下载失败: 盒子不存在该文件");
                return;
            }

            if (!transferDataWithLine) {
                // 有效数据长度（uint32）
                byte[] remainingBytes = new byte[dataLength];
                // 将剩余的字节读取到字节数组中
                buffer.get(remainingBytes);

                System.arraycopy(remainingBytes, 0, contentBytes, byteindex, remainingBytes.length);
                byteindex += remainingBytes.length;

                String path = saveToFile(contentBytes);
                //Log.i(TAG_602,"contentBytes length" + contentBytes.length + " byte index " + byteindex);
                //fileAcceptRecs.removeIf(fileAcceptRec -> fileAcceptRec.getFilename().equals(fileName));
                try {
                    File file = new File(path);
//                if (!file.exists()){
//                    ToastUtils.setResultToToast("文件不存在");
//                    return;
//                }
                    String Md5 = FileUtil.getMD5(file);
                    boolean md5Right = Md5.equals(md5_value);
                    // TODO: 2025/4/14 需要根据md5值判断文件是否正确
                    /*if (md5Right) {
                        // 通知下载完成
                        notifyFileDownloadProgressChanged(fileName, 100);
                    } else {
                        // 通知下载失败
                        notifyFileDownloadProgressChanged(fileName, -1);
                    }*/
                    // 通知下载完成
                    notifyFileDownloadProgressChanged(fileName, 100);
                    notifyFileDownloadEventChanged(fileName, DOWNLOAD_EVENT_SUCCESS);
                    Log.i(TAG, "[%s]check md5: %s, should: %s, actual: %s", AiriaCMDType.CMD_202.CMDId, md5Right, md5_value, Md5);
                    ToastUtils.setResultToToast(String.format("《%s》下载成功", fileName));

                    /*Activity crtActivity = App.getInstance().getCrtActivity();
                    if (crtActivity != null && crtActivity instanceof MainActivity) {
                        PDFReadActivity.start(crtActivity, path);
                    }*/
                } catch (Exception e) {
                    e.printStackTrace();
                    // 通知下载失败
                    notifyFileDownloadEventChanged(fileName, DOWNLOAD_EVENT_FAILED);
                }
            } else {
                Log.i(TAG, "有线传输" + fileName);
                notifyFileDownloadProgressChanged(fileName, 100);
                notifyFileDownloadEventChanged(fileName, DOWNLOAD_EVENT_SUCCESS);
                ToastUtils.setResultToToast(String.format("《%s》下载成功", fileName));
            }

//            EventBus.getDefault().post(new MessageEvent("雷达接收成功",6010));
        } else if ((int) fileAttribute == 3) {
            Log.i(TAG, "[%s]receive file fail", AiriaCMDType.CMD_202.CMDId);
            //fileAcceptRecs.removeIf(fileAcceptRec -> fileAcceptRec.getFilename().equals(fileName));
        } else {
            Log.i(TAG, "[%s]未知数据类型: %s", AiriaCMDType.CMD_202.CMDId, fileAttribute);
        }
    }

    // 将文件正文保存到.odf文件中
    private static String saveToFile(byte[] fileContent) {
//        String dir = SharedPreferencesUtil.getFlyLinePhotoFile(App.getInstance().getApplication());
        String load = null;
        String filePath = null;
        if (fileName.endsWith(PHOTO_FORMAT)) {
            load = Environment.getExternalStorageDirectory().getAbsolutePath() + File.separator + DEFECT_PATH + File.separator + IMG_PATH;
            if (!new File(load + File.separator + ORIGIN_PHOTO).exists()) {
                new File(load + File.separator + ORIGIN_PHOTO).mkdirs();
            }
            filePath = load + File.separator + ORIGIN_PHOTO + File.separator + fileName;
        } else {
            load = Environment.getExternalStorageDirectory().getAbsolutePath() + File.separator + DEFECT_PATH + File.separator + extractSubstring(fileName).replace(".pdf", "").replace(PCD_SUFFIX, "").replace("_detail.json", "").replace(".json", "").replace(".html", "");
            filePath = load + File.separator + fileName;
        }
//        String load = App.getInstance().getLidarFolderPath() + currentRadarSn + File.separator + fileName.replace(".pdf","").replace(".txt","");
        if (!new File(load).exists()) {
            FileUtil.createDir(load);
        }
        //String filePath = Environment.getExternalStorageDirectory().getAbsolutePath() + "/flylineinfo/" + fileName.replace(".pdf","").replace(".txt","") + "/"+ fileName;
        Log.i(TAG, "[%s]保存路径：%s, dir: %s", AiriaCMDType.CMD_202.CMDId, filePath, load);
        // 使用FileOutputStream将byte[]写入到文件中
        try (FileOutputStream fos = new FileOutputStream(filePath)) {
            fos.write(fileContent);
//            FileUtil.printLongText(TAG_602,"File saved successfully! filecontent "
//                    + bytesToHexString(Arrays.copyOfRange(fileContent,0,100)));
            fos.close();
        } catch (IOException e) {
            e.printStackTrace();
            Log.i(TAG, "[%s]Error saving file: %s", AiriaCMDType.CMD_202.CMDId, e.getMessage());
        }
        return filePath;
    }



    private static String getString(byte[] bytes, String charsetName) {
        return new String(bytes, Charset.forName(charsetName));
    }

    // 时间戳,数量,类型,x,y,z,r,g,b
    private static final int PC_INFO_LENGTH = 3;
    private static final int PC_SINGLE_POINT_LENGTH = 6;
    private static final int PC_SINGLE_POINT_LENGTH1 = 3 * 4 + 3 * 8;

    private static void parsePcSegment2(byte[] content) {
        PCDCompressor pcdCompressor = new PCDCompressor();
        List<PointXYZRGB> decompressed = pcdCompressor.decompress(content);
        if (decompressed != null && decompressed.size() > 0) {
            int pointCount = decompressed.size();
            DynamicFloatArray tempXyzList = new DynamicFloatArray(pointCount * 3);
            DynamicFloatArray tempRgbList = new DynamicFloatArray(pointCount * 3);

            int count = 0;
            for (PointXYZRGB point : decompressed) {
                /* if (BuildConfig.DEBUG && count++ < 5) {
                    Log.i(TAG, "test pcd decompress, point(first five): %s", point.toString());
                } */
                tempXyzList.append(point.x);
                tempXyzList.append(point.y);
                tempXyzList.append(point.z);
                int r = point.r & 0xFF;
                int g = point.g & 0xFF;
                int b = point.b & 0xFF;
                tempRgbList.append(r / 255.0F);
                tempRgbList.append(g / 255.0F);
                tempRgbList.append(b / 255.0F);
            }

            notifyGetPointSegment(tempXyzList, tempRgbList);
        }
    }

    private static void parsePcSegment1(byte[] content) {
        ByteBuffer rawBuffer = ByteBuffer.wrap(content);
        rawBuffer.order(ByteOrder.LITTLE_ENDIAN);
        long timeStamp = rawBuffer.getLong();
        int count = rawBuffer.getInt();
        byte type = rawBuffer.get();


        int itemCount = Math.min(count, rawBuffer.remaining() / PC_SINGLE_POINT_LENGTH1);

        DynamicFloatArray mTempXyzList = new DynamicFloatArray(itemCount * 3);
        DynamicFloatArray mTempRgbList = new DynamicFloatArray(itemCount * 3);
        for (int i = 0; i < itemCount; i++) {
            float x = rawBuffer.getFloat();
            float y = rawBuffer.getFloat();
            float z = rawBuffer.getFloat();
            int r = rawBuffer.get() & 0xFF;
            int g = rawBuffer.get() & 0xFF;
            int b = rawBuffer.get() & 0xFF;

            // 测试用
            /* if (i < 5) {
                Log.i(TAG,"x: %f, y: %f, z: %f, r: %d, g: %d, b: %d", x, y, z, r, g, b);
            } */

            boolean xyzValid = (PcFileUtil.xyzValid(x) || PcFileUtil.xyzValid(y) || PcFileUtil.xyzValid(z));
            if (xyzValid) {
                mTempXyzList.append(x);
                mTempXyzList.append(y);
                mTempXyzList.append(z);
                mTempRgbList.append(r / 255.0F);
                mTempRgbList.append(g / 255.0F);
                mTempRgbList.append(b / 255.0F);
            }
        }

        notifyGetPointSegment(mTempXyzList, mTempRgbList);
        mTempXyzList = null;
        mTempRgbList = null;
    }


    /**
     * 解析点云片段
     */
    private static void parsePcSegment(String content) {
        DynamicFloatArray mTempXyzList = null;
        DynamicFloatArray mTempRgbList = null;

        String[] splitArray = content.split(",");
        int minPcSegCount = PC_INFO_LENGTH + PC_SINGLE_POINT_LENGTH;
        if (splitArray != null && splitArray.length > minPcSegCount - 1) {
            String timeStamp = splitArray[0];
            int pcSegCount = Math.min(Integer.parseInt(splitArray[1]), (splitArray.length - PC_INFO_LENGTH) / PC_SINGLE_POINT_LENGTH);
            String pcType = splitArray[2];
            ToastUtils.setResultToToast(String.format("收到%s点云推送: %s个", "1".equals(pcType) ? "导线" : "通道", pcSegCount));
            int capacity = pcSegCount * 3;
            if (mTempXyzList == null) {
                mTempXyzList = new DynamicFloatArray(capacity);
            }
            if (mTempRgbList == null) {
                mTempRgbList = new DynamicFloatArray(capacity);
            }
            PcFileUtil.resetFilter();
            for (int i = 0; i < pcSegCount; i++) {
                int startIndex = PC_INFO_LENGTH + i * PC_SINGLE_POINT_LENGTH;
                if (startIndex + PC_SINGLE_POINT_LENGTH - 1 < splitArray.length) {
                    if (PcFileUtil.filter()) {
                        continue;
                    }

                    String pointIndex = splitArray[startIndex];
                    float x = Float.parseFloat(splitArray[startIndex + 0]);
                    float y = Float.parseFloat(splitArray[startIndex + 1]);
                    float z = Float.parseFloat(splitArray[startIndex + 2]);
                    boolean xyzValid = (PcFileUtil.xyzValid(x) || PcFileUtil.xyzValid(y) || PcFileUtil.xyzValid(z));
                    if (xyzValid) {
                        float r = Float.parseFloat(splitArray[startIndex + 3]);
                        float g = Float.parseFloat(splitArray[startIndex + 4]);
                        float b = Float.parseFloat(splitArray[startIndex + 5]);
                        mTempXyzList.append(x);
                        mTempXyzList.append(y);
                        mTempXyzList.append(z);
                        mTempRgbList.append(r);
                        mTempRgbList.append(g);
                        mTempRgbList.append(b);
                    }
                }
            }
            notifyGetPointSegment(mTempXyzList, mTempRgbList);
            mTempXyzList = null;
            mTempRgbList = null;
        }
    }

    private static Set<PointCloudCallback> mPointCloudCallbackSet = new HashSet<>();

    public static void registerPointCloudCallback(PointCloudCallback callback, boolean register) {
        if (register) {
            mPointCloudCallbackSet.add(callback);
        } else {
            mPointCloudCallbackSet.remove(callback);
        }
    }

    private static Set<TowerInfoCallback> mTowerInfoCallbackSet = new HashSet<>();

    public static void registerTowerInfoCallback(TowerInfoCallback callback, boolean register) {
        if (register) {
            mTowerInfoCallbackSet.add(callback);
        } else {
            mTowerInfoCallbackSet.remove(callback);
        }
    }

    private static Set<LineInfoCallback> mLineInfoCallbackSet = new HashSet<>();

    public static void registerLineInfoCallback(LineInfoCallback callback, boolean register) {
        if (register) {
            mLineInfoCallbackSet.add(callback);
        } else {
            mLineInfoCallbackSet.remove(callback);
        }
    }

    private static void notifyGetPointSegment(DynamicFloatArray xyz, DynamicFloatArray rgb) {
        Iterator<PointCloudCallback> iterator = mPointCloudCallbackSet.iterator();
        while (iterator.hasNext()) {
            iterator.next().onGetPointCloudSegment(xyz, rgb);
        }
    }

    private static void notifyReceiveData(int code, String content) {
        Iterator<PointCloudCallback> iterator = mPointCloudCallbackSet.iterator();
        while (iterator.hasNext()) {
            iterator.next().onReceiveData(code, content);
        }
    }

    public interface PointCloudCallback {
        void onGetPointCloudSegment(DynamicFloatArray xyz, DynamicFloatArray rgb);

        void onReceiveData(int code, String content);
    }

    public interface TowerInfoCallback {
        void onReceiveTowerInfo(PlRespTowerInfo towerInfo);
    }

    public interface LineInfoCallback {
        void onReceiveLineInfo(@Nullable List<PlRespDaoxianInfo.PlRespDaoxianItemInfo> lineInfo);
    }

    private static Set<PlFileDownloadCallback> mFileDownloadCallbackSet = new HashSet<>();

    public static void registerFileDownloadCallback(PlFileDownloadCallback callback, boolean register) {
        if (register) {
            mFileDownloadCallbackSet.add(callback);
        } else {
            mFileDownloadCallbackSet.remove(callback);
        }
    }

    public static final int DOWNLOAD_EVENT_START = 0;
    public static final int DOWNLOAD_EVENT_SUCCESS = 1;
    public static final int DOWNLOAD_EVENT_FAILED = 2;

    private static void notifyFileDownloadEventChanged(String fileName, int event) {
        Log.i(TAG, "notify download event: %s, %s", fileName, event);
        Iterator<PlFileDownloadCallback> iterator = mFileDownloadCallbackSet.iterator();
        while (iterator.hasNext()) {
            iterator.next().onDownloadEventChanged(fileName, event);
        }

        if (event == DOWNLOAD_EVENT_SUCCESS || event == DOWNLOAD_EVENT_FAILED) {
            mLastProgressMap.remove(fileName);
        }
    }

    // 添加变量记录上一次通知的进度值
    private static HashMap<String, Integer> mLastProgressMap = new HashMap<>();

    private static void notifyFileDownloadProgressChanged(String fileName, int progress) {
        // 获取上一次的进度值
        Integer lastProgress = mLastProgressMap.get(fileName);

        // 只有当进度值发生变化时才发送通知
        if (lastProgress == null || lastProgress != progress) {
            // 更新最新进度值
            mLastProgressMap.put(fileName, progress);

            // 发送通知
            Log.i(TAG, "notify download progress: %s, %s", fileName, progress);
            Iterator<PlFileDownloadCallback> iterator = mFileDownloadCallbackSet.iterator();
            while (iterator.hasNext()) {
                iterator.next().onDownloadProgressChanged(fileName, progress);
            }
        }

        // 如果是完成（100）或失败（-1）的状态，清除记录
        if (progress == 100 || progress == -1) {
            mLastProgressMap.remove(fileName);
        }
    }

    private static void proTowerInfo(String docContent) {
        //Log.i(TAG, "notify receive tower info: %s", towerInfo);
        PlRespTowerInfo towerInfo = JSON.parseObject(docContent, PlRespTowerInfo.class);
        Iterator<TowerInfoCallback> iterator = mTowerInfoCallbackSet.iterator();
        while (iterator.hasNext()) {
            iterator.next().onReceiveTowerInfo(towerInfo);
        }
    }

    private static void proLineInfo(String docContent) {
        PlRespDaoxianInfo lineInfo = JSON.parseObject(docContent, PlRespDaoxianInfo.class);
        List<PlRespDaoxianInfo.PlRespDaoxianItemInfo> lineItemList = lineInfo.getParsedLineItem();
        Log.i(TAG, "notify receive daoxian info: %s", lineItemList);
        Iterator<LineInfoCallback> iterator = mLineInfoCallbackSet.iterator();
        while (iterator.hasNext()) {
            iterator.next().onReceiveLineInfo(lineItemList);
        }
    }

    public interface PlFileDownloadCallback {
        void onDownloadEventChanged(String fileName, int event);

        void onDownloadProgressChanged(String fileName, int progress);
    }

    private static class ChildId {
        private long childPackId;
        private int offset;

        private ChildId() {
        }

        public static ChildId buildEmpty() {
            ChildId childId = new ChildId();
            childId.childPackId = -1;
            childId.offset = -1;
            return childId;
        }

        public static ChildId build(long childPackId, int offset) {
            ChildId childId = new ChildId();
            childId.childPackId = childPackId;
            childId.offset = offset;
            return childId;
        }

        public boolean empty() {
            return childPackId == -1 && offset == -1;
        }

        public void update(long childPackId, int offset) {
            this.childPackId = childPackId;
            this.offset = offset;
        }

        public long getChildPackId() {
            return childPackId;
        }

        public int getOffset() {
            return offset;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (o == null || getClass() != o.getClass()) return false;
            ChildId childId = (ChildId) o;
            return childPackId == childId.childPackId && offset == childId.offset;
        }

        @Override
        public int hashCode() {
            return Objects.hash(childPackId, offset);
        }

        @Override
        public String toString() {
            return String.format("[%s, %s]", childPackId, offset);
        }
    }
}