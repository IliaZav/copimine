package me.copimine.client.hud;

public final class GuardianHudModelTest {
    static final long NOW=2_000_000_000L;
    static void check(boolean ok,String context){if(!ok)throw new AssertionError(context);}
    static GuardianHudModel.Base base(long generation,long tick,int form,float ratio){
        return new GuardianHudModel.Base(generation,tick,8,form,1,ratio);
    }
    static GuardianHudModel.Detail detail(long generation,long tick,int form,float hp,float max,int protection,long now){
        return new GuardianHudModel.Detail(generation,tick,form,hp,max,protection,now);
    }
    public static void main(String[] args){
        var b=base(11,99,3,.18f);
        var valid=detail(11,99,3,1440,8000,0,NOW);
        var v=GuardianHudModel.resolve(b,valid,NOW);
        check(v!=null&&v.fill(100)==18&&v.hp()==1440&&v.max()==8000&&v.protection()==0,"actual final HP and active vulnerability");
        check(GuardianHudModel.decorCount(11,new GuardianHudModel.Decor(11,7,NOW),NOW)==7,"accepted structural anchors only");
        check(GuardianHudModel.decorCount(11,new GuardianHudModel.Decor(10,7,NOW),NOW)==-1,"reject obsolete scene generation");
        check(GuardianHudModel.decorCount(11,new GuardianHudModel.Decor(11,7,NOW),NOW+GuardianHudModel.DECOR_TTL_NANOS+1)==-1,"hide expired structural anchors");
        check(GuardianHudModel.resolve(b,detail(11,99,3,1440,8000,1,NOW),NOW).protection()==1,"phase transition lock");
        check(GuardianHudModel.resolve(b,valid,NOW+GuardianHudModel.TTL_NANOS+1).protection()==-1,"expired detail is hidden");
        check(GuardianHudModel.resolve(base(12,99,3,.18f),valid,NOW).hp()==-1,"generation mismatches");
        check(GuardianHudModel.resolve(base(11,100,3,.18f),valid,NOW).hp()==-1,"tick mismatches");
        check(GuardianHudModel.resolve(base(11,99,2,.18f),valid,NOW).hp()==-1,"phase mismatches");
        check(GuardianHudModel.resolve(base(11,99,3,.17f),valid,NOW).hp()==-1,"same-tick accepted damage invalidates previous detail");
        check(GuardianHudModel.resolve(b,detail(11,99,3,9000,8000,0,NOW),NOW).hp()==-1,"malformed excessive health");
        check(GuardianHudModel.resolve(b,detail(11,99,3,1440,8000,2,NOW),NOW).hp()==-1,"unsupported arbitrary shield flag");
        check(GuardianHudModel.resolve(b,detail(11,99,3,1440,8000,0,NOW+1),NOW).hp()==-1,"interleaved invalid time");
        check(GuardianHudModel.resolve(base(11,99,3,.0001f),null,NOW).fill(106)==1,"one pixel at real nonzero HP");
        check(GuardianHudModel.resolve(base(11,99,0,1f),null,NOW).fill(106)==106,"full health no overdraw");
        check(GuardianHudModel.resolve(base(11,99,3,0f),valid,NOW)==null,"no stale bar on zero HP");
        check(GuardianHudModel.resolve(base(0,99,3,.18f),valid,NOW)==null,"reset generation");
        check(GuardianHudModel.resolve(base(11,99,3,Float.NaN),valid,NOW)==null,"malformed ratio");
        check(GuardianHudModel.resolve(new GuardianHudModel.Base(11,99,7,3,1,.18f),valid,NOW)==null,"do not replace VII");
        check(GuardianHudModel.resolve(new GuardianHudModel.Base(11,99,8,3,4,.18f),valid,NOW)==null,"no boss flag while cinematic ends");
        check(GuardianHudModel.layout(320,240,0,false).y()==8,"balanced top rail");
        check(GuardianHudModel.layout(320,240,20,false).y()==88,"count only four actual vanilla rows");
        check(GuardianHudModel.layout(320,240,1,false).y()>17,"not overlapping vanilla even one row");
        check(GuardianHudModel.layout(320,240,0,true).y()>=70,"defensive objective gutter");
        check(GuardianHudModel.layout(96,90,10,false)==null,"very tiny UI avoids overlap");
        check(GuardianHudModel.layout(854,480,0,false).width()==334,"wide GUI cap");
        for(int w=104;w<=900;w+=11){
            var box=GuardianHudModel.layout(w,240,0,false);
            check(box!=null&&box.x()>=7&&box.x()+box.width()<=w-7,"full rect on screen");
        }
        System.out.println("GUARDIAN_HUD_MODEL_PASS health=exact storage=expired phase=4 layouts=73");
    }
}
