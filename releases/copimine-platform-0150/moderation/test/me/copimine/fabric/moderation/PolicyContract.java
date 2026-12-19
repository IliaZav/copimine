package me.copimine.fabric.moderation;

import java.nio.file.*;
import java.util.*;
import static me.copimine.fabric.moderation.ModerationPolicy.*;

public final class PolicyContract {
    static final String AIR="minecraft:air", STONE="minecraft:stone", BRICKS="minecraft:bricks";
    static final Key TARGET=new Key("minecraft:overworld",-8,64,5);
    static void need(boolean b,String s){if(!b)throw new AssertionError(s);}
    static Change change(long seq,Edit edit,String who,String before,String after,boolean ok) {
        return new Change(seq,1000L+seq,TARGET,edit,who,who,before,after,ok,0);
    }
    public static void main(String[] args)throws Exception{
        var original=change(1,Edit.BREAK,"builder",STONE,AIR,true);
        var placed=change(2,Edit.PLACE,"builder",AIR,BRICKS,true);
        var a=plan(List.of(placed,original),"builder",0).orElseThrow();
        need(a.original().equals(STONE)&&a.current().equals(BRICKS)&&a.observed()==2,"contiguous native build edits");
        var fresh=change(3,Edit.PLACE,"different",AIR,BRICKS,true);
        need(plan(List.of(fresh,placed,original),"builder",0).isEmpty(),"later different actor");
        need(!a.compatible(fresh,BRICKS),"ABA edit should invalidate preview even with same current state");
        need(!a.compatible(placed,AIR),"unexpected live state");
        need(a.compatible(placed,BRICKS),"unchanged preview");
        var touch=change(3,Edit.TOUCH,"",BRICKS,STONE,false);
        need(plan(List.of(touch,placed,original),"builder",0).isEmpty(),"piston/command/unknown action");
        need(plan(List.of(placed,original),"builder",2000).isEmpty(),"historical but before boot or selected cutoff");
        need(plan(List.of(change(4,Edit.BREAK,"builder","minecraft:chest[facing=north]",AIR,false)),"builder",0).isEmpty(),"containers");
        need(!stable("minecraft:stone[unexpected]")&&!stable("minecraft:glass_pane"),"unsafe state");
        need(stable("minecraft:stripped_spruce_log[axis=x]")&&!stable("minecraft:spruce_log[axis=z,extra=1]")
            &&!stable("minecraft:oak_door[axis=x]"), "strict safe orientation");
        boolean rejected=false;try{reason("broken\nreason");}catch(IllegalArgumentException ex){rejected=true;}
        need(rejected,"reason control characters");
        need(reason("  Нарушение правил  ").equals("Нарушение правил"),"trim reason");
        var dir=Path.of(args[0]);
        var file=dir.resolve("audit.jsonl");
        try(var log=new AppendLog<>(file,Change.class,Change::seq,Change::valid,8192L,row->{})){
            need(log.add(i->change(i,Edit.BREAK,"builder",STONE,AIR,true),false).seq()==1,"seq first");
            need(log.add(i->change(i,Edit.PLACE,"builder",AIR,BRICKS,true),true).seq()==2,"seq second");
        }
        byte[] old=Files.readAllBytes(file);
        var rows=new ArrayList<Change>();
        try(var log=new AppendLog<>(file,Change.class,Change::seq,Change::valid,8192L,rows::add)){
            need(rows.equals(List.of(original,placed)),"restart replay");
            log.add(i->change(i,Edit.TOUCH,"",BRICKS,STONE,false),true);
        }
        need(Arrays.equals(old,Arrays.copyOf(Files.readAllBytes(file),old.length)),"previous audit bytes unchanged");
        Path torn=dir.resolve("torn.jsonl");
        Files.write(torn,Arrays.copyOf(old,old.length-1));
        rejected=false;
        try(var ignored=new AppendLog<>(torn,Change.class,Change::seq,Change::valid,8192L,row->{})){
        }catch(java.io.IOException ex){rejected=true;}
        need(rejected,"torn log fail closed");
        var cap=dir.resolve("capacity.jsonl");
        try(var log=new AppendLog<>(cap,Change.class,Change::seq,Change::valid,10L,row->{})){
            rejected=false;
            try{log.add(i->change(i,Edit.BREAK,"builder",STONE,AIR,true),true);}catch(java.io.IOException ex){rejected=true;}
            need(rejected&&!log.healthy()&&Files.size(cap)==0,"oversize must not write partial");
        }
        System.out.println("COPIMINE_MODERATION_POLICY_PASS scope journal append restart stale-ABA before-cutoff containers malformed cap permissions-input");
    }
}
