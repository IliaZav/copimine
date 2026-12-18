package me.copimine.fabric.economy;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Read-only view of the website-owned catalog and the shared pickup receipts. */
final class ShopModule {
    private ShopModule(){}

    static List<Map<String,Object>> catalogJson()throws SQLException{
        var rows=new ArrayList<Map<String,Object>>();
        try(var c=EconomyModule.INSTANCE.open();var st=c.prepareStatement(
                "SELECT item_id,display_name,price_ar FROM artifact_items_catalog "+
                "WHERE enabled IS TRUE ORDER BY display_name,item_id LIMIT 200");
            var rs=st.executeQuery()){
            while(rs.next())rows.add(Map.of("id",rs.getString(1),"name",rs.getString(2),"price",rs.getLong(3)));
        }
        return rows;
    }
    static List<Map<String,Object>> claimsJson(UUID uuid)throws SQLException{
        var rows=new ArrayList<Map<String,Object>>();
        try(var c=EconomyModule.INSTANCE.open();var st=c.prepareStatement(
                "SELECT delivery_id,item_id,status,created_at FROM artifact_pending_deliveries "+
                "WHERE player_uuid=? AND status IN ('PENDING','DELIVERING','DELIVERED','DELIVERY_REVIEW') "+
                "ORDER BY created_at DESC,delivery_id LIMIT 200")){
            st.setString(1,uuid.toString());
            try(var rs=st.executeQuery()){
                while(rs.next())rows.add(Map.of("deliveryId",rs.getString(1),"itemId",rs.getString(2),
                        "status",rs.getString(3),"createdAt",rs.getLong(4)));
            }
        }
        return rows;
    }
}
