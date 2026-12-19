package me.copimine.fabric.event;

public final class SealPresentationRoofTest {
    public static void main(String[] args) {
        check(SealPresentationRoof.firstRoof(73, 136, (y, cell) -> y == 112 ? 1 : 0) == 111.915);
        check(Double.isNaN(SealPresentationRoof.firstRoof(73, 111, (y, cell) -> 0)));
        check(Double.isNaN(SealPresentationRoof.firstRoof(73, 136,
            (y, cell) -> y == 112 || y == 102 && cell == 8 ? 1 : 0)));
        check(Double.isNaN(SealPresentationRoof.firstRoof(73, 136,
            (y, cell) -> y == 99 && cell == 1 ? -1 : y == 112 ? 1 : 0)));
        System.out.println("SEAL_ROOF_POLICY_PASS validated112=true rejectsVoidAndPartial=true");
    }

    private static void check(boolean ok) { if (!ok) throw new AssertionError(); }
}
