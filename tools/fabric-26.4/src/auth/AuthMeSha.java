package me.copimine.fabric.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Exact AuthMe 6 Sha256.computeHash layout, including the inner hex encoding. */
public final class AuthMeSha {
    private AuthMeSha(){}
    public static boolean verify(String stored,String input)throws NoSuchAlgorithmException{
        if(stored==null || input==null || !stored.startsWith("$SHA$"))return false;
        int split=stored.indexOf('$',5);
        if(split<=5 || stored.length()-split!=65)return false;
        var digest=MessageDigest.getInstance("SHA-256");
        var hex=HexFormat.of();
        String inner=hex.formatHex(digest.digest(input.getBytes(StandardCharsets.UTF_8)));
        var actual=digest.digest((inner+stored.substring(5,split)).getBytes(StandardCharsets.UTF_8));
        try{return MessageDigest.isEqual(actual,hex.parseHex(stored.substring(split+1)));}
        catch(IllegalArgumentException invalid){return false;}
    }
}
