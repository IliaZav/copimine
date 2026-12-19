"""Offline-only assembly; never communicates with or writes to the live site."""
from argparse import ArgumentParser
from pathlib import Path
import hashlib
import json

BASE_COMMIT="16576f67f1249f7f88bf6113aed6a20bd2bb53e7"
BASE_INDEX="9f420e2f51cf1fe77283226c8fb8061a7b35910b9f57f2575afe95abfc97243e"
BASE_BUNDLE="bf3363be9d11475557aeb60c5ac93011fbb5ff6020db2ec19b91c9ef8539fd25"
NEW_BUNDLE="347bf194d7e47c921529354196c91cff6935ba13b7b59d60b50537b59e82236c"

def digest(data):
    return hashlib.sha256(data).hexdigest()

def asset(sha):
    return "/assets/js/app-bundle.dark-"+sha[:12]+".js"

def rewrite(index,old_url,new_url):
    old=('src="'+old_url+'"').encode()
    new=('src="'+new_url+'"').encode()
    if index.count(old)!=1 or new in index:
        raise ValueError("Expected one current fingerprinted script reference")
    return index.replace(old,new,1)

def stage(old_index_path,new_bundle_path,dest):
    old_index=old_index_path.read_bytes()
    bundle=new_bundle_path.read_bytes()
    if digest(old_index)!=BASE_INDEX or digest(bundle)!=NEW_BUNDLE:
        raise ValueError("Input no longer matches pinned 16576f6 site shell/candidate; restage from verified baseline")
    if dest.exists():
        raise ValueError("Use a new offline output directory")
    url=asset(NEW_BUNDLE)
    index=rewrite(old_index,asset(BASE_BUNDLE),url)
    if rewrite(index,url,asset(BASE_BUNDLE))!=old_index:
        raise ValueError("Index changed outside one script reference")
    dest.mkdir()
    target=dest/url.lstrip("/")
    target.parent.mkdir(parents=True)
    target.write_bytes(bundle)
    (dest/"index.html").write_bytes(index)
    manifest={"baseCommit":BASE_COMMIT,"baselineIndexSha256":BASE_INDEX,
            "indexSha256":digest(index),"bundleSha256":NEW_BUNDLE,"bundleUrl":url}
    (dest/"manifest.json").write_text(json.dumps(manifest,indent=2)+"\n",encoding="utf-8")
    print(json.dumps(manifest,indent=2))

if __name__=="__main__":
    p=ArgumentParser(description=__doc__)
    p.add_argument('--live-index',type=Path,required=True)
    p.add_argument('--candidate-bundle',type=Path,required=True)
    p.add_argument('--output',type=Path,required=True)
    a=p.parse_args()
    stage(a.live_index,a.candidate_bundle,a.output)
