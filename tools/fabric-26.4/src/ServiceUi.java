package me.copimine.fabric;

import java.util.List;
import java.util.regex.Pattern;

/** Data-only presentation rules shared by network menu producers and native screens. */
public final class ServiceUi {
    private static final Pattern NICK=Pattern.compile("[A-Za-z0-9_]{1,16}");
    private static final Pattern TOKEN=Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    private static final Pattern ORDER=Pattern.compile("[A-Za-z0-9_.:-]{1,96}");
    private ServiceUi(){}
    public static boolean nickname(String value){return NICK.matcher(value).matches();}
    public static boolean token(String value){return TOKEN.matcher(value).matches();}
    public static boolean order(String value){return ORDER.matcher(value).matches();}
    public static boolean amount(String value,long limit){
        return value.matches("[1-9][0-9]{0,9}")&&Long.parseLong(value)<=limit;
    }
    public record Order(String id,String label,boolean available){
        public static Order decode(String row){
            String[] parts=row.split("\t",3);
            return parts.length==3 ? new Order(parts[0],parts[2],"1".equals(parts[1])&&order(parts[0]))
                   : new Order("",row,false);
        }
        public String encode(){
            return id+"\t"+(available?"1":"0")+"\t"+label.replace('\t',' ');
        }
    }
    public static int pageIndex(int current,int step,int items,int pageSize){
        if(pageSize<1)throw new IllegalArgumentException("Invalid page size");
        int pages=items<1?1:(items-1)/pageSize+1;
        return Math.max(0,Math.min(pages-1,current+step));
    }
    public static List<String> wrap(String value,int rows,java.util.function.Function<String,String> fit){
        var out=new java.util.ArrayList<String>();
        for(String paragraph:value.split("\\R",-1)){
            String remaining=paragraph.strip();
            if(remaining.isEmpty()){if(out.size()<rows)out.add("");continue;}
            while(out.size()<rows&&!remaining.isEmpty()){
                String line=fit.apply(remaining);
                if(line.isEmpty())return out;
                if(line.length()<remaining.length()){
                    int boundary=line.lastIndexOf(' ');
                    if(boundary>0)line=line.substring(0,boundary);
                    else if(Character.isHighSurrogate(line.charAt(line.length()-1))){
                        if(line.length()==1)return out;
                        line=line.substring(0,line.length()-1);
                    }
                }
                out.add(line);
                remaining=remaining.substring(line.length()).stripLeading();
            }
        }
        return out;
    }
}
