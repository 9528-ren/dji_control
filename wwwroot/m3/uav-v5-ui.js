/* v5 uses the existing AI input and login/token; no second command panel. */
(() => {
  'use strict';
  const $=id=>document.getElementById(id),api=window.m3V5Executor;
  const mode=$('v5Model'),status=$('aiStatus'),json=$('v5Json');
  let draft=null,request=null,generation=0;
  const enabled=()=>mode.checked;
  const signature=()=>targetDrones().map(d=>d.i+1).sort((a,b)=>a-b).join(',');
  let progressState=null,displayedTaskId=null,stoppedTaskId=null,stopPending=false;
  const phases={planning:'模型规划',ready:'计划就绪',starting:'执行准备',checking:'状态核对',uploading:'上传航点',saving:'保存确认',saved:'已保存',verifying:'读回校验',dispatching:'下发执行',executing:'动作执行',stopping:'正在中止',stopped:'已确认中止',cancelled:'已取消后续步骤',stop_unconfirmed:'中止未确认',failed:'执行失败',completed:'执行完成'};
  function showProgress(update){
    progressState={startedAt:Date.now(),completedSteps:0,totalSteps:0,...progressState,...update};
    if(['completed','failed','stopped','cancelled','stop_unconfirmed'].includes(update.phase))progressState.endedAt=Date.now();
    renderProgress();
  }
  function renderProgress(){
    const panel=$('v5ProgressPanel'),p=progressState;
    panel.hidden=!enabled()||!p;if(!p)return;
    $('v5ProgressTitle').textContent=phases[p.phase]||'任务进度';
    const total=Math.max(0,Number(p.totalSteps)||0),done=Math.max(0,Math.min(total,Number(p.completedSteps)||0));
    $('v5TaskProgressRow').hidden=total===0;
    $('v5TaskProgress').max=Math.max(1,total);$('v5TaskProgress').value=done;
    $('v5TaskProgressText').textContent='动作已确认 '+done+'/'+total+'（'+(total?Math.round(done/total*100):0)+'%）';
    const bar=$('v5StageProgress'),known=Number.isFinite(p.current)&&Number.isFinite(p.total)&&p.total>0;
    if(known){bar.max=p.total;bar.value=Math.min(p.total,Math.max(0,p.current));}
    else bar.removeAttribute('value');
    $('v5StageProgressText').textContent=(p.label||phases[p.phase]||'等待回执')+(known?' · '+Math.round(Math.min(1,Math.max(0,p.current/p.total))*100)+'%':'');
    $('v5ProgressElapsed').textContent='已用时 '+Math.max(0,Math.floor(((p.endedAt||Date.now())-p.startedAt)/1000))+' 秒';
    const bad=['failed','stop_unconfirmed'].includes(p.phase);
    $('v5ProgressTitle').style.color=bad?'#ff8a95':p.phase==='completed'||p.phase==='stopped'?'#74d8a1':'#8fd7ff';
    panel.setAttribute('aria-busy',String(!!request||api.state.running||stopPending));
    $('v5Stop').disabled=stopPending||(!request&&!api.state.running);
  }
  function sleep(ms){return new Promise(resolve=>setTimeout(resolve,ms));}
  async function confirmTrackExit(targets){
    for(let attempt=0;attempt<4;attempt++){
      const results=await Promise.all(targets.map(async d=>{
        try{
          const f=await trkReadOnly(d,'STAT','',2000);
          return f?.[2]==='OK'&&f[10]==='1'&&['IDLE','ABORT','ERR','ERROR','FAILED','DONE'].includes(f[3])&&f[37]==='1';
        }catch{return false;}
      }));
      if(results.length&&results.every(Boolean))return true;
      if(attempt<3)await sleep(200);
    }
    return false;
  }
  async function stopTask(origin='网页中止按钮'){
    if(stopPending)return;
    const planning=!!request,running=api.state.running,targets=[...(api.state.active||[])],operation=api.state.operation;
    if(!planning&&!running)return;
    stoppedTaskId=displayedTaskId;stopPending=true;
    invalidate({keepProgress:true});
    if(!running){
      stopPending=false;showProgress({phase:'cancelled',label:'模型规划已取消，未下发动作',current:null,total:null});message('模型规划已取消，未下发动作');render();return;
    }
    api.cancel();showProgress({phase:'stopping',label:'已请求中止；停止后续下发，等待载荷退出确认'});render();
    try{
      if(!targets.length){showProgress({phase:'stopped',label:'已停止后续任务，尚未进入动作下发'});}
      else if(operation==='track'||operation==='formation'){
        const confirmed=await confirmTrackExit(targets);
        showProgress({phase:confirmed?'stopped':'stop_unconfirmed',label:confirmed?'载荷已确认航迹退出、控制权释放':'中止请求已发出，但未收到载荷退出确认；请查看遥控器当前状态'});
      }else{
        showProgress({phase:'cancelled',label:'已请求中止并取消后续步骤；当前'+(operation==='home'?'飞控返航':'动作')+'是否退出，请核对遥控器状态'});
      }
      message(progressState.label,progressState.phase==='stop_unconfirmed');
    }catch(e){showProgress({phase:'stop_unconfirmed',label:'中止结果未确认：'+e.message});message(progressState.label,true);}
    finally{if(stoppedTaskId&&running)void post('/api/ai/v5/events',{request_id:stoppedTaskId,stage:'cancelled',message:'中止来源：'+(typeof origin==='string'?origin:'网页中止按钮')+'；'+progressState.label}).catch(()=>{});stopPending=false;render();}
  }
  api.setProgressSink?.(p=>{
    if(p.taskId!==displayedTaskId||stoppedTaskId===p.taskId)return;
    showProgress(p);render();
  });
  setInterval(()=>{if(progressState&&!progressState.endedAt)renderProgress();},1000);

  function headers(){return {'Content-Type':'application/json'};}
  async function post(path,body,signal){
    const r=await fetch(path,{method:'POST',credentials:'same-origin',headers:headers(),body:JSON.stringify(body),signal});
    const d=await r.json().catch(()=>null);if(!r.ok)throw Error(d?.detail||'服务请求失败（HTTP '+r.status+'）');return d;
  }
  function message(text,bad=false){status.textContent=text;status.style.color=bad?'#ff8a95':'';}
  function render(){
    $('v5Details').hidden=!enabled();$('v5Run').disabled=!draft||!!request||api.state.running;
    $('v5Stop').disabled=stopPending||(!api.state.running&&!request);
    renderProgress();
    if(enabled()){$('aiGenerate').textContent=request?'v5模型分析中…':'v5生成决策JSON';$('aiExecute').hidden=true;}
  }
  function invalidate({keepProgress=false}={}){generation++;request?.abort();request=null;draft=null;json.textContent='';if(!keepProgress&&!api.state.running&&!stopPending){progressState=null;displayedTaskId=null;stoppedTaskId=null;}render();}
  async function generate(text=$('aiText').value,{auto=true}={}){
    if(api.state.running||stopPending){message('已有任务正在执行或等待中止回执，请稍后再生成',true);return;}
    invalidate();const sequence=generation,command=text.trim(),selected=signature();
    if(!command){message('请输入任务口令',true);return;}
    const controller=new AbortController();request=controller;showProgress({phase:'planning',label:'模型正在理解口令；尚未下发动作',current:null,total:null,totalSteps:0,completedSteps:0,startedAt:Date.now(),endedAt:null});render();message('v5模型正在理解口令并校验技能参数…');
    let autoPlan=null;const timeout=setTimeout(()=>controller.abort(),190000);
    try{
      const states=await Promise.all(drones.filter(d=>d.mode==='ws'||selected.split(',').includes(String(d.i+1))).map(async d=>{
        if(d.mode!=='ws')return {drone_id:d.i+1,airborne:null};
        const f=await trkReadOnly(d,'STAT','',4000);
        return {drone_id:d.i+1,airborne:f?.[2]==='OK'&&f[10]==='1'?(f[13]==='2'?true:f[13]==='0'?false:null):null};
      }));
      if(sequence!==generation)return;
      const data=await post('/api/ai/v5/plan',{text:command,selected_drone_ids:selected?selected.split(',').map(Number):[],state:states},controller.signal);
      api.validate(data);
      if(sequence!==generation)return;
      if(signature()!==selected)throw Error('参与机选择已改变，请重新生成');
      draft=data;displayedTaskId=data.request_id;stoppedTaskId=null;showProgress({phase:'ready',label:'计划已生成，等待执行',totalSteps:data.steps.length,completedSteps:0,current:null,total:null,endedAt:null});json.textContent=JSON.stringify(data,null,2);
      $('aiSteps').replaceChildren(...data.steps.map(s=>{const li=document.createElement('li');li.textContent=s.target.drone_ids.join('、')+'号机 · '+s.skill+' '+JSON.stringify(s.params);return li;}));
      message('v5已生成'+data.steps.length+'步。核对JSON和目标机后，点「执行v5计划」；执行器会按回执逐步推进。 '+data.note);
      if(auto&&$('v5Auto').checked)autoPlan=data.request_id;
    }catch(e){if(sequence===generation){const reason=e.name==='AbortError'?'模型请求已取消或超时，未下发动作':e.message;showProgress({phase:'failed',label:reason,current:null,total:null});message(reason,true);}}
    finally{clearTimeout(timeout);if(request===controller){request=null;render();}}
    if(autoPlan&&draft?.request_id===autoPlan&&sequence===generation&&enabled())await run();
  }
  async function run(){
    const plan=draft;if(!plan||api.state.running||stopPending)return;
    displayedTaskId=plan.request_id;stoppedTaskId=null;showProgress({phase:'starting',label:'准备执行任务',startedAt:Date.now(),endedAt:null,totalSteps:plan.steps.length,completedSteps:0,current:null,total:null});
    if(Date.now()/1000-plan.created_at>300){invalidate();message('计划超过5分钟，请重新生成',true);return;}
    const speed=Number($('v5Speed').value);
    try{const running=api.execute(plan,{speed});render();await running;if(stoppedTaskId!==plan.request_id)message('v5任务全部完成（已核对回执和状态）');}
    catch(e){if(stoppedTaskId!==plan.request_id){showProgress({phase:'failed',label:e.message,current:null,total:null});message('v5任务停止：'+e.message,true);window.alert('v5任务未完成：'+e.message);}}
    finally{draft=null;render();}
  }
  // Window capture runs before the old input's capture handlers. This prevents
  // formation/regex/old-model branches from handling the same v5 click twice.
  window.addEventListener('click',e=>{
    if(!enabled())return;const id=e.target.closest?.('button')?.id;
    if(id==='aiGenerate'||id==='aiExecute'){e.preventDefault();e.stopImmediatePropagation();if(id==='aiGenerate')void generate();return;}
    if(['btnVoiceStop','chAbort','btnTrkAbort','formationStop'].includes(id)){void stopTask();}
  },true);
  $('v5Run').onclick=run;$('v5Stop').onclick=stopTask;
  $('aiText').addEventListener('input',()=>{if(enabled())invalidate();});
  mode.onchange=()=>{if(api.state.running){mode.checked=true;message('执行中不能切换模型，请先停止',true);return;}invalidate();$('fbUseModel').disabled=enabled();if(!enabled()){$('aiGenerate').textContent=$('fbUseModel').checked?'生成计划':'直接解析队形';$('aiSteps').replaceChildren();message('已切回原有任务入口');}else message('v5模型入口已启用：语音和文字都先生成决策JSON');render();};
  window.m3V5Voice={enabled,onVoice(text,dry){
    if(!enabled())return false;
    if(/^(?:停止|中止|取消)(?:任务)?[。！!]*$/.test(text.replace(/\s/g,''))){if(!dry)void stopTask();voiceLog('v5',dry?'试听：停止任务，未下发':'已请求停止v5任务或规划');return true;}
    $('aiPlanner').open=true;$('aiText').value=text.slice(0,2000);
    voiceLog('v5',dry?'试听：仅生成JSON，不执行':$('v5Auto').checked?'识别结果交给v5规划，校验通过后自动执行':'识别结果交给v5规划，核对后点执行');void generate($('aiText').value,{auto:!dry});return true;
  }};
  // The executor persists each event before advancing to the next step.
  api.setEventSink(body=>post('/api/ai/v5/events',body).then(()=>{
    if(body.request_id===displayedTaskId&&stoppedTaskId!==body.request_id){message(body.message,['failed','cancelled'].includes(body.stage));render();}
  }));
  window.addEventListener('beforeunload',e=>{if(api.state.running){e.preventDefault();e.returnValue='任务仍在执行，请先停止并核对回执';}});
  const provider=document.createElement('span');provider.style.cssText='font-size:12px;color:#8293ae;margin-left:8px';mode.closest('label').appendChild(provider);
  async function refreshProvider(){try{const r=await fetch('/api/ai/v5/status',{credentials:'same-origin'});if(!r.ok)throw Error();const d=await r.json();provider.textContent=d.ready?'推理：台式机 GPU'+(d.busy?'（忙碌）':'（在线）'):'推理：台式机离线';provider.style.color=d.ready?'#74d8a1':'#ffb570';}catch{provider.textContent='推理状态暂不可用';}}
  if(enabled())$('fbUseModel').disabled=true;
  void refreshProvider();setInterval(refreshProvider,30000);
  render();
})();
