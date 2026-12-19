# Synthetic fixture makes no use of formula data from the project or production.
import itertools,json,pathlib,sys
p=pathlib.Path(sys.argv[1]); p.parent.mkdir(parents=True,exist_ok=True)
regular=['flint','iron_ingot','stick']; soul=['gold_ingot','paper','redstone']
ids=('borshevik','drun','feta','girion','kola','sbp','sos','soulfire','voidtear')
fakes=itertools.combinations(('string','sand','poppy','wheat','charcoal','copper_ingot'),3)
def row(ingredients,nether=False,enabled=True):
 return dict(ingredients=list(ingredients),seconds=20,yieldLimit=3,nether=nether,enabled=enabled)
recipes={k:row(v,enabled=False) for k,v in zip(ids,fakes)}
recipes.update(chups=row(regular),ashveil=row(soul,True))
with p.open('x') as out: json.dump(dict(revision=1,recipes=recipes),out)
