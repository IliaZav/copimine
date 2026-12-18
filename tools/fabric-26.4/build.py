"""Run with Python 3 and JDK 25 on PATH. No server, client or world is started."""
from pathlib import Path
from gate_assets import rune_gate
from hashlib import sha256, sha1
import json, os, re, shutil, subprocess, sys, tempfile, zipfile

src = Path(__file__).resolve().parent
repo = src.parents[1]
work = repo/'build/fabric-26.4'
work.mkdir(parents=True,exist_ok=True)
os.chdir(work)

def jdk_tool(name):
    exe=name+('.exe' if os.name=='nt' else '')
    home=os.environ.get('JAVA_HOME')
    result=str(Path(home)/'bin'/exe) if home else shutil.which(exe)
    if not result or not Path(result).is_file():
        raise SystemExit(f'JDK 25 with {exe} is required; set JAVA_HOME or PATH')
    return result

java,javac=jdk_tool('java'),jdk_tool('javac')

def require(file, digest):
    data = Path(file).read_bytes()
    if (sha1 if len(digest)==40 else sha256)(data).hexdigest()!=digest:
        raise ValueError(file)

def fetch(file,url,digest):
    if Path(file).is_file():
        try:
            require(file,digest)
            return
        except ValueError:
            pass  # interrupted or corrupt cache; replace only after verification
    with tempfile.TemporaryDirectory(dir=work) as cache_temp:
        downloaded=Path(cache_temp)/Path(file).name
        subprocess.run(['curl','-fsSL','--retry','2',url,'-o',str(downloaded)],check=True)
        require(downloaded,digest)
        downloaded.replace(file)

maven='https://maven.fabricmc.net/net/fabricmc/'
api='fabric-api-0.169.4+26.4.jar'
fetch(api,maven+'fabric-api/fabric-api/0.169.4+26.4/'+api,'789eaeb483dc47eb26946550e3df675c44051d92f7c5d1658a585e9c5fcc29a7')
voicechat='voicechat-fabric-2.6.28+26.4.jar'
fetch(voicechat,'https://cdn.modrinth.com/data/9eGKb6K1/versions/jIagR3Ed/voicechat-fabric-2.6.28%2B26.4.jar',
      '544df9062b39cb77524712b53a39a6bf7e17f30991c8fd090c1e0758b52abda7')
driver='postgresql-42.7.5.jar'
fetch(driver,'https://repo1.maven.org/maven2/org/postgresql/postgresql/42.7.5/postgresql-42.7.5.jar',
      '69020b3bd20984543e817393f2e6c01a890ef2e37a77dd11d6d8508181d079ab')
authlibs={}
for name,url,digest in [
        ('jbcrypt-0.4.jar','https://repo1.maven.org/maven2/org/mindrot/jbcrypt/0.4/jbcrypt-0.4.jar',
         'e183f6f59404fc1e12073cfea4ace7ea103c900463cd21fb609a7c617ecdf624'),
        ('sqlite-jdbc-3.46.1.0.jar','https://repo1.maven.org/maven2/org/xerial/sqlite-jdbc/3.46.1.0/sqlite-jdbc-3.46.1.0.jar',
         '6dc7464e3803648d3ff18a7359bab6adf079fcd8495b18991f6f5edcb8ac6e3b')]:
    fetch(name,url,digest)
    authlibs[name]=name
installer='fabric-installer-1.1.2.jar'
fetch(installer,maven+'fabric-installer/1.1.2/'+installer,'61e035bf7bf70153e127440ce34de47c9036f0a2d0c65d1529454bd35ceefe4f')
if not Path('fabric-server-launch.jar').exists():
    subprocess.run([java,'-jar',installer,'server','-mcversion','26.4','-loader','0.20.1'],check=True)
for kind,digest in [('server','61082a6d523bb729ae1e775a0c3c74bdee576c27'),('client','4c2bf9e253762186ec9d85a4583ace96caa2a82e')]:
    fetch(kind+'.jar',f'https://piston-data.mojang.com/v1/objects/{digest}/{kind}.jar',digest)
with tempfile.TemporaryDirectory(dir=work) as tmp:
    root=Path(tmp)
    for jar in ['server.jar',api]:
        with zipfile.ZipFile(jar) as z:
            for n in z.namelist():
                if n.startswith('META-INF/') and n.endswith('.jar'): z.extract(n,root)
    cp=os.pathsep.join(map(str,[*root.rglob('*.jar'),*Path('libraries').rglob('*.jar'),'client.jar',voicechat]))
    classes=root/'out'
    client=repo/'tools/minecraft-26.3/client/src/main'
    shared=[client/'java/me/copimine/client'/(n+'.java') for n in
            'RiftRamArmorGeometry RiftRamArmorAnimationPolicy UserEndBossModelData ChameleonGuardianGeometry UserEndBossAnimationPlayer BedrockAssetValidator EndRiftBossWorldScalePolicy'.split()]
    shared.append(repo/'copimine-world-core/src/me/copimine/worldcore/api/WorldAccessResult.java')
    shared.extend([repo/'tools/minecraft-26.3/protocol/src/main/java/me/copimine/protocol/BossAnimationPlayback.java',
        repo/'copimine-artifacts/src/me/copimine/artifacts/BerserkerHeartPolicy.java',
        repo/'copimine-artifacts/src/me/copimine/artifacts/NightCloakPolicy.java',
        repo/'copimine-narcotics/src/me/copimine/visualruntime/VisualSessionCompletionPolicy.java',
        repo/'copimine-dungeon/src/me/copimine/dungeon/domain/PhysicalGatePolicy.java'])
    domain=repo/'copimine-end-event/src/me/copimine/endevent/domain'
    # The whole approved event rule set is pure Java. It is compiled into the
    # mod so the Fabric runtime executes exactly the same arithmetic that the
    # Paper release and its 2,900-test suite accepted. Only three pure runtime
    # value types are needed by those rules.
    domain_files=sorted(domain.rglob('*.java'))+[
        repo/'copimine-end-event/src/me/copimine/endevent/runtime/RealitySplitEchoDuelState.java',
        repo/'copimine-end-event/src/me/copimine/endevent/runtime/RealitySplitTrialController.java',
        repo/'copimine-end-event/src/me/copimine/endevent/runtime/RealitySplitChamberController.java']
    dungeon_domain=sorted((repo/'copimine-dungeon/src/me/copimine/dungeon/domain').rglob('*.java'))
    def argfile(name,args):
        file=work/name
        file.write_text('\n'.join('"'+str(a).replace('\\','/')+'"' for a in args),encoding='utf-8')
        return '@'+name
    compile_args=['--release','25','-sourcepath',repo/'copimine-dungeon/src','-proc:none','-encoding','UTF-8','-cp',cp,'-d',classes,
                  *domain_files,*dungeon_domain,*shared,*sorted((src/'src').rglob('*.java'))]
    subprocess.run([javac,argfile('javac.args',compile_args)],check=True)
    release=work/'CopiMine-26.4-preview.jar'
    out=root/release.name  # never leave an unverified jar at the release path
    with zipfile.ZipFile(out,'w') as z:
        def add(name,path):
            data=path if isinstance(path,(bytes,bytearray)) else path.read_bytes()
            z.writestr(zipfile.ZipInfo(name),data,compress_type=zipfile.ZIP_DEFLATED)
        rune_gate(z)
        for axis in ['ns','ew']:
            add('assets/copimine/blockstates/rift_'+axis+'.json',
                json.dumps({'variants':{'':{'model':'minecraft:block/nether_portal_'+axis}}}).encode())
        add('fabric.mod.json',src/'fabric.mod.json')
        for side in ['client','server']:
            name=f'copimine.{side}.mixins.json'
            add(name,src/name)
        add('META-INF/copimine-libs/postgresql.jar',Path(driver))
        for name in authlibs:
            add('META-INF/copimine-libs/'+name,Path(name))
        add('assets/copimine/sounds.json',repo/'resourcepacks/src/assets/copimine/sounds.json')
        soundroot=repo/'resourcepacks/src/assets/copimine/sounds'
        for f in sorted(soundroot.rglob('*.ogg')):
            add('assets/copimine/sounds/'+f.relative_to(soundroot).as_posix(),f)
        add('META-INF/jars/'+api,Path(api))
        add('assets/copimine/textures/ram_fault.png',repo/'tools/minecraft-26.3/client/src/main/resources/assets/copimineclient/textures/entity/ram_fault.png')
        assets=Path('assets/copimineclient')
        original=repo/'CopiMineClient/src/main/resources'
        for f in sorted((original/assets/'models/entity/end_rift_guardian').rglob('*.json')):
            add(f.relative_to(original).as_posix(),f)
        eyes='assets/copimine/textures/entity/end_event_echo_eyes.png'
        add(eyes,original/eyes)
        atlas=assets/'textures/entity/end_rift_user_boss.png'
        import hashlib
        if hashlib.sha256((original/atlas).read_bytes()).hexdigest()!='f298ed322335c5439c19dddb8014aa0960b83f3fb27d692580a75e051516c45d':
            raise ValueError('Guardian artist atlas mismatch')
        add(atlas.as_posix(),original/atlas)
        # Reuse the creator's matching UV atlas, rather than a postprocess tint.
        for stage in range(1,6):
            damage_atlas=atlas.with_name(f'end_rift_user_boss_stage{stage}.png')
            add(damage_atlas.as_posix(),original/damage_atlas)
        for name in (['end_rift_ram_siege']
                +['end_rift_enderman','end_rift_skeleton','end_rift_spider',
                  'end_rift_wave7_warden','end_rift_wave7_marksman','end_rift_wave7_archmage',
                  'end_rift_spire_harbinger','end_rift_user_enderman','end_rift_user_enderman_scream',
                  'end_rift_elite','end_rift_elite_skeleton','end_rift_elite_spider',
                  'end_event_ritual_membrane','end_event_ritual_shell','end_rift_tentacle_hd',
                  'end_event_rift_obelisk_full','end_event_rift_obelisk_damaged',
                  'end_event_rift_obelisk_critical','end_event_rift_fireball',
                  'dungeon_arena_warden']):
            rel=assets/'textures/entity'/(name+'.png')
            source=(client/'resources'/rel) if (client/'resources'/rel).exists() else (original/rel)
            if not source.exists(): raise FileNotFoundError(rel)
            add(rel.as_posix(),source)
        from siege_art import siege_assets
        siege_textures=siege_assets(client/'resources',original)
        for name,data in siege_textures.items(): add(name,data)
        portrait=original/'assets/copimineclient/textures/gui/end_rift_guardian_head_portrait.png'
        add('assets/copimineclient/textures/entity/end_rift_guardian_head_portrait.png',portrait)
        from spell_materials import atlas as spell_materials,siege_atlas
        add('assets/copimine/textures/effect/spell_materials.png',spell_materials())
        add('assets/copimine/textures/effect/siege_spell_materials.png',siege_atlas())
        munition_atlas='assets/copimine/textures/effect/siege_munitions.png'
        add(munition_atlas,repo/'resourcepacks/src'/munition_atlas)
        add('assets/copimine/textures/gui/ram_hud.png',src/'assets/ram_hud.png')
        from rift_art import material
        from trip_art import skin as trip_skin
        for name in ['heart','heart_lit','seal','seal_lit']:
            add('assets/copimineclient/textures/entity/'+name+'.png',material(name))
        for name in ['rainbow','soul','void','ash']:
            add('assets/copimineclient/textures/entity/trip_'+name+'.png',trip_skin(name))

        service_blocks={
            'bank_terminal':'minecraft:block/gold_block',
            'election_tribune':'minecraft:block/dark_oak_planks',
            }
        for name,texture in service_blocks.items():
            add('assets/copimine/blockstates/'+name+'.json',
                json.dumps({'variants':{'':{'model':'copimine:block/'+name}}}).encode())
            add('assets/copimine/models/block/'+name+'.json',
                json.dumps({'parent':'minecraft:block/cube_all','textures':{'all':texture}}).encode())
            add('assets/copimine/models/item/'+name+'.json',
                json.dumps({'parent':'copimine:block/'+name}).encode())
        recipes={
            'bank_terminal':{
                'type':'minecraft:crafting_shaped','category':'misc',
                'pattern':['IGI','GDG','III'],
                'key':{'I':'minecraft:iron_ingot','G':'minecraft:gold_ingot',
                       'D':'minecraft:diamond'},
                'result':{'id':'copimine:bank_terminal','count':1}},
            'election_tribune':{
                'type':'minecraft:crafting_shaped','category':'misc',
                'pattern':['PPP','PBP','PAP'],
                'key':{'P':'minecraft:dark_oak_planks','B':'minecraft:book',
                       'A':'minecraft:gold_ingot'},
                'result':{'id':'copimine:election_tribune','count':1}},
            }
        for name,recipe in recipes.items():
            add('data/copimine/recipe/'+name+'.json',json.dumps(recipe).encode())
        for name,kind in [('rift_charge','heart_lit'),('rift_seal','seal')]:
            add('assets/copimine/textures/item/'+name+'.png',material(kind,64))
            model={'parent':'minecraft:item/generated','textures':{'layer0':'copimine:item/'+name}}
            add('assets/copimine/models/item/'+name+'.json',json.dumps(model).encode())
        add('assets/copimine/models/item/ar_note.json',b'{"parent":"minecraft:block/diamond_ore"}')
        from artifact_style import EQUIPMENT, HANDHELD, SCULPTURES, equipment_overlay, icon as artifact_icon
        artifact_names={key:key for key in ['berserker_heart','night_cloak','angel_seal',
            'eternal_totem','signal_bell','miner_pickaxe','lost_compass']}
        catalog=json.loads((repo/'resourcepacks/item_texture_sources.json').read_text(encoding='utf8'))
        for row in catalog['items']:
            if row['catalog'] in ('AR','DONATION'):
                key=row['id']
                artifact_names[key]='teleport_bow' if key=='combat_crossbow' else key
        artifact_root=repo/'resourcepacks/src/assets/copimine/textures/item/artifacts'
        for item_id,texture in artifact_names.items():
            source=artifact_root/(texture+'.png')
            path='assets/copimine/textures/item/artifacts/'+texture+'.png'
            if path not in z.namelist():
                if item_id in SCULPTURES or item_id.startswith('narcotic_recipe_'):
                    add(path,artifact_icon(item_id))
                else:
                    add(path,source)
                    if source.with_suffix('.png.mcmeta').exists():add(path+'.mcmeta',source.with_suffix('.png.mcmeta'))
            parent='minecraft:item/handheld' if item_id in HANDHELD else 'minecraft:item/generated'
            model={'parent':parent,'textures':{'layer0':'copimine:item/artifacts/'+texture}}
            add('assets/copimine/models/item/artifact_'+item_id+'.json',
                json.dumps(model,ensure_ascii=False).encode())
        for asset in EQUIPMENT:
            model={'layers':{'humanoid':[{'texture':'minecraft:netherite'},{'texture':'copimine:'+asset}],
                             'humanoid_baby':[{'texture':'minecraft:netherite'}]},
                   'trim_overrides':[{'palette':'minecraft:trim/netherite_darker',
                                     'when':{'material':'minecraft:netherite'}}]}
            add('assets/copimine/equipment/'+asset+'.json',json.dumps(model).encode())
            add('assets/copimine/textures/entity/equipment/humanoid/'+asset+'.png',equipment_overlay(asset))
        from lab_art import icon
        for name in ['borshevik','chups','drun','feta','girion','kola','sbp','sos','zhuzevo',
                     'ashveil','soulfire','voidtear']:
            add('assets/copimine/textures/item/narcotics/'+name+'.png',icon(name))
            model={'parent':'minecraft:item/generated','textures':{'layer0':'copimine:item/narcotics/'+name}}
            add('assets/copimine/models/item/narcotic_'+name+'.json',
                json.dumps(model,ensure_ascii=False).encode())
        for name in sorted(p for p in list(z.namelist()) if p.startswith('assets/copimine/models/item/') and p.endswith('.json')):
            item=name.split('/')[-1][:-5]
            path='assets/copimine/items/'+item+'.json'
            if path not in z.namelist():add(path,json.dumps({'model':{'type':'minecraft:model','model':'copimine:item/'+item}}).encode())
        for f in sorted(classes.rglob('*.class')):
            if not f.name.startswith('TrampleTest'): add(f.relative_to(classes).as_posix(),f)
    with zipfile.ZipFile(out) as z:
        if z.testzip(): raise ValueError('bad archive')
        names=set(z.namelist())
        if len(names)!=len(z.infolist()): raise ValueError('duplicate resource entries in release')
        meta=json.loads(z.read('fabric.mod.json'))
        for entries in meta['entrypoints'].values():
            for e in entries: z.getinfo(e.replace('.','/')+'.class')
        for jar in meta['jars']: z.getinfo(jar['file'])
        required=['assets/copimine/sounds.json','assets/copimine/textures/effect/white.png','assets/copimine/textures/effect/spell_materials.png',
                  'assets/copimine/textures/effect/siege_spell_materials.png','assets/copimine/textures/gui/ram_hud.png',
                  munition_atlas,*siege_textures,'assets/copimine/lang/ru_ru.json',
                  'assets/copimineclient/textures/entity/end_rift_user_boss.png']
        for name in required:
            if name not in names: raise ValueError('missing '+name)
        for item_id,texture in artifact_names.items():
            model='assets/copimine/models/item/artifact_'+item_id+'.json'
            tex='assets/copimine/textures/item/artifacts/'+texture+'.png'
            if model not in names: raise ValueError('missing '+model)
            if tex not in names: raise ValueError('missing '+tex)
    testcp=os.pathsep.join([str(out),cp,str(root/'test')])
    # All regression programs live beside this script; never package test classes.
    tests=sorted(src.glob('*Test.java'))
    test_args=['--release','25','-proc:none','-encoding','UTF-8','-cp',testcp,'-d',root/'test',*tests]
    subprocess.run([javac,argfile('javac-tests.args',test_args)],check=True)
    for source in tests:
        match=re.search(r'^package ([\w.]+);',source.read_text(encoding='utf-8'),re.M)
        if not match: raise ValueError(f'Test has no package: {source.name}')
        main=match[1]+'.'+source.stem
        if source.stem=='BankDatabaseTest':
            print('SEPARATE BankDatabaseTest: requires a new disposable PostgreSQL cluster; use check_bank_fixture.py',flush=True)
            continue
        args=[str(out)] if source.stem=='AssetTest' else []
        subprocess.run([java,'-Djava.awt.headless=true','-cp',testcp,main,*args],check=True)
        print('PASS',source.stem,flush=True)
    subprocess.run([sys.executable,'-B',src/'artifact_catalog_test.py',out],check=True)
    digest=sha256(out.read_bytes()).hexdigest()
    out.replace(release)
    print(release,digest)
