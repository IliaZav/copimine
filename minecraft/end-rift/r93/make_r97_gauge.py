"""Generate deterministic, original pixel-art pressure dial contacts, no downloaded art."""
from pathlib import Path
from PIL import Image,ImageDraw
from math import cos,sin,pi
def render():
 n=32; atlas=Image.new('RGBA',(n*8,n*8),(0,0,0,0))
 for frame in range(64):
  im=Image.new('RGBA',(n,n),'#2c2620');d=ImageDraw.Draw(im);d.rectangle((1,1,30,30),fill='#604c30');d.line((2,2,28,2),fill='#a98750');d.line((2,2,2,28),fill='#96713f');d.rectangle((3,3,28,28),fill='#302f2a')
  perimeter=[(8,3),(23,3),(27,7),(28,8),(28,23),(24,27),(22,28),(9,28),(5,25),(3,22),(3,9)]
  d.polygon(perimeter,fill='#c0b292');d.polygon([(9,4),(22,4),(27,9),(27,22),(22,27),(9,27),(4,22),(4,10)],fill='#e8dfc7')
  for x,y in ((2,2),(28,2),(2,28),(28,28)):d.rectangle((x,y,x+1,y+1),fill='#4c473a');d.point((x,y),fill='#ac9c78')
  x0,y0=15.5,19
  def pt(a,r):return (round(x0+r*cos(a)),round(y0-r*sin(a)))
  for i in range(13):
   a=pi*(1.15-i*1.30/12); col='#a63d22' if i>=9 else '#3a3933';d.line((pt(a,10.5),pt(a,9 if i%3 else 7.6)),fill=col,width=1 if i%3 else 2)
  d.rectangle((12,24,19,24),fill='#bdaf92');d.line((13,25,18,25),fill='#c9bda4')
  a=pi*(1.15-frame*1.30/63); x,y=pt(a,9.3); sx,sy=-sin(a),-cos(a)
  d.polygon([(round(x0-1.6*sx),round(y0-1.6*sy)),(x,y),(round(x0+1.6*sx),round(y0+1.6*sy))],fill='#4d2020')
  d.line(((round(x0),round(y0)),(x,y)),fill='#c12f20',width=2);d.point((x,y),fill='#6f2018')
  d.rectangle((14,17,17,20),fill='#35322c');d.rectangle((15,18,16,19),fill='#bd965d');atlas.paste(im,((frame%8)*n,(frame//8)*n))
 return atlas
if __name__=='__main__':render().save(Path(__file__).parent/'assets/copimine/textures/brew/pressure_scale.png',optimize=True)
