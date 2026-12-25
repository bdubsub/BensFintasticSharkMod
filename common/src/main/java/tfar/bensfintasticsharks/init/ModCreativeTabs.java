package tfar.bensfintasticsharks.init;

import net.minecraft.world.item.CreativeModeTab;
import tfar.bensfintasticsharks.BensFintasticSharks;
import tfar.bensfintasticsharks.TextComponents;
import tfar.bensfintasticsharks.item.HiddenItem;
import tfar.bensfintasticsharks.item.SharkCodexItem;

public class ModCreativeTabs {

    public static final CreativeModeTab TAB = CreativeModeTab.builder(null,-1)
            .title(TextComponents.TAB_TITLE)
            .displayItems((itemDisplayParameters, output) -> {
                BensFintasticSharks.getKnownItems()
                        .filter(item -> !(item instanceof HiddenItem))
                        .filter(item -> SharkCodexItem.ENABLED
                                || (item != ModItems.SHARK_CODEX
                                && item != ModItems.CODEX_PAGE
                                && item != ModItems.CODEX_VOLUME))
                        .filter(item -> tfar.bensfintasticsharks.item.BfsMobBucketItem.ENABLED
                                || !(item instanceof tfar.bensfintasticsharks.item.BfsMobBucketItem))
                        .filter(item -> tfar.bensfintasticsharks.item.ChumBucketItem.ENABLED
                                || !(item instanceof tfar.bensfintasticsharks.item.ChumBucketItem))
                        .forEach(output::accept);
            })
            .icon(ModItems.BFS_LOGO::getDefaultInstance).build();

}
