/* 语音技能链: 把「X号机 + 方向 + 任务」显式分解为三个skill再执行。
   ①机号 skill: 点名唯一一架飞机;
   ②转向 skill: 绝对方位(东偏南30°/航向120°)直接取罗盘航向;
      相对转角(往右20°/左转40°)用实时机头姿态换算: 目标航向=(当前航向±转角+360)%360,
      姿态缺失/过期(>3.5s)拒绝执行, 不猜航向;
   ③任务 skill: 拍箱子→既有找箱确认流程(BOX_START_V3/BOX_START, 复用 execBoxSkill),
      跟踪人→既有定向搜人跟随流程(m3PersonSearch, TASK_START FOLLOW)。
   本模块只做解析与编排, 下发/续租/确认门全部复用既有流程, 不新增协议动词。 */
((root)=>{
  const CN_NUM='0-9零〇一二两三四五六七八九十百点';
  const TURN_RE=new RegExp('(左转|左偏转|左偏|左旋转|左旋|左转向|向左转|往左转|朝左转|往左|向左|左|右转|右偏转|右偏|右旋转|右旋|右转向|向右转|往右转|朝右转|往右|向右|右)(?:转|偏转|旋转)?([0-9.零〇一二两三四五六七八九十百点]+)(?:°|度)');
  const digits={零:0,〇:0,一:1,二:2,两:2,三:3,四:4,五:5,六:6,七:7,八:8,九:9};
  function number(s){
    if(/^\d+(\.\d+)?$/.test(s))return Number(s);
    if([...s].every(c=>c in digits))return Number([...s].map(c=>digits[c]).join(''));
    const parts=s.split('点');if(parts.length>2)return NaN;
    const [integer,decimal]=parts;let total=0,current=null,lastUnit=1000;
    for(const c of integer){if(c in digits){if(current!==null&&current!==0)return NaN;current=digits[c];}else if(c==='十'||c==='百'){const unit=c==='十'?10:100;if(unit>=lastUnit)return NaN;total+=(current??1)*unit;current=null;lastUnit=unit;}else return NaN;}
    let value=total+(current||0);
    if(parts.length===2){if(!decimal||![...decimal].every(c=>c in digits))return NaN;value+=Number('0.'+[...decimal].map(c=>digits[c]).join(''));}
    return value;
  }
  function normalize(text){return String(text).normalize('NFKC').replace(/[\s，。！？、,!?；;：:]/g,'');}
  // 相对转角解析: 只认「左/右(转)N度」; 返回{delta(左负右正),text}或{error}或null
  function relativeTurn(text){
    const t=normalize(text);
    if(/(?:左|右)[转偏旋]*(?:[-−负]\s*[0-9零〇一二两三四五六七八九十百点])/.test(t))return{error:'转角必须是非负数，方向用左/右表达'};
    const m=t.match(TURN_RE);
    if(!m)return null;
    const rest=t.replace(m[0],'');
    if(/[东西南北偏°度]|航向|罗盘|方位角|点钟/.test(rest.replace(/速度|米每秒|上限|最多|不超过|范围|距离|米/g,'')))return{error:'相对转角不能与罗盘方向混用，请只说一种方向'};
    if((t.match(/°|度/g)||[]).length>1)return{error:'请只指定一个转角'};
    if(/[-−负]/.test(m[2]))return{error:'转角必须是非负数，方向用左/右表达'};
    const angle=number(m[2]);
    if(!Number.isFinite(angle)||angle<=0||angle>180)return{error:'相对转角须在0至180度之间（不含0）'};
    const sign=m[1].includes('左')?-1:1;
    return{delta:sign*angle,text:m[0]};
  }
  // 任务词: 拍箱子(含同音容错)或跟踪人; 返回 'box'|'person'|null
  function taskOf(phrase){
    if(/(?:拍摄|拍照|拍下|拍|搜索|搜寻|寻找|探索|查找|找)(?:一下|一个|个)?(?:箱子|纸箱|货箱|快递箱|包装箱|[箱厢缃湘镶驤]子)|找箱|搜箱/.test(phrase))return'box';
    if(/(?:跟踪|追踪|跟随|侦察|侦查)(?:一下)?(?:人|人员|人物|行人|目标)?/.test(phrase))return'person';
    return null;
  }
  // 三段分解: 返回{aircraft,turn:{kind,delta?,text},task}或{error}或null(不归本技能管)
  function parse(text){
    const phrase=normalize(text);
    const task=taskOf(phrase);
    if(!task)return null;
    if(/不要|别|不执行|停止|中止|取消|关闭/.test(phrase))return null; // 否定/停止走既有流程
    const turn=relativeTurn(phrase);
    if(!turn)return null; // 绝对方位口令归既有 execBoxSkill / m3PersonSearch
    if(turn.error)return{error:turn.error};
    const core=root.m3BoxInspection;
    if(!core?.parseVoice)return{error:'方向解析模块尚未加载'};
    const info=core.parseVoice(phrase);
    if(info?.error)return{error:info.error};
    const calls=[...new Set([...phrase.matchAll(/([一二两三四1-4])号(?:无人机|飞机|机器|机)?/g)].map(m=>({一:1,二:2,两:2,三:3,四:4})[m[1]]||Number(m[1])))];
    if(calls.length>1)return{error:'技能链一次只能指定一架飞机'};
    if(calls.length!==1)return{error:'相对转角口令必须点名机号，如「2号机往右20度拍箱子」'};
    if(task==='person'&&!/(?:人|人员|人物|行人|目标)/.test(phrase)&&!/侦察|侦查/.test(phrase))return{error:'跟踪技能只支持人员，请明确说「跟踪人」'};
    return{aircraft:calls[0],turn:{kind:'relative',delta:turn.delta,text:turn.text},task,distance:info?.distance??100};
  }
  // 转向skill执行: 相对转角→罗盘航向。姿态不新鲜则拒绝(返回{error})。
  function resolveHeading(chain,drone){
    if(chain.turn.kind==='absolute')return{heading:chain.turn.heading,label:chain.turn.text};
    const att=root.liveAttitude?.(drone);
    if(!att||!Number.isFinite(att.yaw))return{error:'机头姿态遥测缺失或已过期，无法换算相对转角；请等待姿态刷新后重试，或改用罗盘方位口令'};
    const heading=(att.yaw+chain.turn.delta+360)%360;
    const dir=chain.turn.delta>0?'右':'左';
    return{heading,label:chain.turn.text+'（当前'+att.yaw.toFixed(0)+'°'+dir+'转'+Math.abs(chain.turn.delta)+'°→'+heading.toFixed(1)+'°）',fromYaw:att.yaw};
  }
  function chainText(chain,drone,resolved){
    const turnLabel=chain.turn.kind==='relative'
      ?'②转向 '+chain.turn.text+(resolved?' → 航向'+resolved.heading.toFixed(1)+'°':'（待姿态换算）')
      :'②转向 '+chain.turn.text+' → 航向'+chain.turn.heading+'°';
    return'技能链 '+chain.aircraft+'号机：①机号 '+drone.name+' · '+turnLabel+' · ③'+(chain.task==='box'?'拍箱子（前飞探索，找到后悬停等确认）':'跟踪人（沿航向搜索，确认后跟随）');
  }
  // 执行入口: dry=试听只报分解; 真执行先换算航向再委托既有任务流程。
  async function dispatch(text,dry){
    const chain=parse(text);
    if(!chain)return false;
    const log=root.voiceLog||(()=>{});
    if(chain.error){log('未执行',chain.error,'#ff8a95');return true;}
    const fleet=root.m3ObjectSearch?.fleet?.()||root.drones||[];
    const drone=fleet[chain.aircraft-1];
    if(!drone||(dry?drone.mode==='off':drone.mode!=='ws')){log('未命中',chain.aircraft+'号机不在线（真机任务仅支持真机连接）','#ff8a95');return true;}
    if(dry){log('命中',chainText(chain,drone,null)+'（试听，未下发）','#ffd479');return true;}
    const resolved=resolveHeading(chain,drone);
    if(resolved.error){log('未执行',resolved.error,'#ff8a95');return true;}
    log('命中',chainText(chain,drone,resolved),'#a8f0c8');
    if(chain.task==='box'){
      if(typeof root.execBoxSkill!=='function'){log('未执行','找箱技能流程未加载','#ff8a95');return true;}
      // 委托既有找箱确认流程: parsed.aircraft 为0基索引
      await root.execBoxSkill(text,false,{aircraft:chain.aircraft-1,choices:[[resolved.heading,resolved.label]],distance:chain.distance});
      return true;
    }
    const person=root.m3PersonSearch;
    if(!person?.begin){log('未执行','人员搜索技能流程未加载','#ff8a95');return true;}
    const defaults=root.m3VisionSettings?.defaults?.()||{limit:20,speed:1,goal:.35};
    await person.begin({aircraft:chain.aircraft,heading:resolved.heading,direction:resolved.label,targetClass:0,target:'人',label:'person',limit:defaults.limit,speed:defaults.speed,followSpeed:defaults.speed,goal:defaults.goal});
    return true;
  }
  root.m3SkillChain={parse,relativeTurn,resolveHeading,dispatch,chainText};
})(globalThis);
