/* Subscription status is produced by a private read-only scheduled query.
   Fetching this file never touches aircraft state or Tencent credentials. */
((root)=>{
 'use strict';
 const DAY=86400000;
 const formatDate=value=>{
  const n=Date.parse(value);if(!Number.isFinite(n))return '暂未获取';
  return new Intl.DateTimeFormat('zh-CN',{timeZone:'Asia/Shanghai',year:'numeric',month:'2-digit',day:'2-digit',hour:'2-digit',minute:'2-digit',hour12:false}).format(n);
 };
 function remaining(expiry,now){
  const t=Date.parse(expiry);if(!Number.isFinite(t))return{label:'到期日未知',kind:'unknown'};
  const delta=t-now;if(delta<=0)return{label:'已到期',kind:'expired'};
  const days=Math.floor(delta/DAY),hours=Math.floor(delta%DAY/3600000);
  return{label:days?'剩余 '+days+' 天 '+hours+' 小时':hours?'不足1天 · 剩余 '+hours+' 小时':'不足1小时',kind:delta<=7*DAY?'urgent':delta<=30*DAY?'warning':'ok'};
 }
 let section,stamp,refreshButton,state=null,receivedAt=0,serverAt=0,loading=false,failed=false;
 const views={};
 function init(){
  if(section)return;
  const style=document.createElement('style');style.textContent=`
  #cloudServiceExpiry{padding:6px 12px;border-bottom:1px solid var(--line);background:var(--panel2);display:grid;grid-template-columns:170px minmax(0,1fr);column-gap:10px;align-items:start}
  #cloudServiceExpiry .expiry-heading{display:flex;align-items:center;gap:5px;flex-wrap:wrap;margin:0}
  #cloudServiceExpiry h2{font-size:11px;line-height:1.4;color:var(--dim);font-weight:600;margin:0}
  #cloudServiceExpiry .expiry-stamp{font-size:10px;line-height:1.35;color:var(--dim);width:100%;order:3;margin:0}
  #cloudServiceExpiry .expiry-heading button{font-size:10px;line-height:1.3;padding:3px 6px;min-height:22px}
  #cloudServiceExpiry .expiry-grid{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:6px}
  #cloudServiceExpiry article{border:1px solid var(--line);border-radius:7px;padding:5px 8px;background:var(--panel);min-width:0}
  #cloudServiceExpiry .expiry-title{display:flex;align-items:center;gap:6px;flex-wrap:wrap;font-size:11px;line-height:1.4}
  #cloudServiceExpiry .expiry-badge{font-size:10px;line-height:1.4;color:var(--dim);margin-left:auto}
  #cloudServiceExpiry .expiry-date{font-size:14px;line-height:1.4;font-weight:600;margin:2px 0;font-variant-numeric:tabular-nums}
  #cloudServiceExpiry .expiry-detail,#cloudServiceExpiry .expiry-updated{font-size:10px;line-height:1.4;color:var(--dim);overflow-wrap:anywhere}
  #cloudServiceExpiry article[data-level=warning],#cloudServiceExpiry article[data-level=urgent]{border-color:#80602b}
  #cloudServiceExpiry article[data-level=warning] .expiry-badge,#cloudServiceExpiry article[data-level=urgent] .expiry-badge{color:var(--warn)}
  #cloudServiceExpiry article[data-level=expired]{border-color:#8c3541}
  #cloudServiceExpiry article[data-level=expired] .expiry-badge{color:var(--err)}
  #cloudServiceExpiry .expiry-note{font-size:10px;line-height:1.35;color:var(--dim);margin:3px 0 0;grid-column:1/-1}
  @media(max-width:760px){#cloudServiceExpiry{display:block}#cloudServiceExpiry .expiry-heading{margin-bottom:4px}#cloudServiceExpiry .expiry-stamp{width:auto;margin-left:auto;order:0}}
  @media(max-width:460px){#cloudServiceExpiry .expiry-grid{grid-template-columns:1fr}#cloudServiceExpiry .expiry-stamp{width:100%;margin-left:0;order:3}}
  `;document.head.append(style);
  section=document.createElement('section');section.id='cloudServiceExpiry';section.setAttribute('aria-label','服务器及腾讯云语音到期状态');
  const head=document.createElement('div');head.className='expiry-heading';const title=document.createElement('h2');title.textContent='云服务到期与语音余量';
  stamp=document.createElement('span');stamp.className='expiry-stamp';stamp.textContent='正在读取到期信息…';
  refreshButton=document.createElement('button');refreshButton.type='button';refreshButton.className='mini';refreshButton.textContent='刷新显示';refreshButton.onclick=()=>load();head.append(title,stamp,refreshButton);section.append(head);
  const grid=document.createElement('div');grid.className='expiry-grid';
  for(const [id,name] of [['server','服务器'],['tencent_asr','腾讯云实时语音资源包']]){
   const card=document.createElement('article');card.dataset.service=id;const heading=document.createElement('div');heading.className='expiry-title';
   const label=document.createElement('span');label.textContent=name;const badge=document.createElement('span');badge.className='expiry-badge';heading.append(label,badge);
   const date=document.createElement('div');date.className='expiry-date';const detail=document.createElement('div');detail.className='expiry-detail';const updated=document.createElement('div');updated.className='expiry-updated';
   card.append(heading,date,detail,updated);grid.append(card);views[id]={card,badge,date,detail,updated};
  }
  section.append(grid);const note=document.createElement('p');note.className='expiry-note';note.textContent='北京时间 · 腾讯云数据每5分钟查询一次。语音显示资源包有效期，短时连接签名会自动更新。';section.append(note);
  const header=document.querySelector('header');if(header)header.after(section);else document.body.prepend(section);render();
 }
 function now(){return serverAt?serverAt+(performance.now()-receivedAt):Date.now();}
 function render(){
  if(!section)return;
  const current=now();
  for(const [id,view] of Object.entries(views)){
   const item=state?.services?.find(x=>x.id===id);
   if(!item){view.date.textContent='暂未获取';view.badge.textContent='待查询';view.card.dataset.level='unknown';view.detail.textContent=failed?'暂时无法获取状态，请稍后刷新':'正在查询腾讯云…';continue;}
   const due=remaining(item.expires_at,current),checked=Date.parse(item.checked_at);
   const stale=item.stale||!Number.isFinite(checked)||current-checked>Math.max(600,state.refresh_seconds*2||600)*1000;
   let level=due.kind,label=due.label;
   if(item.billing_mode==='postpaid'&&!item.expires_at){level='ok';label='按量计费';view.date.textContent='无固定到期日';}
   else view.date.textContent=item.expires_at?formatDate(item.expires_at)+' 到期':'暂未获取到期日期';
   const detail=[];
   if(id==='server'&&item.detail)detail.push(item.detail);
   if(id==='tencent_asr'){
    if(Number.isFinite(item.remaining_seconds))detail.push('剩余识别时长约 '+(item.remaining_seconds/60).toFixed(1)+' 分钟');
    if(item.package_name)detail.push(item.package_name);
    else if(item.detail)detail.push(item.detail);
    if(item.quota_exhausted){level='expired';label='资源包余量已用尽';}
    else if(item.quota_low){if(level==='ok')level='warning';detail.push('余量较少');}
   }
   view.card.dataset.level=level;view.badge.textContent=label;view.detail.textContent=detail.join(' · ');
   view.updated.textContent=(item.source==='tencent_api'?'腾讯云接口':'待查询')+' · '+(Number.isFinite(checked)?'核对于 '+formatDate(item.checked_at):'尚无成功查询')+(stale?' · 数据待更新':'')+(item.query_error?' · 本次查询失败，保留上次记录':'');
  }
  stamp.textContent=loading?'正在刷新显示…':failed?'显示上次记录 · 请求失败':'自动查询间隔5分钟 · 页面每分钟刷新';
 }
 async function load(){
  if(loading||document.hidden)return;loading=true;refreshButton.disabled=true;render();
  const abort=new AbortController(),timer=setTimeout(()=>abort.abort(),10000);
  try{
   const response=await fetch('/service-expiry.json',{cache:'no-store',credentials:'same-origin',signal:abort.signal});
   if(!response.ok)throw Error('status');const data=await response.json();
   if(!Array.isArray(data.services)||!data.services.every(x=>x&&['server','tencent_asr'].includes(x.id)))throw Error('schema');
   state=data;receivedAt=performance.now();serverAt=Date.parse(response.headers.get('Date'))||Date.parse(data.server_time)||Date.now();failed=false;
  }catch{failed=true;}finally{clearTimeout(timer);loading=false;refreshButton.disabled=false;render();}
 }
 root.m3ServiceExpiry={remaining,formatDate};
 function start(){init();void load();setInterval(()=>void load(),60000);setInterval(render,60000);document.addEventListener('visibilitychange',()=>{if(!document.hidden)void load();});}
 if(document.readyState==='loading')document.addEventListener('DOMContentLoaded',start,{once:true});else start();
})(globalThis);
