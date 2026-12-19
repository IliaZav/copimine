package me.copimine.fabric.economy;

import java.sql.*;
import java.util.*;
import me.copimine.fabric.artifacts.Artifacts;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;

/** Purchase, instance and queue row must refer to the same owner and item. */
record Delivery(String owner,String id,String purchase,String serial,String item,long amount){
    static List<Delivery> queue(Connection c,String owner,boolean lock)throws SQLException{
        return queue(c,owner,lock,"");
    }
    static List<Delivery> queue(Connection c,String owner,boolean lock,String delivery)throws SQLException{
        var rows=new ArrayList<Delivery>();
        boolean any=delivery.isEmpty();
        try(var st=c.prepareStatement("SELECT serial,amount FROM cmv4_ar_notes WHERE holder=? AND status='READY'"
                +(any?"":" AND serial=?")+" ORDER BY issued_at,serial LIMIT 10"+(lock?" FOR UPDATE":""))){
            st.setString(1,owner);
            if(!any)st.setString(2,delivery);
            try(var r=st.executeQuery()){while(r.next())rows.add(new Delivery(owner,"","",r.getString(1),"",r.getLong(2)));}
        }
        try(var st=c.prepareStatement("""
            SELECT d.delivery_id,d.purchase_id,d.unique_item_id,d.item_id
            FROM artifact_pending_deliveries d
            JOIN artifact_purchases p USING(purchase_id,player_uuid,unique_item_id,item_id)
            JOIN artifact_item_instances i USING(purchase_id,unique_item_id,item_id)
            WHERE d.player_uuid=? AND i.owner_uuid=d.player_uuid AND d.status='PENDING'
              AND p.status='PENDING_DELIVERY' AND i.status='PENDING_DELIVERY'
            """+(any?"":" AND d.delivery_id=?")+ " ORDER BY d.created_at,d.delivery_id LIMIT 12"
                +(lock?" FOR UPDATE OF d,p,i":""))){
            st.setString(1,owner);
            if(!any)st.setString(2,delivery);
            try(var r=st.executeQuery()){while(r.next())rows.add(new Delivery(owner,r.getString(1),r.getString(2),r.getString(3),r.getString(4),0));}
        }
        rows.sort(Comparator.comparing(d->!d.supported()));
        return rows;
    }
    /** Cash only. Neither selecting an old bank note nor retrying can deliver a shop order. */
    static List<Delivery> cash(Connection c,String owner,String serial)throws SQLException{
        boolean next=serial.isEmpty();
        try(var st=c.prepareStatement("SELECT serial,amount FROM cmv4_ar_notes WHERE holder=? AND status='READY'"
                +(next?"":" AND serial=?")+" ORDER BY issued_at,serial LIMIT 1 FOR UPDATE")){
            st.setString(1,owner);
            if(!next)st.setString(2,serial);
            try(var r=st.executeQuery()){
                return r.next()?List.of(new Delivery(owner,"","",r.getString(1),"",r.getLong(2))):List.of();
            }
        }
    }
    String receipt(){return amount>0?serial:id;}
    static Optional<String> completed(Connection c,String owner,String delivery)throws SQLException{
        if(delivery.isEmpty())return Optional.empty();
        try(var st=c.prepareStatement("SELECT item_id FROM artifact_pending_deliveries "+
                "WHERE delivery_id=? AND player_uuid=? AND status='DELIVERED'")){
            st.setString(1,delivery);st.setString(2,owner);
            try(var rs=st.executeQuery()){return rs.next()?Optional.of(rs.getString(1)):Optional.empty();}
        }
    }
    boolean writtenTo(java.nio.file.Path file)throws java.io.IOException{
        // Vanilla's save() logs errors without throwing. Require the exact receipt
        // in the actual persisted inventory, not merely a successful method return.
        var data=net.minecraft.nbt.NbtIo.readCompressed(file,net.minecraft.nbt.NbtAccounter.create(33_554_432L));
        return inventoryContains(data);
    }
    boolean inventoryContains(net.minecraft.nbt.CompoundTag data){
        for(var stack : data.getListOrEmpty("Inventory").compoundStream().toList()){
            var tag=stack.getCompoundOrEmpty("components").getCompoundOrEmpty("minecraft:custom_data");
            if(amount>0?serial.equals(tag.getStringOr("serial","")):
                    serial.equals(tag.getStringOr("unique_item_id","")) &&
                    purchase.equals(tag.getStringOr("purchase_id","")))return true;
        }
        return false;
    }
    boolean supported(){return amount>0||Artifacts.ITEMS.containsKey(item);}
    String label(){return amount>0?"Купюра • "+amount+" AR":supported()?Artifacts.ITEMS.get(item).label():"Нужна сверка • "+item;}
    ItemStack stack(){
        if(amount>0)return ArNote.create(serial,amount);
        var stack=new ItemStack(Artifacts.ITEMS.get(item));
        CustomData.update(DataComponents.CUSTOM_DATA,stack,t->{
            t.putString("unique_item_id",serial);t.putString("purchase_id",purchase);
        });
        return stack;
    }
    private static void one(Connection c,String sql,Object... values)throws SQLException{
        try(var st=c.prepareStatement(sql)){
            for(int i=0;i<values.length;i++)st.setObject(i+1,values[i]);
            if(st.executeUpdate()!=1)throw new SQLException("Delivery changed");
        }
    }
    void reserve(Connection c)throws SQLException{
        if(amount>0){
            one(c,"UPDATE cmv4_ar_notes SET status='PRINTED' WHERE serial=? AND holder=? AND status='READY'",serial,owner);
            return;
        }
        change(c,"PENDING","PENDING_DELIVERY","DELIVERING","DELIVERING");
    }
    void finish(Connection c,boolean delivered)throws SQLException{
        if(amount>0){
            if(!delivered)one(c,"UPDATE cmv4_ar_notes SET status='READY' WHERE serial=? AND holder=? AND status='PRINTED'",serial,owner);
            return;
        }
        change(c,"DELIVERING","DELIVERING",delivered?"DELIVERED":"PENDING",delivered?"DELIVERED":"PENDING_DELIVERY");
    }
    private void change(Connection c,String old,String prev,String status,String next)throws SQLException{
        long now=System.currentTimeMillis();
        one(c,"UPDATE artifact_pending_deliveries SET status=?,updated_at=? WHERE delivery_id=? AND player_uuid=? AND status=?",status,now,id,owner,old);
        one(c,"UPDATE artifact_purchases SET status=?,updated_at=?,delivery_mode=? WHERE purchase_id=? AND player_uuid=? AND status=?",next,now,next.equals("DELIVERED")?"INVENTORY":"PENDING",purchase,owner,prev);
        one(c,"UPDATE artifact_item_instances SET status=?,updated_at=? WHERE unique_item_id=? AND owner_uuid=? AND status=?","DELIVERED".equals(next)?"ACTIVE":next,now,serial,owner,prev);
    }
}
