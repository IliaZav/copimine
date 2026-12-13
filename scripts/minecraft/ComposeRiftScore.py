"""Original End Rift score. Run with Python, numpy and soundfile (Vorbis)."""
from pathlib import Path
import json
import numpy as np
import soundfile as sf

ROOT = Path(__file__).resolve().parents[2] / "tools/minecraft-26.3/client/src/main/resources/assets/copimineclient"
SR = 32000
TAU = np.pi * 2
# id, seconds on production loop clock, bars, beats, tonic, bass movement,
# scale degrees in semitones, lead timbre, accents in half-beats
SCORES = [
    ("wave_1",48,24,4,38,[0,-5,3,-2],[0,7,10,14,12,7,3,5],"pluck",[0,3,6]),
    ("wave_2",46,16,3,33,[0,1,0,-6],[12,13,6,0,1,7],"glass",[0,1]),
    ("wave_3",44,20,5,36,[0,5,-2,3,1],[0,3,7,12,15,14,10,7,5,2],"reed",[0,2,5,8]),
    ("wave_4",50,20,4,41,[0,-4,3,-2],[7,12,14,19,17,14,7,10],"bell",[0,4,7]),
    ("wave_5",54,12,6,34,[0,-2,-5,1],[0,7,13,12,3,1],"veil",[0,7]),
    ("wave_6_ram",64,32,4,31,[0,0,5,1,-2,3,-5,1],[0,0,7,3,0,10,7,1],"brass",[0,2,3,6]),
    ("wave_7_chambers",64,24,6,40,[0,3,5,-2,0,-5],[12,10,7,3,5,7,14,15,10,7,2,0],"bow",[0,3,7,10]),
    ("boss_awakening",45,15,4,35,[0,3,-5,2,1],[0,7,12,19,15,14,10,7],"choir",[0,5]),
    ("boss_rift",45,24,3,37,[0,1,5,3,-2,-4],[7,14,13,0,8,7],"pluck",[0,3,5]),
    ("boss_overload",45,30,4,32,[0,3,0,1,5,-2],[0,12,7,6,3,7,13,10],"reed",[0,2,4,5,7]),
    ("boss_last_seal",45,27,4,38,[0,-2,-4,3,5,7,8,7,1],[12,19,22,26,24,22,17,14],"brass",[0,3,4,6]),
    ("boss_melee_fury",48,32,4,33,[0,-5,1,3],[0,7,0,6,3,10,12,13],"bow",[0,1,4,6,7])
]


class Mix:
    def __init__(self, seconds, seed):
        self.data = np.zeros((round(seconds*SR),2))
        self.rng = np.random.default_rng(seed)

    def put(self, start, signal, gain, pan=0):
        i = round(start*SR)
        if i >= len(self.data):
            return
        dest = self.data[i:i+len(signal)]
        dest += signal[:len(dest),None]*gain*np.sqrt([1-pan,1+pan])

    def tone(self, at, midi, duration, kind, gain, pan=0):
        t = np.arange(round(duration*SR))/SR
        f = 440*2**((midi-69)/12)
        p = TAU*f*t
        u = t/duration
        vibrato = .17*np.sin(31*t)*np.minimum(1,t*3)
        if kind in ("bell","glass","pluck"):
            ratio = {"bell":2.76,"glass":1.414,"pluck":2}[kind]
            x = np.sin(p+np.sin(p*ratio)*np.exp(-7*u)*1.6)+.26*np.sin(2.01*p)
            env = np.minimum(1,t*350)*np.exp(-5*u)
        elif kind == "bass":
            x = np.sin(p)+.35*np.sin(2*p)+.14*np.sin(3*p)
            env = np.minimum(1,t*65)*np.exp(-1.7*u)
        else:
            attack = {"veil":.39,"choir":.24,"brass":.075,"bow":.13,"reed":.05}[kind]
            p = p+vibrato
            x = .5*(np.sin(p*.997)+np.sin(p*1.003))
            harmonics = {"veil":[.1,.05],"choir":[.34,.16,.15,.13,.06],
                         "brass":[.53,.32,.23,.17,.14,.08],"bow":[.4,.15,.12,.08],
                         "reed":[.05,.48,.04,.16]}[kind]
            for k, level in enumerate(harmonics,2):
                x += level*np.sin(p*k)*np.exp(-u*(k-1)*.39)
            env = np.minimum(1,u/attack)*np.minimum(1,(1-u)*3.2)
        self.put(at,x*env*np.clip((1-u)*30,0,1),gain,pan)

    def drum(self, at, freq, gain, decay=.42, pan=0):
        t = np.arange(round(decay*SR))/SR
        p = TAU*(freq*t+3.6*(1-np.exp(-44*t)))
        hit = np.sin(p)+.36*np.sin(p*1.57)+.14*self.rng.normal(size=len(t))*np.exp(-60*t)
        self.put(at,hit*np.exp(-6*t/decay)*np.minimum(1,t*800),gain,pan)

    def dust(self, at, length, gain, reverse=False, width=8, pan=0):
        t = np.arange(round(length*SR))/SR/length
        noise = self.rng.normal(size=len(t))
        filtered = np.convolve(noise,np.ones(width)/np.sqrt(width),"same")
        envelope = (t if reverse else 1-t)**3*np.minimum(1,np.minimum(t,1-t)*80)
        self.put(at,filtered*envelope,gain,pan)

    def save(self, name, music):
        out = self.data
        for delay, gain in [(.151,.16),(.239,.13),(.361,.09),(.531,.065),(.773,.038)]:
            k = round(delay*SR)
            out[k:] += out[:-k,::-1]*gain
        if not music:
            out = out.mean(axis=1,keepdims=True)
        fade = int(SR*(.17 if music else .028))
        out[:64] *= np.linspace(0,1,64)[:,None]
        out[-fade:] *= np.linspace(1,0,fade)[:,None]
        out = np.tanh(out/np.sqrt(np.mean(out**2))*(.21 if music else .30))*.83
        path = ROOT/"sounds"/"score"/(name+".ogg")
        path.parent.mkdir(exist_ok=True)
        with sf.SoundFile(path, "w", SR, out.shape[1], format="OGG", subtype="VORBIS", compression_level=.5) as stream:
            for i in range(0, len(out), 4096):
                stream.write(out[i:i+4096])
        print(name, len(out)/SR, round(np.sqrt(np.mean(out**2)),3),path.stat().st_size,flush=True)


def compose(i, spec):
    name,seconds,bars,meter,root,changes,theme,voice,kicks = spec
    mix = Mix(seconds, i+714)
    beat = seconds/(bars*meter)
    quiet = voice in ("glass","veil")
    for bar in range(bars):
        start = bar*meter*beat
        part = bar*4//bars
        bass = root+changes[bar%len(changes)]
        lift = part==3
        rest = bar%8==7 or bar==bars-1
        for j,interval in enumerate([0,7,15 if bar%4!=3 else 14]):
            mix.tone(start,bass+12+interval,beat*meter*1.24,
                     "choir" if i in (4,7,10) else "veil",.094, .6*(j-1))
        mix.tone(start,bass,beat*meter,"bass",.34)
        for k in range(meter*2):
            at = start+k*beat/2
            if rest and k>=meter:
                continue
            if k in kicks:
                mix.drum(at,49+i*1.6,.24 if quiet else .47,.63)
                if i in (5,9,10,11):
                    mix.drum(at+.022,104,.21,.35,.28)
            if not quiet and k%4==2:
                mix.dust(at,.22,.115,width=3,pan=-.25)
                mix.drum(at,166,.14,.23,-.27)
            if (k+bar)%2 and part>0 and not quiet:
                mix.dust(at,.09,.05,width=1,pan=.42)
            if k and (k in kicks or lift and not k%2) and not quiet:
                mix.tone(at,bass+(12 if k%3==0 else 0),beat*.89,"bass",.18)
            idx = (k+bar//2*(i%3+1))%len(theme)
            if part==2:
                idx = len(theme)-1-idx
            note = bass+12+theme[idx]
            if (k%3==0 if quiet else k%2==0 or lift and k%3==1):
                length = beat*(3.3 if quiet else 1.65 if voice in ("choir","bell") else .96)
                mix.tone(at,note+(12 if quiet else 0),length,voice,.15 if quiet else .19,.32*np.sin(bar+k))
            if (part==1 or lift) and k%4==1:
                mix.tone(at,note+12,beat*1.8,"glass" if i%2 else "bell",.082,-.56)
            if i==10 and bar>=9 and k%2==1:
                mix.tone(at,bass+24+theme[(k+3)%8],beat*.72,"bow",.09,.44)
        if rest or quiet and bar%3==1:
            mix.dust(start,beat*meter,.125,True,55,.23)
        if bar%4==0:
            mix.dust(start,1.8,.083,width=6,pan=-.32)
    mix.save(name,True)


def effects():
    for i,name in enumerate(["shield","rise","crumble","phantom","vault","cleave"]):
        mix = Mix([1.1,2.4,2.8,1.35,3.8,1.5][i],406+i)
        if name in ("shield","cleave"):
            mix.drum(0,92,.85)
            mix.dust(0,.22,.32,width=2)
            for k in range(5):
                mix.tone(k*.006,58+([0,7,16,24,30][k]),.76,"bell",.24/(1+.3*k))
            if i==5:
                mix.dust(.05,.94,.33,width=12)
                for k in range(9):
                    mix.tone(.05+k*.04,87-k*2,.4,"glass",.12)
        elif name=="phantom":
            mix.dust(0,.39,.17,True,28)
            mix.dust(.38,.72,.08,width=5)
            mix.drum(.36,63,.28)
            for k in (0,1,7):
                mix.tone(.05,66+k,1.2,"veil",.08)
        else:
            fall = name!="rise"
            length = 2.7 if i==4 else 1.55
            mix.dust(0,length,.19,not fall,95)
            for k in range(12):
                at = k*length/13
                mix.drum(at,50+mix.rng.integers(70),.26,.52)
                mix.dust(at,.42,.12,width=12+k)
                mix.tone(at,(83-k*3 if fall else 34+k*3),.69,"bell",.082)
            mix.drum(.02 if fall else length,41,.79,.92)
        mix.save(name,False)


def dungeon():
    compose(12,("dungeon",72,24,5,32,[0,3,-2,0,5,1,-2,-5],
                [12,7,15,14,7,10,19,15,5,2],"glass",[0,6,9]))
    path=ROOT/"sounds.json"
    sounds=json.loads(path.read_bytes())
    sounds["score/dungeon"]={"sounds":[{"name":"copimineclient:score/dungeon","stream":True}]}
    path.write_bytes((json.dumps(sounds,indent=2,ensure_ascii=False)+"\n").encode())


if __name__=="__main__":
    for i,spec in enumerate(SCORES):
        compose(i,spec)
    effects()
    dungeon()
    path = ROOT/"sounds.json"
    sounds = json.loads(path.read_text(encoding="utf-8"))
    for name in [s[0] for s in SCORES]+["shield","rise","crumble","phantom","vault","cleave"]:
        event = {"name":"copimineclient:score/"+name}
        if name.startswith(("wave_","boss_")):
            event["stream"] = True
        else:
            event["attenuation_distance"] = 48
        sounds["score/"+name] = {"sounds":[event]}
    path.write_text(json.dumps(sounds,indent=2,ensure_ascii=False)+"\n",encoding="utf-8",newline="\n")
