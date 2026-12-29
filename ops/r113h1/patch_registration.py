"""Build narrow registration assets from verified live versions without changing other routes."""
from pathlib import Path
import hashlib,sys
def sha(data): return hashlib.sha256(data).hexdigest()
root=Path(sys.argv[1])
def read(name,hexhash):
    data=(root/name).read_bytes()
    if sha(data)!=hexhash: raise SystemExit("base changed: "+name)
    return data.decode("utf-8")
def once(s,was,now):
    if s.count(was)!=1: raise SystemExit("unexpected occurrences for "+was[:50])
    return s.replace(was,now)
js=read("app-bundle.base.js","4f5ce22c75fef26592933559d9679d8a5f3b973c233fc0d5f2430b9f59897549")
old='<label class="check-row"><input type="checkbox" name="terms" required><span>Принимаю <a href="#rules">правила сервера</a></span></label>'
new=old.replace('href="#rules"', 'href="#rules" target="_blank" rel="noopener"')+'\n        <label class="check-row"><input type="checkbox" name="consent" required><span>Соглашаюсь на обработку данных аккаунта по <a href="#privacy" target="_blank" rel="noopener">политике конфиденциальности</a></span></label>'
js=once(js,old,new)
js=once(js,"if (!data.get('terms')) throw Error('Прими правила сервера, чтобы продолжить.');","if (!data.get('terms') || !data.get('consent')) throw Error('Для регистрации нужно принять правила и согласиться на обработку данных.');")
js=once(js,"await startEmailFlow('register', {","await startEmailFlow('register', {\n      terms: data.has('terms'), consent: data.has('consent'),")
# Fallback form already has a separate affirmative checkbox explicitly covering both terms and processing.
js=once(js,"await beginCode('register',{username:","await beginCode('register',{terms:d.has('terms'),consent:d.has('terms'),username:")
js=once(js,"const r=await fetch('/api/v7/'+path,opts);const result=await r.json();","const r=await fetch('/api/v7/'+path,opts);if(!(r.headers.get('content-type')||'').includes('application/json'))throw Error(r.status===429?'Слишком много попыток. Попробуй позже.':'Сервис временно недоступен. Повтори попытку позже.');const result=await r.json();")
js=once(js,"Укажи логин, почту и пароль. На почту придёт 6-значный код подтверждения (+50 CM бонус).","Шаг 1 из 2. Укажи свою почту. Для регистрации нужен шестизначный код из письма. Аккаунт появится после подтверждения.")
js=once(js,'<label class="field">Электронная почта<input name="email"', '<label class="field">Электронная почта (обязательно)<input name="email"')
js=once(js,"<button type=\"submit\" class=\"btn primary wide\">${title}${icon('arrow-right')}</button>\n      </form>`;\n    } else if (resetting)", "<button type=\"submit\" class=\"btn primary wide\">Получить код на почту${icon('arrow-right')}</button>\n      </form>`;\n    } else if (resetting)")
js=once(js,"<h1>Проверь почту</h1><p class=\"v7-auth-lead\">Код отправлен на <strong>${E(f.email || '')}</strong>", "<h1>${f.purpose === 'register' ? 'Шаг 2 из 2. Подтверди почту' : 'Проверь почту'}</h1><p class=\"v7-auth-lead\">Введи шестизначный код из письма для <strong>${E(f.email || '')}</strong>")
js=once(js,"if(!r.ok)throw Error(result.error?.message||result.message||'Не удалось выполнить запрос.');", "if(!r.ok)throw Error(result.error?.code==='mail_not_configured'?'Сейчас мы не можем отправить код на почту. Попробуй позже.':result.error?.message||result.message||'Не удалось выполнить запрос.');")
entry = """
  function resumeEmailFromLink() {
    const match = /^#\\/?confirm\\?([^#]+)$/.exec(location.hash);
    if (!match) return;
    const id = new URLSearchParams(match[1]).get('challenge') || '';
    if (!/^[0-9a-f]{32}$/.test(id)) return;
    Q.flow = { challenge: id, purpose: 'email_link', external: true };
    history.replaceState(null, '', '#auth/login');
    queueMicrotask(() => M.render());
  }
  window.addEventListener('hashchange', resumeEmailFromLink);
  resumeEmailFromLink();
"""
js=once(js,"  R.inbox = () => R.auth('login');",entry+"  R.inbox = () => R.auth('login');")
js=once(js,"Введи шестизначный код из письма для <strong>${E(f.email || '')}</strong>", "${f.external ? 'Введи шестизначный код из полученного письма.' : `Введи шестизначный код из письма для <strong>${E(f.email || '')}</strong>`}")
js=once(js,"${M.btn('Назад', 'v7-auth-back', 'arrow-left', 'ghost small')}${M.btn('Отправить ещё раз', 'v7-resend', 'refresh', 'ghost small')}", "${M.btn('Назад', 'v7-auth-back', 'arrow-left', 'ghost small')}${f.external ? '' : M.btn('Отправить ещё раз', 'v7-resend', 'refresh', 'ghost small')}")
asset=js.encode(); file="app-bundle.register-"+sha(asset)[:12]+".js"; (root/file).write_bytes(asset)
idx=read("index.base.html","5f5268c17243ab2731c7f8bac8720aec6a5fa479382cc5ed3d6b52815e211d6a")
(root/"index.fixed.html").write_bytes(once(idx,"app-bundle.js?v=clean20261229a",file).encode())
ng=read("nginx.base.conf","d7cc2f969f49dceb99bdef7c3d678d0eeb98c3477b3ebe741bc5e9133404e918")
(root/"nginx.fixed.conf").write_bytes(once(ng,"v7/(login|logout)$","v7/(login|logout|request-code|confirm-code)$").encode())
print(file)
