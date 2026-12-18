package me.copimine.fabric.economy;

import java.sql.Connection;
import java.sql.SQLException;

/** The caller must commit this redemption together with the balance and ledger entry. */
final class ArLedger {
    private ArLedger(){}

    static boolean redeem(Connection c,String serial,String owner,long amount,long now)throws SQLException{
        try(var st=c.prepareStatement("INSERT INTO cmv4_ar_notes AS n(serial,holder,amount,issued_at,status) "+
                "VALUES(?,?,?,?,'SPENT') ON CONFLICT(serial) DO UPDATE SET status='SPENT' "+
                "WHERE n.status='PRINTED' AND n.amount=excluded.amount")){
            st.setString(1,serial);st.setString(2,owner);st.setLong(3,amount);st.setLong(4,now);
            return st.executeUpdate()==1;
        }
    }
}
