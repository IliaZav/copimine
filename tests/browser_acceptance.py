#!/usr/bin/env python3
"""Real Chromium against local Uvicorn/PG. Fixtures are not production data."""
import os
from pathlib import Path
from playwright.sync_api import sync_playwright
import pyotp
import native_web_smoke as fixture

def visual(origin,dsn,secret,cfg,sink,native):
    out=Path(os.environ['CPM_BROWSER_OUTPUT_DIR']).resolve()
    out.mkdir(parents=True,exist_ok=True)
    operator='StoneKeeper'
    player='MireWalker'
    factor=fixture.seed(dsn,secret,operator,'admin',fixture.B)
    fixture.seed(dsn,secret,player,'player',fixture.A,mfa=False)
    browser_path=os.environ.get('CHROMIUM_PATH')
    errors=[]
    with sync_playwright() as pw:
        browser=pw.chromium.launch(executable_path=browser_path or None,headless=True,args=['--disable-dev-shm-usage'])
        desktop=browser.new_context(viewport={'width':1440,'height':1000},color_scheme='dark',locale='ru-RU')
        mobile=browser.new_context(viewport={'width':390,'height':844},device_scale_factor=1,is_mobile=True,has_touch=True,color_scheme='dark',locale='ru-RU')
        ops=browser.new_context(viewport={'width':1440,'height':1000},color_scheme='dark',locale='ru-RU')
        def page(c):
            p=c.new_page();p.on('pageerror',lambda e:errors.append(str(e)))
            p.on('console',lambda m:errors.append(m.text) if m.type=='error' and 'Failed to load resource' not in m.text else None)
            return p
        d,m,a=page(desktop),page(mobile),page(ops)
        health=d.request.get(origin+'/api/health');assert health.ok and health.json()=={'ok':True,'status':'ok','storage':'postgresql','production':False,'edition':'black','version':'9.0.1'}
        def visit(p,path,cap=None):
            r=p.goto(origin+path,wait_until='networkidle');assert r.status==200,(path,r.status)
            assert p.evaluate('(width) => document.documentElement.scrollWidth <= width+1',p.viewport_size['width']),(path,'overflow',p.viewport_size)
            assert p.evaluate('getComputedStyle(document.body).backgroundColor')=='rgb(16, 18, 16)',path
            if cap:p.screenshot(path=str(out/cap),full_page=True,animations='disabled')
        visit(d,'/','01-desktop-home.png');visit(m,'/','02-mobile-home.png')
        for p in (d,m):
            assert p.get_by_role('heading',name='Свой город. Общий Разлом.').is_visible()
            assert p.locator('.hero-art').evaluate('el => el.complete && el.naturalWidth===1006')
            assert p.locator('a[href="/play"]').first.is_visible()
        visit(m,'/register','03-mobile-registration.png')
        for path in ('/map','/play','/rules','/privacy','/shop','/status'):visit(d,path)
        def login(p,user,code=''):
            visit(p,'/login')
            p.get_by_label('Логин или почта').fill(user)
            p.get_by_label('Пароль',exact=True).fill(fixture.LOGIN)
            if code:
                p.get_by_text('Код второго фактора',exact=True).click()
                p.get_by_label('Код приложения или резервный код').fill(code)
            p.get_by_role('button',name='Войти').click()
            p.wait_for_url(origin+'/account')
        login(d,player)
        visit(d,'/account/bank','04-player-bank.png')
        visit(d,'/account/skin','05-player-skin.png')
        d.locator('[data-skin-file]').set_input_files({'name':'test.png','mimeType':'image/png','buffer':fixture.png()})
        d.locator('[data-skin-preview]').wait_for(state='visible')
        assert d.locator('[data-skin-current]').is_hidden()
        d.get_by_role('button',name='Сохранить в Minecraft').click()
        d.wait_for_url('**/account/skin?done=skin-saved')
        d.locator('img[src="/account/skin/image"]').wait_for(state='visible')
        assert d.locator('img[src="/account/skin/image"]').evaluate('el => el.naturalWidth===96')
        login(a,operator,pyotp.TOTP(factor).now())
        visit(a,'/admin','06-operator-live.png')
        visit(a,'/admin?view=accounts')
        a.get_by_label('Логин или игровой ник').fill(player)
        a.get_by_role('button',name='Найти').click()
        a.wait_for_url('**/admin?view=accounts&q='+player)
        assert a.get_by_role('row').count()==2
        a.screenshot(path=str(out/'09-operator-web-accounts.png'),full_page=True,animations='disabled')
        a.get_by_text('Закрыть доступ',exact=True).click()
        a.get_by_label('Причина',exact=True).fill('Проверка изолированного веб-доступа')
        a.get_by_role('button',name='Подтвердить блокировку').click()
        a.wait_for_url('**/admin?view=accounts&done=web-block')
        d.goto(origin+'/account')
        assert d.url==origin+'/login'
        row=a.get_by_role('row').filter(has_text=player)
        row.get_by_text('Открыть доступ',exact=True).click()
        row.get_by_label('Причина',exact=True).fill('Возврат изолированного веб-доступа')
        row.get_by_role('button',name='Подтвердить открытие').click()
        a.wait_for_url('**/admin?view=accounts&done=web-block')
        d.goto(origin+'/account')
        assert d.url==origin+'/login'
        login(d,player)
        visit(a,'/admin')

        query=a.locator('[data-player-filter]')
        query.fill('smokeplayer')
        assert a.locator('[data-roster] tr:visible').count()==1
        query.fill('does-not-exist')
        assert a.get_by_text('Не найдено',exact=True).is_visible()
        query.fill('')
        visit(a,'/admin/player/'+fixture.A,'07-operator-player.png')
        assert a.get_by_role('heading',name='Инвентарь').is_visible()
        visit(a,'/admin')
        native.mode='offline'
        a.locator('[data-status-word]').get_by_text('Нет ответа',exact=True).wait_for(timeout=8300)
        assert a.locator('[data-players]').inner_text()=='—' and a.locator('[data-tps]').inner_text()=='—'
        assert a.locator('[data-roster] [data-player]').count()==0
        a.screenshot(path=str(out/'08-operator-offline.png'),full_page=True,animations='disabled')
        native.mode='online'
        a.locator('[data-status-word]').get_by_text('Сервер в сети',exact=True).wait_for(timeout=8300)
        assert a.locator('[data-roster] [data-player]').count()==3
        mob_player=browser.new_context(viewport={'width':390,'height':844},has_touch=True,is_mobile=True,storage_state=desktop.storage_state(),color_scheme='dark')
        mob_admin=browser.new_context(viewport={'width':390,'height':844},has_touch=True,is_mobile=True,storage_state=ops.storage_state(),color_scheme='dark')
        visit(page(mob_player),'/account/bank','10-mobile-bank.png')
        small_admin=page(mob_admin)
        visit(small_admin,'/admin','11-mobile-admin.png')
        assert small_admin.locator('[data-roster] [data-player]').count()==3
        visit(small_admin,'/admin?view=accounts','12-mobile-admin-accounts.png')
        assert small_admin.get_by_text('Закрыть доступ',exact=True).is_visible()

        assert not errors,errors
        print('BROWSER_VISUAL_PASS chromium='+browser.version+' desktop=1440 mobile=390 mobile_bank_and_admin=true routes=true authenticated=true web_block_and_revoked_session=true png_upload_preview=true live_offline_recovery=true no_page_errors=true',flush=True)
        browser.close()
if __name__=='__main__':
    fixture.tests=visual
    fixture.main()
