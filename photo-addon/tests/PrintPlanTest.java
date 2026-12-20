package me.copimine.photomap;

import java.util.Arrays;
import java.util.Random;

public class PrintPlanTest {
    public static void main(String[] args) {
        int[] cards=new int[37];
        boolean[] free=new boolean[36],bags=new boolean[36];
        cards[1]=3;
        assert PrintPlan.calculate(4,cards,free,bags).error()!=null;
        cards[1]=4;
        assert PrintPlan.calculate(4,cards,free,bags).error()!=null;
        free[2]=free[3]=free[4]=true;
        var four=PrintPlan.calculate(4,cards,free,bags);
        assert four.error()==null&&four.slots().size()==4&&four.debit()[1]==4;
        cards[1]=64;
        assert PrintPlan.calculate(4,cards,free,bags).error()!=null;
        cards[36]=1;
        cards[0]=1;
        var exact=PrintPlan.calculate(1,cards,free,bags);
        assert exact.debit()[0]==1;
        Arrays.fill(cards,0);
        Arrays.fill(free,false);
        for(int i=0;i<4;i++){cards[i]=64;bags[i+4]=true;}
        var full=PrintPlan.calculate(256,cards,free,bags);
        assert full.bags().size()==4&&Arrays.stream(full.debit()).sum()==256;
        var random=new Random(14);
        for(int trial=0;trial<50000;trial++){
            for(int i=0;i<36;i++){
                int kind=random.nextInt(10);
                cards[i]=kind==0?1+random.nextInt(64):0;
                free[i]=kind>5;bags[i]=kind==1;
            }
            cards[36]=random.nextInt(65);
            int n=1+random.nextInt(256);
            var p=PrintPlan.calculate(n,cards,free,bags);
            if(p.error()!=null){
                assert Arrays.stream(p.debit()).sum()==0&&p.slots().isEmpty()&&p.bags().isEmpty();
                continue;
            }
            assert Arrays.stream(p.debit()).sum()==n;
            for(int i=0;i<37;i++)assert p.debit()[i]<=cards[i];
            assert p.slots().stream().distinct().count()==p.slots().size();
            assert p.bags().stream().distinct().count()==p.bags().size();
            for(int i:p.slots())assert free[i]||cards[i]>0&&p.debit()[i]==cards[i];
            for(int i:p.bags())assert bags[i];
            assert n==p.slots().size()+Math.min(n,p.bags().size()*64);
        }
        System.out.println("PASS: exact cost, refunds, full inventory, 256 tiles, 50000 inventory plans");
    }
}
