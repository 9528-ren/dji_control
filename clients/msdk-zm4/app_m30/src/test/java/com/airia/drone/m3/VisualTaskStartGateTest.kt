package com.airia.drone.m3
import org.junit.Assert.*
import org.junit.Test
class VisualTaskStartGateTest {
 @Test fun delayedCameraCallbacksCannotStartStoppedSupersededOrTimedOutTasks(){
  var now=1000L;val gate=VisualTaskStartGate{now};var launched=0
  val cancelled=gate.begin();gate.cancel();if(cancelled())launched++
  val old=gate.begin();val current=gate.begin();if(old())launched++
  assertTrue(current());now+=3501;if(current())launched++
  assertEquals(0,launched)
  val fresh=gate.begin();if(fresh())launched++;assertEquals(1,launched)
 }
}
