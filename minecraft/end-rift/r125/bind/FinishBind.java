import java.nio.file.*;
import java.util.zip.ZipFile;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import static org.objectweb.asm.Opcodes.*;

/** Only the pins for the verified R124 bytecode. No LAB classes are packaged. */
public class FinishBind {
    static final String F="me/copimine/fabric/", E=F+"event/", S="Lnet/minecraft/sounds/SoundEvent;";
    public static void main(String[] args) throws Exception {
        try(var zip=new ZipFile(args[0])) {
            for(String simple:new String[]{"LastSealController","SealSceneDirector","RiftService"}) {
                var name=E+simple;
                var c=new ClassNode();
                new ClassReader(zip.getInputStream(zip.getEntry(name+".class"))).accept(c,0);
                int changes=0;
                for(var m:c.methods) {
                    int lift=0;
                    for(var i:m.instructions.toArray()) {
                        if(simple.equals("LastSealController") && i instanceof FieldInsnNode f &&
                           f.getOpcode()==PUTFIELD && f.name.equals("warn") &&
                           i.getPrevious() instanceof IntInsnNode v && v.operand==30 &&
                           i.getNext().getNext() instanceof IntInsnNode a && a.operand==12) {
                            v.operand=10; changes++;
                        }
                        if(simple.equals("SealSceneDirector")) {
                            if(i instanceof MethodInsnNode cue && cue.owner.equals(name) && cue.name.equals("cue")) {
                                // Keep cue() intact for the scenic roof mixin. The old film supplies the foley.
                                m.instructions.set(i,new InsnNode(POP2)); changes++; continue;
                            }
                            if(m.name.equals("layout") && i instanceof LdcInsnNode x && x.cst.equals(14.5d) && ++lift==2) {
                                x.cst=45.5d; changes++; // allow full R41 ceiling height, bounded by ceilingY - bbHeight - margin
                            }
                            if(m.name.equals("layout") && i instanceof LdcInsnNode x && x.cst.equals(1.6d)) {
                                x.cst=3.4d; changes++; // preserve R10 ~9.4-block ceiling-to-feet framing gap
                            }
                            if(m.name.equals("advance") && i instanceof MethodInsnNode x &&
                               x.owner.equals(F+"SealSceneTimeline") && x.name.equals("body")) {
                                var q=new InsnList();
                                q.add(new InsnNode(POP2));
                                q.add(new VarInsnNode(ALOAD,0));
                                q.add(new FieldInsnNode(GETFIELD,name,"level","Lnet/minecraft/server/level/ServerLevel;"));
                                q.add(new MethodInsnNode(INVOKEVIRTUAL,"net/minecraft/server/level/ServerLevel","getGameTime","()J",false));
                                q.add(new VarInsnNode(ALOAD,0));
                                q.add(new FieldInsnNode(GETFIELD,name,"started","J"));
                                q.add(new InsnNode(LSUB)); q.add(new InsnNode(L2D));
                                m.instructions.insertBefore(x,q);
                                x.owner=F+"ExactStage"; x.name="atTick"; changes++;
                            }
                        }
                        // Until the last frame the save describes a living actor, including on cold recovery.
                        if (simple.equals("RiftService") && (m.name.equals("collapse") || m.name.equals("bossDefeated"))
                                && i instanceof FieldInsnNode field && i.getOpcode()==PUTFIELD && field.owner.equals(E+"RunState")) {
                            if(field.name.equals("defeated") && i.getPrevious().getOpcode()==ICONST_1){
                                m.instructions.set(i.getPrevious(),new InsnNode(ICONST_0)); changes++;
                            }
                            if(field.name.equals("bossHealth") && i.getPrevious().getOpcode()==DCONST_0){
                                var seq=new InsnList();
                                seq.add(new VarInsnNode(ALOAD,1));
                                seq.add(new MethodInsnNode(INVOKEVIRTUAL,F+"RiftMobs$Guardian","getHealth","()F",false));
                                seq.add(new InsnNode(F2D));
                                m.instructions.insertBefore(i.getPrevious(),seq);
                                m.instructions.remove(i.getPrevious()); changes++;
                            }
                        }
                        if(!simple.equals("RiftService") || !(i instanceof MethodInsnNode call)) continue;
                        if(m.name.equals("bossDefeated") && call.name.equals("announce")){
                            m.instructions.set(i,new InsnNode(POP2)); changes++; continue;
                        }
                        if(m.name.equals("spawnBoss") && call.name.equals("broadcastState")) {
                            var q=new InsnList();
                            q.add(new VarInsnNode(ALOAD,0)); q.add(new VarInsnNode(ALOAD,1)); q.add(new VarInsnNode(ALOAD,3));
                            q.add(new MethodInsnNode(INVOKEVIRTUAL,name,"r125$restoreFinale","(Lnet/minecraft/server/level/ServerLevel;L"+F+"RiftMobs$Guardian;)V",false));
                            m.instructions.insert(i,q);changes++;
                        }
                        if(call.owner.equals(E+"FurnaceLease") && call.name.equals("begin")) {
                            var branch=call.getNext();
                            if(branch.getOpcode()!=IFEQ)throw new Error("unexpected begin");
                            var q=new InsnList();
                            q.add(new VarInsnNode(ALOAD,0));
                            q.add(new FieldInsnNode(GETSTATIC,E+"SceneScore","TRANSITION",S));
                            q.add(new MethodInsnNode(INVOKEVIRTUAL,name,"playMusic","("+S+")V",false));
                            m.instructions.insert(branch,q); changes++;
                        }
                        if(call.owner.equals(E+"ArenaPhaseBridge") && call.name.equals("advance")) {
                            var q=new InsnList();
                            q.add(new VarInsnNode(ALOAD,0)); q.add(new VarInsnNode(ALOAD,0));
                            q.add(new VarInsnNode(ALOAD,0));
                            q.add(new FieldInsnNode(GETFIELD,name,"sealScene","L"+E+"SealSceneDirector;"));
                            q.add(new VarInsnNode(ALOAD,0));
                            q.add(new FieldInsnNode(GETFIELD,name,"currentMusic",S));
                            q.add(new MethodInsnNode(INVOKESTATIC,E+"SceneScore","advance","(L"+name+";L"+E+"SealSceneDirector;"+S+")"+S,false));
                            q.add(new FieldInsnNode(PUTFIELD,name,"currentMusic",S));
                            m.instructions.insert(call,q); changes++;
                        }
                    }
                }
                if(simple.equals("RiftService")) {
                    var q=new InsnList();
                    for(String key:new String[]{"defeated","bossHealth"}){
                        q.add(new VarInsnNode(ALOAD,0));
                        q.add(new FieldInsnNode(GETFIELD,name,"state","L"+E+"RunState;"));
                        q.add(new InsnNode(key.equals("defeated")?ICONST_1:DCONST_0));
                        q.add(new FieldInsnNode(PUTFIELD,E+"RunState",key,key.equals("defeated")?"Z":"D"));
                    }
                    c.methods.stream().filter(m->m.name.equals("finishVictory")).findFirst().orElseThrow().instructions.insert(q);
                    var replay=c.visitMethod(ACC_PRIVATE,"r125$restoreFinale","(Lnet/minecraft/server/level/ServerLevel;L"+F+"RiftMobs$Guardian;)V",null,null);
                    replay.visitCode();
                    replay.visitVarInsn(ALOAD,2);
                    replay.visitMethodInsn(INVOKESTATIC,E+"CriticalVictory","replay","(L"+F+"RiftMobs$Guardian;)Z",false);
                    var end=new Label();
                    replay.visitJumpInsn(IFEQ,end);
                    replay.visitVarInsn(ALOAD,0);replay.visitVarInsn(ALOAD,1);
                    replay.visitMethodInsn(INVOKEVIRTUAL,name,"bossDefeated","(Lnet/minecraft/server/level/ServerLevel;)V",false);
                    replay.visitLabel(end);replay.visitFrame(F_SAME,0,null,0,null);
                    replay.visitInsn(RETURN);replay.visitMaxs(2,3);replay.visitEnd();
                }
                int expected=simple.equals("LastSealController")?1:simple.equals("SealSceneDirector")?5:7;
                if(changes!=expected)throw new Error(simple+" edits="+changes);
                var w=new ClassWriter(ClassWriter.COMPUTE_MAXS);c.accept(w);
                var file=Path.of(args[1],name+".class");Files.createDirectories(file.getParent());Files.write(file,w.toByteArray());
            }
        }
    }
}


