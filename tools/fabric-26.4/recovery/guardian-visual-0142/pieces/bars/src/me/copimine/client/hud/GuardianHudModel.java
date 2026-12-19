package me.copimine.client.hud;

/** Presentation math; always defer to the legacy signed encounter snapshot. */
public final class GuardianHudModel {
    public static final long TTL_NANOS=1_600_000_000L;
    static final long DECOR_TTL_NANOS=10_000_000_000L;
    static final int PANEL_H=34;
    private GuardianHudModel(){}

    public record Base(long generation,long time,int wave,int form,int flags,float ratio){}
    public record Detail(long generation,long time,int form,float hp,float max,int protection,long receivedAt){}
    public record Decor(long generation,int anchors,long receivedAt){}
    public record View(int form,float ratio,float hp,float max,int protection) {
        public int fill(int width){
            if(width<=0 || ratio<=0)return 0;
            return Math.clamp(Math.round(width*ratio),1,width);
        }
        public int percent(){return Math.clamp(Math.round(ratio*100),1,100);}
    }
    public record Layout(int x,int y,int width){}

    public static View resolve(Base b,Detail d,long now){
        if(b.generation()<=0||b.wave()!=8||b.form()<0||b.form()>3||(b.flags()&1)==0
                ||!Float.isFinite(b.ratio())||b.ratio()<=0||b.ratio()>1)return null;
        if(d!=null&&d.generation()==b.generation()&&d.time()==b.time()&&d.form()==b.form()
                &&now-d.receivedAt()>=0&&now-d.receivedAt()<=TTL_NANOS
                &&Float.isFinite(d.hp())&&Float.isFinite(d.max())&&d.max()>0&&d.hp()>0&&d.hp()<=d.max()
                &&Math.abs(d.hp()/d.max()-b.ratio())<=1e-6f
                &&d.protection()>=0&&d.protection()<=1){
            return new View(b.form(),b.ratio(),d.hp(),d.max(),d.protection());
        }
        return new View(b.form(),b.ratio(),-1,-1,-1);
    }
    public static int decorCount(long generation,Decor d,long now){
        if(d==null||generation<=0||generation!=d.generation()||d.anchors()<0||d.anchors()>8
                ||now-d.receivedAt()<0||now-d.receivedAt()>DECOR_TTL_NANOS)return -1;
        return d.anchors();
    }
    public static Layout layout(int width,int height,int vanillaCount,boolean objective) {
        if(width<104||height<100)return null;
        int w=Math.min(334,width-16);
        // 26.4 draws vanilla bars at y=12, step 19, and stops when the next
        // y would reach H/3 (always at least one bar when the list is nonempty).
        int visible=Math.clamp(vanillaCount,0,Math.max(1,(height/3-12+18)/19));
        int y=visible==0?8:12+visible*19;
        if(objective)y=Math.max(70,y);
        if(y+PANEL_H>height/2+6)return null;
        return new Layout((width-w)/2,y,w);
    }
}
