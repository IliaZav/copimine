package me.copimine.fabric.economy;

import java.nio.file.*;
import java.util.*;
import java.security.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.component.CustomData;
import me.copimine.fabric.items.EventItems;

public record ArNote(String serial,long amount){
    private static volatile SecretKeySpec key;
    static void load(Path path) throws java.io.IOException {
        Files.createDirectories(path.getParent());
        if(Files.notExists(path)){
            byte[] secret=new byte[32];new SecureRandom().nextBytes(secret);
            var opts=Set.of(StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE);
            var perms=java.nio.file.attribute.PosixFilePermissions.asFileAttribute(
                    java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"));
            try(var channel=Files.getFileStore(path.getParent()).supportsFileAttributeView("posix")
                    ?java.nio.channels.FileChannel.open(path,opts,perms)
                    :java.nio.channels.FileChannel.open(path,opts)){
                var bytes=java.nio.ByteBuffer.wrap(secret);
                while(bytes.hasRemaining())channel.write(bytes);
                channel.force(true);
            }
        }
        byte[] raw=Files.readAllBytes(path);
        if(raw.length!=32)throw new java.io.IOException("Invalid AR key");
        key=new SecretKeySpec(raw,"HmacSHA256");
    }
    private byte[] seal(){
        try{
            var mac=Mac.getInstance("HmacSHA256");
            mac.init(key);
            return mac.doFinal(("ar1/"+serial+"/"+amount).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }catch(GeneralSecurityException ex){throw new IllegalStateException(ex);}
    }
    public static ItemStack mint(long amount){
        return EconomyModule.ready()?create(UUID.randomUUID().toString(),amount):ItemStack.EMPTY;
    }
    static ItemStack create(String serial,long amount){
        if(key==null || !valid(serial,amount))throw new IllegalStateException("AR note unavailable");
        var stack=new ItemStack(EventItems.NOTE);
        var note=new ArNote(serial,amount);
        stack.set(DataComponents.CUSTOM_NAME,Component.literal("Алмазная руда • "+amount+" AR"));
        CustomData.update(DataComponents.CUSTOM_DATA,stack,t->{
            t.putString("serial",serial);t.putLong("amount",amount);t.putByteArray("stamp",note.seal());
        });
        return stack;
    }
    static ArNote read(ItemStack stack){
        if(key==null || !stack.is(EventItems.NOTE)||stack.getCount()!=1)return null;
        var data=stack.get(DataComponents.CUSTOM_DATA);
        if(data==null)return null;
        var t=data.copyTag();
        var n=new ArNote(t.getStringOr("serial",""),t.getLongOr("amount",0));
        return valid(n.serial,n.amount) &&
            MessageDigest.isEqual(n.seal(),t.getByteArray("stamp").orElse(new byte[0]))?n:null;
    }
    private static boolean valid(String serial,long amount){
        if(amount<1||amount>1_000_000||serial==null||serial.length()!=36)return false;
        try{return UUID.fromString(serial).toString().equals(serial);}
        catch(IllegalArgumentException ex){return false;}
    }
}
