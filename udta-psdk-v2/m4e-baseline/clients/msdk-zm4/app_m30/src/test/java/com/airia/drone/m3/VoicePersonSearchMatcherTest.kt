package com.airia.drone.m3
import org.junit.Test
import org.junit.Assert.*
class VoicePersonSearchMatcherTest {
 @Test fun routesAndBearings(){
  val cases=listOf(Triple("1号机器你前往东偏南20°跟踪人",1,110.0),Triple("3号机往西偏北15度跟踪人员",3,285.0),Triple("二号无人机东北方向跟随目标",2,45.0),Triple("3号机侦察东北方向的人",3,45.0),Triple("2号机北方两点钟跟踪人",2,60.0),Triple("１号机往北偏西十点五度追踪人",1,349.5),Triple("1号机237度方向跟踪人",1,237.0))
  for((text,id,heading)in cases){val r=VoicePersonSearchMatcher.parse(text)!!;assertNull(text,r.error);assertEquals(id,r.command!!.aircraft);assertEquals(heading,r.command!!.heading,.001);assertEquals(0,r.command!!.targetClass)}
 }
 @Test fun rejectsOrLeavesExistingIntent(){
  assertNull(VoicePersonSearchMatcher.parse("1号机前往东偏南20度拍摄箱子"));assertNull(VoicePersonSearchMatcher.parse("1号机跟踪人"))
  for(s in listOf("1号机和3号机往北跟踪人","11号机往北跟踪人","1号机往东南20度跟踪人","1号机往北跟踪箱子","1号机往北跟踪人并拍照","1号机不要往北跟踪人","1号机往北跟踪穿红衣服的人"))assertNotNull(s,VoicePersonSearchMatcher.parse(s)!!.error)
  assertTrue(VoicePersonSearchMatcher.parse("3号机停止跟踪")!!.command!!.stop)
 }
 @Test fun keepsSearchParameters(){val c=VoicePersonSearchMatcher.parse("三号机西南方向跟踪目标上限30米速度0.5米每秒")!!.command!!;assertEquals(30.0,c.limit,.001);assertEquals(.5,c.speed,.001)}
}
