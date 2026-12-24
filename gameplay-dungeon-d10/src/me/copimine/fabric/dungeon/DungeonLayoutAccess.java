package me.copimine.fabric.dungeon;
import java.util.Map;
public interface DungeonLayoutAccess {
    DungeonLayout copimineProgressionLayout();
    void copimineStudioSave(DungeonLayout layout);
    Map<String,?> copimineProgressionLegacyMoves();
}
