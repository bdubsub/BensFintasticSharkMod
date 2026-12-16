package tfar.bensfintasticsharks.dive;

import org.junit.jupiter.api.Test;
import tfar.bensfintasticsharks.client.DiveClientState;
import tfar.bensfintasticsharks.client.DiveOxygenHud;
import tfar.bensfintasticsharks.network.DiveOxygenPayload;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DiveRc4ContractTest {

    @Test
    void oxygenPayloadAcceptsCurrentManagerSchema() {
        DiveOxygenPayload current = new DiveOxygenPayload(DiveOxygenManager.SCHEMA, 1L, 5900,
                true, "seabed", "protected", DiveOxygenManager.DEFAULT_DRAIN_TICKS_PER_SECOND);
        assertTrue(current.isSupported());

        DiveOxygenPayload mismatched = new DiveOxygenPayload(DiveOxygenManager.SCHEMA + 1, 1L, 5900,
                true, "seabed", "protected", DiveOxygenManager.DEFAULT_DRAIN_TICKS_PER_SECOND);
        assertFalse(mismatched.isSupported());
    }

    @Test
    void clientOxygenPredictionOnlyDrainsWhenSubmergedAndRefillsInAir() {
        var submerged = new DiveClientState.Snapshot(1L, 5000, true, "seabed", "protected", 20, 100L);
        assertEquals(4990, submerged.estimatedRemainingTicks(110L));

        var refilling = new DiveClientState.Snapshot(2L, 5000, false, "vanilla", "air", 20, 100L);
        assertEquals(5200, refilling.estimatedRemainingTicks(110L));

        var fullInAir = new DiveClientState.Snapshot(3L, 6000, false, "vanilla", "air", 20, 100L);
        assertEquals(6000, fullInAir.estimatedRemainingTicks(200L));

        var waterBreathing = new DiveClientState.Snapshot(4L, 4000, true, "seabed", "external_breathing", 20, 100L);
        assertEquals(4000, waterBreathing.estimatedRemainingTicks(200L));

        var empty = new DiveClientState.Snapshot(5L, 0, true, "seabed", "empty", 20, 100L);
        assertEquals(0, empty.estimatedRemainingTicks(200L));

        var bubble = new DiveClientState.Snapshot(6L, 2000, true, "seabed", "bubble_column", 20, 100L);
        assertEquals(2100, bubble.estimatedRemainingTicks(110L));
    }

    @Test
    void diveHelmetClarityExtendsUnderwaterFogDistance() {
        assertTrue(tfar.bensfintasticsharks.client.DiveHelmetClarityHandler.adjustedFarPlane(20.0F) >= 48.0F);
        assertTrue(tfar.bensfintasticsharks.client.DiveHelmetClarityHandler.adjustedFarPlane(40.0F) > 70.0F);
    }

    @Test
    void weightedUnderwaterPhysicsAreGradualSlowerThanLandAndClearOneBlockLedge() {
        assertTrue(DiveTravelController.GRAVITY > 0.0D && DiveTravelController.GRAVITY < 0.05D);
        assertTrue(DiveTravelController.MAX_DOWNWARD_SPEED >= -0.30D && DiveTravelController.MAX_DOWNWARD_SPEED < -0.15D);
        assertTrue(DiveTravelController.GROUND_ACCELERATION < 0.21600002F);

        // Simulate jump apex height on seafloor to verify a 1-block step remains clearable without feeling floaty.
        double y = 0.0D;
        double vy = DiveTravelController.JUMP_IMPULSE;
        double peak = 0.0D;
        for (int tick = 0; tick < 20; tick++) {
            y += vy;
            peak = Math.max(peak, y);
            vy = Math.max((vy * DiveTravelController.VERTICAL_WATER_DRAG) - DiveTravelController.GRAVITY,
                    DiveTravelController.MAX_DOWNWARD_SPEED);
            if (vy <= 0.0D) break;
        }
        assertTrue(peak > 1.05D && peak < 1.35D, "weighted dive jump peak should clear 1 block without floating: " + peak);
    }

    @Test
    void oxygenHudStacksClearlyAboveSurvivalRowsAndSuppressesAirOnlyWithReserve() {
        int screenHeight = 240;
        int armorTop = screenHeight - 49;
        int defaultBarY = DiveOxygenHud.barY(screenHeight, DiveOxygenHud.DEFAULT_HUD_STACK_HEIGHT);
        assertTrue(defaultBarY + DiveOxygenHud.BAR_HEIGHT <= armorTop - 3,
                "oxygen bar bottom border should stay clear above armor/air rows: " + defaultBarY);

        int absorptionBarY = DiveOxygenHud.barY(screenHeight, 69);
        assertTrue(absorptionBarY < defaultBarY,
                "oxygen bar should shift upward when extra survival rows are present");
        assertEquals(screenHeight - 74, absorptionBarY);

        assertEquals(DiveOxygenHud.BAR_HEIGHT, DiveOxygenHud.fillRowV(0.75f));
        assertEquals(DiveOxygenHud.BAR_HEIGHT * 2, DiveOxygenHud.fillRowV(0.25f));
        assertEquals(DiveOxygenHud.BAR_HEIGHT * 3, DiveOxygenHud.fillRowV(0.10f));
        assertEquals("5:00", DiveOxygenHud.formatRemainingTime(6000));
        assertEquals("10:00", DiveOxygenHud.formatRemainingTime(6000, 10));
        assertEquals("0:00", DiveOxygenHud.formatRemainingTime(0));

        // 1, 2, and 3 dash-cell layouts must fit strictly inside the 182px hotbar footprint!
        assertEquals(DiveOxygenHud.BAR_WIDTH,
                DiveOxygenHud.COMPACT_BAR_WIDTH + DiveOxygenHud.DASH_GAP + DiveOxygenHud.DASH_WIDTH);
        assertEquals(DiveOxygenHud.BAR_WIDTH,
                DiveOxygenHud.COMPACT_BAR_2_WIDTH + DiveOxygenHud.DASH_GAP
                        + 2 * DiveOxygenHud.DASH_CELL_2_WIDTH + DiveOxygenHud.DASH_CELL_GAP);
        assertEquals(DiveOxygenHud.BAR_WIDTH,
                DiveOxygenHud.COMPACT_BAR_3_WIDTH + DiveOxygenHud.DASH_GAP
                        + 3 * DiveOxygenHud.DASH_CELL_3_WIDTH + 2 * DiveOxygenHud.DASH_CELL_GAP);

        // Low-O2 visual pulse activates strictly below 15%
        assertEquals(1.0F, DiveOxygenHud.lowOxygenPulseAlpha(0.20F, 5.0F));
        float lowPulse = DiveOxygenHud.lowOxygenPulseAlpha(0.10F, 10.0F);
        assertTrue(lowPulse >= 0.55F && lowPulse <= 1.0F);

        // Client HUD position helpers
        assertEquals(8, DiveOxygenHud.hudX(400, tfar.bensfintasticsharks.gore.BfsClientGoreConfig.DiveHudPosition.TOP_LEFT));
        assertEquals(400 - 182 - 8, DiveOxygenHud.hudX(400, tfar.bensfintasticsharks.gore.BfsClientGoreConfig.DiveHudPosition.TOP_RIGHT));
        assertEquals((400 - 182) / 2, DiveOxygenHud.hudX(400, tfar.bensfintasticsharks.gore.BfsClientGoreConfig.DiveHudPosition.ABOVE_HOTBAR));

        // Respiration scales fog clarity further
        assertTrue(tfar.bensfintasticsharks.client.DiveHelmetClarityHandler.adjustedFarPlane(40.0F, 3)
                > tfar.bensfintasticsharks.client.DiveHelmetClarityHandler.adjustedFarPlane(40.0F, 0));

        assertFalse(DiveOxygenHud.shouldSuppressVanillaAir(null, 100));
        assertFalse(DiveOxygenHud.shouldSuppressVanillaAir(null, 0));
    }
}
