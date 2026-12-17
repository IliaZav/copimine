package me.copimine.fabric;

/** One objective per plate. Roles are blade, leaper and archer. */
public enum SiegePlan {
    BARRACKS("Казарма",0,0,0,0),
    BROOD("Паучье гнездо",1,1,1,1),
    WATCH("Дозорная",2,0,2),
    MORTAR("Мортира",0,1,0),
    BATTERY("Батарея",0,0,2),
    SPIRE("Шпиль стрелка",1,1,0),
    RESERVE("Резерв",0,1,2,0,1,2);
    public final String title;
    public final int[] squad;
    SiegePlan(String title,int... squad){this.title=title;this.squad=squad;}
}
