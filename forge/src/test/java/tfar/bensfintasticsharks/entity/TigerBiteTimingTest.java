package tfar.bensfintasticsharks.entity;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TigerBiteTimingTest {
    @Test
    void biteDamageUsesAuthoredJawPeak() {
        assertEquals(12, TigerBiteTiming.impactDelayTicks(),
                "animation.tigershark.bite_new2 (1.125s) closes jaws at 0.50s + 5t crossfade = 12 ticks");
    }
}
