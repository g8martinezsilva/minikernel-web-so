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
        if (st) { last = st; render(st); renderFinal(st); }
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
  $('btnReset').onclick = function () { stopRun(); armData = null; api('reset', {}); toast('Simulacion reiniciada (la sesion se cierra; los datos persistentes se conservan)', true); };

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

  /* ===== Entrega final: pestanas, sesion, archivos, E/S y seguridad ===== */
  var armData = null;
  function tbl(id, head, rows) {
    $(id).innerHTML = '<thead><tr>' + head.map(function (h) { return '<th>' + h + '</th>'; }).join('') + '</tr></thead><tbody>' + rows.join('') + '</tbody>';
  }
  function tr(cells) { return '<tr>' + cells.map(function (c) { return '<td' + (c && c.cls ? ' class="' + c.cls + '"' : '') + '>' + (c && c.h !== undefined ? c.h : esc(c)) + '</td>'; }).join('') + '</tr>'; }

  document.querySelectorAll('#tabs button').forEach(function (b) {
    b.onclick = function () {
      document.querySelectorAll('#tabs button').forEach(function (x) { x.classList.toggle('on', x === b); });
      document.querySelectorAll('.pane').forEach(function (p) { p.classList.toggle('show', p.id === 'tab-' + b.dataset.tab); });
      try { sessionStorage.setItem('mk-tab', b.dataset.tab); } catch (e) { /* sin almacenamiento */ }
    };
  });
  var savedTab = 'proc'; try { savedTab = sessionStorage.getItem('mk-tab') || 'proc'; } catch (e) { /* sin almacenamiento */ }
  var tb = document.querySelector('#tabs button[data-tab="' + savedTab + '"]') || document.querySelector('#tabs button'); tb.onclick();

  function renderFinal(s) {
    if (!s.security) return;
    var sec = s.security, user = sec.user;
    $('login').classList.toggle('show', !user);
    $('who').innerHTML = user ? 'Sesi&oacute;n: <b>' + esc(user) + '</b> (' + esc(sec.role) + ')' : '';
    $('btnLogout').classList.toggle('hide', !user);
    // Seguridad
    $('secUser').innerHTML = user ? 'Usuario actual: <b>' + esc(user) + '</b> &middot; rol <b>' + esc(sec.role) + '</b>' : 'Sin sesi&oacute;n';
    tbl('userTable', ['Usuario', 'Rol'], sec.users.map(function (u) { return tr([u.username, u.role]); }));
    var cols = sec.matrix.columns;
    tbl('aclTable', ['Rol'].concat(cols), Object.keys(sec.matrix.roles).map(function (r) {
      return '<tr><td>' + r + '</td>' + sec.matrix.roles[r].map(function (v) { return '<td class="' + (v ? 'y' : 'n') + '">' + (v ? '&#10003;' : '&middot;') + '</td>'; }).join('') + '</tr>';
    }));
    if (!auditShown) renderAudit(sec.audit);
    renderFs(s.files); renderIo(s.io, s.irq);
  }
  var auditShown = false;
  function renderAudit(ev) {
    tbl('auditTable', ['Tick', 'Usuario', 'Evento', 'Recurso', 'Resultado'], ev.slice().reverse().map(function (e) {
      return tr([e.tick, e.user, e.event, e.resource, { h: esc(e.result), cls: e.result === 'DENEGADO' ? 'den' : 'perm' }]);
    }));
  }

  function renderFs(f) {
    $('fsMetrics').innerHTML = [['Tipo', f.fsType], ['Bloque', f.blockSize + ' B'], ['Bloques usados', f.usedBlocks + ' / ' + f.totalBlocks],
      ['Libres', f.freeBlocks], ['Archivos fragmentados', f.fragmentedFiles], ['Desperdicio interno', f.internalWasteBytes + ' B']]
      .map(function (m) { return '<div class="m">' + m[0] + '<b>' + esc(m[1]) + '</b></div>'; }).join('');
    tbl('fsTree', ['Nombre', 'Tipo', 'Tam.', 'Bloq.', 'Propietario', 'Permisos'], f.nodes.map(function (n) {
      return '<tr data-path="' + esc(n.path) + '" style="cursor:pointer"><td><span class="ind" style="width:' + (n.depth * 14) + 'px"></span>' + (n.type === 'DIR' ? '&#128193; ' : '&#128196; ') + esc(n.name) + '</td><td>' + n.type + '</td><td>' + n.size + '</td><td>' + n.blocks + '</td><td>' + esc(n.owner) + '</td><td><code>' + esc(n.perms) + '</code></td></tr>';
    }));
    var ownerIdx = {};
    f.inodes && f.inodes.forEach(function (i) { ownerIdx[i.indirect] = i.inode; });
    $('blockMap').innerHTML = f.blockMap.map(function (o, i) {
      var isIdx = ownerIdx[i] !== undefined;
      return '<div class="blk' + (isIdx ? ' idx' : '') + '" title="Bloque ' + i + (o ? ' (nodo ' + o + (isIdx ? ', bloque de indices' : '') + ')' : ' libre') + '"' + (o ? ' style="background:' + color(o) + '"' : '') + '>' + i + '</div>';
    }).join('');
    var path = {}; f.nodes.forEach(function (n) { path[n.id] = n.path; });
    if (f.fat) {
      $('fsAllocTitle').textContent = 'tabla FAT';
      var rows = []; f.fat.forEach(function (v, i) { if (v !== -2) rows.push(tr([i, v === -1 ? 'EOF (fin de cadena)' : v, path[f.blockMap[i]] || ''])); });
      tbl('fsAlloc', ['Bloque', 'Entrada FAT (siguiente)', 'Archivo'], rows);
    } else {
      $('fsAllocTitle').textContent = 'inodos';
      tbl('fsAlloc', ['Inodo', 'Archivo', 'Punteros directos', 'Indirecto (bloque de &iacute;ndices)', 'V&iacute;a indirecci&oacute;n'], f.inodes.filter(function (i) { return i.direct.length; }).map(function (i) {
        return tr([i.inode, path[i.inode] || '', i.direct.join(', '), i.indirect < 0 ? '-' : i.indirect, i.indirectList.join(', ') || '-']);
      }));
    }
  }
  $('fsTree').addEventListener('click', function (e) { var r = e.target.closest('tr[data-path]'); if (r) $('fFs').path.value = r.dataset.path; });
  $('fFmt').onsubmit = function (e) { e.preventDefault(); api('fs/format', form('fFmt')).then(function (r) { if (r.ok) toast('Sistema de archivos formateado', true); }); };
  document.querySelectorAll('[data-fs]').forEach(function (b) {
    b.onclick = function () {
      var f = form('fFs'), op = b.dataset.fs, body = { path: f.path };
      if (op === 'create') { body.type = f.type; body.perms = f.perms; }
      if (op === 'write') body.data = f.data;
      if (op === 'rename') body.name = f.name;
      if (op === 'chmod') body.perms = f.perms;
      api('fs/' + op, body).then(function (r) {
        if (op === 'read' && r.ok) $('fsOut').textContent = (r.data.dir ? 'Contenido del directorio:\n' : '') + (r.data.content || '(vacio)');
        else if (op === 'read') $('fsOut').textContent = 'Error: ' + (r.data.error || '');
        else if (r.ok) toast('Operacion ' + op + ' realizada', true);
      });
    };
  });

  function renderIo(io, irq) {
    var d = io.disk;
    $('diskMetrics').innerHTML = [['Capacidad', io.capacityMb + ' MB'], ['Algoritmo', d.algorithm], ['Cabeza', 'cil. ' + d.headPos], ['Paquetes entregados', io.packetsDelivered], ['Descartados', io.packetsDropped]]
      .map(function (m) { return '<div class="m">' + m[0] + '<b>' + esc(m[1]) + '</b></div>'; }).join('');
    var dm = io.dma;
    $('dmaBox').innerHTML = 'Canal DMA: <b>' + (dm.busy ? 'ocupado' : 'libre') + '</b>' + (dm.current ? ' &middot; PID ' + dm.current.pid + ' ' + esc(dm.current.device) + ' faltan ' + dm.current.remaining + ' KB de ' + dm.current.size : '') +
      ' &middot; en cola: <b>' + dm.queue.length + '</b> &middot; completadas: <b>' + dm.completed + '</b> &middot; transferido: <b>' + dm.transferredKb + ' KB</b>';
    tbl('irqTable', ['IRQ', 'Dispositivo', 'Atendidas'], irq.map(function (i) { return tr([i.irq, i.device, i.count]); }));
    tbl('sockTable', ['PID', 'Puerto', 'Entrada', 'Salida', 'Enviados', 'Recibidos', 'Descartados'], io.sockets.map(function (k) {
      return tr([k.pid, k.port, k.inBuffer + '/' + k.capacity, k.outBuffer + '/' + k.capacity, k.sent, k.received, k.dropped]); }));
    if (io.lastSchedule && !armData) drawArm(io.lastSchedule);
  }

  function drawArm(r) {
    armData = r;
    var cyl = last.io.disk.cylinders, W = 520, H = 250, pad = 30, maxLen = 1;
    r.results.forEach(function (a) { maxLen = Math.max(maxLen, a.path.length); });
    var cols = { FCFS: '#7c8aa5', SSTF: '#d99a1c', SCAN: '#1b8a5a', 'C-SCAN': '#c23030' };
    var svg = '<svg viewBox="0 0 ' + W + ' ' + H + '" width="100%" role="img" aria-label="Recorrido del brazo del disco">';
    svg += '<line x1="' + pad + '" y1="' + (H - pad) + '" x2="' + (W - 8) + '" y2="' + (H - pad) + '" stroke="#999"/><line x1="' + pad + '" y1="8" x2="' + pad + '" y2="' + (H - pad) + '" stroke="#999"/>';
    svg += '<text x="4" y="14" font-size="10" fill="currentColor">cil.</text><text x="' + (W - 60) + '" y="' + (H - 8) + '" font-size="10" fill="currentColor">solicitud &rarr;</text>';
    r.results.forEach(function (a) {
      var pts = a.path.map(function (c, i) { return (pad + i * (W - pad - 12) / Math.max(1, maxLen - 1)).toFixed(1) + ',' + (8 + c * (H - pad - 16) / Math.max(1, cyl - 1)).toFixed(1); }).join(' ');
      svg += '<polyline fill="none" stroke="' + cols[a.algorithm] + '" stroke-width="' + (a.chosen ? 3 : 1.4) + '" opacity="' + (a.chosen ? 1 : .55) + '" points="' + pts + '"/>';
    });
    svg += '</svg><div class="legend">' + Object.keys(cols).map(function (k) { return '<span class="sw" style="background:' + cols[k] + '"></span>' + k; }).join(' ') + ' (eje vertical: cilindro 0 arriba)</div>';
    $('armChart').innerHTML = svg;
    tbl('armTable', ['Algoritmo', 'Cilindros recorridos', 'Seek (ms)', 'Total (ms)', 'Orden de servicio'], r.results.map(function (a) {
      return '<tr' + (a.chosen ? ' style="font-weight:700"' : '') + '>' + '<td>' + a.algorithm + '</td><td>' + a.movement + '</td><td>' + a.seekMs + '</td><td>' + a.totalMs + '</td><td>' + a.path.join(' &rarr; ') + '</td></tr>'; }));
  }
  $('fDisk').onsubmit = function (e) { e.preventDefault(); api('io/config', form('fDisk')).then(function (r) { if (r.ok) toast('Disco configurado y guardado', true); }); };
  $('fArm').onsubmit = function (e) {
    e.preventDefault();
    api('io/disk', form('fArm')).then(function (r) { if (r.ok) drawArm(r.data); });
  };
  $('fDma').onsubmit = function (e) { e.preventDefault(); api('process/dma', form('fDma')).then(function (r) { if (r.ok) toast('DMA iniciado: ' + r.data.ticks + ' ticks; el proceso queda bloqueado', true); }); };
  $('fBind').onsubmit = function (e) { e.preventDefault(); api('process/net/bind', form('fBind')).then(function (r) { if (r.ok) toast('Socket abierto', true); }); };
  $('btnNetSend').onclick = function () { api('process/net/send', form('fNet')).then(function (r) { if (r.ok) toast('Paquete encolado en el buffer de salida', true); }); };
  $('btnNetRecv').onclick = function () {
    var f = form('fNet');
    api('process/net/recv', { pid: f.pid, port: f.port }).then(function (r) { if (r.ok) $('netMsg').textContent = r.data.empty ? 'Buffer de entrada vacio' : 'Recibido: ' + r.data.data; });
  };

  $('fLogin').onsubmit = function (e) {
    e.preventDefault();
    api('login', form('fLogin'), true).then(function (r) {
      $('loginErr').textContent = r.ok ? '' : (r.data.error || 'Error'); if (r.ok) { $('fLogin').password.value = ''; auditShown = false; }
    });
  };
  document.querySelectorAll('.quick button').forEach(function (b) {
    b.onclick = function () { var p = b.dataset.u.split(':'); $('fLogin').username.value = p[0]; $('fLogin').password.value = p[1]; };
  });
  $('btnLogout').onclick = function () { stopRun(); api('logout', {}); };
  $('fSu').onsubmit = function (e) { e.preventDefault(); api('su', form('fSu')).then(function (r) { if (r.ok) toast('Privilegios escalados a root', true); }); };
  $('fUser').onsubmit = function (e) { e.preventDefault(); api('user/create', form('fUser')).then(function (r) { if (r.ok) toast('Usuario creado', true); }); };
  $('fAudit').onsubmit = function (e) {
    e.preventDefault();
    api('audit', Object.assign(form('fAudit'), { limit: 200 })).then(function (r) { if (r.ok) { auditShown = true; renderAudit(r.data.events); } });
  };
  $('btnDbReset').onclick = function () { api('db/reset', {}).then(function (r) { if (r.ok) { auditShown = false; toast('Base de datos restablecida', true); } }); };

  api('state');
})();
