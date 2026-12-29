package me.copimine.fabric.event;

import me.copimine.fabric.WaveThreePortalFrame;

/** Internally all three gates can wait for surviving guards after capture.
 * The wire reserves SEALED_GUARD for the centre giant. Keep a side portal
 * active at 100% until the last survivor falls. Do not advance the receipt. */
final class PortalStage {
    static byte wire(byte stage, int index) {
        return stage == WaveThreePortalFrame.SEALED_GUARD && (index == 0 || index == 2)
                ? WaveThreePortalFrame.ACTIVE : stage;
    }
}
