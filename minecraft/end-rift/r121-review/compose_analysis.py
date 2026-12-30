from pathlib import Path
import sys,subprocess
from PIL import Image,ImageDraw,ImageFont
ff,overview,detail,out=sys.argv[1:];out=Path(out);assert not out.exists();meteor='meteor' in out.name.lower()
k=out.name.lower()
if 'beam' in k:title='I / Большой луч и открытое сердце';note='2 секунды подготовки и 20 секунд излучения. Справа показан открытый уязвимый центр.'
elif 'geyser' in k:title='II / '+('Линия гейзеров' if 'line' in k else 'Большой гейзер' if 'super' in k else 'Гейзеры под игроками');note='Положение и высота каждого выброса взяты из отдельного серверного каста.'
else:title='III / '+('Огненный шар и три метеора' if meteor else 'Цепи и разрыв стены');note='Три попадания оставляют настоящие блоки лавы и магмы.' if meteor else 'Звенья, захват кладки и струи из образовавшихся проёмов.'
im=Image.new('RGBA',(1440,540),(0,0,0,0));d=ImageDraw.Draw(im);d.rectangle((0,0,1440,49),fill=(28,36,45));d.rectangle((0,490,1440,540),fill=(28,36,45));d.line((959,0,959,540),fill=(120,135,150),width=2)
fonts=Path('C:/Windows/Fonts');f=lambda sz:ImageFont.truetype(str(fonts/'segoeui.ttf'),sz)
d.text((16,6),title,font=f(26),fill='white')
d.text((976,9),'Крупный план',font=f(22),fill='white');d.text((16,497),'Общий план: 10 участников. '+note,font=f(18),fill='white')
d.text((976,497),'Те же серверные тики, другая камера.',font=f(18),fill='white')
plate=out.with_suffix('.png');im.save(plate)
flt='[0:v]crop=960:440:0:44[a];[1:v]crop=480:440:240:44[b];[a][b]hstack=inputs=2,pad=1440:540:0:50[x];[x][2:v]overlay=shortest=1'
subprocess.run([ff,'-hide_banner','-loglevel','error','-n','-i',overview,'-i',detail,'-loop','1','-framerate','30','-i',str(plate),'-filter_complex',flt,'-r','30','-an','-vcodec','libx264','-preset','veryfast','-crf','18','-pix_fmt','yuv420p','-movflags','+faststart',str(out)],check=True)
