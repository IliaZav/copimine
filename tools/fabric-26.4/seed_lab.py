"""Create a server-only catalog once. Never pack the catalog into the common mod."""
from pathlib import Path
import json, re, secrets, sys
source = Path(__file__).resolve().parents[2]/'copimine-narcotics/config.yml'
data = source.read_text(encoding="utf-8")
recipes = {}
def add(key, ingredients, nether=False):
    assert len(ingredients)==len(set(ingredients)) and 3<=len(ingredients)<=6
    recipes[key]=dict(ingredients=ingredients,nether=nether,seconds=75 if nether else 60,
                      yieldLimit=2 if nether else 3,enabled=True)
for key in ('feta','kola','girion','sbp','sos','drun','chups','borshevik'):
    section=data.split('\n  '+key+':',1)[1].split('recipe:',1)[1].split('normal_effects:',1)[0]
    add(key,[(('potion_' if kind=='potion' else '')+part.lower()) for kind,part in
             re.findall(r'- (material|potion):([A-Z_]+)',section)])
# Vary the last ingredient per installation. The same file survives restarts.
add('ashveil',['ancient_debris','magma_cream','crying_obsidian','blaze_rod',secrets.choice(['ghast_tear','diamond'])],True)
add('soulfire',['wither_skeleton_skull','blaze_powder','soul_lantern','gold_block',secrets.choice(['echo_shard','diamond_block'])],True)
add('voidtear',['netherite_scrap','ender_eye','echo_shard','ghast_tear','dragon_breath',secrets.choice(['diamond_block','emerald_block'])],True)
with open(sys.argv[1],'x',encoding='utf-8') as out:
    json.dump(dict(revision=2,recipes=recipes),out,indent=2)
print("Created 8 legacy and 3 nether formulas")
