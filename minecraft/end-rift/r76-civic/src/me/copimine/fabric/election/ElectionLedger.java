package me.copimine.fabric.election;

import com.google.gson.Gson;
import java.util.*;

/** Appendix to the native election snapshot: no individual ballot is copied here. */
final class ElectionLedger {
    private static final Gson JSON = new Gson();
    private static final int MAX_DRAFTS_PER_TERM = 5;
    static final long TERM_MS = 14L * 24 * 60 * 60 * 1000;
    record Request(UUID operationId,String actor,String source,long expectedRevision,String action,UUID subject,String reason){}
    record Reply(String operationId,long revision,int cycle,String phase,String action){}
    record Entry(long revision,long time,String actor,String source,String action,String subject,String reason){}
    record Operation(Request request,Reply reply){}
    record Tally(String name,int votes){}
    record Round(int cycle,int round,String outcome,int turnout,List<Tally> totals,long time){
        Round { totals=List.copyOf(totals); }
    }
    record Decision(String outcome,UUID winner,List<UUID> finalists,List<Tally> totals,int turnout){
        Decision { finalists=List.copyOf(finalists);totals=List.copyOf(totals); }
    }
    record Mandate(UUID id,int cycle,String title,String body,String status,long createdAt){}
    record View(String id,String title,String body,String status,long createdAt){}
    record Data(long revision,List<Entry> audit,List<Round> rounds,Map<UUID,Operation> operations,
                List<Mandate> mandates, Decision pending){}
    private long revision;
    private final List<Entry> audit=new ArrayList<>();
    private final List<Round> rounds=new ArrayList<>();
    private final LinkedHashMap<UUID,Operation> operations=new LinkedHashMap<>();
    private final List<Mandate> mandates=new ArrayList<>();
    private Decision pending;
    long revision(){return revision;}
    Decision pending(){return pending;}
    void clearDecision(){pending=null;}
    void step(){revision=Math.incrementExact(revision);}
    static boolean reason(String s){
        return s!=null&&s.strip().length()>=5&&s.strip().length()<=200
            &&s.codePoints().noneMatch(Character::isISOControl);
    }
    static boolean statement(String s,int min,int max){
        return s!=null&&s.strip().length()>=min&&s.strip().length()<=max
            &&s.codePoints().noneMatch(Character::isISOControl);
    }
    Operation prior(UUID op){return operations.get(op);}
    Reply commitAdmin(Request request,int resultCycle,String resultPhase,long now){
        step();
        audit.add(new Entry(revision,now,request.actor(),request.source(),request.action(),
                request.subject()==null?"":request.subject().toString(),request.reason()));
        var reply=new Reply(request.operationId().toString(),revision,resultCycle,resultPhase,request.action());
        operations.put(request.operationId(),new Operation(request,reply));return reply;
    }
    void commitGame(String actor,String action,String subject,String reason,long now){
        step();audit.add(new Entry(revision,now,actor,"game",action,subject,reason));
    }
    void count(int cycle,int round,Map<UUID,String> names,Collection<UUID> votes,long now){
        var counts=new HashMap<UUID,Integer>();
        votes.forEach(id->counts.merge(id,1,Integer::sum));
        if(!names.keySet().containsAll(counts.keySet()))throw new IllegalStateException("unknown tally subject");
        var totals=names.entrySet().stream()
                .map(e->new Tally(e.getValue(),counts.getOrDefault(e.getKey(),0)))
                .sorted(Comparator.comparingInt(Tally::votes).reversed().thenComparing(Tally::name)).toList();
        var result=Ballot.count(votes,round>1);
        String outcome=votes.isEmpty()?"NO_VOTES":result.winner()==null?"RUNOFF":"WINNER_PENDING";
        pending=new Decision(outcome,result.winner(),result.finalists(),totals,votes.size());
    }
    void seal(int cycle,int round,String outcome,long now){seal(cycle,round,outcome,now,0);}
    void seal(int cycle,int round,String outcome,long now,int priorTurnout){
        var decision=pending;
        boolean annulled=Objects.equals(outcome,"ANNULLED");
        String status=annulled&&decision!=null&&decision.outcome().equals("NO_VOTES")?"NO_VOTES":outcome;
        rounds.add(new Round(cycle,round,status,decision==null?priorTurnout:decision.turnout(),
                decision==null||annulled?List.of():decision.totals(),now));
        if(annulled)pending=null;
    }
    List<Round> recentRounds(){
        var out=new ArrayList<>(rounds.subList(Math.max(0,rounds.size()-48),rounds.size()));
        Collections.reverse(out);return List.copyOf(out);
    }
    List<Entry> auditBefore(long before){
        return audit.reversed().stream().filter(e->before<=0||e.revision()<before).limit(40).toList();
    }
    boolean canDraft(int cycle){
        return canDraft(cycle,MAX_DRAFTS_PER_TERM);
    }
    boolean canDraft(int cycle,int maxDrafts){
        return mandates.stream().filter(m->m.cycle()==cycle).count()<Math.max(1,maxDrafts)
            &&mandates.stream().noneMatch(m->m.cycle()==cycle&&m.status().equals("DRAFT"));
    }
    UUID draft(int cycle,String title,String body,long now){
        return draft(cycle,title,body,now,MAX_DRAFTS_PER_TERM);
    }
    UUID draft(int cycle,String title,String body,long now,int maxDrafts){
        if(!canDraft(cycle,maxDrafts)||!statement(title,4,50)||!statement(body,10,360))return null;
        UUID id=UUID.randomUUID();
        mandates.add(new Mandate(id,cycle,title.strip(),body.strip(),"DRAFT",now));return id;
    }
    boolean moderate(int cycle,UUID id,boolean publish){
        for(int i=0;i<mandates.size();i++){
            var m=mandates.get(i);
            if(m.cycle()!=cycle||!m.id().equals(id)||!m.status().equals("DRAFT"))continue;
            mandates.set(i,new Mandate(m.id(),m.cycle(),m.title(),m.body(),publish?"PUBLISHED":"DISMISSED",m.createdAt()));
            return true;
        }
        return false;
    }
    boolean repeal(int cycle,UUID id){
        for(int i=0;i<mandates.size();i++){
            var m=mandates.get(i);
            if(m.cycle()!=cycle||!m.id().equals(id)||!m.status().equals("PUBLISHED"))continue;
            mandates.set(i,new Mandate(m.id(),m.cycle(),m.title(),m.body(),"REPEALED",m.createdAt()));
            return true;
        }
        return false;
    }
    List<View> view(int cycle,String status){
        return mandates.stream().filter(m->m.cycle()==cycle&&status.equals(m.status()))
                .map(m->new View(m.id().toString(),m.title(),m.body(),m.status(),m.createdAt())).toList();
    }
    String snapshot(){
        return JSON.toJson(new Data(revision,List.copyOf(audit),List.copyOf(rounds),Map.copyOf(operations),
                List.of(mandates.toArray(Mandate[]::new)),pending));
    }
    void read(String data){
        var d=data==null?new Data(0,List.of(),List.of(),Map.of(),List.of(),null):JSON.fromJson(data,Data.class);
        if(d.revision()<0)throw new IllegalStateException("invalid civic revision");
        long prev=0;
        for(var a:d.audit()){
            if(a.revision()<=prev||a.revision()>d.revision())throw new IllegalStateException("invalid civic journal");
            prev=a.revision();
        }
        revision=d.revision();audit.clear();audit.addAll(d.audit());operations.clear();operations.putAll(d.operations());
        rounds.clear();rounds.addAll(d.rounds());mandates.clear();mandates.addAll(d.mandates());pending=d.pending();
    }
}
