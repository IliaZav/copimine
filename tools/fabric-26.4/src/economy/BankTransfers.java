package me.copimine.fabric.economy;

import java.sql.*;
import java.util.*;

final class BankTransfers {
    private BankTransfers(){}
    static String account(UUID id){return "ar:"+id;}
    static void ensurePlayerAccount(Connection c,UUID owner,String name)throws SQLException{
        try(var st=c.prepareStatement("INSERT INTO cmv4_bank_accounts(account_id,owner_uuid,owner_name,account_type,currency,balance,status,version,created_at,updated_at) VALUES(?,?,?,'PLAYER','AR',0,'ACTIVE',0,?,?) ON CONFLICT(account_id) DO NOTHING")){
            long now=System.currentTimeMillis();
            st.setString(1,account(owner));st.setString(2,owner.toString());st.setString(3,name==null?"":name);
            st.setLong(4,now);st.setLong(5,now);st.executeUpdate();
        }
    }
    static long lock(Connection c,String id)throws SQLException{
        try(var st=c.prepareStatement("SELECT COALESCE(balance,0) FROM cmv4_bank_accounts WHERE account_id=? AND currency='AR' AND account_type='PLAYER' AND status='ACTIVE' AND owner_uuid=? FOR UPDATE")){
            st.setString(1,id);st.setString(2,id.substring(3));
            try(var rs=st.executeQuery()){
                if(!rs.next())throw new SQLException("No active player account","CM003");
                return rs.getLong(1);
            }
        }
    }
    static void update(Connection c,String id,long value,long now)throws SQLException{
        try(var st=c.prepareStatement("UPDATE cmv4_bank_accounts SET balance=?,version=version+1,updated_at=? WHERE account_id=? AND currency='AR' AND account_type='PLAYER' AND status='ACTIVE'")){
            st.setLong(1,value);st.setLong(2,now);st.setString(3,id);if(st.executeUpdate()!=1)throw new SQLException("Account update failed");
        }
    }
    static void insertLedger(Connection c,String tx,String account,String counter,String player,
                                     String type,long amount,long after,String idem,String actor,String details,long now)throws SQLException{
        try(var st=c.prepareStatement("INSERT INTO cmv4_bank_ledger(tx_id,account_id,counterparty_account_id,player_uuid,tx_type,amount,balance_after,idempotency_key,status,created_at,actor,details) VALUES(?,?,?,?,?,?,?,?,'COMMITTED',?,?,?)")){
            st.setString(1,tx);st.setString(2,account);st.setString(3,counter);st.setString(4,player);
            st.setString(5,type);st.setLong(6,amount);st.setLong(7,after);st.setString(8,idem);
            st.setLong(9,now);st.setString(10,actor);st.setString(11,details);st.executeUpdate();
        }
    }

    /** Caller commits on success. A rejected transfer leaves no balance/ledger mutation. */
    static Map<String,Object> execute(Connection c,UUID from,String fromName,UUID to,String toName,
            long amount,String idem,String details)throws SQLException{
        if(c.getAutoCommit())throw new SQLException("Transfer requires a transaction");
        if(amount<1||amount>1_000_000_000L||from.equals(to))throw new IllegalArgumentException("invalid transfer");
        String a=account(from),b=account(to);
        // Serialize equal idempotency keys even if a retry changes either account.
        try(var st=c.prepareStatement("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))")){
            st.setString(1,idem);st.executeQuery().close();
        }
        try(var st=c.prepareStatement("SELECT tx_id,from_account_id,to_account_id,amount,currency,status "+
                "FROM cmv4_bank_transfers WHERE idempotency_key=?")){
            st.setString(1,idem);
            try(var rs=st.executeQuery()){
                if(rs.next()){
                    if(!a.equals(rs.getString(2))||!b.equals(rs.getString(3))||amount!=rs.getLong(4)
                        ||!"AR".equals(rs.getString(5))||!"COMMITTED".equals(rs.getString(6)))
                        throw new SQLException("idempotency key conflict","CM001");
                    return Map.of("ok",true,"idempotent",true,"txId",rs.getString(1),"amount",amount);
                }
            }
        }
        boolean forward=a.compareTo(b)<0;
        ensurePlayerAccount(c,forward?from:to,forward?fromName:toName);
        ensurePlayerAccount(c,forward?to:from,forward?toName:fromName);
        long first=lock(c,forward?a:b),second=lock(c,forward?b:a);
        long ab=forward?first:second,bb=forward?second:first;
        if(ab<amount){throw new SQLException("insufficient funds","CM002");}
        long after=Math.addExact(bb,amount);long now=System.currentTimeMillis();
        update(c,a,ab-amount,now);update(c,b,after,now);
        insertLedger(c,idem+":out",a,b,from.toString(),"TRANSFER_OUT",amount,ab-amount,idem+":out",fromName,"to:"+to,now);
        insertLedger(c,idem+":in",b,a,to.toString(),"TRANSFER_IN",amount,after,idem+":in",fromName,"from:"+from,now);
        try(var st=c.prepareStatement("INSERT INTO cmv4_bank_transfers(tx_id,from_account_id,to_account_id,amount,currency,status,idempotency_key,created_at,actor,details) VALUES(?,?,?,?, 'AR','COMMITTED',?,?,?,?)")){
            st.setString(1,idem);st.setString(2,a);st.setString(3,b);st.setLong(4,amount);
            st.setString(5,idem);st.setLong(6,now);st.setString(7,fromName);st.setString(8,details);
            st.executeUpdate();
        }
        return Map.of("ok",true,"idempotent",false,"txId",idem,"amount",amount,"balance",ab-amount);
    }
}
