"""Non-destructive fixture tests for production preparation: existing writes are never permitted."""
from pathlib import Path
import tempfile,hashlib,sys,unittest,shutil
root=Path(__file__).resolve().parents[3];sys.path.insert(0,str(root/'tools'))
import prepare_upper_forge as u
def main(argv):
 world,config=map(lambda s:Path(s).resolve(),argv[1:]);co=config/'arena-phase-bridge';f=config/'phase-three-furnace'
 with tempfile.TemporaryDirectory() as td0:
  td=Path(td0);p=td/'stage';check=u.run(world,config);assert (check['realCells'],check['perSide'],check['corners'],check['roof'],check['retainedLightPositions'])==(9113,1139,68,4489,449)
  assert u.run(world,config,p)['upperSHA']==u.UPPER and {k.name for k in p.iterdir()}=={'upper-forge-v1.tsv','upper-forge-v1.properties'}
  def expect(msg,fn):
   try:fn()
   except (ValueError,FileExistsError) as e:
    if msg and msg not in str(e):raise
    return
   raise AssertionError('unsafe stage allowed: '+str(msg))
  expect('exists',lambda:u.run(world,config,p))
  expect('not a game world/config',lambda:u.run(world,config,world/'TEST_DO_NOT_CREATE'))
  assert not (world/'TEST_DO_NOT_CREATE').exists()
  cfg=td/'config-copy';(cfg/'arena-phase-bridge').mkdir(parents=True);(cfg/'phase-three-furnace').mkdir()
  for src in [co/'phase-bridge-mask.tsv',f/'furnace-cells.tsv',f/'furnace-preserve.tsv']:shutil.copy2(src,cfg/src.parent.name/src.name)
  corrupt=cfg/'arena-phase-bridge/phase-bridge-mask.tsv';corrupt.write_bytes(corrupt.read_bytes()+b'\n')
  expect('wrong signed data',lambda:u.run(world,cfg,td/'no-corrupt-output'));assert not (td/'no-corrupt-output').exists()
  # Deliberately simulate a viewer-supplied foreign block: no chunks are ever changed by this test.
  initialWorld=u.World
  class ForeignReader(initialWorld):
   def matches(self,p,expected):return False if p==(2014,100,2048) else super().matches(p,expected)
  u.World=ForeignReader
  try:expect('prior state mismatch',lambda:u.run(world,config,td/'no-foreign-output'))
  finally:u.World=initialWorld
  assert not (td/'no-foreign-output').exists()
  print('R104I_PREPARE_PASS dryRun=1 exactSidecars=2 newOutputOnly=1 rejectsForeignWorld=1 rejectsTamperedSignature=1 noWritesIntoGame=1')
if __name__=='__main__':main(sys.argv)
