const test=require('node:test'),assert=require('node:assert/strict'),vm=require('node:vm'),fs=require('node:fs');
const source=fs.readFileSync(__dirname+'/../../wwwroot/m3/uav-v5-ui.js','utf8'),flush=()=>new Promise(r=>setImmediate(r));
function harness({deferPlan=false,waitExecution=false,unconfirmed=false}={}){
 const nodes={},events={},requests=[];let sink,releasePlan,resolveRun,rejectRun,runs=0,cancels=0;
 function node(id){return nodes[id]??={id,value:'',checked:false,style:{},listeners:{},attributes:{},hidden:false,
  setAttribute(k,v){this.attributes[k]=String(v);},removeAttribute(k){delete this.attributes[k];if(k==='value')delete this.value;},
  addEventListener(k,f){this.listeners[k]=f;},replaceChildren(...children){this.children=children;},appendChild(){},closest(){return this;}};}
 node('v5Model').checked=true;node('v5Auto').checked=true;node('v5Speed').value='1';
 const d={i:1,name:'2号机'},plan={schema_version:'uav-decision-v5.1',status:'ready',request_id:'a'.repeat(32),created_at:Date.now()/1000,selected_drone_ids:[2],steps:[1,2].map(id=>({id,skill:'向前飞',params:{distance_m:5},target:{drone_ids:[2]}}))};
 const api={state:{running:false,active:[],operation:null},validate(){},setEventSink(fn){this.eventSink=fn;},setProgressSink(fn){sink=fn;},
  cancel(){cancels++;api.state.cancelled=true;rejectRun?.(Error('任务已停止'));return true;},
  async execute(){runs++;api.state.running=true;api.state.active=[d];api.state.operation='track';
   sink?.({taskId:plan.request_id,phase:'uploading',label:'上传航点 1/73',current:1,total:73,totalSteps:2,completedSteps:0});
   try{if(waitExecution)await new Promise((r,j)=>{resolveRun=r;rejectRun=j;});else sink?.({taskId:plan.request_id,phase:'completed',label:'完成',current:2,total:2,totalSteps:2,completedSteps:2});}
   finally{api.state.running=false;api.state.active=[];}
  }};
 const context={document:{getElementById:node,createElement:()=>node('generated'+Math.random())},drones:[],targetDrones:()=>[d],voiceLog(){},m3V5Executor:api,
  Date,JSON,Promise,AbortController,setInterval(){},setTimeout:(fn,ms)=>setTimeout(fn,ms<=1000?0:ms),clearTimeout,
  trkReadOnly:async()=>{if(unconfirmed)return null;const f=Array(38).fill('0');Object.assign(f,{2:'OK',3:'ABORT',10:'1',37:'1'});return f;},
  fetch:async(path,options)=>{requests.push({path,options});if(path.endsWith('/status'))return {ok:true,json:async()=>({ready:true})};if(deferPlan&&path.endsWith('/plan'))await new Promise(r=>{releasePlan=r;});return {ok:true,json:async()=>plan};},
  alert(){},addEventListener:(k,f)=>{(events[k]??=[]).push(f);}};
 context.window=context;vm.runInNewContext(source,context);
 return {nodes,api,context,requests,get runs(){return runs;},get cancels(){return cancels;},emit:p=>sink({...p,taskId:plan.request_id}),releasePlan:()=>releasePlan(),
  async generate(){context.m3V5Voice.onVoice('2号机前进5米',false);await flush();await flush();},finish:()=>resolveRun?.()};
}
test('upload shows actual per-stage count and keeps overall completion at zero',async()=>{
 const h=harness({waitExecution:true});await h.generate();
 assert.equal(h.nodes.v5ProgressPanel.hidden,false);assert.equal(h.nodes.v5StageProgress.value,1);assert.equal(h.nodes.v5StageProgress.max,73);
 assert.equal(h.nodes.v5TaskProgress.value,0);assert.equal(h.nodes.v5Stop.disabled,false);
 h.emit({phase:'executing',label:'载荷已完成20/73',current:20,total:73,completedSteps:1,totalSteps:2});
 assert.equal(h.nodes.v5TaskProgress.value,1);assert.equal(h.nodes.v5StageProgress.value,20);
 h.finish();await flush();
});
test('stop cancels upload, waits for real exit and does not turn progress into 100 percent',async()=>{
 const h=harness({waitExecution:true});await h.generate();await h.nodes.v5Stop.onclick();await flush();
 assert.equal(h.cancels,1);assert.equal(h.nodes.v5ProgressTitle.textContent,'已确认中止');
 assert.equal(h.nodes.v5TaskProgress.value,0);assert.equal(h.nodes.v5Stop.disabled,true);
 h.emit({phase:'completed',current:2,total:2,totalSteps:2,completedSteps:2,label:'迟到的完成回执'});
 assert.equal(h.nodes.v5ProgressTitle.textContent,'已确认中止');assert.equal(h.nodes.v5TaskProgress.value,0);
});
test('stop without a payload exit response is visibly unconfirmed',async()=>{
 const h=harness({waitExecution:true,unconfirmed:true});await h.generate();await h.nodes.v5Stop.onclick();await flush();
 assert.equal(h.nodes.v5ProgressTitle.textContent,'中止未确认');assert.match(h.nodes.v5StageProgressText.textContent,/未收到/);
});
test('stop during model inference prevents late result auto execution',async()=>{
 const h=harness({deferPlan:true});h.context.m3V5Voice.onVoice('2号机前进5米',false);await flush();
 await h.nodes.v5Stop.onclick();h.releasePlan();await flush();await flush();
 assert.equal(h.runs,0);assert.equal(h.cancels,0);assert.match(h.nodes.v5StageProgressText.textContent,/未下发/);
});
test('new completed task displays verified action completion',async()=>{
 const h=harness();await h.generate();assert.equal(h.nodes.v5TaskProgress.value,2);assert.equal(h.nodes.v5ProgressTitle.textContent,'执行完成');
});
