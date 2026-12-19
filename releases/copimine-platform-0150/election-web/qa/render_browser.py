"""Actual layout/interaction on the loopback Fabric double; never visits production."""
from pathlib import Path
from os import environ
from playwright.sync_api import sync_playwright,expect
from site_fixture import ORIGIN

out=Path(__file__).parent/'screens'
out.mkdir(exist_ok=True)
with sync_playwright() as pw:
    chrome=pw.chromium.launch(executable_path=environ.get('ELECTION_TEST_CHROMIUM'),headless=True,args=['--no-sandbox'])
    for width,height,name in [(1440,1080,'desktop'),(390,844,'mobile'),(360,780,'narrow')]:
        ctx=chrome.new_context(viewport=dict(width=width,height=height),device_scale_factor=1)
        p=ctx.new_page()
        bad=[]
        p.on('pageerror',lambda e:bad.append(str(e)))
        p.on('console',lambda m:bad.append(m.text) if m.type=='error' else None)
        def width_check():
            document=p.evaluate('({client: document.documentElement.clientWidth, full:document.documentElement.scrollWidth})')
            assert document['client']==document['full'],(name,p.url,document)
        ctx.request.get(ORIGIN+'/__fixture_login',max_redirects=0)
        ctx.clear_cookies()
        assert p.goto(ORIGIN+'/elections',wait_until='networkidle').status==200
        expect(p.get_by_role('heading',name='Выборы',exact=True)).to_be_visible()
        expect(p.get_by_role('heading',name='Итог на проверке')).to_be_visible()
        p.get_by_text('Результат утверждён',exact=True).click()
        expect(p.locator('.electoral-totals dt').filter(has_text='Stonewarden')).to_be_hidden()
        p.get_by_text('Результат утверждён',exact=True).click()
        expect(p.locator('.electoral-totals dt').filter(has_text='Stonewarden')).to_be_visible()
        width_check()
        if name!='narrow':p.screenshot(path=out/f'{name}-public.png',full_page=True)
        assert p.goto(ORIGIN+'/__fixture_login',wait_until='networkidle').status==200
        expect(p.get_by_role('heading',name='Управление выборами')).to_be_visible()
        expect(p.locator('.electoral-audit-reason').first).to_contain_text('Проверена явка.')
        summary=p.locator('summary').get_by_text('Подтвердить итог',exact=True)
        summary.click()
        form=p.locator('details[open] form').first
        form.get_by_label('Причина').fill('Сверка результатов в локальном тесте.')
        form.get_by_label('Подтверждаю это решение').check()
        width_check()
        if name!='narrow':p.screenshot(path=out/f'{name}-admin.png',full_page=True)
        form.get_by_role('button',name='Подтвердить итог').click()
        expect(p.get_by_role('status').get_by_text('Игровой сервер подтвердил изменение.',exact=False)).to_be_visible()
        width_check()
        assert p.url.endswith('/admin/elections?receipt=33') and not bad,(p.url,bad)
        print(f'ELECTION_BROWSER_PASS {name} {width}x{height} public, journal, disclosure, confirmation, receipt, no horizontal overflow, no console errors')
        ctx.close()
    chrome.close()
