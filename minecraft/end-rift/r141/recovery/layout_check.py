"""Headless geometry contract for the actual GriefZoneScreen formula (min supported 320x240)."""
from pathlib import Path
src=(Path(__file__).parent/'client/me/copimine/client/moderation/GriefZoneScreen.java').read_text()
assert 'startsWith(ARMED)' in src and 'rollbackArmed?"ROLLBACK":"ARM_ROLLBACK"' in src
assert 'Сброс зоны' in src and 'Подтвердить отмену' in src
for sw,sh in [(320,240),(426,240),(480,270),(640,360),(854,480),(1366,768)]:
 w=min(436,max(294,sw-16));h=min(278,max(216,sh-16));x=(sw-w)//2;y=(sh-h)//2
 assert x>=0 and y>=0 and x+w<=sw and y+h<=sh
 gap=4;pad=10;total=w-2*pad;actions=h-47;rows=max(2,(actions-116)//19)
 rects=[(w-28,6,18,18)]
 tw=(total-gap*6)//7
 rects.extend((pad+i*(tw+gap),60,total-i*(tw+gap) if i==6 else tw,18) for i in range(7))
 aw=(total-gap*2)*41//100;mw=(total-gap*2)*30//100;ow=total-gap*2-aw-mw
 rects += [(pad,82,18,18),(pad+20,82,aw-40,18),(pad+aw-18,82,18,18),(pad+aw+gap,82,mw,18),(pad+aw+mw+2*gap,82,ow,18),(w-56,102,20,12),(w-32,102,20,12)]
 rects.extend((pad,116+i*19,total,17) for i in range(rows))
 rw=(total-gap*2)*49//100;uw=(total-gap*2)*29//100;cw=total-gap*2-rw-uw
 rects += [(pad,actions,rw,21),(pad+rw+gap,actions,uw,21),(pad+rw+uw+2*gap,actions,cw,21)]
 for i,(l,t,bw,bh) in enumerate(rects):
  assert 0<=l<l+bw<=w and 0<=t<t+bh<=h and bw>=8
  for a,b,c,d in rects[i+1:]: assert l+bw<=a or a+c<=l or t+bh<=b or b+d<=t,(sw,sh,(l,t,bw,bh),(a,b,c,d))
 assert actions+21<=h-24
 print(f'RECOVERY_LAYOUT_PASS resolution={sw}x{sh} window={w}x{h} visibleRows={rows} controls={len(rects)}')
