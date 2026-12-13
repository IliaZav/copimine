"""Exercise the actual audio arbitration code with a detached client clock."""
import hashlib
import json
from pathlib import Path
import re
import struct
import subprocess

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / "tools/minecraft-26.3/client/src/main"
CLIENT = MAIN / "java/me/copimine/client"
BANK = MAIN / "resources/assets/copimineclient"


def test_score_follows_production_clock_and_effects_are_spatial():
    registry = json.loads((BANK / "sounds.json").read_bytes())
    config = (ROOT / "copimine-end-event/config.yml").read_text("utf8")
    clock = dict(re.findall(r"sound: copimine:end_rift/(\w+)\s+loop-seconds: (\d+)", config))
    themes = {f"wave_{i}" for i in range(1, 6)} | {
        "wave_6_ram", "wave_7_chambers", "boss_awakening", "boss_rift",
        "boss_overload", "boss_last_seal", "boss_melee_fury",
    }
    themes.add("dungeon")
    clock["dungeon"] = 72
    hashed = set()
    for name in themes | {"shield", "cleave", "crumble", "rise", "phantom", "vault"}:
        key = "score/" + name
        sample, = registry[key]["sounds"]
        assert sample["name"] == "copimineclient:" + key
        assert sample.get("stream", False) == (name in themes)
        data = (BANK / "sounds" / (key + ".ogg")).read_bytes()
        header = data.index(b"\x01vorbis")
        channels, rate = struct.unpack_from("<BI", data, header + 11)
        assert channels == (2 if name in themes else 1)
        pos = 0
        while pos < len(data):
            assert data[pos:pos+4] == b"OggS"
            granule, = struct.unpack_from("<Q", data, pos + 6)
            end = pos + 27 + data[pos + 26]
            pos = end + sum(data[pos+27:end])
        assert pos == len(data)
        if name in themes:
            assert granule == int(clock[name]) * rate
        else:
            assert 0 < granule < 5 * rate
        hashed.add(hashlib.sha256(data[4096:]).digest())
    assert len(hashed) == 19


def test_vanilla_music_stops_once_then_resumes_after_intro_or_track(tmp_path):
    source = (CLIENT / "WaveMusicMix.java").read_text("utf8")
    mixin = (CLIENT / "mixin/RiftMusicManagerMixin.java").read_text("utf8")
    source = source[source.index("public final class WaveMusicMix"):]
    hold = mixin[mixin.index("    private void copimine$holdVanilla"):]
    code = r'''
public class Probe {
    record Id(String getNamespace,String getPath) {}
    enum SoundSource { MUSIC, HOSTILE }
    record SoundInstance(SoundSource getSource, Id getIdentifier) {}
    static class Minecraft {
        Minecraft level=this, player=this;
        Minecraft dimension(){return this;} Id identifier(){return new Id("minecraft","the_end");}
        Minecraft getSoundManager(){return this;} void refreshCategoryVolume(SoundSource s){}
        boolean playing=true;
        boolean isActive(SoundInstance s){return playing;}
        boolean isDeadOrDying(){return false;}
    }
    static class EndEventPlayerVisualManager {
        enum Kind { HUNT }
        Kind kind(){return Kind.HUNT;} long startedAtMillis(){return 0;}
        EndEventPlayerVisualManager visualState(String s,long t){return this;}
    }
    static class ClientBridgeProtocol {
        static EndEventPlayerVisualManager endEventPlayerVisuals(){return new EndEventPlayerVisualManager();}
        static int endEventBlackFogEndBlocks(String d,long t){return 0;}
    }
    static class WaveTwoCinematicTimeline {static final int INTRO_MILLIS=1000;}
    static class WaveMusicMixPolicy {static float advance(float v,boolean fog){return v;}}
    static class CallbackInfo {boolean held; void cancel(){held=true;}}
    boolean copimine$held;
    int stops;
    void stopPlaying(){stops++;}
    void check(Minecraft mc,long now,boolean expected,int count){
        WaveMusicMix.tick(mc,now);
        CallbackInfo ci=new CallbackInfo();
        copimine$holdVanilla(ci);
        if(ci.held!=expected || stops!=count) throw new AssertionError(now+" "+stops);
    }
    public static void main(String[] args){
        Probe p=new Probe();
        Minecraft mc=new Minecraft();
        p.check(mc,20,true,1);
        for(int i=1;i<=25;i++)p.check(mc,1000+i,i<25,1);
        Id id=new Id("copimine","end_rift/wave_5");
        WaveMusicMix.started(new SoundInstance(SoundSource.HOSTILE,id));
        WaveMusicMix.started(new SoundInstance(SoundSource.MUSIC,new Id("minecraft","music.game")));
        p.check(mc,2000,false,1);
        WaveMusicMix.started(new SoundInstance(SoundSource.MUSIC,id));
        p.check(mc,2010,true,2);p.check(mc,2050,true,2);
        mc.playing=false;
        for(int i=1;i<=25;i++)p.check(mc,2050+i,i<25,2);
        mc.playing=true;
        WaveMusicMix.started(new SoundInstance(SoundSource.MUSIC,id));
        p.check(mc,2100,true,3);
        p.check(null,2200,false,3);
        WaveMusicMix.started(new SoundInstance(SoundSource.MUSIC,new Id("copimineclient","score/dungeon")));
        p.check(mc,2300,true,4);
    }
''' + "static " + source + hold
    path = tmp_path / "Probe.java"
    path.write_text(code, encoding="utf8")
    subprocess.run(["javac", "-encoding", "UTF-8", str(path)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "Probe"], check=True)
