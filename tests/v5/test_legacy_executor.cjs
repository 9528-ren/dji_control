const test=require('node:test'),assert=require('node:assert/strict');
const factory=require('../../wwwroot/m3/uav-v5-executor.js');
const skill=(name,params={},id=1)=>({id,skill:name,target:{drone_ids:[3],scope:'explicit'},params});
const plan=(steps)=>({schema_version:'uav-decision-v5.1',status:'ready',request_id:'a'.repeat(32),selected_drone_ids:[3],steps});
const fields=({name='',run='',status='IDLE',lat=30,lon=114,yaw=0,flight=2}={})=>{
  const f=Array(27).fill('0');Object.assign(f,{0:'TRK',1:'1',2:'OK',3:status,4:name,10:'1',13:String(flight),16:String(lat),17:String(lon),19:String(yaw),22:'10',23:'10',26:run});
  return f.concat(['GIMBAL1','1','-15','0','0','10','ALTMSL1','1','100','10','0','fused']);
};
function fixture(options={}){
  let time=0,executed=false,polls=0,record,lastPoint;const sent=[],events=[],d={i:2,name:'3号机',mode:'ws',ws:{readyState:1},viaRelay:true,devOnline:true};
  const ctx={drones:()=>[null,null,d],targets:()=>[d],checkIdle:()=>{},monitored:()=>true,gap:()=>3,
    now:()=>time,sleep:async ms=>{time+=ms;},token:()=> 'b'.repeat(32),rid:()=>1,send:(_,s)=>{sent.push(s);return true;},name:s=>s,decode:s=>s,
    log:()=>{},event:async e=>events.push(e),select:async()=>{},
    read:async()=>{polls++;if(options.disconnect&&polls>1)d.ws={readyState:3};return options.stat?options.stat({executed,polls,record,lastPoint}):fields(executed?{name:record.name,run:'new-run',status:'DONE',lat:lastPoint.lat,lon:lastPoint.lon,yaw:lastPoint.yaw}:{});},
    request:async(_,verb,args)=>{sent.push(verb+':'+args);if(options.request)return options.request(verb,args);return ['TRK','1','ERROR:test'];},
    fetch:async(_,body)=>{const b=JSON.parse(body.body);lastPoint=b.points.at(-1);record={id:'r',name:b.name,points:b.points};return {ok:true,json:async()=>({track:record})};},
    library:{navigation:async()=>({lat:30,lon:114,alt:100,flight:2,fields:fields()}),
      appNavigation:(_,f)=>({lat:Number(f[16]),lon:Number(f[17]),alt:100}),
      transfer:async()=>{if(options.transferError)throw Error('missing IMPORTED');},
      execute:async()=>{executed=true;sent.push('EXEC');}},
  };
  return {api:factory(ctx),ctx,d,sent,events,get executed(){return executed;}};
}
test('relative movement follows current aircraft heading and preserves App height/gimbal',()=>{
  const api=factory({}),nav={lat:30,lon:114,alt:100,yaw:90,gimbal:{pitch:-25,yaw:10,roll:2}};
  const p=api.pointsForStep(skill('向前飞',{distance_m:5}),nav,1);
  assert.ok(p[1].lon>nav.lon);assert.ok(Math.abs(p[1].lat-nav.lat)<1e-10);
  assert.equal(p[1].alt,100);assert.equal(p[1].gp,-25);assert.equal(p[1].gyaw,10);
  const left=api.pointsForStep(skill('向左飞',{distance_m:5}),nav,1)[1];assert.ok(left.lat>nav.lat);
});
test('full and left turns retain directional intermediate actions',()=>{
  const api=factory({}),n={lat:30,lon:114,alt:100,yaw:350,gimbal:{pitch:0,yaw:0,roll:0}};
  assert.deepEqual(api.pointsForStep(skill('机头右转',{angle_deg:360}),n,1).map(p=>p.yaw),[80,170,260,350]);
  assert.deepEqual(api.pointsForStep(skill('机头左转',{angle_deg:180}),n,1).map(p=>p.yaw),[260,170]);
  for(const p of api.pointsForStep(skill('机头右转',{angle_deg:360}),n,1)){
    assert.equal(p.gyaw,null);assert.equal(p.groll,null);
  }
  assert.equal(api.pointsForStep(skill('转到东方',{heading_deg:90}),n,1)[0].gyaw,null);
});
test('new run DONE must be correlated with route name and actual position',async()=>{
  const f=fixture();assert.equal(await f.api.execute(plan([skill('向前飞',{distance_m:5})])),true);
  assert.ok(f.events.some(x=>x.stage==='step_done'));assert.equal(f.events.at(-1).stage,'completed');
  await assert.rejects(()=>f.api.execute(plan([skill('向前飞',{distance_m:5})])),/已执行/);
});
test('DONE without movement rejects and aborts; later skill is never sent',async()=>{
  const f=fixture({stat:({executed,record})=>fields(executed?{name:record.name,run:'new-run',status:'DONE'}:{})});
  await assert.rejects(()=>f.api.execute(plan([skill('向前飞',{distance_m:5}),skill('出发',{},2)])),/实际位置/);
  assert.ok(f.sent.some(s=>s.includes('ABORT')));assert.ok(!f.sent.some(s=>s.startsWith('VOICE_LATEST:DEPART')));
});
test('stale DONE cannot finish a new run',async()=>{
  const f=fixture({stat:()=>fields({run:'',status:'DONE'})});
  await assert.rejects(()=>f.api.execute(plan([skill('向前飞',{distance_m:5})])),/完成超时/);
});
test('failed import never sends EXEC',async()=>{
  const f=fixture({transferError:true});await assert.rejects(()=>f.api.execute(plan([skill('向前飞',{distance_m:5})])),/IMPORTED/);assert.equal(f.executed,false);
});
test('macro ignores old request ID, waits for matching completion',async()=>{
  let requests=0;const f=fixture({request:(_,args)=>{
    requests++;return ['TRK','1','OK','VOICE2','PREPARED',requests===1?'old':'b'.repeat(32),''];
  }});
  await f.api.execute(plan([skill('起飞')]));assert.equal(requests,2);
});
test('payload error prevents remaining steps',async()=>{
  const f=fixture();await assert.rejects(()=>f.api.execute(plan([skill('起飞'),skill('出发',{},2)])),/载荷拒绝/);
  assert.ok(!f.sent.some(s=>s.startsWith('VOICE_LATEST:DEPART')));
});
test('unknown skill, nonfinite number, extra parameter never reaches aircraft',()=>{
  const f=fixture();for(const s of [skill('拍摄'),skill('向前飞',{distance_m:NaN}),skill('向前飞',{distance_m:5,shell:'bad'})])assert.throws(()=>f.api.validate(plan([s])));
  assert.equal(f.sent.length,0);
});
test('swept path detects collision between endpoints',()=>{
  const api=factory({}),a={lat:30,lon:114,alt:100},b={...api.offset(a,10,0),alt:100},p={...api.offset(a,5,0),alt:100};
  assert.ok(api.segmentClearance(a,a,b,p)<.001);
});
test('cancellation guard is passed through upload and execution, so a late read cannot send EXEC',async()=>{
  const f=fixture();let transferGuard=false;
  f.ctx.library.transfer=async(_record,_index,options)=>{assert.equal(typeof options.validate,'function');options.validate();transferGuard=true;};
  f.ctx.library.execute=async(_record,_index,_speed,options)=>{f.api.cancel();options.validate();f.sent.push('EXEC');};
  await assert.rejects(()=>f.api.execute(plan([skill('向前飞',{distance_m:5})])),/已停止/);
  assert.equal(transferGuard,true);assert.ok(!f.sent.includes('EXEC'));
});
test('stop also cancels delegated formation generation/upload',async()=>{
  const f=fixture(),peer={...f.d,i:1,name:'2号机',ws:{readyState:1}};let release,cancelled=false;
  f.ctx.drones=()=>[null,peer,f.d];f.ctx.targets=()=>[peer,f.d];
  f.ctx.formation={state:{},request:async()=>new Promise(resolve=>{release=resolve;}),cancel:()=>{cancelled=true;release(false);}};
  const p=plan([{...skill('前后编队',{center_drone_id:2}),target:{drone_ids:[2,3],scope:'explicit'}}]);p.selected_drone_ids=[2,3];
  const running=f.api.execute(p);for(let i=0;i<5&&!release;i++)await new Promise(r=>setImmediate(r));
  assert.equal(typeof release,'function');f.api.cancel();await assert.rejects(()=>running,/未受理/);assert.equal(cancelled,true);
});

test('airborne PREPARE rejection explains the required stopped state',async()=>{
 const f=fixture({request:()=>['TRK','1','ERROR:ground']});
 await assert.rejects(()=>f.api.execute(plan([skill('准备')])),/地面停机.*已在空中/);
});
