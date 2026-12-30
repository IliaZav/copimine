"""Make an offline reader from real textures. No impersonation of an in-game screenshot."""
from pathlib import Path
import zipfile,io,csv,base64,html,sys
src=Path(__file__).parent;jar=Path(sys.argv[1]);out=Path(sys.argv[2])
z=zipfile.ZipFile(jar);n=zipfile.ZipFile(io.BytesIO(z.read(next(a for a in z.namelist() if a.startswith("META-INF/jars/copimine-dungeon-")))))
packs={"copimine":z,"copimine_dungeon_studio":n};parts=[]
data=Path(sys.argv[3]) if len(sys.argv)>3 else src/"items-ru.csv"
for row in csv.DictReader(data.open(encoding="utf-8-sig"),delimiter=";"):
 id,name,cat,how,what,proof,resources,models,tex=row.values();tiles=[]
 for ref in tex.split(','):
  if ':' not in ref:continue
  ns,p=ref.split(':',1)
  if ns not in packs:continue
  file=f"assets/{ns}/textures/{p}.png"
  if file not in packs[ns].namelist():continue
  data=packs[ns].read(file)
  if len(data)>100000:continue
  b64=base64.b64encode(data).decode('ascii');title=html.escape(ref,quote=True)
  tiles.append(f'<span class="tile" role="img" aria-label="{title}" title="{title}" style="background-image:url(data:image/png;base64,{b64})"></span>')
  if len(tiles)==3:break
 if not tiles:tiles=['<span class="van">Ванильный ресурс</span>']
 attr=html.escape(cat,quote=True);h=html.escape
 parts.append(f'<article data-type="{attr}"><small>{h(cat)}</small><div class="tilebox">{"".join(tiles)}</div><h2>{h(name)}</h2><p>{h(how)}</p><details><summary>Подробнее</summary><p>{h(what)}.</p><code>{h(id)}</code><p class="proof">{h(proof)}</p></details></article>')
page="""<!doctype html><html lang="ru"><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1"><meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src data:"><title>CopiMine R121 · Каталог предметов</title><style>*{box-sizing:border-box}body{margin:0 auto;padding:32px 18px;max-width:1280px;background:#141719;color:#e6e5db;font:16px/1.45 system-ui,sans-serif}h1{font-size:clamp(28px,5vw,50px);margin:0}header p{max-width:80ch;color:#b9c3bc}nav{display:flex;flex-wrap:wrap;gap:8px;align-items:center;margin:15px 0 25px}input,select{font:inherit;background:#262b2c;border:1px solid #57605b;border-radius:4px;padding:.65rem;color:inherit}input{flex:1;min-width:160px}#grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(min(100%,240px),1fr));gap:10px}article{padding:14px;background:#202529;border-top:2px solid #738b78;border-radius:3px}article[hidden]{display:none}h2{font-size:18px;margin:6px 0}article p{margin:5px 0;color:#d0d5cf}small,.proof{color:#a7bcad;text-transform:none;font-size:13px}.tilebox{display:flex;gap:5px;align-items:center;height:60px;margin-top:8px}.tile{width:53px;height:53px;display:inline-block;background-repeat:no-repeat;background-size:100% auto;image-rendering:pixelated}.van{font-size:12px;color:#a6aaa5}.proof,code{overflow-wrap:anywhere}code{font-size:12px;color:#d1b695}summary{cursor:pointer;color:#a5c4ad}b{color:#d7c8a9}</style><header><small>CopiMine / проверка R121 / 30.12.2026</small><h1>Предметы и модели</h1><p>61 зарегистрированный предмет, 2 инструмента строителя на ванильных предметах, корона роли и 10 моделей для сцен. Показаны исходные текстуры из JAR, а не кадры игры. Для многослойной модели показаны до трёх текстур. Прозрачность, свет, положение в руке и анимацию оценивают отдельно в Minecraft.</p><p><b>Названия как в исходном R121.</b> В кандидате восемь служебных названий на обрывках заменены русскими названиями продуктов. Идентификаторы и поведение не менялись.</p></header><nav><input id="q" aria-label="Поиск" placeholder="Поиск по названию, действию или ID"><select id="f" aria-label="Тип"><option value="">Все виды</option></select><output id="count"></output></nav><div id="grid">"""
js="""</div><script>const cards=[...document.querySelectorAll('article')],q=document.querySelector('#q'),f=document.querySelector('#f'),count=document.querySelector('#count');[...new Set(cards.map(c=>c.dataset.type))].forEach(t=>f.add(new Option(t,t)));function run(){const s=q.value.toLocaleLowerCase().trim();let n=0;cards.forEach(c=>{c.hidden=!!((f.value&&f.value!==c.dataset.type)||(!c.textContent.toLocaleLowerCase().includes(s)));if(!c.hidden)n++});count.textContent=n+' / '+cards.length}q.addEventListener('input',run);f.addEventListener('change',run);run();</script></html>"""
if len(sys.argv)>3:
 page=page.replace("Названия как в исходном R121.","Тестовый кандидат. На прод не установлен.").replace("В кандидате восемь служебных названий на обрывках заменены русскими названиями продуктов. Идентификаторы и поведение не менялись.","Печать ангела даёт творческий полёт на 15 секунд. У косы отдельные броски на ОЗ и АР. Названия обрывков даны по-русски. Исторические ID не менялись.")
out.write_text(page+''.join(parts)+js,encoding='utf8')
print("offline item reader",len(parts),out.stat().st_size)

