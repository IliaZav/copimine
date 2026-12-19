import json
from pathlib import Path
import tempfile
import unittest
import zipfile

from compose import compose, digest


META={'schemaVersion':1,'id':'copimine_rift','version':'0.14.5+26.4','entrypoints':{'main':['Original']},
      'mixins':[{'config':'old.mixin.json','environment':'server'}], 'jars':[{'file':'nested/api.jar'}], 'depends':{'java':'>=25'}}
PARTS={'orig.class':b'class baseline','old.mixin.json':b'{}','nested/api.jar':b'stable dependency'}


def jar(p,patch=(),meta=META):
    with zipfile.ZipFile(p, 'w') as z:
        for name,val in dict(PARTS|dict(patch)).items():z.writestr(name,val)
        z.writestr('fabric.mod.json',json.dumps(meta))
    return p


class ComposeTest(unittest.TestCase):
    def test_exact_disjoint_prefixes_in_stable_zip(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d); base=jar(p/'b.jar')
            a=jar(p/'a.jar',{'bank.class':b'transaction'})
            b=jar(p/'bb.jar',{'bank.class':b'transaction','limb.class':b'arms','limb.mixin.json':b'{}','Wire.class':b'wire'},
                META|{'entrypoints':{'main':['Original','Wire']},'mixins':META['mixins']+['limb.mixin.json']})
            layers=[('cash',base,a,['bank.class'],digest(base),digest(a)),
                    ('limb',a,b,['limb.class','limb.mixin.json','Wire.class'],digest(a),digest(b))]
            for i in [1,2]: compose(base,digest(base),layers,p/f'o{i}.jar','0.14.6+26.4')
            self.assertEqual(digest(p/'o1.jar'),digest(p/'o2.jar'))
            with zipfile.ZipFile(p/'o1.jar') as z:
                self.assertEqual(z.read('bank.class'),b'transaction')
                m=json.loads(z.read('fabric.mod.json')); self.assertEqual(m['version'],'0.14.6+26.4')
                self.assertEqual(m['entrypoints']['main'],['Original','Wire'])
                self.assertEqual(m['mixins'],META['mixins']+['limb.mixin.json'])
                self.assertEqual(z.read('nested/api.jar'),PARTS['nested/api.jar'])

    def test_repacking_changed_prefix_does_not_mutate_source_zip_headers(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d); base=jar(p/'b.jar'); overlay=jar(p/'a.jar',{'orig.class':b'x'*401})
            plan=[('larger',base,overlay,['orig.class'],digest(base),digest(overlay))]
            self.assertTrue(compose(base,digest(base),plan,p/'out.jar','0.14.6+26.4'))
            with zipfile.ZipFile(p/'out.jar') as z:
                self.assertEqual(z.read('nested/api.jar'),PARTS['nested/api.jar'])
                self.assertEqual(z.read('orig.class'),b'x'*401)

    def test_reject_undeclared_override(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d); base=jar(p/'b.jar'); a=jar(p/'a.jar',{'orig.class':b'changed'})
            with self.assertRaisesRegex(ValueError,'allowlist'):
                compose(base,digest(base),[('cash',base,a,['bank.class'],digest(base),digest(a))],p/'o.jar','0.14.6+26.4')
            self.assertFalse((p/'o.jar').exists())

    def test_reject_collision_even_if_both_layers_use_approved_base(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d); base=jar(p/'b.jar'); a=jar(p/'a.jar',{'orig.class':b'first change'}); b=jar(p/'b2.jar',{'orig.class':b'other change'})
            with self.assertRaisesRegex(ValueError,'overlap'):
                compose(base,digest(base),[('cash',base,a,['orig.class'],digest(base),digest(a)),('limb',base,b,['orig.class'],digest(base),digest(b))],p/'o.jar','0.14.6+26.4')

    def test_reject_packaged_dependency_manifest_change(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d); base=jar(p/'b.jar'); a=jar(p/'a.jar',{'bank.class':b'x'},META|{'jars':[]})
            with self.assertRaisesRegex(ValueError,'jars'):
                compose(base,digest(base),[('cash',base,a,['bank.class'],digest(base),digest(a))],p/'o.jar','0.14.6+26.4')

    def test_accept_only_exact_intended_layer_version(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d); base=jar(p/'b.jar'); goods=jar(p/'goods.jar',{'expected.class':b'x'},META|{'version':'0.14.6+26.4'})
            bad=jar(p/'bad.jar',{'expected.class':b'x'},META|{'version':'0.19.0+26.4'})
            make=lambda overlay:[('shop',base,overlay,['expected.class'],digest(base),digest(overlay))]
            self.assertTrue(compose(base,digest(base),make(goods),p/'good-output.jar','0.14.6+26.4'))
            with self.assertRaisesRegex(ValueError,'version'):
                compose(base,digest(base),make(bad),p/'bad-output.jar','0.14.6+26.4')

    def test_reject_stale_layer_or_already_existing_release(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d); base=jar(p/'b.jar'); a=jar(p/'a.jar',{'bank.class':b'x'})
            with self.assertRaisesRegex(ValueError,'SHA'):
                compose(base,digest(base),[('cash',base,a,['bank.class'],digest(base),'0'*64)],p/'o.jar','0.14.6+26.4')
            out=p/'o.jar'; out.write_bytes(b'protected old artifact')
            with self.assertRaisesRegex(ValueError,'overwrite'):
                compose(base,digest(base),[('cash',base,a,['bank.class'],digest(base),digest(a))],out,'0.14.6+26.4')
            self.assertEqual(out.read_bytes(),b'protected old artifact')

if __name__=='__main__': unittest.main(verbosity=2)
