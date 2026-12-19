import re, subprocess, sys
p,j=sys.argv[1:]
def body(c):
 return subprocess.check_output([p,'-c','-p','-classpath',j,'me.copimine.fabric.event.'+c],text=True)
s=body('RiftService')
m=s.split('  private void tickBoss(net.minecraft.server.level.ServerLevel);',1)[1].split('\n  private ',1)[0]
assert m.count('SealSceneDirector.age:()I')==1
assert re.search(r'SealSceneDirector.age:\(\)I\s*\n.*bipush\s+108\s*\n.*isub\s*\n.*bipush\s+8\s*\n.*imul\s*\n.*bipush\s+96\s*\n.*idiv',m), 'unexpected baseline count adapter'
assert 'setBlock:' not in m
v=body('SealVault')
assert v.count('BlockJournal.peel:')==2
assert 'BlockJournal.place:' in v and 'BlockJournal.save:' in v
d=body('BlockJournal')
journal_guard = d.split('  public boolean owns(',1)[1].split('  boolean peel(',1)[0]
assert 'if_acmpne' in journal_guard and 'Map.containsKey' in journal_guard
assert s.count('SealSceneDirector.frame:()Lme/copimine/fabric/SealSceneFrame;') == 1
assert re.search(r'SealSceneDirector.frame:[^\n]+\n.*ifnull',s)
director = body('SealSceneDirector')
assert 'double 36.5d' in director
assert director.count('SealSceneFrame.current:(JIIZI)Lme/copimine/fabric/SealSceneFrame;') == 1
assert 'Method frame:()Lme/copimine/fabric/SealSceneFrame;' not in director
print('EXACT_AUTHORITY_SEAMS_PASS ageInjectionUnique=true oldCountArithmetic=108/12 journalPeel=true placementViaJournal=true')
