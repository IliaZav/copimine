package me.copimine.client;
import java.util.*;import static me.copimine.client.RiftProjectileMesh.*;
/** Same original artist six cut-crystal elements as rift_charge.json, with actual texture color sample per face. */
final class VoidModels{
 static Mesh hull(Mesh old,String name){if(!"CHEST".equals(name)&&!"FAN".equals(name))return old;double s="CHEST".equals(name)?.176:.066;var v=new ArrayList<Vertex>();var f=new ArrayList<Quad>();
  box(v,f,s,6,1,6,9,5,10,-0.3926990817,0xFF524c5a);
  box(v,f,s,4,4,5,11,10,11,-0.3926990817,0xFF524c5a);
  box(v,f,s,7,4.2,4.88,9,10.2,5.2,-0.3926990817,0xFFa483b5);
  box(v,f,s,6,9,6,10,13,10,-0.3926990817,0xFFa483b5);
  box(v,f,s,7,12.5,7,9,15,9,-0.3926990817,0xFF524c5a);
  box(v,f,s,3,5,6,5,7,9,-0.3926990817,0xFFa483b5);
 return new Mesh(v,f);}
 static void box(List<Vertex>v,List<Quad>f,double s,double x0,double y0,double z0,double x1,double y1,double z1,double ang,int col){int start=v.size();for(int i=0;i<8;i++){double x=((i&1)==0?x0:x1)-8,y=((i&2)==0?y0:y1)-8,z=((i&4)==0?z0:z1)-8;double a=x*Math.cos(ang)-y*Math.sin(ang),b=x*Math.sin(ang)+y*Math.cos(ang);v.add(new Vertex(new Point(a*s,-z*s,b*s),col));}
 for(int[] q:new int[][]{{0,2,3,1},{5,7,6,4},{4,6,2,0},{1,3,7,5},{4,0,1,5},{2,6,7,3}}){Point p=v.get(start+q[0]).point(),n=v.get(start+q[1]).point().sub(p).cross(v.get(start+q[3]).point().sub(p)).unit();f.add(new Quad(start+q[0],start+q[1],start+q[2],start+q[3],n,.65+.35*Math.max(0,n.dot(new Point(.38,.84,.38).unit()))));}}
}