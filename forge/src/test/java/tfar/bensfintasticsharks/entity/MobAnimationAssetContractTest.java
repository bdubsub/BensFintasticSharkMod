package tfar.bensfintasticsharks.entity;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import tfar.bensfintasticsharks.item.SharkCodexItem;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MobAnimationAssetContractTest {

    private static Path assetsRoot() {
        Path direct = Path.of("common/src/main/resources/assets/bensfintasticsharks");
        if (Files.isDirectory(direct)) {
            return direct;
        }
        return Path.of("../common/src/main/resources/assets/bensfintasticsharks");
    }

    private static Set<String> loadAnimationNames(String fileName) throws IOException {
        Path path = assetsRoot().resolve("animations/entity").resolve(fileName);
        assertTrue(Files.isRegularFile(path), "Missing animation file: " + path);
        JsonObject root = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
        JsonObject animations = root.getAsJsonObject("animations");
        return new HashSet<>(animations.keySet());
    }

    private static Set<String> loadGeoBoneNames(String fileName) throws IOException {
        Path path = assetsRoot().resolve("geo/entity").resolve(fileName);
        assertTrue(Files.isRegularFile(path), "Missing geo file: " + path);
        JsonObject root = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
        JsonObject geo = root.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
        JsonObject desc = geo.getAsJsonObject("description");
        assertEquals(256, desc.get("texture_width").getAsInt(), fileName + " texture_width");
        assertEquals(256, desc.get("texture_height").getAsInt(), fileName + " texture_height");
        Set<String> bones = new HashSet<>();
        for (JsonElement element : geo.getAsJsonArray("bones")) {
            bones.add(element.getAsJsonObject().get("name").getAsString());
        }
        return bones;
    }

    @Test
    void updatedMobControllersReferenceValidAnimationClips() throws IOException {
        Map<String, List<String>> expected = Map.ofEntries(
                Map.entry("american_lobster.animation.json", List.of(
                        "animation.american_lobster.idle",
                        "animation.american_lobster.crawl",
                        "animation.american_lobster.swim",
                        "animation.american_lobster.beached",
                        "animation.american_lobster.snip",
                        "animation.american_lobster.death"
                )),
                Map.entry("bottlenose_dolphin.animation.json", List.of(
                        "animation.bottlenose_dolphin.swim",
                        "animation.bottlenose_dolphin.idle",
                        "animation.bottlenose_dolphin.beached",
                        "animation.bottlenose_dolphin.breach",
                        "animation.bottlenose_dolphin.death"
                )),
                Map.entry("caribbean_reef_octopus.animation.json", List.of(
                        "animation.caribbean_reef_octopus.idle_ground",
                        "animation.caribbean_reef_octopus.walk_ground",
                        "animation.caribbean_reef_octopus.swim_new",
                        "animation.caribbean_reef_octopus.swim_fast",
                        "animation.caribbean_reef_octopus.beached",
                        "animation.caribbean_reef_octopus.death"
                )),
                Map.entry("common_octopus.animation.json", List.of(
                        "animation.common_octopus.idle_on_ground",
                        "animation.common_octopus.crawl_sea_floor",
                        "animation.common_octopus.swim_new",
                        "animation.common_octopus.swim_fast_new",
                        "animation.common_octopus.beached",
                        "animation.common_octopus.death"
                )),
                Map.entry("common_stingray.animation.json", List.of(
                        "animation.common_stingray.idle2",
                        "animation.common_stingray.swim_new",
                        "animation.common_stingray.swim_fast",
                        "animation.common_stingray.grabbed",
                        "animation.common_stingray.death2"
                )),
                Map.entry("giant_moray_eel.animation.json", List.of(
                        "animation.giant_moray_eel.swim",
                        "animation.giant_moray_eel.bite",
                        "animation.giant_moray_eel.beached3",
                        "animation.giant_moray_eel.death"
                )),
                Map.entry("green_sea_turtle.animation.json", List.of(
                        "animation.green_sea_turtle.idle_swim",
                        "animation.green_sea_turtle.swim_new",
                        "animation.green_sea_turtle.swim_fast",
                        "animation.green_sea_turtle.crawl_new",
                        "animation.green_sea_turtle.crawl_idle"
                )),
                Map.entry("harbor_seal.animation.json", List.of(
                        "bask3",
                        "move.walk",
                        "swim_new",
                        "swim_fast_new2",
                        "grabbed",
                        "breaching",
                        "death",
                        "death_water"
                )),
                Map.entry("orca.animation.json", List.of(
                        "idle", "swim", "swim_fast", "beached3", "breach_new", "bite_right", "thrash"
                )),
                Map.entry("orca_female.animation.json", List.of(
                        "idle", "swim", "swim_fast", "beached3", "breach_new", "bite_right", "thrash"
                )),
                Map.entry("sandtiger_shark.animation.json", List.of(
                        "animation.sandtigershark.idle",
                        "animation.sandtigershark.swim_new",
                        "animation.sandtigershark.swim_fast_new",
                        "animation.sandtigershark.bite_new",
                        "animation.sandtigershark.thrash",
                        "animation.sandtigershark.beached3",
                        "animation.sandtigershark.death"
                )),
                Map.entry("tiger_shark.animation.json", List.of(
                        "animation.tigershark.idle",
                        "animation.tigershark.swim_new",
                        "animation.tigershark.fast_swim_new",
                        "animation.tigershark.bite_new2",
                        "animation.tigershark.thrash",
                        "animation.tigershark.beached",
                        "animation.tigershark.death"
                ))
        );

        for (Map.Entry<String, List<String>> entry : expected.entrySet()) {
            Set<String> available = loadAnimationNames(entry.getKey());
            for (String clip : entry.getValue()) {
                assertTrue(available.contains(clip),
                        entry.getKey() + " is missing animation clip: " + clip);
            }
        }
    }

    @Test
    void femaleAndMaleOrcaModelsShareExactBoneHierarchy() throws IOException {
        Set<String> maleBones = loadGeoBoneNames("orca.geo.json");
        Set<String> femaleBones = loadGeoBoneNames("orca_female.geo.json");
        assertEquals(maleBones, femaleBones, "Male and female orca models must share identical bone names");
        assertEquals(2, OrcaEntity.Variant.values().length);
    }

    @Test
    void maleOrcaDorsalFinPivotSitsAtFinBase() throws IOException {
        Path path = assetsRoot().resolve("geo/entity/orca.geo.json");
        JsonObject root = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
        JsonObject geo = root.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
        Double pivotY = null;
        for (JsonElement element : geo.getAsJsonArray("bones")) {
            JsonObject bone = element.getAsJsonObject();
            if ("DorsalFin".equals(bone.get("name").getAsString())) {
                pivotY = bone.getAsJsonArray("pivot").get(1).getAsDouble();
                break;
            }
        }
        assertTrue(pivotY != null && pivotY >= 30.0 && pivotY <= 35.0,
                "Male Orca DorsalFin pivot Y must sit at fin base (~32), found: " + pivotY);
    }

    @Test
    void entityAnimationsNeverUseBedrockQShortHand() throws IOException {
        Path animDir = assetsRoot().resolve("animations/entity");
        try (var stream = Files.list(animDir)) {
            for (Path file : stream.filter(p -> p.getFileName().toString().endsWith(".animation.json")).toList()) {
                String content = Files.readString(file);
                assertFalse(content.contains("q.anim_time"),
                        file.getFileName() + " must use GeckoLib query.anim_time instead of Bedrock q.anim_time");
            }
        }
    }

    @Test
    void codexIsReenabledAsWipAndTemporaryBucketsAreDisabled() {
        assertTrue(SharkCodexItem.ENABLED);
        assertFalse(tfar.bensfintasticsharks.item.BfsMobBucketItem.ENABLED);
        assertFalse(tfar.bensfintasticsharks.item.ChumBucketItem.ENABLED);
    }
}
