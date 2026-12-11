"""Re-pin CopiMineEndEvent after the integration merge rebuild.

The integrated tree (mobile branch + our Kagune/grab diagnostics) compiles to a
new artifact, so the locked candidate digest, the own-plugin inventory and the
test pins must move together. CopiMineDungeon is byte-identical and untouched.

Usage: python .opencode_tmp_repin.py
"""

import hashlib
import json
import re
from pathlib import Path

ROOT = Path(r'C:/Users/zavod/.codex/worktrees/end-rift-v7-integration-20261210')
JAR = ROOT / 'build/minecraft-26.3/plugins/jars/CopiMineEndEvent-26.3.jar'
LOCK = ROOT / 'tools/minecraft-26.3/server-plugins.lock.json'
INVENTORY = ROOT / 'docs/end-rift/final-26.3/OWN_PLUGIN_INVENTORY.json'
TEST = ROOT / 'tests/test_minecraft_migration_server_plugins.py'


def digest(path, algorithm):
    return hashlib.new(algorithm, path.read_bytes()).hexdigest()


def main():
    sha256 = digest(JAR, 'sha256')
    sha512 = digest(JAR, 'sha512')
    size = JAR.stat().st_size

    lock = json.loads(LOCK.read_text(encoding='utf-8'))
    for entry in lock.get('modules', []) + lock.get('unchangedBaseline', []):
        if entry.get('pluginName') != 'CopiMineEndEvent':
            continue
        candidate = entry['candidate']
        previous = candidate['sha256']
        if previous != sha256:
            candidate['replaceSha256'] = list(dict.fromkeys(
                [previous] + [v for v in candidate.get('replaceSha256', []) if v != sha256]))
        candidate['sha256'] = sha256
        candidate['sha512'] = sha512
        candidate['size'] = size
        print('lock', previous[:12], '->', sha256[:12], size, len(candidate['replaceSha256']))
        reps = candidate['replaceSha256']
    LOCK.write_text(json.dumps(lock, indent=2, ensure_ascii=False) + '\n', encoding='utf-8')

    inventory = json.loads(INVENTORY.read_text(encoding='utf-8'))
    for entry in inventory['plugins']:
        if entry.get('name') != 'CopiMineEndEvent':
            continue
        entry['candidateSha256'] = sha256
        entry['sha256'] = sha256
    INVENTORY.write_text(json.dumps(inventory, indent=2, ensure_ascii=False) + '\n', encoding='utf-8')

    text = TEST.read_text(encoding='utf-8')
    head = text.index('def test_end_event_26_3_candidate_tracks_and_installs_the_real_target_jar()')
    head_end = text.index('\n', head) + 1
    region_start = head_end
    region_end = text.index('def test_active_26_3_plugin_directory_matches_the_unique_locked_inventory()')
    region = text[region_start:region_end]

    region = re.sub(r"    assert candidate\['size'\]==\d+",
                    f"    assert candidate['size']=={size}", region, count=1)
    region = re.sub(r"    assert candidate\['sha256'\]=='[0-9a-f]+'",
                    f"    assert candidate['sha256']=='{sha256}'", region, count=1)
    region = re.sub(r"    assert candidate\['sha512'\]=='[0-9a-f]+'",
                    f"    assert candidate['sha512']=='{sha512}'", region, count=1)

    block_start = region.index("    assert candidate['replaceSha256'][0]==")
    block_end = region.index("    assert candidate['apiVersion']=='26.3'")
    block = ''.join(f"    assert candidate['replaceSha256'][{i}]=='{h}'\n" for i, h in enumerate(reps))
    block += f"    assert len(candidate['replaceSha256'])=={len(reps)}\n"
    region = region[:block_start] + block + region[block_end:]

    open_tag = "    assert candidate['replaceSha256']==[\n"
    lit_start = region.index(open_tag)
    lit_end = region.index("\n    ]\n", lit_start)
    region = (region[:lit_start] + open_tag
              + ''.join(f"        '{h}',\n" for h in reps) + '    ]' + region[lit_end + len("\n    ]"):])

    marker = text.index("'CopiMineEndEvent':('")
    entry_end = text.index(')', marker) + 1
    text = (text[:marker]
            + f"'CopiMineEndEvent':('{sha256}',\n                            '{sha512}',{size})"
            + text[entry_end:])

    TEST.write_text(text[:region_start] + region + text[region_end:], encoding='utf-8', newline='')
    print('pinned', sha256[:12], size, len(reps))


if __name__ == '__main__':
    main()
