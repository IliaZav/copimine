"""Build, never install, the CopiMine Black vhost from the verified legacy vhost."""
from argparse import ArgumentParser
from pathlib import Path
import re

INCLUDES=('copimine-black-public.conf','copimine-black-retain-readonly.conf','copimine-legacy-cm.conf')


def cutover(original):
    blocks=list(re.finditer(r'^server[ \t]*\{\n[\s\S]*?^\}',original,re.MULTILINE))
    canonical=[b for b in blocks if re.search(r'^\s*server_name\s+copimine\.ru;\s*$',b[0],re.MULTILINE)]
    if len(canonical)!=1:raise ValueError('Expected exactly one canonical server_name copimine.ru.')
    b=canonical[0]; lines=b[0]
    if not re.search(r'listen\s+443\s+ssl',lines) or 'location ^~ /assets/' not in lines:
        raise ValueError('Expected live TLS and versioned downloads alias.')
    for loc in ('/api/','/'):
        pattern=r'^    location '+re.escape(loc)+r' \{\n(?P<body>(?:^        [^\n]*\n)+)^    \}\n'
        matches=list(re.finditer(pattern,lines,re.MULTILINE))
        if len(matches)!=1 or 'proxy_pass http://127.0.0.1:8001;' not in matches[0]['body']:
            raise ValueError('Unexpected old upstream for '+loc+'; no text generated.')
        lines=lines[:matches[0].start()]+lines[matches[0].end():]
    result=lines[:-1]+''.join('    include /etc/nginx/snippets/'+x+';\n' for x in INCLUDES)+'}'
    return original[:b.start()]+result+original[b.end():]


def main():
    p=ArgumentParser(description=__doc__);p.add_argument('old',type=Path);p.add_argument('candidate',type=Path)
    a=p.parse_args()
    if a.old.resolve()==a.candidate.resolve():p.error('Refusing to overwrite the input vhost.')
    a.candidate.write_text(cutover(a.old.read_text()))


if __name__=='__main__':main()
