package me.copimine.photomap;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Only ordinary slots can receive loose maps. A consumed offhand stack never adds a slot. */
record PrintPlan(int[] debit,List<Integer> slots,List<Integer> bags,String error) {
    static PrintPlan calculate(int count,int[] blanks,boolean[] free,boolean[] emptyBags){
        if(count<1||count>256||blanks.length!=37||free.length!=36||emptyBags.length!=36)
            throw new IllegalArgumentException("Invalid inventory");
        var available=new ArrayList<Integer>();
        var candidates=new ArrayList<Integer>();
        var bags=new ArrayList<Integer>();
        for(int i=0;i<36;i++){
            if(free[i])available.add(i);
            else if(blanks[i]>0)candidates.add(i);
            else if(emptyBags[i])bags.add(i);
        }
        // Pay from small stacks first to free as many complete slots as possible.
        candidates.sort(Comparator.comparingInt(i->blanks[i]));
        if(blanks[36]>0)candidates.add(36);
        int[] debit=new int[37];
        int remaining=count;
        for(int i:candidates){
            if(remaining==0)break;
            debit[i]=Math.min(remaining,blanks[i]);
            remaining-=debit[i];
            if(i<36&&debit[i]==blanks[i])available.add(i);
        }
        if(remaining>0)return failure("Нужно пустых карт: "+count+". Не хватает: "+remaining+".");
        if(available.size()>=count)return new PrintPlan(debit,List.copyOf(available.subList(0,count)),List.of(),null);
        int bagCount=Math.min(bags.size(),(count+63)/64);
        int loose=Math.max(0,count-bagCount*64);
        if(loose>available.size()){
            int missing=loose-available.size();
            return failure("Для "+count+" карт "+(loose<=36?"освободите ещё "+missing+" яч. или ":"")+
                "положите в инвентарь ещё пустых мешков: "+((missing+63)/64)+".");
        }
        return new PrintPlan(debit,List.copyOf(available.subList(0,loose)),List.copyOf(bags.subList(0,bagCount)),null);
    }

    private static PrintPlan failure(String reason){return new PrintPlan(new int[37],List.of(),List.of(),reason);}
}
