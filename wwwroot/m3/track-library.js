(function(root,factory){
  if(typeof module==='object'&&module.exports){module.exports=factory;return;}
  const api=factory({
    drones:()=>drones,readOnly:(...a)=>trkReadOnly(...a),send:(...a)=>send(...a),rid:d=>nextRid(d),pending:()=>chPending,
    checkIdle:()=>pointRouteCheckIdle(),lock:(busy,feeding)=>{pointRouteBusy=busy;if(feeding)chState.feeding=busy;renderPointRoute();},
    request:(...a)=>chReq(...a),name:s=>encName(s),decode:s=>decName(s),
    routePolicy:(d,f)=>readRouteRtkPolicy(d,f),statusReady:d=>trackRtkStatusReady(d),applyNavigation:(d,f)=>applyStatqNavigation(d,f),
    mslReady:p=>seaLevelPositionReady(p),confirm:(...a)=>confirmAction(...a),log:(...a)=>log(...a),
    reason:s=>boxRouteErrText(s),keep:(d,n)=>keepTrackForever(d,n),list:d=>trkList(d),
    onArchive:id=>{const a=document.getElementById('formationArchiveLink');if(a){a.href='/api/formation-runs/'+id+'/image.svg';a.hidden=false;}if(root.m3FormationRuntime)void root.m3FormationRuntime.history(document).catch(()=>{});},
    fetch:(...a)=>fetch(...a),alert:s=>window.alert(s),setTimeout:(...a)=>setTimeout(...a),clearTimeout:(...a)=>clearTimeout(...a),setInterval:(...a)=>setInterval(...a)
  });
  root.m3TrackLibrary=api;api.mount(document);
})(globalThis,function(ctx){
  'use strict';
  const state={tracks:[],selected:null,receipts:new Map(),busy:false,combined:false,validation:null,dom:null,generation:0};
  function error(message){throw Error(message);}
  function validName(name){
    if(typeof name!=='string'||!name||/[\x00-\x20\x7f,|%/\\.]/.test(name)||new TextEncoder().encode(name).length>24)error('航迹名称限24字节，不能含空格、点号、逗号或路径符号');
    return name;
  }
  function autoName(source=0,now=new Date()){
    const stamp=[now.getHours(),now.getMinutes(),now.getSeconds()].map(v=>String(v).padStart(2,'0')).join('');
    return (source?source+'号':'航迹')+'_'+stamp+'_'+String(now.getMilliseconds()).padStart(3,'0');
  }
  function nameHint(name){
    if(!name.trim())return {ok:true,text:'留空将自动命名。中文通常占3字节，最多8个汉字。'};
    const bytes=new TextEncoder().encode(name.trim()).length;
    if(/[\x00-\x20\x7f,|%/\\.]/.test(name.trim()))return {ok:false,text:'名称不能包含空格、点号、逗号或路径符号。可点“自动命名”。'};
    if(bytes>24)return {ok:false,text:'当前'+bytes+'/24字节，名称过长；中文最多8个汉字。请缩短或点“自动命名”。'};
    return {ok:true,text:bytes+'/24字节 · 名称可用（最多8个汉字或24个英文字母）'};
  }
  const draft={source:0,reference:null,points:[],busy:false,saved:false,revision:0};
  function recordedGimbal(d,fields){
    const at=fields.indexOf('GIMBAL1');
    if(at<0)error(d.name+'未上报云台姿态（缺少GIMBAL1），请更新PSDK并确认云台在线；本次未记录，不使用默认角度');
    const values=fields.slice(at+1,at+6).map(x=>String(x??'').trim()===''?NaN:Number(x));
    const [valid,pitch,roll,yaw,age]=values;
    if(values.length!==5||!values.every(Number.isFinite)||valid!==1||age<0||age>2500||Math.abs(pitch)>180||Math.abs(roll)>45||Math.abs(yaw)>720)
      error(d.name+'云台姿态无效或已过期（年龄='+String(fields[at+5]??'未知')+'ms），本次未记录；请确认云台在线后重试');
    return {gp:pitch,gyaw:((yaw%360)+540)%360-180,groll:roll};
  }
  function quickRender(){
    if(!state.dom)return;const $=id=>state.dom.getElementById(id);if(!$('quickSource'))return;
    const online=ctx.drones().filter(d=>d.mode==='ws'&&d.ws?.readyState===1&&(!d.viaRelay||d.devOnline));
    if(!draft.source&&!draft.points.length&&online.length===1){draft.source=online[0].i+1;$('quickSource').value=String(draft.source);}
    for(let i=1;i<5;i++)$('quickSource').options[i].textContent=i+'号机'+(online.some(d=>d.i===i-1)?' · 在线':' · 未连接');
    const busy=draft.busy||state.busy||state.combined,hint=nameHint($('quickName').value);
    $('quickNameHint').textContent=hint.text;$('quickNameHint').style.color=hint.ok?'':'#ff8a95';$('quickName').setAttribute('aria-invalid',String(!hint.ok));
    $('quickSource').disabled=busy||draft.points.length>0;
    for(const id of ['quickName','quickAutoName','quickPhoto'])$(id).disabled=busy;
    $('quickCapture').disabled=busy;
    $('quickCapture').textContent=draft.busy?'处理中…':'＋ 记录当前点';
    $('quickUndo').disabled=$('quickClear').disabled=busy||!draft.points.length;
    $('quickSave').disabled=busy||!draft.points.length||!hint.ok||draft.saved;
    $('quickCount').textContent='已记录 '+draft.points.length+' 点'+(draft.reference==='app_fused'?' · App上报绝对高度':draft.reference==='simulator'?' · 仿真高度':draft.reference?' · RTK绝对高度':'');
    const last=draft.points.at(-1),gimbal=$('quickGimbal');
    if(gimbal)gimbal.textContent=last?'最近记录：俯仰 '+last.gp.toFixed(1)+'° / 偏航 '+last.gyaw.toFixed(1)+'° / 横滚 '+last.groll.toFixed(1)+'°':'打点时自动读取实际俯仰、偏航、横滚；尚未记录';
    $('quickSourceNote').textContent=draft.points.length?'采集机已锁定；清空本次打点后可换机。':'仅一架在线时自动选中，也可自行选择。';
    const rows=$('quickRows');
    if(rows.dataset.revision!==String(draft.revision)){
      rows.dataset.revision=String(draft.revision);rows.replaceChildren();
      draft.points.forEach((p,i)=>{const tr=state.dom.createElement('tr');for(const value of [i+1,p.lat.toFixed(7),p.lon.toFixed(7),p.alt.toFixed(3),p.gp.toFixed(1),p.gyaw.toFixed(1),p.groll.toFixed(1),p.photo?'拍照':'—']){const td=state.dom.createElement('td');td.textContent=String(value);tr.appendChild(td);}const td=state.dom.createElement('td'),button=state.dom.createElement('button');button.textContent='删除';button.className='mini';button.disabled=busy;button.onclick=()=>{if(draft.busy||state.busy)return;draft.points.splice(i,1);draft.saved=false;draft.revision++;if(!draft.points.length)draft.reference=null;quickRender();};td.appendChild(button);tr.appendChild(td);rows.appendChild(tr);});
    }
  }
  function quickMessage(text,bad=false){const node=state.dom.getElementById('quickStatus');node.textContent=text;node.style.color=bad?'#ff8a95':'';}
  function captureEvent(stage,id,message){
    try{const request=ctx.fetch('/api/tracks/capture-events',{method:'POST',credentials:'same-origin',headers:{'Content-Type':'application/json'},body:JSON.stringify({stage,request_id:id,aircraft:draft.source,version:'r14-app-height',message:String(message).slice(0,600)})});Promise.resolve(request).then(r=>{if(!r.ok)ctx.log('er','打点诊断日志未上传成功，请保留本页提示');}).catch(()=>{});}catch{}
  }
  async function quickCapture(){
    if(draft.busy||state.busy){const text='已有打点或航迹操作正在处理，请等待当前结果。';quickMessage(text,true);ctx.alert(text);return;}let locked=false;
    const id='cap_'+Date.now().toString(36)+'_'+Math.random().toString(36).slice(2,10);
    quickMessage('已收到打点点击，正在检查选机与连接…');captureEvent('start',id,'已收到打点点击');
    try{
      ctx.checkIdle();const d=aircraft(draft.source-1),photo=state.dom.getElementById('quickPhoto').checked?1:0;
      if(draft.points.length>=200)error('每条航迹最多200点');
      draft.busy=true;state.busy=true;ctx.lock(true,false);locked=true;render();quickMessage('正在读取'+d.name+'当前位置…');
      const nav=await navigation(d,draft.reference,true),gimbal=recordedGimbal(d,nav.fields);
      draft.reference=nav.reference;draft.points.push({lat:nav.lat,lon:nav.lon,alt:nav.alt,...gimbal,photo});draft.saved=false;draft.revision++;
      quickMessage('已记录'+d.name+'第'+draft.points.length+'点 · '+(nav.reference==='app_fused'?'App上报绝对高度':nav.reference==='simulator'?'仿真高度':'RTK绝对高度')+' '+nav.alt.toFixed(3)+'m · 实际云台：俯仰 '+gimbal.gp.toFixed(1)+'° / 偏航 '+gimbal.gyaw.toFixed(1)+'° / 横滚 '+gimbal.groll.toFixed(1)+'°。继续移动到下一处后再打点。');
      captureEvent('success',id,'第'+draft.points.length+'点已记录；来源='+nav.reference);ctx.log('sy','网页已记录第'+draft.points.length+'点',d);
    }catch(e){const text=e.message||String(e);quickMessage(text,true);captureEvent('error',id,text);ctx.log('er','网页打点失败：'+text,ctx.drones()[draft.source-1]);ctx.alert('打点失败\n'+text);}finally{draft.busy=false;state.busy=false;if(locked)ctx.lock(false,false);render();}
  }
  async function quickSave(){
    if(draft.busy||state.busy)return;
    try{
      if(!draft.points.length)error('请先记录至少一个航点');
      const input=state.dom.getElementById('quickName');if(!input.value.trim())input.value=autoName(draft.source);
      const name=input.value.trim();const hint=nameHint(name);if(!hint.ok)error(hint.text);validName(name);
      draft.busy=true;state.busy=true;render();quickMessage('正在校验并保存到服务器…');
      const body={kind:draft.reference==='app_fused'?'app_points':draft.reference==='simulator'?'simulator_points':'rtk_points',name,source_aircraft:draft.source,points:draft.points.map(p=>({...p}))};
      await api('/validate',body);const result=await api('',body);draft.saved=true;
      state.dom.getElementById('libraryExecutor').value=String(draft.source-1);await refresh(result.track.id);
      quickMessage('已保存「'+result.track.name+'」'+result.track.point_count+'点到服务器。下方已选中此航迹，点击“下发、校验并执行”会在保存及逐点校验通过后启动飞行。');
    }catch(e){quickMessage(e.message||String(e),true);}finally{draft.busy=false;state.busy=false;render();}
  }
  function aircraft(index){
    if(!Number.isInteger(index)||index<0||index>3)error('请明确选择执行无人机');
    const d=ctx.drones()[index];
    if(!d||d.mode!=='ws'||!d.ws||d.ws.readyState!==1||(d.viaRelay&&!d.devOnline))error((d?.name||'所选飞机')+' 的App未在线，请连接该机后重试');
    return d;
  }
  async function api(path,body){
    const options={credentials:'same-origin',cache:'no-store'};
    if(body!==undefined){options.method='POST';options.headers={'Content-Type':'application/json'};options.body=JSON.stringify(body);}
    const response=await ctx.fetch('/api/tracks'+path,options);
    let data;try{data=await response.json();}catch{error('服务器航迹接口未就绪，请刷新页面后重试');}
    if(!response.ok)error(data.detail||'服务器航迹请求失败');return data;
  }
  function message(text,bad=false,d=null){
    if(state.dom){const node=state.dom.getElementById('libraryStatus');node.textContent=text;node.style.color=bad?'#ff8a95':'';}
    ctx.log(bad?'er':'sy',text,d);
  }
  function failure(e,d){const text=e?.message||String(e);message(text,true,d);ctx.alert(text);return false;}
  function key(record,index){return record.id+':'+index;}
  function sameSelection(id,index){
    if(!state.dom)return;
    if(state.dom.getElementById('libraryRoute').value!==id||state.dom.getElementById('libraryExecutor').value!==String(index))error('航迹或执行机已更改，请重新确认');
  }
  function appNavigation(d,f,reference,captureOnly){
    const at=f.indexOf('ALTMSL1');
    if(at<0)error(d.name+' App回包缺少明确的绝对高度字段，未使用相对高度或原始RTK高度替代');
    const numeric=i=>String(f[i]??'').trim()===''?NaN:Number(f[i]);
    const lat=numeric(16),lon=numeric(17),age=numeric(22),alt=numeric(at+2),heightAge=numeric(at+3);
    if(f[at+1]!=='1'||f[at+5]!=='fused'||![lat,lon,age,alt,heightAge].every(Number.isFinite)||age<0||age>2500||heightAge<0||heightAge>2500)
      error(d.name+' App上报位置或绝对高度缺失/过期（位置年龄='+String(f[22])+'ms，高度年龄='+String(f[at+3])+'ms），未记录或执行');
    if(Math.abs(lat)>90||Math.abs(lon)>180||(Math.abs(lat)<1e-6&&Math.abs(lon)<1e-6)||alt < -1000||alt>12000)error(d.name+' App上报坐标或绝对高度超出有效范围');
    if(reference&&reference!=='app_fused')error('航迹高度来源不一致，不能混用App高度与RTK原生高度');
    if(!captureOnly&&f[10]!=='1')error(d.name+' 飞行控制遥测尚未就绪，未执行');
    if(['RUN','RETURN'].includes(f[3]))error(d.name+'正在执行航迹，请等待结束或先停止');
    return {fields:f,lat,lon,alt,solution:Number(f[7]),reference:'app_fused',flight:Number(f[13])};
  }
  async function navigation(d,reference=null,captureOnly=false){
    const f=await ctx.readOnly(d,'STAT','',5000);
    if(!f)error(d.name+' 状态查询超时或未发出（等待5秒未收到载荷回执），未记录航点');
    if(f[2]!=='OK')error(d.name+' 载荷状态查询被拒绝：'+ctx.reason(f.slice(2).join(','))+'，未记录航点');
    if(captureOnly||reference==='app_fused')return appNavigation(d,f,reference,captureOnly);
    const at=f.indexOf('RTKABS1');
    if(at<0)error(d.name+'载荷尚不支持RTK原生绝对高度，请更新该机PSDK');
    const raw=f.slice(at+1,at+8),v=raw.map(x=>String(x??'').trim()===''?NaN:Number(x));
    const [valid,alt,age,lat,lon,solution,ready]=v;
    const diagnostic='（机载RTK状态新鲜='+String(f[11]??'未提供')+'，状态年龄='+String(f[21]??'未知')+'ms，导航有效='+String(raw[0]??'未知')+'，导航年龄='+String(raw[2]??'未知')+'ms，执行遥测就绪='+String(raw[6]??'未知')+'）';
    if(v.length!==7||!v.slice(0,6).every(Number.isFinite))error(d.name+'机载导航回包缺少有效字段，不能记录或执行。'+diagnostic);
    if(valid!==1||age<0||age>2500){
      const reason=String(f[11])==='0'?'机载未收到新鲜RTK状态数据；这不等于RTK硬件未连接':'机载RTK原始位置/绝对高度未就绪或已过期';
      error(d.name+reason+'。网页/App连接图标不代表这组原始数据有效；不要求Float/FIX。'+diagnostic);
    }
    if(alt < -1000||alt>12000||Math.abs(lat)>90||Math.abs(lon)>180||(Math.abs(lat)<1e-6&&Math.abs(lon)<1e-6))error(d.name+'机载原始坐标或绝对高度无效。'+diagnostic);
    // Recording a coordinate does not require the flight-control attitude/mode gate.
    // Execution still requires the full, fresh control snapshot.
    if(!captureOnly&&ready!==1)error(d.name+'导航位置和高度有效，但飞行状态/模式/姿态遥测未就绪，不能执行。'+diagnostic);
    if(['RUN','RETURN'].includes(f[3]))error(d.name+' 正在执行航迹，请等待完成或先停止当前任务');
    const source=f.includes('NAVSRC1')?f[f.indexOf('NAVSRC1')+1]:'rtk_native';
    if(reference && source!==reference)error('航迹高度基准与当前导航来源不一致：'+reference+' / '+source+'，仿真航迹不能用于真机导航');
    return {fields:f,alt,lat,lon,solution,reference:source,flight:Number(f[13])};
  }
  async function capabilities(d,reference='rtk_native'){
    const f=await ctx.readOnly(d,'TRACK_CAPS','',5000);
    if(!f||f[2]!=='OK'||!f.includes('rtk_absolute_track_v1')||(reference==='simulator'&&!f.includes('rtk_simulator_track_v1'))||(reference==='app_fused'&&!f.includes('app_position_track_v1')))error(d.name+'载荷尚不支持所选高度来源的航迹，请先更新该机PSDK；未发送旧格式命令');
    return f;
  }
  function payloadPoints(record){
    if(!record?.executable||!['rtk_native','simulator','app_fused'].includes(record.source_height_reference))error(record?.unavailable_reason||'此航迹未记录RTK原生绝对高度，不能执行');
    if(!Array.isArray(record.points)||record.points.length!==record.point_count||record.points.length<1||record.points.length>200)error('服务器航迹点数不符');
    return record.points.map((p,i)=>{
      if(![p.lat,p.lon,p.alt,p.gp].every(Number.isFinite)||Math.abs(p.lat)>90||Math.abs(p.lon)>180||(Math.abs(p.lat)<1e-6&&Math.abs(p.lon)<1e-6)||p.alt < -1000||p.alt>12000||p.gp < -180||p.gp>180||![0,1].includes(p.photo))error('第'+(i+1)+'点坐标、RTK绝对高度、云台或拍照标记无效');
      const actions={yaw:p.yaw??null,gyaw:p.gyaw??null,groll:p.groll??null,dwell:p.dwell??0,speed:p.speed??0};
      if(Object.values(actions).some(x=>x!==null&&!Number.isFinite(x))||actions.yaw!==null&&(actions.yaw < -360||actions.yaw>720)||actions.gyaw!==null&&Math.abs(actions.gyaw)>180||actions.groll!==null&&Math.abs(actions.groll)>45||actions.dwell<0||actions.dwell>600||actions.speed<0||actions.speed>3)error('航点动作无效');
      return {lat:p.lat,lon:p.lon,alt:p.alt,gp:p.gp,photo:p.photo,...actions};
    });
  }
  async function request(d,verb,args,label){
    const r=await ctx.request(d,verb,args);
    if(!r)error(d.name+' '+label+'：'+(d.lastChReqFailure==='timeout'?'等待载荷回执超时，状态未确认':'设备未连接或指令未发出'));
    if(r[2]!=='OK')error(d.name+' '+label+'：载荷返回 '+ctx.reason(r.slice(2).join(',')));
    return r;
  }
  function report(callback,value){try{callback?.(value);}catch(e){ctx.log('er','进度显示失败：'+e.message);}}
  async function feed(d,name,points,validate,reference='rtk_native',onProgress){
    report(onProgress,{phase:'uploading',label:'正在创建导入会话',current:0,total:points.length});
    validate();await request(d,'PUT_RTK',ctx.name(name)+','+points.length+(reference==='app_fused'?',APP':reference==='simulator'?',SIM':''),'喂入PUT失败');
    for(let i=0;i<points.length;i++){
      validate();const p=points[i];
      await request(d,'PTP_RTK',ctx.name(name)+','+(i+1)+','+p.lat.toFixed(7)+','+p.lon.toFixed(7)+','+p.alt.toFixed(3)+','+p.gp.toFixed(2)+','+(p.dwell??0)+','+(p.yaw??'-')+','+p.photo+','+(p.speed??0)+','+(p.gyaw??'-')+','+(p.groll??'-'),'喂入第'+(i+1)+'点失败');
      report(onProgress,{phase:'uploading',label:'上传航点 '+(i+1)+'/'+points.length+'（已收到回执）',current:i+1,total:points.length});
      message(d.name+'「'+name+'」：'+Math.round((i+1)/points.length*100)+'%（'+(i+1)+'/'+points.length+'点已确认）',false,d);
    }
    validate();report(onProgress,{phase:'saving',label:'等待载荷IMPORTED保存确认',current:null,total:null});const r=await request(d,'PTE_RTK',ctx.name(name)+',FORCE','提交失败');
    if(r[3]!=='IMPORTED')error(d.name+'提交未获IMPORTED保存确认');
    report(onProgress,{phase:'saved',label:'载荷已确认保存，准备逐点读回',current:1,total:1});
    ctx.log('sy','航迹「'+name+'」已喂入（'+points.length+'点，'+reference+'，载荷IMPORTED）',d);
  }
  function readPage(d,name,offset,count){
    return new Promise((resolve,reject)=>{
      const rid=ctx.rid(d),requestKey=d.i+':'+rid,callbacks=ctx.pending();let meta=null,points=[],done=false;
      const finish=(e,value)=>{if(done)return;done=true;ctx.clearTimeout(timer);delete callbacks[requestKey];if(e)reject(e);else resolve(value);};
      const timer=ctx.setTimeout(()=>finish(Error(d.name+' 航迹读回超时（第'+(offset+1)+'点起）')),6000);
      function receive(f){
        try{
          if(f[2]?.startsWith('ERROR:'))error('载荷读取航迹失败：'+ctx.reason(f.slice(2).join(',')));
          if(f[2]==='GETOK'){
            if(meta||ctx.decode(f[3]||'')!==name||Number(f[5])!==offset||Number(f[6])<0||Number(f[6])>count||!f[7]?.trim())error('载荷航迹分页元数据不一致');
            meta={total:Number(f[4]),offset:Number(f[5]),count:Number(f[6]),fingerprint:f[7],reference:f[f.indexOf('ALTREF1')+1]};
          }else if(f[2]==='PT'){
            if(!meta||f.length<14||Number(f[3])!==offset+points.length+1)error('载荷返回航点缺失或序号不连续');
            const p={index:Number(f[3]),lat:Number(f[4]),lon:Number(f[5]),h:Number(f[6]),alt:Number(f[7]),gp:Number(f[8]),photo:Number(f[12])};
            if([4,5,6,7,8,12].some(i=>!String(f[i]??'').trim())||![p.lat,p.lon,p.h,p.alt,p.gp].every(Number.isFinite)||![0,1].includes(p.photo))error('载荷返回的航点字段无效');
            const at=f.indexOf('ACT1');
            Object.assign(p,{yaw:null,gyaw:null,groll:null,dwell:0,speed:0});
            if(at>=0){const a=f.slice(at+1,at+9).map(Number);if(a.length!==8||!a.every(Number.isFinite)||![a[1],a[3],a[4]].every(x=>x===0||x===1))error('航点动作回执无效');Object.assign(p,{dwell:a[0],speed:a[2],yaw:a[1]?a[5]:null,gyaw:a[3]?a[6]:null,groll:a[4]?a[7]:null});}
            points.push(p);
          }else if(f[2]==='GETEND'){
            if(!meta||points.length!==meta.count)error('载荷航迹分页点数不符');
            finish(null,{...meta,points});return;
          }else error('载荷返回了非预期的航迹格式');
          callbacks[requestKey]=receive;
        }catch(e){finish(e);}
      }
      callbacks[requestKey]=receive;
      try{if(!ctx.send(d,'TRK,'+rid+',GET,'+ctx.name(name)+','+offset+','+count))finish(Error(d.name+' 未连接，未发出读取请求'));}catch(e){finish(e);}
    });
  }
  async function readPayload(d,name,onProgress){
    validName(name);let result=[],fingerprint=null,total=null,reference=null;
    for(let offset=0;offset<(total??1);){
      const page=await readPage(d,name,offset,20);
      if(!Number.isInteger(page.total)||page.total<1||page.total>200||page.count<1||page.count>page.total-offset)error('载荷航迹数量无效');
      if(total!==null&&(page.total!==total||page.fingerprint!==fingerprint||page.reference!==reference))error('读取过程中载荷航迹已改变，请重新读取');
      total=page.total;fingerprint=page.fingerprint;reference=page.reference;result.push(...page.points);offset+=page.count;
      report(onProgress,{phase:'verifying',label:'已读回 '+result.length+'/'+total+'个航点，正在校验',current:result.length,total});
    }
    if(result.length!==total)error('载荷航点未完整读回');
    return {points:result,fingerprint,count:total,reference};
  }
  function matches(actual,expected){
    if(actual.length!==expected.length)error('载荷实际航点数量与服务器航迹不一致');
    const rounded=(n,d)=>Number(n.toFixed(d));
    for(let i=0;i<expected.length;i++){
      const a=actual[i],p=expected[i];
      for(const field of ['yaw','gyaw','groll','dwell','speed']){const x=a[field]??(field==='dwell'||field==='speed'?0:null),y=p[field]??(field==='dwell'||field==='speed'?0:null);if(x===null?y!==null:y===null||Math.abs(x-y)>.011)error('第'+(i+1)+'点 '+field+' 动作读回不一致');}
      if(a.index!==i+1||Math.abs(a.lat-rounded(p.lat,7))>0.00000006||Math.abs(a.lon-rounded(p.lon,7))>0.00000006||Math.abs(a.alt-rounded(p.alt,3))>.002||Math.abs(a.gp-rounded(p.gp,2))>.011||a.photo!==p.photo)error('第'+(i+1)+'点读回内容与下发航迹不一致，未允许执行');
    }
  }
  async function transfer(record,index,{validate=()=>{},motionSequence=false,onProgress}={}){
    validate();
    if(state.busy)error('航迹库正在处理其他操作');
    validName(record.name);const d=aircraft(index);ctx.checkIdle();const points=payloadPoints(record);
    state.busy=true;ctx.lock(true,true);state.receipts.delete(key(record,index));render();
    try{
      report(onProgress,{phase:'checking',label:'正在核对载荷能力',current:null,total:null});
      sameSelection(record.id,index);const caps=await capabilities(d,record.source_height_reference);validate();
      if(motionSequence&&!caps.includes('motion_sequence_v1'))error(d.name+'尚不支持连续动作，请更新PSDK');
      if(points.some(p=>p.yaw!==null||p.gyaw!==null||p.groll!==null||p.dwell||p.speed)){if(!caps?.includes('track_actions_v5'))error(d.name+'尚未支持持久化的到位动作，请更新PSDK');}
      message('正在把「'+record.name+'」保存到'+d.name+'（'+(record.source_height_reference==='app_fused'?'App上报绝对高度':'RTK绝对高度')+'，'+points.length+'点）…',false,d);
      await feed(d,record.name,points,()=>{validate();sameSelection(record.id,index);aircraft(index);},record.source_height_reference,onProgress);
      const read=await readPayload(d,record.name,onProgress);
      if(read.reference!==record.source_height_reference)error('载荷读回高度基准错误，未允许执行');
      matches(read.points,points);validate();sameSelection(record.id,index);
      const receipt={id:record.id,digest:record.digest,index,name:record.name,fingerprint:read.fingerprint,count:read.count,points,verifiedAt:Date.now(),motionSequence};
      state.receipts.set(key(record,index),receipt);ctx.keep(d,record.name);ctx.list(d);
      message('已保存到'+d.name+'并逐点读回校验通过：「'+record.name+'」'+read.count+'点。可点击执行。',false,d);return receipt;
    }finally{state.busy=false;ctx.lock(false,true);render();}
  }
  async function execute(record,index,speed=1,{validate=()=>{},motionSequence=false,onProgress}={}){
    validate();
    if(state.busy)error('航迹库正在处理其他操作');
    if(!Number.isFinite(speed)||speed<.3||speed>3)error('执行速度须为0.3～3 m/s');
    const d=aircraft(index),receipt=state.receipts.get(key(record,index));
    if(!receipt||receipt.digest!==record.digest||receipt.index!==index)error('请先把此航迹保存到'+d.name+'并完成逐点校验');
    ctx.checkIdle();state.busy=true;ctx.lock(true,false);render();
    try{
      report(onProgress,{phase:'checking',label:'执行前核对状态与导入凭据',current:null,total:null});
      sameSelection(record.id,index);const nav=await navigation(d,record.source_height_reference);validate();
      if(nav.flight!==2)error(d.name+'未报告在空中，未发送执行请求');
      if(motionSequence){
        if(!receipt.motionSequence||Date.now()-receipt.verifiedAt>15000||Date.now()<receipt.verifiedAt||!/^[a-f0-9]{8}$/.test(receipt.fingerprint))error('连续动作导入校验已过期，请重新保存');
      }else{
        const read=await readPayload(d,receipt.name,onProgress);matches(read.points,receipt.points);
        if(read.reference!==record.source_height_reference||read.fingerprint!==receipt.fingerprint)error('载荷同名航迹或高度基准已改变，请重新保存');
      }
      validate();sameSelection(record.id,index);aircraft(index);d.trkEvt=null;
      report(onProgress,{phase:'dispatching',label:'正在下发执行请求，等待载荷回执',current:null,total:null});
      const reply=await request(d,record.source_height_reference==='app_fused'?'EXEC':'EXEC_RTK',ctx.name(receipt.name)+',1,'+speed.toFixed(1)+(motionSequence?',MOTION_V1:'+receipt.fingerprint:''),'执行请求');
      report(onProgress,{phase:'executing',label:'载荷已受理，等待真实执行进度',current:0,total:record.point_count});
      message(d.name+'已受理「'+record.name+'」：从第'+(reply[3]||1)+'点开始，速度'+speed.toFixed(1)+'m/s；实际完成状态见航迹区。',false,d);return true;
    }finally{state.busy=false;ctx.lock(false,false);render();}
  }
  async function archiveEvent(id,stage,message){
    const r=await ctx.fetch('/api/formation-runs/'+id+'/event',{method:'POST',credentials:'same-origin',headers:{'Content-Type':'application/json'},body:JSON.stringify({stage,message})});if(!r.ok)error('轨迹存档事件未确认');
  }
  async function createTrackArchive(record,index,nav,speed){
    if(record.source_height_reference!=='app_fused')return null;
    const f=nav.fields,at=f.indexOf('GIMBAL1'),g=at<0?[]:f.slice(at+1,at+6).map(Number);
    const reference={aircraft:index+1,lat:nav.lat,lon:nav.lon,alt:nav.alt,yaw:Number(f[19]),baseline_run_id:f[26]||'',gimbal:g.length===5&&g.every(Number.isFinite)&&g[0]===1&&g[4]>=0&&g[4]<=2500?{pitch:g[1],roll:g[2],yaw:g[3]}:{}};
    const body={kind:'track',shape:'单机航迹',height_reference:'app_fused',speed,spacing:3,reference,participants:[reference],jobs:[{aircraft:index+1,name:record.name,points:record.points}]};
    const r=await ctx.fetch('/api/formation-runs',{method:'POST',credentials:'same-origin',headers:{'Content-Type':'application/json'},body:JSON.stringify(body)}),data=await r.json();if(!r.ok)error(data.detail||'轨迹存档未保存，未执行');ctx.onArchive?.(data.run.id);return data.run.id;
  }
  async function transferAndExecute(record,index,speed=1){
    if(state.combined||state.busy)error('已有下发或执行操作正在处理');
    state.combined=true;render();let archiveId=null,accepted=false;
    try{
      const nav=await navigation(aircraft(index),record.source_height_reference);if(nav.flight!==2)error('飞机尚未报告在空中，未下发或执行');
      archiveId=await createTrackArchive(record,index,nav,speed);
      await transfer(record,index);sameSelection(record.id,index);
      if(archiveId)await archiveEvent(archiveId,'uploaded','IMPORTED和逐点读回校验一致');
      const result=await execute(record,index,speed);accepted=true;
      if(archiveId)await archiveEvent(archiveId,'accepted','执行请求已获载荷受理；服务器正在记录实际位置').catch(()=>ctx.log('er','飞行已受理，但归档受理事件未确认；采集器将以新执行遥测复核状态'));
      return result;
    }catch(e){if(archiveId&&!accepted)await archiveEvent(archiveId,'failed',String(e.message||e).slice(0,600)).catch(()=>{});throw e;}
    finally{state.combined=false;render();}
  }
  async function saveFromAircraft(d,name,count){
    let acquired=false;
    try{
      if(state.busy)error('航迹库正在处理其他操作');
      aircraft(d.i);ctx.checkIdle();state.busy=true;ctx.lock(true,false);acquired=true;render();
      message('正在从'+d.name+'读取「'+name+'」，只读取文件…',false,d);
      const read=await readPayload(d,name);if(read.count!==Number(count))error('设备航迹点数已变化，请刷新列表后重试');
      const result=await api('',{kind:'device',name,source_aircraft:d.i+1,source_fingerprint:read.fingerprint,height_reference:read.reference,points:read.points});
      await refresh(result.track.id);
      message('已把'+d.name+'「'+name+'」'+read.count+'点保存到服务器。请在航迹库选择执行机后下发。',false,d);return result.track;
    }catch(e){return failure(e,d);}finally{if(acquired){state.busy=false;ctx.lock(false,false);}render();}
  }
  async function refresh(selectId){
    const generation=++state.generation,result=await api('');if(generation!==state.generation)return state.tracks;state.tracks=result.tracks||[];
    if(state.dom){const select=state.dom.getElementById('libraryRoute'),previous=selectId||select.value;select.replaceChildren();for(const t of state.tracks){const option=state.dom.createElement('option');option.value=t.id;option.textContent=t.name+' · '+t.point_count+'点 · '+(t.source_aircraft?t.source_aircraft+'号机来源':'来源未标注');select.appendChild(option);}if(state.tracks.some(t=>t.id===previous))select.value=previous;}
    const id=selectId||(state.dom?state.dom.getElementById('libraryRoute').value:state.selected?.id)||state.tracks[0]?.id;
    const record=id?await api('/'+encodeURIComponent(id)):null;if(generation!==state.generation)return state.tracks;state.selected=record;render();
    if(result.errors?.length)message('有'+result.errors.length+'条服务器记录校验失败，未加载，请重新导入',true);
    return state.tracks;
  }
  function render(){
    if(!state.dom)return;quickRender();const $=id=>state.dom.getElementById(id),record=state.selected,busy=state.busy||state.combined;
    for(const id of ['libraryRoute','libraryExecutor','librarySpeed','libraryRefresh','libraryFile','libraryName','librarySource','libraryText','libraryValidate','libraryFormat','libraryCapture'])$(id).disabled=busy;
    $('libraryAdd').disabled=busy||!state.validation;
    const options=$('libraryExecutor').options;
    for(let i=1;i<options.length;i++){const d=ctx.drones()[i-1],online=d&&d.mode==='ws'&&d.ws?.readyState===1&&(!d.viaRelay||d.devOnline);options[i].textContent=(d?.name||i+'号机')+(online?' · App在线':' · 未连接');}
    const value=$('libraryExecutor').value,index=value===''?-1:Number(value),receipt=record?state.receipts.get(key(record,index)):null;
    let online=false;try{aircraft(index);online=true;}catch{}
    $('libraryTransfer').disabled=busy||!record?.executable||!online;
    $('libraryExecute').disabled=busy||!record?.executable||!online||!receipt||receipt.digest!==record.digest;
    $('libraryCount').textContent=state.tracks.length+'条服务器航迹';
    $('libraryDetails').textContent=record?(record.name+' · '+record.point_count+'点 · TRK v'+record.source_version+' · '+(record.executable?(record.source_height_reference==='app_fused'?'App上报融合绝对高度':record.source_height_reference==='simulator'?'仿真绝对高度（仅仿真导航可执行）':'RTK原生绝对高度'):record.unavailable_reason)):'尚无服务器航迹，请上传文件、手动输入或采集RTK航点。';
    $('libraryHeightNote').textContent=record?.source_height_reference==='app_fused'?'当前航迹使用App上报的融合绝对高度，执行机使用同一融合绝对高度字段；不使用原始RTK高度或起飞点相对高度替代。':record?.source_height_reference==='simulator'?'当前为仿真航迹：使用模拟器位置和绝对高度，仅可在明确启用仿真导航的进程执行；重启恢复真机模式。':'各机使用同一RTK原生绝对高度基准，不换算起飞点相对高，不用气压/融合高度替代。旧文件缺少RTK高度时仅供查看。';
    $('libraryReceipt').textContent=receipt?'已在'+ctx.drones()[index].name+'逐点校验保存，可执行。':'选择执行机后，用一个按钮完成下发、校验与执行。';
    $('libraryDownload').hidden=!record;$('libraryDownload').href=record?'/api/tracks/'+record.id+'/file':'#';
    const rows=$('libraryPreview');rows.replaceChildren();
    if(record)for(const [i,p] of record.points.entries()){const tr=state.dom.createElement('tr');for(const text of [i+1,p.lat.toFixed(7),p.lon.toFixed(7),Number.isFinite(p.alt)?p.alt.toFixed(3):'缺失',p.gp.toFixed(1),Number.isFinite(p.gyaw)?p.gyaw.toFixed(1):'未记录',Number.isFinite(p.groll)?p.groll.toFixed(1):'未记录',p.photo?'拍':'—']){const td=state.dom.createElement('td');td.textContent=String(text);tr.appendChild(td);}rows.appendChild(tr);}
  }
  function parsePoints(text){
    const lines=text.trim().split(/\r?\n/);if(!text.trim()||lines.length>200)error('请输入1～200行RTK航点');
    return lines.map((line,i)=>{const f=line.trim().split(/[，,\s]+/);if(f.length<3||f.length>5||f.some(x=>!x||!Number.isFinite(Number(x))))error('第'+(i+1)+'行应为纬度,经度,RTK绝对高度[,云台俯仰,拍照0/1]');return {lat:Number(f[0]),lon:Number(f[1]),alt:Number(f[2]),gp:Number(f[3]||0),photo:Number(f[4]||0)};});
  }
  function mount(document){
    state.dom=document;const $=id=>document.getElementById(id);
    $('libraryTransfer').textContent='下发、校验并执行';$('libraryTransfer').className='danger';$('libraryExecute').style.display='none';
    $('quickName').value=autoName();$('libraryName').value=autoName();
    $('quickSource').onchange=()=>{if(draft.points.length)return;$('quickSource').value=String(Number($('quickSource').value));draft.source=Number($('quickSource').value);quickRender();};
    $('quickName').oninput=()=>{draft.saved=false;quickRender();};
    $('quickAutoName').onclick=()=>{$('quickName').value=autoName(draft.source);draft.saved=false;quickRender();};
    $('quickCapture').onclick=quickCapture;$('quickSave').onclick=quickSave;
    $('quickUndo').onclick=()=>{if(draft.busy||state.busy)return;draft.points.pop();draft.saved=false;draft.revision++;if(!draft.points.length)draft.reference=null;quickRender();};
    $('quickClear').onclick=()=>{if(draft.busy||state.busy)return;ctx.confirm('清空本次打点','只清空本页尚未保存的航点，服务器和飞机里的航迹不会删除。',()=>{draft.points=[];draft.reference=null;draft.saved=false;draft.revision++;$('quickName').value=autoName(draft.source);quickMessage('已清空本次打点，可以开始新航迹。');quickRender();});};

    const input=()=>{state.validation=null;$('libraryValidation').textContent='请先校验格式，校验通过后才能添加。';render();};
    for(const id of ['libraryText','libraryName','librarySource','libraryFormat'])$(id).oninput=input;
    $('libraryFile').onchange=async()=>{try{const file=$('libraryFile').files[0];if(!file)return;if(file.size>262144)error('文件超过256KB');if(!/\.trk$/i.test(file.name))error('请选择.trk原生航迹文件');$('libraryFormat').value='file';$('libraryText').value=new TextDecoder('utf-8',{fatal:true}).decode(await file.arrayBuffer());const name=$('libraryText').value.split(/\r?\n/)[0].match(/(?:^|\s)name=([^\s]+)/)?.[1];if(name)$('libraryName').value=decodeURIComponent(name);input();}catch(e){input();failure(e);}};
    const importBody=()=>{const kind=$('libraryFormat').value;if(!$('libraryName').value.trim()&&kind!=='file')$('libraryName').value=autoName(Number($('librarySource').value));const name=$('libraryName').value.trim();if(name){const hint=nameHint(name);if(!hint.ok)error(hint.text);}const base={kind,name,source_aircraft:Number($('librarySource').value)};return ['rtk_points','simulator_points','app_points'].includes(kind)?{...base,points:parsePoints($('libraryText').value)}:{...base,content:$('libraryText').value};};
    $('libraryCapture').onclick=async()=>{try{if(state.busy)error('请等待当前操作完成');const source=Number($('librarySource').value);if(!source)error('请先选择采集来源机号');const d=aircraft(source-1),nav=await navigation(d,null,true);if($('libraryFormat').value!=='rtk_points'&&$('libraryFormat').value!=='simulator_points'&&$('libraryText').value.trim())error('请先清空文本，再切到RTK航点输入');const nextFormat=nav.reference==='app_fused'?'app_points':nav.reference==='simulator'?'simulator_points':'rtk_points';if($('libraryText').value.trim()&&$('libraryFormat').value!==nextFormat)error('导航来源已改变，请先清空航点，不能混合仿真高度和RTK高度');$('libraryFormat').value=nextFormat;$('libraryText').value+=($('libraryText').value.trim()?'\n':'')+[nav.lat.toFixed(7),nav.lon.toFixed(7),nav.alt.toFixed(3),0,0].join(',');input();message('已读取'+d.name+(nav.reference==='simulator'?'当前仿真航点':'当前RTK航点')+'；仅记录，未移动飞机。');}catch(e){failure(e);}};
    $('libraryValidate').onclick=async()=>{try{const body=importBody(),result=await api('/validate',body);state.validation=JSON.stringify(body);$('libraryValidation').textContent='格式校验通过：'+result.track.point_count+'点，TRK v'+result.track.source_version+'。'+(result.track.executable?'高度基准：RTK原生绝对高度。':'仅归档：缺少RTK绝对高度。');render();}catch(e){input();failure(e);}};
    $('libraryAdd').onclick=async()=>{try{const body=importBody();if(!state.validation||JSON.stringify(body)!==state.validation)error('内容已变化，请重新校验');const result=await api('',body);state.validation=null;await refresh(result.track.id);message('服务器航迹库已保存「'+result.track.name+'」，尚未下发到飞机。');}catch(e){failure(e);}};
    $('libraryRefresh').onclick=()=>refresh().catch(e=>failure(e));
    $('libraryRoute').onchange=()=>refresh($('libraryRoute').value).catch(e=>failure(e));$('libraryExecutor').onchange=render;
    const selection=()=>{const value=$('libraryExecutor').value;if(value==='')error('请先选择执行无人机');if(!state.selected)error('请先选择服务器航迹');return {record:state.selected,index:Number(value),speed:Number($('librarySpeed').value)};};
    $('libraryTransfer').onclick=()=>{try{const s=selection(),d=aircraft(s.index);ctx.confirm('下发、校验并执行 · '+d.name,'把「'+s.record.name+'」'+s.record.point_count+'点下发并逐点校验，成功后从第1点执行。速度'+s.speed+'m/s，请核对返向第1点的路径。',()=>{void transferAndExecute(s.record,s.index,s.speed).catch(e=>failure(e,d));});}catch(e){failure(e);}};
    $('libraryExecute').onclick=()=>{try{const s=selection(),d=aircraft(s.index);ctx.confirm('由'+d.name+'执行航迹','执行「'+s.record.name+'」'+s.record.point_count+'点，速度'+s.speed+'m/s。从第1点顺序回放，保持文件RTK绝对高度。',()=>{void execute(s.record,s.index,s.speed).catch(e=>failure(e,d));});}catch(e){failure(e);}};
    refresh().catch(e=>message('航迹库加载失败：'+e.message,true));ctx.setInterval?.(render,2000);
    quickMessage('打点模块已就绪：记录App位置、绝对高度与实际云台三轴姿态；姿态缺失或过期会提示，不使用默认角度。');
  }
  return {motionSequenceVersion:1,state,mount,refresh,transfer,execute,transferAndExecute,saveFromAircraft,readPayload,payloadPoints,matches,appNavigation,validName,parsePoints,navigation,autoName,nameHint,draft,quickCapture,quickSave,quickRender};
});
