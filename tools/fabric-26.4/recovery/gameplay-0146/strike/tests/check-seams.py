from pathlib import Path
import re,subprocess,sys
argv=sys.argv
def get(c):return subprocess.check_output([argv[1],'-p','-c','-classpath',argv[2],'me.copimine.fabric.event.'+c],text=True)
s=get('LastSealController')
t=s.split('boolean tick(',1)[1].split('private static double horizontal(',1)[0]
assert t.count('java/util/EnumSet.noneOf:')==1
pre=t.split('java/util/EnumSet.noneOf:',1)[0]
assert pre.index('Field cast:')<pre.index('combatOpened:')<pre.index('nextReady:')<pre.index('bossPlayers:')
assert pre.count('nextReady:')==2 and re.search(r'double|4l',pre)
r=get('RiftService')
assert r.count('LastSealController.tick:')==1
assert 'void checkpointSeal()' in r
assert 'public void tick(net.minecraft.server.MinecraftServer);' in r
print('SEAL_TENTACLE_PINNED_SEAMS_PASS tickActiveGate=true freeSlot=true stockOrderUnchanged=true')
