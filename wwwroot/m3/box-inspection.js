(() => {
  const panel = $('boxInspection');
  const direction = $('boxHeading');
  const limit = $('boxLimit');
  const scenario = $('boxScenario');
  const start = $('boxStart');
  const approach = $('boxApproach');
  const stop = $('boxStop');
  const reset = $('boxReset');
  const status = $('boxStatus');
  const photo = $('boxPhoto');
  const canvas = $('boxView');
  const ctx = canvas.getContext('2d');
  const compass = {北:0, 东北:45, 东:90, 东南:135, 南:180, 西南:225, 西:270, 西北:315};
  const simulationSpeed = 25;
  let session = null;
  let pending = null;

  function matches(text) {
    return /箱子|纸箱|货箱|快递箱|包装箱|找箱|搜箱/.test(text);
  }

  function headingChoices(value) {
    if (Object.hasOwn(compass, value)) return [[compass[value], value]];
    const absolute = /^(?:航向|罗盘)?(\d+(?:\.\d+)?)(?:°|度)$/.exec(value);
    if (absolute && Number(absolute[1]) < 360) return [[Number(absolute[1]), '罗盘航向']];
    const relative = /^([东西南北])偏([东西南北])(\d+(?:\.\d+)?)(?:°|度)$/.exec(value);
    if (relative && Number(relative[3]) <= 90) {
      const a = compass[relative[1]], b = compass[relative[2]];
      const delta = (b - a + 540) % 360 - 180;
      if (Math.abs(delta) === 90) return [[(a + Math.sign(delta) * Number(relative[3]) + 360) % 360, value]];
    }
    const ambiguous = /^([东西])([南北])(\d+(?:\.\d+)?)(?:°|度)$/.exec(value);
    if (!ambiguous) return [];
    const [, first, second, angle] = ambiguous;
    return [...headingChoices(first + '偏' + second + angle + '°'),
      ...headingChoices(second + '偏' + first + angle + '°')];
  }

  const chineseDigits = '零一二三四五六七八九';
  const number = '[0-9零〇一二两三四五六七八九十百]+(?:[.点][0-9零〇一二三四五六七八九]+)?';
  const headingPattern = new RegExp(
    '[东西南北]偏[东西南北]' + number + '(?:°|度)|[东西][南北]' + number +
    '(?:°|度)|(?:罗盘|航向)' + number + '(?:°|度)|(?:向|往|沿|朝|去|前往)' +
    number + '(?:°|度)|[东西][南北](?![0-9零〇一二两三四五六七八九十百])|[东西南北](?![偏东西南北])', 'g');

  function toNumber(value) {
    const [whole, fraction] = value.replace(/〇/g, '零').replace(/两/g, '二').split(/[.点]/);
    const digit = c => c >= '0' && c <= '9' ? Number(c) : chineseDigits.indexOf(c);
    const n = /^[0-9]+$/.test(whole) ? Number(whole)
      : /[十百]/.test(whole) ? [...whole.matchAll(/([零一二三四五六七八九]?)(百|十)|([零一二三四五六七八九])/g)]
        .reduce((sum, [, coefficient, unit, single]) => sum + (unit ?
          (coefficient ? digit(coefficient) : 1) * (unit === '百' ? 100 : 10) : digit(single)), 0)
      : Number([...whole].map(digit).join(''));
    return n + (fraction ? Number('0.' + [...fraction].map(digit).join('')) : 0);
  }

  function normalize(text) {
    return text.normalize('NFKC').replace(/[\s，。！？、,!?；;：:]/g, '').replace(/\.$/, '');
  }

  function numericHeading(text) {
    return text.replace(new RegExp(number, 'g'), value => String(toNumber(value)))
      .replace(/^(?:去|往|沿|朝|向|前往)(?=\d)/, '');
  }

  function parameters(phrase) {
    const aircraft = [...phrase.matchAll(new RegExp('(' + number + ')号(?:无人机|飞机|机器|机)?','g'))]
      .map(match => toNumber(match[1]));
    const units = [...new Set(aircraft)];
    if (units.length > 1 || units.some(i => !Number.isInteger(i) || i < 1 || i > drones.length)) {
      return {error:'请明确指定一架有效的飞机。'};
    }
    const directions = [...phrase.matchAll(headingPattern)].map(([heading]) => numericHeading(heading));
    const headings = [...new Set(directions)];
    if (headings.length > 1) return {error:'口令里有多个方向，请明确一个搜索航向。'};
    const distances = [...new Set([...phrase.matchAll(new RegExp('(' + number + ')(?:米|公尺)','g'))]
      .map(match => toNumber(match[1])))];
    if (distances.length && (distances.length > 1 || !Number.isInteger(distances[0]) ||
        distances[0] < 5 || distances[0] > 100)) {
      return {error:'请指定一个 5～100 米的最远搜索航程。'};
    }
    return {
      aircraft: units.length ? units[0] - 1 : null,
      choices: headings.length ? headingChoices(headings[0]) : [],
      distance: distances[0] ?? 100,
    };
  }

  function directIntent(phrase) {
    return /^(?:请让|请|让|麻烦)?(?:[一二两三四1-4]号(?:无人机|飞机|机器|机)?|无人机|飞机)?(?:你|帮我|请)?(?:前往|去|到|朝|沿着?|往|向|飞往)[东西南北罗航0-9][东西南北偏方航向罗盘度°0-9.一二两三四五六七八九十百零〇点米公尺最远以内不超过最多]*(?:(?:搜索|查找|寻找|找)(?:一个|一只|个)?(?:箱子|纸箱|货箱|快递箱|包装箱)(?:找到(?:了)?(?:后)?(?:就|再)?|发现后|发现了就|并)(?:拍(?:一张)?照|拍一张照片|拍个照|留一张照片)|(?:拍摄|拍)(?:一个|一只|个)?(?:箱子|纸箱|货箱|快递箱|包装箱)(?:照片)?)$/.test(phrase);
  }

  function cancelPending() {
    pending?.abort();
    pending = null;
  }

  async function interpret(text, token, request) {
    const response = await fetch('/api/ai/plan', {
      method:'POST',
      headers:{'Content-Type':'application/json',Authorization:'Bearer ' + token},
      body:JSON.stringify({surface:'web', task:'box_inspection', text}),
      signal:request.signal,
    });
    const data = await response.json();
    if (!response.ok) throw Error(data?.detail || '模型解析失败（HTTP ' + response.status + '）');
    return data?.intent === 'search_box_photo';
  }

  function point(origin, heading, distance) {
    const angle = heading * Math.PI / 180;
    return {lat:origin.lat + distance * Math.cos(angle) / 111320,
      lon:origin.lon + distance * Math.sin(angle) / (111320 * Math.cos(origin.lat * Math.PI / 180)),
      alt:origin.alt, yaw:heading};
  }

  function current(s) {
    if (!s || session !== s) return false;
    return s.real ? s.drone.mode === 'ws'
      : s.drone.mode === 'sim' && s.drone.sim === s.sim;
  }

  function selected(s) {
    const targets = targetDrones();
    return s.named || (targets.length === 1 && targets[0] === s.drone);
  }

  function setState(s, phase, message, now = performance.now()) {
    s.phase = phase;
    s.since = now;
    status.textContent = message;
    const draft = phase === 'draft';
    direction.disabled = limit.disabled = scenario.disabled = !draft;
    start.hidden = !draft;
    start.disabled = direction.value === '';
    approach.hidden = s.real || phase !== 'candidate';
    stop.hidden = !['search', 'candidate', 'approach'].includes(phase);
    reset.hidden = !['done', 'failed'].includes(phase);
    reset.textContent = s.real ? '重新发起' : '重新模拟';
    canvas.hidden = s.real || !['search', 'candidate', 'approach', 'done'].includes(phase);
    mv.dirty = true;
    renderView(s);
  }

  function renderView(s) {
    if (s.real) return;
    ctx.fillStyle = '#182333';
    ctx.fillRect(0, 0, canvas.width, canvas.height);
    ctx.fillStyle = '#a9c4df';
    ctx.font = '13px sans-serif';
    ctx.fillText('模拟画面', 12, 22);
    if (!s.box) return;
    const w = s.phase === 'done' ? 110 : 56 + Math.round((s.approachProgress || 0) * 54);
    const x = canvas.width / 2 - w / 2, y = canvas.height / 2 - w / 3;
    ctx.fillStyle = '#a27451';
    ctx.fillRect(x, y, w, w * 0.67);
    ctx.strokeStyle = '#68e4ad';
    ctx.lineWidth = 2;
    ctx.strokeRect(x-4, y-4, w+8, w*0.67+8);
    ctx.fillStyle = '#cbffe6';
    ctx.fillText('测试箱 · ' + s.box.id, x, y-11);
  }

  function fail(s, reason) {
    s.routes = [];
    s.box = null;
    setState(s, 'failed', reason + '，演示任务已停止。');
  }

  function generate(text) {
    if (!matches(text)) return null;
    cancelPending();
    panel.parentElement.closest('details').open = true;
    if (session && ['search','candidate','approach'].includes(session.phase)) {
      return '当前找箱任务还在进行，请先完成或停止。';
    }
    session = null;
    mv.dirty = true;
    panel.hidden = true;
    const phrase = normalize(text);
    if (/别|不要|不用|无需|禁止|取消|停止|改成|改为/.test(phrase)) {
      return '口令包含否定、停止或改动，请明确这次要执行的找箱任务。';
    }
    const args = parameters(phrase);
    if (args.error) return args.error;
    if (directIntent(phrase)) return showDraft(args);
    const token = $('aiToken').value.trim();
    if (!token) return '这句需要语义解析，请填入大模型访问令牌。';
    const request = new AbortController();
    pending = request;
    const timeout = setTimeout(() => request.abort(), 62000);
    interpret(text, token, request).then(found => {
      if (pending !== request) return;
      $('aiStatus').textContent = found ? showDraft(args) : '未确认是「找箱后拍照」任务。请明确要找箱，并说明找到后才拍照。';
    }).catch(error => {
      if (pending === request) $('aiStatus').textContent = error.name === 'AbortError'
        ? '找箱口令解析超时。' : error.message;
    }).finally(() => {
      clearTimeout(timeout);
      if (pending === request) pending = null;
    });
    return '正在理解找箱口令…';
  }

  function showDraft(request) {
    const targets = targetDrones();
    const named = request.aircraft !== null;
    if (!named && targets.length !== 1) return '请只勾选一架飞机，或在口令里指定机号。';
    const drone = named ? drones[request.aircraft] : targets[0];
    const real = drone?.mode === 'ws';
    if (!real && (drone?.mode !== 'sim' || !drone.sim)) {
      return '目标机未连接：请先连接该机，或开启演示模式。';
    }

    const choices = request.choices.length ? request.choices : Object.entries(compass).map(([label, value]) => [value, label]);
    direction.replaceChildren(...(request.choices.length !== 1 ? [new Option('请选择明确的航向', '')] : []),
      ...choices.map(([value, label]) => new Option(label + ' · ' + value + '°', String(value))));
    limit.value = String(request.distance);
    photo.hidden = true;
    photo.removeAttribute('href');
    panel.hidden = false;
    const s = {drone, sim:drone.sim, named, real, routes:[]};
    session = s;
    $('boxHeadingLabel').textContent = real ? '找箱拍照 · 真机' : '找箱拍照 · 演示';
    scenario.parentElement.hidden = real;
    const message = request.choices.length === 1
      ? (real ? '核对航向和最远搜索航程，再开始真机找箱拍照。' : '核对航向和最远搜索航程，再开始模拟搜索。')
      : request.choices.length > 1 ? '方向有两种解释，请先选定航向。' : '口令缺少明确方向，请选择搜索航向。';
    setState(s, 'draft', message);
    preview(s);
    return drone.name + (real ? ' · 找箱拍照（真机）' : ' · 找箱拍照演示');
  }

  function preview(s) {
    const distance = Number(limit.value);
    const heading = Number(direction.value);
    const paramOk = direction.value !== '' &&
      Number.isInteger(distance) && distance >= 5 && distance <= 100;
    // 真机搜索用机载 RTK/里程积分, 不依赖网页定位新鲜度; 演示仍要求实时位置
    const valid = current(s) && paramOk && (s.real || hasLivePosition(s.drone));
    s.routes = valid && s.drone.pos ? [{color:s.drone.color, pts:[s.drone.pos, point(s.drone.pos, heading, distance)]}] : [];
    start.disabled = !valid;
    mv.dirty = true;
  }

  function startSearch(s, heading, distance, testCase) {
    const origin = {...s.drone.pos};
    const target = point(point(origin, heading, distance * 0.56), (heading + 90) % 360, Math.min(3, distance * .1));
    s.origin = origin;
    s.pose = origin;
    s.heading = heading;
    s.distance = distance;
    s.testCase = testCase;
    s.target = target;
    s.frames = 0;
    s.box = null;
    s.approachProgress = 0;
    s.lossAt = Infinity;
    s.routes = [{color:s.drone.color, pts:[origin, point(origin, heading, distance)]}];
    s.sim.boxInspectionPose = origin;
    setState(s, 'search', '正在模拟搜索，等待同一只箱子连续出现。');
  }

  start.onclick = () => {
    const s = session;
    if (!current(s) || s.phase !== 'draft') return;
    preview(s);
    if (start.disabled || !selected(s)) return;
    const heading = Number(direction.value), distance = Number(limit.value);
    if (s.real) { startReal(s, heading, distance); return; }
    const testCase = scenario.value;
    confirmAction('确认模拟搜索 · ' + s.drone.name, '航向 ' + heading + '°，最远 ' + distance + ' 米。',
      () => {
        if (!current(s) || s.phase !== 'draft' || !selected(s) || !hasLivePosition(s.drone)) return;
        if (heading !== Number(direction.value) || distance !== Number(limit.value) || testCase !== scenario.value) return;
        startSearch(s, heading, distance, testCase);
      }, '开始模拟搜索');
  };

  approach.onclick = () => {
    const s = session;
    if (!current(s) || s.phase !== 'candidate' || !s.box) return;
    const candidate = s.box;
    confirmAction('确认接近路线 · ' + s.drone.name, '确认地图上的接近路线。到位悬停后生成一张模拟照片。',
      () => {
        if (!current(s) || s.phase !== 'candidate' || s.box !== candidate ||
            !selected(s) || !hasLivePosition(s.drone)) return;
        setState(s, 'approach', '沿已确认路线模拟接近。');
      }, '确认目标和接近路线');
  };

  /* ---- 真机全流程: BOX_START → 1s BOX_STAT 续租+状态 → BOX_EVT 推送 → 终态 BOX_STOP ----
     机载事件行: TRK,BOX_EVT,<state>,<id>,<epoch>,<flown>,<detail>
     状态回包:   TRK,<rid>,OK,BOX,<state>,<heading>,<flown>,<limit>,<id>,<detail>
     机载租约 3.5s, 必须 ≤1s 轮询 BOX_STAT 续租, 否则任务失联自停。 */
  const realPhaseText = {
    TURN:'正在转向搜索航向…', AIM:'对准航向，云台就位…',
    SEARCH:'沿航向搜索箱子中…', FOUND:'已确认箱子，自动接近中…',
    APPROACH:'接近箱子中…', HOVER:'到位悬停…', LEVEL:'云台回中…',
    PITCH_DOWN:'云台下俯对准箱子…', SHOOT:'已触发快门…',
    WAIT_PHOTO:'等待相机拍摄回执…', RECENTER:'拍摄完成，云台回中…',
  };
  function realStopPoll(s) { if (s.poll) { clearInterval(s.poll); s.poll = null; } }
  function realCleanup(s) {
    realStopPoll(s);
    if (s.drone.mode !== 'off') chReq(s.drone, 'BOX_STOP', '');
  }
  function realFail(s, reason) {
    realCleanup(s);
    s.routes = [];
    setState(s, 'failed', reason);
  }
  function applyReal(s, st) {
    if (session !== s || !s.real) return;
    if (st.flown !== undefined && isFinite(st.flown)) s.flown = st.flown;
    if (st.id) s.boxId = st.id;
    const state = st.state;
    if (state === 'SUCCESS') {
      realCleanup(s);
      setState(s, 'done', '拍照成功：已识别箱子并完成俯拍（搜索里程 ' + (s.flown||0).toFixed(1) + ' 米）。照片存于机载相机。');
      log('sy', '找箱拍照成功', s.drone);
      return;
    }
    if (state === 'NOT_FOUND') {
      realCleanup(s);
      setState(s, 'failed', '未查找到：已飞满 ' + (s.distance||0) + ' 米仍未识别到箱子。');
      log('er', '找箱未查找到（达搜索上限）', s.drone);
      return;
    }
    if (state === 'FAILED' || state === 'STOPPED') {
      realCleanup(s);
      setState(s, 'failed', (state === 'STOPPED' ? '任务已停止' : '任务失败') + (st.detail ? '：' + st.detail : ''));
      return;
    }
    const phase = ['FOUND','APPROACH','HOVER','LEVEL','PITCH_DOWN','SHOOT','WAIT_PHOTO','RECENTER'].includes(state) ? 'approach' : 'search';
    let text = realPhaseText[state] || state;
    if (state === 'SEARCH') text = '沿 ' + s.heading + '° 搜索中，已飞 ' + (s.flown||0).toFixed(1) + ' / ' + s.distance + ' 米';
    if (state === 'TURN') text = '正在转向 ' + s.heading + '°…';
    setState(s, phase, text);
  }
  function pollReal(s) {
    if (session !== s || !s.real || s.pollBusy) return;
    if (s.drone.mode === 'off') { realFail(s, '目标机已断连，任务状态未知。'); return; }
    s.pollBusy = true;
    chReq(s.drone, 'BOX_STAT', '').then(f => {
      s.pollBusy = false;
      if (session !== s || !s.real) return;
      if (!f) {
        s.miss = (s.miss || 0) + 1;
        if (s.miss >= 4) realFail(s, '状态查询连续无回包，链路异常。');
        return;
      }
      s.miss = 0;
      if (f[2] === 'OK' && f[3] === 'BOX') {
        applyReal(s, {state:f[4], heading:+f[5], flown:+f[6], limit:+f[7], id:+f[8], detail:f[9]});
      } else if (typeof f[2] === 'string' && f[2].startsWith('ERROR:')) {
        realFail(s, '机载状态查询错误：' + f[2].slice(6));
      }
    });
  }
  function startReal(s, heading, distance) {
    confirmAction('确认真机找箱 · ' + s.drone.name,
      '航向 ' + heading + '°，最远 ' + distance + ' 米，速度 1.5 m/s。无人机将转向该航向前飞搜索，识别到箱子自动接近并俯拍一张；飞满上限仍未识别将回报未查找到。执行会中止该机当前航迹/跟踪。',
      () => {
        if (!current(s) || s.phase !== 'draft' || !selected(s)) return;
        if (heading !== Number(direction.value) || distance !== Number(limit.value)) return;
        s.heading = heading; s.distance = distance; s.flown = 0; s.miss = 0;
        setState(s, 'search', '正在下发真机找箱指令…');
        chReq(s.drone, 'BOX_START', heading + ',' + distance + ',1.5').then(f => {
          if (session !== s) return;
          if (!f) { realFail(s, '找箱指令无回包（链路超时），请检查连接后重试。'); return; }
          if (f[2] === 'OK') {
            log('tx', '真机找箱已受理：航向 ' + heading + '° 上限 ' + distance + 'm', s.drone);
            setState(s, 'search', '真机找箱已受理，等待转向…');
            s.poll = setInterval(() => pollReal(s), 1000);   // 1s 续租(机载租约3.5s)
            pollReal(s);
          } else {
            realFail(s, '机载拒绝：' + (typeof f[2] === 'string' && f[2].startsWith('ERROR:') ? f[2].slice(6) : f.slice(2).join(',')));
          }
        });
      }, '开始找箱拍照');
  }
  function onBoxEvent(d, f) {
    const s = session;
    if (!s || !s.real || s.drone !== d) return;
    applyReal(s, {state:f[2], id:+f[3], epoch:+f[4], flown:+f[5], detail:f[6]});
  }

  stop.onclick = () => {
    const s = session;
    if (!s) return;
    if (s.real) {
      if (['search','candidate','approach'].includes(s.phase)) {
        realCleanup(s);
        setState(s, 'failed', '操作员已停止真机找箱任务。');
      }
      return;
    }
    fail(s, '操作员停止');
  };
  reset.onclick = () => {
    const s = session;
    if (!current(s)) return;
    photo.hidden = true;
    photo.removeAttribute('href');
    setState(s, 'draft', s.real ? '核对参数后可重新发起真机找箱。' : '核对参数后可重新模拟搜索。');
    preview(s);
  };
  direction.onchange = limit.oninput = () => { if (session?.phase === 'draft') preview(session); };

  function tick(now) {
    const s = session;
    if (!s || s.phase === 'failed' || s.phase === 'done') return;
    if (s.real) {
      // 真机进度由 BOX_STAT 轮询与 BOX_EVT 推送驱动; 这里只盯连接状态变化
      if (!current(s) && ['search','approach'].includes(s.phase)) realFail(s, '目标机连接状态已改变。');
      return;
    }
    if (!current(s)) { fail(s, '目标机的演示状态已改变'); return; }
    if (s.phase === 'draft') { preview(s); return; }
    if (!selected(s)) { fail(s, '目标机选择已改变'); return; }
    if (!hasLivePosition(s.drone) || (s.testCase === 'position' && now - s.since >= 750)) {
      fail(s, '定位失效');
      return;
    }
    if (now >= s.lossAt) {
      fail(s, '目标丢失');
      return;
    }
    if (s.phase === 'search') {
      const duration = Math.max(2500, s.distance / simulationSpeed * 1000);
      const walked = s.distance * Math.min(1, (now-s.since) / duration);
      s.pose = point(s.origin, s.heading, walked);
      s.sim.boxInspectionPose = s.pose;
      if (walked >= s.distance) { fail(s, '到达搜索上限，未确认箱子'); return; }
      if (s.testCase !== 'none' && walked >= s.distance * .36) {
        s.frames++;
        if (s.frames >= 3) {
          s.box = {id:'BOX-01', origin:s.pose, target:s.target};
          if (s.testCase === 'lost') s.lossAt = now + 1250;
          s.routes = [{color:'#68e4ad', pts:[s.pose, s.target]}];
          setState(s, 'candidate', '已确认测试箱并悬停。请核对标框和地图上的接近路线。', now);
        }
      }
      return;
    }
    if (s.phase !== 'approach') return;
    const {origin,target} = s.box;
    const duration = Math.max(1500, dist3d(origin,target) / simulationSpeed * 1000);
    const fraction = Math.min(1, (now-s.since) / duration);
    s.approachProgress = fraction;
    s.pose = {...origin, lat:origin.lat + fraction*(target.lat-origin.lat),
      lon:origin.lon + fraction*(target.lon-origin.lon)};
    s.sim.boxInspectionPose = s.pose;
    if (fraction < 1) {
      renderView(s);
      return;
    }
    setState(s, 'done', '已模拟到位悬停并拍摄一张。');
    photo.href = canvas.toDataURL('image/png');
    photo.hidden = false;
  }

  setInterval(() => tick(performance.now()), 150);
  // parseVoice: 只读解析(机号/方向/距离), 供语音侦察复用同一套方向口径; 不创建会话、不下发。
  window.m3BoxInspection = {matches, generate, cancelPending, onEvent:onBoxEvent, parseVoice:(text)=>parameters(normalize(text)), get routes() {return session?.routes || [];}};
})();
