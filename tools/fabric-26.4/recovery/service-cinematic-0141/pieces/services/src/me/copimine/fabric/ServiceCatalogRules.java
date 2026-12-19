package me.copimine.fabric;

import java.net.URI;
import java.util.Locale;
import java.util.regex.Pattern;

/** Presentation-only helpers. Money and order ownership stay on the server. */
public final class ServiceCatalogRules {
    private static final Pattern ID=Pattern.compile("[a-z0-9_]{1,96}");
    private static final Pattern INVISIBLE=Pattern.compile("[\\p{Cc}\\p{Cf}§]");
    private static final Pattern SPACES=Pattern.compile("\\s+",Pattern.UNICODE_CHARACTER_CLASS);
    private ServiceCatalogRules(){}
    public static boolean itemId(String s){return s!=null&&ID.matcher(s).matches();}
    public static URI websiteUri(String id){
        return URI.create(itemId(id)?"https://copimine.ru/?catalog_item="+id+"#shop":"https://copimine.ru/#shop");
    }
    public static String plainLabel(String s,int limit){
        String visible=SPACES.matcher(INVISIBLE.matcher(s).replaceAll(" ")).replaceAll(" ").strip();
        int end=visible.offsetByCodePoints(0,Math.min(limit,visible.codePointCount(0,visible.length())));
        // Wire fields bound UTF-16 length, not visible glyph count.
        if(end>limit){end=limit;if(Character.isHighSurrogate(visible.charAt(end-1)))end--;}
        return visible.substring(0,end);
    }
    public static String searchKey(String s){
        return plainLabel(s,512).toLowerCase(Locale.ROOT).replace('ё','е');
    }
    public static boolean matches(String label,String query){
        String key=searchKey(label);
        for(String term:searchKey(query).split(" "))if(!key.contains(term))return false;
        return true;
    }
    public static String claimCommand(String id,boolean available){
        return available&&ServiceUi.order(id)?"cmshop claim "+id:"";
    }
    public record Pickup(String id,String label,boolean available,String item){
        public static Pickup decodeLegacy(String s){
            var old=ServiceUi.Order.decode(s);
            return new Pickup(old.id(),plainLabel(old.label(),256),old.available(),"");
        }
        public static Pickup decode(String s){
            String[] fields=s.split("\t",4);
            if(fields.length!=4)return decodeLegacy(s);
            return new Pickup(fields[0],plainLabel(fields[3],256),
                "1".equals(fields[1])&&ServiceUi.order(fields[0]),itemId(fields[2])?fields[2]:"");
        }
    }
}
