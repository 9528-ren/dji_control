const test=require('node:test'),assert=require('node:assert/strict'),factory=require('../../wwwroot/m3/uav-v5-executor.js');
const step=(skill,params,id)=>({id,skill,params,target:{drone_ids:[2],scope:'explicit'}});
const steps=[step('向前飞',{distance_m:10},1),step('向右飞',{distance_m:4},2)];
const plan=(ss=steps)=>({schema_version:'uav-decision-v5.1',status:'ready',request_id:'1'.repeat(32),selected_drone_ids:[2],steps:ss});
function fields({name='',run='',status='IDLE',lat=30,lon=114,yaw=0,completed=3,total=3,motion=true}={}){
 const f=Array(27).fill('0');Object.assign(f,{0:'TRK',1:'1',2:'OK',3:status,4:name,10:'1',13:'2',16:String(lat),17:String(lon),19:String(yaw),22:'10',23:'10',26:run});
 if(motion)f.push('MOTION1','1',String(completed),String(total));return f;
}
function fixture(options={}){
 let time=0,record,executed=false,transfers=0,execs=0,reads=0;const sent=[],events=[];
 const d={i:1,name:'2号机',mode:'ws',ws:{readyState:1},devOnline:true,viaRelay:true};
 const initial=fields({motion:false});
 const ctx={drones:()=>[null,d],targets:()=>[d],checkIdle:()=>{},monitored:()=>true,gap:()=>3,now:()=>time,
 sleep:async ms=>{time+=ms;},token:()=>'',rid:()=>1,send:(_,s)=>{sent.push(s);return true;},decode:s=>s,name:s=>s,log:()=>{},
 event:async e=>{events.push(e);},select:async()=>{},
 read:async(_,verb)=>{
  if(verb==='TRACK_CAPS')return ['TRK','1','OK','motion_sequence_v1'];reads++;
  if(!executed)return initial;
  const last=record.points.at(-1);return fields({name:record.name,run:'new',status:'DONE',lat:options.noMove?30:last.lat,lon:options.noMove?114:last.lon,
   yaw:last.yaw,completed:options.incomplete?1:record.points.length,total:record.points.length,motion:!options.missingProgress});
 },
 fetch:async(_url,req)=>{const b=JSON.parse(req.body);record={...b,id:'record',digest:'digest',source_height_reference:'app_fused'};return {ok:true,json:async()=>({track:record})};},
 library:{motionSequenceVersion:1,navigation:async()=>({lat:30,lon:114,alt:100,flight:2,fields:initial}),
  appNavigation:(_,f)=>({lat:Number(f[16]),lon:Number(f[17]),alt:100}),
  transfer:async(_r,_i,opts)=>{assert.equal(opts.motionSequence,true);opts.validate();transfers++;if(options.importFail)throw Error('missing IMPORTED');},
  execute:async(_r,_i,_speed,opts)=>{assert.equal(opts.motionSequence,true);opts.validate();if(options.beforeExec)options.beforeExec(api,opts);executed=true;execs++;}
 }};
 const api=factory(ctx);return {api,ctx,events,sent,get record(){return record;},get transfers(){return transfers;},get execs(){return execs;}};
}
test('forward 10m and right 4m batch into one import and one execute; no gimbal required',async()=>{
 const f=fixture();assert.equal(await f.api.execute(plan()),true);assert.equal(f.transfers,1);assert.equal(f.execs,1);
 assert.equal(f.record.points.length,3);assert.ok(f.record.points[2].lon>f.record.points[1].lon);
 assert.equal(f.record.points[2].lat,f.record.points[1].lat);
 for(const p of f.record.points){assert.equal(p.yaw,0);assert.equal(p.dwell,0);assert.equal(p.gyaw,null);assert.equal(p.groll,null);assert.equal(p.alt,100);}
});
test('explicit turns change the frame of subsequent relative movement and keep full revolutions',()=>{
 const api=factory({}),n={lat:30,lon:114,alt:100,yaw:0};
 const c=api.compileMotion([step('机头右转',{angle_deg:360},1),step('机头左转',{angle_deg:90},2),step('向前飞',{distance_m:5},3)],n,1);
 assert.deepEqual(c.points.slice(1,5).map(p=>p.yaw),[90,180,270,0]);
 assert.ok(c.points.at(-1).lon<n.lon);assert.ok(Math.abs(c.points.at(-1).lat-n.lat)<1e-10);
});
test('DONE without actual displacement still aborts',async()=>{
 const f=fixture({noMove:true});await assert.rejects(()=>f.api.execute(plan()),/实际位置/);assert.ok(f.sent.some(x=>x.includes('ABORT')));
});
test('DONE must confirm every onboard point',async()=>{
 const f=fixture({incomplete:true});await assert.rejects(()=>f.api.execute(plan()),/未完整完成/);
});
test('missing new protocol progress cannot silently use old DONE',async()=>{
 const f=fixture({missingProgress:true});await assert.rejects(()=>f.api.execute(plan()),/进度回执无效/);
});
test('failed import never executes',async()=>{
 const f=fixture({importFail:true});await assert.rejects(()=>f.api.execute(plan()),/IMPORTED/);assert.equal(f.execs,0);
});
test('cancellation during transfer prevents subsequent execute',async()=>{
 const f=fixture();f.ctx.library.transfer=async(_r,_i,opts)=>{f.api.cancel();opts.validate();};
 await assert.rejects(()=>f.api.execute(plan()),/已停止/);assert.equal(f.execs,0);
});

test('progress reports native counts and confirms the final action only after final pose validation',async()=>{
 const f=fixture({noMove:true}),seen=[];f.api.setProgressSink(p=>seen.push(p));
 await assert.rejects(()=>f.api.execute(plan()),/实际位置/);
 assert.equal(seen.at(-1).phase,'failed');
 assert.ok(seen.every(p=>p.completedSteps<p.totalSteps));
});
test('upload and readback counters are observable without waiting for audit HTTP',async()=>{
 const f=fixture(),seen=[];f.api.setProgressSink(p=>seen.push(p));
 f.ctx.library.transfer=async(_r,_i,o)=>{o.onProgress({phase:'uploading',current:1,total:3,label:'上传1/3'});o.validate();o.onProgress({phase:'verifying',current:3,total:3,label:'读回3/3'});};
 await f.api.execute(plan());
 assert.ok(seen.some(p=>p.phase==='uploading'&&p.current===1&&p.total===3));
 assert.ok(seen.some(p=>p.phase==='verifying'&&p.current===3));
 assert.equal(seen.at(-1).phase,'completed');assert.equal(seen.at(-1).completedSteps,2);
});
