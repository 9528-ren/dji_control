(function(root,factory){
  if(typeof module==='object'&&module.exports){module.exports=factory;return;}
  const api=factory({library:root.m3TrackLibrary,drones:()=>drones,targets:()=>targetDrones(),
    spacing:()=>Number(document.getElementById('fbSpacing').value),speed:()=>Number(document.getElementById('fmSpd').value),
    gap:()=>Math.max(3,safetyThreshold()),enabled:()=>document.getElementById('safetyEn').checked,
    read:(d,...a)=>trkReadOnly(d,...a),send:(...a)=>send(...a),rid:d=>nextRid(d),fetch:(...a)=>fetch(...a),
    release:p=>{if(formationPreparation===p)formationPreparation=null;},alert:s=>window.alert(s),
    feedback:(s,bad=false)=>{for(const id of ['fbStatus','aiStatus','chProgText'])document.getElementById(id).textContent=s;log(bad?'er':'sy',s);},
    controls:(busy,ready)=>{const b=document.getElementById('fbFeed');b.disabled=busy||!ready;b.textContent=busy?'队形处理中…':'下发、校验并执行队形';for(const id of ['fbCenter','fbSpacing','fmSpd','fbPreview'])document.getElementById(id).disabled=busy;},
    archiveLink:id=>{const a=document.getElementById('formationArchiveLink');a.href='/api/formation-runs/'+id+'/image.svg';a.hidden=false;},
    select:async(record,index)=>{document.getElementById('libraryExecutor').value=String(index);await root.m3TrackLibrary.refresh(record.id);}
  });
  root.m3FormationRuntime=api;
  prepareRelativeFormation=(command,preparation)=>api.request(command,preparation,true);
  document.getElementById('fbPreview').onclick=()=>api.request({center:Number(document.getElementById('fbCenter').value),shape:'前后队形'},null,false);
  document.getElementById('fbFeed').onclick=()=>api.startPrepared();
  document.getElementById('formationArchiveRefresh').onclick=()=>api.history(document);
  document.addEventListener('click',e=>{const id=e.target.closest?.('button')?.id;if(id==='formationStop'||api.state.busy&&['btnTrkAbort','chAbort','btnVoiceStop'].includes(id))api.cancel();},true);
  api.history(document).catch(()=>{});
})(globalThis,function(ctx){
  'use strict';
  const state={busy:false,prepared:null,cancelled:false,active:null};
  const fail=s=>{throw Error(s);},rad=Math.PI/180,R=6371000;
  const norm=a=>(a%360+360)%360;
  const sub=(a,b)=>a.map((x,i)=>x-b[i]),dot=(a,b)=>a.reduce((s,x,i)=>s+x*b[i],0);
  function pointDistance(p,a,b){const v=sub(b,a),u=sub(p,a),t=Math.max(0,Math.min(1,dot(u,v)/(dot(v,v)||1)));return Math.hypot(...u.map((x,i)=>x-t*v[i]));}
  function segmentDistance(a,b,c,d){
    let result=Math.min(pointDistance(a,c,d),pointDistance(b,c,d),pointDistance(c,a,b),pointDistance(d,a,b));
    const u=sub(b,a),v=sub(d,c),w=sub(a,c),A=dot(u,u),B=dot(u,v),C=dot(v,v),D=dot(u,w),E=dot(v,w),det=A*C-B*B;
    if(det>1e-12){const s=(B*E-C*D)/det,t=(A*E-B*D)/det;if(s>=0&&s<=1&&t>=0&&t<=1)result=Math.min(result,Math.hypot(...w.map((x,i)=>x+s*u[i]-t*v[i])));}
    return result;
  }
  function offset(origin,north,east){return {lat:origin.lat+north/R/rad,lon:origin.lon+east/(R*Math.cos(origin.lat*rad))/rad};}
  function project(origin,p){return [(p.lon-origin.lon)*rad*R*Math.cos(origin.lat*rad),(p.lat-origin.lat)*rad*R,p.alt-origin.alt];}
  function plan(reference,participants,shape,spacing=5,speed=1,gap=3){
    if(Math.abs(reference.lat)>85)fail('当前纬度超出编队投影范围');
    if(!['前后队形','上下队形'].includes(shape)||!Number.isFinite(spacing)||spacing<3||spacing>100||!Number.isFinite(speed)||speed<.3||speed>3||!Number.isFinite(gap)||gap<3)fail('队形、间距或速度无效：间距3～100米，速度0.3～3m/s');
    if(participants.length<2||participants.length>4||!participants.some(p=>p.aircraft===reference.aircraft)||new Set(participants.map(p=>p.aircraft)).size!==participants.length)fail('请选择2～4架飞机并包含参考机');
    const wings=participants.filter(p=>p.aircraft!==reference.aircraft).sort((a,b)=>Math.abs(a.aircraft-reference.aircraft)-Math.abs(b.aircraft-reference.aircraft)||b.aircraft-a.aircraft);
    const jobs=wings.map((w,k)=>{
      const role=w.aircraft-reference.aircraft,forward=shape==='前后队形'?role*spacing:0;
      const destination=offset(reference,forward*Math.cos(reference.yaw*rad),forward*Math.sin(reference.yaw*rad));
      const finalHeight=shape==='上下队形'?reference.alt+role*spacing:reference.alt;
      // Closest forward wing (3 relative to 2) uses reference +3m. Other wings
      // get distinct +6/+9m transit layers. No diagonal ascent is generated.
      const transit=shape==='上下队形'?finalHeight:reference.alt+3*(k+1);
      for(const h of [transit,finalHeight])if(w.relativeHeight+h-w.alt<2||w.relativeHeight+h-w.alt>500)fail(w.aircraft+'号机过渡或目标高度的离地余量不满足2～500m');
      const waypoint=(lat,lon,alt,last=false)=>({lat:Number(lat.toFixed(7)),lon:Number(lon.toFixed(7)),alt:Number(alt.toFixed(3)),gp:last?reference.gimbal.pitch:w.gimbal.pitch,photo:0,dwell:last?1:0,speed,yaw:last?norm(reference.yaw):null,gyaw:last?reference.gimbal.yaw:null,groll:last?reference.gimbal.roll:null});
      return {aircraft:w.aircraft,name:'',points:[waypoint(w.lat,w.lon,w.alt),waypoint(w.lat,w.lon,transit),waypoint(destination.lat,destination.lon,transit),waypoint(destination.lat,destination.lon,finalHeight,true)],start:w,forward};
    });
    // Check complete swept 3-D segments, irrespective of asynchronous waypoint
    // timing. This may reject a usable timed route, but does not assume barriers.
    const paths=[{aircraft:reference.aircraft,points:[reference,reference]},...jobs];
    for(let i=0;i<paths.length;i++)for(let j=i+1;j<paths.length;j++){
      const a=paths[i].points.map(p=>project(reference,p)),b=paths[j].points.map(p=>project(reference,p));
      for(let k=1;k<a.length;k++)for(let m=1;m<b.length;m++){
        const distance=segmentDistance(a[k-1],a[k],b[m-1],b[m]);
        if(distance+1e-6<gap)fail(paths[i].aircraft+'号机与'+paths[j].aircraft+'号机的计划路径净距仅'+distance.toFixed(2)+'m，小于'+gap+'m；请调整站位或间距');
      }
    }
    return {kind:'formation',shape,spacing,speed,gap,reference,participants,jobs,height_reference:'app_fused'};
  }
  async function snapshot(d){
    if(d.mode==='sim'){
      const p=d.pos;if(!p)fail(d.name+'演示定位未就绪');
      return {aircraft:d.i+1,lat:p.lat,lon:p.lon,alt:p.alt,relativeHeight:p.alt,yaw:d.attitude?.yaw??p.yaw??0,gimbal:{pitch:0,roll:0,yaw:0},demo:true};
    }
    if(d.mode!=='ws'||!d.ws||d.ws.readyState!==1||(d.viaRelay&&!d.devOnline))fail(d.name+' App未在线');
    const nav=await ctx.library.navigation(d,null,true),f=nav.fields;
    if(f[10]!=='1'||f[11]!=='1'||!Number.isFinite(Number(f[21]))||Number(f[21])<0||Number(f[21])>2500||Number(f[13])!==2)fail(d.name+'须在空中，且控制遥测和RTK状态须新鲜；不要求FIX/Float');
    const yaw=Number(f[19]),attAge=Number(f[23]),relativeHeight=Number(f[15]),at=f.indexOf('GIMBAL1'),g=at<0?[]:f.slice(at+1,at+6).map(Number);
    if(!Number.isFinite(yaw)||!Number.isFinite(attAge)||attAge<0||attAge>2500||f[14]!=='1'||!Number.isFinite(relativeHeight))fail(d.name+'机头航向或离地高度余量数据无效');
    if(g.length!==5||!g.every(Number.isFinite)||g[0]!==1||g[4]<0||g[4]>2500||Math.abs(g[2])>45)fail(d.name+'云台姿态未就绪，请更新PSDK并确认相机云台在线');
    return {aircraft:d.i+1,lat:nav.lat,lon:nav.lon,alt:nav.alt,relativeHeight,yaw:norm(yaw),gimbal:{pitch:g[1],roll:g[2],yaw:((g[3]+540)%360)-180}};
  }
  async function api(path='',body){const r=await ctx.fetch('/api/formation-runs'+path,{credentials:'same-origin',cache:'no-store',...(body?{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(body)}:{})});const data=await r.json();if(!r.ok)fail(data.detail||'队形存档失败');return data;}
  function sameTargets(ids){if(state.cancelled)fail('队形已被中止，不再下发后续指令');if(ctx.targets().map(d=>d.i+1).sort().join(',')!==ids)fail('目标机选择已改变，请重新提交队形口令');}
  function feedback(s,bad=false){ctx.feedback(s,bad);}
  async function request(command,preparation=null,execute=true){
    if(state.busy){ctx.release(preparation);return report('已有队形正在处理');}
    state.busy=true;state.cancelled=false;ctx.controls?.(true,!!state.prepared);
    try{
      const fleet=ctx.targets(),signature=fleet.map(d=>d.i+1).sort().join(',');
      if(fleet.some(d=>d.mode==='sim')&&!fleet.every(d=>d.mode==='sim'))fail('演示机与真机不能混合编队');
      feedback('正在读取参考机及参与机的App位置、高度、机头与云台角度…');
      const samples=await Promise.all(fleet.map(snapshot));sameTargets(signature);
      if(preparation?.cancelled)fail('队形准备已取消');
      const reference=samples.find(p=>p.aircraft===command.center+1);if(!reference)fail('参考机必须包含在勾选目标中');
      const p=plan(reference,samples,command.shape,ctx.spacing(),ctx.speed(),ctx.gap());
      const stamp=Date.now().toString(36);for(const j of p.jobs)j.name=(command.shape==='上下队形'?'ud_':'fb_')+stamp+'_'+j.aircraft;
      p.signature=signature;p.demo=fleet.every(d=>d.mode==='sim');state.prepared=p;
      feedback(reference.aircraft+'号机保持原位，以机头'+reference.yaw.toFixed(1)+'°为正前方。'+p.jobs.map(j=>j.aircraft+'号机→'+(p.shape==='前后队形'?(j.forward>0?'正前':'正后')+Math.abs(j.forward)+'m':'高度差'+((j.aircraft-reference.aircraft)*p.spacing)+'m')).join('；')+'。到位后对齐机头和云台。');
      if(!execute)return p;
      ctx.release(preparation);return await start(p);
    }catch(e){return report(e.message||String(e));}
    finally{ctx.release(preparation);state.busy=false;ctx.controls?.(false,!!state.prepared);}
  }
  function report(s){feedback('队形未完成：'+s,true);ctx.alert('队形未完成\n'+s);return false;}
  async function startPrepared(){if(state.busy)return report('已有队形正在处理');if(!state.prepared)return report('请先生成队形');state.busy=true;state.cancelled=false;try{return await start(state.prepared);}catch(e){return report(e.message);}finally{state.busy=false;ctx.controls?.(false,!!state.prepared);}}
  async function start(p){
    if(ctx.spacing()!==p.spacing||ctx.speed()!==p.speed)fail('编队间距或速度已变化，请重新预览');
    sameTargets(p.signature);if(!ctx.enabled())fail('实时安全监控未开启');
    const current=await Promise.all(ctx.targets().map(snapshot));
    for(const old of p.participants){const fresh=current.find(x=>x.aircraft===old.aircraft);if(!fresh||Math.hypot(...project(old,fresh))>1)fail(old.aircraft+'号机站位已改变超过1m，请重新生成队形');}
    const reference=current.find(x=>x.aircraft===p.reference.aircraft);
    if(Math.abs(((reference.yaw-p.reference.yaw+540)%360)-180)>5||Math.abs(reference.gimbal.roll-p.reference.gimbal.roll)>2||Math.abs(reference.gimbal.pitch-p.reference.gimbal.pitch)>2||Math.abs(((reference.gimbal.yaw-p.reference.gimbal.yaw+540)%360)-180)>2)fail('参考机机头或云台角度已改变，请重新生成队形');
    const saved=await api('',p);p.archive_id=saved.run.id;state.active=p;ctx.archiveLink(saved.run.id);
    if(p.demo){await api('/'+saved.run.id+'/event',{stage:'demo',message:'演示计划，仅保存轨迹图，未发送真机指令'});feedback('演示队形已保存二维计划图，未发送真机指令');return true;}
    const accepted=[];let executionAttempted=false;
    try{
      // Every aircraft must have IMPORTED and a full read-back before any EXEC.
      for(const j of p.jobs){sameTargets(p.signature);feedback('正在保存并校验'+j.aircraft+'号机航迹…');const response=await ctx.fetch('/api/tracks',{method:'POST',credentials:'same-origin',headers:{'Content-Type':'application/json'},body:JSON.stringify({kind:'app_points',name:j.name,source_aircraft:j.aircraft,points:j.points})});const data=await response.json();if(!response.ok)fail(data.detail||'保存服务器航迹失败');j.record=data.track;await ctx.select(j.record,j.aircraft-1);await ctx.library.transfer(j.record,j.aircraft-1,{validate:()=>sameTargets(p.signature)});}
      const verify=await Promise.all(ctx.targets().map(snapshot));for(const old of p.participants){const fresh=verify.find(x=>x.aircraft===old.aircraft);if(!fresh||Math.hypot(...project(old,fresh))>1)fail(old.aircraft+'号机写入期间站位改变，请重新生成');}const latestRef=verify.find(x=>x.aircraft===p.reference.aircraft);if(Math.abs(((latestRef.yaw-p.reference.yaw+540)%360)-180)>5)fail('参考机写入期间转向，请重新生成');
      await api('/'+saved.run.id+'/event',{stage:'uploaded',message:'全部IMPORTED并逐点读回一致'});
      p.execution_started_at=Date.now();for(const j of p.jobs){sameTargets(p.signature);await ctx.select(j.record,j.aircraft-1);executionAttempted=true;await ctx.library.execute(j.record,j.aircraft-1,p.speed,{validate:()=>sameTargets(p.signature)});accepted.push(j.aircraft);}
      sameTargets(p.signature);await api('/'+saved.run.id+'/event',{stage:'accepted',message:'所有执行请求已获载荷受理，等待实际完成与角度对齐'});
      state.prepared=null;feedback('队形已受理执行：'+accepted.join('、')+'号机；参考机保持原位。服务器正在保存实际轨迹与二维图，最终状态以载荷回执为准。');return true;
    }catch(e){
      if(executionAttempted)for(const j of p.jobs){const d=ctx.drones()[j.aircraft-1];try{ctx.send(d,'TRK,'+ctx.rid(d)+',ABORT');}catch{}}
      await api('/'+saved.run.id+'/event',{stage:'failed',message:e.message||String(e)}).catch(()=>{});throw e;
    }
  }
  function cancel(){state.cancelled=true;const p=state.active||state.prepared;if(!p){feedback('当前页没有待发队形，请在机载航迹栏选择对应飞机后中止。',true);return;}for(const j of p.jobs){const d=ctx.drones()[j.aircraft-1];if(!state.busy&&Date.now()-(p.execution_started_at||0)>10000&&!(d?.trkEvt?.name===j.name&&(d?.trkEvt?.state||d?.trkEvt?.st)==='RUN'))continue;if(d?.mode==='ws')ctx.send(d,'TRK,'+ctx.rid(d)+',ABORT');}if(p.archive_id)void api('/'+p.archive_id+'/event',{stage:'failed',message:'用户中止队形，已发送中止请求'}).catch(()=>{});feedback('已中止队形下发，并向执行机发送中止请求；请核对机载回执。');}
  async function history(document){const data=await api();const node=document.getElementById('formationArchiveList');node.replaceChildren();for(const run of data.runs.slice(0,20)){const a=document.createElement('a');a.href='/api/formation-runs/'+run.id+'/image.svg';a.target='_blank';a.textContent=run.created_at+' · '+run.shape+' · '+({planned:'已生成',uploaded:'航迹已保存',accepted:'执行中',unconfirmed:'执行状态待确认',completed:'完成（已核对）',failed:'异常',timeout:'采集超时',demo:'算法示例（未执行）'}[run.status]||run.status)+'（二维轨迹）';const p=document.createElement('p');p.appendChild(a);node.appendChild(p);}}
  return {state,plan,project,segmentDistance,snapshot,request,startPrepared,cancel,history};
});
