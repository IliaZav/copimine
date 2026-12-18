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
    for _ in range(8):
        white.append(0)  # PNG scanline filter
        white.extend((255,255,255,255)*8)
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
    stone=bytearray()
    for y in range(32):
        stone.append(0)
        for tile in range(4):
            for x in range(32):
                rim=min(x,y,31-x,31-y)
                u,v=abs(x-15.5),abs(y-15.5)
                grain=(x*31+y*59+x*y*3)%14
                if tile==0:
                    joint=min((x+(y//8%2)*8)%16,y%8)
                    rgb=(22,17,34) if joint==0 else (66,55,83) if joint==1 else (43,35,57)
                elif tile==1:
                    rgb=[(12,9,21),(101,84,124),(37,29,55)][rim] if rim<3 else (48,40,67)
                elif tile==2:
                    rgb=(223,167,84) if rim in (2,3) or (u==v and u>9) else (97,53,35) if rim>0 else (34,23,36)
                else:
                    rgb=(228,178,241) if u+v in (9,10) or (u<2 and v<6) else (120,52,219) if u+v<12 else (21,12,39)
                stone.extend(min(255,c+grain) for c in rgb)
    header=struct.pack('>IIBBBBB',128,32,8,2,0,0,0)
    put('textures/citadel.png',bytes.fromhex('89504e470d0a1a0a')+chunk(b'IHDR',header)+chunk(b'IDAT',zlib.compress(stone))+chunk(b'IEND',b''))
    put('lang/ru_ru.json',{'entity.copimine.siege_tower':'Башня Разлома','entity.copimine.siege_keep':'Цитадель','block.copimine.rune_gate':'Печать врат','entity.copimine.rift_ram':'Таран Разлома',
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
                           'item.copimine.ar_note':'Банковская руда AR',
                           'block.copimine.bank_terminal':'Банковский терминал',
                           'block.copimine.election_tribune':'Избирательная трибуна',
                           'block.copimine.rift_ns':'Разлом',
                           'block.copimine.rift_ew':'Разлом',
                           'item.copimine.rift_charge':'Заряд Разлома',
                           'item.copimine.rift_seal':'Печать Разлома'})

