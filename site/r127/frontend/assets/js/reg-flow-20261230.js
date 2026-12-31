/* CopiMine R124 — Seamless 3-Step Registration, OTP Persistence, Live Availability & Onboarding */
(function () {
  'use strict';

  const FLOW_STORAGE_KEY = 'cm_reg_flow_v1';
  const AUTH_RETURN_KEY = 'cm_auth_return';
  const MC_RE = /^[A-Za-z0-9_]{3,16}$/;
  const USER_RE = /^[A-Za-z0-9_]{3,32}$/;

  const esc = s => String(s ?? '').replace(/[&<>"']/g, ch => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[ch]));

  const WEBMAIL_PROVIDERS = [
    { re: /@(gmail|googlemail)\.com$/i, label: 'Открыть Gmail', url: 'https://mail.google.com/' },
    { re: /@(yandex\.(ru|by|kz|ua|com)|ya\.ru)$/i, label: 'Открыть Яндекс.Почту', url: 'https://mail.yandex.ru/' },
    { re: /@(mail\.ru|bk\.ru|inbox\.ru|list\.ru|internet\.ru)$/i, label: 'Открыть Mail.ru', url: 'https://e.mail.ru/' },
    { re: /@(outlook\.com|hotmail\.com|live\.com|msn\.com)$/i, label: 'Открыть Outlook', url: 'https://outlook.live.com/mail/' },
    { re: /@rambler\.ru$/i, label: 'Открыть Rambler', url: 'https://mail.rambler.ru/' },
    { re: /@(icloud\.com|me\.com|mac\.com)$/i, label: 'Открыть iCloud Mail', url: 'https://www.icloud.com/mail' },
    { re: /@(proton\.me|protonmail\.com)$/i, label: 'Открыть Proton Mail', url: 'https://mail.proton.me/' },
  ];

  // In-memory draft so clicking "Изменить данные" from Step 2 restores user inputs (password never saved to storage)
  const draft = {
    mcName: '',
    username: '',
    sameNick: true,
    email: '',
    terms: false,
    consent: false,
  };

  let countdownTimer = 0;
  let availTimers = { mcName: 0, username: 0 };
  let availState = { mcName: null, username: null };
  let autoSubmittingOtp = false;

  // One polite screen-reader live region (per Modern Web Guidance accessible-error-announcement)
  let srAnnouncer = null;
  let srTimer = 0;
  function announcePolite(text) {
    if (!text) return;
    if (!srAnnouncer) {
      srAnnouncer = document.createElement('div');
      srAnnouncer.setAttribute('aria-live', 'polite');
      srAnnouncer.className = 'cm-visually-hidden';
      document.body.appendChild(srAnnouncer);
    }
    clearTimeout(srTimer);
    srAnnouncer.textContent = '';
    srTimer = setTimeout(() => { if (srAnnouncer) srAnnouncer.textContent = text; }, 350);
  }

  function detectWebmail(email) {
    const e = String(email || '').trim();
    for (const p of WEBMAIL_PROVIDERS) {
      if (p.re.test(e)) return p;
    }
    return null;
  }

  function saveFlowToSession(flow) {
    try {
      if (!flow || !flow.challenge) {
        sessionStorage.removeItem(FLOW_STORAGE_KEY);
        return;
      }
      // Strictly non-sensitive metadata ONLY (never password!)
      const safe = {
        challenge: String(flow.challenge),
        purpose: String(flow.purpose || 'register'),
        email: String(flow.email || ''),
        mcName: String(flow.mcName || flow.body?.mcName || ''),
        username: String(flow.username || flow.body?.username || ''),
        expiresAt: Number(flow.expiresAt || 0),
        resendAt: Number(flow.resendAt || 0),
        external: !!flow.external,
      };
      sessionStorage.setItem(FLOW_STORAGE_KEY, JSON.stringify(safe));
    } catch (_) {}
  }

  function loadFlowFromSession() {
    try {
      const raw = sessionStorage.getItem(FLOW_STORAGE_KEY);
      if (!raw) return null;
      const f = JSON.parse(raw);
      if (!f || !/^[0-9a-f]{32}$/.test(String(f.challenge || ''))) return null;
      if (f.expiresAt && Date.now() / 1000 > Number(f.expiresAt) + 120) {
        sessionStorage.removeItem(FLOW_STORAGE_KEY);
        return null;
      }
      return f;
    } catch (_) {
      return null;
    }
  }

  function clearFlowSession() {
    try { sessionStorage.removeItem(FLOW_STORAGE_KEY); } catch (_) {}
  }

  function readAuthReturn(consume) {
    try {
      const raw = sessionStorage.getItem(AUTH_RETURN_KEY) || '';
      if (consume) sessionStorage.removeItem(AUTH_RETURN_KEY);
      if (/^launcher-link(?:\?[a-zA-Z0-9%=&._+-]{1,420})?$/i.test(raw)) return raw;
      if (/^(?:account|settings)(?:\/[a-z-]+)?(?:\?ticket=[a-f0-9]+)?$/i.test(raw)) return raw;
      if (/^(?:shop|donate|cart|mapart|elections|wrapped)$/i.test(raw)) return raw;
      return '';
    } catch (_) {
      return '';
    }
  }

  function formatMmSs(totalSec) {
    const s = Math.max(0, Math.floor(totalSec));
    const m = Math.floor(s / 60);
    const r = s % 60;
    return `${String(m).padStart(2, '0')}:${String(r).padStart(2, '0')}`;
  }

  function passwordStrength(pw) {
    const v = String(pw || '');
    if (!v) return { level: 0, text: 'От 10 символов' };
    if (v.length < 10) return { level: 1, text: `Ещё ${10 - v.length} симв.` };
    let score = 1;
    if (v.length >= 12) score++;
    if (/[a-zа-я]/i.test(v) && /\d/.test(v)) score++;
    if (/[^A-Za-z0-9А-Яа-яЁё]/.test(v) || (/[a-z]/.test(v) && /[A-Z]/.test(v) && v.length >= 14)) score++;
    const labels = ['', 'Слабый', 'Нормальный', 'Хороший', 'Надёжный'];
    return { level: Math.min(4, score), text: labels[Math.min(4, score)] };
  }

  function stepsMarkup(activeStep) {
    const items = [
      [1, 'Ник и почта'],
      [2, 'Код из письма'],
      [3, 'Вход в игру'],
    ];
    return `<nav aria-label="Этапы регистрации"><ol class="cm-reg-steps">${items.map(([n, label]) => {
      const done = n < activeStep;
      const cur = n === activeStep;
      return `<li class="${done ? 'is-done' : ''}"${cur ? ' aria-current="step"' : ''}><span class="cm-step-num" aria-hidden="true">${done ? '✓' : n}</span><span>${esc(label)}</span></li>`;
    }).join('')}</ol></nav>`;
  }

  function install() {
    const M = window.CM;
    const Q = window.CMReview;
    if (!M || !Q || !M.renderers || !M.forms || !M.handlers) return false;
    if (window.__CM_REG_FLOW_INSTALLED__) return true;
    window.__CM_REG_FLOW_INSTALLED__ = true;

    // R127 Double-Lock CSRF Protection: pre-sync fresh CSRF token when missing and
    // transparently retry ONCE if a stale anonymous cookie ever triggers HTTP 403 csrf.
    async function syncFreshCsrf() {
      try {
        const res = await fetch('/api/v6/session', {
          credentials: 'same-origin',
          cache: 'no-store',
          headers: { Accept: 'application/json' },
        });
        if (res.ok) {
          const data = await res.json().catch(() => ({}));
          if (data && data.csrf) {
            Q.csrf = data.csrf;
            if (window.CM6) window.CM6.csrf = data.csrf;
            return data.csrf;
          }
        }
      } catch (_) {}
      return Q.csrf || '';
    }

    if (typeof Q.request === 'function' && !Q.request.__cmR127CsrfWrapped) {
      const origRequest = Q.request;
      const wrapped = async function (path, body) {
        if (!Q.csrf) await syncFreshCsrf();
        try {
          return await origRequest(path, body);
        } catch (err) {
          const msg = String(err?.message || '');
          if (err?.code === 'csrf' || /Сеанс изменился|csrf/i.test(msg)) {
            await syncFreshCsrf();
            return await origRequest(path, body);
          }
          throw err;
        }
      };
      wrapped.__cmR127CsrfWrapped = true;
      Q.request = wrapped;
    }

    // Restore persisted Step 2 OTP flow on reload/tab switch
    if (!Q.flow) {
      const saved = loadFlowFromSession();
      if (saved) Q.flow = saved;
    }

    const origAuthRenderer = M.renderers.auth;

    function renderStep2(f) {
      const isReg = f.purpose === 'register';
      const mailProvider = detectWebmail(f.email);
      const heading = isReg ? 'Подтверди почту' : 'Введи код из письма';
      const lead = f.external
        ? 'Введи шестизначный код из письма, чтобы завершить операцию.'
        : `Мы отправили 6-значный код на <strong>${esc(f.email || '')}</strong>. Обычно письмо приходит за пару секунд.`;
      const canResend = !f.external && !!f.body;

      return `<div class="v7-auth-layout v9-auth-layout">
        <aside class="v7-auth-aside"><img src="${M.asset('assets/img/world.webp')}" alt="" decoding="async"></aside>
        <section class="v7-auth-main">
          ${isReg ? stepsMarkup(2) : ''}
          <h1 id="cm-reg-step-heading" tabindex="-1">${heading}</h1>
          <p class="v7-auth-lead">${lead}</p>
          ${isReg && f.mcName ? `<div class="cm-reg-bonus-note"><span>Ник <strong>${esc(f.mcName)}</strong> сразу добавится в белый список после ввода кода, а на баланс зачислится бонус <strong>+50 CM</strong> при первом входе.</span></div>` : ''}
          <form data-form="v7-confirm-code" class="cm-reg-form" novalidate>
            <div class="cm-reg-field">
              <div class="cm-reg-label-row">
                <label for="cm-reg-otp">Код из письма (6 цифр)</label>
                <span class="cm-reg-hint" id="cm-otp-ttl" data-cm-otp-ttl="${Number(f.expiresAt || 0)}">Действует 10 минут</span>
              </div>
              <input id="cm-reg-otp" class="cm-otp-input" name="code" type="text"
                     inputmode="numeric" autocomplete="one-time-code" enterkeyhint="done"
                     maxlength="6" pattern="[0-9]{6}" required autofocus
                     placeholder="000000" aria-describedby="cm-otp-hint" aria-invalid="false">
              <span id="cm-otp-hint" class="cm-reg-hint">Можно скопировать код целиком и вставить сюда — пробелы уберутся сами. Если письма нет, проверьте «Спам».</span>
            </div>
            <div class="form-error" role="alert"></div>
            <button type="submit" class="btn primary wide" id="cm-otp-submit">Подтвердить и продолжить</button>
          </form>
          <div class="cm-otp-actions-row">
            ${mailProvider ? `<a class="btn ghost small" href="${esc(mailProvider.url)}" target="_blank" rel="noopener noreferrer">${esc(mailProvider.label)} ↗</a>` : ''}
            ${canResend ? `<button type="button" class="btn ghost small" data-action="v7-resend" id="cm-resend-btn" data-cm-resend-at="${Number(f.resendAt || 0)}">Отправить код ещё раз</button>` : ''}
            <button type="button" class="btn ghost small" data-action="v7-auth-back">${isReg ? 'Изменить данные' : 'Назад'}</button>
          </div>
        </section>
      </div>`;
    }

    function renderStep1Register() {
      const same = draft.sameNick !== false;
      return `<div class="v7-auth-layout v9-auth-layout">
        <aside class="v7-auth-aside"><img src="${M.asset('assets/img/world.webp')}" alt="" decoding="async"></aside>
        <section class="v7-auth-main">
          ${stepsMarkup(1)}
          <h1 id="cm-reg-step-heading" tabindex="-1">Создать аккаунт</h1>
          <p class="v7-auth-lead">Один аккаунт для сайта, лаунчера и входа в Minecraft. Подтверждение по почте займёт меньше минуты.</p>
          <nav class="v7-auth-tabs" aria-label="Вход или регистрация">
            <a href="#auth/login">Вход</a>
            <a class="active" href="#auth/register" aria-current="page">Регистрация</a>
          </nav>

          <form data-form="v7-register" class="cm-reg-form" id="cm-reg-form" novalidate>
            <div class="cm-reg-field">
              <div class="cm-reg-label-row">
                <label for="cm-reg-mcname">Игровой ник Minecraft</label>
                <span class="cm-reg-hint" id="cm-reg-mcname-hint">3–16 символов: латиница, цифры, _</span>
              </div>
              <input id="cm-reg-mcname" name="mcName" type="text" required
                     minlength="3" maxlength="16" pattern="[A-Za-z0-9_]{3,16}"
                     autocomplete="${same ? 'username' : 'off'}" autocorrect="off" autocapitalize="none" spellcheck="false"
                     enterkeyhint="next" placeholder="Например, Alex_77"
                     value="${esc(draft.mcName)}" aria-describedby="cm-reg-mcname-hint" data-error="cm-reg-mcname-err" aria-invalid="false">
              <span class="cm-reg-status" id="cm-reg-mcname-status" role="status" aria-live="polite"></span>
              <span class="cm-reg-field-err" id="cm-reg-mcname-err">Укажите ник от 3 до 16 символов (латинские буквы, цифры и _).</span>
            </div>

            <label class="cm-reg-same-row">
              <input type="checkbox" id="cm-reg-same-nick" name="sameNick"${same ? ' checked' : ''}>
              <span>Использовать этот же ник как логин на сайте</span>
            </label>

            <div class="cm-reg-field" id="cm-reg-username-wrap"${same ? ' hidden' : ''}>
              <div class="cm-reg-label-row">
                <label for="cm-reg-username">Логин на сайте</label>
                <span class="cm-reg-hint" id="cm-reg-username-hint">3–32 символа: латиница, цифры, _</span>
              </div>
              <input id="cm-reg-username" name="username" type="text"${same ? '' : ' required'}
                     minlength="3" maxlength="32" pattern="[A-Za-z0-9_]{3,32}"
                     autocomplete="username" autocorrect="off" autocapitalize="none" spellcheck="false"
                     enterkeyhint="next" placeholder="Логин для входа на сайт"
                     value="${esc(same ? draft.mcName : draft.username)}" aria-describedby="cm-reg-username-hint" data-error="cm-reg-username-err" aria-invalid="false">
              <span class="cm-reg-status" id="cm-reg-username-status" role="status" aria-live="polite"></span>
              <span class="cm-reg-field-err" id="cm-reg-username-err">Логин: от 3 до 32 символов (латинские буквы, цифры и _).</span>
            </div>

            <div class="cm-reg-field">
              <div class="cm-reg-label-row">
                <label for="cm-reg-email">Электронная почта</label>
                <span class="cm-reg-hint" id="cm-reg-email-hint">Пришлём код подтверждения</span>
              </div>
              <input id="cm-reg-email" name="email" type="email" inputmode="email" required
                     autocomplete="email" autocorrect="off" autocapitalize="none" spellcheck="false"
                     enterkeyhint="next" placeholder="you@example.com"
                     value="${esc(draft.email)}" aria-describedby="cm-reg-email-hint" data-error="cm-reg-email-err" aria-invalid="false">
              <span class="cm-reg-field-err" id="cm-reg-email-err">Введите корректную почту в формате name@domain.ru.</span>
            </div>

            <div class="cm-reg-field field">
              <div class="cm-reg-label-row">
                <label for="cm-reg-password">Пароль от сайта</label>
                <span class="cm-reg-hint" id="cm-reg-pw-hint">Минимум 10 символов · можно вставить</span>
              </div>
              <span class="v7-pass-wrap">
                <input id="cm-reg-password" name="password" type="password" required
                       minlength="10" maxlength="128" autocomplete="new-password" enterkeyhint="done"
                       placeholder="Придумайте надёжный пароль"
                       aria-describedby="cm-reg-pw-hint" data-error="cm-reg-pw-err" aria-invalid="false">
                <button type="button" class="v7-pass-toggle" data-action="v7-pass-toggle" aria-label="Показать пароль" aria-pressed="false">
                  <svg class="icon icon-eye" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" aria-hidden="true"><path d="M2 12s3-8 10-8 10 8 10 8-3 8-10 8-10-8-10-8Z"/><circle cx="12" cy="12" r="3"/></svg>
                </button>
              </span>
              <div class="cm-pw-meter" id="cm-pw-meter" data-level="0" aria-live="polite">
                <div class="cm-pw-bars" aria-hidden="true"><span></span><span></span><span></span><span></span></div>
                <span class="cm-pw-label" id="cm-pw-label">От 10 символов</span>
              </div>
              <em class="v7-caps" data-caps-lock role="status" hidden>Caps Lock включён</em>
              <span class="cm-reg-field-err" id="cm-reg-pw-err">Пароль должен быть не короче 10 символов.</span>
            </div>

            <div class="cm-reg-checks">
              <label class="check-row">
                <input type="checkbox" name="terms" required${draft.terms ? ' checked' : ''}>
                <span>Принимаю <a href="#rules" target="_blank" rel="noopener">правила сервера CopiMine</a></span>
              </label>
              <label class="check-row">
                <input type="checkbox" name="consent" required${draft.consent ? ' checked' : ''}>
                <span>Соглашаюсь на обработку данных по <a href="#privacy" target="_blank" rel="noopener">политике конфиденциальности</a></span>
              </label>
            </div>

            <div class="cm-reg-bonus-note">
              <span>После подтверждения почты ник автоматически попадёт в белый список, а при первом входе на сервер зачислится бонус <strong>+50 CM</strong>.</span>
            </div>

            <div class="form-error" role="alert"></div>
            <button type="submit" class="btn primary wide" id="cm-reg-submit">Получить код на почту →</button>
          </form>

          <p class="v7-auth-bottom">Уже есть аккаунт? <a href="#auth/login">Войти</a></p>
        </section>
      </div>`;
    }

    M.renderers.auth = function (tab) {
      if (Q.flow) {
        setTimeout(wireStep2, 30);
        return renderStep2(Q.flow);
      }
      if (tab === 'register') {
        setTimeout(wireStep1, 30);
        return renderStep1Register();
      }
      return origAuthRenderer(tab);
    };

    async function checkAvailability(field, value) {
      const statusEl = document.getElementById(field === 'mcName' ? 'cm-reg-mcname-status' : 'cm-reg-username-status');
      const inputEl = document.getElementById(field === 'mcName' ? 'cm-reg-mcname' : 'cm-reg-username');
      if (!statusEl || !inputEl) return;
      const v = String(value || '').trim();
      if (!v) {
        statusEl.textContent = '';
        statusEl.className = 'cm-reg-status';
        delete inputEl.dataset.cmOk;
        availState[field] = null;
        return;
      }
      const re = field === 'mcName' ? MC_RE : USER_RE;
      if (!re.test(v)) {
        statusEl.textContent = field === 'mcName'
          ? '✕ Только латиница, цифры и _ (3–16 символов)'
          : '✕ Только латиница, цифры и _ (3–32 символа)';
        statusEl.className = 'cm-reg-status is-err';
        inputEl.setAttribute('aria-invalid', 'true');
        delete inputEl.dataset.cmOk;
        availState[field] = false;
        return;
      }
      statusEl.textContent = 'Проверяем доступность…';
      statusEl.className = 'cm-reg-status is-checking';
      try {
        const qs = new URLSearchParams();
        qs.set(field, v);
        // When unified nick is active, check BOTH username and mcName in one request!
        if (field === 'mcName' && draft.sameNick) qs.set('username', v);
        const res = await fetch('/api/v7/register/availability?' + qs.toString(), {
          credentials: 'same-origin',
          cache: 'no-store',
          headers: { Accept: 'application/json' },
        });
        if (!res.ok) {
          statusEl.textContent = '';
          return;
        }
        const data = await res.json();
        if (inputEl.value.trim() !== v) return; // stale response
        const item = data[field];
        const alsoUser = (field === 'mcName' && draft.sameNick) ? data.username : null;
        if (item && item.available === false) {
          statusEl.textContent = '✕ ' + (item.message || 'Уже занят.');
          statusEl.className = 'cm-reg-status is-err';
          inputEl.setAttribute('aria-invalid', 'true');
          delete inputEl.dataset.cmOk;
          availState[field] = false;
          announcePolite(statusEl.textContent);
        } else if (alsoUser && alsoUser.available === false) {
          statusEl.textContent = '✕ Логин сайта уже занят — снимите галочку ниже, чтобы задать отдельный логин.';
          statusEl.className = 'cm-reg-status is-err';
          inputEl.setAttribute('aria-invalid', 'true');
          delete inputEl.dataset.cmOk;
          availState[field] = false;
          announcePolite(statusEl.textContent);
        } else if (item && item.available === true) {
          statusEl.textContent = field === 'mcName'
            ? (draft.sameNick ? '✓ Ник и логин свободны' : '✓ Ник Minecraft свободен')
            : '✓ Логин свободен';
          statusEl.className = 'cm-reg-status is-ok';
          inputEl.setAttribute('aria-invalid', 'false');
          inputEl.dataset.cmOk = '1';
          availState[field] = true;
        }
      } catch (_) {
        statusEl.textContent = '';
      }
    }

    function syncFieldAria(el, announce) {
      if (!el || !el.matches?.('input')) return;
      const errId = el.dataset.error;
      const errEl = errId ? document.getElementById(errId) : null;
      const invalid = !el.validity.valid;
      el.classList.toggle('user-invalid-fallback', invalid);
      el.classList.toggle('user-valid-fallback', !invalid && !!el.value);
      el.setAttribute('aria-invalid', invalid ? 'true' : 'false');
      if (errEl) errEl.classList.toggle('is-forced', invalid);
      if (errId) {
        const ids = (el.getAttribute('aria-describedby') || '').split(/\s+/).filter(id => id && id !== errId);
        if (invalid) ids.push(errId);
        if (ids.length) el.setAttribute('aria-describedby', ids.join(' '));
        else el.removeAttribute('aria-describedby');
      }
      if (invalid && announce && errEl) announcePolite(errEl.textContent);
    }

    function wireStep1() {
      const form = document.getElementById('cm-reg-form');
      if (!form || form.dataset.cmWired === '1') return;
      form.dataset.cmWired = '1';

      const mcIn = form.querySelector('#cm-reg-mcname');
      const sameChk = form.querySelector('#cm-reg-same-nick');
      const userWrap = form.querySelector('#cm-reg-username-wrap');
      const userIn = form.querySelector('#cm-reg-username');
      const emailIn = form.querySelector('#cm-reg-email');
      const pwIn = form.querySelector('#cm-reg-password');
      const meter = form.querySelector('#cm-pw-meter');
      const meterLbl = form.querySelector('#cm-pw-label');

      const scheduleAvail = (field, val) => {
        clearTimeout(availTimers[field]);
        availTimers[field] = setTimeout(() => checkAvailability(field, val), 420);
      };

      if (mcIn) {
        mcIn.addEventListener('input', () => {
          draft.mcName = mcIn.value.trim();
          if (draft.sameNick && userIn) {
            draft.username = draft.mcName;
            userIn.value = draft.mcName;
          }
          if (mcIn.getAttribute('aria-invalid') === 'true') syncFieldAria(mcIn, false);
          scheduleAvail('mcName', draft.mcName);
        });
        mcIn.addEventListener('blur', () => {
          syncFieldAria(mcIn, true);
          if (mcIn.value.trim()) checkAvailability('mcName', mcIn.value.trim());
        });
      }

      if (sameChk && userWrap && userIn) {
        sameChk.addEventListener('change', () => {
          draft.sameNick = sameChk.checked;
          userWrap.hidden = draft.sameNick;
          if (draft.sameNick) {
            userIn.removeAttribute('required');
            userIn.value = mcIn ? mcIn.value.trim() : '';
            draft.username = userIn.value;
            if (mcIn) mcIn.setAttribute('autocomplete', 'username');
            if (draft.mcName) checkAvailability('mcName', draft.mcName);
          } else {
            userIn.setAttribute('required', '');
            if (mcIn) mcIn.setAttribute('autocomplete', 'off');
            userIn.focus();
          }
        });
      }

      if (userIn) {
        userIn.addEventListener('input', () => {
          draft.username = userIn.value.trim();
          if (userIn.getAttribute('aria-invalid') === 'true') syncFieldAria(userIn, false);
          scheduleAvail('username', draft.username);
        });
        userIn.addEventListener('blur', () => {
          if (!draft.sameNick) {
            syncFieldAria(userIn, true);
            if (userIn.value.trim()) checkAvailability('username', userIn.value.trim());
          }
        });
      }

      if (emailIn) {
        emailIn.addEventListener('input', () => {
          draft.email = emailIn.value.trim();
          if (emailIn.getAttribute('aria-invalid') === 'true') syncFieldAria(emailIn, false);
        });
        emailIn.addEventListener('blur', () => syncFieldAria(emailIn, true));
      }

      if (pwIn && meter && meterLbl) {
        const updatePw = () => {
          const st = passwordStrength(pwIn.value);
          meter.dataset.level = String(st.level);
          meterLbl.textContent = st.text;
          if (pwIn.getAttribute('aria-invalid') === 'true') syncFieldAria(pwIn, false);
        };
        pwIn.addEventListener('input', updatePw);
        pwIn.addEventListener('blur', () => syncFieldAria(pwIn, true));
        updatePw();
      }

      form.querySelectorAll('input[name="terms"], input[name="consent"]').forEach(chk => {
        chk.addEventListener('change', () => { draft[chk.name] = chk.checked; });
      });

      if (draft.mcName) checkAvailability('mcName', draft.mcName);
      if (!draft.sameNick && draft.username) checkAvailability('username', draft.username);
    }

    function wireStep2() {
      const otp = document.getElementById('cm-reg-otp');
      const ttlEl = document.getElementById('cm-otp-ttl');
      const resendBtn = document.getElementById('cm-resend-btn');
      const heading = document.getElementById('cm-reg-step-heading');
      if (heading && document.activeElement !== otp) {
        try { otp?.focus(); } catch (_) {}
      }

      if (otp && otp.dataset.cmWired !== '1') {
        otp.dataset.cmWired = '1';
        autoSubmittingOtp = false;
        const cleanDigits = () => {
          const cleaned = otp.value.replace(/\D+/g, '').slice(0, 6);
          if (otp.value !== cleaned) otp.value = cleaned;
          if (cleaned.length === 6 && !autoSubmittingOtp) {
            autoSubmittingOtp = true;
            const form = otp.closest('form');
            if (form) {
              setTimeout(() => {
                if (otp.value.length === 6) form.requestSubmit();
                setTimeout(() => { autoSubmittingOtp = false; }, 1200);
              }, 120);
            }
          }
        };
        otp.addEventListener('input', cleanDigits);
        otp.addEventListener('paste', ev => {
          const txt = (ev.clipboardData || window.clipboardData)?.getData('text') || '';
          const digits = txt.replace(/\D+/g, '').slice(0, 6);
          if (digits) {
            ev.preventDefault();
            otp.value = digits;
            cleanDigits();
          }
        });
      }

      clearInterval(countdownTimer);
      const tick = () => {
        const nowS = Math.floor(Date.now() / 1000);
        if (ttlEl) {
          const exp = Number(ttlEl.dataset.cmOtpTtl || 0);
          if (exp > 0) {
            const left = exp - nowS;
            ttlEl.textContent = left > 0 ? `Код действует ${formatMmSs(left)}` : 'Срок кода истёк — запросите новый';
          }
        }
        if (resendBtn) {
          const ra = Number(resendBtn.dataset.cmResendAt || 0);
          const wait = ra - nowS;
          if (wait > 0) {
            resendBtn.disabled = true;
            resendBtn.textContent = `Повторно через ${wait} с`;
          } else {
            resendBtn.disabled = false;
            resendBtn.textContent = 'Отправить код ещё раз';
          }
        }
      };
      tick();
      countdownTimer = setInterval(tick, 1000);
    }

    // Override registration submit handler
    M.forms['v7-register'] = async (form, data) => {
      const mcName = String(data.get('mcName') || '').trim();
      const sameNick = form.querySelector('#cm-reg-same-nick')?.checked !== false;
      const username = sameNick ? mcName : String(data.get('username') || '').trim();
      const email = String(data.get('email') || '').trim();
      const password = String(data.get('password') || '');
      const terms = data.has('terms');
      const consent = data.has('consent');

      draft.mcName = mcName;
      draft.username = username;
      draft.sameNick = sameNick;
      draft.email = email;
      draft.terms = terms;
      draft.consent = consent;

      const focusErr = (sel, msg) => {
        const el = form.querySelector(sel);
        if (el) {
          el.setAttribute('aria-invalid', 'true');
          el.focus();
        }
        throw Error(msg);
      };

      if (!MC_RE.test(mcName)) focusErr('#cm-reg-mcname', 'Ник Minecraft: от 3 до 16 латинских букв, цифр или _.');
      if (!USER_RE.test(username)) focusErr('#cm-reg-username', 'Логин сайта: от 3 до 32 латинских букв, цифр или _.');
      if (!email || !email.includes('@')) focusErr('#cm-reg-email', 'Введите корректный адрес электронной почты.');
      if (password.length < 10) focusErr('#cm-reg-password', 'Пароль должен содержать не меньше 10 символов.');
      if (!terms || !consent) focusErr('input[name="terms"]', 'Нужно принять правила сервера и согласие на обработку данных.');

      const btn = form.querySelector('#cm-reg-submit');
      if (btn) { btn.disabled = true; btn.textContent = 'Отправляем код…'; }
      try {
        const payload = { purpose: 'register', terms: true, consent: true, username, mcName, email, password };
        const r = await Q.request('request-code', payload);
        const nowS = Math.floor(Date.now() / 1000);
        Q.flow = {
          ...r,
          purpose: 'register',
          body: { terms: true, consent: true, username, mcName, email, password },
          email: email || r.email || '',
          mcName,
          username,
          resendAt: nowS + Number(r.resendAfter || 45),
        };
        saveFlowToSession(Q.flow);
        M.render();
      } finally {
        if (btn && btn.isConnected) {
          btn.disabled = false;
          btn.textContent = 'Получить код на почту →';
        }
      }
    };

    // Override OTP confirmation handler -> unmissable Step 3 Onboarding!
    M.forms['v7-confirm-code'] = async (form, data) => {
      if (!Q.flow) throw Error('Сессия подтверждения не найдена. Запросите код заново.');
      const code = String(data.get('code') || '').replace(/\D+/g, '').trim();
      if (!/^[0-9]{6}$/.test(code)) {
        const inp = form.querySelector('#cm-reg-otp');
        if (inp) { inp.setAttribute('aria-invalid', 'true'); inp.focus(); }
        throw Error('Введите ровно 6 цифр из письма.');
      }
      const btn = form.querySelector('#cm-otp-submit');
      if (btn) { btn.disabled = true; btn.textContent = 'Проверяем код…'; }
      try {
        const result = await Q.request('confirm-code', { challenge: Q.flow.challenge, code });
        const purpose = Q.flow.purpose;
        clearInterval(countdownTimer);
        clearFlowSession();
        if (result.requiresLogin) {
          Q.flow = null;
          await Q.reload();
          M.closeModal();
          M.navTo('auth/login');
          M.toast(result.message || 'Войдите с новым паролем.');
          return;
        }
        Q.csrf = result.csrf || Q.csrf;
        Q.flow = null;
        await Q.reload();
        Q.hint = false;
        M.closeModal();

        const ret = readAuthReturn(true);
        const g = result.gameReservation;
        if (g && g.ok && g.temporaryPassword && g.whitelisted === true) {
          window.__CM_REG_ONBOARDING__ = {
            mcName: g.mcName,
            temporaryPassword: g.temporaryPassword,
            expiresAt: Number(g.expiresAt || Math.floor(Date.now() / 1000) + 1800),
            nativeSetup: g.nativeSetup !== false,
            welcomeBonus: Number(result.welcomeBonus || 50),
            launcherReturn: /^launcher-link/i.test(ret) ? ret : '',
            createdAt: Date.now(),
          };
          M.toast('Аккаунт создан! Ник добавлен в белый список.');
          M.navTo('account/link');
          return;
        }

        if (purpose === 'link_email') {
          M.navTo('settings/connections');
          M.toast('Почта подтверждена и привязана.');
        } else {
          M.navTo(ret || 'account/link');
          M.toast('Готово. Аккаунт подтверждён.');
          if (g && g.message) M.toast(g.message, true);
        }
      } finally {
        if (btn && btn.isConnected) {
          btn.disabled = false;
          btn.textContent = 'Подтвердить и продолжить';
        }
      }
    };

    M.handlers['v7-auth-back'] = () => {
      clearInterval(countdownTimer);
      clearFlowSession();
      const wasReg = Q.flow?.purpose === 'register';
      Q.flow = null;
      if (wasReg && !/^#auth\/register/.test(location.hash || '')) {
        M.navTo('auth/register');
      } else {
        M.render();
      }
    };

    M.handlers['v7-resend'] = async () => {
      if (!Q.flow || !Q.flow.body) {
        M.toast('Вернитесь на шаг 1 и запросите новый код.', true);
        return;
      }
      const nowS = Math.floor(Date.now() / 1000);
      if (Q.flow.resendAt && nowS < Q.flow.resendAt) return;
      const r = await Q.request('request-code', { purpose: Q.flow.purpose, ...Q.flow.body });
      Q.flow = { ...Q.flow, ...r, resendAt: nowS + Number(r.resendAfter || 45) };
      saveFlowToSession(Q.flow);
      M.toast('Новый код отправлен на почту.');
      wireStep2();
    };

    // If user landed directly on #auth/register before this defer script installed, re-render once!
    if (/^#auth\/register(?:[/?]|$)/.test(location.hash || '') || Q.flow) {
      M.render();
    }
    return true;
  }

  function boot() {
    if (install()) return;
    let tries = 0;
    const t = setInterval(() => {
      if (install() || ++tries > 40) clearInterval(t);
    }, 80);
  }

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', boot, { once: true });
  else boot();
})();
