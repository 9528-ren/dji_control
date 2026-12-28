const test=require('node:test'),assert=require('node:assert/strict'),create=require('../../wwwroot/m3/track-library.js');
function fixture(){
 const d={i:1,name:'2号机',mode:'ws',ws:{readyState:1},devOnline:true,viaRelay:true},pending={},sent=[];
 let rid=0,gets=0,caps=0,imported=true;
 const point={index:1,lat:30,lon:114,alt:100,h:0,gp:0,photo:0,yaw:0,gyaw:null,groll:null,dwell:0,speed:1};
 const record={id:'r',name:'motion',digest:'digest',executable:true,source_height_reference:'app_fused',point_count:1,points:[point]};
 const stat=Array(24).fill('0');Object.assign(stat,{2:'OK',3:'IDLE',10:'1',13:'2',16:'30',17:'114',22:'10'});stat.push('ALTMSL1','1','100','10','0','fused');
 const api=create({drones:()=>[null,d],rid:()=>++rid,pending:()=>pending,decode:s=>s,name:s=>s,setTimeout,clearTimeout,log:()=>{},reason:s=>s,checkIdle:()=>{},lock:()=>{},keep:()=>{},list:()=>{},
 readOnly:async(_,verb)=>{if(verb==='TRACK_CAPS'){caps++;return ['TRK','1','OK','rtk_absolute_track_v1','app_position_track_v1','track_actions_v5','motion_sequence_v1'];}return stat;},
 request:async(_,verb,args)=>{sent.push([verb,args]);return ['TRK','1','OK',verb==='PTE_RTK'?(imported?'IMPORTED':'SAVED'):'1'];},
 send:(_,line)=>{gets++;const id=line.split(',')[1];queueMicrotask(()=>{
  for(const reply of [['TRK',id,'GETOK','motion','1','0','1','abcdef12','0','ALTREF1','app_fused'],
   ['TRK',id,'PT','1','30','114','0','100','0','0','0','0','0','0','ACT1','0','1','1','0','0','0','0','0'],['TRK',id,'GETEND']]){
   const key='1:'+id,fn=pending[key];delete pending[key];if(fn)fn(reply);
  }
 });return true;}});
 return {api,record,sent,get gets(){return gets;},get caps(){return caps;},set imported(v){imported=v;}};
}
test('one capability query, one complete read-back, fingerprint bound execute',async()=>{
 const f=fixture();await f.api.transfer(f.record,1,{motionSequence:true});await f.api.execute(f.record,1,1,{motionSequence:true});
 assert.equal(f.caps,1);assert.equal(f.gets,1);assert.deepEqual(f.sent.at(-1),['EXEC','motion,1,1.0,MOTION_V1:abcdef12']);
});
test('expired saved receipt cannot skip verification or execute',async()=>{
 const f=fixture();await f.api.transfer(f.record,1,{motionSequence:true});f.api.state.receipts.values().next().value.verifiedAt-=16000;
 await assert.rejects(()=>f.api.execute(f.record,1,1,{motionSequence:true}),/过期/);assert.ok(!f.sent.some(x=>x[0]==='EXEC'));
});
test('missing IMPORTED cannot create a motion receipt',async()=>{
 const f=fixture();f.imported=false;await assert.rejects(()=>f.api.transfer(f.record,1,{motionSequence:true}),/IMPORTED/);
 await assert.rejects(()=>f.api.execute(f.record,1,1,{motionSequence:true}),/先把/);assert.equal(f.gets,0);
});

test('upload progress advances only after ACK and stops before the next point when cancelled',async()=>{
 const f=fixture(),seen=[];f.record.points.push({...f.record.points[0],index:2});f.record.point_count=2;let cancelled=false;
 await assert.rejects(()=>f.api.transfer(f.record,1,{motionSequence:true,validate:()=>{if(cancelled)throw Error('cancelled');},onProgress:p=>{seen.push(p);if(p.phase==='uploading'&&p.current===1)cancelled=true;}}),/cancelled/);
 assert.equal(f.sent.filter(x=>x[0]==='PTP_RTK').length,1);
 assert.ok(!f.sent.some(x=>x[0]==='PTE_RTK'||x[0]==='EXEC'));
 assert.ok(seen.some(p=>p.phase==='uploading'&&p.current===1&&p.total===2));
 assert.ok(!seen.some(p=>p.phase==='saved'));
});
