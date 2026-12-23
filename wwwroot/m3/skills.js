/* The Python runtime owns validation/execution; this adapter only carries its TRK packets. */
(() => {
  const style=document.createElement('style');
  style.textContent=`
    #skillPlanSteps{list-style:none;padding-left:0;margin:8px 0;display:flex;flex-direction:column;gap:5px}
    #skillPlanSteps li.step-item{display:flex;align-items:center;gap:8px;padding:6px 8px;border-radius:7px;background:#0b1322;border:1px solid rgba(34,48,74,.75);font-size:12.5px;line-height:1.4}
    #skillPlanSteps li.step-item.is-running{border-color:#38c8ff;background:rgba(56,200,255,.11)}
    #skillPlanSteps li.step-item.is-active{border-color:#ffb648;background:rgba(255,182,72,.09)}
    #skillPlanSteps li.step-item.is-done{border-color:rgba(47,231,169,.38);background:rgba(47,231,169,.06)}
    #skillPlanSteps li.step-item.is-failed{border-color:rgba(255,93,108,.65);background:rgba(255,93,108,.10)}
    .step-badge{flex:0 0 auto;font-size:11px;font-weight:600;padding:2px 7px;border-radius:999px;white-space:nowrap;border:1px solid transparent}
    .step-badge.pending{color:#8fa3bf;background:rgba(143,163,191,.12);border-color:rgba(143,163,191,.3)}
    .step-badge.waiting{color:#7e92b0;background:rgba(126,146,176,.10);border-color:rgba(126,146,176,.22)}
    .step-badge.running{color:#70dbff;background:rgba(56,200,255,.18);border-color:rgba(56,200,255,.55)}
    .step-badge.rth{color:#ffd573;background:rgba(255,182,72,.22);border-color:rgba(255,182,72,.65)}
    .step-badge.active{color:#ffd573;background:rgba(255,182,72,.16);border-color:rgba(255,182,72,.5)}
    .step-badge.done{color:#5ef0be;background:rgba(47,231,169,.16);border-color:rgba(47,231,169,.48)}
    .step-badge.failed{color:#ff8a95;background:rgba(255,93,108,.18);border-color:rgba(255,93,108,.55)}
    .step-badge.cancelled{color:#9aa8be;background:rgba(154,168,190,.12);border-color:rgba(154,168,190,.3)}
    .step-text{flex:1 1 auto;min-width:0;overflow-wrap:anywhere}
  `;
  document.head.appendChild(style);
  const card=document.createElement('section');card.className='card pri';card.id='skillCard';
  card.innerHTML=`<h2>统一技能 · 仿真模拟 / 实机</h2><div class="bd">
    <div class="row" style="justify-content:space-between;flex-wrap:wrap;gap:6px">
      <span id="skillModeBadge" class="badge">未连接（点击右侧开启仿真）</span>
      <span style="display:flex;gap:6px;flex-wrap:wrap">
        <button type="button" id="skillSim3Btn" class="mini">一键开启3机仿真</button>
        <button type="button" id="skillSimResetBtn" class="mini">重置仿真</button>
      </span>
    </div>
    <div class="hint">支持全部13个技能与7个基础飞行动作（起飞/移动/转向/悬停/降落/返航），目标支持1–3号机。</div>
    <div class="row" id="skillTargets"></div>
    <div class="row"><strong>自然语言任务</strong><span id="skillModel" class="badge">检查Qwen…</span></div>
    <textarea id="skillCommand" rows="3" maxlength="1000" aria-label="自然语言任务" placeholder="例如：1号机、2号机、3号机起飞5m，然后3机一起向右旋转45度，向前飞行10m，并以1号机为基准，组成上下编队；解散编队；3架飞机返航" style="width:100%;font:inherit;background:#0c1220;color:var(--txt);border:1px solid var(--line);border-radius:8px;padding:10px;resize:vertical"></textarea>
    <div class="row"><button id="skillPlan">生成任务计划</button><button id="skillPlanRun" disabled>确认执行计划</button><button id="skillPlanCancel" class="danger" disabled>取消/解散当前任务</button></div>
    <div id="skillPlanMessage" class="hint" role="status">输入指令，先查看模型计划，再确认执行。Ctrl+Enter生成计划。</div>
    <ol id="skillPlanSteps"></ol>
    <details id="skillPlanDetails"><summary>模型输出与执行回执</summary><pre id="skillPlanResult" style="white-space:pre-wrap;overflow-wrap:anywhere;max-height:300px;overflow:auto;font-size:12px"></pre></details>
    <details><summary>按参数调用单个技能</summary>
    <label>技能<select id="skillName" style="width:100%"></select></label>
    <div id="skillDescription" class="hint"></div><div id="skillFields" class="grid2"></div>
    <div class="row"><button id="skillPreview">预览技能</button><button id="skillExecute" disabled>确认调用技能</button>
    <button id="skillStatus">查询技能状态</button><button id="skillStop" class="danger">停止协同任务</button></div>
    <div id="skillMessage" class="hint" role="status">正在连接技能服务…</div>
    <pre id="skillResult" style="white-space:pre-wrap;overflow-wrap:anywhere;max-height:320px;overflow:auto;font-size:12px"></pre>
    </details>
  </div>`;
  document.querySelector('.ctrl').prepend(card);
  const el=id=>document.getElementById(id), bindings=new Map(), visualLeases=new Map();
  el('skillSim3Btn')?.addEventListener('click',()=>window.m3Sim?.enableSimCount(3));
  el('skillSimResetBtn')?.addEventListener('click',()=>window.m3Sim?.resetScene());
  window.m3Sim?.syncUi();
  let catalog={}, session=null, sessionPromise=null, draft=null, fleetLease=null, fleetLeader=null, preemption=null, ioBusy=false, heartbeatBusy=false, delivering=false, closing=false, lastIoOk=0;
  let naturalDraft=null, activePlan=null, planning=false, planPollBusy=false;
  const targetInputs=[];
  for(let i=1;i<=3;i++){
    const label=document.createElement('label');label.className='chk';
    const input=document.createElement('input');input.type='checkbox';input.checked=i===1;input.dataset.aircraft=i;
    input.addEventListener('change',()=>{invalidate();invalidateNatural();});targetInputs.push(input);label.append(input,`${i}号机`);el('skillTargets').append(label);
  }
  const message=text=>{el('skillMessage').textContent=text;};
  const show=result=>{el('skillResult').textContent=JSON.stringify(result,null,2);};
  function invalidate(){draft=null;el('skillExecute').disabled=true;}
  async function api(path,data={},key=session){
    const response=await fetch('/api/skills/'+path,{method:'POST',headers:{'Content-Type':'application/json',...(key?{'X-Skill-Session':key}:{})},body:JSON.stringify(data)});
    const result=await response.json();
    if(!response.ok)throw Object.assign(Error(result.detail||result.error||`HTTP ${response.status}`),{response:result});
    return result;
  }
  async function getSession(){
    if(!session){
      if(!sessionPromise)sessionPromise=api('session').then(result=>{session=result.session_id;}).finally(()=>{sessionPromise=null;});
      await sessionPromise;
    }
  }
  function isIdle(){return !activePlan&&!fleetLease&&!visualLeases.size&&!preemption;}
  async function resetSession(key){
    if(session===key){
      session=null;bindings.clear();fleetLease=null;fleetLeader=null;visualLeases.clear();lastIoOk=0;invalidate();invalidateNatural();
      if(activePlan){planMessage('技能连接已关闭，计划不再继续；请核对设备状态。');activePlan=null;el('skillPlan').disabled=false;el('skillPlanCancel').disabled=true;}
    }
    if(key){try{await api('close',{},key);}catch(_){}}
  }
  async function withIdleSession(action){
    // Recovery is strictly limited to new, non-executing requests while idle.
    // It never restores an expired flight lease or replays a previous execution.
    const canRecover=isIdle();
    if(canRecover&&session&&bindings.size&&lastIoOk&&Date.now()-lastIoOk>1500){
      await resetSession(session);
    }
    await getSession();
    let requestSession=session;
    try{
      return {session:requestSession,result:await action(requestSession)};
    }catch(error){
      if(error.response?.error!=='session_expired')throw error;
      await resetSession(requestSession);
      if(!canRecover||!isIdle()){
        throw Object.assign(Error('旧会话已过期，原有持续任务已终止；请核对设备状态后再重新发起任务。'),{response:error.response});
      }
      await getSession();
      requestSession=session;
      return {session:requestSession,result:await action(requestSession)};
    }
  }
  const planMessage=text=>{el('skillPlanMessage').textContent=text;};
  function invalidateNatural(){naturalDraft=null;el('skillPlanRun').disabled=true;}
  const ACTION_TITLES={takeoff:'起飞',land:'降落',return_home:'返航',relative_move:'相对移动',rotate:'转向',hover:'悬停',wait:'等待'};
  const DIR_LABELS={forward:'前',backward:'后',left:'左',right:'右',up:'上',down:'下',north:'正北',south:'正南',east:'正东',west:'正西',northeast:'东北',southeast:'东南',southwest:'西南',northwest:'西北'};
  function describe(node){
    if(Array.isArray(node))return node.map(describe).join('；');
    if(node.action){
      const title=ACTION_TITLES[node.action]||node.action;
      const p=node.params||{};
      let extra='';
      if(node.action==='takeoff'&&p.target_height_m!=null)extra=`目标高度 ${p.target_height_m}米`;
      else if(node.action==='relative_move')extra=`向${DIR_LABELS[p.direction]||p.direction} ${p.distance_m}米`;
      else if(node.action==='rotate')extra=p.heading_deg!=null?`朝向 ${p.heading_deg}°`:`${p.direction==='left'?'左转':'右转'} ${p.angle_deg??90}°${p.angle_deg==null?'（默认）':''}`;
      else if((node.action==='hover'||node.action==='wait')&&p.duration_s!=null)extra=`${p.duration_s}秒`;
      else if(Object.keys(p).length)extra=JSON.stringify(p);
      return `${title} · ${node.ids.join('、')}号机${extra?' · '+extra:''}`;
    }
    const name=node.skill||node.op,args=node.args||Object.fromEntries(Object.entries(node).filter(([key])=>!['op','ids'].includes(key)));
    return `${catalog[name]?.title||name} · ${node.ids.join('、')}号机${Object.keys(args).length?' · '+JSON.stringify(args):''}`;
  }
  function stepUnits(steps){
    const result=[];
    for(const step of steps){
      if(step.op==='escort'&&result.length&&Array.isArray(result[result.length-1]))result[result.length-1].push(step);
      else if(step.op==='escort')result.push([step]);
      else result.push(step);
    }
    return result;
  }
  function stepStatusMeta(unit,index,jobState){
    if(!jobState)return {cls:'pending',rowCls:'',label:'待确认'};
    const receipts=jobState.receipts||[];
    const entry=receipts[index];
    const isRth=!Array.isArray(unit)&&unit.action==='return_home';
    const isFormation=!Array.isArray(unit)&&unit.op==='formation';
    if(entry){
      if(entry.status==='completed')return {cls:'done',rowCls:'is-done',label:'✓ 已完成'};
      if(entry.status==='active'){
        if(jobState.status==='active'){
          if(isFormation&&jobState.fleet_status==='holding')return {cls:'active',rowCls:'is-active',label:'● 队形保持中'};
          if(isFormation&&jobState.fleet_status==='running')return {cls:'running',rowCls:'is-running',label:'▶ 编队汇聚中…'};
          return {cls:'active',rowCls:'is-active',label:'● 持续运行中'};
        }
        if(jobState.status==='completed')return {cls:'done',rowCls:'is-done',label:'✓ 已完成'};
        if(jobState.status==='failed')return {cls:'failed',rowCls:'is-failed',label:'✗ 失败'};
        return {cls:'cancelled',rowCls:'',label:'■ 已结束'};
      }
      if(entry.status==='accepted'){
        if(jobState.status==='running'){
          return isRth?{cls:'rth',rowCls:'is-active',label:'▶ 返航中(最高优先)'}:{cls:'running',rowCls:'is-running',label:'▶ 执行中…'};
        }
        if(jobState.status==='failed')return {cls:'failed',rowCls:'is-failed',label:'✗ 失败'};
        if(jobState.status==='cancelled'||jobState.status==='preempted')return {cls:'cancelled',rowCls:'',label:'■ 已中止'};
        if(jobState.status==='completed')return {cls:'done',rowCls:'is-done',label:'✓ 已完成'};
      }
    }
    if(jobState.status==='running'||jobState.status==='active')return {cls:'waiting',rowCls:'',label:'○ 等待中'};
    return {cls:'cancelled',rowCls:'',label:'— 未执行'};
  }
  function renderPlan(steps,jobState=null){
    el('skillPlanSteps').replaceChildren();
    const units=stepUnits(steps||[]);
    units.forEach((unit,index)=>{
      const item=document.createElement('li');
      const meta=stepStatusMeta(unit,index,jobState);
      item.className='step-item'+(meta.rowCls?' '+meta.rowCls:'');
      const badge=document.createElement('span');
      badge.className='step-badge '+meta.cls;
      badge.textContent=meta.label;
      const text=document.createElement('span');
      text.className='step-text';
      text.textContent=`${index+1}. ${describe(unit)}`;
      item.append(badge,text);
      el('skillPlanSteps').append(item);
    });
  }
  function isReturnHomeSteps(steps){return Array.isArray(steps)&&steps.length>0&&steps.every(s=>s&&s.action==='return_home');}
  function isReturnHomeBusy(){return Boolean(activePlan?.returnHomeActive||drones.some(d=>d.sim?.rthActive));}
  function isContinuousPlanActive(){return Boolean(activePlan&&activePlan.status==='active'&&!activePlan.returnHomeActive);}
  async function generatePlan(){
    if(isReturnHomeBusy())throw Error('返航任务优先级最高，正在执行返航，不可被其他任务打断。');
    if(planning)throw Error('模型正在规划中，请稍候。');
    invalidateNatural();const text=el('skillCommand').value.trim();
    const selected=targetInputs.filter(input=>input.checked).map(input=>+input.dataset.aircraft);
    if(!text)throw Error('请输入自然语言指令。');
    if(activePlan&&!isContinuousPlanActive()){
      throw Error('请先完成或取消当前正在执行的有限步骤任务。');
    }
    planning=true;el('skillPlan').disabled=true;planMessage('Qwen正在理解指令并生成技能计划…');
    try{
      const {session:requestSession,result}=await withIdleSession(
        key=>api('plan',{text,selected_ids:selected},key)
      );
      if(session!==requestSession){planMessage('连接已改变，请重新生成计划。');return;}
      if(text!==el('skillCommand').value.trim()||JSON.stringify(selected)!==JSON.stringify(targetInputs.filter(input=>input.checked).map(input=>+input.dataset.aircraft))){
        planMessage('指令或目标已改变，请重新生成计划。');return;
      }
      naturalDraft={...result,session:requestSession};renderPlan(result.steps,null);el('skillPlanResult').textContent=JSON.stringify(result,null,2);
      el('skillPlanRun').disabled=!result.steps.length;
      const handoverHint=isContinuousPlanActive()?'（确认后将自动结束当前持续保持任务并执行新计划）':'';
      planMessage(result.steps.length?`Qwen已生成${result.steps.length}步计划，用时${(result.model_ms/1000).toFixed(2)}秒。请核对目标、顺序与参数。${handoverHint}`:result.clarification);
    }finally{planning=false;el('skillPlan').disabled=isReturnHomeBusy()||(Boolean(activePlan)&&!isContinuousPlanActive());}
  }
  async function confirmPlan(){
    if(isReturnHomeBusy())throw Error('返航任务优先级最高，正在执行返航，不可被其他任务打断。');
    const plan=naturalDraft;if(!plan)throw Error('请先生成新的计划。');
    const isRthPlan=isReturnHomeSteps(plan.steps);
    if(activePlan&&!isContinuousPlanActive()){
      throw Error('请先完成或取消当前正在执行的任务。');
    }
    const confirmSession=plan.session||session;
    if(!confirmSession||session!==confirmSession){
      invalidateNatural();
      throw Error('旧会话已过期或已重置，请重新生成任务计划后再确认执行。');
    }
    const ids=new Set(plan.steps.flatMap(node=>[...node.ids,...(node.leader?[node.leader]:[])]));
    let preview;
    try{
      for(const id of ids)await bind(id,confirmSession,isRthPlan?'return_home':null);
      preview=await api('plan-preview',{plan_id:plan.plan_id},confirmSession);
    }catch(error){
      if(error.response?.error==='session_expired'){
        await resetSession(confirmSession);
        throw Object.assign(Error('旧会话已过期，请重新生成任务计划后再确认执行。'),{response:error.response});
      }
      throw error;
    }
    const connections=[...ids].map(id=>({id,ref:connection(drones[id-1]),mode:drones[id-1].mode}));
    confirmAction('确认自然语言计划 · '+(preview.mode==='sim'?'仿真':'实机'),
      preview.steps.map((node,index)=>`${index+1}. ${describe(node)}`).join('\n')+(isContinuousPlanActive()?'\n确认后将自动结束当前持续保持任务（如编队/跟踪）并执行新计划。':'')+(preview.mode==='ws'?'\n将向真实设备投递上述任务。':'\n仅在离线仿真设备上执行。'),
      planCaught(async()=>{
        if(plan!==naturalDraft||session!==confirmSession||connections.some(({id,ref,mode})=>ref!==connection(drones[id-1])||mode!==drones[id-1].mode))throw Error('计划或设备连接已改变，请重新预览。');
        for(const b of bindings.values())b.suspended=false;
        try{
          const result=await api('plan-execute',{preview_id:preview.preview_id},confirmSession);
          if(isRthPlan||isContinuousPlanActive()){fleetLease=null;visualLeases.clear();}
          activePlan={id:result.job_id,status:'running',leader:null,cancelRequested:false,session:confirmSession,returnHomeActive:isRthPlan,steps:preview.steps};
          renderPlan(preview.steps,{status:'running',index:0,receipts:[{status:'accepted'}]});
          invalidateNatural();
          el('skillPlan').disabled=true;
          el('skillPlanCancel').disabled=isRthPlan;
          planMessage(isRthPlan?'返航任务已启动（最高优先级，执行期间不可被其他任务打断）…':'计划已受理，正在按顺序执行并等待各步完成…');
        }catch(error){
          if(error.response?.error==='session_expired'){
            await resetSession(confirmSession);
            throw Object.assign(Error('旧会话已过期，未执行计划；请重新生成任务计划。'),{response:error.response});
          }
          throw error;
        }
      }),'确认执行计划');
  }
  el('skillCommand').addEventListener('input',invalidateNatural);
  function planCaught(action){return async()=>{try{await action();}catch(error){planMessage(error.message);if(error.response)el('skillPlanResult').textContent=JSON.stringify(error.response,null,2);}};}
  el('skillCommand').addEventListener('keydown',event=>{if(event.ctrlKey&&event.key==='Enter'){event.preventDefault();void planCaught(generatePlan)();}});
  el('skillPlan').onclick=planCaught(generatePlan);
  el('skillPlanRun').onclick=planCaught(confirmPlan);
  el('skillPlanCancel').onclick=planCaught(async()=>{
    const job=activePlan;if(!job)return;
    if(job.returnHomeActive)throw Error('返航任务优先级最高，执行期间不可取消或打断。');
    const cancelSession=job.session||session;
    job.cancelRequested=true;
    try{
      await api('plan-cancel',{job_id:job.id},cancelSession);planMessage('正在取消计划并核对停止回执…');
    }catch(error){
      if(error.response?.error==='session_expired'){await resetSession(cancelSession);return;}
      throw error;
    }
  });
  async function modelStatus(){
    try{
      const response=await fetch('/api/skills/model-status');const result=await response.json();
      const label=result.model_label||result.model||'Qwen';
      el('skillModel').textContent=result.ready?`${label} 就绪`:'Qwen未就绪';
      el('skillModel').className='badge '+(result.ready?'live':'dead');
      el('skillModel').title=result.ready?`${label} Q8_0权重已核验，思考关闭${result.prompt_file?' · Prompt: '+result.prompt_file:''}`:result.error||'请检查模型服务';
    }catch(_){el('skillModel').textContent='模型服务不可用';}
  }
  void modelStatus();setInterval(modelStatus,15000);
  function connection(d){return d.mode==='sim'?d.sim:d.ws;}
  function isOnline(d){return d.mode==='sim'||d.mode==='ws'&&d.ws?.readyState===1&&(!d.viaRelay||d.devOnline);}
  async function bind(id,expectedSession=null,priority=null){
    if(!expectedSession){await getSession();expectedSession=session;}
    if(session!==expectedSession)throw Error('会话已重置，请重新操作。');
    const drone=drones[id-1];
    if(!isOnline(drone))throw Error(`${id}号机未连接，请先连接该机或开启演示。`);
    const previous=bindings.get(id);
    if(previous&&previous.ref===connection(drone)&&previous.mode===drone.mode)return previous;
    if(previous)throw Error('设备连接已改变，请刷新网页后重新预览。');
    const ref=connection(drone),mode=drone.mode;
    const body={aircraft_id:id,generation:crypto.randomUUID(),mode,...(priority?{priority}:{})};
    const result=await api('bind',body,expectedSession);
    if(session!==expectedSession)throw Error('会话已重置，请重新操作。');
    if(ref!==connection(drone)||mode!==drone.mode)throw Error('绑定期间连接已改变。');
    const binding={id:result.binding,ref,mode,lines:[],drone};bindings.set(id,binding);
    lastIoOk=Date.now();
    return binding;
  }
  function fields(){
    invalidate();el('skillFields').replaceChildren();
    const spec=catalog[el('skillName').value];if(!spec)return;
    el('skillDescription').textContent=spec.description;
    for(const [name,field] of Object.entries(spec.fields)){
      if(name==='ids')continue;
      const label=document.createElement('label');label.textContent=({enabled:'开启识别',target_id:'目标人员编号',speed_mps:'速度（米/秒）',height_fraction:'目标画面高度比例',heading_deg:'罗盘航向（度）',role:'预设机号',leader:'领机',shape:'队形',side:'伴飞侧',spacing:'间距（米）'})[name]||name;
      let input;
      if(field.enum){
        input=document.createElement('select');
        if(name==='role'&&!(spec.required||[]).includes(name)){
          const option=document.createElement('option');option.value='';option.textContent='沿用已锁定机号';input.append(option);
        }
        for(const value of field.enum){const option=document.createElement('option');option.value=value;option.textContent=({triangle:'三角',line:'横队',column:'纵队',v:'人字',vertical:'上下',left:'左侧',right:'右侧',both:'左右两侧'})[value]||String(value);input.append(option);}
      }else{
        input=document.createElement('input');input.type=field.type==='boolean'?'checkbox':'number';
        if(field.type==='boolean')input.checked=true;
        else{input.step=field.type==='integer'?'1':'any';if(field.minimum!==undefined)input.min=field.minimum;if(field.maximum!==undefined)input.max=field.maximum;}
        if(name==='spacing')input.value=4;
        if(name==='heading_deg')input.value=0;
      }
      input.dataset.param=name;input.addEventListener('change',invalidate);input.addEventListener('input',invalidate);
      input.style.width=field.type==='boolean'?'auto':'100%';label.append(input);el('skillFields').append(label);
    }
  }
  function step(){
    const name=el('skillName').value,spec=catalog[name];
    const ids=targetInputs.filter(input=>input.checked).map(input=>+input.dataset.aircraft);
    if(!ids.length)throw Error('请选择技能目标机。');
    const args={};
    for(const input of el('skillFields').querySelectorAll('[data-param]')){
      const key=input.dataset.param,field=spec.fields[key];
      if(field.type==='boolean')args[key]=input.checked;
      else if(input.value!=='')args[key]=field.type==='string'?input.value:Number(input.value);
    }
    return name==='formation'||name==='escort'?{op:name,ids,...args}:{skill:name,ids,args};
  }
  async function preview(){
    invalidate();const call=step();const ids=new Set(call.ids);
    if(call.leader)ids.add(call.leader);
    const {session:previewSession,result}=await withIdleSession(async key=>{
      for(const id of ids)await bind(id,key);
      // Give the normal 1Hz aircraft broadcast time to reach the runtime.
      if(call.op)message('正在校验实时位置、统一高程和航迹间距…');
      return await api('preview',{step:call},key);
    });
    if(session!==previewSession)throw Error('连接已改变，请重新预览。');
    draft=result;
    draft.session=previewSession;
    show(draft);
    if(draft.routes){
      chState.previews=Object.entries(draft.routes).map(([id,route])=>({name:`技能 · ${id}号机`,color:drones[+id-1].color,
        pts:route.map(p=>({lat:p.lat,lon:p.lon,h:p.relative??p.absolute-route[0].ground}))}));
      mv.dirty=true;
    }
    draft.connections=[...ids].map(id=>({id,ref:connection(drones[id-1]),mode:drones[id-1].mode}));
    message(`${draft.mode==='sim'?'演示':'实机'}计划已生成，20秒内确认调用。`);
    el('skillExecute').disabled=false;
  }
  async function execute(){
    if(isReturnHomeBusy())throw Error('返航任务优先级最高，正在执行返航，不可被其他技能打断。');
    const plan=draft;if(!plan)throw Error('请先预览技能。');
    const execSession=plan.session||session;
    if(!execSession||session!==execSession)throw Error('会话已改变，请重新预览。');
    if(plan.connections.some(({id,ref,mode})=>ref!==connection(drones[id-1])||mode!==drones[id-1].mode))throw Error('连接已改变，请重新预览。');
    invalidate();message('正在调用 Python 技能运行时，等待机载回执…');
    for(const binding of bindings.values())binding.suspended=false;
    let result;
    try{
      result=await api('execute',{preview_id:plan.preview_id},execSession);
    }catch(error){
      if(error.response?.error==='session_expired'){
        await resetSession(execSession);
        throw Object.assign(Error('旧会话已过期，未执行技能；请重新预览后再确认调用。'),{response:error.response});
      }
      throw error;
    }
    show(result);
    for(const [id,receipt] of Object.entries(result.aircraft||{})){
      if(receipt.lease_id){visualLeases.set(+id,receipt.lease_id);drones[+id-1].skillManaged=true;}
      else if(['visual_stop','flight_stop'].includes(plan.step.skill)||plan.step.skill==='person_detect'&&plan.step.args.enabled===false){visualLeases.delete(+id);}
    }
    if(result.fleet?.lease_id){fleetLease=result.fleet.lease_id;fleetLeader=plan.step.leader;}
    const failed=Object.values(result.aircraft||{}).some(receipt=>receipt.error||receipt.accepted===false);
    message(failed?'部分技能调用失败，请查看各机错误；不会自动重发。':'已收到回执。受理与完成分别显示；持续任务由本页每秒续租。');
  }
  function caught(action){return async()=>{try{await action();}catch(error){message(error.message);}};}
  el('skillName').addEventListener('change',fields);
  el('skillPreview').onclick=caught(preview);
  el('skillExecute').onclick=caught(async()=>{
    const plan=draft;if(!plan)throw Error('请先预览技能。');
    confirmAction('确认技能调用 · '+(plan.mode==='sim'?'演示':'实机'),
      `${catalog[plan.step.skill||plan.step.op].title}，目标：${plan.step.ids.join('、')}号机。${plan.mode==='ws'?'将向真实设备投递指令。':'仅更新演示设备。'}`,
      caught(execute),'确认调用');
  });
  el('skillStatus').onclick=caught(async()=>{
    const {result}=await withIdleSession(key=>api('status',{},key));
    show(result);message('已读取机载技能状态。');
  });
  el('skillStop').onclick=caught(async()=>{
    fleetLease=null;
    const stopSession=session;
    if(!stopSession){message('当前没有活动技能会话。');return;}
    try{
      show(await api('stop',{},stopSession));message('协同任务停止结果见回执。');
    }catch(error){
      if(error.response?.error==='session_expired'){await resetSession(stopSession);message('旧会话已过期，协同连接已关闭；请核对设备状态。');return;}
      throw error;
    }
  });
  window.m3Skills={
    receive(drone,line){
      const b=bindings.get(drone.i+1);
      if(b&&b.ref===connection(drone)&&b.mode===drone.mode&&/^(TRK,|VDET,|POS,|NAV3,|FLT,|RTK,)/.test(line)){
        if(b.lines.length<200)b.lines.push(line.replace(/\r$/,''));
      }
    },
    beforeSend(drone,line){
      if(delivering)return true;
      const isRthCmd=line==='GO_HOME'||line==='GO_HOME_RTK';
      const mutating=/^(?:TAKEOFF|LANDING|GO_HOME|MOVE_|TRK,[^,]+,(?:VOICE(?:_LATEST)?,(?!STATUS(?:,|$))|FOLLOW_START|FOLLOW_RECON|EXEC|ABORT|TRACK_STOP|CANCEL_BRAKE))/;
      if(!isRthCmd&&(drone.sim?.rthActive||activePlan?.returnHomeActive)&&mutating.test(line)){
        message('返航任务优先级最高，正在执行返航，禁止被其他任务打断。');
        planMessage('返航任务优先级最高，正在执行返航，禁止被其他任务打断。');
        return false;
      }
      // Moving only the leader is the normal way to lead formation/escort.
      // Landing, return-home and commands to followers still preempt the fleet.
      if(fleetLease&&drone.i+1===fleetLeader&&/^MOVE_(FORWARD|BACKWARD|LEFT|RIGHT)$/.test(line))return true;
      if(activePlan?.status==='active'&&drone.i+1===activePlan.leader&&/^MOVE_(FORWARD|BACKWARD|LEFT|RIGHT)$/.test(line))return true;
      if((fleetLease||activePlan||preemption)&&mutating.test(line)){
        if(!preemption){
          fleetLease=null;visualLeases.clear();
          for(const binding of bindings.values())binding.suspended=true;
          if(activePlan&&!activePlan.returnHomeActive){activePlan.cancelRequested=true;preemption=api('plan-preempt',{job_id:activePlan.id});}
          else preemption=api('preempt');
        }
        const pending=preemption;
        void pending.then(()=>{
          delivering=true;
          try{send(drone,line);}finally{delivering=false;}
          message(isRthCmd?'最高优先级返航已接管并下发，原协同任务已中止。':'原控制按钮已接管，协同任务不再投递航段。');
        }).catch(error=>{
          if(isRthCmd){
            delivering=true;
            try{send(drone,line);}finally{delivering=false;}
            message('最高优先级返航已直接下发。');
          }else{
            message('接管未确认：'+error.message);
          }
        }).finally(()=>{if(preemption===pending)preemption=null;});
        return false;
      }
      if(/TRK,[^,]+,(?:FOLLOW_START|FOLLOW_RECON|FOLLOW_STOP|FOLLOW_DETECT_STOP|VOICE)/.test(line)){
        visualLeases.delete(drone.i+1);drone.skillManaged=false;
      }
      return true;
    }
  };
  async function pumpIo(){
    if(ioBusy||!session||closing||!bindings.size)return;
    ioBusy=true;const ioSession=session;
    try{
      const entries=[...bindings.entries()];
      await Promise.all(entries.map(async([id,b])=>{
        for(let turn=0;turn<12;turn++){
          if(session!==ioSession||closing)return;
          if(!isOnline(b.drone)||connection(b.drone)!==b.ref||b.drone.mode!==b.mode)throw Error('设备连接已改变，技能连接已关闭；请刷新后重新绑定。');
          const lines=b.lines.splice(0,200);
          const result=await api('io',{aircraft_id:id,binding:b.id,lines},ioSession);
          if(session!==ioSession)return;
          lastIoOk=Date.now();
          for(const command of result.commands){
            if(b.suspended)continue;
            if(connection(b.drone)!==b.ref)throw Error('连接已改变，取消指令投递。');
            if(/,FOLLOW_(START|RECON),/.test(command))b.drone.skillManaged=true;
            delivering=true;
            try{if(!send(b.drone,command))throw Error(`${id}号机拒绝发送，设备回执可能未知。`);}finally{delivering=false;}
          }
          if(fleetLease&&['failed','stopped'].includes(result.fleet.status)){
            fleetLease=null;show(result.fleet);message('协同任务已停止：'+(result.fleet.error||result.fleet.status));
          }
          // If sim replied synchronously with TRK lines, immediately continue the handshake
          // in the same pump cycle so 2m fleet legs chain in <10ms with zero stutter.
          if(!b.lines.some(line=>line.startsWith('TRK,')))break;
        }
      }));
    }catch(error){
      if(session===ioSession){message(error.message);await resetSession(ioSession);}
    }finally{
      ioBusy=false;
    }
  }
  setInterval(()=>void pumpIo(),25);
  setInterval(async()=>{
    if(heartbeatBusy||!session||closing)return;
    heartbeatBusy=true;const hbSession=session;
    try{
      for(const [id,lease] of visualLeases){
        if(session!==hbSession)break;
        try{await api('heartbeat',{aircraft_id:id,lease_id:lease},hbSession);}
        catch(error){
          visualLeases.delete(id);message(`${id}号机续租终止：${error.message}`);
          if(error.response?.error==='session_expired'){await resetSession(hbSession);return;}
        }
      }
      if(fleetLease&&session===hbSession){
        try{await api('heartbeat',{fleet:true,lease_id:fleetLease},hbSession);}
        catch(error){
          fleetLease=null;message('协同续租终止：'+error.message);
          if(error.response?.error==='session_expired'){await resetSession(hbSession);return;}
        }
      }
      if(activePlan&&!activePlan.cancelRequested&&session===hbSession){
        const job=activePlan;
        try{await api('plan-heartbeat',{job_id:job.id},hbSession);}
        catch(error){
          if(error.response?.error==='session_expired'){await resetSession(hbSession);return;}
          if(activePlan===job){job.cancelRequested=true;planMessage('计划续租终止：'+error.message);}
        }
      }
    }finally{heartbeatBusy=false;}
  },1000);
  setInterval(async()=>{
    const key=session;if(!key||closing)return;
    try{await api('session-ping',{},key);}catch(error){if(error.response?.error==='session_expired'&&session===key)await resetSession(key);}
  },5000);
  setInterval(async()=>{
    if(!activePlan||!session||planPollBusy||closing)return;
    planPollBusy=true;const job=activePlan,pollSession=job.session||session;
    try{
      const result=await api('plan-status',{job_id:job.id},pollSession);if(activePlan!==job)return;
      job.status=result.status;job.leader=result.leader;
      job.returnHomeActive=Boolean(result.return_home_active);
      el('skillPlanResult').textContent=JSON.stringify(result,null,2);
      if(!naturalDraft&&result.steps)renderPlan(result.steps,result);
      const names={running:'正在顺序执行',active:result.fleet_status==='holding'?'队形已到位保持中（可直接输入下一轮指令或「解散编队」）':'持续任务运行中（可直接输入「解散编队」或下一轮指令）',completed:'计划已完成',failed:'计划失败，后续步骤已停止',cancelled:'计划已取消/编队已解散',preempted:'原控制按钮已接管'};
      if(job.returnHomeActive&&!['completed','failed','cancelled','preempted'].includes(result.status)){
        el('skillPlan').disabled=true;el('skillPlanCancel').disabled=true;
        planMessage('最高优先级返航执行中（期间不可被其他任务打断）…');
      }else{
        el('skillPlan').disabled=planning||(result.status!=='active');
        el('skillPlanCancel').disabled=false;
        if(!naturalDraft)planMessage((names[result.status]||result.status)+(result.error?'：'+(result.detail||result.error):''));
      }
      if(['completed','failed','cancelled','preempted'].includes(result.status)){
        activePlan=null;el('skillPlan').disabled=planning;el('skillPlanCancel').disabled=true;
      }
    }catch(error){
      if(error.response?.error==='session_expired'){await resetSession(pollSession);return;}
      planMessage(error.message);
    }finally{planPollBusy=false;}
  },500);
  window.addEventListener('pagehide',()=>{
    closing=true;
    if(session){
      try{fetch('/api/skills/close',{method:'POST',headers:{'Content-Type':'application/json','X-Skill-Session':session},body:'{}',keepalive:true});}catch(_){}
    }
  });
  window.addEventListener('pageshow',event=>{
    if(event.persisted){closing=false;if(session)void resetSession(session);}
  });
  fetch('/api/skills/catalog').then(response=>{if(!response.ok)throw Error('请用 script/start_web_demo.command 启动技能服务。');return response.json();}).then(data=>{
    catalog=data.skills;
    for(const [name,spec] of Object.entries(catalog)){const option=document.createElement('option');option.value=name;option.textContent=spec.title;el('skillName').append(option);}
    fields();message('技能服务已就绪。选择目标机和技能，预览后确认调用。');
  }).catch(error=>message(error.message));
})();
