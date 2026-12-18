package me.copimine.client;

/** Deterministic models for the elite-only FX labels. Coordinates are relative to the cue. */
final class EliteGeometry {
    static final double TAU=2*Math.PI;
    static final P ZERO=new P(0,0,0), UP=new P(0,1,0), X=new P(1,0,0), Z=new P(0,0,1);
    record P(double x,double y,double z){
        P add(P p){return new P(x+p.x,y+p.y,z+p.z);}
        P sub(P p){return new P(x-p.x,y-p.y,z-p.z);}
        P mul(double k){return new P(x*k,y*k,z*k);}
        P cross(P p){return new P(y*p.z-z*p.y,z*p.x-x*p.z,x*p.y-y*p.x);}
        double norm(){return Math.sqrt(x*x+y*y+z*z);}
        P unit(){double n=norm();return n>1e-8?mul(1/n):ZERO;}
        boolean finite(){return Double.isFinite(x)&&Double.isFinite(y)&&Double.isFinite(z);}
    }
    interface Facets {void quad(P a,P b,P c,P d,int argb);}
    private EliteGeometry(){}

    static boolean supported(String label){
        return switch(label){
            case "elite_carrier_drop","elite_hunt_leap","elite_portal_guard","elite_portal_open",
                 "elite_portal_pulse","elite_portal_close","elite_obelisk_charge","elite_obelisk_reflect",
                 "elite_obelisk_break","elite_fog_shelter","elite_shade_contact","elite_fangs_warn",
                 "elite_fangs_hit","elite_spears_warn","elite_spear_launch","elite_spear_impact",
                 "elite_step_warn","elite_step_out","elite_step_in"->true;
            default->false;
        };
    }

    /** Payload (a,b,c) is a relative endpoint only for directional effects, never an inferred hit. */
    static void emit(String label,P payload,double progress,int rgb,Facets out){
        if(!supported(label)||!payload.finite()||!Double.isFinite(progress)||progress<0||progress>=1)return;
        double t=progress,live=Math.min(1,(1-t)*4);
        int color=rgba(rgb,(int)(216*live)), bright=rgba(blend(rgb,0xFFF3CF,.68),(int)(247*live));
        switch(label){
            case "elite_fangs_warn","elite_fangs_hit"->fangs(label.endsWith("hit"),payload,t,color,bright,out);
            case "elite_spears_warn","elite_spear_launch"->spears(label.endsWith("launch"),payload,t,color,bright,out);
            case "elite_step_warn","elite_step_out","elite_step_in"->step(label,t,color,bright,out);
            case "elite_portal_open","elite_portal_pulse","elite_portal_close"->portal(label,payload.x>.5,payload.y,t,color,bright,out);
            case "elite_fog_shelter"->shelter(payload.x,t,color,bright,out);
            case "elite_obelisk_charge"->obelisk(t,color,bright,out);
            case "elite_hunt_leap"->leap(payload,t,color,bright,out);
            case "elite_carrier_drop","elite_portal_guard"->shards(t,color,bright,out,1.35,2.1,7);
            case "elite_obelisk_break"->shards(t,color,bright,out,2.5,2.6,9);
            case "elite_obelisk_reflect","elite_spear_impact","elite_shade_contact"->shards(t,color,bright,out,.72,.92,6);
            default->{}
        }
    }

    private static void fangs(boolean hit,P clip,double t,int color,int bright,Facets out){
        double length=clip.norm();
        if(length<.1||length>32)return;
        P toward=clip.unit(),side=UP.cross(toward).unit();
        if(side.norm()<.5)return;
        P feet=UP.mul(-1.06);
        for(int s:new int[]{-1,1}){
            P rail=feet.add(side.mul(s*(hit?.74:.88)));
            pipe(out,rail,rail.add(clip),.035,.035,6,dim(color,hit?.7:.84));
        }
        // Each tooth is tethered to one point of the actual clipped segment.
        // Every tooth appears at contact; the crest then grows forward cosmetically.
        for(double distance=.8;distance<length;distance+=1.15){
            P base=feet.add(toward.mul(distance));
            double growth=hit?.68+.32*smooth(Math.min(1,Math.max(0,(t-distance/length*.14)*8))):.19+.13*t;
            if(growth<.01)continue;
            double toothRadius=hit?.16:.085;
            for(int s:new int[]{-1,1}){
                P root=base.add(side.mul(.65*s));
                P peak=base.add(side.mul(.31*s)).add(UP.mul(growth*(hit?1.57:1)));
                pipe(out,root,peak,toothRadius,.013,5,color);
                pipe(out,root.add(side.mul(s*.10)).add(UP.mul(.025)),peak,.029,.007,4,bright);
            }
        }
        P end=feet.add(clip);
        pipe(out,end.add(side.mul(-.87)),end.add(side.mul(.87)),.028,.028,5,dim(color,.7));
    }

    private static void spears(boolean launch,P clip,double t,int color,int bright,Facets out){
        double length=clip.norm();
        if(length<.08||length>32)return;
        P dir=clip.unit(),side=UP.cross(dir).unit();
        if(side.norm()<.5)side=X;
        if(!launch){
            // Central sight line ends exactly where the server clipped warning.
            pipe(out,ZERO,clip,.033,.016,7,dim(color,.64));
            for(int s:new int[]{-1,0,1}){
                P base=side.mul(s*(.29+.18*(1-t))).add(UP.mul((1-Math.abs(s))*.21));
                P tip=dir.mul(Math.min(length,.88+.40*t)).add(base);
                crystal(out,base,tip,.11+.025*t,color,bright);
            }
        }else{
            crystal(out,ZERO,clip,.18*(1-.45*t),color,bright);
            P normal=dir.cross(side).unit();
            for(int n=0;n<3;n++){
                double a=n*TAU/3+t*TAU;
                P rim=side.mul(.23*Math.cos(a)).add(normal.mul(.23*Math.sin(a)));
                pipe(out,rim,clip.mul(.62).add(rim.mul(.4)),.033,.008,5,dim(color,.54));
            }
        }
    }

    private static void step(String label,double t,int color,int bright,Facets out){
        boolean warn=label.equals("elite_step_warn"),outgoing=label.equals("elite_step_out");
        double r=warn?1.35:.33+.92*(outgoing?1-t:t),height=warn?1.9:2.55;
        for(int strand=0;strand<3;strand++){
            P last=null;
            for(int i=0;i<=12;i++){
                double u=i/12.,a=strand*TAU/3+u*(warn?.96:1.55)*TAU+t*(outgoing?-2.8:2.8);
                double waisted=r*(.54+.46*Math.abs(2*u-1));
                P next=new P(Math.cos(a)*waisted,.05+height*u,Math.sin(a)*waisted);
                if(last!=null)pipe(out,last,next,.036,.036,5,strand==0?bright:color);
                last=next;
            }
        }
        if(!warn)crystal(out,new P(0,.1,0),new P(0,height*.91,0),.24*(1-t)+.05,dim(color,.65),bright);
    }

    private static void portal(String label,boolean alongX,double fill,double t,int color,int bright,Facets out){
        boolean closing=label.equals("elite_portal_close"),pulse=label.equals("elite_portal_pulse");
        double expand=closing?1-.83*smooth(t):1;
        double charge=pulse?Math.max(.5,Math.min(1,fill)):1;
        P along=alongX?X:Z, across=alongX?Z:X;
        for(int side:new int[]{-1,1}){
            P last=null;
            for(int i=0;i<=20;i++){
                double theta=Math.PI*i/20;
                double x=Math.cos(theta)*3.35*expand;
                double y=.28+Math.sin(theta)*8.00*expand;
                double d=side*(.35+.30*Math.sin(theta)*Math.sin(t*TAU+theta*2.7));
                P next=along.mul(x).add(across.mul(d)).add(UP.mul(y));
                if(last!=null)pipe(out,last,next,.072,.062,6,side==1?bright:color);
                last=next;
                if(i%4==0&&i>0&&i<20){
                    P center=along.mul(x).add(UP.mul(y));
                    pipe(out,next,center,.04,.018,4,dim(color,.67));
                }
            }
        }
        for(int i=1;i<=5;i++){
            double theta=Math.PI*(i/6.);
            double x=Math.cos(theta)*2.65*expand,y=Math.sin(theta)*(1.3+5.6*charge)*expand;
            P center=along.mul(x).add(UP.mul(y+.33));
            P tip=center.add(UP.mul(.43+.12*Math.sin(i+TAU*t)));
            crystal(out,center.sub(across.mul(.17)),tip.add(across.mul(.23)),.11,dim(color,.77),bright);
        }
    }

    private static void shelter(double half,double t,int color,int bright,Facets out){
        if(half<.5||half>12)return;
        P[] base={new P(-half,-.6,-half),new P(half,-.6,-half),new P(half,-.6,half),new P(-half,-.6,half)};
        for(int i=0;i<4;i++){
            P p=base[i], q=base[(i+1)%4], top=UP.mul(2.95);
            // Open edges, not walls: all four raised corner beacons follow the server's real limits.
            pipe(out,p,p.add(top),.052,.036,6,bright);
            pipe(out,p,q,.04,.04,5,dim(color,.83));
            P upper=p.add(top), upperNext=q.add(top);
            pipe(out,upper,upper.mul(.77).add(upperNext.mul(.23)),.033,.02,5,color);
            pipe(out,upper.mul(.23).add(upperNext.mul(.77)),upperNext,.02,.033,5,color);
        }
        double hi=1.86+.12*Math.sin(TAU*t);
        crystal(out,new P(0,.55,0),new P(0,hi,0),.17,dim(color,.78),bright);
    }

    private static void obelisk(double t,int color,int bright,Facets out){
        for(int orbit=0;orbit<2;orbit++){
            double a=orbit*Math.PI/2+t*1.95,r=.73-.23*t;
            P u=new P(Math.cos(a),0,Math.sin(a)),v=new P(-.34*Math.sin(a),.94,.34*Math.cos(a));
            P first=u.mul(r),last=first;
            for(int i=1;i<=18;i++){
                double w=i*TAU/18;
                P next=u.mul(r*Math.cos(w)).add(v.mul(r*Math.sin(w)));
                pipe(out,last,next,.043,.039,6,orbit==0?color:bright);last=next;
            }
        }
        crystal(out,new P(0,-.52,0),new P(0,.67,0),.20+.13*t,color,bright);
    }

    private static void leap(P vector,double t,int color,int bright,Facets out){
        P dir=new P(vector.x,0,vector.z).unit();
        if(dir.norm()<.5)return;
        P side=UP.cross(dir);
        for(int s:new int[]{-1,1}){
            P tail=side.mul(.42*s).sub(dir.mul(.54+.29*t));
            P mid=side.mul(.38*s).add(dir.mul(.21)).add(UP.mul(.46));
            P head=side.mul(.19*s).add(dir.mul(.94)).add(UP.mul(.71));
            pipe(out,tail,mid,.044,.058,6,dim(color,.6));
            crystal(out,mid,head,.085,color,bright);
        }
    }

    private static void shards(double t,int color,int bright,Facets out,double r,double h,int count){
        double ease=smooth(t);
        for(int i=0;i<count;i++){
            double a=i*TAU/count+(i%2)*.18+t*.5;
            P rad=new P(Math.cos(a),0,Math.sin(a)),side=UP.cross(rad);
            P center=rad.mul(.22+ease*r*(.61+.28*(i%3)/2.)).add(UP.mul(h*Math.sin(Math.PI*(.11+ease*.82))*(.48+i%4*.11)));
            double f=.48+.34*(1-t);
            P low=center.sub(UP.mul(.31*f)).sub(rad.mul(.16*f));
            P high=center.add(UP.mul(.33*f)).add(rad.mul(.23*f)).add(side.mul(.13*Math.sin(i)));
            crystal(out,low,high,.13*f,color,bright);
        }
    }

    private static void crystal(Facets out,P a,P b,double width,int rim,int pale){
        P middle=a.add(b.sub(a).mul(.47));
        pipe(out,a,middle,.009,width,5,rim);
        pipe(out,middle,b,width,.009,5,pale);
    }

    // A circular cross section, swept in an orthonormal local frame; every
    // side is a real outward face (not a billboard with fake shading).
    private static void pipe(Facets out,P from,P to,double lo,double hi,int sides,int color){
        P axis=to.sub(from).unit();
        if(axis.norm()<.5)return;
        P u=axis.cross(Math.abs(axis.y)>.9?X:UP).unit(),v=axis.cross(u);
        P d=u;
        for(int i=1;i<=sides;i++){
            double a=i*TAU/sides;
            P n=u.mul(Math.cos(a)).add(v.mul(Math.sin(a)));
            out.quad(from.add(d.mul(lo)),from.add(n.mul(lo)),to.add(n.mul(hi)),to.add(d.mul(hi)),
                     shade(color,i%3==0?.72:i%3==1?.91:1));
            d=n;
        }
    }

    private static double smooth(double v){return v*v*(3-2*v);}
    private static int rgba(int rgb,int alpha){return (alpha<<24)|(rgb&0xFFFFFF);}
    private static int dim(int argb,double f){return rgba(argb,(int)((argb>>>24)*f));}
    private static int shade(int argb,double k){
        return rgba(blend(0,argb,k),argb>>>24);
    }
    private static int blend(int first,int second,double amount){
        int result=0;
        for(int s=0;s<24;s+=8)
            result|=(int)Math.round(((first>>s)&255)*(1-amount)+((second>>s)&255)*amount)<<s;
        return result;
    }
}
