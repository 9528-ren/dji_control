/* Shared visual task defaults. A UI change only takes effect after a native ACK. */
((root)=>{
 const initial={speed:1,limit:20,pitch:0,navigation:0,goal:.35};
 const valid=x=>x&&Number.isFinite(x.speed)&&x.speed>=.2&&x.speed<=2&&Number.isFinite(x.limit)&&x.limit>=5&&x.limit<=100&&Number.isFinite(x.pitch)&&x.pitch>=-70&&x.pitch<=0&&(x.navigation===0||x.navigation===1)&&Number.isFinite(x.goal)&&x.goal>=.15&&x.goal<=.65;
 let defaults={...initial};try{const x=JSON.parse(localStorage.getItem('m3.vision.defaults.v3'));if(valid(x))defaults=x;}catch{}
 let panel,message;const inputs={};
 function save(){const x=Object.fromEntries(Object.entries(inputs).map(([k,v])=>[k,Number(v.value)]));if(!valid(x)){message.textContent='参数无效，未保存';return;}defaults=x;try{localStorage.setItem('m3.vision.defaults.v3',JSON.stringify(x));}catch{}message.textContent='默认值已保存；运行中的任务请使用“应用速度”';}
 function render(){
  if(panel)return;panel=document.createElement('section');panel.className='card';panel.id='visionTaskSettings';panel.style&&(panel.style.padding='12px');
  const title=document.createElement('h3');title.textContent='视觉任务参数';panel.append(title);
  for(const [key,label,min,max,step] of [['speed','速度上限（m/s）',.2,2,.1],['limit','总航程上限（米）',5,100,1],['pitch','搜索云台俯仰（度）',-70,0,1],['goal','跟踪停止框高比例',.15,.65,.05]]){
   const row=document.createElement('label');row.textContent=label+' ';const input=document.createElement('input');input.type='number';Object.assign(input,{min,max,step,value:defaults[key]});inputs[key]=input;input.onchange=save;row.append(input);panel.append(row);
  }
  const row=document.createElement('label');row.textContent='导航策略 ';row.style&&(row.style.display='block');const select=document.createElement('select');for(const [value,label] of [[0,'融合定位有效即可（允许 RTK 跳变）'],[1,'严格要求 Float / Fix']]){const o=document.createElement('option');o.value=value;o.textContent=label;select.append(o);}select.style&&(select.style.width='100%');select.value=defaults.navigation;inputs.navigation=select;select.onchange=save;row.append(select);panel.append(row);
  const aircraft=document.createElement('select');aircraft.setAttribute('aria-label','调速目标机');for(let n=1;n<=4;n++){const o=document.createElement('option');o.value=n;o.textContent=n+'号机';aircraft.append(o);}panel.append(aircraft);
  const apply=document.createElement('button');apply.textContent='向该机应用速度';apply.onclick=async()=>{
   const speed=Number(inputs.speed.value),d=root.m3ObjectSearch?.fleet()[Number(aircraft.value)-1];
   if(!Number.isFinite(speed)||speed<.2||speed>2||!d?.devOnline){message.textContent='速度无效或目标机未在线';return;}
   apply.disabled=true;try{const caps=await root.trkReadOnly(d,'TRACK_CAPS',null,5000);if(!caps?.includes('vision_task_settings_v3')){message.textContent='机载未更新，未下发调速';return;}
    const ack=await root.m3ObjectSearch.requestCommand(d,'TASK_SPEED',speed.toFixed(2));
    message.textContent=ack?.[2]==='OK'?'机载已确认速度上限：'+speed+' m/s':'调速未确认：'+(ack?ack.slice(2).join(' · '):'回执超时');root.voiceLog?.('调速',message.textContent);
   }finally{apply.disabled=false;}
  };panel.append(apply);message=document.createElement('p');message.textContent='默认 1 m/s。允许 RTK 跳变仍要求位置、姿态、速度数据有效；航程是任务总上限。';panel.append(message);
  const anchor=document.getElementById('boxInspection');if(anchor)anchor.before(panel);else document.body.append(panel);
 }
 const reasons={telemetry:'飞行遥测缺失或过期',attitude_invalid:'姿态无效',position_invalid:'融合定位无效',velocity_stale:'速度遥测过期',velocity_invalid:'速度遥测无效',rtk_stale:'RTK 遥测过期（严格模式）',rtk_solution_unusable:'RTK 未达 Float/Fix（严格模式）',notinair:'飞机尚未在空中',authority:'飞控未授予控制权',video_not_ready:'未取得新鲜检测视频',video_stale:'检测画面过期',target_lost:'目标丢失',busy:'该机已有任务'};
 root.m3VisionSettings={defaults:()=>({...defaults}),render,args:(kind,r)=>[kind,r.heading.toFixed(2),r.speed.toFixed(2),r.targetClass,r.limit.toFixed(1),r.pitch??defaults.pitch,r.navigation??defaults.navigation,r.goal??defaults.goal].join(','),reason:s=>String(s).replace(/ERROR:([a-z_]+)/g,(_,x)=>'拒绝：'+(reasons[x]||x))};
 if(document.addEventListener)document.addEventListener('DOMContentLoaded',render,{once:true});
})(globalThis);
