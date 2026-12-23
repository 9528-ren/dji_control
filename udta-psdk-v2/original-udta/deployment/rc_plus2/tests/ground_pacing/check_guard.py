"""Exercise the tested Java UI predicate and epoch/clock ordering with fake inputs."""
import subprocess,tempfile
from pathlib import Path
import sys
variant=sys.argv[1] if len(sys.argv)>1 else 'L'
assert variant in ('L','M','N','O','P')
src=Path(__file__).resolve().parents[4]/'output'/('ground_v12' if variant=='L' else 'ground_v13')/variant
ui=(src/'FieldVision.java').read_text()
sdk=(src/'MsdkRuntime.java').read_text()
guard=ui[ui.index('    private JSONObject lastTracked'):ui.index('    private long replayEpoch')]
clock=sdk[sdk.index('            // Clock samples'):sdk.index('            if(ingressBound!=Long.MIN_VALUE')]
program='''
import java.util.*;
import java.io.IOException;
class Check {
 static class JSONObject extends HashMap<String,Object> {
  boolean has(String k){return containsKey(k);}
  String optString(String k){return getOrDefault(k,"").toString();}
  long optLong(String k,long def){return ((Number)getOrDefault(k,def)).longValue();}
  long getLong(String k){return optLong(k,-1);}
  int getInt(String k){return (int)getLong(k);}
 }
 static class Reply {int status; Reply(int s,byte[] data){status=s;}}
 long bound=10,boundAt=1,ingressBound=10,ingressAt=1,minimumEpoch=2;
 int batchWidth=10,lastEpoch=2;
 boolean trackingWindow=false;
 void writeLog(String key,long seq){}
 long detail(String k,long seq){return seq;}
''' +guard+'''
 Reply clock(JSONObject d,int index,long now)throws java.io.IOException {
  long requestAt=6000000100L,served=6000000200L;
''' +clock+'''
  return new Reply(200,null);
 }
 static JSONObject frame(int seq){
  JSONObject f=new JSONObject();
  for(String k:"board_id track_id seed_seq seed_item".split(" "))f.put(k,k);
  f.put("selected_kind","person");f.put("state","tracking");f.put("locked",true);
  f.put("observation_link",1);f.put("selection_epoch",1);f.put("seq",seq);f.put("decoded_at_monotonic_ns",seq);
  f.put("ingress_ns",6000000120L);
  return f;
 }
 public static void main(String[] args)throws Exception{
  for(String k:"board_id track_id selection_epoch seed_seq seed_item selected_kind seq decoded_at_monotonic_ns".split(" ")){
   Check c=new Check();c.resumeFrom=frame(1);
   JSONObject f=frame(2);f.put(k,0);
   assert !c.allowReplayLock(f) && c.identityRejected;
   assert !c.allowReplayLock(frame(3));
  }
  Check c=new Check();c.resumeFrom=frame(1);
  JSONObject f=frame(2); f.remove("locked");
  assert !c.allowReplayLock(f) && !c.identityRejected;
  assert c.allowReplayLock(frame(3)) && c.resumeFrom==null;
  assert c.clock(frame(1),0,6200000000L).status==204;
  assert c.boundAt==6200000000L && !c.trackingWindow && c.lastEpoch==2;
  f=frame(2);f.put("selection_epoch",2);
  assert c.clock(f,1,6300000000L).status==200;
  assert c.clock(f,2,13000000000L).status==204;
  Check wide=new Check();wide.batchWidth=24;
  assert wide.clock(f,0,4000000001L).status==200;
  assert wide.boundAt==('''+('4000000001L' if variant=='P' else '1L')+''');
  assert wide.clock(f,17,6100000001L).status=='''+('200' if variant=='P' else '204')+''';
  assert wide.clock(f,18,10100000000L).status==204;
  Check narrow=new Check();
  assert narrow.clock(f,0,4000000001L).status==200 && narrow.boundAt==1L;
  Check x=new Check();
  x.lastTracked=frame(1);
  JSONObject changed=frame(2);changed.put("observation_link",2);
  changed.put("track_id","swapped");
  assert !x.allowReplayLock(changed) && x.identityRejected;
  Check y=new Check();
  y.lastTracked=frame(1);
  JSONObject same=frame(2);same.put("observation_link",2);
  same.put("state","unconfirmed");
  assert !y.allowReplayLock(same) && !y.identityRejected;
  same.put("state","tracking");
  assert y.allowReplayLock(same) && y.resumeFrom==null;
  System.out.println("Identity, missing box, epoch and stale-clock checks passed");
 }
}
'''
with tempfile.TemporaryDirectory() as tmp:
    p=Path(tmp)/'Check.java'
    p.write_text(program)
    subprocess.run([Path.home()/'Android/jdk17/bin/java','-ea',p],check=True)
