package tfar.bensfintasticsharks.item;

import net.minecraft.ChatFormatting;
import net.minecraft.util.RandomSource;
import org.junit.jupiter.api.Test;
import tfar.bensfintasticsharks.entity.BfsVariantHolder;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BfsVariantSelectionTest {
    @Test
    void randomIsTheFinalEggChoiceAndCyclesBackToTheFirstManualVariant() {
        assertEquals(1, BfsSpawnEggItem.nextVariantSelection(0, 3));
        assertEquals(2, BfsSpawnEggItem.nextVariantSelection(1, 3));
        assertEquals(BfsSpawnEggItem.RANDOM_VARIANT, BfsSpawnEggItem.nextVariantSelection(2, 3));
        assertEquals(0, BfsSpawnEggItem.nextVariantSelection(BfsSpawnEggItem.RANDOM_VARIANT, 3));
        assertEquals(0, BfsSpawnEggItem.nextVariantSelection(0, 0));
    }

    @Test
    void randomVariantSelectionSamplesEveryVariantIncludingRareAndEasterEggSkins() {
        BfsVariantHolder holder = new BfsVariantHolder() {
            @Override
            public int bfsVariantCount() {
                return 7;
            }

            @Override
            public void setBfsVariantId(int id) {
            }

            @Override
            public boolean isCommonBfsVariant(int id) {
                return id <= 2;
            }
        };

        RandomSource random = RandomSource.create(0xB5F5L);
        Map<Integer, Integer> counts = new HashMap<>();
        for (int i = 0; i < 21_000; i++) {
            int selected = holder.randomBfsVariantId(random);
            assertTrue(selected >= 0 && selected < 7, "selected out of range: " + selected);
            counts.merge(selected, 1, Integer::sum);
        }
        for (int id = 0; id < 7; id++) {
            int count = counts.getOrDefault(id, 0);
            assertTrue(count > 2_500 && count < 3_500,
                    "variant " + id + " should be sampled uniformly, got " + count);
        }
    }

    @Test
    void variantColorsMatchRarityTiers() {
        var def = BfsSpawnEggItem.VariantRarity.DEFAULT;
        var rare = BfsSpawnEggItem.VariantRarity.RARE;
        var egg = BfsSpawnEggItem.VariantRarity.EASTER_EGG;
        var greatWhite = new BfsSpawnEggItem.VariantRarity[]{def, def, def, rare, rare, egg, egg};
        var thresher = new BfsSpawnEggItem.VariantRarity[]{def, rare, rare, egg};
        var whitetip = new BfsSpawnEggItem.VariantRarity[]{def, def, def, def, def, rare};
        var lobster = new BfsSpawnEggItem.VariantRarity[]{def, def, def, rare, rare};

        assertEquals(ChatFormatting.GRAY, BfsSpawnEggItem.variantColor(0, greatWhite));
        assertEquals(ChatFormatting.GRAY, BfsSpawnEggItem.variantColor(2, greatWhite));
        assertEquals(ChatFormatting.RED, BfsSpawnEggItem.variantColor(3, greatWhite));
        assertEquals(ChatFormatting.RED, BfsSpawnEggItem.variantColor(4, greatWhite));
        assertEquals(ChatFormatting.GOLD, BfsSpawnEggItem.variantColor(5, greatWhite));
        assertEquals(ChatFormatting.GOLD, BfsSpawnEggItem.variantColor(6, greatWhite));
        assertEquals(ChatFormatting.AQUA, BfsSpawnEggItem.variantColor(BfsSpawnEggItem.RANDOM_VARIANT, greatWhite));

        assertEquals(ChatFormatting.GRAY, BfsSpawnEggItem.variantColor(0, thresher));
        assertEquals(ChatFormatting.RED, BfsSpawnEggItem.variantColor(1, thresher));
        assertEquals(ChatFormatting.RED, BfsSpawnEggItem.variantColor(2, thresher));
        assertEquals(ChatFormatting.GOLD, BfsSpawnEggItem.variantColor(3, thresher));

        assertEquals(ChatFormatting.GRAY, BfsSpawnEggItem.variantColor(0, whitetip));
        assertEquals(ChatFormatting.GRAY, BfsSpawnEggItem.variantColor(4, whitetip));
        assertEquals(ChatFormatting.RED, BfsSpawnEggItem.variantColor(5, whitetip));

        assertEquals(ChatFormatting.GRAY, BfsSpawnEggItem.variantColor(2, lobster));
        assertEquals(ChatFormatting.RED, BfsSpawnEggItem.variantColor(3, lobster));
        assertEquals(ChatFormatting.RED, BfsSpawnEggItem.variantColor(4, lobster));

        assertEquals(BfsSpawnEggItem.TINT_DEFAULT, BfsSpawnEggItem.variantTint(0, greatWhite));
        assertEquals(BfsSpawnEggItem.TINT_DEFAULT, BfsSpawnEggItem.variantTint(3, greatWhite));
        assertEquals(BfsSpawnEggItem.TINT_DEFAULT, BfsSpawnEggItem.variantTint(5, greatWhite));
        assertEquals(BfsSpawnEggItem.TINT_DEFAULT, BfsSpawnEggItem.variantTint(BfsSpawnEggItem.RANDOM_VARIANT, greatWhite));

        assertEquals("Variant 6 / 7 (Specimen-8)", BfsSpawnEggItem.formatVariantLabel(5, 7, "Specimen-8", true));
        assertEquals("Variant 1/4", BfsSpawnEggItem.formatVariantLabel(0, 4, null, false));
        assertEquals("Random", BfsSpawnEggItem.formatVariantLabel(BfsSpawnEggItem.RANDOM_VARIANT, 7, null, true));
    }
}
