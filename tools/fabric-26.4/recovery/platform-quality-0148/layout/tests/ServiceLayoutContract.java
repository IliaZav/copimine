package me.copimine.fabric.platform;

public final class ServiceLayoutContract {
    private static final String VALID="""
        schema=1
        id=spawn-service-row-20261219
        mode=apply
        dimension=minecraft:overworld
        bank=-4,64,20
        shop=-3,64,20
        tribune=-2,64,20
        """;
    private static void demand(boolean b,String m){if(!b)throw new AssertionError(m);}
    private static void reject(String in){try {ServiceLayoutPlan.parse(in);}catch(IllegalArgumentException right){return;}throw new AssertionError("accepted an unsafe layout plan");}
    public static void main(String[] args){
        var a=ServiceLayoutPlan.parse(VALID);
        var checked=ServiceLayoutPlan.parse(VALID.replace("mode=apply","mode=check"));
        demand(a.mode()!=checked.mode()&&a.marker().equals(checked.marker()),"check mode must not change the scoped identity");
        demand(a.footprint().size()==18&&a.approach().size()==15&&a.targets().size()==3,"footprint");
        demand(a.bank().chunkX()==-1&&a.bank().chunkZ()==1&&a.approach().stream().allMatch(p->p.chunkX()==-1&&p.chunkZ()==1),"negative chunk indices");
        reject(VALID+"bank=-4,64,20\n");reject(VALID+"extra=test\n");reject(VALID.replace("minecraft:overworld","minecraft:the_end"));
        reject(VALID.replace("shop=-3,64,20","shop=-3,65,20"));
        reject(VALID.replace("bank=-4,64,20","bank=-4,64,16").replace("shop=-3,64,20","shop=-3,64,16").replace("tribune=-2,64,20","tribune=-2,64,16"));
        reject(VALID.replace("mode=apply","mode=erase"));reject(VALID.replace("tribune=-2,64,20","tribune=2999999999,64,20"));
        System.out.println("SERVICE_LAYOUT_PLAN_PASS exactFootprint=18 sameChunk=true strictVersion=true modeCheckOrApply=true");
    }
}
