#!/usr/bin/env python3
"""Generate and validate the native, positional Wave 6 one-shots. No samples required."""
from array import array
import argparse
import hashlib
import itertools
import json
import math
from pathlib import Path
import random
import re
import subprocess
import sys
import tempfile
import wave
import zipfile

RATE = 48_000
TAU = math.tau
REPO = Path(__file__).resolve().parents[2]
ASSETS = REPO / "resourcepacks/src/assets/copimine"
LOCATION = "end_rift/abilities/w6_"
MUSIC_SHA = "56b9b3b290bafd277f3c8ea3671e8cfc3a1886b32492c79703f7f1f6d5df09f9"

# seconds, range in blocks, PCM peak target dBFS, filter/noise seed
CUES = {
    "ram_windup": (0.95, 29, -7.0, 911),
    "ram_horn_impact": (0.34, 24, -4.5, 147),
    "ram_stomp": (0.67, 33, -4.0, 113),
    "mortar_charge": (1.04, 31, -8.0, 316),
    "mortar_fire": (0.60, 32, -4.7, 507),
    "battery_charge": (0.93, 30, -8.0, 753),
    "battery_fire": (0.42, 30, -5.3, 195),
    "ram_plate_break": (0.63, 24, -5.5, 269),
}


def lowpass(data, freq):
    """Stable single-pole spectral envelope, unity at DC."""
    mix = 1 - math.exp(-TAU * freq / RATE)
    last = 0.0
    for sample in data:
        last += mix * (sample - last)
        yield last


def noise_band(data, lo, hi):
    smooth = lowpass(lowpass(data, hi), hi)
    bass = lowpass(lowpass(data, lo), lo)
    return [hi - lo for hi, lo in zip(smooth, bass)]


def swell(t, attack, decay):
    if t <= 0:
        return 0.0
    return (1 - math.exp(-t / attack)) * math.exp(-t / decay)


def gate(t, on, off, edge):
    return min(1.0, max(0.0, (t - on) / edge)) * min(1.0, max(0.0, (off - t) / edge))


def mode(t, f, decay, phase=0.0, attack=.002):
    return math.sin(TAU*f*t + phase) * swell(t, attack, decay)


def thump(t, hz, pitchfall, tail):
    phase = TAU * (hz*t + pitchfall*.042*(1-math.exp(-max(0.0,t)/.042)))
    return math.sin(phase) * swell(t, .003, tail)


def synth(name, seconds, seed):
    n = round(seconds * RATE)
    rng = random.Random(seed)
    white = [rng.uniform(-1, 1) for _ in range(n)]
    grit = noise_band(white, 82, 900)
    air = noise_band(white, 390, 1950)
    chip = noise_band(white, 1650, 4800)
    result = []
    for i, (g, a, k) in enumerate(zip(grit, air, chip)):
        t = i / RATE
        if name == "ram_windup":
            # Armour scraping as the ram takes weight; a pulse, not a rising siren.
            beating = .69 + .31 * math.sin(TAU * (11*t + 1.8*t*t))
            x = gate(t, 0, .89, .14) * (
                (.14*math.sin(TAU*(79*t+2.6*t*t))+.17*math.sin(TAU*(136*t+3.4*t*t))) * beating
                +g*(.39 + .25*(t/seconds)) + a*.12)
            x += .08*mode(t-.71, 240, .042)
        elif name == "ram_horn_impact":
            x = (.64*thump(t, 109, 74, .054)
                 + .81*g*swell(t, .002, .047) + .43*a*swell(t, .001, .026)
                 + .12*mode(t-.019, 485, .039) + .13*k*swell(t-.014, .001, .021))
        elif name == "ram_stomp":
            # One broad quake, followed by two low, separated ground reflections.
            x = (.68*thump(t, 57, 55, .14) + .32*mode(t, 123, .108)
                 + .84*g*swell(t, .005, .15) + .21*a*swell(t, .003, .075))
            for delay, gain in ((.119, .27), (.235, .15)):
                x += gain * (thump(t-delay, 63, 38, .082) + .32*g*swell(t-delay,.005,.09))
        elif name == "mortar_charge":
            # One hollow pressure intake, with a ceramic rim and a single seating click.
            breath = gate(t,.012,.96,.2) * (.58+.40*min(1.0,t/.75))
            x = breath*(.53*g+.45*a+.08*math.sin(TAU*(211*t+4.0*t*t)))
            x += .24*mode(t-.63, 569, .049, .7) + .16*g*swell(t-.64,.002,.075)
        elif name == "mortar_fire":
            x = (.58*thump(t, 82, 72, .126) + 1.08*g*swell(t, .004, .124)
                 + .66*a*swell(t, .005, .079) + .19*mode(t, 233, .089)
                 + .32*a*swell(t-.090, .019, .064))
        elif name == "battery_charge":
            # Three small, uneven metal pawl clicks over restrained coil tension.
            x = gate(t,.018,.87,.15)*(.23*g+.10*math.sin(TAU*(337*t+4.4*t*t)))
            for delay, freq, gain in ((.058,741,.78),(.252,913,.87),(.548,1119,1.0)):
                age = t-delay
                x += gain*(.28*mode(age,freq,.051,.5)+.086*mode(age,freq*1.39,.037)
                           +.27*k*swell(age,.001,.038))
        elif name == "battery_fire":
            # One compound clack for the whole volley, not a sample per projectile.
            x = 0.0
            for delay, freq, gain in ((0,430,1.0),(.049,378,.63),(.092,516,.41)):
                age = t-delay
                x += gain*(.35*thump(age, 148, 105, .042)+.23*mode(age,freq,.042,.3)
                           +.62*a*swell(age,.001,.046)+.37*k*swell(age,.001,.024))
        elif name == "ram_plate_break":
            x = .4*thump(t,155,64,.04)+.88*k*swell(t,.001,.062)+.48*a*swell(t,.002,.06)
            for delay, freq, gain in ((0,603,.42),(.017,1123,.26),(.056,1781,.19),
                                      (.128,891,.18),(.188,1437,.12),(.25,1043,.09)):
                age = t-delay
                x += gain*(mode(age,freq,.078,.4)+.29*k*swell(age,.002,.051))
        else:
            raise ValueError(name)
        result.append(x * gate(t, 0, seconds-2/RATE, .014))
    # DC removal without hard clipping and without dynamic-range compression.
    no_dc = [a-b for a,b in zip(result, lowpass(result, 24))]
    return [sample * gate(i/RATE,0,seconds-2/RATE,.017) for i,sample in enumerate(no_dc)]


def run(cmd):
    return subprocess.check_output(cmd)


def render(out, name, seconds, db_peak, seed):
    audio = synth(name, seconds, seed)
    peak = max(map(abs, audio))
    gain = (10 ** (db_peak / 20) / peak) * 32767
    path = out.with_suffix(".wav")
    out.parent.mkdir(parents=True, exist_ok=True)
    pcm = array("h", (round(gain*x) for x in audio))
    if sys.byteorder != "little":
        pcm.byteswap()
    with wave.open(str(path), "wb") as w:
        w.setparams((1, 2, RATE, 0, "NONE", "not compressed"))
        w.writeframes(pcm.tobytes())
    try:
        run(["ffmpeg","-v","error","-nostdin","-y","-i",str(path),"-fflags","+bitexact",
             "-map","0:a:0","-map_metadata","-1","-c:a","libvorbis","-flags:a","+bitexact",
             "-q:a","5","-ac","1","-ar",str(RATE),str(out)])
    finally:
        path.unlink()


def write(output):
    for name,(seconds,_range,db_peak,seed) in CUES.items():
        render(output / f"{LOCATION}{name}.ogg",name,seconds,db_peak,seed)


def db(amplitude):
    return 20 * math.log10(max(1e-10,amplitude))


def rms(samples):
    return math.sqrt(sum(x*x for x in samples) / max(1,len(samples)))


def decoded(path, rate=RATE):
    f = array("f")
    f.frombytes(run(["ffmpeg","-v","error","-nostdin","-i",str(path),"-ar",str(rate),
                     "-map","0:a:0","-c:a","pcm_f32le","-f","f32le","-"]))
    if sys.byteorder != "little":
        f.byteswap()
    return f


def metrics(path, expected):
    info=json.loads(run(["ffprobe","-v","error","-select_streams","a:0","-show_entries",
        "stream=codec_name,channels,sample_rate,duration","-of","json",str(path)]))["streams"]
    if len(info)!=1:
        raise ValueError(f"{path}: not one audio stream")
    meta=info[0]
    secs=float(meta["duration"])
    assert (meta["codec_name"],meta["channels"],int(meta["sample_rate"]))==("vorbis",1,RATE), path
    assert abs(secs-expected)<.0025, (path,secs,expected)
    wave=decoded(path)
    peak=db(max(map(abs,wave)))
    true_peak=db(max(map(abs, decoded(path,4*RATE))))
    level=db(rms(wave))
    tail=db(rms(wave[-RATE//40:]))
    assert all(map(math.isfinite,wave)), path
    assert -10<peak<-2.5 and true_peak<-2.5 and -33<level<-11 and peak-level>7, (path,peak,true_peak,level)
    assert tail < -40 and abs(sum(wave)/len(wave)) < .0012, (path,tail,sum(wave)/len(wave))
    return secs,peak,true_peak,level,tail


def strict_json(data):
    def pairs(fields):
        result={}
        for key,value in fields:
            if key in result:
                raise ValueError(f"duplicate sounds.json key: {key}")
            result[key]=value
        return result
    return json.loads(data,object_pairs_hook=pairs)


def digest(blob):
    return hashlib.sha256(blob).hexdigest()


def verify(jar, reproducible):
    root=ASSETS/"sounds"
    raw=(ASSETS/"sounds.json").read_bytes()
    manifest=strict_json(raw)
    registry=(Path(__file__).with_name("src")/"RiftSounds.java").read_text()
    music="end_rift/wave_6_ram"
    assert re.search(r'WAVE_6\s*=\s*event\("wave_6_ram"\)',registry), "active W6 music ID changed"
    assert manifest[music]["sounds"]==[{"name":"copimine:"+music,"stream":True}], music
    assert digest((root/f"{music}.ogg").read_bytes())==MUSIC_SHA, music
    if jar:
        with zipfile.ZipFile(jar) as z:
            assert raw==z.read("assets/copimine/sounds.json"), "packaged manifest differs"
            assert digest(z.read(f"assets/copimine/sounds/{music}.ogg"))==MUSIC_SHA, music
            for key in CUES:
                rel=f"{LOCATION}{key}.ogg"
                assert (root/rel).read_bytes()==z.read(f"assets/copimine/sounds/{rel}"), rel

    print("Wave 6 Vorbis mono at 48000 Hz; dBFS; TP from 4× resampling")
    print("cue                         sec  sample   true    rms   tail")
    hashes=set()
    for name,(seconds,distance,_,seed) in CUES.items():
        key=LOCATION+name
        assert manifest[key]["sounds"]==[{"name":"copimine:"+key,"stream":False,
                                            "attenuation_distance":distance}], key
        assert re.search(rf'{name.upper()}\s*=\s*siege\("{name}",{distance}\)',registry),name
        path=root/f"{key}.ogg"
        hashes.add(digest(path.read_bytes()))
        out=metrics(path,seconds)
        print(f"{name:<24} {out[0]:6.3f} {out[1]:7.1f} {out[2]:6.1f} {out[3]:6.1f} {out[4]:6.1f}")
    assert len(hashes)==len(CUES), "shared audio data across actions"
    # Check that trigger/detonation and the two emplacement silhouettes aren't
    # very similar audio by accident. Use normalized magnitude/RMS time windows.
    signatures={}
    for name in CUES:
        f=decoded(root/f"{LOCATION}{name}.ogg")
        peak=max(map(abs,f))
        step=RATE//40
        windows=[rms(f[j:j+step])/peak for j in range(0,len(f),step)]
        signatures[name]=windows + [0]*(42-len(windows))
    for a,b in [("ram_windup","ram_stomp"),("mortar_charge","battery_charge"),
                ("mortar_fire","battery_fire"),("ram_horn_impact","ram_plate_break")]:
        difference=sum(abs(x-y) for x,y in itertools.zip_longest(signatures[a],signatures[b],fillvalue=0))
        assert difference>.43,(a,b,difference)
    if reproducible:
        with tempfile.TemporaryDirectory(prefix="copimine-w6-sfx-") as scratch:
            other=Path(scratch)
            write(other)
            for key in CUES:
                rel=f"{LOCATION}{key}.ogg"
                assert digest((root/rel).read_bytes())==digest((other/rel).read_bytes()),f"{rel}: re-encode mismatch"
    print(f"COPIMINE_W6_AUDIO PASS clips={len(CUES)} unchangedTrack=true distinctEnvelopes=true "
          f"sources={'packaged' if jar else 'repo'} reproducible={str(reproducible).lower()}")


if __name__=="__main__":
    cli=argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--generate",action="store_true",help="replace only the eight owned W6 samples")
    cli.add_argument("--jar",type=Path,help="also verify exact package bytes")
    cli.add_argument("--reproducible",action="store_true",help="compare an independent re-encode on the same toolchain")
    args=cli.parse_args()
    if args.generate:
        write(ASSETS/"sounds")
    verify(args.jar,args.reproducible)
