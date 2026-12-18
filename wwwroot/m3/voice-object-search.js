/* Directional visual search. No fixed-route fallback and no capability downgrade. */
((root)=>{
  const compass={北:0,东北:45,东:90,东南:135,南:180,西南:225,西:270,西北:315};
  const aircraftNumber={一:1,二:2,两:2,三:3,四:4};
  const aliases={'行人':'person','人物':'person','小汽车':'car','小车':'car','轿车':'car','小狗':'dog','小猫':'cat','拉杆箱':'suitcase','旅行箱':'suitcase','水瓶':'bottle','足球':'sports ball','篮球':'sports ball'};
  let boxAlias='suitcase'; // 用户确认：本轮“箱子”指 COCO 的行李箱，并非普通纸箱。
  const normal=s=>String(s).normalize('NFKC').toLowerCase().replace(/[\s，。！？、,!?；;：:]/g,'');
  function number(s){
    if(/^\d+(\.\d+)?$/.test(s))return Number(s);
    const digits={零:0,〇:0,一:1,二:2,两:2,三:3,四:4,五:5,六:6,七:7,八:8,九:9};
    if([...s].every(c=>c in digits))return Number([...s].map(c=>digits[c]).join(''));
    const parts=s.split('点');if(parts.length>2)return NaN;
    const [integer,decimal]=parts;let total=0,current=null,lastUnit=1000;
    for(const c of integer){if(c in digits){if(current!==null&&current!==0)return NaN;current=digits[c];}else if(c==='十'||c==='百'){const unit=c==='十'?10:100;if(unit>=lastUnit)return NaN;total+=(current??1)*unit;current=null;lastUnit=unit;}else return NaN;}
    let value=total+(current||0);if(parts.length===2){if(!decimal||![...decimal].every(c=>c in digits))return NaN;value+=Number('0.'+[...decimal].map(c=>digits[c]).join(''));}return value;
  }
  function heading(text){
    const t=normal(text),n='([0-9.零〇一二两三四五六七八九十百点]+)';
    if(/[-−负]\s*[0-9零〇一二两三四五六七八九十百点]/.test(t))return{error:'角度必须是非负数'};
    if((t.match(/°|度/g)||[]).length>1)return{error:'请只指定一个方向角'};
    let m=t.match(new RegExp('([东西南北])偏([东西南北])'+n+'(?:°|度)'));
    if(m){const angle=number(m[3]),delta=(compass[m[2]]-compass[m[1]]+540)%360-180;if(/[东西南北偏°度]/.test(t.replace(m[0],'')))return{error:'请只指定一个搜索方向'};if(!Number.isFinite(angle)||angle<0||angle>90||Math.abs(delta)!==90)return{error:'偏角必须在0至90度之间，且两个方位相邻'};return{heading:(compass[m[1]]+Math.sign(delta)*angle+360)%360,text:m[0]};}
    m=t.match(new RegExp('(?:航向|罗盘|方位角)'+n+'(?:°|度)'));if(m){if(/[东西南北偏°度]/.test(t.replace(m[0],'')))return{error:'请只指定一个搜索方向'};const v=number(m[1]);return Number.isFinite(v)&&v>=0&&v<360?{heading:v,text:m[0]}:{error:'罗盘航向须在0至360度之间'};}
    if(/偏|°|度/.test(t))return{error:'方向角不明确，请说“东偏南20度”或“航向110度”'};
    if(new RegExp('[东西][南北]'+n+'(?:°|度)').test(t))return{error:'方向存在歧义，请说“东偏南20度”或“南偏东20度”'};
    const dirs=[...t.matchAll(/东北|东南|西南|西北|东|南|西|北/g)];if(dirs.length>1)return{error:'请只指定一个搜索方向'};
    m=dirs[0];return m?{heading:compass[m[0]],text:m[0]}:null;
  }
  function parseVoice(text){
    const phrase=normal(text),calls=[...new Set([...phrase.matchAll(/(?:^|[^0-9一二两三四五六七八九十百])([一二两三四1-4])号(?:无人机|飞机|机器|机)?/g)].map(m=>aircraftNumber[m[1]]||Number(m[1])))];
    if(!/拍摄|拍照|拍下|搜索|搜寻|寻找|探索|找/.test(phrase))return null;
    const addresses=[...phrase.matchAll(/([0-9一二两三四五六七八九十百]+)号/g)].map(m=>number(m[1]));
    if(addresses.some(n=>!Number.isInteger(n)||n<1||n>4))return{error:'目标机号须为1至4号，未执行'};
    if(/不要|别|不执行/.test(phrase))return{error:'否定口令未执行'};
    if(/停止|中止|取消/.test(phrase)&&/搜索|探索|搜寻/.test(phrase))return calls.length===1?{stop:true,aircraft:calls[0]}:{error:'停止搜索请指定一架飞机'};
    const action=phrase.match(/拍摄|拍下|拍照|搜索|搜寻|寻找|探索|找到|找/);
    const bearing=heading(action?phrase.slice(0,action.index):phrase);if(!bearing)return null; // Bare “拍箱子” remains the recorded-route command.
    if(bearing.error)return bearing;
    if(calls.length!==1)return{error:'方向搜索必须明确指定一架飞机'};
    const catalog=root.M3SearchCatalog||[];let target=null;
    const candidates=[];
    for(const c of catalog){candidates.push([normal(c.label),c],[normal(c.name),c]);}
    for(const [a,n] of Object.entries(aliases)){const c=catalog.find(c=>c.name===n);if(c)candidates.push([a,c]);}
    if(boxAlias){const c=catalog.find(c=>c.name===boxAlias);if(c)candidates.push(['箱子',c]);}
    const tail=phrase.replace(/^.*?(?:拍摄|拍下|拍照|搜索|搜寻|寻找|探索|找到|找)(?:一个|一只|一辆|一下)?/,'');
    candidates.sort((a,b)=>b[0].length-a[0].length);
    for(const [a,c] of candidates)if(tail.startsWith(a)){target=c;break;}
    if(!target)return{error:phrase.includes('箱子')?'当前模型没有普通纸箱类别，请选择行李箱或配置专门的纸箱模型':'未找到模型支持的目标名称，请从类别列表中选择'};
    const meters=phrase.match(/(?:上限|最多|不超过|范围|距离)(\d+(?:\.\d+)?)米/),velocity=phrase.match(/速度(\d+(?:\.\d+)?)(?:米每秒|m\/s)/i);
    const defaults=root.m3VisionSettings?.defaults()||{limit:20,speed:1};
    const limit=meters?Number(meters[1]):defaults.limit,speed=velocity?Number(velocity[1]):defaults.speed;
    if(limit<5||limit>100||speed<.2||speed>2)return{error:'搜索上限须为5至100米，速度须为0.2至2米/秒'};
    return{aircraft:calls[0],heading:bearing.heading,direction:bearing.text,targetClass:target.id,target:target.label,label:target.name,limit,speed};
  }
  const fleet=()=>typeof drones!=='undefined'?drones:(root.drones||[]);
  let panel,status,select,headingInput,limitInput,speedInput,active=null,poll=null,pending=null,starting=false,generation=0;
  const requestCommand=(d,verb,args='',timeout=5000)=>new Promise(resolve=>{
    const rid=nextRid(d),key=d.i+':'+rid;let completed=false;
    const finish=value=>{if(completed)return;completed=true;clearTimeout(timer);delete chPending[key];resolve(value);};
    const timer=setTimeout(()=>finish(null),timeout);
    chPending[key]=finish;
    try{send(d,'TRK,'+rid+','+verb+(args?','+args:''));}catch{finish(null);}
  });
  function render(){
    if(panel)return;root.m3VisionSettings?.render();panel=document.createElement('section');panel.className='card';panel.id='objectSearchTask';
    const title=document.createElement('h3');title.textContent='定向搜索并俯拍';panel.appendChild(title);
    status=document.createElement('p');panel.appendChild(status);
    const field=(title,input)=>{const label=document.createElement('label');label.textContent=title;label.appendChild(input);panel.appendChild(label);};
    select=document.createElement('select');for(const c of root.M3SearchCatalog||[]){const o=document.createElement('option');o.value=c.id;o.textContent=c.label+' · '+c.name;select.appendChild(o);}select.value='28';field('识别目标 ',select);
    headingInput=document.createElement('input');headingInput.type='number';headingInput.min=0;headingInput.max=359.99;headingInput.step=.1;headingInput.value=0;field('罗盘航向（北0、东90、南180、西270） ',headingInput);
    limitInput=document.createElement('input');limitInput.type='number';limitInput.min=5;limitInput.max=100;limitInput.value=20;limitInput.setAttribute('aria-label','最远搜索距离（米）');field('总航程上限（米） ',limitInput);
    speedInput=document.createElement('input');speedInput.type='number';speedInput.min=.2;speedInput.max=2;speedInput.step=.1;speedInput.value=1;speedInput.setAttribute('aria-label','搜索速度（米/秒）');field('搜索速度（米/秒） ',speedInput);
    const begin=document.createElement('button');begin.textContent='执行当前搜索';begin.onclick=()=>{const c=(root.M3SearchCatalog||[]).find(c=>c.id===Number(select.value));if(pending&&c)void start({...pending,targetClass:c.id,target:c.label,label:c.name,heading:Number(headingInput.value),limit:Number(limitInput.value),speed:Number(speedInput.value)}).catch(()=>{status.textContent='搜索请求失败，请检查连接';});};panel.appendChild(begin);
    const stop=document.createElement('button');stop.textContent='停止搜索';stop.onclick=()=>stopMission();panel.appendChild(stop);
    const anchor=document.getElementById('boxInspection');if(anchor)anchor.before(panel);else document.body.appendChild(panel);
    status.textContent='“箱子”当前指行李箱 suitcase。指定机号、方向及目标，连续居中、云台近垂直且停稳后拍摄。';
  }
  async function start(request){
    render();if(active||starting){status.textContent='已有搜索任务或受理请求，请先停止';return;}
    const d=fleet()[request.aircraft-1];if(!d||d.mode!=='ws'||!d.devOnline){status.textContent='目标飞机/遥控器未在线';return;}
    starting=true;const token=++generation;
    try{
    const caps=await root.trkReadOnly(d,'TRACK_CAPS',null,20000);
    if(token!==generation)return;
    if(!caps||caps[2]!=='OK'||!caps.includes('vision_task_settings_v3')){status.textContent='机载尚未部署新版目标搜索接口，未下发；不会改用旧搜索流程';return;}
    if(!Number.isInteger(request.targetClass)||request.targetClass<0||request.targetClass>=80||!Number.isFinite(request.heading)||request.heading<0||request.heading>=360||!Number.isFinite(request.limit)||!Number.isFinite(request.speed)||request.limit<5||request.limit>100||request.speed<.2||request.speed>2){status.textContent='搜索参数无效';return;}
    active={d,request};status.textContent='等待机载受理：'+request.aircraft+'号机，航向'+request.heading+'°，'+(root.M3SearchCatalog[request.targetClass]?.label||request.targetClass);
    // Status polling begins immediately to maintain the 3.5s native lease, including while awaiting ACK.
    const task=active;let inFlight=false;
    poll=setInterval(async()=>{
      if(active!==task||inFlight)return;inFlight=true;const acceptedAtQuery=!!task.accepted;
      let s;try{s=await root.trkReadOnly(d,'BOX_STAT',null,1800);}finally{inFlight=false;}
      if(active!==task)return;
      if(!acceptedAtQuery)return; // A pre-ACK reply may describe the previous mission.
      if(!s){status.textContent='搜索状态暂不可达，机载租约到期将停止';return;}
      status.textContent=request.aircraft+'号机 · '+request.target+' · '+root.m3VisionSettings.reason(s.slice(3).join(' · '));
      if(s[2]!=='OK'||(task.accepted&&['SUCCESS','NOT_FOUND','FAILED','STOPPED','IDLE'].includes(s[4]))){clearInterval(poll);poll=null;active=null;root.trkSend(d,'BOX_STOP','','BOX');}
    },1000);
    const ack=await requestCommand(d,'TASK_START',root.m3VisionSettings.args('PHOTO',request));
    if(active!==task)return;
    if(!ack||ack[2]!=='OK'){
      clearInterval(poll);poll=null;active=null;
      root.trkSend(d,'BOX_STOP','','BOX');
      status.textContent=ack?root.m3VisionSettings.reason(ack.slice(2).join(' · ')):'受理回执超时，已请求停止，不自动重试';root.voiceLog?.('未执行',status.textContent,'#ff8a95');return;
    }
    task.accepted=true;root.voiceLog?.('机载已受理',request.aircraft+'号机视觉拍摄任务，等待执行进度','#a8f0c8');
    status.textContent='机载已受理，等待转向/搜索进度；这不是拍摄完成回执';
    }finally{starting=false;}
  }
  function stopMission(aircraft){const d=aircraft?fleet()[aircraft-1]:(active?.d||fleet()[(pending?.aircraft)-1]);if(d)root.trkSend(d,'BOX_STOP','','BOX');if(!active||!aircraft||active.request.aircraft===aircraft){++generation;if(poll)clearInterval(poll);poll=null;active=null;}if(status)status.textContent='已请求停止搜索，等待机载停止回执';}
  function dispatch(text,dry){const r=parseVoice(text);if(!r)return false;render();if(r.error){status.textContent=r.error;root.voiceLog?.('未执行',r.error,'#ff8a95');return true;}if(r.stop){if(!dry)stopMission(r.aircraft);else{status.textContent=r.aircraft+'号机 · 停止搜索（试听，未下发）';root.voiceLog?.('试听',status.textContent,'#a8f0c8');}return true;}pending=r;headingInput.value=r.heading;select.value=String(r.targetClass);limitInput.value=r.limit;speedInput.value=r.speed;status.textContent=r.aircraft+'号机 · '+r.direction+' → '+r.heading+'° · '+r.target+'('+r.label+') · 上限'+r.limit+'米';root.voiceLog?.('命中',status.textContent+(dry?'（试听，未下发）':''),'#a8f0c8');if(!dry)void start(r).catch(()=>{status.textContent='搜索请求失败，请检查连接';});return true;}
  root.m3ObjectSearch={parseVoice,heading,dispatch,requestCommand,fleet,setBoxAlias:name=>{boxAlias=name;},catalog:()=>root.M3SearchCatalog||[]};
})(globalThis);
