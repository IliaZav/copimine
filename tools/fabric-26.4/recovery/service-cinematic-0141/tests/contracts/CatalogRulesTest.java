package me.copimine.fabric;

import java.lang.reflect.*;
import java.util.*;

public final class CatalogRulesTest {
  static void check(boolean yes,String message) { if(!yes)throw new AssertionError(message); }
  public static void main(String[] args) throws Exception {
    final Class<?> c;
    try { c=Class.forName("me.copimine.fabric.ServiceCatalogRules"); }
    catch (ClassNotFoundException missing) { throw new AssertionError("Native catalogue rules are missing"); }
    var normalize=c.getMethod("searchKey",String.class);
    check(normalize.invoke(null,"  Ёж   ШАХТЁРА ").equals("еж шахтера"),"Russian search ignores spacing/case and ё/е");
    var label=c.getMethod("plainLabel",String.class,int.class);
    check(label.invoke(null,"Меч\t\n§\u202e силы",64).equals("Меч силы"),"Row cannot fake a second line or formatting");
    check(label.invoke(null,"12😀34",4).equals("12😀"),"Caption clipping cannot split Unicode");
    var matches=c.getMethod("matches",String.class,String.class);
    check((Boolean)matches.invoke(null,"Кирка шахтёра","шахтера кирка"),"Every search term can match in any order");
    check(!(Boolean)matches.invoke(null,"Кирка шахтёра","кирка меч"),"One matching term is insufficient");
    var cmd=c.getMethod("claimCommand",String.class,boolean.class);
    check(cmd.invoke(null,"d-123",true).equals("cmshop claim d-123"),"Claim targets exact receipt");
    check(cmd.invoke(null,"d-123",false).equals(""),"No claim for review");
    check(cmd.invoke(null,"d-123 other",true).equals(""),"Invalid receipt never reaches command");
    var url=c.getMethod("websiteUri",String.class);
    check(url.invoke(null,"zhilorez_pickaxe").toString().equals("https://copimine.ru/?catalog_item=zhilorez_pickaxe#shop"),"fixed-origin allowed slug");
    check(url.invoke(null,"https://outside.invalid").toString().equals("https://copimine.ru/#shop"),"invalid slug falls back to fixed catalogue");
    System.out.println("SERVICE_CATALOG_RULES_PASS cases=10");
  }
}
