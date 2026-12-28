(function(root,factory){
  if(typeof module==='object'&&module.exports){module.exports=factory;return;}
  const api=factory({
    drones:()=>drones,targets:()=>targetDrones(),library:root.m3TrackLibrary,formation:root.m3FormationRuntime,
    read:(...a)=>trkReadOnly(...a),request:(...a)=>chReq(...a),send:(...a)=>send(...a),
    rid:d=>nextRid(d),token:()=>randToken(),name:s=>encName(s),decode:s=>decName(s),
    checkIdle:()=>pointRouteCheckIdle(),fetch:(...a)=>fetch(...a),now:()=>Date.now(),
    sleep:ms=>new Promise(r=>setTimeout(r,ms)),gap:()=>Math.max(3,safetyThreshold()),
    monitored:()=>$('safetyEn').checked,log:(s,bad=false)=>{log(bad?'er':'sy',s);},
    select:async(record,index)=>{$('libraryExecutor').value=String(index);await root.m3TrackLibrary.refresh(record.id);}
  });
  root.m3V5Executor=api;
})(globalThis,function(ctx){
  'use strict';
  const skills=['云台回中','云台上仰','云台下俯','起飞','准备','出列','出发','返航','前后编队','上下编队','回原点',
    '转到北方','转到南方','转到西方','转到东方','转到东北','转到东南','转到西北','转到西南','向前飞','向后飞','向左飞','向右飞','机头左转','机头右转'];
  const headings={'转到北方':0,'转到南方':180,'转到西方':270,'转到东方':90,'转到东北':45,'转到东南':135,'转到西北':315,'转到西南':225};
  const moves={'向前飞':0,'向后飞':180,'向左飞':-90,'向右飞':90};
  const macros={'起飞':'PREPARE','准备':'PREPARE','出列':'ASCEND','出发':'DEPART','前后编队':'FORM_FRONT','上下编队':'FORM_VERTICAL','回原点':'FORM_ORIGIN'};
  const terminal={PREPARE:['PREPARED'],ASCEND:['READY','ASCENDED'],DEPART:['COMPLETE','DONE'],FORM_FRONT:['COMPLETE','DONE'],FORM_VERTICAL:['COMPLETE','DONE'],FORM_ORIGIN:['COMPLETE','DONE']};
  const norm=x=>((x%360)+360)%360,angle=(a,b)=>((a-b+540)%360)-180;
  const state={running:false,cancelled:false,used:new Set(),active:[],plan:null,formation:false};
  let eventSink=null,progressSink=null;
  let confirmedSteps=new Set();
  function progress(update){
    if(state.cancelled&&!['stopping','cancelled','failed'].includes(update.phase))return;
    const previous=state.progress||{};
    state.progress={...previous,taskId:state.plan?.request_id||previous.taskId,
      totalSteps:state.plan?.steps.length??previous.totalSteps??0,completedSteps:confirmedSteps.size,
      phase:previous.phase||'starting',...update};
    try{progressSink?.({...state.progress});}catch(e){ctx.log?.('任务进度显示失败：'+e.message,true);}
  }
  function stepConfirmed(step){confirmedSteps.add(step.id);progress({});}
  function transferProgress(d){return update=>progress({...update,aircraft:d.name});}
  const fail=s=>{throw Error(s);};
  const numeric=x=>typeof x==='number'&&Number.isFinite(x);
  const signature=a=>a.map(d=>d.i+1).sort((a,b)=>a-b).join(',');
  function validate(plan){
    if(plan?.schema_version!=='uav-decision-v5.1'||plan.status!=='ready'||!/^[a-f0-9]{32}$/.test(plan.request_id)||
       !Array.isArray(plan.steps)||!plan.steps.length||plan.steps.length>200||!Array.isArray(plan.selected_drone_ids))fail('决策JSON格式无效');
    for(const [i,s] of plan.steps.entries()){
      if(s.id!==i+1||!skills.includes(s.skill)||!Array.isArray(s.target?.drone_ids)||!s.target.drone_ids.length||
         s.target.drone_ids.some(n=>!Number.isInteger(n)||n<1||n>4)||new Set(s.target.drone_ids).size!==s.target.drone_ids.length||
         !s.params||typeof s.params!=='object')fail('决策步骤或机号无效');
      const p=s.params,keys=Object.keys(p);
      if(Object.hasOwn(moves,s.skill)){if(keys.join()!=='distance_m'||!numeric(p.distance_m)||p.distance_m<=0||p.distance_m>100)fail('距离参数无效');}
      else if(s.skill==='机头左转'||s.skill==='机头右转'){if(keys.join()!=='angle_deg'||!numeric(p.angle_deg)||p.angle_deg<=0||p.angle_deg>360)fail('角度参数无效');}
      else if(Object.hasOwn(headings,s.skill)){if(keys.join()!=='heading_deg'||p.heading_deg!==headings[s.skill])fail('绝对朝向无效');}
      else if(['前后编队','上下编队'].includes(s.skill)&&keys.length){if(keys.join()!=='center_drone_id'||!s.target.drone_ids.includes(p.center_drone_id))fail('编队中心机无效');}
      else if(keys.length)fail('技能包含额外参数');
    }
    return plan;
  }
  function offset(origin,distance,heading){
    const r=Math.PI/180,R=6378137;
    if(Math.abs(origin.lat)>85)fail('当前纬度不适合本地平面位移');
    return {lat:origin.lat+distance*Math.cos(heading*r)/R/r,
      lon:origin.lon+distance*Math.sin(heading*r)/(R*Math.cos(origin.lat*r))/r};
  }
  function project(origin,p){const r=Math.PI/180,R=6378137;return [(p.lon-origin.lon)*r*R*Math.cos(origin.lat*r),(p.lat-origin.lat)*r*R,p.alt-origin.alt];}
  function separation(a,b){return Math.hypot(...project(a,b));}
  function segmentClearance(origin,a,b,p){
    const A=project(origin,a),B=project(origin,b),P=project(origin,p),v=B.map((x,i)=>x-A[i]);
    const t=Math.max(0,Math.min(1,P.reduce((s,x,i)=>s+(x-A[i])*v[i],0)/(v.reduce((s,x)=>s+x*x,0)||1)));
    return Math.hypot(...P.map((x,i)=>x-A[i]-t*v[i]));
  }
  function pointsForStep(step,nav,speed){
    const preserveGimbal=Object.hasOwn(moves,step.skill);
    const point=(pos,yaw)=>({lat:pos.lat,lon:pos.lon,alt:nav.alt,gp:nav.gimbal.pitch,photo:0,yaw:norm(yaw),
      gyaw:preserveGimbal?nav.gimbal.yaw:null,groll:preserveGimbal?nav.gimbal.roll:null,dwell:.4,speed});
    if(Object.hasOwn(moves,step.skill))return [point(nav,nav.yaw),point(offset(nav,step.params.distance_m,nav.yaw+moves[step.skill]),nav.yaw)];
    if(Object.hasOwn(headings,step.skill))return [point(nav,headings[step.skill])];
    if(step.skill==='机头左转'||step.skill==='机头右转'){
      const delta=step.params.angle_deg*(step.skill==='机头左转'?-1:1),count=Math.ceil(Math.abs(delta)/90);
      return Array.from({length:count},(_,i)=>point(nav,nav.yaw+delta*(i+1)/count));
    }
    fail('此技能不是航点动作');
  }
  function connected(d){return d?.mode==='ws'&&d.ws?.readyState===1&&(!d.viaRelay||d.devOnline);}
  function ok(reply,d,label){if(!reply)fail(d.name+' '+label+'回执超时/未连接，结果未确认');if(reply[2]!=='OK'){
      if(label==='PREPARE'&&reply.slice(2).join(',').includes('ERROR:ground'))fail(d.name+' 准备/起飞要求地面停机；载荷当前状态不符合。已在空中请直接下发位移或画圆等动作。');
      fail(d.name+' '+label+'载荷拒绝：'+reply.slice(2).join(','));
    }return reply;}
  async function stat(d){return ok(await ctx.read(d,'STAT','',5000),d,'状态查询');}
  function gimbal(f){
    const i=f.indexOf('GIMBAL1'),g=i<0?[]:f.slice(i+1,i+6).map(x=>x===''?NaN:Number(x));
    if(g.length!==5||!g.every(Number.isFinite)||g[0]!==1||g[4]<0||g[4]>2500)fail('云台实际姿态缺失或过期');
    return {pitch:g[1],roll:g[2],yaw:angle(g[3],0)};
  }
  async function nav(d,needGimbal=true){
    const n=await ctx.library.navigation(d,'app_fused');
    if(n.flight!==2)fail(d.name+' 未确认在空中；请先起飞');
    if(n.fields[19]===''||!Number.isFinite(Number(n.fields[19]))||!Number.isFinite(Number(n.fields[23]))||Number(n.fields[23])<0||Number(n.fields[23])>2500)fail(d.name+'机头姿态缺失或过期');
    return {...n,yaw:norm(Number(n.fields[19])),gimbal:needGimbal?gimbal(n.fields):null};
  }
  async function event(plan,stage,message){const body={request_id:plan.request_id,stage,message:message.slice(0,600)};if(eventSink)await eventSink(body);else await ctx.event?.(body);ctx.log(message,['failed','cancelled'].includes(stage));}
  function cancel(){
    if(!state.running)return false;if(state.cancelled)return true;state.cancelled=true;
    progress({phase:'stopping',label:'已请求中止，等待载荷确认；不再推进后续动作',current:null,total:null});
    if(state.formation){try{ctx.formation.cancel();}catch{}}
    for(const d of state.active){try{ctx.send(d,'TRK,'+ctx.rid(d)+',ABORT');ctx.send(d,'TRK,'+ctx.rid(d)+',VOICE_LATEST,STOP,'+ctx.token());}catch{}}
    return true;
  }
  async function macro(d,action,guard){
    const id=ctx.token(),role=['DEPART','FORM_FRONT','FORM_VERTICAL','FORM_ORIGIN'].includes(action)?','+(d.i+1):'';
    progress({phase:'executing',label:d.name+' 正在执行'+action,current:null,total:null});
    let f=await ctx.request(d,'VOICE_LATEST',action+','+id+role),end=ctx.now()+(action==='PREPARE'?120000:90000);
    while(ctx.now()<end){
      guard();ok(f,d,action);progress({phase:'executing',label:d.name+' '+action+'：'+(f[4]||'等待回执'),current:null,total:null});
      if(f[3]==='VOICE2'&&f[5]===id){
        if(terminal[action].includes(f[4]))return;
        if(['FAILED','ERROR','STOPPED','HELD'].includes(f[4]))fail(d.name+' '+(f[6]||f[4]));
      }
      await ctx.sleep(750);guard();f=await ctx.request(d,'VOICE_LATEST','STATUS');
    }
    fail(d.name+' '+action+'完成回执超时');
  }
  async function gimbalStep(d,skill,guard){
    const before=gimbal(await stat(d)),command={'云台回中':'RECENTER','云台上仰':'PITCH_UP','云台下俯':'PITCH_DOWN'}[skill];
    guard();if(!ctx.send(d,command))fail(d.name+' 云台指令未发出');
    let previous=null,stable=0;
    for(const end=ctx.now()+20000;ctx.now()<end;){
      await ctx.sleep(600);guard();const f=await stat(d),g=gimbal(f);
      const arrived=skill==='云台回中'?Math.abs(g.pitch)<=2:skill==='云台上仰'?g.pitch>before.pitch+.5:g.pitch<before.pitch-.5;
      stable=arrived&&previous&&Math.abs(g.pitch-previous.pitch)<.3&&Math.abs(angle(g.yaw,previous.yaw))<.5?stable+1:0;
      if(stable>=3)return;previous=g;
    }
    fail(d.name+' 云台姿态未确认变化/到位，可能达到限位或指令未执行');
  }
  async function home(d,guard){
    const first=await stat(d);if(Number(first[13])!==2)fail(d.name+' 未确认在空中，不能执行返航');
    guard();if(!ctx.send(d,'GO_HOME'))fail(d.name+' 返航指令未发出');
    let stable=0;
    for(const end=ctx.now()+300000;ctx.now()<end;){await ctx.sleep(1000);guard();const f=await stat(d);stable=f[10]==='1'&&f[13]==='0'?stable+1:0;if(stable>=3)return;}
    fail(d.name+' 返航落地未获确认');
  }
  async function clearPath(d,points,fleet,guard){
    for(const other of fleet.filter(x=>x!==d)){
      guard();const peer=await nav(other,false);
      for(let i=0;i<points.length;i++)if(segmentClearance(points[0],points[Math.max(0,i-1)],points[i],peer)<ctx.gap())fail(d.name+'规划航段距'+other.name+'小于'+ctx.gap()+'m，未执行');
    }
  }
  async function trackStep(plan,step,d,speed,guard,participants){
    const start=await nav(d),points=pointsForStep(step,start,speed);
    await clearPath(d,points,participants,guard);guard();
    const name='v5_'+plan.request_id.slice(0,8)+'_'+step.id+'_'+(d.i+1);
    const response=await ctx.fetch('/api/tracks',{method:'POST',credentials:'same-origin',headers:{'Content-Type':'application/json'},
      body:JSON.stringify({kind:'app_points',name,source_aircraft:d.i+1,points})});
    const data=await response.json();if(!response.ok||!data.track)fail(data.detail||'服务器保存动作航迹失败');
    await ctx.select(data.track,d.i);guard();await ctx.library.transfer(data.track,d.i,{validate:guard,onProgress:transferProgress(d)});guard();
    const fresh=await nav(d);if(separation(start,fresh)>.6||Math.abs(angle(start.yaw,fresh.yaw))>5)fail(d.name+' 写入期间位置或机头改变，请重新生成');
    await clearPath(d,points,participants,guard);guard();
    const oldRun=fresh.fields[26];await event(plan,'step_start',d.name+' 航迹'+name+'已IMPORTED并逐点读回；即将执行，速度'+speed+'m/s');guard();await ctx.library.execute(data.track,d.i,speed,{validate:guard,onProgress:transferProgress(d)});
    let yaw=fresh.yaw,rotation=0,seenRun=null;
    const end=ctx.now()+Math.max(90000,(step.params.distance_m||0)/speed*2000+60000);
    for(;ctx.now()<end;){
      await ctx.sleep(400);guard();const f=await stat(d),currentYaw=Number(f[19]);
      if(Number.isFinite(currentYaw)&&Number(f[23])<=2500){rotation+=angle(currentYaw,yaw);yaw=currentYaw;}
      if(!f[26]||f[26]===oldRun)continue;
      if(ctx.decode(f[4])!==name)fail(d.name+' 已切换到其他航迹');
      if(seenRun&&seenRun!==f[26])fail(d.name+' 航迹运行编号已改变');seenRun=f[26];
      if(['ERR','ERROR','ABORT','IDLE','FAILED'].includes(f[3]))fail(d.name+' 航迹失败：'+f[8]);
      if(f[3]!=='DONE')continue;
      if(f[10]!=='1'||f[13]!=='2'||f[19]===''||!Number.isFinite(currentYaw)||!Number.isFinite(Number(f[23]))||Number(f[23])<0||Number(f[23])>2500)fail(d.name+' 回报DONE，但飞行/机头遥测缺失或过期');
      const actual=ctx.library.appNavigation(d,f,'app_fused',true),last=points.at(-1),tol=step.params.distance_m?Math.min(.8,step.params.distance_m*.2):.8;
      if(separation(actual,last)>tol||Math.abs(angle(currentYaw,last.yaw))>5)fail(d.name+'回报DONE，但实际位置/机头未到位');
      if(step.skill==='机头左转'||step.skill==='机头右转'){
        const expected=step.params.angle_deg*(step.skill==='机头左转'?-1:1);
        if(Math.abs(rotation-expected)>Math.max(8,step.params.angle_deg*.1))fail(d.name+' 回报DONE，但未观测到要求的完整相对转角');
      }
      await event(plan,'step_done',d.name+' 航迹'+name+'完成，run_id='+seenRun+'，位置/机头已核对');return;
    }
    fail(d.name+' 航迹完成超时，未确认实际完成');
  }
  function isMotion(step){return Object.hasOwn(moves,step.skill)||Object.hasOwn(headings,step.skill)||step.skill==='机头左转'||step.skill==='机头右转';}
  function compileMotion(steps,start,speed){
    let pos={lat:start.lat,lon:start.lon},yaw=start.yaw,distance=0,rotation=0;
    const point=()=>({lat:pos.lat,lon:pos.lon,alt:start.alt,gp:0,photo:0,yaw:norm(yaw),gyaw:null,groll:null,dwell:0,speed});
    const points=[point()],mapping=[];
    for(const step of steps){
      if(Object.hasOwn(moves,step.skill)){
        const amount=step.params.distance_m;pos=offset(pos,amount,yaw+moves[step.skill]);distance+=amount;points.push(point());
      }else if(Object.hasOwn(headings,step.skill)){
        rotation+=Math.abs(angle(headings[step.skill],yaw));yaw=headings[step.skill];points.push(point());
      }else if(step.skill==='机头左转'||step.skill==='机头右转'){
        const delta=step.params.angle_deg*(step.skill==='机头左转'?-1:1),count=Math.ceil(Math.abs(delta)/90),before=yaw;
        rotation+=Math.abs(delta);
        for(let i=1;i<=count;i++){yaw=before+delta*i/count;points.push(point());}
      }else fail('连续动作包含非位移/机头技能');
      mapping.push({step,point:points.length});
    }
    if(points.length>200)fail('连续动作超过200个航点，请拆分任务');
    return {points,mapping,distance,rotation};
  }
  async function motionSequence(plan,steps,d,speed,guard,participants){
    progress({phase:'checking',label:d.name+' 正在核对位置与机头',current:null,total:null});
    const begin=ctx.now();guard();const start=await nav(d,false),compiled=compileMotion(steps,start,speed),{points,mapping}=compiled;
    await clearPath(d,points,participants,guard);guard();
    const name='v5q_'+plan.request_id.slice(0,8)+'_'+steps[0].id+'_'+(d.i+1);
    const response=await ctx.fetch('/api/tracks',{method:'POST',credentials:'same-origin',headers:{'Content-Type':'application/json'},
      body:JSON.stringify({kind:'app_points',name,source_aircraft:d.i+1,points})});
    const data=await response.json();if(!response.ok||!data.track)fail(data.detail||'连续动作航迹保存失败');
    await ctx.select(data.track,d.i);guard();
    await ctx.library.transfer(data.track,d.i,{validate:guard,motionSequence:true,onProgress:transferProgress(d)});guard();
    const fresh=await nav(d,false);
    if(separation(start,fresh)>.6||Math.abs(angle(start.yaw,fresh.yaw))>5)fail(d.name+' 写入期间位置或机头改变，请重新生成');
    await clearPath(d,points,participants,guard);guard();
    const oldRun=fresh.fields[26],uploaded=ctx.now();
    await event(plan,'step_start',d.name+' 连续'+steps.length+'步已一次IMPORTED并读回校验；准备耗时'+(uploaded-begin)+'ms；即将执行 '+name);
    guard();await ctx.library.execute(data.track,d.i,speed,{validate:guard,motionSequence:true,onProgress:transferProgress(d)});
    const accepted=ctx.now();let seenRun=null,completed=0,reported=0;
    const end=ctx.now()+60000+compiled.distance/speed*3000+compiled.rotation/10*1000+points.length*500;
    for(;ctx.now()<end;){
      await ctx.sleep(200);guard();const f=await stat(d);
      if(!f[26]||f[26]===oldRun)continue;
      if(ctx.decode(f[4])!==name)fail(d.name+' 已切换到其他航迹');
      if(seenRun&&seenRun!==f[26])fail(d.name+' 航迹运行编号已改变');seenRun=f[26];
      if(['ERR','ERROR','ABORT','IDLE','FAILED'].includes(f[3]))fail(d.name+' 连续动作失败：'+f[8]+'（第'+f[5]+'/'+f[6]+'点）');
      const at=f.indexOf('MOTION1'),nativeProgress=f.slice(at+1,at+4).map(Number);
      if(at<0||nativeProgress.length!==3||nativeProgress[0]!==1||!Number.isInteger(nativeProgress[1])||nativeProgress[1]<completed||nativeProgress[1]>points.length||nativeProgress[2]!==points.length)fail(d.name+' 连续动作进度回执无效');
      completed=nativeProgress[1];
      progress({phase:'executing',label:d.name+' 载荷已完成'+completed+'/'+points.length+'个航点'+(completed===points.length?'，正在核对终点':''),current:completed,total:points.length});
      // Progress records do not block the already-running onboard sequence.
      while(reported<mapping.length-1&&mapping[reported].point<=completed){
        const s=mapping[reported++].step;stepConfirmed(s);
        void event(plan,'step_done','第'+s.id+'步 '+s.skill+'完成；载荷确认'+completed+'/'+points.length+'点，run_id='+seenRun)
          .catch(e=>ctx.log('步骤日志暂未保存：'+e.message,true));
      }
      if(f[3]!=='DONE')continue;
      if(completed!==points.length)fail(d.name+' 回报DONE但连续动作未完整完成');
      if(f[10]!=='1'||f[13]!=='2'||f[19]===''||!Number.isFinite(Number(f[19]))||f[23]===''||!Number.isFinite(Number(f[23]))||Number(f[23])<0||Number(f[23])>2500)fail(d.name+' DONE回执的飞行/机头遥测无效');
      const actual=ctx.library.appNavigation(d,f,'app_fused',true),last=points.at(-1),lastStep=steps.at(-1);
      const tol=lastStep.params.distance_m?Math.min(.8,lastStep.params.distance_m*.2):.8;
      if(separation(actual,last)>tol||Math.abs(angle(Number(f[19]),last.yaw))>5)fail(d.name+'回报DONE，但实际位置/机头未到位');
      while(reported<mapping.length){const s=mapping[reported++].step;stepConfirmed(s);}
      await event(plan,'step_done',d.name+' 连续动作完成；准备'+(uploaded-begin)+'ms，下发确认'+(accepted-uploaded)+'ms，执行/回读'+(ctx.now()-accepted)+'ms，run_id='+seenRun);
      return;
    }
    fail(d.name+' 连续动作完成超时，未确认实际完成');
  }

  async function formation(step,guard){
    const selected=signature(ctx.targets()),expected=[...step.target.drone_ids].sort((a,b)=>a-b).join(',');
    if(selected!==expected)fail('编队参与机与当前勾选机不一致，请重新选择并生成');
    guard();const ok=await ctx.formation.request({center:step.params.center_drone_id-1,shape:step.skill==='前后编队'?'前后队形':'上下队形'},null,true);
    if(!ok)fail('编队未受理，详见队形状态栏');
    const id=ctx.formation.state.active?.archive_id;if(!id)fail('编队缺少执行存档');
    for(const end=ctx.now()+300000;ctx.now()<end;){
      await ctx.sleep(1000);guard();const r=await ctx.fetch('/api/formation-runs/'+id,{credentials:'same-origin',cache:'no-store'});
      if(!r.ok)fail('编队状态读取失败');const data=await r.json();if(data.status==='completed')return;
      if(['failed','timeout','unconfirmed','demo'].includes(data.status))fail('编队未确认完成：'+data.detail);
    }
    fail('编队完成超时');
  }
  async function execute(plan,{speed=1}={}){
    validate(plan);if(state.running)fail('已有v5任务正在执行');if(state.used.has(plan.request_id))fail('此计划已执行或尝试执行，请重新生成');
    if(!numeric(speed)||speed<.3||speed>3)fail('速度应为0.3～3m/s');
    ctx.checkIdle();
    const selected=signature(ctx.targets());if(selected!==[...plan.selected_drone_ids].sort((a,b)=>a-b).join(','))fail('参与机选择已改变，请重新生成');
    const all=[...new Set([...plan.selected_drone_ids,...plan.steps.flatMap(s=>s.target.drone_ids)])].map(n=>ctx.drones()[n-1]);
    if(all.some(d=>!connected(d)))fail('目标机未连接；演示连接不能执行v5真机任务');
    if(all.length>1&&!ctx.monitored())fail('多机执行需要开启现有实时距离监控');
    const snapshots=all.map(d=>({d,ws:d.ws}));
    const guard=()=>{if(state.cancelled)fail('任务已停止');if(all.length>1&&!ctx.monitored())fail('实时距离监控已关闭');if(signature(ctx.targets())!==selected||snapshots.some(x=>!connected(x.d)||x.ws!==x.d.ws))fail('参与机或连接已改变，停止后续动作');};
    state.running=true;state.cancelled=false;state.active=[];state.operation='checking';state.plan=plan;state.used.add(plan.request_id);
    confirmedSteps=new Set();progress({phase:'starting',label:'正在核对目标机状态',current:null,total:null,aircraft:''});
    try{
      await event(plan,'start','开始v5任务 '+plan.request_id+'，共'+plan.steps.length+'步，位移速度'+speed+'m/s');
      for(const d of all){guard();const f=await stat(d);if(['RUN','RETURN'].includes(f[3]))fail(d.name+'已有航迹正在执行，请先停止原任务');}
      const capabilityCache=new Map();
      for(let stepIndex=0;stepIndex<plan.steps.length;stepIndex++){
        const step=plan.steps[stepIndex];
        if(isMotion(step)&&step.target.drone_ids.length===1){
          const d=ctx.drones()[step.target.drone_ids[0]-1];
          if(!capabilityCache.has(d.i)){
            const caps=ok(await ctx.read(d,'TRACK_CAPS','',5000),d,'能力查询');
            capabilityCache.set(d.i,caps.includes('motion_sequence_v1'));
          }
          guard();
          if(capabilityCache.get(d.i)&&ctx.library.motionSequenceVersion===1){
            const group=[];let count=1;
            for(let i=stepIndex;i<plan.steps.length;i++){
              const candidate=plan.steps[i];
              if(!isMotion(candidate)||candidate.target.drone_ids.join(',')!==String(d.i+1))break;
              const added=candidate.skill==='机头左转'||candidate.skill==='机头右转'?Math.ceil(candidate.params.angle_deg/90):1;
              if(count+added>200)break;count+=added;group.push(candidate);
            }
            state.active=[d];state.operation='track';await event(plan,'step_start','连续执行第'+group[0].id+'～'+group.at(-1).id+'步 → '+d.name);
            await motionSequence(plan,group,d,speed,guard,all);stepIndex+=group.length-1;continue;
          }
          ctx.log(d.name+'尚未提供连续动作能力，使用原逐步执行通路');
        }
        guard();progress({phase:'executing',label:'第'+step.id+'步 '+step.skill,current:null,total:null});await event(plan,'step_start','第'+step.id+'步 '+step.skill+' → '+step.target.drone_ids.join('、')+'号机');
        state.active=step.target.drone_ids.map(n=>ctx.drones()[n-1]);
        if(['前后编队','上下编队'].includes(step.skill)&&step.params.center_drone_id){state.operation='formation';state.formation=true;try{await formation(step,guard);}finally{state.formation=false;}}
        else for(const n of step.target.drone_ids){
          guard();const d=ctx.drones()[n-1];state.operation=Object.hasOwn(macros,step.skill)?'macro':step.skill==='返航'?'home':step.skill.startsWith('云台')?'gimbal':'track';
          if(Object.hasOwn(macros,step.skill))await macro(d,macros[step.skill],guard);
          else if(step.skill==='返航')await home(d,guard);
          else if(step.skill.startsWith('云台'))await gimbalStep(d,step.skill,guard);
          else await trackStep(plan,step,d,speed,guard,all);
        }
        guard();stepConfirmed(step);await event(plan,'step_done','第'+step.id+'步 '+step.skill+'已核对完成');
      }
      await event(plan,'completed','v5任务全部完成（已核对回执和状态）');progress({phase:'completed',label:'全部动作已核对完成',current:plan.steps.length,total:plan.steps.length});return true;
    }catch(e){const cancelled=state.cancelled;cancel();progress({phase:cancelled?'cancelled':'failed',label:cancelled?'已停止后续动作；载荷退出状态需以回执确认':e.message||String(e),current:null,total:null});await event(plan,cancelled?'cancelled':'failed',e.message||String(e)).catch(()=>{});throw e;}
    finally{state.running=false;state.active=[];state.plan=null;state.operation=null;}
  }
  return {state,validate,execute,cancel,pointsForStep,compileMotion,offset,project,segmentClearance,norm,angle,setEventSink:sink=>{eventSink=sink;},setProgressSink:sink=>{progressSink=sink;if(state.progress)sink?.({...state.progress});}};
});
