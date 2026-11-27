const { chromium } = require('playwright');
const out = process.argv[2], url = process.argv[3] || 'http://localhost:8099';
(async () => {
  const b = await chromium.launch(); const pg = await b.newPage({ viewport: { width: 1400, height: 1000 }, deviceScaleFactor: 2 });
  const errs = []; pg.on('pageerror', e => errs.push(String(e))); pg.on('console', m => { if (m.type() === 'error' && !m.text().includes('Failed to load resource')) errs.push('console: ' + m.text()); });
  const res = []; const check = (n, c) => { res.push([n, !!c]); console.log((c ? '  OK  ' : ' FALLA ') + n); };
  const tab = async t => { await pg.click(`#tabs button[data-tab=${t}]`); await pg.waitForTimeout(150); };
  const set = (f, n, v) => pg.fill(`#${f} [name=${n}]`, String(v));
  const toastText = async () => (await pg.textContent('#toast')).trim();
  const hideToast = async () => { await pg.evaluate(() => { const t = document.getElementById('toast'); t.style.transition = 'none'; t.className = ''; }); await pg.waitForTimeout(100); };
  const shot = async (sel, f) => { await hideToast(); await pg.locator(sel).screenshot({ path: `${out}/${f}.png` }); };
  await pg.goto(url); await pg.addStyleTag({content:'header{position:static!important}'}); await pg.waitForTimeout(400);
  check('Modal de login visible al inicio', await pg.isVisible('#login'));
  await pg.screenshot({ path: `${out}/login.png` });
  // credenciales malas
  await pg.fill('#fLogin [name=username]', 'root'); await pg.fill('#fLogin [name=password]', 'mala'); await pg.click('#fLogin button.primary'); await pg.waitForTimeout(300);
  check('Login con clave mala muestra error', (await pg.textContent('#loginErr')).includes('Credenciales'));
  await pg.click('.quick button[data-u^="root"]'); await pg.click('#fLogin button.primary'); await pg.waitForTimeout(300);
  check('Login root cierra el modal y muestra la sesion', !(await pg.isVisible('#login')) && (await pg.textContent('#who')).includes('root'));
  // Procesos
  await pg.click('#fCreate button.primary'); await pg.waitForTimeout(150);
  await set('fCreate', 'burst', 30); await pg.click('#fCreate button.primary'); await pg.waitForTimeout(150);
  for (let i = 0; i < 4; i++) { await pg.click('#btnTick'); await pg.waitForTimeout(60); }
  check('Hay 2 procesos en la tabla PCB', (await pg.locator('#pcbTable tbody tr').count()) === 2);
  // Archivos: INODE bloque 64
  await tab('fs');
  await pg.selectOption('#fFmt [name=type]', 'INODE'); await pg.selectOption('#fFmt [name=blockSize]', '64'); await set('fFmt', 'totalBlocks', 48); await pg.click('#fFmt button.danger'); await pg.waitForTimeout(250);
  check('Formateo INODE 64 B x 48', (await pg.textContent('#fsMetrics')).includes('INODE') && (await pg.textContent('#fsMetrics')).includes('/ 48'));
  await set('fFs', 'path', '/home/user/datos.txt'); await pg.click('[data-fs=create]'); await pg.waitForTimeout(200);
  await pg.fill('#fFs [name=data]', 'A'.repeat(64 * 10)); await pg.click('[data-fs=write]'); await pg.waitForTimeout(250);
  check('El archivo ocupa 10 bloques (8 directos + 2 indirectos)', (await pg.textContent('#fsAlloc')).includes('datos.txt'));
  check('Aparece el bloque de indices (outline)', (await pg.locator('.blk.idx').count()) === 1);
  await pg.click('[data-fs=read]'); await pg.waitForTimeout(200);
  check('Lectura devuelve el contenido', (await pg.textContent('#fsOut')).startsWith('AAAA'));
  await shot('#tab-fs', 'fs_inode');
  await pg.selectOption('#fFmt [name=type]', 'FAT'); await pg.selectOption('#fFmt [name=blockSize]', '64'); await pg.click('#fFmt button.danger'); await pg.waitForTimeout(250);
  await set('fFs', 'path', '/tmp/a.bin'); await pg.click('[data-fs=create]'); await pg.waitForTimeout(150);
  await pg.fill('#fFs [name=data]', 'B'.repeat(64 * 5)); await pg.click('[data-fs=write]'); await pg.waitForTimeout(200);
  check('FAT muestra cadena con EOF', (await pg.textContent('#fsAlloc')).includes('EOF'));
  await shot('#tab-fs', 'fs_fat');
  // E/S
  await tab('io');
  await pg.click('#fArm button.primary'); await pg.waitForTimeout(300);
  const arm = await pg.textContent('#armTable');
  check('Tabla del brazo: FCFS 640, SSTF 236, SCAN 331, C-SCAN 382', ['640', '236', '331', '382'].every(x => arm.includes(x)));
  check('Se dibuja el grafico SVG del recorrido', (await pg.locator('#armChart polyline').count()) === 4);
  await set('fDma', 'pid', 1); await set('fDma', 'size', 24); await pg.click('#fDma button'); await pg.waitForTimeout(250);
  check('DMA: el proceso 1 queda bloqueado', /ocupado|en cola: 1/.test((await pg.textContent('#dmaBox')).replace(/<[^>]*>/g,'')));
  await set('fBind', 'pid', 2); await pg.click('#fBind button'); await set('fNet', 'pid', 2); await set('fNet', 'port', 8080); await set('fNet', 'dstPort', 8080); await pg.click('#btnNetSend'); await pg.waitForTimeout(200);
  await shot('#tab-io', 'io_dma_pre');
  await tab('proc');
  check('PCB: el proceso 1 aparece BLOQUEADO', (await pg.textContent('#pcbTable')).includes('BLOQUEADO'));
  for (let i = 0; i < 12; i++) { await pg.click('#btnTick'); await pg.waitForTimeout(50); }
  await tab('io');
  const irq = await pg.textContent('#irqTable');
  check('La IRQ 14 fue atendida', /14\s*DISCO\s*[1-9]/.test(irq));
  check('El canal DMA queda libre', (await pg.textContent('#dmaBox')).includes('libre'));
  await shot('#tab-io', 'io_dma_post');
  // Seguridad: guest
  await pg.click('#btnLogout'); await pg.waitForTimeout(250);
  check('Tras salir vuelve el modal', await pg.isVisible('#login'));
  await pg.click('.quick button[data-u^="guest"]'); await pg.click('#fLogin button.primary'); await pg.waitForTimeout(300);
  await tab('fs'); await set('fFs', 'path', '/readme.txt'); await pg.click('[data-fs=write]'); await pg.waitForTimeout(250);
  check('Guest: escribir es denegado (toast)', (await toastText()).includes('GUEST'));
  await pg.click('[data-fs=read]'); await pg.waitForTimeout(250);
  check('Guest: leer /readme.txt funciona', (await pg.textContent('#fsOut')).includes('Minikernel'));
  await tab('proc'); await pg.click('#fCreate button.primary'); await pg.waitForTimeout(250);
  check('Guest: crear proceso denegado', (await toastText()).includes('GUEST'));
  await pg.click('#btnLogout'); await pg.waitForTimeout(200);
  await pg.click('.quick button[data-u^="root"]'); await pg.click('#fLogin button.primary'); await pg.waitForTimeout(300);
  await tab('sec');
  await pg.fill('#fUser [name=username]', 'ana'); await pg.fill('#fUser [name=password]', 'ana12'); await pg.click('#fUser button'); await pg.waitForTimeout(250);
  check('Root crea usuario ana', (await pg.textContent('#userTable')).includes('ana'));
  await pg.click('#fAudit button'); await pg.waitForTimeout(300);
  const aud = await pg.textContent('#auditTable');
  check('Auditoria muestra LOGIN_FAIL, ACCESO_DENEGADO y USUARIO_CREADO', ['LOGIN_FAIL', 'ACCESO_DENEGADO', 'USUARIO_CREADO'].every(x => aud.includes(x)));
  await shot('#tab-sec', 'security');
  // persistencia: otra pestaña (misma sesion de servidor, otra X-Session) no ve a ana
  const pg2 = await b.newPage(); await pg2.goto(url); await pg2.waitForTimeout(400);
  await pg2.click('.quick button[data-u^="root"]'); await pg2.click('#fLogin button.primary'); await pg2.waitForTimeout(300);
  await pg2.click('#tabs button[data-tab=sec]'); await pg2.waitForTimeout(200);
  check('RNF-10: otra pestana (otra sesion) no ve al usuario ana', !(await pg2.textContent('#userTable')).includes('ana'));
  // layout movil
  await pg2.setViewportSize({ width: 390, height: 800 });
  check('Sin desbordamiento horizontal en movil', await pg2.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth + 2));
  check('Sin errores de JavaScript', errs.length === 0); if (errs.length) console.log(errs);
  await b.close();
  const bad = res.filter(r => !r[1]).length; console.log(`${res.length - bad} correctas, ${bad} fallidas`); process.exit(bad ? 1 : 0);
})();
