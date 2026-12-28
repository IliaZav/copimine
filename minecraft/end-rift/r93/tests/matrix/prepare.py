"""Private ordinary demo save only. Not a real player, site, or production process."""
from pathlib import Path
import os,json,shutil,secrets,sqlite3,ctypes,ctypes.util,sys
b=Path(sys.argv[1]).resolve(); label=sys.argv[2];assert label.startswith('brew-matrix-') and label.replace('-','').isalnum()
dst=b/'gui'/label;save=dst/'saves/Demo_World';orig=b/'gui/r100-environment-final/saves/Demo_World';conf=dst/'config/copimine';conf.mkdir(parents=True,exist_ok=True)
if not save.exists():shutil.copytree(orig,save,ignore=shutil.ignore_patterns('session.lock'))
(dst/'factory-matrix-private.marker').touch()
# Dedicated fake/offline account only for this native demo data, no production login details or external identity.
pw=os.environ['COPIMINE_LOCAL_FIXTURE_ACCOUNT'].encode();lib=ctypes.CDLL(ctypes.util.find_library('crypt'));lib.crypt_gensalt_rn.restype=ctypes.c_char_p;lib.crypt.restype=ctypes.c_char_p
seed=ctypes.create_string_buffer(192);salt=lib.crypt_gensalt_rn(b'$2b$',10,secrets.token_bytes(16),16,seed,len(seed));assert salt and salt.startswith(b'$2')
db=dst/'local-test.sqlite';cx=sqlite3.connect(db);cx.execute('CREATE TABLE IF NOT EXISTS authme(username TEXT PRIMARY KEY,realname TEXT NOT NULL,password TEXT NOT NULL,isLogged INTEGER DEFAULT 0,hasSession INTEGER DEFAULT 0)');cx.execute('INSERT OR REPLACE INTO authme(username,realname,password,isLogged,hasSession) VALUES(?,?,?,0,0)',('factoryreview','FactoryReview',lib.crypt(pw,salt).decode()));cx.commit();cx.close();db.chmod(0o600)
(conf/'auth.properties').write_text('enabled=true\nallowRegistration=false\ntable=authme\njdbcUrl=jdbc:sqlite:'+str(db)+'\n')
print('FACTORY_MATRIX_PREPARED private-world; fictional in-game catalog; standard client trial unchanged')
