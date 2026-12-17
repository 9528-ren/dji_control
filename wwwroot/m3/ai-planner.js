(() => {
  const input = $('aiText');
  const status = $('aiStatus');
  const generate = $('aiGenerate');
  const execute = $('aiExecute');
  const labels = {
    PREPARE: '准备（含起飞）',
    ASCEND: '上升（载荷预设高度）',
    DEPART: '出发（载荷预设目的地）',
    STATUS: '查询语音飞行状态',
    GO_HOME: '返航并降落',
    RECENTER: '云台回中',
    PITCH_UP: '云台上仰',
    PITCH_DOWN: '云台下俯',
    FORM_FRONT: '切换前队形',
    FORM_VERTICAL: '切换竖队形',
    FORM_ORIGIN: '编队回原点',
    FOLLOW_START: '开启人物跟踪',
    FOLLOW_STOP: '停止目标跟踪',
    CANCEL_BRAKE: '解除紧急刹停锁定',
    CH_PREVIEW: '预览编排航迹',
    CH_FEED: '喂入编排航迹',
    CH_EXEC: '执行编排航迹',
    CH_ABORT: '中止编排',
  };
  let draft = null;
  let request = null;

  const routeSteps = new Set(['CH_PREVIEW', 'CH_FEED', 'CH_EXEC', 'CH_ABORT']);
  const rawGimbal = new Set(['RECENTER', 'PITCH_UP', 'PITCH_DOWN']);
  const roleSteps = new Set(['DEPART', 'FORM_FRONT', 'FORM_VERTICAL', 'FORM_ORIGIN']);
  const notices = {
    RECENTER: '云台回中指令已发送，请查看画面确认到位。',
    PITCH_UP: '云台上仰指令已发送，请查看画面确认到位。',
    PITCH_DOWN: '云台下俯指令已发送，请查看画面确认到位。',
    FOLLOW_START: '人物跟踪指令已受理，载荷将自动开启检测并锁定视野中的人员目标。',
    FOLLOW_STOP: '已停止目标跟踪并悬停。',
    CANCEL_BRAKE: '已发送解除刹停锁定指令，请轻推摇杆确认水平控制恢复。',
    CH_EXEC: '载荷已受理编排。并行模式请在航迹面板查看各机进度。',
  };

  function choreography() {
    return {
      sequential: $('chSeq').checked,
      routes: [...chState.targets].sort((a, b) => a-b).map(i => ({
        i, name: chState.plans[i].name, text: chState.plans[i].text,
      })),
    };
  }

  function online(d) {
    return d.mode === 'sim' || (d.mode === 'ws' && d.ws?.readyState === 1 &&
      (!d.viaRelay || d.devOnline));
  }

  function choreographyJobs(step, routes) {
    if (!routes.length) throw Error('请先在任务编排面板勾选目标机。');
    return routes.map(({i, name, text}) => {
      const d = drones[i];
      if (step !== 'CH_PREVIEW' && !online(d)) throw Error(d.name + '未连接。');
      if (step === 'CH_ABORT') return {d};
      const pts = chParseText(text, d.name);
      if (!name.trim() || !pts?.length) throw Error(d.name + '缺少有效航迹或航迹名称。');
      if (step === 'CH_EXEC' && d.mode !== 'sim' &&
          (d.flight !== 2 || d.rtk?.sol !== 4 || !d.rtk.fix)) {
        throw Error(d.name + '需要确认处于空中且 RTK 为固定解。');
      }
      return {d, name, pts};
    });
  }

  async function submitChoreography(step, jobs, sequential, checkConnection) {
    checkConnection();
    if (step === 'CH_PREVIEW') {
      chState.previews = jobs.map(({d, pts}) => ({color:d.color, name:d.name, pts}));
      mv.dirty = true;
      return;
    }
    if (step === 'CH_ABORT') {
      chState.run = null;
      const replies = await Promise.all(jobs.map(({d}) => chReq(d, 'ABORT', '')));
      const failed = jobs.filter((_, i) => replies[i]?.[2] !== 'OK').map(({d}) => d.name);
      if (failed.length) throw Error('未确认中止：' + failed.join('、'));
      return;
    }
    if (chState.feeding || chState.run) throw Error('已有编排正在喂入或执行。');
    if (step === 'CH_EXEC') {
      if (!await chRun(jobs, sequential, checkConnection)) throw Error('载荷未确认编排，请查看任务日志。');
      return;
    }
    chState.feeding = $('chFeed').disabled = true;
    try {
      for (const {d, name, pts} of jobs) {
        $('chProg').style.width='0%';
        if (!await chFeedOne(d, name, pts, false, checkConnection)) throw Error(d.name + '航迹写入未确认。');
      }
    } finally {
      chState.feeding = $('chFeed').disabled = false;
    }
  }

  function stepLabel(plan, step) {
    if (plan.move) return step === 'CH_FEED' ? '写入前进航迹' : '执行前进航迹';
    return plan.takeoff && step === 'PREPARE' ? '起飞并原地悬停' : labels[step];
  }

  function connectionSnapshot(targets) {
    return targets.map(drone => ({
      drone, mode:drone.mode, connection:drone.mode === 'sim' ? drone.sim : drone.ws,
    }));
  }

  function connectionUnchanged(snapshot) {
    return snapshot.every(({drone, mode, connection}) => drone.mode === mode &&
      (mode === 'sim' ? drone.sim : drone.ws) === connection);
  }

  function watchPlan(plan, snapshots) {
    const selected = plan.steps.some(step => !routeSteps.has(step)) ? plan.targets : [];
    const routes = plan.steps.some(step => routeSteps.has(step)) ? plan.choreo.routes.map(({i}) => drones[i]) : [];
    plan.connections = [...new Set([...selected, ...routes])].map(drone =>
      snapshots?.find(item => item.drone === drone) || connectionSnapshot([drone])[0]);
    plan.simulated = plan.connections.length > 0 && plan.connections.every(item => item.mode === 'sim');
    return plan;
  }

  const connectionChangedMessage = '目标机连接或演示状态已切换，请重新生成计划。';
  window.m3AiRefreshTransport = () => {
    if (draft && !connectionUnchanged(draft.connections)) {
      invalidate();
      render(connectionChangedMessage);
    }
  };

  function parsePresetFlight(text) {
    const normalized = text.normalize('NFKC').replace(/[\s，。！？、,.!?]/g, '');
    const match = /^(?:请|让|请让)?(?:([一二两三四1-4])号(?:无人机|飞机|机器|机)?)?((?:原地)?起飞|(?:按预设)?出发|返航(?:并降落)?)(?:确定|确认)?$/.exec(normalized);
    if (!match) return null;
    const [, number, action] = match;
    const takeoff = action.endsWith('起飞');
    if (!number && !takeoff) return null;
    const numbers = {一: 1, 二: 2, 两: 2, 三: 3, 四: 4};
    const step = takeoff ? 'PREPARE' : action.startsWith('返航') ? 'GO_HOME' : 'DEPART';
    return {aircraft: number ? (numbers[number] || Number(number)) - 1 : null, step};
  }

  function parseRelativeMove(text) {
    const match = /^(?:请让|请|让)?\s*(?:([一二两三四1-4])\s*号\s*(?:无人机|飞机|机器|机)?|无人机|飞机)?[\s,，]*(?:前进|向前(?:飞(?:行)?)?)\s*(\d+(?:\.\d+)?|五)\s*(?:米|公尺)[\s,，。!！]*(?:确认|确定)?[。!！]?$/.exec(text.normalize('NFKC'));
    if (!match) return null;
    const numbers = {一:1, 二:2, 两:2, 三:3, 四:4, 五:5};
    return {
      aircraft: match[1] ? (numbers[match[1]] || Number(match[1])) - 1 : null,
      distance: numbers[match[2]] || Number(match[2]),
    };
  }

  function rtkFixed(drone) {
    return typeof fixedTrackRtk === 'function'
      ? fixedTrackRtk(drone)
      : drone.rtk ? drone.rtk.fix === true : drone.pos.sol === 50;
  }

  function movePose(drone, now) {
    if (!online(drone)) throw Error(drone.name + '未连接。');
    if (drone.flight !== 2) throw Error(drone.name + '尚未确认在空中，请先起飞。');
    const pos = fbLivePosition(drone, now);
    if (drone.mode !== 'sim' && !rtkFixed(drone)) throw Error(drone.name + ' RTK 未达到固定解。');
    if (taskRunning(drone)) throw Error(drone.name + '已有航迹在执行。');
    const attitude = liveAttitude(drone, now);
    if (!attitude) throw Error(drone.name + '没有实时机头航向。');
    return {pos, yaw:attitude.yaw};
  }

  function checkMoveClear(job, pos, now) {
    const {d, pts} = job;
    const eastScale = 111320 * Math.cos(pos.lat * Math.PI / 180);
    const project = p => ({x:(p.lon - pos.lon) * eastScale, y:(p.lat - pos.lat) * 111320});
    const [start, end] = pts.map(project);
    const gap = Math.max(2, safetyThreshold());
    for (const other of drones) {
      if (other === d || (other.mode === 'sim') !== (d.mode === 'sim') ||
          !aircraftHasPresence(other, now) || other.flight === 0) continue;
      if (!hasLivePosition(other, now) || (other.posTs && Math.abs(now - other.posTs) > POSITION_TTL)) {
        throw Error(other.name + '的位置未确认，暂不能检查航迹间距。');
      }
      const neighbor = project(other.pos);
      if (Math.min(fbPointSegment(neighbor, {x:0, y:0}, end), fbPointSegment(neighbor, start, end)) < gap) {
        throw Error(other.name + '距拟飞航迹的水平间距不足 ' + gap + ' 米。');
      }
    }
  }

  function makeMovePlan(command, targets) {
    const named = command.aircraft !== null;
    if (!named && targets.length !== 1) {
      throw Error('请只勾选一架目标机，或在口令中指定机号，比如「3号机前进5米」。');
    }
    const d = named ? drones[command.aircraft] : targets[0];
    const {distance} = command;
    if (!(distance >= 1 && distance <= 20)) throw Error('前进距离须在 1～20 米之间。');
    const now = Date.now();
    const {pos, yaw} = movePose(d, now);
    const latScale = 111320;
    const lonScale = latScale * Math.cos(pos.lat * Math.PI / 180);
    if (lonScale < 1000) throw Error('当前位置无法计算前进航迹。');
    const angle = yaw * Math.PI / 180;
    const end = {lat:pos.lat + Math.cos(angle) * distance / latScale,
      lon:pos.lon + Math.sin(angle) * distance / lonScale};
    const text = [pos, end].map(({lat, lon}) =>
      [lat.toFixed(7), lon.toFixed(7), pos.alt.toFixed(1), 0, 0, '-', 0, 1].join(',')).join('\n');
    const pts = chParseText(text, d.name);
    if (!pts?.length) throw Error('计算出的前进航迹超出载荷范围。');
    const name = 'mv_' + randToken().slice(0, 10) + '_' + (d.i + 1);
    const job = {d, name, pts};
    checkMoveClear(job, pos, now);
    return watchPlan({
      steps:['CH_FEED', 'CH_EXEC'], targets:[d], named, next:0,
      choreo:{routes:[{i:d.i}]},
      move:{job, pos:{...pos}, yaw, distance},
      preview:[{color:d.color, name:d.name, pts}],
    });
  }

  function validateMove(plan) {
    const {job, pos:origin, yaw:direction} = plan.move;
    const now = Date.now();
    const {pos, yaw} = movePose(job.d, now);
    if (job.d.mode === 'sim') return;
    const turn = Math.abs(((yaw - direction + 540) % 360) - 180);
    if (dist3d(pos, origin) > 1 || turn > 5) {
      throw Error(job.d.name + '的起点或机头朝向已变化，请重新生成航迹。');
    }
    checkMoveClear(job, pos, now);
  }

  function moveDescription(plan) {
    const {job, distance, yaw} = plan.move;
    return job.d.name + '沿机头航向 ' + (Math.round(yaw) % 360) + '° 前进 ' + distance +
      ' 米，相对高度 ' + job.pts[0].h + ' 米。';
  }

  async function submitRelativeMove(plan, step, validate) {
    validate();
    const {d, name, pts} = plan.move.job;
    if (chState.feeding || chState.run) throw Error('已有编排正在喂入或执行。');
    if (step === 'CH_FEED') {
      chState.feeding = $('chFeed').disabled = true;
      try {
        $('chProg').style.width = '0%';
        if (!await chFeedOne(d, name, pts, true, validate)) throw Error(d.name + '航迹写入未确认。');
      } finally {
        chState.feeding = $('chFeed').disabled = false;
      }
      return;
    }
    const run = {jobs:[plan.move.job]};
    chState.run = run;
    d.trkEvt = null;
    try {
      const reply = await chReq(d, 'EXEC', encName(name) + ',2');
      if (chState.run !== run || reply?.[2] !== 'OK') {
        throw Error(d.name + '执行未获确认，请在航迹面板核对状态。' +
          (reply?.[2]?.startsWith('ERROR:') ? ' 载荷回执：' + reply[2].slice(6) : ''));
      }
    } finally {
      if (chState.run === run) chState.run = null;
    }
  }

  function takeoffStatus(targets) {
    if (!targets.length) return '请指定机号，或在飞行控制区勾选目标机。';
    for (const drone of targets) {
      if (!online(drone)) return drone.name + '未连接，等待载荷和 App 上线。';
      if (drone.mode === 'sim') continue;
      if (!hasLivePosition(drone)) return drone.name + '没有有效定位，等待飞控恢复定位后再确认。';
      if (drone.flight !== 0) return drone.name + '尚未确认处于地面且电机停转。';
    }
    return '';
  }

  function departureStatus(drone, named) {
    if (named && drone.i >= 3) return drone.name + '没有配置出发预设角色。';
    if (!online(drone)) return drone.name + '未连接，等待载荷和 App 上线。';
    if (drone.mode === 'sim') return '';
    if (drone.flight !== 2) return drone.name + '尚未确认在空中。出发是飞往预设点，请先完成起飞。';
    if (!hasLivePosition(drone)) return drone.name + '没有有效定位，等待飞控恢复定位。';
    return rtkFixed(drone) ? '' : drone.name + ' RTK 未达到固定解，暂不能出发。';
  }

  function presetStatus(plan, step) {
    if (step === 'PREPARE') return takeoffStatus(plan.targets);
    if (step === 'DEPART') return plan.targets.map(d => departureStatus(d, plan.named)).find(Boolean) || '';
    return '';
  }

  function translateFlightError(error) {
    return {
      telemetry: '飞控定位无效或遥测不完整、过期',
      flightctrl: '飞控接口未就绪',
      authority: '未取得飞控控制权',
      ground: '飞控未确认地面且电机停转',
      takeoff: '飞控未确认起飞',
      landed: '飞控未确认空中状态',
    }[error] || error;
  }

  function render(message) {
    status.textContent = message;
    $('aiSteps').replaceChildren(...(draft?.steps || []).map((step, index) => {
      const item = document.createElement('li');
      item.textContent = stepLabel(draft, step) + (index < draft.next ? (rawGimbal.has(step) ? '（已发送）' : '（已确认）') : '');
      return item;
    }));
    execute.hidden = !draft || draft.blocked || draft.next >= draft.steps.length;
  }

  function invalidate() {
    window.m3BoxInspection?.cancelPending();
    request?.abort();
    request = null;
    generate.disabled = false;
    if (draft?.preview && draft.preview === chState.previews) {
      chState.previews = null;
      mv.dirty = true;
    }
    draft = null;
    render('');
  }
  input.addEventListener('input', invalidate);

  window.m3AiDictation = (text) => {
    if (!$('aiDictation').checked) return false;
    $('aiPlanner').open = true;
    invalidate();
    input.value = text.slice(0, input.maxLength);
    render('识别结果已填入。核对文字后点生成计划。');
    return true;
  };

  function normalizeHomophones(text) {
    return text
      .replace(/[树数书术述束竖恕署曙][队對][形型行]/g, '竖队形')
      .replace(/(返回到|返回|回到)[圆元远园源院原缘][点點]/g, '$1原点')
      .replace(/[回会汇绘](到)?[圆元远园源院原缘][点點]/g, (_, d) => '回' + (d || '') + '原点')
      .replace(/[圆元远园源院原缘][点點](?:[队對][形型行]|编队)/g, '原点队形')
      .replace(/(?:跟[综中从踪]|根[踪综])/g, '跟踪');
  }

  generate.onclick = async () => {
    const rawText = input.value.trim();
    const text = normalizeHomophones(rawText);
    const targets = targetDrones();
    const choreo = choreography();
    if (!text) {
      render('请输入任务口令。');
      return;
    }
    if (window.m3BoxInspection?.matches(text) || /箱子|纸箱|货箱|快递箱|包装箱|找箱|搜箱/.test(text)) {
      invalidate();
      render(window.m3BoxInspection?.generate(text) || '找箱演示暂不可用。');
      return;
    }
    const move = parseRelativeMove(text);
    if (move) {
      invalidate();
      try {
        draft = makeMovePlan(move, targets);
        chState.previews = draft.preview;
        mv.dirty = true;
        render((draft.simulated ? '演示模式。' : '') + moveDescription(draft) +
          '航迹已预览，请核对后先写入，再确认执行。');
      } catch (error) {
        render(error.message);
      }
      return;
    }
    const preset = parsePresetFlight(text);
    if (preset) {
      invalidate();
      const named = preset.aircraft !== null;
      const selected = named ? [drones[preset.aircraft]] : targets;
      if (!selected.length) {
        render(takeoffStatus(selected));
        return;
      }
      const step = preset.step;
      draft = watchPlan({steps:[step], targets:selected, named, takeoff:step === 'PREPARE', choreo, next:0});
      const notReady = presetStatus(draft, step);
      render(notReady || '目标：' + selected.map(d => d.name).join('、') +
        (draft.simulated ? '。演示模式。核对后逐步确认。' : '。核对后逐步确认。'));
      return;
    }
    if (/起飞/.test(text)) {
      invalidate();
      render('请单独生成起飞计划，例如「3号无人机起飞」。起飞完成后可再生成后续任务。');
      return;
    }
    if (location.protocol === 'http:' && !['localhost','127.0.0.1','[::1]'].includes(location.hostname)) {
      render('请通过 HTTPS 打开公网控制台，再输入大模型访问令牌。');
      return;
    }
    if (location.protocol === 'file:') {
      render('请通过本地联调服务或 HTTPS 网站打开此页。');
      return;
    }
    invalidate();
    const candidates = connectionSnapshot(drones);
    const active = new AbortController();
    request = active;
    generate.disabled = true;
    render('正在生成计划…');
    const timeout = setTimeout(() => active.abort(), 65000);
    try {
      const token = $('aiToken').value.trim();
      const headers = { 'Content-Type': 'application/json' };
      if (token) headers.Authorization = 'Bearer ' + token;
      const response = await fetch('/api/ai/plan', {
        method: 'POST', headers, body: JSON.stringify({text, surface:'web'}), signal: active.signal,
      });
      const data = await response.json().catch(() => null);
      if (request !== active) return;
      if (!response.ok) throw Error(data?.detail || '模型请求失败（HTTP ' + response.status + '）');
      if (!Array.isArray(data?.steps) || data.steps.length > 6 ||
          data.steps.some(step => typeof step !== 'string' ||
            step === 'GO_HOME' || !Object.prototype.hasOwnProperty.call(labels, step)) || typeof data.note !== 'string') {
        throw Error('服务返回的计划格式无效。');
      }
      if (data.note || !data.steps.length) {
        render(data.note || '没有可提交的阶段。');
        return;
      }
      const plan = watchPlan({steps:data.steps, targets, choreo, next:0}, candidates);
      if (!connectionUnchanged(plan.connections)) {
        render(connectionChangedMessage);
        return;
      }
      draft = plan;
      render(plan.simulated ? '演示模式，请逐步确认。' :
        '请逐步确认。编排使用编排面板的机位和现有航迹；其他动作使用飞行控制区的勾选机位。');
    } catch (error) {
      if (request === active) render(error.name === 'AbortError' ? '模型请求超时。' : error.message);
    } finally {
      clearTimeout(timeout);
      if (request === active) {
        request = null;
        generate.disabled = false;
      }
    }
  };

  const completed = {
    PREPARE: new Set(['PREPARED']),
    ASCEND: new Set(['READY', 'ASCENDED']),
    DEPART: new Set(['COMPLETE', 'DONE']),
    FORM_FRONT: new Set(['COMPLETE', 'DONE']),
    FORM_VERTICAL: new Set(['COMPLETE', 'DONE']),
    FORM_ORIGIN: new Set(['COMPLETE', 'DONE']),
  };
  async function submitStep(drone, step, role, checkConnection) {
    checkConnection();
    if (step === 'GO_HOME') {
      if (!send(drone, 'GO_HOME')) throw Error('返航指令发送失败');
      return;
    }
    if (step === 'CANCEL_BRAKE') {
      const reply = await chReq(drone, 'CANCEL_BRAKE', '');
      if (reply?.[2] === 'OK') return;
      if (reply?.[2]?.startsWith('ERROR:') && !['unknown', 'badcmd', 'verb'].includes(reply[2].slice(6))) {
        throw Error(translateFlightError(reply[2].slice(6)));
      }
      if (!send(drone, 'CANCEL_BRAKE')) throw Error('解除刹停指令发送失败');
      return;
    }
    if (step === 'FOLLOW_START' || step === 'FOLLOW_STOP') {
      if (typeof window.m3SubmitFollowStep !== 'function') throw Error('视觉跟踪模块不可用');
      await window.m3SubmitFollowStep(drone, step === 'FOLLOW_START', checkConnection);
      return;
    }
    if (rawGimbal.has(step)) {
      if (!send(drone, step)) throw Error('云台指令发送失败');
      return;
    }
    const id = step === 'STATUS' ? null : randToken();
    const roleArg = roleSteps.has(step) && [1, 2, 3].includes(role) ? ',' + role : '';
    const args = !id ? 'STATUS' : step + ',' + id + roleArg;
    const deadline = Date.now() + (step === 'PREPARE' ? 110000 : 55000);
    let reply = await chReq(drone, 'VOICE_LATEST', args);
    while (true) {
      checkConnection();
      if (reply?.[2]?.startsWith('ERROR:')) throw Error(translateFlightError(reply[2].slice(6)));
      if (reply?.[2] === 'OK' && reply[3] === 'VOICE2') {
        onVoiceOk(drone, reply);
        if (!id) return;
        if (reply[5] === id && completed[step].has(reply[4])) return;
        if (reply[5] === id && !['PREPARING', 'ASCENDING', 'DEPARTING', 'FORMING'].includes(reply[4])) {
          throw Error(translateFlightError(reply[6] || reply[4]));
        }
      }
      if (!id || Date.now() >= deadline ||
          (drone.mode !== 'sim' && !(drone.mode === 'ws' && drone.ws?.readyState === 1))) {
        throw Error('未确认载荷完成');
      }
      await new Promise(resolve => setTimeout(resolve, 1500));
      checkConnection();
      reply = await chReq(drone, 'VOICE_LATEST', 'STATUS');
    }
  }

  execute.onclick = () => {
    const plan = draft;
    if (!plan || plan.blocked || plan.next >= plan.steps.length || $('cfm').classList.contains('show')) return;
    if (!connectionUnchanged(plan.connections)) {
      window.m3AiRefreshTransport();
      return;
    }
    const checkConnection = () => {
      if (draft !== plan || !connectionUnchanged(plan.connections)) throw Error(connectionChangedMessage);
    };
    const step = plan.steps[plan.next];
    const route = routeSteps.has(step);
    function targetsValid() {
      if (route && !plan.move) return JSON.stringify(choreography()) === JSON.stringify(plan.choreo);
      if (plan.named) return plan.targets.every(d => drones[d.i] === d);
      const current = targetDrones();
      return current.length === plan.targets.length && current.every((d, i) => d === plan.targets[i]);
    }
    if (!targetsValid()) {
      invalidate();
      render('目标机、航迹或执行顺序已更改，请重新生成。');
      return;
    }

    const validateMoveStep = () => {
      checkConnection();
      if (!targetsValid()) throw Error('目标机已更改，请重新生成航迹。');
      validateMove(plan);
    };
    let jobs;
    try {
      if (plan.move) validateMoveStep();
      else if (route) jobs = choreographyJobs(step, plan.choreo.routes);
      else if (!plan.targets.length) throw Error('请在飞行控制区勾选目标机。');
      const reason = presetStatus(plan, step);
      if (reason) throw Error(reason);
    } catch (error) {
      render(error.message);
      return;
    }

    const roleChoice = plan.named ? 'auto' : $('voiceRole')?.value || 'auto';
    const roles = plan.targets.map(d => roleChoice === 'auto' ? d.i + 1 : Number(roleChoice));
    const allowLockedOrigin = step === 'FORM_ORIGIN' && roleChoice === 'auto';
    if (roleSteps.has(step) && !allowLockedOrigin && (roles.some(role => ![1,2,3].includes(role)) ||
        new Set(roles).size !== roles.length)) {
      render('出发和变阵需要每架目标机使用不同的 1～3 号角色。');
      return;
    }
    const targetNames = plan.move ? plan.move.job.d.name : route
      ? jobs.map(({d, name, pts}) => d.name + (name ? ' · ' + name + '（' + pts.length + ' 点）' : '')).join('、')
      : plan.targets.map((d, i) => d.name + (roleSteps.has(step) && [1,2,3].includes(roles[i]) ? '（角色 ' + roles[i] + '）' : '')).join('、');
    const detail = plan.move ? (plan.simulated ? '演示模式。' : '') + moveDescription(plan) +
      (step === 'CH_FEED' ? '本步仅写入航迹。' : '本步从当前位置飞向航迹终点，载荷会将云台调至水平。请核对航迹和空域。')
      : plan.simulated ? '演示模式，指令由网页模拟。'
      : step === 'CH_EXEC' ? (plan.choreo.sequential ? '按编排顺序执行' : '同时下发') +
        '载荷已保存的同名航迹，请核对航迹、位置和空域。'
      : step === 'PREPARE' ? '载荷将执行起飞，请确认桨叶周围和空域安全。'
      : step === 'DEPART' ? '飞机将飞往载荷内预设的场地点，请核对场地和空域。'
      : step === 'GO_HOME' ? '飞机将飞回自己的起飞点并自动降落。'
      : '按当前面板的目标和载荷预设提交。';
    confirmAction('确认第 ' + (plan.next + 1) + ' 步：' + stepLabel(plan, step),
      '目标：' + targetNames + '。' + detail, async () => {
        if (!connectionUnchanged(plan.connections)) {
          invalidate();
          render(connectionChangedMessage);
          return;
        }
        if (draft !== plan || !targetsValid()) {
          invalidate();
          render('草案、目标机或航迹已更改，请重新生成。');
          return;
        }
        try {
          if (plan.move) validateMoveStep();
          else if (route) jobs = choreographyJobs(step, plan.choreo.routes);
          else if (!plan.targets.every(online)) throw Error('有目标机离线，本步未提交。');
          const reason = presetStatus(plan, step);
          if (reason) throw Error(reason);
        } catch (error) {
          render(error.message);
          return;
        }
        execute.disabled = generate.disabled = input.disabled = true;
        render('正在提交第 ' + (plan.next + 1) + ' 步…');
        try {
          if (plan.move) await submitRelativeMove(plan, step, validateMoveStep);
          else if (route) await submitChoreography(step, jobs, plan.choreo.sequential, checkConnection);
          else {
            const results = await Promise.allSettled(plan.targets.map((d, i) => submitStep(d, step, roles[i], checkConnection)));
            const failures = results.flatMap((result, i) => result.status === 'rejected' ?
              [plan.targets[i].name + '：' + result.reason.message] : []);
            if (failures.length) throw Error(failures.join('；'));
          }
          plan.next++;
          const result = plan.move
            ? (plan.simulated ? '演示模式 · ' : '') + (step === 'CH_FEED'
              ? '前进航迹已保存。确认下一步才会执行。'
              : '前进航迹已受理。请在航迹面板查看执行进度。')
            : step === 'GO_HOME' && !plan.simulated
            ? '已发送返航指令，请查看飞控回执和飞行状态。'
            : plan.simulated ? '演示模式 · 第 ' + plan.next + ' 步已确认。'
            : notices[step] || '第 ' + plan.next + ' 步已确认。';
          if (draft === plan) render(result);
        } catch (error) {
          plan.blocked = true;
          if (draft === plan) render('本步未全部完成。' + error.message);
        } finally {
          execute.disabled = generate.disabled = input.disabled = false;
        }
      });
  };
})();