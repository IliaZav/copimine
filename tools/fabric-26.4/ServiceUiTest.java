package me.copimine.fabric;

import java.util.List;

public final class ServiceUiTest {
    private static void require(boolean passed){if(!passed)throw new AssertionError();}
    public static void main(String[] args){
        require(ServiceUi.nickname("Alex_123")&&!ServiceUi.nickname("@a")&&!ServiceUi.nickname("two names"));
        require(ServiceUi.amount("1000000",1_000_000)&&!ServiceUi.amount("1000001",1_000_000));
        require(ServiceUi.amount("1000000000",1_000_000_000L)&&!ServiceUi.amount("99999999999",Long.MAX_VALUE));
        require(!ServiceUi.amount("013",1000)&&!ServiceUi.amount("0",1000));
        require(ServiceUi.token("123e4567-e89b-12d3-a456-426614174000")&&!ServiceUi.token("-".repeat(36)));
        var order=new ServiceUi.Order("123e4567-e89b-12d3-a456-426614174000","Купюра • 7 AR",true);
        require(ServiceUi.Order.decode(order.encode()).equals(order));
        require(!ServiceUi.Order.decode("example invalid id\t1\tХ").available());
        require(!ServiceUi.Order.decode("dead-order\t0\tХ").available());
        require(!ServiceUi.Order.decode("Старая строка").available());
        require(ServiceUi.pageIndex(0,-1,22,5)==0&&ServiceUi.pageIndex(4,1,22,5)==4);
        require(ServiceUi.pageIndex(2,1,22,5)==3&&ServiceUi.pageIndex(0,1,0,5)==0);
        require(ServiceUi.wrap("раз два три",5,s->s.substring(0,Math.min(s.length(),5))).equals(List.of("раз","два","три")));
        require(ServiceUi.wrap("🐏 AB",4,s->s.substring(0,Math.min(s.length(),2))).equals(List.of("🐏","AB")));
    }
}
