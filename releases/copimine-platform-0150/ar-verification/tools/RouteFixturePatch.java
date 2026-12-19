import java.nio.file.*;
import org.objectweb.asm.*;

/** Alters only the previously authorized TEST fixture, never the game or loader JAR. */
public final class RouteFixturePatch {
    public static void main(String[] args)throws Exception {
        var reader=new ClassReader(Files.readAllBytes(Path.of(args[0])));
        if(!reader.getClassName().equals("me/copimine/fabric/test/ServiceServerFixture"))throw new AssertionError("unexpected test class");
        var w=new ClassWriter(reader,ClassWriter.COMPUTE_MAXS);
        reader.accept(new ClassVisitor(Opcodes.ASM9,w) {
            public MethodVisitor visitMethod(int a,String n,String d,String s,String[] e) {
                var out=super.visitMethod(a,n,d,s,e);
                return new MethodVisitor(Opcodes.ASM9,out) {
                    public void visitCode() {
                        super.visitCode();
                        if(n.equals("click")) {
                            super.visitVarInsn(Opcodes.ALOAD,1);super.visitVarInsn(Opcodes.ALOAD,2);
                            super.visitMethodInsn(Opcodes.INVOKESTATIC,"me/copimine/fabric/test/ArPhysicalFixture","positionForPhysicalClick","(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/core/BlockPos;)V",false);
                        }
                    }
                    public void visitLdcInsn(Object value) {
                        super.visitLdcInsn("NativeAaron".equals(value)?"ArFixtureAaron":"NativeBella".equals(value)?"ArFixtureBella":value);
                    }
                    public void visitInsn(int op) {
                        if(n.equals("<clinit>")&&op==Opcodes.RETURN){set("BANK",-4);set("SHOP",-3);}
                        super.visitInsn(op);
                    }
                    void set(String field,int x) {
                        var t="net/minecraft/core/BlockPos";
                        super.visitTypeInsn(Opcodes.NEW,t);super.visitInsn(Opcodes.DUP);
                        super.visitIntInsn(Opcodes.BIPUSH,x);super.visitIntInsn(Opcodes.BIPUSH,64);super.visitIntInsn(Opcodes.BIPUSH,20);
                        super.visitMethodInsn(Opcodes.INVOKESPECIAL,t,"<init>","(III)V",false);
                        super.visitFieldInsn(Opcodes.PUTSTATIC,"me/copimine/fabric/test/ServiceServerFixture",field,"L"+t+";");
                    }
                };
            }
        },0);
        Files.write(Path.of(args[1]),w.toByteArray());
    }
}
