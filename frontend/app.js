(function () {
  'use strict';
  var $ = function (id) { return document.getElementById(id); };
  var running = null, last = null, busy = false;
  var sid = null;   // una sesion de simulacion por pestana (RNF-10)
  try { sid = sessionStorage.getItem('mk-session'); if (!sid) { sid = Math.random().toString(36).slice(2) + Date.now().toString(36); sessionStorage.setItem('mk-session', sid); } }
  catch (e) { sid = Math.random().toString(36).slice(2); }

  function color(pid) { return 'hsl(' + ((pid * 67) % 360) + ',55%,45%)'; }
  function esc(s) { return String(s == null ? '' : s).replace(/[&<>"]/g, function (c) { return {'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;'}[c]; }); }

  function toast(msg, good) {
    var t = $('toast'); t.textContent = msg; t.className = 'show' + (good ? ' good' : '');
    clearTimeout(toast.h); toast.h = setTimeout(function () { t.className = ''; }, 3200);
  }

  function api(path, body, quiet) {
    var opt = body === undefined ? { headers: { 'X-Session': sid } } : { method: 'POST', headers: { 'Content-Type': 'application/json', 'X-Session': sid }, body: JSON.stringify(body) };
    return fetch('/api/' + path, opt).then(function (r) { return r.json().then(function (j) { return { ok: r.ok, data: j }; }); })
      .then(function (res) {
        var st = res.data.state || (res.data.clock !== undefined ? res.data : null);
        if (st) { last = st; render(st); }
        if (!res.ok && !quiet) toast(res.data.error || 'Operacion rechazada');
        return res;
      }).catch(function () { toast('No hay conexion con el servidor'); stopRun(); return { ok: false, data: {} }; });
  }

  function form(id) {
    var o = {}; new FormData($(id)).forEach(function (v, k) { o[k] = v; }); return o;
  }

  function render(s) {
    $('clock').textContent = s.clock;
    var sc = s.scheduler, pr = s.processes, mem = s.memory;
    var pcb = {}; pr.pcbs.forEach(function (p) { pcb[p.pid] = p; });

    var cpu = $('cpu');
    if (sc.running > 0) {
      var p = pcb[sc.running];
      cpu.className = 'cpu'; cpu.style.background = color(sc.running);
      cpu.innerHTML = 'PID ' + sc.running + (sc.quantumLeft != null ? '<small style="margin-left:8px;font-weight:400">q=' + sc.quantumLeft + '</small>' : '');
    } else if (sc.running < 0) {
      cpu.className = 'cpu ctx'; cpu.style.background = '';
      cpu.innerHTML = 'cambio &rarr; PID ' + (-sc.running);
    } else { cpu.className = 'cpu idle'; cpu.style.background = ''; cpu.textContent = 'libre'; }

    $('ready').innerHTML = sc.ready.length ? sc.ready.map(function (pid) {
      return '<span class="chip" style="background:' + color(pid) + '">PID ' + pid + ' <i>(' + pcb[pid].remaining + ')</i></span>'; }).join('') : '<small>vac&iacute;a</small>';
    $('blocked').innerHTML = pr.blocked.length ? pr.blocked.map(function (b) {
      return '<span class="chip" style="background:' + color(b.pid) + '">PID ' + b.pid + ' <i>' + esc(b.on) + '</i></span>'; }).join('') : '<small>vac&iacute;a</small>';

    var util = sc.totalTicks ? Math.round(100 * sc.busyTicks / sc.totalTicks) : 0;
    $('metrics').innerHTML = [
      ['Algoritmo', sc.algorithm + (sc.algorithm === 'RR' ? ' q=' + sc.quantum : '')],
      ['Utilizaci&oacute;n CPU', util + '%'], ['Conmutaciones', sc.contextSwitches], ['Overhead de contexto', sc.overheadTicks + ' ticks'],
      ['Espera prom.', pr.avgWait == null ? '&ndash;' : pr.avgWait], ['Retorno prom.', pr.avgTurnaround == null ? '&ndash;' : pr.avgTurnaround],
      ['Terminados', pr.completed]].map(function (m) { return '<div class="m">' + m[0] + '<b>' + m[1] + '</b></div>'; }).join('');

    $('gantt').innerHTML = sc.gantt.map(function (g) {
      if (g === -1) return '<div class="ctx" title="cambio de contexto"></div>';
      if (g === 0) return '<div class="idle" title="CPU libre"></div>';
      return '<div style="background:' + color(g) + '" title="PID ' + g + '">' + g + '</div>'; }).join('');

    var rows = pr.pcbs.map(function (p) {
      var kill = p.state !== 'TERMINADO' ? '<button class="mini" data-act="kill" data-pid="' + p.pid + '">terminar</button> ' : '';
      var blk = (p.state === 'LISTO' || p.state === 'EJECUCION') ? '<button class="mini" data-act="block" data-pid="' + p.pid + '">bloquear</button>'
        : p.state === 'BLOQUEADO' ? '<button class="mini" data-act="wake" data-pid="' + p.pid + '">despertar</button>' : '';
      var memtxt = p.memBase >= 0 && p.state !== 'TERMINADO' ? p.memBase + '&ndash;' + (p.memBase + p.memLimit) : '&ndash;';
      return '<tr><td><span class="chip" style="background:' + color(p.pid) + '">' + p.pid + '</span></td><td>' + esc(p.name) + '</td>' +
        '<td><span class="st ' + p.state + '">' + p.state + '</span>' + (p.blockedOn ? ' <small>' + esc(p.blockedOn) + '</small>' : '') + (p.endReason && p.state === 'TERMINADO' ? ' <small title="' + esc(p.endReason) + '">&#9432;</small>' : '') + '</td>' +
        '<td>' + p.pc + '</td><td>0x' + p.sp.toString(16).toUpperCase() + '</td><td>' + p.acc + '</td><td>' + p.priority + '</td><td>' + p.cpuTime + '/' + p.burst + '</td><td>' + p.remaining + '</td>' +
        '<td>' + memtxt + '</td><td>' + p.waitTicks + '</td><td>' + (p.turnaround == null ? '&ndash;' : p.turnaround) + '</td><td>' + kill + blk + '</td></tr>'; });
    document.querySelector('#pcbTable tbody').innerHTML = rows.length ? rows.join('') : '<tr><td colspan="13"><small>Sin procesos. Cree uno para empezar.</small></td></tr>';

    // memoria
    var total = mem.total;
    $('memMap').innerHTML = mem.partitions.map(function (p) {
      var w = (100 * p.size / total).toFixed(3), free = p.pid < 0;
      var waste = !free && mem.mode === 'ESTATICA' && p.size > p.requested ? '<span class="waste" style="width:' + (100 * (p.size - p.requested) / p.size).toFixed(1) + '%"></span>' : '';
      return '<div class="part ' + (free ? 'free' : '') + '" style="width:' + w + '%;' + (free ? '' : 'background:' + color(p.pid)) + '" title="' + p.start + '-' + (p.start + p.size) + ' KB, ' + p.size + ' KB' + (free ? ' (libre)' : ', PID ' + p.pid + ', usa ' + p.requested + ' KB') + '">' +
        waste + '<b>' + (free ? 'libre' : 'PID ' + p.pid) + '</b><span>' + p.size + ' KB</span></div>'; }).join('');
    $('memEnd').textContent = total + ' KB';
    $('memMetrics').innerHTML = [
      ['Esquema', mem.mode === 'DINAMICA' ? 'Din&aacute;mica ' + mem.fit + '-Fit' : 'Est&aacute;tica ' + mem.fit + '-Fit'],
      ['Usada', mem.used + ' KB (' + Math.round(100 * mem.used / total) + '%)'], ['Libre', mem.free + ' KB'],
      ['Huecos libres', mem.holes], ['Mayor hueco', mem.largestFree + ' KB'],
      ['Frag. interna', mem.internalFrag + ' KB (' + mem.internalPct + '%)'], ['Frag. externa', mem.externalFrag + ' KB (' + mem.externalPct + '%)']]
      .map(function (m) { return '<div class="m">' + m[0] + '<b>' + m[1] + '</b></div>'; }).join('');
    var fm = $('fMem'); $('lParts').classList.toggle('hide', fm.mode.value !== 'ESTATICA'); $('lTotal').classList.toggle('hide', fm.mode.value === 'ESTATICA');

    // IPC / semaforos
    var mb = Object.keys(pr.mailboxes).filter(function (k) { return pr.mailboxes[k].length; }).map(function (k) {
      return '<b>PID ' + k + '</b>: ' + pr.mailboxes[k].map(esc).join(' | '); });
    $('mail').innerHTML = mb.length ? 'Buzones: ' + mb.join('; ') : 'Buzones vac&iacute;os.';
    $('sems').innerHTML = pr.semaphores.length ? pr.semaphores.map(function (m) {
      return '<b>' + esc(m.name) + '</b> = ' + m.value + (m.waiting.length ? ' &middot; en espera: PID ' + m.waiting.join(', ') : ''); }).join('<br>') : 'Sin sem&aacute;foros.';

    // banquero
    var bk = pr.banker, bt = $('bankTable');
    if (!bk.configured) { bt.innerHTML = ''; $('bankInfo').textContent = 'Configure los recursos totales para comenzar.'; }
    else {
      var n = bk.total.length, head = '<tr><th>PID</th>';
      ['Allocation', 'Max', 'Need'].forEach(function (g) { for (var i = 0; i < n; i++) head += '<th>' + g[0] + String.fromCharCode(65 + i) + '</th>'; });
      var body = Object.keys(bk.processes).map(function (pid) {
        var r = bk.processes[pid];
        return '<tr><td>' + pid + '</td>' + [r.allocation, r.max, r.need].map(function (a) { return a.map(function (v) { return '<td>' + v + '</td>'; }).join(''); }).join('') + '</tr>'; }).join('');
      bt.innerHTML = '<thead>' + head + '</tr></thead><tbody>' + body + '</tbody>';
      $('bankInfo').innerHTML = 'Disponible: <b>' + bk.available.join(', ') + '</b> de ' + bk.total.join(', ') + ' &middot; Estado: <b style="color:' + (bk.safe ? 'var(--ok)' : 'var(--dng)') + '">' + (bk.safe ? 'seguro' : 'INSEGURO') + '</b>' +
        (bk.safeSequence && bk.safeSequence.length ? ' &middot; secuencia segura: ' + bk.safeSequence.map(function (x) { return 'P' + x; }).join(' &rarr; ') : '');
    }

    $('ipcLog').innerHTML = s.ipcLog.slice().reverse().map(function (m) {
      return '#' + m.id + ' t=' + m.tick + ' ' + esc(m.from) + ' &rarr; ' + esc(m.to) + ' <b>' + esc(m.type) + '</b>'; }).join('<br>');
    $('evLog').innerHTML = s.log.slice().reverse().map(esc).join('<br>');
  }

  function tick() {
    if (busy) return; busy = true;
    api('tick', { n: 1 }, true).then(function () { busy = false; });
  }
  function startRun() {
    $('btnRun').innerHTML = '&#10074;&#10074; Pausar'; $('btnRun').classList.remove('primary');
    running = setInterval(tick, 1000 / Number($('speed').value));
  }
  function stopRun() { clearInterval(running); running = null; $('btnRun').innerHTML = '&#9654; Ejecutar'; $('btnRun').classList.add('primary'); }

  $('btnTick').onclick = function () { api('tick', { n: 1 }); };
  $('btnRun').onclick = function () { running ? stopRun() : startRun(); };
  $('speed').onchange = function () { if (running) { stopRun(); startRun(); } };
  $('btnReset').onclick = function () { stopRun(); api('reset', {}); toast('Simulacion reiniciada', true); };

  $('fCreate').onsubmit = function (e) {
    e.preventDefault();
    api('process', form('fCreate')).then(function (r) { if (r.ok) toast('Proceso PID ' + r.data.pid + ' creado', true); });
  };
  $('fSched').onsubmit = function (e) { e.preventDefault(); api('scheduler', form('fSched')).then(function (r) { if (r.ok) toast('Planificador actualizado', true); }); };
  $('fMem').onsubmit = function (e) { e.preventDefault(); api('memory/config', form('fMem')).then(function (r) { if (r.ok) toast('Memoria configurada', true); }); };
  $('fMem').mode.onchange = function () { if (last) render(last); };
  $('fSend').onsubmit = function (e) { e.preventDefault(); api('ipc/send', form('fSend')).then(function (r) { if (r.ok) toast('Mensaje enviado', true); }); };
  $('btnRecv').onclick = function () {
    api('ipc/recv', { pid: $('fSend').pid.value }).then(function (r) {
      if (r.ok) toast(r.data.blocked ? 'Sin mensajes: el proceso se bloquea' : 'Recibido: ' + r.data.data, true); });
  };
  $('fSem').onsubmit = function (e) { e.preventDefault(); api('sem/create', form('fSem')); };
  $('btnWait').onclick = function () { var f = form('fSemOp'); api('sem/wait', f).then(function (r) { if (r.ok) toast(r.data.blocked ? 'PID bloqueado en el semaforo' : 'Semaforo adquirido', true); }); };
  $('btnSignal').onclick = function () { api('sem/signal', { name: $('fSemOp').name.value }); };
  $('fBank').onsubmit = function (e) { e.preventDefault(); api('banker/config', form('fBank')); };
  $('fBankReg').onsubmit = function (e) { e.preventDefault(); var f = form('fBankReg'); api('banker/register', { pid: f.pid, max: f.max }); };
  $('btnBankReq').onclick = function () {
    var f = form('fBankReg');
    api('banker/request', { pid: f.pid, req: f.req }, true).then(function (r) { toast(r.data.granted ? 'Solicitud concedida (estado seguro)' : (r.data.error || 'Denegada'), !!r.data.granted); });
  };
  $('btnBankRel').onclick = function () { api('banker/release', { pid: form('fBankReg').pid }); };

  document.querySelector('#pcbTable').addEventListener('click', function (e) {
    var b = e.target.closest('button[data-act]'); if (!b) return;
    var path = { kill: 'process/kill', block: 'process/block', wake: 'process/wake' }[b.dataset.act];
    api(path, { pid: b.dataset.pid });
  });

  api('state');
})();
