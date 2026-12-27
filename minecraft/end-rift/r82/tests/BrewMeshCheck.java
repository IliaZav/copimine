package me.copimine.client.brew;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import me.copimine.fabric.brew.*;

/** Exercise the in-world tools without submitting to a renderer. */
public final class BrewMeshCheck {
    static final Vec3 X=new Vec3(1,0,0),Z=new Vec3(0,0,1);
    static final BlockPos VAT=new BlockPos(4,72,5);
    static final Vec3 C=Vec3.atCenterOf(VAT);
    static BrewSteamState.StillView view(float p,int mask){
        var pipe=VAT.east();
        var barrel=pipe.east();
        var modules=List.of(new BrewWire.Receiver(barrel,BrewGraph.OUT_BARREL,.75f,0x5389cd),
            new BrewWire.Receiver(VAT.west(),BrewGraph.OUT_POWDER,.5f,0x72efff),
            new BrewWire.Receiver(VAT.above(2),BrewGraph.OUT_RACK,.8f,0x388045),
            new BrewWire.Receiver(VAT.south(),BrewGraph.OUT_PRESS,.5f,0xce6677));
        return new BrewSteamState.StillView(new BrewWire.StillFrame(VAT,List.of(VAT),List.of(pipe),
            List.of(),pipe,true,false,barrel,BrewGraph.OUT_BARREL,.75f,(byte)3,.9f,.6f,p,.7f,.1f,0x668811,
            4,false,true,false,3,1,2,7,mask,modules),0);
    }
    static void validate(List<?> faces)throws Exception{
        if(faces.isEmpty())throw new AssertionError("no geometry");
        for(var face:faces)for(String vertex:List.of("a","b","c","d")){
            var read=face.getClass().getDeclaredMethod(vertex);
            read.setAccessible(true);
            var p=(Vec3)read.invoke(face);
            if(!(p.distanceTo(C)<6))throw new AssertionError("disconnected vertex "+p);
        }
    }
    @SuppressWarnings({"rawtypes","unchecked"})
    public static void main(String[] args)throws Exception{
        int max=0;
        for(int i=1;i<=3;i++){
            List first=new ArrayList(),taken=new ArrayList();
            BrewLabClient.timing(first,C,X,Z,view(i/4f,0),10);
            BrewLabClient.timing(taken,C,X,Z,view(i/4f,1<<(i-1)),10);
            validate(first);validate(taken);
            if(first.size()<=taken.size()||taken.size()!=32)throw new AssertionError("stale cue");
        }
        var state=view(.25f,1);
        for(int t=0;t<=9;t++){
            List solid=new ArrayList(),light=new ArrayList();
            state.pressSlam=1-t/9f;
            BrewLabClient.module(solid,light,state,C.add(0,1,-2),t);
            validate(solid);validate(light);
            max=Math.max(max,solid.size()+light.size());
        }
        for(boolean heavy:new boolean[]{false,true}){
            for(int t=0;t<=40;t++){
                List smoke=new ArrayList(),light=new ArrayList();
                BrewLabClient.rupture(smoke,light,C.add(0,1,-2),C,t,heavy);
                if(t==40&&(!smoke.isEmpty()||!light.isEmpty()))throw new AssertionError("late smoke");
                if(t==4&&(smoke.size()<50||light.isEmpty()))throw new AssertionError("no breakup");
                if(smoke.size()+light.size()>450)throw new AssertionError("blast budget");
            }
        }
        System.out.println("BREW_MESH PASS modules=4 accents=3 pressTicks=9 maxModuleFaces="+max+" clientLaunched=false");
    }
}
