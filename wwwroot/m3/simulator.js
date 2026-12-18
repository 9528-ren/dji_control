/* Offline multi-aircraft physics/vision simulator + DJI Assistant 2 bridge panel. */
(() => {
  const BASE_LAT = 32.05;
  const BASE_LON = 118.78;
  const LON_SCALE = 111320 * Math.cos(BASE_LAT * Math.PI / 180);

  const state = {
    paused: false,
    speed: 1,
    personMode: 'static', // 'static' | 'patrol'
    twoPersons: false,
    patrolT: 0,
    persons: [
      { id: 7, active: true, x: -9, y: 8, label: '目标 #7' },
      { id: 8, active: false, x: -5, y: 10, label: '目标 #8' },
    ],
    cam: {
      az: 38,
      el: 26,
      dist: 24,
      focus: 'fleet', // 'fleet' | 'selected'
      showTrails: true,
      showLinks: true,
      preset: 'iso',
    },
    rotorPhase: 0,
    assistant2: {
      port: 18106,
      auto: false,
      mirror: false,
      last: null,
      timer: null,
    },
  };

  function xyToLatLon(x, y) {
    return { lat: BASE_LAT + y / 111320, lon: BASE_LON + x / LON_SCALE };
  }
  function latLonToXy(lat, lon) {
    return { x: (lon - BASE_LON) * LON_SCALE, y: (lat - BASE_LAT) * 111320 };
  }
  function homePose(index) {
    const x = (index - 1.5) * 6;
    const ll = xyToLatLon(x, 0);
    return { lat: ll.lat, lon: ll.lon, alt: 0, yaw: 0 };
  }
  function wrapYaw(deg) {
    return ((deg % 360) + 360) % 360;
  }
  function yawDelta(target, current) {
    return ((target - current + 540) % 360) - 180;
  }

  function stepTowardPose(pose, target, dt, linearSpeed = 2.0, yawRate = 75) {
    const north = (target.lat - pose.lat) * 111320;
    const east = (target.lon - pose.lon) * 111320 * Math.cos(pose.lat * Math.PI / 180);
    const dz = target.alt - pose.alt;
    const dist = Math.hypot(north, east, dz);
    const stepDist = Math.max(0.01, linearSpeed * dt);
    if (dist > 0.001) {
      const frac = Math.min(1, stepDist / dist);
      pose.lat += (target.lat - pose.lat) * frac;
      pose.lon += (target.lon - pose.lon) * frac;
      pose.alt += dz * frac;
    }
    const targetYaw = target.yaw == null ? pose.yaw : wrapYaw(target.yaw);
    const dy = yawDelta(targetYaw, pose.yaw);
    const maxTurn = yawRate * dt;
    if (Math.abs(dy) <= maxTurn) pose.yaw = targetYaw;
    else pose.yaw = wrapYaw(pose.yaw + Math.sign(dy) * maxTurn);
    const remNorth = (target.lat - pose.lat) * 111320;
    const remEast = (target.lon - pose.lon) * 111320 * Math.cos(pose.lat * Math.PI / 180);
    const remDist = Math.hypot(remNorth, remEast, target.alt - pose.alt);
    return remDist < 0.12 && Math.abs(yawDelta(targetYaw, pose.yaw)) < 2.0;
  }

  function activePersons() {
    return state.persons.filter((p, idx) => idx === 0 ? p.active : (p.active && state.twoPersons));
  }

  function projectPersonsForDrone(pose) {
    const droneXy = latLonToXy(pose.lat, pose.lon);
    const heading = pose.yaw * Math.PI / 180;
    const fx = Math.sin(heading), fy = Math.cos(heading);
    const rx = Math.cos(heading), ry = -Math.sin(heading);
    const visible = [];
    for (const person of activePersons()) {
      const dx = person.x - droneXy.x;
      const dy = person.y - droneXy.y;
      const forward = dx * fx + dy * fy;
      const right = dx * rx + dy * ry;
      const horiz = Math.hypot(dx, dy);
      if (forward < 0.8 || horiz > 40) continue;
      const angle = Math.atan2(right, forward) * 180 / Math.PI;
      if (Math.abs(angle) > 55) continue;
      const nx = Math.max(0.08, Math.min(0.92, 0.5 + (angle / 110)));
      const boxH = Math.max(0.12, Math.min(0.68, 2.4 / Math.max(2.5, horiz)));
      const boxW = Math.max(0.06, boxH * 0.45);
      const ny = Math.max(0.2, Math.min(0.82, 0.56 - (pose.alt - 4) * 0.015));
      visible.push({
        id: person.id,
        x: Math.round(nx * 10000),
        y: Math.round(ny * 10000),
        w: Math.round(boxW * 10000),
        h: Math.round(boxH * 10000),
        conf: Math.max(72, Math.min(96, Math.round(96 - horiz * 0.6))),
        dist: horiz,
        angle,
        person,
      });
    }
    return visible;
  }

  function emitVdet(d, s) {
    const boxes = projectPersonsForDrone(s.pose);
    s.lastBoxes = boxes;
    const head = `VDET,${s.flwEpoch},${++s.flwFrame},30,1920,1080,${boxes.length}`;
    const tail = boxes.map(b => `${b.id},0,${b.x},${b.y},${b.w},${b.h},${b.conf}`).join(',');
    onLine(d, tail ? `${head},${tail}` : head);
  }

  function initSimState(d) {
    const pose = homePose(d.i);
    const xy = latLonToXy(pose.lat, pose.lon);
    return {
      mapPts: 0, mapFrames: 0, visRecv: 0, visDet: 0, sessPts: 0,
      tracks: [], run: null, lastRun: null, voice: 'IDLE', voiceRequest: '-',
      upg: null, pose, home: { ...pose },
      att: { pitch: 0, roll: 0 },
      trail3d: [{ x: xy.x, y: xy.y, z: 0 }],
      motion: null, // {kind, target, speed, onDone}
      rthActive: false,
      flwOn: false, flwEpoch: '', flwFrame: 0, flwPing: 0, flwId: null,
      flwSpeed: 0.8, flwHeightFrac: 0.35, flwReconHeading: null,
      lastBoxes: [],
    };
  }

  function handleCommand(d, line) {
    const s = d.sim;
    if (!s) return false;
    if (line === 'GO_HOME' || line === 'GO_HOME_RTK') {
      // Highest priority: preempt any running track/motion/vision/preset task.
      s.run = null; s.motion = null; s.flwId = null; s.flwOn = false; s.flwReconHeading = null; s.voice = 'IDLE';
      const home = s.home || homePose(d.i);
      const xy = latLonToXy(s.pose.lat, s.pose.lon);
      const hxy = latLonToXy(home.lat, home.lon);
      if (d.flight !== 2 && s.pose.alt <= 0.1 && Math.hypot(xy.x - hxy.x, xy.y - hxy.y) < 0.2) {
        s.rthActive = false;
        onLine(d, 'OK');
        onLine(d, 'FLT,0');
        emitPose(d, s);
        return true;
      }
      s.rthActive = true;
      s.motion = {
        kind: 'rth',
        target: { lat: home.lat, lon: home.lon, alt: Math.max(s.pose.alt, 5), yaw: home.yaw },
        speed: 3.5,
        onDone: () => {
          s.motion = {
            kind: 'rth_land',
            target: { lat: home.lat, lon: home.lon, alt: 0, yaw: home.yaw },
            speed: 2.5,
            onDone: () => {
              s.rthActive = false;
              onLine(d, 'FLT,0');
              onLine(d, 'FLTMSG,返航并降落完成(仿真)');
            },
          };
        },
      };
      onLine(d, 'OK');
      return true;
    }
    if (s.rthActive && (/^(?:TAKEOFF|LANDING|MOVE_(?:FORWARD|BACKWARD|LEFT|RIGHT))$/.test(line))) {
      onLine(d, 'ERROR:rth_in_progress');
      return true;
    }
    if (line === 'TAKEOFF') {
      s.run = null;
      s.motion = {
        kind: 'takeoff',
        target: { lat: s.pose.lat, lon: s.pose.lon, alt: Math.max(5.5, s.pose.alt), yaw: s.pose.yaw },
        speed: 3.0,
        onDone: () => { onLine(d, 'FLT,2'); onLine(d, 'FLTMSG,起飞完成(仿真)'); },
      };
      onLine(d, 'OK');
      return true;
    }
    if (line === 'LANDING') {
      s.run = null; s.flwId = null;
      s.motion = {
        kind: 'land',
        target: { lat: s.pose.lat, lon: s.pose.lon, alt: 0, yaw: s.pose.yaw },
        speed: 2.5,
        onDone: () => { onLine(d, 'FLT,0'); onLine(d, 'FLTMSG,降落完成(仿真)'); },
      };
      onLine(d, 'OK');
      return true;
    }
    if (/^MOVE_(FORWARD|BACKWARD|LEFT|RIGHT)$/.test(line)) {
      if (d.flight !== 2) { onLine(d, 'ERROR:not_airborne'); return true; }
      const turns = { MOVE_FORWARD: 0, MOVE_BACKWARD: 180, MOVE_LEFT: -90, MOVE_RIGHT: 90 };
      const heading = (s.pose.yaw + turns[line]) * Math.PI / 180;
      const tLat = s.pose.lat + 2 * Math.cos(heading) / 111320;
      const tLon = s.pose.lon + 2 * Math.sin(heading) / (111320 * Math.cos(s.pose.lat * Math.PI / 180));
      s.motion = {
        kind: 'move',
        target: { lat: tLat, lon: tLon, alt: s.pose.alt, yaw: s.pose.yaw },
        speed: 2.5,
      };
      onLine(d, 'OK');
      return true;
    }
    return false;
  }

  function handleTrk(d, line) {
    const f = line.split(',');
    const rid = f[1], verb = f[2];
    const s = d.sim;
    const emit = x => onLine(d, 'TRK,' + rid + ',' + x);

    if (s.rthActive) {
      const readOnly = verb === 'STAT' || verb === 'LIST' || verb === 'FOLLOW_STAT'
        || ((verb === 'VOICE' || verb === 'VOICE_LATEST') && f[3] === 'STATUS');
      if (!readOnly) {
        emit('ERROR:rth_in_progress');
        return true;
      }
    }

    if (verb === 'VOICE_LATEST' || verb === 'VOICE') {
      const version = verb === 'VOICE' ? 'VOICE1' : 'VOICE2';
      if (f[3] === 'STATUS') {
        emit('OK,' + version + ',' + (s.voice || 'IDLE') + ',' + (s.voiceRequest || '-') + ',仿真模式');
        return true;
      }
      const action = f[3];
      if (verb === 'VOICE' && ((action === 'ASCEND' && s.voice !== 'PREPARED') || (action === 'DEPART' && s.voice !== 'READY'))) {
        emit('ERROR:need_previous_stage');
        return true;
      }
      s.voiceRequest = f[4] || '-';
      s.run = null;
      const role = Number(f[5]) || (d.i + 1);
      if (action === 'PREPARE') {
        s.voice = 'PREPARING';
        onLine(d, 'FLT,2');
        s.motion = {
          kind: 'voice',
          target: { lat: s.pose.lat, lon: s.pose.lon, alt: Math.max(1.0, s.pose.alt), yaw: s.pose.yaw },
          speed: 1.0,
          minDuration: 0.8,
          elapsed: 0,
          onDone: () => { s.voice = 'PREPARED'; },
        };
      } else if (action === 'ASCEND') {
        s.voice = 'ASCENDING';
        onLine(d, 'FLT,2');
        s.motion = {
          kind: 'voice',
          target: { lat: s.pose.lat, lon: s.pose.lon, alt: s.pose.alt + 1.0, yaw: s.pose.yaw },
          speed: 1.0,
          minDuration: 0.8,
          elapsed: 0,
          onDone: () => { s.voice = 'READY'; },
        };
      } else if (action === 'DEPART') {
        s.voice = 'DEPARTING';
        onLine(d, 'FLT,2');
        const station = xyToLatLon((role - 2) * 5, 10);
        s.motion = {
          kind: 'voice',
          target: { lat: station.lat, lon: station.lon, alt: 7.0, yaw: 33 },
          speed: 4.0,
          minDuration: 1.0,
          elapsed: 0,
          onDone: () => { s.voice = 'COMPLETE'; },
        };
      } else if (action === 'FORM_FRONT' || action === 'FORM_VERTICAL' || action === 'FORM_ORIGIN') {
        s.voice = 'FORMING';
        const idx = role - 2;
        const pos = action === 'FORM_FRONT'
          ? { ...xyToLatLon(0, 10 + idx * 5), alt: 7.0 }
          : action === 'FORM_VERTICAL'
            ? { ...xyToLatLon(0, 10), alt: Math.max(2, 7.0 + idx * 3) }
            : { ...xyToLatLon(idx * 5, 10), alt: 7.0 };
        s.motion = {
          kind: 'voice',
          target: { lat: pos.lat, lon: pos.lon, alt: pos.alt, yaw: 33 },
          speed: 3.0,
          minDuration: 1.0,
          elapsed: 0,
          onDone: () => { s.voice = 'COMPLETE'; },
        };
      } else if (action === 'STOP') {
        s.motion = null; s.run = null; s.flwId = null;
        s.voice = 'HELD';
      }
      emit('OK,' + version + ',' + s.voice + ',' + (f[4] || '-') + ',仿真模式' + (f[5] ? (' role=' + f[5]) : ''));
      return true;
    }

    if (verb === 'FOLLOW_DETECT') {
      s.flwOn = true;
      s.flwEpoch = s.flwEpoch || String(Date.now());
      emit('OK,QUEUED');
      onLine(d, 'TRK,FOLLOW_EVT,DETECT_READY,0,' + s.flwEpoch);
      emitVdet(d, s);
      return true;
    }
    if (verb === 'FOLLOW_DETECT_STOP') {
      s.flwOn = false; s.flwId = null; s.flwReconHeading = null; s.lastBoxes = [];
      emit('OK,QUEUED');
      onLine(d, 'TRK,FOLLOW_EVT,DETECT_STOPPED,0,' + (s.flwEpoch || '0'));
      return true;
    }
    if (verb === 'FOLLOW_START') {
      if (d.flight !== 2) { emit('ERROR:not_airborne'); return true; }
      s.flwPing = Date.now();
      s.flwReconHeading = null;
      s.motion = null; s.run = null;
      if (!s.flwOn) {
        s.flwOn = true;
        s.flwEpoch = s.flwEpoch || String(Date.now());
        onLine(d, 'TRK,FOLLOW_EVT,DETECT_READY,0,' + s.flwEpoch);
      }
      const reqId = f.length >= 5 ? f[4] : (f.length === 4 ? f[3] : '0');
      s.flwId = (!reqId || reqId === '0') ? '7' : reqId;
      s.flwSpeed = Math.max(0.2, Math.min(3.0, Number(f[5]) || 0.8));
      s.flwHeightFrac = Math.max(0.15, Math.min(0.7, Number(f[6]) || 0.35));
      emit('OK,QUEUED,' + s.flwId);
      emitVdet(d, s);
      return true;
    }
    if (verb === 'FOLLOW_RECON') {
      if (d.flight !== 2) { emit('ERROR:not_airborne'); return true; }
      s.flwPing = Date.now();
      s.flwReconHeading = wrapYaw(Number(f[3]) || 0);
      s.flwSpeed = Math.max(0.2, Math.min(3.0, Number(f[4]) || 0.5));
      s.flwHeightFrac = Math.max(0.15, Math.min(0.7, Number(f[5]) || 0.35));
      s.motion = null; s.run = null;
      if (!s.flwOn) {
        s.flwOn = true;
        s.flwEpoch = s.flwEpoch || String(Date.now());
        onLine(d, 'TRK,FOLLOW_EVT,DETECT_READY,0,' + s.flwEpoch);
      }
      s.flwId = '7';
      emit('OK,QUEUED');
      emitVdet(d, s);
      return true;
    }
    if (verb === 'FOLLOW_STOP') {
      s.flwId = null; s.flwReconHeading = null;
      emit('OK,QUEUED');
      return true;
    }
    if (verb === 'FOLLOW_PING') {
      s.flwPing = Date.now();
      emit('OK');
      return true;
    }
    if (verb === 'EXEC') {
      s.motion = null; s.flwId = null; s.flwReconHeading = null;
      return false;
    }
    if (verb === 'ABORT' || verb === 'TRACK_STOP') {
      const had = Boolean(s.run || s.motion);
      s.run = null; s.motion = null;
      if (had) { emit('OK,0,user'); onLine(d, 'TRK,EVT,ABORT,0,0,'); }
      else emit('OK,0,idle');
      return true;
    }
    return false;
  }

  function emitPose(d, s) {
    onLine(d, 'RTK,4,1,' + (28 + d.i) + ',1');
    onLine(d, 'FLT,' + (d.flight === 2 ? 2 : 0));
    const pose = s.boxInspectionPose || s.pose;
    onLine(d, 'POS,' + pose.lat.toFixed(7) + ',' + pose.lon.toFixed(7) + ',' + pose.alt.toFixed(2) + ',' +
      pose.yaw.toFixed(1) + ',4,' + Date.now() + ',ATT,' + pose.yaw.toFixed(1) + ',0,0,0');
    onLine(d, 'NAV3,' + pose.lat.toFixed(7) + ',' + pose.lon.toFixed(7) + ',' +
      (21.943 + pose.alt).toFixed(3) + ',' + pose.alt.toFixed(3) + ',4,' + Date.now());
  }

  function tickDrone(d) {
    d.simT++;
    const s = d.sim;
    if (!s) return;
    if (s.flwId && Date.now() - s.flwPing > 5000) {
      s.flwId = null;
      s.flwReconHeading = null;
    }
    const dt = state.paused ? 0 : 0.05 * state.speed;
    const prevXy = latLonToXy(s.pose.lat, s.pose.lon);
    const prevAlt = s.pose.alt;

    if (dt > 0) {
      if (s.run) {
        const run = s.run;
        // Skip zero-distance start waypoint in the same tick so consecutive 2m legs never stutter.
        while (run.cur < run.total - 1) {
          const wp = run.waypoints[run.cur];
          const n0 = (wp.lat - s.pose.lat) * 111320;
          const e0 = (wp.lon - s.pose.lon) * 111320 * Math.cos(s.pose.lat * Math.PI / 180);
          const d0 = Math.hypot(n0, e0, wp.alt - s.pose.alt);
          const y0 = wp.yaw == null ? 0 : Math.abs(yawDelta(wrapYaw(wp.yaw), s.pose.yaw));
          if (d0 < 0.12 && y0 < 2.0) run.cur++;
          else break;
        }
        const target = run.waypoints[run.cur];
        const done = stepTowardPose(s.pose, target, dt, Math.max(0.5, target.speed || 1.5), 75);
        if (done) {
          s.pose.lat = target.lat;
          s.pose.lon = target.lon;
          s.pose.alt = target.alt;
          if (target.yaw != null) s.pose.yaw = wrapYaw(target.yaw);
          run.cur++;
          if (run.cur >= run.total) {
            s.lastRun = run; s.run = null;
            emitPose(d, s);
            onLine(d, 'TRK,EVT,DONE,' + run.total + ',' + run.total + ',' + encName(run.name));
          } else {
            onLine(d, 'TRK,EVT,RUN,' + run.cur + ',' + run.total + ',' + encName(run.name));
          }
        }
      } else if (s.motion) {
        const m = s.motion;
        m.elapsed = (m.elapsed || 0) + dt;
        const reached = stepTowardPose(s.pose, m.target, dt, m.speed || 2.0, 75);
        if (reached && m.elapsed >= (m.minDuration || 0)) {
          s.pose.lat = m.target.lat;
          s.pose.lon = m.target.lon;
          s.pose.alt = m.target.alt;
          if (m.target.yaw != null) s.pose.yaw = wrapYaw(m.target.yaw);
          const cb = m.onDone;
          s.motion = null;
          if (cb) cb();
          emitPose(d, s);
        }
      } else if (s.flwId && d.flight === 2) {
        if (s.flwReconHeading != null) {
          const dy = yawDelta(s.flwReconHeading, s.pose.yaw);
          const turn = 60 * dt;
          if (Math.abs(dy) <= turn) s.pose.yaw = s.flwReconHeading;
          else s.pose.yaw = wrapYaw(s.pose.yaw + Math.sign(dy) * turn);
        } else {
          const targetPerson = activePersons().find(p => String(p.id) === String(s.flwId));
          if (targetPerson) {
            const droneXy = latLonToXy(s.pose.lat, s.pose.lon);
            const dx = targetPerson.x - droneXy.x;
            const dy = targetPerson.y - droneXy.y;
            const dist = Math.hypot(dx, dy);
            const desiredDist = Math.max(2.5, Math.min(10, 2.4 / Math.max(0.2, s.flwHeightFrac)));
            const bearing = wrapYaw(Math.atan2(dx, dy) * 180 / Math.PI);
            const turnErr = yawDelta(bearing, s.pose.yaw);
            const maxTurn = 65 * dt;
            if (Math.abs(turnErr) <= maxTurn) s.pose.yaw = bearing;
            else s.pose.yaw = wrapYaw(s.pose.yaw + Math.sign(turnErr) * maxTurn);
            if (Math.abs(dist - desiredDist) > 0.35 && dist > 0.1) {
              const dir = dist > desiredDist ? 1 : -1;
              const move = Math.min(Math.abs(dist - desiredDist), Math.max(0.5, s.flwSpeed) * dt) * dir;
              const nextX = droneXy.x + (dx / dist) * move;
              const nextY = droneXy.y + (dy / dist) * move;
              const ll = xyToLatLon(nextX, nextY);
              s.pose.lat = ll.lat;
              s.pose.lon = ll.lon;
            }
          }
        }
      }
    }

    // Update dynamic pitch/roll tilt & 3D trail from velocity
    const curXy = latLonToXy(s.pose.lat, s.pose.lon);
    if (!s.att) s.att = { pitch: 0, roll: 0 };
    if (dt > 0) {
      const vx = (curXy.x - prevXy.x) / dt;
      const vy = (curXy.y - prevXy.y) / dt;
      const hRad = s.pose.yaw * Math.PI / 180;
      const vFwd = vx * Math.sin(hRad) + vy * Math.cos(hRad);
      const vRight = vx * Math.cos(hRad) - vy * Math.sin(hRad);
      const targetPitch = Math.max(-16, Math.min(16, -vFwd * 3.5));
      const targetRoll = Math.max(-16, Math.min(16, vRight * 3.5));
      s.att.pitch += (targetPitch - s.att.pitch) * 0.35;
      s.att.roll += (targetRoll - s.att.roll) * 0.35;
    } else {
      s.att.pitch *= 0.85;
      s.att.roll *= 0.85;
    }
    if (!s.trail3d) s.trail3d = [];
    const lastPt = s.trail3d[s.trail3d.length - 1];
    if (!lastPt || Math.hypot(curXy.x - lastPt.x, curXy.y - lastPt.y, s.pose.alt - lastPt.z) > 0.25) {
      s.trail3d.push({ x: curXy.x, y: curXy.y, z: s.pose.alt });
      if (s.trail3d.length > 200) s.trail3d.shift();
    }

    if (d.simT % 20 === 0) d.lastHb = Date.now();
    if (d.simT % 5 === 0) emitPose(d, s);
    if (s.flwOn && d.simT % 8 === 0) emitVdet(d, s);
    if (d.visOn && d.simT % 10 === 0) { s.visRecv += 2; s.visDet += 2; }
    if (d.mapOn && d.simT % 20 === 0) {
      s.mapFrames++;
      if (s.mapFrames > 4) s.mapPts += Math.floor(Math.random() * 40 + 10);
    }
  }

  function enableSimCount(count = 3) {
    const wsActive = drones.some(d => d.mode === 'ws');
    if (wsActive) {
      log('er', '当前有实机在线，为避免混用请先断开实机后再进入仿真模式');
      return false;
    }
    for (let i = 0; i < count; i++) {
      if (drones[i].mode !== 'sim') simDrone(drones[i]);
    }
    const tileSel = document.getElementById('tileSrc');
    if (tileSel && tileSel.value === 'gaode') {
      tileSel.value = 'offline';
      tileSel.dispatchEvent(new Event('change'));
    }
    syncUi();
    return true;
  }

  function exitAllSim() {
    for (const d of drones) {
      if (d.mode === 'sim') simDrone(d);
    }
    syncUi();
  }

  function resetScene() {
    state.paused = false;
    state.patrolT = 0;
    state.persons[0].x = -9; state.persons[0].y = 8;
    state.persons[1].x = -5; state.persons[1].y = 10;
    for (const d of drones) {
      if (d.mode !== 'sim') continue;
      d.sim = initSimState(d);
      d.trail = [];
      d.home = { lat: d.sim.pose.lat, lon: d.sim.pose.lon };
      d.flight = 0;
      onLine(d, 'FLT,0');
      onLine(d, 'POS,' + d.sim.pose.lat.toFixed(7) + ',' + d.sim.pose.lon.toFixed(7) + ',0.00,0.0,4,' + Date.now() + ',ATT,0,0,0,0');
      onLine(d, 'NAV3,' + d.sim.pose.lat.toFixed(7) + ',' + d.sim.pose.lon.toFixed(7) + ',21.943,0.000,4,' + Date.now());
    }
    mv.dirty = true;
    log('sy', '仿真场景已重置：所有仿真机回地面起点，状态归零');
    syncUi();
  }

  function quickHoverAll(height = 7) {
    let any = false;
    for (const d of drones) {
      if (d.mode !== 'sim') continue;
      any = true;
      const s = d.sim;
      s.run = null; s.motion = null;
      s.pose.alt = height;
      s.voice = 'READY';
      d.flight = 2;
      onLine(d, 'FLT,2');
      onLine(d, 'POS,' + s.pose.lat.toFixed(7) + ',' + s.pose.lon.toFixed(7) + ',' + height.toFixed(2) + ',' + s.pose.yaw.toFixed(1) + ',4,' + Date.now() + ',ATT,' + s.pose.yaw.toFixed(1) + ',0,0,0');
      onLine(d, 'NAV3,' + s.pose.lat.toFixed(7) + ',' + s.pose.lon.toFixed(7) + ',' + (21.943 + height).toFixed(3) + ',' + height.toFixed(3) + ',4,' + Date.now());
    }
    if (!any) {
      if (enableSimCount(3)) quickHoverAll(height);
      return;
    }
    mv.dirty = true;
    log('sy', `仿真机已置为空中 ${height}m 悬停，可直接测试编队、伴飞、移动与跟踪`);
    syncUi();
  }

  function drawMapOverlay(ctx, toScreen) {
    if (!drones.some(d => d.mode === 'sim')) return;
    for (const person of activePersons()) {
      const ll = xyToLatLon(person.x, person.y);
      const p = toScreen(ll.lat, ll.lon);
      ctx.save();
      ctx.fillStyle = 'rgba(255,196,70,0.22)';
      ctx.beginPath(); ctx.arc(p[0], p[1], 12, 0, Math.PI * 2); ctx.fill();
      ctx.fillStyle = '#ffc446';
      ctx.strokeStyle = '#0a0e15'; ctx.lineWidth = 1.5;
      ctx.beginPath(); ctx.arc(p[0], p[1], 5.5, 0, Math.PI * 2); ctx.fill(); ctx.stroke();
      ctx.font = '11px sans-serif';
      const label = '👤 ' + person.label;
      const tw = ctx.measureText(label).width;
      ctx.fillStyle = 'rgba(10,15,22,0.82)';
      ctx.fillRect(p[0] - tw / 2 - 4, p[1] - 24, tw + 8, 15);
      ctx.fillStyle = '#ffd573';
      ctx.fillText(label, p[0] - tw / 2, p[1] - 13);
      ctx.restore();
    }
  }

  // --- UI Construction ---
  const style = document.createElement('style');
  style.textContent = `
    .mode-switch{display:inline-flex;align-items:center;background:#0c1220;border:1px solid var(--line);border-radius:999px;padding:2px;gap:2px}
    .mode-switch button{border:none;background:transparent;color:var(--muted);padding:5px 12px;border-radius:999px;font-size:12px;font-weight:600;cursor:pointer;min-height:28px}
    .mode-switch button.active-sim{background:rgba(255,182,72,.2);color:#ffd573;box-shadow:inset 0 0 0 1px rgba(255,182,72,.55)}
    .mode-switch button.active-real{background:rgba(47,231,169,.18);color:#6df5c5;box-shadow:inset 0 0 0 1px rgba(47,231,169,.5)}
    .sim-tabs{display:flex;gap:6px;margin-bottom:8px}
    .sim-tabs button{flex:1;min-height:32px;font-size:12px;padding:4px 10px}
    .sim-tabs button.active{border-color:var(--pri);background:rgba(56,200,255,.15);color:#bfefff}
    .sim-canvases{display:grid;grid-template-columns:1fr 1fr;gap:8px}
    @media(max-width:720px){.sim-canvases{grid-template-columns:1fr}}
    .sim-canvas-box{background:#09101d;border:1px solid var(--line);border-radius:8px;padding:6px}
    .sim-canvas-box .cap{font-size:11px;color:var(--muted);margin-bottom:4px;display:flex;justify-content:space-between;align-items:center;gap:6px;flex-wrap:wrap}
    .sim-canvas-box canvas{width:100%;height:140px;display:block;border-radius:6px;background:#070c16}
    .sim-3d-box{background:#08101d;border:1px solid var(--line);border-radius:10px;padding:8px;margin-bottom:8px}
    .sim-3d-bar{display:flex;flex-wrap:wrap;gap:5px;align-items:center;margin-bottom:6px;font-size:11px}
    .sim-3d-bar button.mini{padding:3px 8px;min-height:26px;font-size:11px}
    .sim-3d-bar button.mini.active{border-color:var(--pri);background:rgba(56,200,255,.18);color:#d4f5ff}
    #sim3dCanvas{width:100%;height:320px;display:block;border-radius:8px;background:#060c18;cursor:grab;touch-action:none}
    #sim3dCanvas.dragging{cursor:grabbing}
    .sim-pill-bar{display:flex;flex-wrap:wrap;gap:6px;align-items:center}
  `;
  document.head.appendChild(style);

  // 1. Topbar Mode Switcher
  const header = document.querySelector('header');
  const switcher = document.createElement('div');
  switcher.className = 'mode-switch';
  switcher.id = 'modeSwitch';
  switcher.innerHTML = `<button type="button" id="modeBtnSim">仿真模拟</button><button type="button" id="modeBtnReal">实机控制</button>`;
  const spacer = header?.querySelector('.sp');
  if (header && spacer) header.insertBefore(switcher, spacer);

  // 2. Simulation Console Card in right view (above Multi-Drone Map so immediately visible)
  const simCard = document.createElement('div');
  simCard.className = 'card pri';
  simCard.id = 'simConsoleCard';
  simCard.innerHTML = `
    <h2>🎮 仿真模拟控制台
      <span id="simModeBadge" class="badge">未开启仿真</span>
      <span class="sp"></span>
      <button type="button" id="simQuick3" class="mini">开启3机仿真</button>
      <button type="button" id="simQuickHover" class="mini">一键7m悬停</button>
      <button type="button" id="simPauseBtn" class="mini">暂停</button>
      <button type="button" id="simResetBtn" class="mini">重置场景</button>
    </h2>
    <div class="bd">
      <div class="sim-tabs">
        <button type="button" id="simTabOffline" class="active">内置多机离线仿真（物理 + 视觉）</button>
        <button type="button" id="simTabA2">DJI Assistant 2 硬件在环接入（预留）</button>
      </div>
      <div id="simPaneOffline">
        <div class="sim-pill-bar" style="margin-bottom:8px">
          <button type="button" id="simQuick1" class="mini">仅1号机仿真</button>
          <button type="button" id="simExitBtn" class="mini danger">退出仿真</button>
          <span class="hint">倍速</span>
          <select id="simSpeedSel" aria-label="仿真倍速" style="width:auto;padding:4px 8px">
            <option value="1" selected>1×</option>
            <option value="2">2×</option>
            <option value="4">4×</option>
          </select>
          <span class="hint">虚拟人员</span>
          <select id="simPersonMode" aria-label="虚拟人员移动模式" style="width:auto;padding:4px 8px">
            <option value="static" selected>静止</option>
            <option value="patrol">自动巡逻</option>
          </select>
          <label class="hint" style="display:inline-flex;align-items:center;gap:4px;cursor:pointer">
            <input type="checkbox" id="simTwoPersons" style="margin:0"> 双目标(#7/#8)
          </label>
          <button type="button" id="simPersonN" class="mini" title="虚拟目标#7向北移2米">人↑</button>
          <button type="button" id="simPersonS" class="mini" title="虚拟目标#7向南移2米">人↓</button>
          <button type="button" id="simPersonW" class="mini" title="虚拟目标#7向西移2米">人←</button>
          <button type="button" id="simPersonE" class="mini" title="虚拟目标#7向东移2米">人→</button>
        </div>
        <div class="sim-3d-box">
          <div class="sim-3d-bar">
            <strong style="color:#d6e8ff">3D 立体编队仿真视口</strong>
            <span id="sim3dMeta" class="hint">左键拖拽旋转 · 滚轮缩放</span>
            <span style="flex:1"></span>
            <button type="button" id="camIso" class="mini active">3D 立体</button>
            <button type="button" id="camSide" class="mini">侧视(高度)</button>
            <button type="button" id="camFront" class="mini">斜前45°</button>
            <button type="button" id="camTop" class="mini">俯视</button>
            <button type="button" id="camZoomIn" class="mini">＋</button>
            <button type="button" id="camZoomOut" class="mini">－</button>
            <label class="hint" style="display:inline-flex;align-items:center;gap:3px;cursor:pointer">
              <input type="checkbox" id="camTrailsChk" checked style="margin:0"> 3D轨迹
            </label>
            <label class="hint" style="display:inline-flex;align-items:center;gap:3px;cursor:pointer">
              <input type="checkbox" id="camLinksChk" checked style="margin:0"> 编队间距
            </label>
          </div>
          <canvas id="sim3dCanvas" width="760" height="320" aria-label="三维无人机编队仿真视图"></canvas>
        </div>
        <div class="sim-canvases">
          <div class="sim-canvas-box">
            <div class="cap"><span>多机高度剖面与任务阶段</span><span id="simAltMeta">—</span></div>
            <canvas id="simAltCanvas" width="360" height="140"></canvas>
          </div>
          <div class="sim-canvas-box">
            <div class="cap"><span>虚拟相机视野 & VDET 检测框</span><span id="simFpvMeta">1号机</span></div>
            <canvas id="simFpvCanvas" width="360" height="140"></canvas>
          </div>
        </div>
        <div class="hint" style="margin-top:6px">离线仿真复用与实机相同的 Python 运行时、参数校验和回执协议；支持起飞/移动/转向/悬停/降落/返航、预设准备/升高/出发/变阵、通用编队/伴飞及虚拟人员识别与跟踪闭环。</div>
      </div>
      <div id="simPaneA2" hidden>
        <div class="sim-pill-bar" style="margin-bottom:8px">
          <span class="hint">本机桥接端口</span>
          <input type="number" id="a2Port" value="18106" min="1024" max="65535" style="width:92px;padding:4px 8px">
          <button type="button" id="a2CheckBtn" class="mini">检测 Assistant 2 状态</button>
          <label class="hint" style="display:inline-flex;align-items:center;gap:4px;cursor:pointer">
            <input type="checkbox" id="a2AutoChk" style="margin:0"> 每2秒自动刷新
          </label>
          <span id="a2Badge" class="badge">未检测</span>
        </div>
        <div id="a2Detail" class="hint" role="status">点击「检测 Assistant 2 状态」查询本机 127.0.0.1:18106 仿真桥接（协议兼容仓库 psdk-400 分支的 assistant_simulator.mjs）。</div>
        <pre id="a2Json" style="margin-top:6px;white-space:pre-wrap;overflow-wrap:anywhere;max-height:130px;overflow:auto;font-size:11px;background:#09101d;border:1px solid var(--line);border-radius:6px;padding:6px;color:#9fb0c8">尚未连接 Assistant 2 桥接。如需硬件在环仿真，请打开 DJI Assistant 2 开启仿真并启动本机桥接服务（端口 18106）。</pre>
      </div>
    </div>
  `;
  const viewCol = document.querySelector('.view');
  if (viewCol) viewCol.prepend(simCard);

  const $s = id => document.getElementById(id);

  function syncUi() {
    const simDrones = drones.filter(d => d.mode === 'sim');
    const wsDrones = drones.filter(d => d.mode === 'ws');
    const badge = $s('simModeBadge');
    const btnSim = $s('modeBtnSim');
    const btnReal = $s('modeBtnReal');
    if (simDrones.length) {
      badge.textContent = `离线仿真中 · ${simDrones.map(d => d.i + 1).join('/')}号机${state.paused ? ' (已暂停)' : ''}`;
      badge.className = 'badge sim';
      btnSim?.classList.add('active-sim');
      btnReal?.classList.remove('active-real');
    } else if (wsDrones.length) {
      badge.textContent = `实机模式 · ${wsDrones.map(d => d.i + 1).join('/')}号机`;
      badge.className = 'badge live';
      btnSim?.classList.remove('active-sim');
      btnReal?.classList.add('active-real');
    } else {
      badge.textContent = '待机（可点上方开启仿真或连接实机）';
      badge.className = 'badge';
      btnSim?.classList.remove('active-sim');
      btnReal?.classList.add('active-real');
    }
    const pauseBtn = $s('simPauseBtn');
    if (pauseBtn) pauseBtn.textContent = state.paused ? '继续' : '暂停';
    const skillModeBadge = document.getElementById('skillModeBadge');
    if (skillModeBadge) {
      if (simDrones.length && wsDrones.length) {
        skillModeBadge.textContent = '仿真与实机混连（请分开使用）';
        skillModeBadge.className = 'badge dead';
      } else if (simDrones.length) {
        skillModeBadge.textContent = `仿真模拟 · ${simDrones.map(d => d.i + 1).join('、')}号机在线`;
        skillModeBadge.className = 'badge sim';
      } else if (wsDrones.length) {
        skillModeBadge.textContent = `实机控制 · ${wsDrones.map(d => d.i + 1).join('、')}号机在线`;
        skillModeBadge.className = 'badge live';
      } else {
        skillModeBadge.textContent = '未连接（点击右侧开启仿真）';
        skillModeBadge.className = 'badge';
      }
    }
  }

  // --- Interactive 3D Viewport Renderer (Pure Canvas Perspective 3D) ---
  function hexRgba(hex, a) {
    const r = parseInt(hex.slice(1, 3), 16);
    const g = parseInt(hex.slice(3, 5), 16);
    const b = parseInt(hex.slice(5, 7), 16);
    return `rgba(${r},${g},${b},${a})`;
  }

  function make3DCamera(cssW, cssH, target) {
    const azR = state.cam.az * Math.PI / 180;
    const elR = state.cam.el * Math.PI / 180;
    const dist = state.cam.dist;
    const eye = {
      x: target.x + dist * Math.cos(elR) * Math.sin(azR),
      y: target.y - dist * Math.cos(elR) * Math.cos(azR),
      z: Math.max(0.6, target.z + dist * Math.sin(elR)),
    };
    const fx = target.x - eye.x, fy = target.y - eye.y, fz = target.z - eye.z;
    const fl = Math.hypot(fx, fy, fz) || 1;
    const F = { x: fx / fl, y: fy / fl, z: fz / fl };
    // Right = normalize(F x WorldUp(0,0,1))
    const rx = F.y, ry = -F.x, rz = 0;
    const rl = Math.hypot(rx, ry) || 1;
    const R = { x: rx / rl, y: ry / rl, z: 0 };
    // Up = R x F
    const U = {
      x: R.y * F.z - R.z * F.y,
      y: R.z * F.x - R.x * F.z,
      z: R.x * F.y - R.y * F.x,
    };
    const focal = Math.min(cssW, cssH) * 1.35;
    function project(wx, wy, wz) {
      const vx = wx - eye.x, vy = wy - eye.y, vz = wz - eye.z;
      const depth = vx * F.x + vy * F.y + vz * F.z;
      if (depth <= 0.4) return null;
      const cx = vx * R.x + vy * R.y + vz * R.z;
      const cy = vx * U.x + vy * U.y + vz * U.z;
      return {
        x: cssW / 2 + (cx / depth) * focal,
        y: cssH / 2 - (cy / depth) * focal,
        depth,
        scale: focal / depth,
      };
    }
    return { eye, F, R, U, focal, project };
  }

  function bodyPointToWorld(cx, cy, cz, yawDeg, pitchDeg, rollDeg, lx, ly, lz) {
    // Local: lx=right, ly=forward(nose), lz=up
    const pr = pitchDeg * Math.PI / 180;
    const rr = rollDeg * Math.PI / 180;
    // Apply roll (around ly)
    const x1 = lx * Math.cos(rr) + lz * Math.sin(rr);
    const y1 = ly;
    const z1 = -lx * Math.sin(rr) + lz * Math.cos(rr);
    // Apply pitch (around lx: positive pitch raises nose +ly)
    const x2 = x1;
    const y2 = y1 * Math.cos(pr) - z1 * Math.sin(pr);
    const z2 = y1 * Math.sin(pr) + z1 * Math.cos(pr);
    // Apply yaw (0° = North +Y, 90° = East +X)
    const yr = yawDeg * Math.PI / 180;
    const sy = Math.sin(yr), cyaw = Math.cos(yr);
    const wx = cx + x2 * cyaw + y2 * sy;
    const wy = cy - x2 * sy + y2 * cyaw;
    const wz = cz + z2;
    return [wx, wy, wz];
  }

  function draw3DPoly(ctx, pts, fill, stroke, lineWidth = 1) {
    if (pts.some(p => !p)) return;
    ctx.beginPath();
    ctx.moveTo(pts[0].x, pts[0].y);
    for (let i = 1; i < pts.length; i++) ctx.lineTo(pts[i].x, pts[i].y);
    ctx.closePath();
    if (fill) { ctx.fillStyle = fill; ctx.fill(); }
    if (stroke) { ctx.strokeStyle = stroke; ctx.lineWidth = lineWidth; ctx.stroke(); }
  }

  function draw3DLine(ctx, p0, p1, color, width = 1.5, dash = null) {
    if (!p0 || !p1) return;
    ctx.save();
    if (dash) ctx.setLineDash(dash);
    ctx.strokeStyle = color;
    ctx.lineWidth = width;
    ctx.lineCap = 'round';
    ctx.beginPath();
    ctx.moveTo(p0.x, p0.y);
    ctx.lineTo(p1.x, p1.y);
    ctx.stroke();
    ctx.restore();
  }

  function draw3DQuadcopter(ctx, cam, item) {
    const { d, x, y, z, yaw, pitch, roll, airborne, stageTag, flwOn } = item;
    const s = Math.max(0.75, Math.min(1.35, state.cam.dist * 0.042));
    const toW = (lx, ly, lz) => bodyPointToWorld(x, y, z, yaw, pitch, roll, lx * s, ly * s, lz * s);
    const projB = (lx, ly, lz) => {
      const w = toW(lx, ly, lz);
      return cam.project(w[0], w[1], w[2]);
    };

    // 1. Ground shadow & vertical altitude drop-line (key 3D depth cue!)
    const gndCenter = cam.project(x, y, 0);
    const droneCenter = cam.project(x, y, z);
    if (gndCenter) {
      const shR = Math.max(4, Math.min(26, (0.72 * s * gndCenter.scale) / (1 + z * 0.06)));
      const shRy = shR * Math.max(0.28, Math.sin(state.cam.el * Math.PI / 180));
      ctx.save();
      ctx.fillStyle = 'rgba(0,0,0,0.45)';
      ctx.beginPath();
      ctx.ellipse(gndCenter.x, gndCenter.y, shR, shRy, 0, 0, Math.PI * 2);
      ctx.fill();
      ctx.strokeStyle = hexRgba(d.color, 0.55);
      ctx.lineWidth = 1.2;
      ctx.beginPath();
      ctx.ellipse(gndCenter.x, gndCenter.y, shR * 1.12, shRy * 1.12, 0, 0, Math.PI * 2);
      ctx.stroke();
      ctx.restore();
    }
    if (gndCenter && droneCenter && z > 0.15) {
      draw3DLine(ctx, gndCenter, droneCenter, hexRgba(d.color, 0.55), 1.3, [4, 4]);
      const midP = cam.project(x, y, z * 0.5);
      if (midP) {
        ctx.font = '10px monospace';
        const ht = `${z.toFixed(1)}m`;
        const tw = ctx.measureText(ht).width;
        ctx.fillStyle = 'rgba(6,12,24,0.72)';
        ctx.fillRect(midP.x + 4, midP.y - 7, tw + 6, 13);
        ctx.fillStyle = hexRgba(d.color, 0.9);
        ctx.fillText(ht, midP.x + 7, midP.y + 3);
      }
    }

    // Optional forward camera FOV cone when visual detection is active
    if (flwOn && droneCenter) {
      const camOrigin = projB(0, 0.42, -0.14);
      const conePts = [
        projB(-1.6, 4.2, -0.9),
        projB(1.6, 4.2, -0.9),
        projB(1.6, 4.2, 0.7),
        projB(-1.6, 4.2, 0.7),
      ];
      if (camOrigin && conePts.every(Boolean)) {
        draw3DPoly(ctx, [camOrigin, conePts[0], conePts[1]], 'rgba(47,231,169,0.08)', 'rgba(47,231,169,0.28)', 1);
        draw3DPoly(ctx, [camOrigin, conePts[2], conePts[3]], 'rgba(47,231,169,0.05)', 'rgba(47,231,169,0.22)', 1);
        draw3DLine(ctx, conePts[0], conePts[3], 'rgba(47,231,169,0.25)', 1);
        draw3DLine(ctx, conePts[1], conePts[2], 'rgba(47,231,169,0.25)', 1);
      }
    }

    // 2. Landing gear skids (under fuselage)
    const skids = [
      [[-0.34, -0.44, -0.34], [-0.34, 0.44, -0.34]],
      [[0.34, -0.44, -0.34], [0.34, 0.44, -0.34]],
      [[-0.22, -0.22, -0.06], [-0.34, -0.26, -0.34]],
      [[-0.22, 0.22, -0.06], [-0.34, 0.26, -0.34]],
      [[0.22, -0.22, -0.06], [0.34, -0.26, -0.34]],
      [[0.22, 0.22, -0.06], [0.34, 0.26, -0.34]],
    ];
    for (const [a, b] of skids) {
      draw3DLine(ctx, projB(...a), projB(...b), '#5b6d87', 1.6);
    }

    // 3. Collect arms, rotors, fuselage, gimbal and depth-sort for proper 3D occlusion
    const motors = [
      { lx: -0.68, ly: 0.68, lz: 0.08, front: true, dir: 1 },
      { lx: 0.68, ly: 0.68, lz: 0.08, front: true, dir: -1 },
      { lx: -0.68, ly: -0.68, lz: 0.08, front: false, dir: -1 },
      { lx: 0.68, ly: -0.68, lz: 0.08, front: false, dir: 1 },
    ];
    const primitives = [];

    // Diagonal arms + motor pods + spinning 3D rotors
    for (const m of motors) {
      const root = projB(m.lx * 0.22, m.ly * 0.22, 0.02);
      const tip = projB(m.lx, m.ly, m.lz);
      const hubTop = projB(m.lx, m.ly, m.lz + 0.11);
      if (!root || !tip) continue;
      primitives.push({
        depth: (root.depth + tip.depth) * 0.5,
        draw: () => {
          draw3DLine(ctx, root, tip, m.front ? '#394b66' : '#2a374c', Math.max(2.5, tip.scale * 0.08 * s));
          if (m.front) {
            const led = projB(m.lx * 0.78, m.ly * 0.78, m.lz + 0.01);
            draw3DLine(ctx, led, tip, d.color, Math.max(2, tip.scale * 0.055 * s));
          }
          // Motor hub cylinder
          if (hubTop) draw3DLine(ctx, tip, hubTop, '#8fa3bf', Math.max(3, tip.scale * 0.10 * s));
        },
      });

      // Rotor disc + spinning blades in drone's tilted plane
      const rotorCenter = projB(m.lx, m.ly, m.lz + 0.13);
      if (rotorCenter) {
        const ring = [];
        const rRad = 0.42;
        for (let k = 0; k < 14; k++) {
          const ang = (k / 14) * Math.PI * 2;
          ring.push(projB(m.lx + Math.cos(ang) * rRad, m.ly + Math.sin(ang) * rRad, m.lz + 0.13));
        }
        const phase = state.rotorPhase * m.dir + (m.front ? 0.6 : 0);
        const b1a = projB(m.lx + Math.cos(phase) * rRad, m.ly + Math.sin(phase) * rRad, m.lz + 0.14);
        const b1b = projB(m.lx - Math.cos(phase) * rRad, m.ly - Math.sin(phase) * rRad, m.lz + 0.14);
        const b2a = projB(m.lx + Math.cos(phase + Math.PI / 2) * rRad, m.ly + Math.sin(phase + Math.PI / 2) * rRad, m.lz + 0.14);
        const b2b = projB(m.lx - Math.cos(phase + Math.PI / 2) * rRad, m.ly - Math.sin(phase + Math.PI / 2) * rRad, m.lz + 0.14);
        primitives.push({
          depth: rotorCenter.depth - 0.02,
          draw: () => {
            if (airborne) {
              draw3DPoly(ctx, ring, hexRgba(m.front ? d.color : '#89a8d6', 0.16), hexRgba(m.front ? d.color : '#89a8d6', 0.5), 1);
              draw3DLine(ctx, b1a, b1b, hexRgba('#e6f4ff', 0.65), 1.4);
              draw3DLine(ctx, b2a, b2b, hexRgba('#e6f4ff', 0.35), 1.0);
            } else {
              draw3DPoly(ctx, ring, null, 'rgba(130,150,180,0.22)', 1);
              draw3DLine(ctx, b1a, b1b, '#6e819d', 2.0);
            }
          },
        });
      }
    }

    // 3D Fuselage box + colored top canopy + front nose & gimbal camera
    const bBot = [projB(-0.24, 0.34, -0.07), projB(0.24, 0.34, -0.07), projB(0.22, -0.34, -0.07), projB(-0.22, -0.34, -0.07)];
    const bTop = [projB(-0.19, 0.28, 0.12), projB(0.19, 0.28, 0.12), projB(0.17, -0.28, 0.12), projB(-0.17, -0.28, 0.12)];
    const noseTip = projB(0, 0.56, 0.02);
    const gimbal = projB(0, 0.32, -0.17);
    if (droneCenter && bBot.every(Boolean) && bTop.every(Boolean)) {
      primitives.push({
        depth: droneCenter.depth,
        draw: () => {
          // Bottom chassis
          draw3DPoly(ctx, bBot, '#1b2638', '#445a7a', 1);
          // Side walls
          draw3DPoly(ctx, [bBot[0], bBot[1], bTop[1], bTop[0]], '#2d415c', '#587499', 1); // front
          draw3DPoly(ctx, [bBot[2], bBot[3], bTop[3], bTop[2]], '#172133', '#364a66', 1); // rear
          draw3DPoly(ctx, [bBot[1], bBot[2], bTop[2], bTop[1]], '#24344c', '#496182', 1); // right
          draw3DPoly(ctx, [bBot[3], bBot[0], bTop[0], bTop[3]], '#1f2d42', '#496182', 1); // left
          // Top canopy shell (colored by aircraft ID!)
          draw3DPoly(ctx, bTop, d.color, '#eaf6ff', 1.2);
          // Forward nose pointer & heading beacon
          if (noseTip) {
            draw3DPoly(ctx, [bTop[0], bTop[1], noseTip], '#ffffff', d.color, 1.1);
          }
          // Front gimbal camera pod
          if (gimbal) {
            ctx.fillStyle = '#0c1320';
            ctx.strokeStyle = '#9ac8ff';
            ctx.lineWidth = 1.2;
            ctx.beginPath();
            ctx.arc(gimbal.x, gimbal.y, Math.max(2.5, gimbal.scale * 0.09 * s), 0, Math.PI * 2);
            ctx.fill();
            ctx.stroke();
          }
        },
      });
    }

    // Painter's sort: back-to-front
    primitives.sort((a, b) => b.depth - a.depth);
    for (const p of primitives) p.draw();

    // 4. Floating HUD callout pill
    const labelAnchor = projB(0, 0, 0.48);
    if (labelAnchor) {
      ctx.font = 'bold 11px sans-serif';
      const txt = `${d.name} · ${z.toFixed(1)}m · ${Math.round(yaw)}°`;
      const sub = stageTag;
      const tw = Math.max(ctx.measureText(txt).width, ctx.measureText(sub).width);
      const bx = labelAnchor.x - tw / 2 - 7;
      const by = labelAnchor.y - 26;
      ctx.fillStyle = d.i === sel ? 'rgba(14,28,48,0.92)' : 'rgba(8,14,25,0.82)';
      ctx.strokeStyle = d.i === sel ? d.color : hexRgba(d.color, 0.5);
      ctx.lineWidth = d.i === sel ? 1.6 : 1;
      ctx.beginPath();
      ctx.roundRect ? ctx.roundRect(bx, by, tw + 14, 24, 5) : ctx.rect(bx, by, tw + 14, 24);
      ctx.fill(); ctx.stroke();
      ctx.fillStyle = d.color;
      ctx.fillText(txt, bx + 7, by + 11);
      ctx.font = '10px sans-serif';
      ctx.fillStyle = '#a9bdd8';
      ctx.fillText(sub, bx + 7, by + 21);
    }
  }

  function draw3DPerson(ctx, cam, person) {
    const { x, y, label } = person;
    const foot = cam.project(x, y, 0);
    const hip = cam.project(x, y, 0.85);
    const shoulder = cam.project(x, y, 1.42);
    const head = cam.project(x, y, 1.68);
    if (!foot || !head) return;
    // Ground ring
    const r = Math.max(4, 0.55 * foot.scale);
    const ry = r * Math.max(0.28, Math.sin(state.cam.el * Math.PI / 180));
    ctx.save();
    ctx.fillStyle = 'rgba(255,196,70,0.22)';
    ctx.beginPath(); ctx.ellipse(foot.x, foot.y, r, ry, 0, 0, Math.PI * 2); ctx.fill();
    ctx.strokeStyle = 'rgba(255,196,70,0.75)';
    ctx.lineWidth = 1.2;
    ctx.stroke();
    // Legs, torso, arms, head
    const lf = cam.project(x - 0.16, y, 0);
    const rf = cam.project(x + 0.16, y, 0);
    const la = cam.project(x - 0.32, y, 0.95);
    const ra = cam.project(x + 0.32, y, 0.95);
    const w = Math.max(2, head.scale * 0.14);
    draw3DLine(ctx, lf, hip, '#e6b850', w * 0.8);
    draw3DLine(ctx, rf, hip, '#e6b850', w * 0.8);
    draw3DLine(ctx, hip, shoulder, '#ffd166', w * 1.4);
    draw3DLine(ctx, shoulder, la, '#e6b850', w * 0.7);
    draw3DLine(ctx, shoulder, ra, '#e6b850', w * 0.7);
    ctx.fillStyle = '#ffe08a';
    ctx.beginPath();
    ctx.arc(head.x, head.y, Math.max(3, head.scale * 0.16), 0, Math.PI * 2);
    ctx.fill();
    // Tag
    ctx.font = '10px sans-serif';
    const tw = ctx.measureText(label).width;
    ctx.fillStyle = 'rgba(10,15,22,0.82)';
    ctx.fillRect(head.x - tw / 2 - 4, head.y - 20, tw + 8, 14);
    ctx.fillStyle = '#ffd573';
    ctx.fillText(label, head.x - tw / 2, head.y - 10);
    ctx.restore();
  }

  function draw3DScene() {
    const canvas = $s('sim3dCanvas');
    if (!canvas) return;
    const rect = canvas.getBoundingClientRect();
    const cssW = Math.max(320, Math.round(rect.width || 720));
    const cssH = Math.max(200, Math.round(rect.height || 320));
    const dpr = Math.min(2, window.devicePixelRatio || 1);
    if (canvas.width !== Math.round(cssW * dpr) || canvas.height !== Math.round(cssH * dpr)) {
      canvas.width = Math.round(cssW * dpr);
      canvas.height = Math.round(cssH * dpr);
    }
    const ctx = canvas.getContext('2d');
    ctx.save();
    ctx.scale(dpr, dpr);

    // Sky-to-ground backdrop gradient
    const bg = ctx.createLinearGradient(0, 0, 0, cssH);
    bg.addColorStop(0, '#071124');
    bg.addColorStop(0.52, '#0c1b33');
    bg.addColorStop(1, '#060c16');
    ctx.fillStyle = bg;
    ctx.fillRect(0, 0, cssW, cssH);

    // Gather active drones (sim or live ws with position)
    const activeItems = [];
    for (const d of drones) {
      if (d.mode === 'sim' && d.sim) {
        const s = d.sim;
        const xy = latLonToXy(s.pose.lat, s.pose.lon);
        const stageTag = s.rthActive ? '返航中(最高优先)' : s.run ? '航迹执行' : s.flwId ? '目标跟踪'
          : (s.voice && s.voice !== 'IDLE' ? s.voice : (d.flight === 2 ? '空中悬停' : '地面待命'));
        activeItems.push({
          d, x: xy.x, y: xy.y, z: Math.max(0, s.pose.alt),
          yaw: s.pose.yaw || 0,
          pitch: s.att?.pitch || 0,
          roll: s.att?.roll || 0,
          airborne: d.flight === 2 || s.pose.alt > 0.2,
          stageTag,
          flwOn: Boolean(s.flwOn),
          trail3d: s.trail3d || [],
        });
      } else if (d.mode === 'ws' && d.pos) {
        const xy = latLonToXy(d.pos.lat, d.pos.lon);
        activeItems.push({
          d, x: xy.x, y: xy.y, z: Math.max(0, d.pos.alt || 0),
          yaw: d.pos.yaw || 0,
          pitch: d.attitude?.pitch || 0,
          roll: d.attitude?.roll || 0,
          airborne: d.flight === 2 || (d.pos.alt || 0) > 0.2,
          stageTag: d.flight === 2 ? '实机空中' : '实机地面',
          flwOn: false,
          trail3d: [],
        });
      }
    }

    // Compute camera target (3D centroid of active drones or origin)
    let target = { x: 0, y: 2, z: 3.5 };
    if (activeItems.length) {
      if (state.cam.focus === 'selected') {
        const chosen = activeItems.find(it => it.d.i === sel) || activeItems[0];
        target = { x: chosen.x, y: chosen.y, z: Math.max(1.5, chosen.z) };
      } else {
        let sx = 0, sy = 0, sz = 0;
        for (const it of activeItems) { sx += it.x; sy += it.y; sz += it.z; }
        target = {
          x: sx / activeItems.length,
          y: sy / activeItems.length,
          z: Math.max(2.0, sz / activeItems.length),
        };
      }
    }

    const cam = make3DCamera(cssW, cssH, target);

    // 1. 3D Ground Plane Grid (centered around target snapped to 2m)
    const gx0 = Math.round(target.x / 2) * 2;
    const gy0 = Math.round(target.y / 2) * 2;
    const halfSpan = Math.max(24, Math.min(60, Math.round(state.cam.dist * 1.4 / 2) * 2));
    const step = halfSpan > 36 ? 4 : 2;
    for (let dx = -halfSpan; dx <= halfSpan; dx += step) {
      const major = ((gx0 + dx) % 10 === 0);
      const p0 = cam.project(gx0 + dx, gy0 - halfSpan, 0);
      const p1 = cam.project(gx0 + dx, gy0 + halfSpan, 0);
      draw3DLine(ctx, p0, p1, major ? 'rgba(72,115,175,0.34)' : 'rgba(42,68,108,0.20)', major ? 1.2 : 1);
    }
    for (let dy = -halfSpan; dy <= halfSpan; dy += step) {
      const major = ((gy0 + dy) % 10 === 0);
      const p0 = cam.project(gx0 - halfSpan, gy0 + dy, 0);
      const p1 = cam.project(gx0 + halfSpan, gy0 + dy, 0);
      draw3DLine(ctx, p0, p1, major ? 'rgba(72,115,175,0.34)' : 'rgba(42,68,108,0.20)', major ? 1.2 : 1);
    }

    // World origin / North indicator & vertical reference ruler at ground origin
    const o0 = cam.project(gx0, gy0, 0);
    const oN = cam.project(gx0, gy0 + 4, 0);
    const oE = cam.project(gx0 + 4, gy0, 0);
    const oU = cam.project(gx0, gy0, 4);
    draw3DLine(ctx, o0, oN, 'rgba(56,200,255,0.75)', 2);
    draw3DLine(ctx, o0, oE, 'rgba(47,231,169,0.55)', 1.6);
    draw3DLine(ctx, o0, oU, 'rgba(255,182,72,0.55)', 1.6);
    ctx.font = 'bold 10px sans-serif';
    if (oN) { ctx.fillStyle = '#5fd5ff'; ctx.fillText('N 北', oN.x + 3, oN.y); }
    if (oE) { ctx.fillStyle = '#5ee8b8'; ctx.fillText('E 东', oE.x + 3, oE.y); }
    if (oU) { ctx.fillStyle = '#ffcb6b'; ctx.fillText('Z +4m', oU.x + 3, oU.y); }

    // 2. 3D Flight Trails (both in-air 3D ribbon and faint ground projection)
    if (state.cam.showTrails) {
      for (const it of activeItems) {
        const pts = it.trail3d;
        if (!pts || pts.length < 2) continue;
        // Ground shadow trail
        ctx.strokeStyle = hexRgba(it.d.color, 0.18);
        ctx.lineWidth = 1;
        ctx.beginPath();
        let started = false;
        for (const pt of pts) {
          const sp = cam.project(pt.x, pt.y, 0.02);
          if (!sp) { started = false; continue; }
          if (!started) { ctx.moveTo(sp.x, sp.y); started = true; } else ctx.lineTo(sp.x, sp.y);
        }
        ctx.stroke();
        // True 3D air trail
        ctx.strokeStyle = hexRgba(it.d.color, 0.72);
        ctx.lineWidth = 2;
        ctx.beginPath();
        started = false;
        for (const pt of pts) {
          const sp = cam.project(pt.x, pt.y, pt.z);
          if (!sp) { started = false; continue; }
          if (!started) { ctx.moveTo(sp.x, sp.y); started = true; } else ctx.lineTo(sp.x, sp.y);
        }
        ctx.stroke();
      }
    }

    // 3. 3D Inter-Drone Formation Links & 3D Distance Badges
    if (state.cam.showLinks && activeItems.length >= 2) {
      for (let i = 0; i < activeItems.length; i++) {
        for (let j = i + 1; j < activeItems.length; j++) {
          const a = activeItems[i], b = activeItems[j];
          const dist3d = Math.hypot(a.x - b.x, a.y - b.y, a.z - b.z);
          if (dist3d > 30) continue;
          const pa = cam.project(a.x, a.y, a.z);
          const pb = cam.project(b.x, b.y, b.z);
          const near = dist3d < 2.2;
          draw3DLine(ctx, pa, pb, near ? 'rgba(255,93,108,0.85)' : 'rgba(154,194,255,0.45)', near ? 2 : 1.3, [5, 4]);
          const mid = cam.project((a.x + b.x) / 2, (a.y + b.y) / 2, (a.z + b.z) / 2);
          if (mid) {
            const label = `${dist3d.toFixed(1)}m`;
            ctx.font = '10px monospace';
            const tw = ctx.measureText(label).width;
            ctx.fillStyle = 'rgba(6,12,24,0.78)';
            ctx.fillRect(mid.x - tw / 2 - 3, mid.y - 7, tw + 6, 13);
            ctx.fillStyle = near ? '#ff7d88' : '#b7d4ff';
            ctx.fillText(label, mid.x - tw / 2, mid.y + 3);
          }
        }
      }
    }

    // 4. Depth-sort 3D persons + 3D drones (farther drawn first)
    const entities = [];
    if (drones.some(d => d.mode === 'sim')) {
      for (const person of activePersons()) {
        const p = cam.project(person.x, person.y, 0.9);
        if (p) entities.push({ depth: p.depth, draw: () => draw3DPerson(ctx, cam, person) });
      }
    }
    for (const it of activeItems) {
      const p = cam.project(it.x, it.y, it.z);
      if (p) entities.push({ depth: p.depth, draw: () => draw3DQuadcopter(ctx, cam, it) });
    }
    entities.sort((a, b) => b.depth - a.depth);
    for (const e of entities) e.draw();

    // Empty hint when no drones active
    if (!activeItems.length) {
      ctx.fillStyle = 'rgba(8,14,26,0.78)';
      ctx.fillRect(cssW / 2 - 140, cssH / 2 - 22, 280, 44);
      ctx.strokeStyle = 'rgba(56,200,255,0.35)';
      ctx.strokeRect(cssW / 2 - 140, cssH / 2 - 22, 280, 44);
      ctx.fillStyle = '#9ec4eb';
      ctx.font = '13px sans-serif';
      ctx.textAlign = 'center';
      ctx.fillText('点击上方「开启3机仿真」查看 3D 无人机与编队', cssW / 2, cssH / 2 + 5);
      ctx.textAlign = 'left';
    }

    // Bottom-left camera angle HUD
    ctx.fillStyle = 'rgba(6,12,24,0.72)';
    ctx.fillRect(8, cssH - 22, 206, 16);
    ctx.fillStyle = '#8aa2c2';
    ctx.font = '10px monospace';
    ctx.fillText(`视角 方位${Math.round(wrapYaw(state.cam.az))}° 仰角${Math.round(state.cam.el)}° 视距${state.cam.dist.toFixed(0)}m`, 12, cssH - 11);

    ctx.restore();
  }

  function drawAltCanvas() {
    const canvas = $s('simAltCanvas');
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    const w = canvas.width, h = canvas.height;
    ctx.clearRect(0, 0, w, h);
    ctx.fillStyle = '#070c16';
    ctx.fillRect(0, 0, w, h);

    const groundY = h - 24;
    const topY = 18;
    const maxAlt = Math.max(12, ...drones.map(d => (d.mode === 'sim' ? (d.sim?.pose?.alt || 0) : (d.pos?.alt || 0)) + 2));
    const yFor = alt => groundY - (Math.max(0, alt) / maxAlt) * (groundY - topY);

    ctx.strokeStyle = '#182438';
    ctx.lineWidth = 1;
    ctx.font = '10px sans-serif';
    ctx.fillStyle = '#5c6f89';
    const step = maxAlt > 20 ? 5 : 2;
    for (let a = 0; a <= maxAlt; a += step) {
      const y = yFor(a);
      ctx.beginPath(); ctx.moveTo(28, y); ctx.lineTo(w - 8, y); ctx.stroke();
      ctx.fillText(a + 'm', 4, y + 3);
    }
    ctx.strokeStyle = '#2d4668';
    ctx.lineWidth = 2;
    ctx.beginPath(); ctx.moveTo(28, groundY); ctx.lineTo(w - 8, groundY); ctx.stroke();

    const cols = 4;
    const colW = (w - 42) / cols;
    let activeCount = 0;
    for (let i = 0; i < 4; i++) {
      const d = drones[i];
      const cx = 36 + colW * (i + 0.5);
      const isSim = d.mode === 'sim';
      const alt = isSim ? (d.sim?.pose?.alt || 0) : (d.pos?.alt || 0);
      const yaw = isSim ? (d.sim?.pose?.yaw || 0) : (d.pos?.yaw || 0);
      if (isSim) activeCount++;
      const y = yFor(alt);

      ctx.strokeStyle = isSim ? d.color : '#22304a';
      ctx.globalAlpha = isSim ? 0.5 : 0.35;
      ctx.lineWidth = 2;
      ctx.beginPath(); ctx.moveTo(cx, groundY); ctx.lineTo(cx, y); ctx.stroke();
      ctx.globalAlpha = 1;

      ctx.fillStyle = isSim ? d.color : '#33435d';
      ctx.beginPath(); ctx.arc(cx, y, isSim ? 6 : 4, 0, Math.PI * 2); ctx.fill();

      ctx.textAlign = 'center';
      ctx.fillStyle = isSim ? '#dce8f8' : '#586a84';
      ctx.font = '10px sans-serif';
      ctx.fillText(`${i + 1}号`, cx, h - 8);
      if (isSim) {
        const tag = d.sim?.rthActive ? '返航中' : d.sim?.run ? '航迹' : d.sim?.flwId ? '跟踪' : (d.sim?.voice && d.sim.voice !== 'IDLE' ? d.sim.voice : (d.flight === 2 ? '空中' : '地面'));
        if (y < groundY - 22) {
          ctx.fillStyle = d.color;
          ctx.fillText(`${alt.toFixed(1)}m · ${Math.round(yaw)}°`, cx, Math.max(12, y - 9));
          ctx.fillStyle = '#9fb0c8';
          ctx.fillText(tag, cx, y + 16);
        } else {
          ctx.fillStyle = d.color;
          ctx.fillText(`${alt.toFixed(1)}m ${tag}`, cx, Math.max(12, y - 10));
        }
      }
    }
    ctx.textAlign = 'left';
    const meta = $s('simAltMeta');
    if (meta) meta.textContent = activeCount ? `${activeCount}机仿真 · ${state.speed}×` : '未开启';
  }

  function drawFpvCanvas() {
    const canvas = $s('simFpvCanvas');
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    const w = canvas.width, h = canvas.height;
    ctx.clearRect(0, 0, w, h);

    const d = drones[sel] || drones[0];
    const meta = $s('simFpvMeta');
    if (meta) meta.textContent = `${d.name}${d.mode === 'sim' ? (d.sim?.flwOn ? ' · 识别中' : ' · 视野待机') : ' · 非仿真'}`;

    // Sky & ground gradient
    const sky = ctx.createLinearGradient(0, 0, 0, h * 0.45);
    sky.addColorStop(0, '#0a162b'); sky.addColorStop(1, '#122644');
    ctx.fillStyle = sky; ctx.fillRect(0, 0, w, h * 0.45);
    const gnd = ctx.createLinearGradient(0, h * 0.45, 0, h);
    gnd.addColorStop(0, '#101b29'); gnd.addColorStop(1, '#080e18');
    ctx.fillStyle = gnd; ctx.fillRect(0, h * 0.45, w, h * 0.55);

    ctx.strokeStyle = 'rgba(100,150,210,0.22)';
    ctx.lineWidth = 1;
    ctx.beginPath(); ctx.moveTo(0, h * 0.45); ctx.lineTo(w, h * 0.45); ctx.stroke();

    if (d.mode !== 'sim' || !d.sim) {
      ctx.fillStyle = '#6c809c';
      ctx.font = '12px sans-serif';
      ctx.textAlign = 'center';
      ctx.fillText(`开启 ${d.name} 仿真后显示模拟相机画面`, w / 2, h / 2);
      ctx.textAlign = 'left';
      return;
    }

    const s = d.sim;
    const visible = projectPersonsForDrone(s.pose);
    for (const box of visible) {
      const cx = (box.x / 10000) * w;
      const cy = (box.y / 10000) * h;
      const bw = (box.w / 10000) * w;
      const bh = (box.h / 10000) * h;
      // Draw stylized person silhouette
      ctx.fillStyle = '#e8b959';
      const headR = Math.max(3, bh * 0.14);
      ctx.beginPath(); ctx.arc(cx, cy - bh * 0.34, headR, 0, Math.PI * 2); ctx.fill();
      ctx.fillRect(cx - bw * 0.22, cy - bh * 0.18, bw * 0.44, bh * 0.42);
      ctx.fillRect(cx - bw * 0.18, cy + bh * 0.24, bw * 0.14, bh * 0.25);
      ctx.fillRect(cx + bw * 0.04, cy + bh * 0.24, bw * 0.14, bh * 0.25);

      if (s.flwOn) {
        const locked = String(s.flwId) === String(box.id);
        ctx.strokeStyle = locked ? '#2fe7a9' : '#38c8ff';
        ctx.lineWidth = locked ? 2 : 1.5;
        ctx.strokeRect(cx - bw / 2, cy - bh / 2, bw, bh);
        ctx.fillStyle = 'rgba(7,12,22,0.8)';
        const txt = `${locked ? 'LOCK ' : ''}#${box.id} ${box.conf}% (${box.dist.toFixed(1)}m)`;
        ctx.font = '10px monospace';
        const tw = ctx.measureText(txt).width;
        ctx.fillRect(cx - bw / 2, Math.max(2, cy - bh / 2 - 14), tw + 6, 13);
        ctx.fillStyle = locked ? '#2fe7a9' : '#8fd7ff';
        ctx.fillText(txt, cx - bw / 2 + 3, Math.max(12, cy - bh / 2 - 4));
      }
    }

    // Center reticle & HUD
    ctx.strokeStyle = 'rgba(255,255,255,0.22)';
    ctx.lineWidth = 1;
    ctx.beginPath();
    ctx.moveTo(w / 2 - 8, h / 2); ctx.lineTo(w / 2 + 8, h / 2);
    ctx.moveTo(w / 2, h / 2 - 8); ctx.lineTo(w / 2, h / 2 + 8);
    ctx.stroke();

    ctx.fillStyle = '#9fb0c8';
    ctx.font = '10px monospace';
    ctx.fillText(`ALT ${s.pose.alt.toFixed(1)}m  YAW ${Math.round(s.pose.yaw)}°  ${s.flwOn ? 'VDET ON' : 'VDET OFF'}`, 8, 14);
    if (!visible.length) {
      ctx.fillStyle = '#5c6f89';
      ctx.fillText('视野内暂无虚拟人员（可转动机头或移动目标）', 8, h - 8);
    }
  }

  async function checkAssistant2() {
    const port = Number($s('a2Port')?.value) || 18106;
    state.assistant2.port = port;
    const badge = $s('a2Badge'), detail = $s('a2Detail'), pre = $s('a2Json');
    try {
      const resp = await fetch('/api/skills/assistant2-status?port=' + encodeURIComponent(port));
      const data = await resp.json();
      state.assistant2.last = data;
      if (!resp.ok) {
        badge.textContent = '端口无效'; badge.className = 'badge dead';
        detail.textContent = data.detail || data.error || '查询失败';
        return;
      }
      if (data.ready) {
        badge.textContent = 'Assistant 2 已就绪'; badge.className = 'badge live';
      } else if (data.bridge_online) {
        badge.textContent = '桥接在线 · 等待仿真'; badge.className = 'badge sim';
      } else {
        badge.textContent = '桥接未运行'; badge.className = 'badge';
      }
      detail.textContent = data.detail || data.reason;
      pre.textContent = JSON.stringify(data, null, 2);
    } catch (err) {
      badge.textContent = '接口不可用'; badge.className = 'badge dead';
      detail.textContent = '无法访问 /api/skills/assistant2-status（请确认已重启新版 skill.server）。';
      pre.textContent = String(err.message || err);
    }
  }

  // Event bindings
  $s('modeBtnSim').onclick = () => enableSimCount(3);
  $s('modeBtnReal').onclick = () => exitAllSim();
  $s('simQuick1').onclick = () => enableSimCount(1);
  $s('simQuick3').onclick = () => enableSimCount(3);
  $s('simQuickHover').onclick = () => quickHoverAll(7);
  $s('simExitBtn').onclick = () => exitAllSim();
  $s('simResetBtn').onclick = () => resetScene();
  $s('simPauseBtn').onclick = () => { state.paused = !state.paused; syncUi(); };
  $s('simSpeedSel').onchange = e => { state.speed = Number(e.target.value) || 1; };
  $s('simPersonMode').onchange = e => { state.personMode = e.target.value; };
  $s('simTwoPersons').onchange = e => { state.twoPersons = e.target.checked; state.persons[1].active = e.target.checked; mv.dirty = true; };

  function nudgePerson(dx, dy) {
    state.persons[0].x += dx;
    state.persons[0].y += dy;
    mv.dirty = true;
  }
  $s('simPersonN').onclick = () => nudgePerson(0, 2);
  $s('simPersonS').onclick = () => nudgePerson(0, -2);
  $s('simPersonW').onclick = () => nudgePerson(-2, 0);
  $s('simPersonE').onclick = () => nudgePerson(2, 0);

  $s('simTabOffline').onclick = () => {
    $s('simTabOffline').classList.add('active'); $s('simTabA2').classList.remove('active');
    $s('simPaneOffline').hidden = false; $s('simPaneA2').hidden = true;
  };
  $s('simTabA2').onclick = () => {
    $s('simTabA2').classList.add('active'); $s('simTabOffline').classList.remove('active');
    $s('simPaneA2').hidden = false; $s('simPaneOffline').hidden = true;
    void checkAssistant2();
  };
  $s('a2CheckBtn').onclick = () => void checkAssistant2();
  $s('a2AutoChk').onchange = e => {
    state.assistant2.auto = e.target.checked;
    if (state.assistant2.timer) { clearInterval(state.assistant2.timer); state.assistant2.timer = null; }
    if (state.assistant2.auto) {
      void checkAssistant2();
      state.assistant2.timer = setInterval(() => void checkAssistant2(), 2000);
    }
  };

  // 3D camera presets, drag-orbit & zoom bindings
  const camPresetBtns = {
    iso: { btn: $s('camIso'), az: 38, el: 26, dist: 24 },
    side: { btn: $s('camSide'), az: 0, el: 8, dist: 22 },
    front: { btn: $s('camFront'), az: -42, el: 20, dist: 24 },
    top: { btn: $s('camTop'), az: 0, el: 82, dist: 26 },
  };
  function applyCamPreset(name) {
    const p = camPresetBtns[name];
    if (!p) return;
    state.cam.az = p.az; state.cam.el = p.el; state.cam.dist = p.dist; state.cam.preset = name;
    for (const [k, item] of Object.entries(camPresetBtns)) item.btn?.classList.toggle('active', k === name);
  }
  for (const name of Object.keys(camPresetBtns)) {
    camPresetBtns[name].btn.onclick = () => applyCamPreset(name);
  }
  $s('camZoomIn').onclick = () => { state.cam.dist = Math.max(7, state.cam.dist * 0.82); };
  $s('camZoomOut').onclick = () => { state.cam.dist = Math.min(90, state.cam.dist * 1.22); };
  $s('camTrailsChk').onchange = e => { state.cam.showTrails = e.target.checked; };
  $s('camLinksChk').onchange = e => { state.cam.showLinks = e.target.checked; };

  const sim3dCanvas = $s('sim3dCanvas');
  let drag3d = null;
  sim3dCanvas.addEventListener('pointerdown', e => {
    drag3d = { x: e.clientX, y: e.clientY, az: state.cam.az, el: state.cam.el };
    sim3dCanvas.classList.add('dragging');
    sim3dCanvas.setPointerCapture?.(e.pointerId);
    for (const item of Object.values(camPresetBtns)) item.btn?.classList.remove('active');
  });
  sim3dCanvas.addEventListener('pointermove', e => {
    if (!drag3d) return;
    state.cam.az = drag3d.az + (e.clientX - drag3d.x) * 0.5;
    state.cam.el = Math.max(4, Math.min(86, drag3d.el + (e.clientY - drag3d.y) * 0.38));
  });
  const endDrag3d = () => { drag3d = null; sim3dCanvas.classList.remove('dragging'); };
  sim3dCanvas.addEventListener('pointerup', endDrag3d);
  sim3dCanvas.addEventListener('pointercancel', endDrag3d);
  sim3dCanvas.addEventListener('wheel', e => {
    e.preventDefault();
    const factor = e.deltaY > 0 ? 1.12 : 0.89;
    state.cam.dist = Math.max(7, Math.min(90, state.cam.dist * factor));
  }, { passive: false });

  // Smooth 25fps 3D canvas render loop + 10 Hz world/HUD update
  let last3dTs = 0;
  function animate3D(ts) {
    if (ts - last3dTs >= 38) {
      const elapsed = last3dTs ? Math.min(0.1, (ts - last3dTs) / 1000) : 0.04;
      last3dTs = ts;
      if (!state.paused) state.rotorPhase += elapsed * 24 * state.speed;
      draw3DScene();
    }
    requestAnimationFrame(animate3D);
  }
  requestAnimationFrame(animate3D);

  // Periodic world update & secondary canvas render (10 Hz)
  setInterval(() => {
    if (!state.paused && state.personMode === 'patrol' && drones.some(d => d.mode === 'sim')) {
      state.patrolT += 0.1 * state.speed;
      state.persons[0].x = -9 + 4 * Math.sin(state.patrolT * 0.45);
      state.persons[0].y = 8 + 2.5 * Math.cos(state.patrolT * 0.35);
      mv.dirty = true;
    }
    syncUi();
    drawAltCanvas();
    drawFpvCanvas();
  }, 100);

  window.m3Sim = {
    state,
    initSimState,
    handleCommand,
    handleTrk,
    tickDrone,
    enableSimCount,
    exitAllSim,
    resetScene,
    quickHoverAll,
    drawMapOverlay,
    syncUi,
  };
})();
