package cn.maicro.util

import android.graphics.PointF
import cn.maicro.fb.AiResults
import cn.maicro.fb.Attribute
import cn.maicro.fb.AttributeType
import cn.maicro.fb.AttributeType.BboxLtrb
import cn.maicro.fb.AttributeType.Keypoint
import cn.maicro.fb.AttributeType.RotatedBbox
import com.airia.drone.application.App
import com.fczw.aipatrol.data.status.SceneMode
import com.fczw.aipatrol.util.GsonUtil
import com.tencent.mars.xlog.Log
import kotlin.math.abs
import kotlin.math.tan

object ResultConvertUtil {
    private const val TAG = "ResultConvertUtil"

    //隔离开关：31类别未识别到，43类别可识别到
    @JvmStatic
    fun isTowerDevice(result: Result): Boolean {
        val label = result.label
        return (label == 31 ||
                label == 32 ||
                label == 34 ||
                label == 35 ||
                label == 36 ||
                label == 43 ||
                label == 91 ||
                label == 92 ||
                label == 93 ||
                label == 94 ||
                label == 95
                )
    }

    @JvmStatic
    fun isTowerDeviceButNotBianYaQi(result: Result): Boolean {
        val label = result.label
        return (label == 31 ||
                label == 32 ||
                label == 35 ||
                label == 36 ||
                label == 43 ||
                label == 91 ||
                label == 92 ||
                label == 93 ||
                label == 94
                )
    }

    @JvmStatic
    fun isBianYaQi(label: Int): Boolean {
        return (label == 34 || label == 95)
    }

    @JvmStatic
    fun isSmallTowerDevice(label: Int): Boolean {
        return (label == 36)
    }

    /**
     * 获取与输入关键点矢量角度垂直并朝上的角度，取值区间【0，180】，其他为非法值
     *
     * @param keyPointResult 当前的塔顶关键点矢量
     * @return
     */
    fun getChuiZhiChaoShangJiaoDu(keyPointResult: Result): Double {
        if (keyPointResult == null || !keyPointResult.iskeyPoint) {
            return -1.0
        }
        val currentAngle = keyPointResult.slopeDegree;
        //与矢量垂直的矢量方向
        val tmp = getFixedDegree(currentAngle + 90);
        if (0 <= tmp && tmp <= 180) {
            //垂直矢量朝上
            return tmp
        } else {
            //垂直矢量朝下
            return getFixedDegree(tmp + 180)
        }
    }

    @JvmStatic
    fun isKeyPoint(result: Result): Boolean {
        return (result.label == 601)
    }

    @JvmStatic
    fun isDaoxian(result: Result): Boolean {
        return (result.label == 60)
    }

    //是否缺陷
    @JvmStatic
    fun isDefectResult(result: Result): Boolean {
        if (result == null) return false
        return when (result.label) {
            2 -> when (result.subId) {   //绝缘子缺陷目前模型不支持  bydml20241112
                1 -> when (result.subLabel) {
                    1 -> true
                    2 -> true
                    3 -> true
                    4 -> true
                    else -> false
                }

                else -> false
            }

            13 -> true
            15 -> true    //杆头缺陷目前模型不支持  bydml20241112
            25 -> true
            26 -> true
            37 -> true
            49 -> true
            50 -> true
            51 -> true
            52 -> true
            53 -> true
            54 -> true
            55 -> true
            56 -> true
            57 -> true
            else -> false
        }
    }

    @JvmStatic
    fun shouldDraw(result: Result): Boolean {
        val normalJueyuanzi = (result.label == 2 && result.subLabel < 1)
        val naizhangJueyuanzi = (result.label == 61 && result.subLabel < 1)
        return (!naizhangJueyuanzi && !normalJueyuanzi && result.label != 42 && !result.iskeyPoint)
    }

    /**
     * 从识别结果中获取识别类型名称
     *
     * @param result 识别结果
     * @return
     */
    @JvmStatic
    fun getTagFromLabel(result: Result): String {
        if (result == null) return "未知"
        return when (result.label) {
            0 -> "导线侧"
            1 -> "横担侧"
            2 -> when (result.subId) {   //用于缺陷分类，不区分悬式和支撑
                1 -> when (result.subLabel) {
                    0 -> "绝缘子-正常"
                    1 -> "绝缘子-破损"
                    2 -> "绝缘子-闪络"
                    3 -> "绝缘子-老化"
                    4 -> "绝缘子-污秽"
                    else -> "绝缘子"
                }

                else -> "绝缘子"
            }

            3 -> "地线-直通塔"
            4 -> "地线-耐张塔"
            5 -> "塔号牌"
            6 -> when (result.subId) {
                0 -> when (result.subLabel) {
                    0 -> "塔头-O型"
                    1 -> "塔头-单横"
                    2 -> "塔头-双横"
                    3 -> "塔头-三横"
                    4 -> "塔头-四横"
                    5 -> "塔头-部分截断"
                    6 -> "塔头-上字型-右" //即“上”
                    7 -> "塔头-上字型-左" //即左右翻转后的“上”
                    8 -> "塔头-六横"
                    9 -> "塔头-七横"
                    else -> "塔头"
                }

                333 -> "水泥塔头"
                334 -> "角钢塔头"
                else -> "塔头"
            }

            7 -> "塔身"
            8 -> "塔基"
            9 -> "全塔"
            11 -> "塔顶"
            12 -> "中心"
            13 -> "杆塔-倾斜"
            14 -> "杆塔-正常"
            15 -> "杆头-破损"
            16 -> "杆头-正常"
            17 -> "绝缘子-破损"
            18 -> "绝缘子-闪络"
            19 -> "绝缘子-老化"
            20 -> "绝缘子-污秽"
            21 -> "角钢塔-关键点"
            22 -> "绝缘子-关键点"
            23 -> "绝缘子-关键点"
            24 -> "销钉"
            25 -> "销钉-缺失"
            26 -> "销钉-安装不到位"
            27 -> "横担侧-横串"
            28 -> "横担侧-竖串"
            29 -> "横担侧-防鸟板"
            30 -> "连接件"
            31 -> "隔离开关"
            32 -> "柱上开关"
            33 -> "藤曼"
            34 -> "变压器"
            35 -> "跌落式避雷器"
            36 -> "跌落式熔断器"
            37 -> "鸟巢"
            38 -> "降落板-0"
            39 -> "降落板-1"
            40 -> "降落板-2"
            41 -> "塔脚"
            42 -> "支撑绝缘子"
            43 -> "隔离开关"
            44 -> "避雷器"
            45 -> "风机"
            46 -> "风机机舱"
            47 -> "风机轮毂"
            48 -> "绝缘子-旋转框"
            49 -> "树木超高"
            50 -> "推土机"
            51 -> "塔吊"
            52 -> "吊车"
            53 -> "挖掘机"
            54 -> "翻斗车"
            55 -> "水泥泵车"
            56 -> "其他施工机械"
            57 -> "铲车"
            60 -> "导线"        //输电|配电
            61 -> "悬式绝缘子"  //配网，耐张塔
            62 -> "防震锤"
            81 -> "人体"
            91 -> "断路器"  //柱上设备
            92 -> "负荷开关"  //柱上设备
            93 -> "柱上变压器"  //柱上设备
            94 -> "接地挂环"  //柱上设备
            95 -> "箱式变压器"  //柱上设备
            1101 -> "塔顶横担方向-关键点"
            1102 -> "塔顶绝缘子方向-关键点"
            601 -> "塔头-关键点"
            6001 -> "导线-关键点"
            101 -> "茶台" //400kv线路的绝缘子
            102 -> "水泥塔头" //(底层转换成塔头6)
            103 -> "水泥杆塔"
            104 -> "角钢塔头" //(底层转换成塔头6)
            105 -> "角钢杆塔"
            106 -> "10KV导线"  //(底层转换成导线60)
            107 -> "400V导线"  //(底层转换成导线60)
            108 -> "瓷瓶"
            else -> "未定义类型"
        }
    }

    @JvmStatic
    fun getLabelFromTag(devicePartName: String?): Int {
        if (devicePartName.isNullOrEmpty()) {
            return -1
        }
        return when {
//            devicePartName.contains("导线") -> 0
//            devicePartName.contains("横担") -> if (App.getInstance().loginUserDetailData.sceneId == SceneMode.SCENE_MODE_PD.sceneId) 6 else 1
//            devicePartName.contains("绝缘子") -> if (App.getInstance().loginUserDetailData.sceneId == SceneMode.SCENE_MODE_PD.sceneId) 6 else 2
            devicePartName.contains("地线") -> 3
            devicePartName.contains("塔号牌") -> 5
            devicePartName.contains("塔头") -> 6
            devicePartName.contains("塔身") -> 7
            devicePartName.contains("塔基") -> 8
            (devicePartName.contains("全塔") ||
                    devicePartName.contains("塔全貌")) -> if (App.getInstance().loginUserDetailData.sceneId == SceneMode.SCENE_MODE_PD.sceneId) 14 else 9

            devicePartName.contains("塔顶") -> if (App.getInstance().loginUserDetailData.sceneId == SceneMode.SCENE_MODE_PD.sceneId) 6 else 11
            devicePartName.contains("杆塔") -> 14
            devicePartName.contains("隔离开关") -> 31
            devicePartName.contains("柱上开关") -> 32
            devicePartName.contains("变压器") -> 34
            devicePartName.contains("跌落式避雷器") -> 35
            devicePartName.contains("跌落式熔断器") -> 36
            devicePartName.contains("塔头关键点") -> 601
            else -> {
                // 复杂判断逻辑
                val hdIndex = devicePartName.lastIndexOf("横担")
                val dxIndex = devicePartName.lastIndexOf("导线")
                val jyzIndex = devicePartName.lastIndexOf("绝缘子")

                when {
                    hdIndex > dxIndex && hdIndex > jyzIndex ->
                        return if (App.getInstance().loginUserDetailData.sceneId == SceneMode.SCENE_MODE_PD.sceneId) 6 else 1

                    dxIndex > hdIndex && dxIndex > jyzIndex ->
                        return 0

                    jyzIndex > hdIndex && jyzIndex > dxIndex ->
                        return if (App.getInstance().loginUserDetailData.sceneId == SceneMode.SCENE_MODE_PD.sceneId) 6 else 2

                    else -> -1
                }
            }

        }

    }

    /**
     * 从sdk返回的算法层结果中转化生成App可使用的结果
     *

    作用：
    将SDK算法层返回的原始识别结果（AiResults），转换为App可用的 Result 列表。
    处理流程：
    遍历算法返回的每一个识别目标（mair）。
    创建一个 Result 对象，填充 label（类别ID）。
    如果有多个属性（attributes），进一步解析：
    Category 类型：填充 subId、subLabel、subScore
    BboxLtrb 类型：填充目标框坐标和分数
    Keypoint 类型：关键点处理，可能会生成多个关键点Result
    RotatedBbox 类型：旋转框处理，计算中心点、宽高、角度等
    特殊类别（如风机、塔头关键点等）会有专门的处理逻辑，生成多个Result。
    最终返回所有解析后的Result列表。
     * @param algoResults
     * @return
     */
    @JvmStatic
    public fun getResultsFromAlgoResults(algoResults: AiResults): List<Result> {
        val mairs = algoResults.resultsVector()
        val baseResults = ArrayList<Result>(mairs.length())
        var mairIdx = 0
        var tmpSub = -1
        while (mairIdx < mairs.length()) {
            val mair = mairs[mairIdx]!!
            val result = Result()
            result.label = mair.typeId().toInt()
            if (result.label == 37) {
                Log.e(TAG, "runAlgo: 发现鸟巢 ")
            }
            if (result.label == 101) {
                result.label = 42
            }
            if (result.label == 102) {
                result.label = 6
                result.subId = 333
            }
            if (result.label == 103) {
                result.label = 14
            }
            if (result.label == 106 || result.label == 107) {
                result.label = 60
                if (result.label == 106) {
                    result.subId = 333
                } else {
                    result.subId = 334
                }
            }

            baseResults.add(result)

            if (mair.attributesLength() > 1) {
                Log.i(TAG, "runAlgo: 需要再分类 ")
                for (dataIndex in 0 until mair.attributesLength()) {
                    val tmpAttr = mair.attributes(dataIndex)
                    if (tmpAttr.type() == AttributeType.Category) {
//                        cate_id, cate_subid, score
                        Log.i(TAG, "runAlgo: 再分类 type = Category ")
                        result.subId = tmpAttr.data(0).toInt()
                        result.subLabel = tmpAttr.data(1).toInt()
                        result.subScore = tmpAttr.data(2)
                    } else if (tmpAttr.type() == BboxLtrb) {
                        Log.i(TAG, "runAlgo: 再分类 type = BboxLtrb ")
//                    0=l,1= t, 2=r,3=b, 4=score

                        result.x1 = tmpAttr.data(0).toInt()
                        result.y1 = tmpAttr.data(1).toInt()
                        result.x2 = tmpAttr.data(2).toInt()
                        result.y2 = tmpAttr.data(3).toInt()
                        result.score = tmpAttr.data(4)
                    } else if (tmpAttr.type() == Keypoint) {
                        Log.i(TAG, "runAlgo: 再分类 type = Keypoint ")
//                    0=x0, 1=y0, 2=score0, 3=x1, 4=y1, 5=score1,...
                        if (result.label == 2 && tmpAttr.dataLength() == 6) {
                            val result1 = Result()
                            result1.iskeyPoint = true;
                            result1.label = 22
                            result1.slopArrow = Result.Arrow(
                                    tmpAttr.data(0),
                                    tmpAttr.data(1),
                                    tmpAttr.data(3),
                                    tmpAttr.data(4)
                            )
                            result1.slopeDegree = Math.toDegrees(
                                    Math.atan2(
                                            (tmpAttr.data(1) - tmpAttr.data(4)).toDouble(),
                                            (tmpAttr.data(3) - tmpAttr.data(0)).toDouble()
                                    )
                            )
                            val s = StringBuilder("[")
                            for (i in 0 until tmpAttr.dataLength()) {
                                if (i == tmpAttr.dataLength() - 1) {
                                    s.append(tmpAttr.data(i)).append("]")
                                } else {
                                    s.append(tmpAttr.data(i)).append(",")
                                }
                            }
                            Log.i(TAG, "runAlgo: 再分类 type = Keypoint $s")
                            baseResults.add(result1)
                        } else if (result.label == 47 && tmpAttr.dataLength() == 12) {
//                            第一个是中心点、三个扇叶方向点
                            if (result.width > 200 || result.height > 200) {
                                result.pointFList = ArrayList()
                                result.pointFList.add(
                                        PointF(
                                                tmpAttr.data(0),
                                                tmpAttr.data(1)
                                        )
                                )

                                val centerX = tmpAttr.data(0)
                                val centerY = tmpAttr.data(1)

                                result.pointFList.add(
                                        PointF(
                                                tmpAttr.data(3),
                                                tmpAttr.data(4)
                                        )
                                )
                                val result2 = Result()
                                result2.iskeyPoint = true;
                                result2.slopArrow = Result.Arrow(
                                        centerX,
                                        centerY,
                                        tmpAttr.data(3),
                                        tmpAttr.data(4)
                                )
                                result2.slopeDegree = Math.toDegrees(
                                        Math.atan2(
                                                (centerY - tmpAttr.data(4)).toDouble(),
                                                (tmpAttr.data(3) - centerX).toDouble()
                                        )
                                )


                                result.pointFList.add(
                                        PointF(
                                                tmpAttr.data(6),
                                                tmpAttr.data(7)
                                        )
                                )

                                val result3 = Result()
                                result3.iskeyPoint = true;
                                result3.slopArrow = Result.Arrow(
                                        centerX,
                                        centerY,
                                        tmpAttr.data(6),
                                        tmpAttr.data(7)
                                )
                                result3.slopeDegree = Math.toDegrees(
                                        Math.atan2(
                                                (centerY - tmpAttr.data(7)).toDouble(),
                                                (tmpAttr.data(6) - centerX).toDouble()
                                        )
                                )


                                result.pointFList.add(
                                        PointF(
                                                tmpAttr.data(9),
                                                tmpAttr.data(10)
                                        )
                                )

                                val result4 = Result()
                                result4.iskeyPoint = true;
                                result4.slopArrow = Result.Arrow(
                                        centerX,
                                        centerY,
                                        tmpAttr.data(9),
                                        tmpAttr.data(10)
                                )
                                result4.slopeDegree = Math.toDegrees(
                                        Math.atan2(
                                                (centerY - tmpAttr.data(10)).toDouble(),
                                                (tmpAttr.data(9) - centerX).toDouble()
                                        )
                                )
                                val dif23 =
                                        getCompareDegree(result2.slopeDegree - result3.slopeDegree)
                                val dif24 =
                                        getCompareDegree(result2.slopeDegree - result4.slopeDegree)
                                val dif34 =
                                        getCompareDegree(result3.slopeDegree - result4.slopeDegree)
                                Log.i(
                                        TAG,
                                        "风机3向差距: ${result2.slopeDegree} ${result3.slopeDegree} ${result4.slopeDegree} ### $dif23 $dif24 $dif34"
                                )
                                if (abs(dif24 - 120) > 30 || abs(dif23 - 120) > 30 || abs(dif34 - 120) > 30) {
                                    Log.i(
                                            TAG,
                                            "风机3向差距过大，排除"
                                    )
                                    result.pointFList.clear()
                                    result.pointFList = null
                                } else {
                                    baseResults.add(result2)
                                    baseResults.add(result3)
                                    baseResults.add(result4)
                                }
                            }
                        } else if (result.label == 6) {
                            //输电塔头关键点分析，目前最多支持八个关键点
                            val size = tmpAttr.dataLength()
                            Log.i(TAG, "runAlgo: 再分类 type = Keypoint size: $size")
                            val s = StringBuilder("[")
                            for (i in 0 until size) {
                                if (i == size - 1) {
                                    s.append(tmpAttr.data(i)).append("]")
                                } else {
                                    s.append(tmpAttr.data(i)).append(",")
                                }
                            }
                            Log.i(TAG, "runAlgo: 再分类 type = Keypoint $s")
                            var keyPointResult = ArrayList<Result>()
                            if (size >= 3) {
                                val result1 = Result()
                                result1.label = 601
                                result1.x1 = (tmpAttr.data(0) - 10).toInt()
                                result1.x2 = (tmpAttr.data(0) + 10).toInt()
                                result1.y1 = (tmpAttr.data(1) - 10).toInt()
                                result1.y2 = (tmpAttr.data(1) + 10).toInt()
                                result1.centerX = tmpAttr.data(0)
                                result1.centerY = tmpAttr.data(1)
                                result1.score = tmpAttr.data(2)
                                keyPointResult.add(result1)
                            }
                            if (size >= 6) {
                                val result2 = Result()
                                result2.label = 601
                                result2.x1 = (tmpAttr.data(3) - 10).toInt()
                                result2.x2 = (tmpAttr.data(3) + 10).toInt()
                                result2.y1 = (tmpAttr.data(4) - 10).toInt()
                                result2.y2 = (tmpAttr.data(4) + 10).toInt()
                                result2.centerX = tmpAttr.data(3)
                                result2.centerY = tmpAttr.data(4)
                                result2.score = tmpAttr.data(5)
                                keyPointResult.add(result2)
                            }
                            if (size >= 9) {
                                val result3 = Result()
                                result3.label = 601
                                result3.x1 = (tmpAttr.data(6) - 10).toInt()
                                result3.x2 = (tmpAttr.data(6) + 10).toInt()
                                result3.y1 = (tmpAttr.data(7) - 10).toInt()
                                result3.y2 = (tmpAttr.data(7) + 10).toInt()
                                result3.centerX = tmpAttr.data(6)
                                result3.centerY = tmpAttr.data(7)
                                result3.score = tmpAttr.data(8)
                                keyPointResult.add(result3)
                            }
                            if (size >= 12) {
                                val result4 = Result()
                                result4.label = 601
                                result4.x1 = (tmpAttr.data(9) - 10).toInt()
                                result4.x2 = (tmpAttr.data(9) + 10).toInt()
                                result4.y1 = (tmpAttr.data(10) - 10).toInt()
                                result4.y2 = (tmpAttr.data(10) + 10).toInt()
                                result4.centerX = tmpAttr.data(9)
                                result4.centerY = tmpAttr.data(10)
                                result4.score = tmpAttr.data(11)
                                keyPointResult.add(result4)
                            }
                            if (size >= 15) {
                                val result5 = Result()
                                result5.label = 601
                                result5.x1 = (tmpAttr.data(12) - 10).toInt()
                                result5.x2 = (tmpAttr.data(12) + 10).toInt()
                                result5.y1 = (tmpAttr.data(13) - 10).toInt()
                                result5.y2 = (tmpAttr.data(13) + 10).toInt()
                                result5.centerX = tmpAttr.data(12)
                                result5.centerY = tmpAttr.data(13)
                                result5.score = tmpAttr.data(14)
                                keyPointResult.add(result5)
                            }
                            if (size >= 18) {
                                val result6 = Result()
                                result6.label = 601
                                result6.x1 = (tmpAttr.data(15) - 10).toInt()
                                result6.x2 = (tmpAttr.data(15) + 10).toInt()
                                result6.y1 = (tmpAttr.data(16) - 10).toInt()
                                result6.y2 = (tmpAttr.data(16) + 10).toInt()
                                result6.centerX = tmpAttr.data(15)
                                result6.centerY = tmpAttr.data(16)
                                result6.score = tmpAttr.data(17)
                                keyPointResult.add(result6)
                            }
                            if (size >= 21) {
                                val result7 = Result()
                                result7.label = 601
                                result7.x1 = (tmpAttr.data(18) - 10).toInt()
                                result7.x2 = (tmpAttr.data(18) + 10).toInt()
                                result7.y1 = (tmpAttr.data(19) - 10).toInt()
                                result7.y2 = (tmpAttr.data(19) + 10).toInt()
                                result7.centerX = tmpAttr.data(18)
                                result7.centerY = tmpAttr.data(19)
                                result7.score = tmpAttr.data(20)
                                keyPointResult.add(result7)
                            }
                            if (size >= 24) {
                                val result8 = Result()
                                result8.label = 601
                                result8.x1 = (tmpAttr.data(21) - 10).toInt()
                                result8.x2 = (tmpAttr.data(21) + 10).toInt()
                                result8.y1 = (tmpAttr.data(22) - 10).toInt()
                                result8.y2 = (tmpAttr.data(22) + 10).toInt()
                                result8.centerX = tmpAttr.data(21)
                                result8.centerY = tmpAttr.data(22)
                                result8.score = tmpAttr.data(23)
                                keyPointResult.add(result8)
                            }
                            keyPointResult.forEach {
                                Log.i(TAG, "runAlgo: 再分类11 type = Keypoint: $it")
                            }
                            keyPointResult.removeIf {
                                isSameLowerResult(it, keyPointResult)
                            }
                            Log.i(
                                    TAG,
                                    "runAlgo: 再分类 type = Keypoint size: ${keyPointResult.size}"
                            )
                            keyPointResult.forEach {
                                Log.i(TAG, "runAlgo: 再分类22 type = Keypoint: $it")
                            }
                            baseResults.addAll(keyPointResult)


                        }

                    } else {
                        Log.e(TAG, "遇到了未加处理的多类型 ${tmpAttr.type()}")
                    }
                }

                Log.e(TAG, "识别到结果 $result")
            } else {
                val tmpAttr = mair.attributes(0)
                if (tmpAttr.type() == BboxLtrb) {
                    Log.i(TAG, "runAlgo: 单分类 type =BboxLtrb ")
//                    0=l,1= t, 2=r,3=b, 4=score
                    result.x1 = tmpAttr.data(0).toInt()
                    result.y1 = tmpAttr.data(1).toInt()
                    result.x2 = tmpAttr.data(2).toInt()
                    result.y2 = tmpAttr.data(3).toInt()
                    result.score = tmpAttr.data(4)
                } else if (tmpAttr.type() == Keypoint) {
                    result.iskeyPoint = true
                    val size = tmpAttr.dataLength()

                    // 提取所有点位（每3个元素为一个点位：x, y, 置信度）
                    val totalPoints = size / 3
                    val points = mutableListOf<PointF>()
                    for (i in 0 until totalPoints) {
                        val x = tmpAttr.data(i * 3)
                        val y = tmpAttr.data(i * 3 + 1)
                        points.add(PointF(x, y))
                    }

                    // 将点位序列分为上下两半（按y从小到大排序）
                    val mid = totalPoints / 2
                    val lowerHalf = points.subList(0, mid)
                    val upperHalf = points.subList(mid, totalPoints)
                    val straightnessThreshold = 200.0  // 直线拟合误差阈值（可调整）

                    // 从两半中分别查找最长连续近似直线段
                    val (lowerStart, lowerEnd) = findLongestStraightSegment(
                            lowerHalf,
                            straightnessThreshold
                    )
                    val (upperStart, upperEnd) = findLongestStraightSegment(
                            upperHalf,
                            straightnessThreshold
                    )
                    Log.i(
                            TAG,
                            "runAlgo:导线提取: totalPointsCount = $totalPoints lowerStart = $lowerStart, lowerEnd = $lowerEnd, upperStart = $upperStart, upperEnd = $upperEnd"
                    )

                    // 优先取用上半部分，因为只用于确定出线方向
                    if (lowerEnd - lowerStart >= 10) {
                        val startPoint = lowerHalf[lowerStart]
                        val endPoint = lowerHalf[lowerEnd]
                        result.x1 = startPoint.x.toInt()
                        result.y1 = startPoint.y.toInt()
                        result.x2 = endPoint.x.toInt()
                        result.y2 = endPoint.y.toInt()
                        result.slopArrow =
                                Result.Arrow(endPoint.x, endPoint.y, startPoint.x, startPoint.y)
                        result.slopeDegree = Math.toDegrees(
                                Math.atan2(
                                        (endPoint.y - startPoint.y).toDouble(),
                                        (startPoint.x - endPoint.x).toDouble()
                                )
                        )
                    } else if (upperEnd - upperStart >= 10) {
                        val result2 = Result()
                        result2.label = result.label
                        result2.iskeyPoint = true
                        val startPoint = upperHalf[upperStart]
                        val endPoint = upperHalf[upperEnd]
                        result2.x1 = startPoint.x.toInt()
                        result2.y1 = startPoint.y.toInt()
                        result2.x2 = endPoint.x.toInt()
                        result2.y2 = endPoint.y.toInt()
                        result2.slopArrow =
                                Result.Arrow(startPoint.x, startPoint.y, endPoint.x, endPoint.y)
                        result2.slopeDegree = Math.toDegrees(
                                Math.atan2(
                                        (startPoint.y - endPoint.y).toDouble(),
                                        (endPoint.x - startPoint.x).toDouble()
                                )
                        )
                        baseResults.add(result2)
                    } else {
                        baseResults.remove(result)
                    }
                } else if (tmpAttr.type() == RotatedBbox) {
                    Log.i(TAG, "runAlgo: 单分类 type =RotatedBbox ${showAttribute(tmpAttr, 5)}")
//                    0=cx, 1=cy, 2=w, 3=h, 4=a, 5=score
                    result.x1 = (tmpAttr.data(0) - tmpAttr.data(2) / 2).toInt()
                    result.x2 = (tmpAttr.data(0) + tmpAttr.data(2) / 2).toInt()
                    result.y1 = (tmpAttr.data(1) - tmpAttr.data(3) / 2).toInt()
                    result.y2 = (tmpAttr.data(1) + tmpAttr.data(3) / 2).toInt()
                    result.width = tmpAttr.data(2)
                    result.height = tmpAttr.data(3)
                    result.centerX = (result.x1 + result.x2) / 2.0f
                    result.centerY = (result.y1 + result.y2) / 2.0f
                    result.score = tmpAttr.data(5)
                    result.slopeDegree = tmpAttr.data(4).toDouble()
                    result.subId = tmpSub--
                    if (result.label == 11) {
                        val result1 = Result()
                        result1.iskeyPoint = true
                        result1.label = 1101
                        result1.slopeDegree = if (result.width > result.height) {
                            -tmpAttr.data(4).toDouble()
                        } else getFixedDegree(90.0 - tmpAttr.data(4))
                        result1.slopArrow = Result.Arrow(
                                tmpAttr.data(0),
                                tmpAttr.data(1),
                                tmpAttr.data(0) + 50,
                                (tmpAttr.data(1) - 50.0 * Math.tan(Math.toRadians(result1.slopeDegree))).toFloat()
                        )
                        /*result.slopeDegree = (double) boxInfo.getAngle();
                        //修正为平面坐标系角度
                        result.slopeDegree = (double) boxInfo.getAngle();
                        //修正为平面坐标系角度*/

                        baseResults.add(result1)
                        Log.e(TAG, "识别到结果 单分类 type =RotatedBbox ${result} ${result1}")
                    } else if (result.label == 48) {
                        val result1 = Result()
                        result1.iskeyPoint = true
                        result1.subId = result.subId
                        result1.label = 1102
                        result1.x1 = result.x1
                        result1.x2 = result.x2
                        result1.y1 = result.y1
                        result1.y2 = result.y2
                        result1.slopeDegree = if (result.width > result.height) {
                            -tmpAttr.data(4).toDouble()
                        } else getFixedDegree(90.0 - tmpAttr.data(4))
                        result1.slopArrow = getFixedSlopArrow(
                                tmpAttr.data(0),
                                tmpAttr.data(1), result1.slopeDegree
                        )
                        baseResults.add(result1)
                        Log.i(
                                TAG,
                                "识别到结果 单分类 type =RotatedBbox subid=${result.subId} ${result} ${result1}"
                        )
                    } else if (result.label == 60) {
                        val result1 = Result()
                        result1.iskeyPoint = true
                        result1.subId = result.subId
                        result1.label = 6001
                        result1.x1 = result.x1
                        result1.x2 = result.x2
                        result1.y1 = result.y1
                        result1.y2 = result.y2
                        result1.slopeDegree = if (result.width > result.height) {
                            -tmpAttr.data(4).toDouble()
                        } else getFixedDegree(90.0 - tmpAttr.data(4))
                        result1.slopArrow = getFixedSlopArrow(
                                tmpAttr.data(0),
                                tmpAttr.data(1), result1.slopeDegree
                        )
                        baseResults.add(result1)
                        Log.i(
                                TAG,
                                "识别到结果 单分类 type =RotatedBbox subid=${result.subId} ${result} ${result1}"
                        )
                    }

                } else {
                    Log.e(TAG, "遇到了未加处理的单类型 ${tmpAttr.type()}")
                }


            }

            mairIdx++
        }


        val iterator = baseResults.iterator()
        while (iterator.hasNext()) {
            val result = iterator.next()
            //角钢塔头和角钢杆塔不处理
            if (result.label == 105 || result.label == 104) {
                Log.i(TAG,"移除识别结果:"+GsonUtil.getJsonString(result))
                iterator.remove()
            }
        }

        return baseResults
    }


    /**
     * 查找最长连续近似直线段
     * @param points 连续点位列表
     * @param threshold 直线拟合误差阈值
     * @return 最长线段的起始和结束索引（闭区间）
     */
    private fun findLongestStraightSegment(
            points: List<PointF>,
            threshold: Double
    ): Pair<Int, Int> {
        if (points.size < 2) return Pair(-1, -1)

        var maxLength = 0
        var bestStart = 0
        var bestEnd = 0

        // 检查所有可能的连续子序列
        for (start in 0 until points.size - 1) {
            for (end in start + 1 until points.size) {
                val segment = points.subList(start, end + 1)
                val sse = calculateLineFitError(segment)
                if (sse < threshold && (end - start) > maxLength) {
                    maxLength = end - start
                    bestStart = start
                    bestEnd = end
                }
            }
        }
        return if (maxLength >= 1) Pair(bestStart, bestEnd) else Pair(-1, -1)
    }

    /**
     * 计算点序列与最佳拟合直线的误差平方和(SSE)
     */
    private fun calculateLineFitError(points: List<PointF>): Double {
        val n = points.size
        if (n < 2) return Double.MAX_VALUE

        var sumX = 0.0
        var sumY = 0.0
        var sumXY = 0.0
        var sumX2 = 0.0

        points.forEach {
            sumX += it.x
            sumY += it.y
            sumXY += it.x * it.y
            sumX2 += it.x * it.x
        }

        // 最小二乘法拟合直线 y = mx + b
        val denominator = n * sumX2 - sumX * sumX
        if (denominator == 0.0) return Double.MAX_VALUE

        val m = (n * sumXY - sumX * sumY) / denominator
        val b = (sumY - m * sumX) / n

        // 计算误差平方和
        return points.sumOf { (it.y - (m * it.x + b)).let { err -> err * err } }
    }

    val OFFSET = 30
    fun getFixedSlopArrow(cx: Float, cy: Float, slopDegree: Double): Result.Arrow {
        if (Math.abs(Math.abs(slopDegree) - 90) < 15) {
            val xoffset = (OFFSET * 1.0 / tan(Math.toRadians(slopDegree))).toFloat()
            return if (cy > 60)
                Result.Arrow(
                        cx, cy,
                        cx + xoffset, cy - OFFSET
                ) else
                Result.Arrow(
                        cx - xoffset, cy + OFFSET,
                        cx, cy
                )
        } else {
            val yoffset = (OFFSET * tan(Math.toRadians(slopDegree))).toFloat()
            return Result.Arrow(
                    cx, cy,
                    cx + OFFSET, cy - yoffset
            )
        }
    }

    //把输入角度平移到【-180，180】区间
    fun getFixedDegree(angle: Double): Double {
        if (angle > 180) {
            return (angle - 360)
        } else if (angle < -180) {
            return (angle + 360)
        }
        return angle
    }

    //把输入角度换算到【0，180】区间
    fun getCompareDegree(angle: Double): Double {
        var tmp = angle;
        if (angle > 180) {
            tmp = (angle - 360)
        } else if (angle < -180) {
            tmp = (angle + 360)
        }
        if (tmp < 0) {
            return -tmp;
        }
        return tmp
    }


    fun showAttribute(attribute: Attribute, endIndex: Int): String {
        val stringBuilder = StringBuilder(" Attribute :");
        for (i in 0..endIndex) {
            stringBuilder.append("${attribute.data(i)} ")
        }
        return stringBuilder.toString()
    }

    /**
     * 该结果中在列表中是否存在相似的结果，并且score比较低，则移除掉该结果
     *
     * @param result  识别目标
     * @param results 识别列表
     * @return
     */
    fun isSameLowerResult(result: Result, results: List<Result>?): Boolean {
        if (results.isNullOrEmpty()) {
            return false
        }
        for (i in results.indices) {
            val result1 = results[i]
            if (result.label == result1.label && result.score < result1.score &&
                    abs(result.centerX - result1.centerX) < 5 && abs(result.centerY - result1.centerY) < 5
            ) {
                return true
            }
        }
        return false
    }

}
