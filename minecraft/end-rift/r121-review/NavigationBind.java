import java.util.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
final class NavigationBind implements Opcodes {
 static final String C="me/copimine/client/", D=C+"ControlDesk", H=C+"admin/AdminHubScreen", R=C+"ReviewCardRoute", S="Ljava/lang/String;", A="L"+R+";";
 static final String[] targets={D,H,C+"AdminScreen","me/copimine/fabric/admin/AdminHubServer","me/copimine/fabric/RiftServer"};
 static final String OPEN="dunencounter studio";
 static MethodNode method(ClassNode c,String name){return c.methods.stream().filter(x->x.name.equals(name)).findFirst().orElseThrow();}
 static MethodInsnNode call(int op,String owner,String name,String desc){return new MethodInsnNode(op,owner,name,desc,false);}
 static VarInsnNode a(int i){return new VarInsnNode(ALOAD,i);}
 static FieldInsnNode field(int op,String name,String desc){return new FieldInsnNode(op,H,name,desc);}
 static void patch(ClassNode c){
    int expected=c.name.equals(H)?2:1;
    ReviewBind.replace(c,null,Map.of("cmdungeon editor",OPEN),Map.of("cmdungeon editor",expected));
    if(c.name.equals(D)){
        var m=method(c,"lambda$players$6");int count=0;
        for(var i:m.instructions)if(i instanceof MethodInsnNode n&&n.name.equals("rebuildWidgets")){
            InsnList ins=new InsnList();ins.add(a(0));ins.add(a(1));ins.add(call(INVOKEVIRTUAL,D+"$Target","id","()Ljava/util/UUID;"));ins.add(call(INVOKESTATIC,R,"request","(L"+D+";Ljava/util/UUID;)V"));
            m.instructions.insert(i,ins);count++;
        }ReviewBind.require(count==1,"one player row click");
        m.maxStack=Math.max(m.maxStack,2);
    }else if(c.name.equals(H)){
        c.fields.add(new FieldNode(ACC_PRIVATE,"reviewOrigin",A,null,null));
        var m=method(c,"<init>");int count=0;
        for(var i:m.instructions)if(i.getOpcode()==RETURN){InsnList ins=new InsnList();ins.add(a(0));ins.add(a(1));ins.add(call(INVOKESTATIC,R,"receive","(Lme/copimine/fabric/admin/AdminHubWire$SyncFrame;)"+A));ins.add(field(PUTFIELD,"reviewOrigin",A));ins.add(a(0));ins.add(a(0));ins.add(field(GETFIELD,"reviewOrigin",A));ins.add(call(INVOKESTATIC,R,"chosen","("+A+")"+S));ins.add(field(PUTFIELD,"selected",S));m.instructions.insertBefore(i,ins);count++;}
        ReviewBind.require(count==1,"one frame constructor");m.maxStack=Math.max(2,m.maxStack);
        var players=method(c,"players");count=0;
        for(var i:players.instructions)if(i instanceof MethodInsnNode n&&n.name.equals("playerActionGrid")){InsnList ins=new InsnList();ins.add(a(0));ins.add(call(INVOKESPECIAL,H,"reviewLinks","()V"));players.instructions.insertBefore(i,ins);count++;}ReviewBind.require(count==1,"one paged card");players.maxStack+=1;
        var extra=new MethodNode(ACC_PRIVATE,"reviewLinks","()V",null,null);Label done=new Label();
        extra.visitVarInsn(ALOAD,0);extra.visitFieldInsn(GETFIELD,H,"group","I");extra.visitJumpInsn(IFNE,done);
        extra.visitVarInsn(ALOAD,0);extra.visitFieldInsn(GETFIELD,H,"reviewOrigin",A);extra.visitJumpInsn(IFNULL,done);
        extra.visitVarInsn(ALOAD,0);extra.visitFieldInsn(GETFIELD,H,"reviewOrigin",A);extra.visitVarInsn(ALOAD,0);extra.visitFieldInsn(GETFIELD,H,"selected",S);extra.visitMethodInsn(INVOKEVIRTUAL,R,"matches","("+S+")Z",false);extra.visitJumpInsn(IFEQ,done);
        for(String[] pair:new String[][]{{"Счёт AR","economy"},{"История нарушений","moderation"}}){
            extra.visitVarInsn(ALOAD,0);extra.visitLdcInsn(pair[0]);extra.visitLdcInsn(0xffbebeb1);extra.visitVarInsn(ALOAD,0);extra.visitFieldInsn(GETFIELD,H,"reviewOrigin",A);extra.visitMethodInsn(INVOKEVIRTUAL,R,pair[1],"()Ljava/lang/Runnable;",false);extra.visitMethodInsn(INVOKESPECIAL,H,"item","("+S+"ILjava/lang/Runnable;)V",false);
        }
        extra.visitLabel(done);extra.visitFrame(F_SAME,0,null,0,null);extra.visitInsn(RETURN);extra.visitMaxs(4,1);extra.visitEnd();c.methods.add(extra);
    }
 }
}
