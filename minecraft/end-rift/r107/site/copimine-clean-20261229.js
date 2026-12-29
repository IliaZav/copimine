/* CopiMine Clean UX Controller & 24/7 Live Server Console (2026-12-29) */
(function () {
  'use strict';

  let lastTopRoute = '';

  function topRoute() {
    const h = String(location.hash || '#home').replace(/^#/, '');
    return h.split(/[/?]/, 1)[0] || 'home';
  }

  function animateRouteTransition() {
    const r = topRoute();
    if (r === lastTopRoute) return;
    const prev = lastTopRoute;
    lastTopRoute = r;
    if (prev) {
      window.scrollTo({ top: 0, left: 0, behavior: 'instant' });
    }
    const target = (r === 'elections')
      ? (document.getElementById('cmcv-standalone-host') || document.getElementById('view'))
      : document.getElementById('view');
    if (!target) return;
    target.classList.remove('cm-route-enter');
    void target.offsetWidth;
    target.classList.add('cm-route-enter');
  }

  // Keep outdated "/play" links pointing to the launcher guide
  function fixLegacyLinks() {
    document.querySelectorAll('a[href="/play"], a[href="#download/mods"]').forEach(a => {
      if (a.getAttribute('href') === '/play') {
        a.setAttribute('href', '#download/launcher');
      } else if (a.getAttribute('href') === '#download/mods') {
        a.setAttribute('href', '#download/launcher');
      }
      if (/скачать мод/i.test(a.textContent || '')) {
        a.textContent = a.textContent.replace(/скачать мод/gi, 'Скачать лаунчер');
      }
    });
    // Strip leftover pixel/garland DOM nodes if any stale script injected them
    document.querySelectorAll('#cm-px-garland, .cm-px-garland, .cm-px-cat, .cm-px-trees').forEach(el => el.remove());
  }

  // ===== 24/7 Admin Live Server Console (Works even with 0 admins/players online) =====
  const QUICK_CMDS = [['Список игроков','list']];
  async function getCsrf() {
    if (window.CM6?.csrf) return window.CM6.csrf;
    try {
      const r = await fetch('/api/v6/session', { credentials: 'same-origin', cache: 'no-store' });
      if (r.ok) {
        const d = await r.json();
        if (d?.csrf) {
          if (window.CM6) window.CM6.csrf = d.csrf;
          return d.csrf;
        }
      }
    } catch {}
    return '';
  }

  async function fetchConsoleTelemetry() {
    try {
      const r = await fetch('/api/v6/admin/console/telemetry', {
        credentials: 'same-origin',
        cache: 'no-store',
        headers: { Accept: 'application/json' },
      });
      if (!r.ok) return null;
      return await r.json();
    } catch {
      return null;
    }
  }

  async function execServerCommand(command) {
    const csrf = await getCsrf();
    const r = await fetch('/api/v6/admin/console/exec', {
      method: 'POST',
      credentials: 'same-origin',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
        ...(csrf ? { 'X-CSRF-Token': csrf } : {}),
      },
      body: JSON.stringify({ command }),
    });
    const data = await r.json().catch(() => ({}));
    if (!r.ok) {
      throw new Error(data?.error?.message || data?.detail?.message || `HTTP ${r.status}`);
    }
    return data;
  }

  function renderTelemetryPills(box, data) {
    if (!box) return;
    if (!data || !data.online) {
      box.innerHTML = `<span class="cm-console-pill is-warn">Мост: <strong>не в сети</strong></span>`;
      return;
    }
    const tps = data.tps != null ? Number(data.tps).toFixed(1) : '—';
    const mspt = data.mspt != null ? Number(data.mspt).toFixed(1) + ' мс' : '—';
    const online = `${Number(data.playersOnline ?? 0)}/${Number(data.maxPlayers ?? 0)}`;
    const mem = data.heapUsedMb != null ? `${Number(data.heapUsedMb)}/${Number(data.heapMaxMb)} МБ` : '—';
    const tpsClass = (data.tps != null && Number(data.tps) >= 18) ? 'is-ok' : 'is-warn';
    box.innerHTML = [
      `<span class="cm-console-pill ${tpsClass}">TPS <strong>${tps}</strong></span>`,
      `<span class="cm-console-pill">MSPT <strong>${mspt}</strong></span>`,
      `<span class="cm-console-pill is-ok">Онлайн <strong>${online}</strong></span>`,
      `<span class="cm-console-pill">Память <strong>${mem}</strong></span>`,
      data.bridgeMode ? `<span class="cm-console-pill">Канал <strong>24/7</strong></span>` : '',
    ].join('');
  }

  async function mountActions(container, out, preloaded) {
    const make=(tag,label='')=>{const el=document.createElement(tag);el.textContent=label;return el;};
    const request=async(phase,body)=>{
      const opt={credentials:'same-origin',cache:'no-store',headers:{Accept:'application/json'}};
      if(body){opt.method='POST';opt.headers['Content-Type']='application/json';opt.headers['X-CSRF-Token']=await getCsrf();opt.body=JSON.stringify(body);}
      const r=await fetch('/api/v6/admin/console/actions'+(phase?'/'+phase:''),opt),d=await r.json().catch(()=>({}));
      if(!r.ok||!d.ok)throw Error(d?.detail?.message||d?.error?.message||d?.message||('HTTP '+r.status));return d;
    };
    let data;
    try{data=preloaded||await request('');}catch(e){if(container.isConnected)container.textContent=e.message;return;}
    if(!container.isConnected||!Array.isArray(data.operations))return;
    if(!data.operations.length){container.textContent='Для этой роли нет доступных действий.';return;}
    const field=(root,name,control)=>{const label=make('label',name+' ');label.append(control);root.append(label);};
    const op=make('select'), ranges=make('div'),prepare=make('button','Проверить действие'),confirm=make('button','Подтвердить'), cancel=make('button','Отмена'),status=make('p');
    prepare.type=confirm.type=cancel.type='button';confirm.hidden=cancel.hidden=true;
    status.setAttribute('role','status');status.setAttribute('aria-live','polite');
    const groups=new Map();
    for(const spec of data.operations){
      if(!groups.has(spec.group)){const g=make('optgroup');g.label=spec.group;groups.set(spec.group,g);op.append(g);}
      const o=make('option',spec.label+(spec.needsGameSession?' (в игре)':''));o.value=spec.id;o.disabled=!spec.available;groups.get(spec.group).append(o);
    }
    const first=data.operations.find(a=>a.available);if(!first){container.textContent='Действия недоступны. Проверьте подтверждённые роли и, если действие требует персонажа, войдите в игру.';return;}op.value=first.id;
    field(container,'Действие',op);container.append(ranges,prepare,confirm,cancel,status);
    let params=()=>({}),nonce='',epoch=0;
    const reset=()=>{++epoch;nonce='';confirm.hidden=cancel.hidden=true;status.textContent='';prepare.disabled=!first;};
    function draw(){reset();ranges.replaceChildren();const spec=data.operations.find(x=>x.id===op.value);if(!spec)return;
      let target,value,note;
      if(spec.target){
        if(spec.id==='pardon'){target=make('input');target.placeholder='UUID из записи бана';}
        else {target=make('select');const empty=make('option','Выберите игрока');empty.value='';target.append(empty);
          for(const who of (data.players||[])){const o=make('option',who.name);o.value=who.uuid;target.append(o);}
        } field(ranges,'Игрок',target);
      }
      if(spec.options){
        if(spec.options.includes('..')){value=make('input');value.type='number';[value.min,value.max]=spec.options.split('..');value.value=value.min;value.step='1';}
        else{value=make('select');for(const v of spec.options.split('|')){const o=make('option',v);o.value=v;value.append(o);}}
        field(ranges,'Значение',value);
      }
      if(spec.text){note=make('input');note.maxLength=180;field(ranges,'Сообщение или причина',note);}
      prepare.disabled=!spec.available;
      if(!spec.available)status.textContent=spec.needsGameSession?'Войдите на сервер своим привязанным персонажем.':'Действие пока недоступно.';
      params=()=>({operation:spec.id,targetUuid:target?.value.trim()||'',value:value?.value.trim()||'',note:note?.value.trim()||''});
    }
    op.addEventListener('change',draw);ranges.addEventListener('input',reset);cancel.onclick=reset;
    prepare.onclick=async()=>{reset();const local=epoch;prepare.disabled=true;
      try{const res=await request('prepare',params());if(epoch!==local)return;
        nonce=res.confirmation;status.textContent=res.message+' Подтверждение действует 45 секунд.';confirm.hidden=cancel.hidden=false;}
      catch(e){if(epoch===local){status.textContent=e.message;prepare.disabled=false;}}
    };
    confirm.onclick=async()=>{if(!nonce)return;const body={...params(),confirmation:nonce};reset();prepare.disabled=true;
      try{const res=await request('apply',body);out.textContent=res.message||'Выполнено.';status.textContent=out.textContent;}
      catch(e){status.textContent=e.message;}finally{prepare.disabled=false;}
    };
    draw();
  }

  let requestedAt=0;
  async function mountAdminConsole() {
    const h = String(location.hash || '');
    if (!/^#admin(?:\/(?:overview|monitor|world|players))?(?:\?|$)/.test(h)) return;
    const view = document.getElementById('view');
    if (!view || view.querySelector('[data-cm-live-console]')) return;
    const host = view.querySelector('.admin-surface, .admin-main, main, section') || view;
    if (!host) return;

    if(Date.now()-requestedAt<3000)return;
    requestedAt=Date.now();
    const [initial,actions]=await Promise.all([fetchConsoleTelemetry(),fetch('/api/v6/admin/console/actions',{credentials:'same-origin',cache:'no-store',headers:{Accept:'application/json'}}).then(r=>r.ok?r.json():null).catch(()=>null)]);
    if((!initial && !actions?.ok) || !host.isConnected || location.hash!==h || host.querySelector('[data-cm-live-console]'))return;
    const card = document.createElement('section');
    card.className = 'cm-console-card';
    card.dataset.cmLiveConsole = '1';
    card.innerHTML = `
      <div class="cm-console-head">
        <div>
          <h3>Игровой сервер</h3>
          <p class="hint" style="margin:4px 0 0;font-size:13px;color:var(--muted)">Данные поступают с сервера, даже когда в игре никого нет.</p>
        </div>
        <div class="cm-console-metrics" data-cm-tel><span class="cm-console-pill">Загрузка…</span></div>
      </div>
      <div class="cm-console-quick">
        ${QUICK_CMDS.map(([label, cmd]) => `<button type="button" class="btn small ghost" data-cm-qcmd="${cmd}">${label}</button>`).join('')}
      </div>
      <div class="cm-console-typed" data-cm-typed></div>
      <pre class="cm-console-out" data-cm-cout aria-live="polite">Запросите список, чтобы увидеть участников онлайн.</pre>
    `;

    // Place right after Fabric summary card if present, otherwise append
    const fabCard = host.querySelector('[data-cm-fabric-card]');
    if (fabCard && fabCard.parentNode) {
      fabCard.parentNode.insertBefore(card, fabCard.nextSibling);
    } else {
      host.appendChild(card);
    }

    const telBox = card.querySelector('[data-cm-tel]');
    const outBox = card.querySelector('[data-cm-cout]');
    mountActions(card.querySelector('[data-cm-typed]'),outBox,actions);
    const submitBtn=card.querySelector('[data-cm-qcmd]');
    const refreshTel = () => fetchConsoleTelemetry().then(d => {
      renderTelemetryPills(telBox, d);
      // Hide stale "Почему сверху TPS: —" hint once live telemetry works
      if (d && d.tps != null) {
        view.querySelectorAll('.cm-el-notice').forEach(n => {
          if ((n.textContent || '').includes('TPS: —')) n.style.display = 'none';
        });
      }
    });
    if(initial){renderTelemetryPills(telBox,initial);}else{telBox.hidden=true;card.querySelector('.cm-console-quick').hidden=true;outBox.textContent='Выберите доступную операцию.';}

    async function runCmd(cmdStr) {
      const clean = String(cmdStr || '').trim().replace(/^\/+/, '');
      if(clean!=="list") return;
      submitBtn.disabled = true;
      const ts = new Date().toLocaleTimeString('ru-RU');
      outBox.textContent = `[${ts}] > /${clean}\nВыполняем…`;
      try {
        const res = await execServerCommand(clean);
        const lines = Array.isArray(res.output) && res.output.length
          ? res.output.filter(Boolean).join('\n') || 'Никого нет в игре.'
          : (res.message || 'Команда выполнена (пустой вывод).');
        const ms = res.durationMs != null ? ` (${res.durationMs} мс)` : '';
        outBox.textContent = `[${ts}] > /${clean}${ms}\n${lines}`;
        refreshTel();
      } catch (err) {
        outBox.textContent = `[${ts}] > /${clean}\nОшибка: ${err.message || err}`;
      } finally {
        submitBtn.disabled = false;
      }
    }

    card.querySelectorAll('[data-cm-qcmd]').forEach(btn => {
      btn.addEventListener('click', () => runCmd(btn.dataset.cmQcmd));
    });
  }

  let tickTimer = 0;
  function schedulePolish() {
    if (tickTimer) return;
    tickTimer = setTimeout(() => {
      tickTimer = 0;
      fixLegacyLinks();
      mountAdminConsole();
    }, 80);
  }

  window.addEventListener('pagehide',()=>{document.querySelectorAll('[data-cm-live-console]').forEach(x=>x.remove());requestedAt=0;});
  window.addEventListener('pageshow',()=>{if(document.readyState!=='loading')schedulePolish();});
  window.addEventListener('hashchange', () => {
    animateRouteTransition();
    setTimeout(schedulePolish, 60);
  });

  function boot() {
    lastTopRoute = topRoute();
    fixLegacyLinks();
    mountAdminConsole();
    new MutationObserver(schedulePolish).observe(document.body, { childList: true, subtree: true });
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', boot, { once: true });
  } else {
    boot();
  }
})();
