"""Produce a scoped, reproducible inventory. Distinguish item registration, tool stack and model-only assets."""
from pathlib import Path
import tempfile,io,re,sys,os,csv,json,zipfile,subprocess
jar=Path(sys.argv[1]).resolve();out=Path(sys.argv[2]).resolve()
jdk=Path(os.environ["JAVA_HOME"])/"bin/javap.exe"
def javap(cls):
 return subprocess.check_output([str(jdk),"-J-Dfile.encoding=UTF-8","-J-Dstdout.encoding=UTF-8","-p","-c","-cp",str(jar),cls],encoding="utf-8")
prefix="me.copimine.fabric."
r=javap(prefix+"artifacts.Artifacts").split("public static void registerItems();",1)[1]
ability=re.findall(r"// String (\w+)",javap(prefix+"artifacts.Artifacts$Ability").split("static {};",1)[1])
d=javap(prefix+"artifacts.Artifacts$ArtifactItem").split("appendHoverText(",1)[1].split("public net.minecraft.world.InteractionResult use(",1)[0]
sw={int(k):v for k,v in re.findall(r"(?m)^\s+(\d+): (\d+)\s*$",d.split("default:",1)[0])}
labels=dict(re.findall(r"(?m)^\s*(\d+): ldc(?:_w)?\s+#[^\n]+// String (.+)$",d))
assert len(ability)==len(sw)==34
controls={a:labels[sw[i]].strip() for i,a in enumerate(ability)}
z=zipfile.ZipFile(jar);nested=zipfile.ZipFile(io.BytesIO(z.read(next(n for n in z.namelist() if n.startswith('META-INF/jars/copimine-dungeon-')))))
zs={'copimine':z,'copimine_dungeon_studio':nested};rows=[];found=set()
def resources(ns,model):
 # Check all project-controlled models and textures transitively, allowing referenced vanilla assets as external.
 models=set();textures=set();external=set();bad=set()
 def visit(id):
  if ':' not in id:id='minecraft:'+id
  if id in models:return
  ns2,p=id.split(':',1)
  if ns2=='minecraft':external.add(id);return
  models.add(id);key=f'assets/{ns2}/models/{p}.json'
  if ns2 not in zs or key not in zs[ns2].namelist():bad.add(key);return
  m=json.loads(zs[ns2].read(key))
  if 'parent' in m:visit(m['parent'])
  for v in m.get('textures',{}).values():
   if not isinstance(v,str) or v.startswith('#'):continue
   if ':' not in v:v='minecraft:'+v
   if v.startswith('minecraft:'):external.add(v);continue
   ns3,p3=v.split(':',1);k=f'assets/{ns3}/textures/{p3}.png'
   if ns3 not in zs or k not in zs[ns3].namelist():bad.add(k)
   else:textures.add(v)
 def walk(x):
  if isinstance(x,dict):
   if isinstance(x.get('model'),str):visit(x['model'])
   for v in x.values():walk(v)
  if isinstance(x,list):
   for v in x:walk(v)
 f=f'assets/{ns}/items/{model}.json'
 if f not in zs[ns].namelist():return ('нет item definition','','')
 walk(json.loads(zs[ns].read(f)))
 assert not bad,(model,bad)
 return ('ресурсы найдены',','.join(sorted(models)),','.join(sorted(textures|external)))
def row(id,name,kind,action,detail,source,ns='copimine'):
 found.add((ns,id))
 rows.append([ns+':'+id,name,kind,action,detail,source,*resources(ns,id)])
for block in r.split('// Method register:')[:-1]:
 texts=[x.strip() for x in re.findall(r'// String (.+)',block)]
 id,name,hint=texts[-3:];a=re.findall(r'Artifacts\$Ability\.(\w+):',block)[-1]
 row('artifact_'+id,name,'артефакт',controls[a],hint,'Artifacts.registerItems / ArtifactItem / '+a)
assert len(rows)==43
narc=javap(prefix+'narcotics.NarcoticsModule')
ns=narc.split('java.lang.String nameOf(java.lang.String);',1)[1].split('public static void registerItems',1)[0]
pairs=re.findall(r'// String (.+)',ns);ids=[x.strip() for x in pairs[1:12]];names=[x.strip() for x in pairs[12:24]]
assert len(names)==12
forms={'feta':'порошок','borshevik':'порошок','ashveil':'порошок','girion':'таблетка','sos':'таблетка','chups':'таблетка','soulfire':'таблетка','kola':'флакон','sbp':'флакон','drun':'флакон','voidtear':'флакон','zhuzevo':'брак'}
for id,name in zip(ids+['zhuzevo'],names):
 form=forms[id];act={'порошок':'Удерживать ПКМ, открыть пакет; 22 тика','таблетка':'Удерживать ПКМ, съесть; 26 тиков','флакон':'Удерживать ПКМ, выпить; 32 тика','брак':'Испорченный результат, не отдельный успешный рецепт'}[form]
 row('narcotic_'+id,name,'продукт: '+form,act,'У формы из конкретной партии приоритет над дефолтом','DrugItem.use/finishUsingItem, getUseAnimation, BrewGraph.finalForm')
for args in [
 ('ar_note','АР','предмет валюты','Внести через банковское меню','Передаётся как предмет','EventItems.NOTE, ArNote'),
 ('rift_charge','Заряд Разлома','предмет ивента','Использовать в контексте доставки','Игровые use/useOn, не команда игрока','EventItems.CHARGE, ChargeItem'),
 ('rift_seal','Печать Разлома','предмет награды','Получить по итогам ивента','Выдача награды, отдельная ПКМ-способность не заявлена','EventItems.SEAL, RiftService.deliverPending'),
 ('bank_terminal','Банковский терминал','служебный блок','Установить; взаимодействовать с блоком','Открывает банковский сервис','PlatformBlocks, ServiceBlock'),
 ('election_tribune','Избирательная трибуна','служебный блок','Установить; взаимодействовать с блоком','Открывает выборный сервис','PlatformBlocks, ServiceBlock'),
 ('artifact_shop_counter','Прилавок выдачи','служебный блок','Установить; взаимодействовать с блоком','Вход в выдачу артефактов через интерфейс','PlatformBlocks, ServiceBlock'),
 ('civic_crown','Корона','модель роли на ванильном шлеме','Переключается в меню президента','Не обычный предмет для выдачи','ElectionMenus, CivicRoles.follow/toggle')]:row(*args)
for id,name,express in [('survey_wand','Посох редактора','Выбор границ и открытие редактора'),('survey_flag','Флажок','ПКМ поставить, Shift+ПКМ/ЛКМ снять')]:
 row(id,name,'служебный инструмент на ванильном предмете',express,'Выдача и использование только по правилам строителя','Dungeon Studio: StudioWand/StudioFlag','copimine_dungeon_studio')
for ns,zs1 in zs.items():
 for n in sorted(zs1.namelist()):
  if m:=re.fullmatch('assets/'+ns+r'/items/([^/]+)\.json',n):
   id=m[1]
   if (ns,id) not in found:
    assert id.startswith('kiln_') or id in ('w1_keystone','caldera_meteor'),id
    row(id,id,'сценическая модель','Показывается ивентом','Не самостоятельный выдаваемый предмет','ресурс рендера',ns)
with out.open('w',encoding='utf-8-sig',newline='') as f:
 w=csv.writer(f,delimiter=';');w.writerow(['Идентификатор / модель','Название в R121','Назначение','Как используется','Назначение / подсказка','Проверенное место','Ресурсы','Модели','Текстуры и ванильные ссылки']);w.writerows(rows)
print('catalog rows:',len(rows),'unique:',len(found),'resource checks:',sum(r[6]=='ресурсы найдены' for r in rows))

