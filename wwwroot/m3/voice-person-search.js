/* Person-only direction -> bounded moving search -> existing visual follower. */
((root)=>{
  const normalize=s=>String(s).normalize('NFKC').toLowerCase().replace(/[\s，。！？、,!?；;：:]/g,'');
  const actions=/跟踪|追踪|跟随|侦察|侦查/g;
  function parseVoice(raw){
    const s=normalize(raw);if(!/跟踪|追踪|跟随|侦察|侦查/.test(s))return null;
    const core=root.m3ObjectSearch;if(!core)return{error:'方向解析模块尚未加载'};
    if(/停止|中止|取消|关闭/.test(s))return core.parseVoice(s.replace(actions,'搜索').replace(/关闭/g,'停止'));
    const address=/[0-9一二两三四五六七八九十百]+号(?:无人机|飞机|机器|机)?/g;
    const calls=[...s.matchAll(address)].map(m=>m[0]),body=s.replace(address,'');
    if(!/[东西南北偏°度]|航向|罗盘/.test(body.replace(/速度/g,'')))return null;
    if(/拍摄|拍照|录像|穿|衣|旁边|左边|右边/.test(body))return{error:'本口令只支持定向搜索并跟随居中稳定人员；拍摄或指定身份需单独下达'};
    if(!/人员|人物|行人|人|person|目标/.test(body)&&!/侦察|侦查/.test(body))return{error:'该跟踪接口只支持人员，请明确说“跟踪人”'};
    const params=[...s.matchAll(/(?:上限|最多|不超过|范围|距离)[0-9.]+米|速度[0-9.]+(?:米每秒|m\/s)/g)].map(m=>m[0]);
    let cleaned=body.replace(/(?:上限|最多|不超过|范围|距离)[0-9.]+米|速度[0-9.]+(?:米每秒|m\/s)/g,'');
    cleaned=cleaned.replace(actions,'').replace(/寻找|搜索|搜寻|探索|找到|找|人员|人物|行人|person|目标|人/g,'');
    const candidate=cleaned.match(/(东北|东南|西南|西北|东|南|西|北)方?(十二|十一|[一二两三四五六七八九十]|[0-9]+)点(?:钟)?(半)?/);
    const clock=candidate&&cleaned[candidate.index-1]!=='偏'&&!/^[0-9零〇一二两三四五六七八九十百]+(?:°|度)/.test(cleaned.slice(candidate.index+candidate[0].length))?candidate:null;
    if(clock){const hour=({一:1,二:2,两:2,三:3,四:4,五:5,六:6,七:7,八:8,九:9,十:10,十一:11,十二:12})[clock[2]]??Number(clock[2]);if(hour<1||hour>12)return{error:'钟点须在1至12之间'};const angle=(core.heading(clock[1]).heading+(hour%12)*30+(clock[3]?15:0))%360;cleaned=cleaned.replace(clock[0],'航向'+angle+'度');}
    if(/点钟/.test(cleaned))return{error:'钟点方向不明确，请改说罗盘航向或东偏南20度'};
    if(!/[东西南北]|航向|罗盘|方位角/.test(cleaned))cleaned=cleaned.replace(/([0-9.零〇一二两三四五六七八九十百点]+)(?:°|度)/,'航向$1度');
    const result=core.parseVoice(calls.join('和')+cleaned+'搜索人'+params.join(''));
    return result&&!result.error?{...result,targetClass:0,target:'人',label:'person',followSpeed:result.speed,goal:root.m3VisionSettings?.defaults().goal??.35}:result;
  }
  let panel,status,pending;
  const starting=new Map(),generations=new Map();
  function render(){
    if(panel)return;root.m3VisionSettings?.render();panel=document.createElement('section');panel.id='personSearchTask';panel.className='card';
    const title=document.createElement('h3');title.textContent='定向搜索并跟踪人';panel.appendChild(title);
    status=document.createElement('p');status.textContent='按指定方向低速搜索；连续确认一个人员后，动态调整方向并跟随。';panel.appendChild(status);
    const start=document.createElement('button');start.textContent='执行人员搜索';start.onclick=()=>{if(pending)void begin(pending).catch(()=>{status.textContent='人员搜索请求失败';});};panel.appendChild(start);
    const stop=document.createElement('button');stop.textContent='停止人员跟踪';stop.onclick=()=>{if(pending)stopTask(pending.aircraft);};panel.appendChild(stop);
    const anchor=document.getElementById('objectSearchTask')||document.getElementById('boxInspection');if(anchor)anchor.before(panel);else document.body.appendChild(panel);
  }
  async function begin(r){
    render();if(starting.has(r.aircraft)){status.textContent='正在受理该飞机的人员搜索，请勿重复提交';return;}
    const core=root.m3ObjectSearch,d=core.fleet()[r.aircraft-1];
    if(!d||d.mode!=='ws'||!d.devOnline){status.textContent='目标飞机/遥控器未在线，未执行';return;}
    if(d.follow?.following){status.textContent='该飞机已有跟踪任务，请先停止';return;}
    const token=(generations.get(r.aircraft)||0)+1;generations.set(r.aircraft,token);starting.set(r.aircraft,true);
    try{
      const caps=await root.trkReadOnly(d,'TRACK_CAPS',null,20000);if(generations.get(r.aircraft)!==token)return;
      if(!caps||caps[2]!=='OK'||!caps.includes('vision_task_settings_v3')){status.textContent='机载尚未部署新版移动搜索人员接口，未下发；不会改成旧原地侦察';return;}
      const args=root.m3VisionSettings.args('FOLLOW',r);
      const ack=await core.requestCommand(d,'TASK_START',args);
      if(generations.get(r.aircraft)!==token)return;
      if(!ack||ack[2]!=='OK'){if(!ack)root.trkSend(d,'FOLLOW_STOP','','FOLLOW');status.textContent=ack?root.m3VisionSettings.reason(ack.slice(2).join(' · ')):'受理回执超时，已请求停止，不自动重试';root.voiceLog?.('未执行',status.textContent,'#ff8a95');return;}
      if(!d.follow)d.follow={epoch:'0',run:false,infer:false,following:false,selId:'0',err:'',frames:0,at:Date.now()};
      d.follow.following=true;root.voiceLog?.('机载已受理',r.aircraft+'号机人员搜索任务，等待执行进度','#a8f0c8'); // Existing page heartbeat covers turning, video wait, search and tracking.
      status.textContent=r.aircraft+'号机已受理：航向'+r.heading+'° → 搜索人员 → 连续确认后动态跟随；进度见人员跟踪状态';
    }finally{starting.delete(r.aircraft);}
  }
  function stopTask(aircraft){generations.set(aircraft,(generations.get(aircraft)||0)+1);const d=root.m3ObjectSearch.fleet()[aircraft-1];if(d)root.trkSend(d,'FOLLOW_STOP','','FOLLOW');if(status)status.textContent=aircraft+'号机停止跟踪已提交，等待机载回执';}
  function dispatch(text,dry){
    const r=parseVoice(text);if(!r)return false;render();
    if(r.error){status.textContent=r.error;root.voiceLog?.('未执行',r.error,'#ff8a95');return true;}
    if(r.stop){if(!dry)stopTask(r.aircraft);else status.textContent=r.aircraft+'号机停止跟踪（试听，未下发）';return true;}
    pending=r;status.textContent=r.aircraft+'号机 · '+r.heading+'° · 沿航向搜索上限'+r.limit+'米，搜索'+r.speed+'米/秒；确认人员后跟随，上限'+r.followSpeed+'米/秒';
    root.voiceLog?.('命中',status.textContent+(dry?'（试听，未下发）':''),'#a8f0c8');if(!dry)void begin(r).catch(()=>{status.textContent='人员搜索请求失败';});return true;
  }
  root.m3PersonSearch={parseVoice,dispatch,begin};
})(globalThis);
