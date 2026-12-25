package tfar.bensfintasticsharks.gore;

import net.minecraftforge.common.ForgeConfigSpec;

/** Persistent client-local preferences (bfs-client.toml). Never sent to the server. */
public final class BfsClientGoreConfig {
    public enum DiveHudPosition {
        ABOVE_HOTBAR,
        TOP_LEFT,
        TOP_RIGHT
    }

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();

    public static final ForgeConfigSpec.BooleanValue ENABLED;
    public static final ForgeConfigSpec.BooleanValue SCALE_BLOOD_BY_MOB_SIZE;
    public static final ForgeConfigSpec.BooleanValue DIVE_HUD_ENABLED;
    public static final ForgeConfigSpec.EnumValue<DiveHudPosition> DIVE_HUD_POSITION;
    public static final ForgeConfigSpec.BooleanValue SPYGLASS_HUD_ENABLED;
    public static final ForgeConfigSpec SPEC;

    static {
        BUILDER.push("visuals");
        ENABLED = BUILDER.comment("Show temporary blood, wound and remains effects on this client.")
                .define("gore", true);
        SCALE_BLOOD_BY_MOB_SIZE = BUILDER.comment("Scale blood explosion particle counts, chunks, and spread by mob size (Small/Medium/Large/Huge).")
                .define("scaleBloodByMobSize", true);
        BUILDER.pop();

        BUILDER.push("dive");
        DIVE_HUD_ENABLED = BUILDER.comment("Show the Dive Suit oxygen and underwater swim-dash HUD overlay.")
                .define("hudEnabled", true);
        DIVE_HUD_POSITION = BUILDER.comment("Position of the Dive Suit oxygen and swim-dash gauge (ABOVE_HOTBAR, TOP_LEFT, TOP_RIGHT).")
                .defineEnum("hudPosition", DiveHudPosition.ABOVE_HOTBAR);
        SPYGLASS_HUD_ENABLED = BUILDER.comment("Show the Species Identification HUD card when viewing BFS marine life through a Spyglass.")
                .define("spyglassIdEnabled", true);
        BUILDER.pop();

        SPEC = BUILDER.build();
    }

    private BfsClientGoreConfig() {
    }

    public static boolean enabled() {
        return SPEC.isLoaded() ? ENABLED.get() : true;
    }

    public static boolean scaleBloodByMobSize() {
        return SPEC.isLoaded() ? SCALE_BLOOD_BY_MOB_SIZE.get() : true;
    }

    public static void setEnabled(boolean enabled) {
        ENABLED.set(enabled);
        SPEC.save();
    }

    public static boolean diveHudEnabled() {
        return SPEC.isLoaded() ? DIVE_HUD_ENABLED.get() : true;
    }

    public static DiveHudPosition diveHudPosition() {
        return SPEC.isLoaded() ? DIVE_HUD_POSITION.get() : DiveHudPosition.ABOVE_HOTBAR;
    }

    public static boolean spyglassHudEnabled() {
        return SPEC.isLoaded() ? SPYGLASS_HUD_ENABLED.get() : true;
    }
}
