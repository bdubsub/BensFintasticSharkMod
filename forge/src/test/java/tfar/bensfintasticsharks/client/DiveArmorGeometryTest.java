package tfar.bensfintasticsharks.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DiveArmorGeometryTest {
    @Test
    void helmetEnclosesHeadAndBootsRotateAtTheKnee() throws Exception {
        Path geometry = Path.of("../common/src/main/resources/assets/bensfintasticsharks/geo/item/armor/dive_armor.geo.json");
        JsonObject model = JsonParser.parseString(Files.readString(geometry)).getAsJsonObject()
                .getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
        int boots = 0;
        boolean helmet = false;
        for (var element : model.getAsJsonArray("bones")) {
            JsonObject bone = element.getAsJsonObject();
            String name = bone.get("name").getAsString();
            if (name.endsWith("Boot")) {
                assertEquals(12, bone.getAsJsonArray("pivot").get(1).getAsInt());
                boots++;
            }
            if (name.equals("armorHead")) {
                JsonObject shell = bone.getAsJsonArray("cubes").get(0).getAsJsonObject();
                JsonArray origin = shell.getAsJsonArray("origin");
                double bottom = origin.get(1).getAsDouble();
                double top = bottom + shell.getAsJsonArray("size").get(1).getAsDouble();
                assertTrue(bottom < 24 && bottom >= 23.5);
                assertTrue(top > 32 && top <= 32.5);
                helmet = true;
            }
        }
        assertEquals(2, boots);
        assertTrue(helmet);
    }

    @Test
    void suitLimbAndBodyCubesClearPlayerOuterSkinLayer() throws Exception {
        Path geometry = Path.of("../common/src/main/resources/assets/bensfintasticsharks/geo/item/armor/dive_armor.geo.json");
        JsonObject model = JsonParser.parseString(Files.readString(geometry)).getAsJsonObject()
                .getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
        int checked = 0;
        for (var element : model.getAsJsonArray("bones")) {
            JsonObject bone = element.getAsJsonObject();
            String name = bone.get("name").getAsString();
            if (!bone.has("cubes")) continue;
            if (name.equals("armorBody") || name.endsWith("Arm") || name.endsWith("Leg") || name.endsWith("Boot")) {
                for (var cubeEl : bone.getAsJsonArray("cubes")) {
                    JsonObject cube = cubeEl.getAsJsonObject();
                    if (!cube.has("inflate")) continue;
                    double inflate = cube.get("inflate").getAsDouble();
                    assertTrue(inflate > 0.25D,
                            name + " suit cube inflate " + inflate + " must exceed player 0.25 outer skin layer");
                    checked++;
                }
            }
        }
        assertEquals(19, checked);
    }

    @Test
    void bootAndLegDownFacesStayInBoundsAndAvoidHelmetUvRegion() throws Exception {
        Path geometry = Path.of("../common/src/main/resources/assets/bensfintasticsharks/geo/item/armor/dive_armor.geo.json");
        JsonObject model = JsonParser.parseString(Files.readString(geometry)).getAsJsonObject()
                .getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
        int checked = 0;
        for (var element : model.getAsJsonArray("bones")) {
            JsonObject bone = element.getAsJsonObject();
            String name = bone.get("name").getAsString();
            if (!name.equals("armorRightLeg") && !name.equals("armorRightBoot")
                    && !name.equals("armorLeftLeg") && !name.equals("armorLeftBoot")) continue;
            for (var cubeEl : bone.getAsJsonArray("cubes")) {
                JsonObject down = cubeEl.getAsJsonObject().getAsJsonObject("uv").getAsJsonObject("down");
                int u = down.getAsJsonArray("uv").get(0).getAsInt();
                int v = down.getAsJsonArray("uv").get(1).getAsInt();
                int su = down.getAsJsonArray("uv_size").get(0).getAsInt();
                int sv = down.getAsJsonArray("uv_size").get(1).getAsInt();
                int y0 = Math.min(v, v + sv);
                int y1 = Math.max(v, v + sv);
                int x0 = Math.min(u, u + su);
                int x1 = Math.max(u, u + su);
                assertTrue(x0 >= 0 && x1 <= 128 && y0 >= 0 && y1 <= 128,
                        name + " down face UV out of bounds: " + down);
                boolean hitsGoldHelmet = x0 == 8 && x1 == 12 && y0 == 50 && y1 == 54;
                assertTrue(!hitsGoldHelmet, name + " down face must not sample helmet gold pixels");
                checked++;
            }
        }
        assertEquals(12, checked);
    }
}
