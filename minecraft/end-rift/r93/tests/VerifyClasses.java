import java.util.zip.ZipFile;
import java.util.ArrayList;

/** Load and link classes with JVM verification enabled. No static initializers or game entrypoints. */
public final class VerifyClasses {
    public static void main(String[] args) throws Exception {
        int count=0;
        var errors=new ArrayList<String>();
        try(var z=new ZipFile(args[0])){
            var classes=z.stream().map(e->e.getName())
                .filter(name->name.startsWith("me/copimine/")&&name.endsWith(".class")).sorted().toList();
            for(String name:classes){
                try{
                    var type=Class.forName(name.substring(0,name.length()-6).replace('/','.'),false,VerifyClasses.class.getClassLoader());
                    type.getDeclaredMethods();
                    type.getDeclaredConstructors();
                    count++;
                }catch(LinkageError err){
                    errors.add(name+" "+err.getClass().getName()+" "+err.getMessage().lines().findFirst().orElse(""));
                }
            }
        }
        if(!errors.isEmpty()){
            errors.stream().limit(12).forEach(System.err::println);
            throw new AssertionError("link errors="+errors.size()+" verified="+count);
        }
        System.out.println("JVM_LINK PASS classes="+count+" clientLaunched=false");
    }
}
