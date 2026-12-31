package tfar.bensfintasticsharks.entity;

final class TigerBiteTiming {
    private static final int AUTHORED_IMPACT_TICKS = 12;

    private TigerBiteTiming() {
    }

    static int impactDelayTicks() {
        return AUTHORED_IMPACT_TICKS;
    }
}
