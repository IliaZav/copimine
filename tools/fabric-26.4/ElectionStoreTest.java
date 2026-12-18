package me.copimine.fabric.election;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Properties;
import java.util.UUID;

public final class ElectionStoreTest {
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("copimine-election-regression-");
        try{
            Path state=root.resolve("config").resolve("election.properties");
            expect(ElectionStore.read(state).isEmpty(),"new election");
            Properties first=new Properties();
            first.setProperty("phase","PRESIDENT");
            first.setProperty("history","1|Игрок|2000");
            ElectionStore.write(state,first);
            expect(first.equals(ElectionStore.read(state)),"committed state round-trip");

            // Moving onto a non-empty directory fails after staging the new state.
            Path blocked=Files.createDirectories(state.resolveSibling("blocked"));
            Path sentinel=blocked.resolve("sentinel");
            Files.writeString(sentinel,"old");
            Properties next=new Properties();
            next.setProperty("phase","IDLE");
            next.setProperty("history","1|Игрок|2000;2|Игрок2|3000");
            try{ElectionStore.write(blocked,next);throw new AssertionError("expected failed commit");}
            catch(IOException expected){}
            expect("old".equals(Files.readString(sentinel)),"failed destination preserved");
            expect(first.equals(ElectionStore.read(state)),"failed commit preserves committed election");
            try(var entries=Files.list(state.getParent())){
                expect(entries.noneMatch(path->path.getFileName().toString().endsWith(".tmp")),"no orphan temp");
            }
            ElectionStore.write(state,next);
            expect(next.equals(ElectionStore.read(state)),"subsequent atomic commit");

            UUID a=new UUID(0,1),b=new UUID(0,2),c=new UUID(0,3);
            expect(Ballot.count(List.of(a,a,b),false).winner().equals(a),"first round majority");
            expect(Ballot.count(List.of(a,a,b,c),false).finalists().equals(List.of(a,b,c)),"tie at runoff cutoff");
            expect(Ballot.count(List.of(a,a,b,c),true).winner().equals(a),"runoff plurality");
            expect(Ballot.count(List.of(a,b,c),true).finalists().equals(List.of(a,b,c)),"runoff ties remain open");
            expect(Ballot.count(List.of(),true).finalists().isEmpty(),"empty turnout");
            System.out.println("ElectionStoreTest PASS");
        }finally{
            try(var paths=Files.walk(root)){
                for(var path:paths.sorted(Comparator.reverseOrder()).toList())Files.delete(path);
            }
        }
    }

    private static void expect(boolean condition,String name){
        if(!condition)throw new AssertionError(name);
    }
}
