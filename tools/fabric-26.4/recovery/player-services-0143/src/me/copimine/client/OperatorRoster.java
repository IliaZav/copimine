package me.copimine.client;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Immutable tab-list identity; search text is never interpolated into a command. */
final class OperatorRoster {
    static final int PAGE_SIZE=3;
    record Entry(UUID id,String name) {}
    private OperatorRoster(){}

    static List<Entry> matches(List<Entry> users,String query){
        String q=query.strip().toLowerCase(Locale.ROOT);
        return users.stream().filter(u->u.name().toLowerCase(Locale.ROOT).contains(q))
            .sorted(Comparator.comparingInt((Entry u)->rank(u,q)).thenComparing(Entry::name,String.CASE_INSENSITIVE_ORDER)
                .thenComparing(Entry::id)).toList();
    }

    private static int rank(Entry entry,String needle){
        String name=entry.name().toLowerCase(Locale.ROOT);
        return name.equals(needle)?0:name.startsWith(needle)?1:2;
    }

    static int clampPage(List<Entry> users,int requested){
        return Math.clamp(requested,0,(Math.max(1,users.size())-1)/PAGE_SIZE);
    }

    static List<Entry> page(List<Entry> users,int requested){
        int from=clampPage(users,requested)*PAGE_SIZE;
        return users.subList(from,Math.min(users.size(),from+PAGE_SIZE));
    }

    static boolean stillOnline(List<Entry> users,Entry expected){return users.contains(expected);}
}
