import java.nio.file.*;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.util.*;

/** Graft only the reviewed hint methods after proving the old source method instructions match the exact prior artifact. */
public final class Bind121 implements Opcodes {
    static final String P="me/copimine/fabric/brew/";
    static ClassNode read(byte[] b,int flags){var c=new ClassNode();new ClassReader(b).accept(c,flags);return c;}
    static MethodNode method(ClassNode n,String name){var all=n.methods.stream().filter(m->m.name.equals(name)).toList();if(all.size()!=1)throw new IllegalStateException(n.name+" method "+name+" count "+all.size());return all.getFirst();}
    static String instructions(MethodNode n){var out=new StringWriter();var p=new Textifier();n.accept(new TraceMethodVisitor(p));p.print(new PrintWriter(out));return out.toString().replaceAll("(?m)^\\s*MAX(?:STACK|LOCALS) = .*?\\R","");}
    static void patch(ZipFile jar,Path old,Path changed,Path dest,String clazz,String[] replace,String[] add)throws Exception{
        String n=P+clazz+".class";byte[] b=jar.getInputStream(jar.getEntry(n)).readAllBytes();
        var live=read(b,0);var liveNoDebug=read(b,ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);
        var original=read(Files.readAllBytes(old.resolve(n)),ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);
        var next=read(Files.readAllBytes(changed.resolve(n)),0);
        for(String name:replace){var a=method(liveNoDebug,name);var o=method(original,name);var m=method(live,name);var nn=method(next,name);
            if(!a.desc.equals(o.desc)||!m.desc.equals(nn.desc)||!instructions(a).equals(instructions(o))){
                Files.writeString(dest.resolve(clazz+"-"+name+"-prior.txt"),instructions(a));Files.writeString(dest.resolve(clazz+"-"+name+"-original.txt"),instructions(o));
                throw new IllegalStateException("prior source method not identical: "+clazz+"."+name);
            }
            live.methods.set(live.methods.indexOf(m),nn);System.out.println("R121_REPLACE_METHOD prior-bytecode-proven "+clazz+"."+name);
        }
        for(String name:add){if(live.methods.stream().anyMatch(x->x.name.equals(name)))throw new IllegalStateException("new method conflict "+name);live.methods.add(method(next,name));System.out.println("R121_ADD_HELPER "+clazz+"."+name);}
        var cw=new ClassWriter(ClassWriter.COMPUTE_MAXS);live.accept(cw);var out=dest.resolve(n);Files.createDirectories(out.getParent());Files.write(out,cw.toByteArray());
    }
    public static void main(String[] args)throws Exception{Path old=Path.of(args[1]),next=Path.of(args[2]),dest=Path.of(args[3]);Files.createDirectories(dest);
        try(var j=new ZipFile(args[0])){
            patch(j,old,next,dest,"BrewLabModule",new String[]{"inspect"},new String[]{"reliefHint","readyHint"});
            patch(j,old,next,dest,"InlineTaps",new String[]{"interact"},new String[]{"status"});
            patch(j,old,next,dest,"BranchSlots",new String[]{"description","use"},new String[]{});
        }
    }
}
