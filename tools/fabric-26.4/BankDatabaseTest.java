package me.copimine.fabric.economy;

import java.nio.file.*;
import java.sql.*;
import java.util.UUID;

/** Run only against an empty, disposable localhost PostgreSQL cluster. */
public final class BankDatabaseTest {
    private static final String A="00000000-0000-0000-0000-000000000001";
    private static final String B="00000000-0000-0000-0000-000000000002";

    public static void main(String[] args)throws Exception{
        if(args.length!=1||!args[0].matches("5[0-9]{4}"))throw new IllegalArgumentException("Expected disposable localhost fixture port");
        String url="jdbc:postgresql://127.0.0.1:"+args[0]+"/postgres";
        try(Connection c=DriverManager.getConnection(url,System.getProperty("user.name"),"");var s=c.createStatement()){
            try(var r=s.executeQuery("SELECT to_regnamespace('copimine') IS NULL")){
                r.next();expect(r.getBoolean(1),"fixture database must be empty");
            }
            s.execute("CREATE ROLE copimine_fabric_bank");
            for(String file : new String[]{"20260611_001_copimine_v4_postgres.sql","20260611_002_copimine_artifacts.sql",
                    "20261217_018_platform_bank_safety.sql","20261218_019_fabric_pickup.sql",
                    "20261218_019_fabric_pickup.sql"}){
                s.execute("CREATE SCHEMA IF NOT EXISTS copimine; SET search_path TO copimine");
                s.execute(Files.readString(Path.of("db/migrations",file)));
            }
            s.execute("""
                INSERT INTO cmv4_bank_accounts(account_id,owner_uuid,balance,status)
                VALUES ('ar:fixture','fixture',10,'FROZEN');
                INSERT INTO artifact_purchases(purchase_id,player_uuid,player_name,unique_item_id,item_id,shop_id,price_ar,
                    idempotency_key,status,created_at,updated_at)
                    VALUES('p','%s','Fixture','i','example','site',1,'purchase:fixture','PENDING_DELIVERY',1,1);
                INSERT INTO artifact_item_instances(unique_item_id,item_id,owner_uuid,purchase_id,status,created_at,updated_at)
                    VALUES('i','example','%s','p','PENDING_DELIVERY',1,1);
                INSERT INTO artifact_pending_deliveries(delivery_id,purchase_id,unique_item_id,player_uuid,item_id,status,created_at,updated_at)
                    VALUES('d','p','i','%s','example','PENDING',1,1);
                """.formatted(A,A,A));
            s.execute("SET ROLE copimine_fabric_bank");
            try{s.execute("UPDATE cmv4_bank_accounts SET balance=0 WHERE account_id='ar:fixture'");
                throw new AssertionError("frozen debit accepted");}
            catch(SQLException expected){expect("23514".equals(expected.getSQLState()),"frozen trigger SQL state");}

            UUID from=UUID.fromString(A),to=UUID.fromString(B);
            c.setAutoCommit(false);
            BankTransfers.ensurePlayerAccount(c,from,"Fixture A");
            BankTransfers.update(c,BankTransfers.account(from),50,1);
            c.commit();
            String idempotency="api-transfer:fixture";
            var paid=BankTransfers.execute(c,from,"Fixture A",to,"Fixture B",20,idempotency,"test");
            expect(Boolean.FALSE.equals(paid.get("idempotent")),"first transfer not a retry");
            c.commit();
            expect(Boolean.TRUE.equals(BankTransfers.execute(c,from,"Fixture A",to,"Fixture B",20,idempotency,"test").get("idempotent")),
                    "same transfer returns original receipt");
            c.commit();
            try{BankTransfers.execute(c,from,"Fixture A",to,"Fixture B",21,idempotency,"test");
                throw new AssertionError("changed transfer accepted as retry");}
            catch(SQLException expected){expect("CM001".equals(expected.getSQLState()),"changed receipt conflict");c.rollback();}
            try{BankTransfers.execute(c,to,"Fixture B",from,"Fixture A",20,idempotency,"test");
                throw new AssertionError("reversed parties accepted as retry");}
            catch(SQLException expected){expect("CM001".equals(expected.getSQLState()),"changed parties conflict");c.rollback();}
            try{BankTransfers.execute(c,from,"Fixture A",to,"Fixture B",31,"api-transfer:insufficient","test");
                throw new AssertionError("insufficient transfer accepted");}
            catch(SQLException expected){expect("CM002".equals(expected.getSQLState()),"insufficient funds");c.rollback();}
            try(var r=s.executeQuery("SELECT count(*),sum(balance_after) FROM cmv4_bank_ledger WHERE tx_id LIKE 'api-transfer:fixture:%'")){
                r.next();expect(r.getInt(1)==2 && r.getInt(2)==50,"one transfer, two ledger rows, conserved funds");
            }
            c.rollback();
            String serial=UUID.randomUUID().toString();
            c.setAutoCommit(false);
            expect(ArLedger.redeem(c,serial,A,1,1),"first redemption");
            c.rollback();
            expect(ArLedger.redeem(c,serial,A,1,1),"rollback did not burn serial");
            c.commit();
            expect(!ArLedger.redeem(c,serial,B,1,2),"second redemption rejected");
            c.rollback();
            s.execute("INSERT INTO cmv4_ar_notes VALUES('ready','"+A+"',50,1,'READY')");
            c.commit();
            expect(!ArLedger.redeem(c,"ready",A,50,2),"unprinted note rejected");
            c.rollback();
            var notes=Delivery.queue(c,A,true,"");
            expect(notes.getFirst().receipt().equals("ready"),"withdrawal receipt");
            notes.getFirst().reserve(c);c.commit();
            expect(!ArLedger.redeem(c,"ready",A,1,3),"wrong value rejected");
            c.rollback();
            expect(ArLedger.redeem(c,"ready",B,50,3),"printed note redeemable once by bearer");
            c.commit();
            expect(Delivery.queue(c,B,true,"d").isEmpty(),"wrong owner rejected");
            c.rollback();
            var order=Delivery.queue(c,A,true,"d").getFirst();
            var tag=new net.minecraft.nbt.CompoundTag();
            var component=new net.minecraft.nbt.CompoundTag();
            var stack=new net.minecraft.nbt.CompoundTag();
            var inventory=new net.minecraft.nbt.ListTag();
            var data=new net.minecraft.nbt.CompoundTag();
            tag.putString("unique_item_id","i");
            tag.putString("purchase_id","unrelated");
            component.put("minecraft:custom_data",tag);stack.put("components",component);
            inventory.add(stack);data.put("Inventory",inventory);
            expect(!order.inventoryContains(data),"wrong purchase is not a saved receipt");
            tag.putString("purchase_id","p");
            expect(order.inventoryContains(data),"matching saved inventory receipt");
            order.reserve(c);c.commit();
            expect(Delivery.queue(c,A,true,"d").isEmpty(),"reservation invisible to retries");
            c.rollback();
            order.finish(c,false);c.commit();
            order=Delivery.queue(c,A,true,"d").getFirst();
            order.reserve(c);c.commit();
            order.finish(c,true);c.commit();
            expect(Delivery.completed(c,A,"d").orElseThrow().equals("example"),"targeted retry returns receipt");
            expect(Delivery.completed(c,B,"d").isEmpty(),"receipt owned");
            try(var results=s.executeQuery("SELECT status FROM artifact_item_instances WHERE unique_item_id='i'")){
                results.next();expect("ACTIVE".equals(results.getString(1)),"registered instance active");
            }
            c.rollback();
            System.out.println("BankDatabaseTest PASS");
        }
    }

    private static void expect(boolean ok,String step){if(!ok)throw new AssertionError(step);}
}
