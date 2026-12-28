import java.util.*;
import java.util.zip.*;
import java.io.*;

/** Warm archive read only. Does not launch Minecraft or measure time to menu. */
public class ArchiveRead {
    static long read(ZipFile jar)throws Exception{
        long n=System.nanoTime(),bytes=0;
        var entries=jar.entries();
        while(entries.hasMoreElements()){
            var entry=entries.nextElement();
            if(entry.getName().endsWith(".ogg")||entry.getName().endsWith(".jar")){
                try(var in=jar.getInputStream(entry)){bytes+=in.transferTo(OutputStream.nullOutputStream());}
            }
        }
        if(bytes!=31911239L)throw new AssertionError(bytes);
        return (System.nanoTime()-n)/1000;
    }
    public static void main(String... argv)throws Exception{
        try(var old=new ZipFile("CopiMine-R91.jar");var current=new ZipFile("CopiMine-R102.jar")){
            long[] a=new long[15],b=a.clone();
            for(int i=-3;i<a.length;i++){
                long x,y;
                if((i&1)==0){x=read(old);y=read(current);}else{y=read(current);x=read(old);}
                if(i>=0){a[i]=x;b[i]=y;}
            }
            Arrays.sort(a);Arrays.sort(b);
            System.out.printf("ARCHIVE_MEDIAN_US R91=%d R102=%d trials=15 clientLaunched=false%n",a[7],b[7]);
        }
    }
}
