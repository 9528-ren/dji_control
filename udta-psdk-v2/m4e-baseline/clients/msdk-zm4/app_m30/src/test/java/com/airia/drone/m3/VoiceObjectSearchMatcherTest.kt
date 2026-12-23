package com.airia.drone.m3
import org.junit.Test
import org.junit.Assert.*
class VoiceObjectSearchMatcherTest {
 @Test fun bearingAndClass(){
  val tests=listOf(Triple("1号机器你前往东偏南20°拍摄箱子",110.0,28),Triple("三号机向西偏北十五度寻找猫",285.0,15),Triple("２号机航向２３７度搜索人",237.0,0),Triple("四号机南偏西30度搜索汽车",210.0,2),Triple("一号机北偏西10度搜索行李箱",350.0,28))
  for((s,h,k)in tests){val r=VoiceObjectSearchMatcher.parse(s)!!;assertNull(r.error);assertEquals(h,r.command!!.heading,0.001);assertEquals(k,r.command!!.targetClass)}
 }
 @Test fun noMisdispatch(){
  assertNull(VoiceObjectSearchMatcher.parse("1号机拍箱子"))
  for(s in listOf("1号机东南20度搜索箱子","1号机东偏南-20度搜索箱子","1号机东偏西20度搜索箱子","1号机和3号机向北搜索人","11号机往北搜索箱子","1号机不要往北搜索箱子","1号机往北搜索普通纸板盒"))assertNotNull(s,VoiceObjectSearchMatcher.parse(s)!!.error)
  assertTrue(VoiceObjectSearchMatcher.parse("三号机停止搜索")!!.command!!.stop)
 }
 @Test fun allConfiguredClassNames(){
  val labels=listOf("人","自行车","汽车","摩托车","飞机","公交车","火车","卡车","船","红绿灯","消防栓","停车标志","停车计时器","长椅","鸟","猫","狗","马","羊","牛","大象","熊","斑马","长颈鹿","背包","雨伞","手提包","领带","行李箱","飞盘","滑雪板","单板滑雪板","球","风筝","棒球棒","棒球手套","滑板","冲浪板","网球拍","瓶子","酒杯","杯子","叉子","刀","勺子","碗","香蕉","苹果","三明治","橙子","西兰花","胡萝卜","热狗","披萨","甜甜圈","蛋糕","椅子","沙发","盆栽","床","餐桌","马桶","电视","笔记本电脑","鼠标","遥控器","键盘","手机","微波炉","烤箱","烤面包机","水槽","冰箱","书","钟","花瓶","剪刀","泰迪熊","吹风机","牙刷")
  for((id,label)in labels.withIndex())assertEquals(label,id,VoiceObjectSearchMatcher.parse("1号机往北搜索"+label)!!.command!!.targetClass)
 }
}
