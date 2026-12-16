"""Procedural tiled relief with a slow emissive rune pulse, generated at build time."""
import json, math, struct, zlib

def chunk(tag, data):
    return struct.pack('>I',len(data))+tag+data+struct.pack('>I',zlib.crc32(tag+data))

def rune_gate(archive):
    base='assets/copimine/'
    def put(path,data):
        from zipfile import ZipInfo,ZIP_DEFLATED
        if not isinstance(data,bytes): data=json.dumps(data).encode()
        archive.writestr(ZipInfo(base+path),data,compress_type=ZIP_DEFLATED)
    # One white emissive carrier: every batched effect quad reuses this texture.
    white=bytearray()
    for _ in range(8*8):
        white.extend((255,255,255,255))
    header=struct.pack('>IIBBBBB',8,8,8,6,0,0,0)
    put('textures/effect/white.png',bytes.fromhex('89504e470d0a1a0a')+chunk(b'IHDR',header)+chunk(b'IDAT',zlib.compress(white))+chunk(b'IEND',b''))
    put('blockstates/rune_gate.json',{'variants':{'':{'model':'copimine:block/rune_gate'}}})
    put('models/block/rune_gate.json',{'parent':'minecraft:block/cube_all','textures':{'all':'copimine:block/rune_gate'}})
    put('textures/block/rune_gate.png.mcmeta',{'animation':{'frametime':4,'interpolate':True}})
    grid=bytearray()
    for y in range(32):
        grid.append(0)
        for x in range(32):
            edge=min(x,31-x,y,31-y)
            grid.extend((255,255,255,230 if edge==0 else 90 if edge==1 else 18))
    header=struct.pack('>IIBBBBB',32,32,8,6,0,0,0)
    put('textures/selection.png',bytes.fromhex('89504e470d0a1a0a')+chunk(b'IHDR',header)+chunk(b'IDAT',zlib.compress(grid))+chunk(b'IEND',b''))
    rows=bytearray()
    for frame in range(12):
        power=.5+.5*math.cos(frame*math.pi/6)
        for y in range(32):
            rows.append(0)
            for x in range(32):
                u,v=abs(x-15.5),abs(y-15.5)
                rim=min(x,y,31-x,31-y)
                grain=(x*71+y*29+x*y*3)%10
                stone=19+grain+(10 if y<16 else 0)
                color=(stone,stone-4,stone+15)
                if rim<3: color=[(13,10,26),(99,80,123),(54,41,79)][rim]
                if u+v in (12,13): color=(103,74,128) if u+v==12 else (18,12,32)
                if u+v==8 or (u<1 and v<6) or (v<1 and u<4) or (u==v and u>=10 and rim>1):
                    color=(int(129+98*power),int(53+114*power),int(211+44*power))
                rows.extend(color)
    header=struct.pack('>IIBBBBB',32,384,8,2,0,0,0)
    put('textures/block/rune_gate.png',bytes.fromhex('89504e470d0a1a0a')+chunk(b'IHDR',header)+chunk(b'IDAT',zlib.compress(rows))+chunk(b'IEND',b''))
    put('lang/ru_ru.json',{'block.copimine.rune_gate':'Печать врат','entity.copimine.rift_ram':'Таран Разлома',
                           'entity.copimine.personal_echo':'Личное Эхо','entity.copimine.rift_guardian':'Страж Разлома',
                           'entity.copimine.rift_carrier':'Носитель Разлома','entity.copimine.rift_ender':'Существо Разлома',
                           'entity.copimine.rift_spider':'Паук Разлома','entity.copimine.rift_skeleton':'Скелет Разлома',
                           'entity.copimine.rift_warden':'Варден Разлома','entity.copimine.rift_marksman':'Стрелок Разлома',
                           'entity.copimine.rift_archmage':'Архимаг Разлома','entity.copimine.spire_harbinger':'Вестник Шпиля',
                           'entity.copimine.fog_shade':'Тень тумана','entity.copimine.rift_portal':'Портал Разлома',
                           'entity.copimine.rift_obelisk':'Обелиск Разлома','entity.copimine.rift_core':'Ядро Разлома',
                           'entity.copimine.rift_tentacle':'Щупальце Разлома','entity.copimine.rift_fireball':'Снаряд Разлома',
                           'entity.copimine.victory_statue':'Статуя победителя',
                           'item.copimine.artifact_berserker_heart':'Сердце берсерка',
                           'item.copimine.artifact_night_cloak':'Плащ ночи',
                           'item.copimine.artifact_angel_seal':'Печать ангела',
                           'item.copimine.artifact_eternal_totem':'Вечный тотем',
                           'item.copimine.artifact_signal_bell':'Сигнальный колокол',
                           'item.copimine.artifact_miner_pickaxe':'Кирка старателя',
                           'item.copimine.artifact_lost_compass':'Компас потерянного',
                           'item.copimine.rift_charge':'Заряд Разлома',
                           'item.copimine.rift_seal':'Печать Разлома'})

