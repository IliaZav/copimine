package me.copimine.fabric.dungeon;

import java.util.List;

/** A complete readout can show saved areas without a live wand selection. */
record BuilderOverlayState(SelectionFrame selection,List<EditorFrame.Box> boxes) {
    static final BuilderOverlayState EMPTY=new BuilderOverlayState(null,List.of());
    static BuilderOverlayState editor(EditorFrame frame) {
        return new BuilderOverlayState(frame.selection(),frame.boxes().stream()
                .filter(box->box.dimension().equals(frame.selection().dimension())).toList());
    }

    BuilderOverlayState selected(SelectionFrame next) {
        if(next.a()==null && next.b()==null)return EMPTY;
        return new BuilderOverlayState(next,selection!=null && selection.dimension().equals(next.dimension())
                ?boxes:List.of());
    }

    boolean visibleIn(String dimension) {
        return selection!=null && selection.dimension().equals(dimension)
                && (selection.a()!=null || selection.b()!=null || !boxes.isEmpty());
    }
}
