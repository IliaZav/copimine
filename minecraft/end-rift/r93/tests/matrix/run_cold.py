from pathlib import Path
import sys,os,subprocess as S,shutil,re
root=Path(sys.argv[1]).resolve();qa=Path(__file__).resolve().parent
label=sys.argv[2];assert label.startswith('brew-matrix-cold') and not (root/'gui'/label).exists()
for n in (1,2,3):
 env=dict(os.environ,COPIMINE_BREW_SCENE='cold',COPIMINE_COLD_BOOT=str(n))
 res=S.run([sys.executable,str(qa/'start.py'),str(root),'101F',label],env=env,cwd=root)
 log=root/'evidence'/('gui-'+label+'.log');out=root/'evidence/factory-r101'/('cold-boot-'+str(n)+'-events.txt')
 lines=[line.strip() for line in log.read_text(errors='replace').splitlines() if re.search(r'COLD_PAYLOAD_|\[STDERR\]:.*(Error|Exception):',line)]
 out.write_text('\n'.join(lines)+'\n');print(*lines,sep='\n',flush=True)
 if res.returncode!=0 or not any('COLD_PAYLOAD_PASS boot='+str(n) in l for l in lines):raise SystemExit('cold boot failed '+str(n))
print('All 3 independent JVM boots passed, one world and one native account.')
