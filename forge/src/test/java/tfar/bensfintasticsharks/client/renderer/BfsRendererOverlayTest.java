package tfar.bensfintasticsharks.client.renderer;

import net.minecraft.client.renderer.texture.OverlayTexture;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BfsRendererOverlayTest {

    private static final List<String> MOB_RENDERERS = List.of(
            "AmericanLobsterRenderer.java",
            "AtlanticCodRenderer.java",
            "AtlanticSalmonRenderer.java",
            "BlackSeaNettleJellyfishRenderer.java",
            "BlacktipReefSharkRenderer.java",
            "BottlenoseDolphinRenderer.java",
            "CannonballJellyfishRenderer.java",
            "CaribbeanReefOctopusRenderer.java",
            "CommonOctopusRenderer.java",
            "CommonStingrayRenderer.java",
            "CommonThresherRenderer.java",
            "GiantMorayEelRenderer.java",
            "GreatHammerheadRenderer.java",
            "GreatWhiteRenderer.java",
            "GreenSeaTurtleRenderer.java",
            "HarborSealRenderer.java",
            "NautilusRenderer.java",
            "OceanicWhitetipSharkRenderer.java",
            "OrcaRenderer.java",
            "SandtigerSharkRenderer.java",
            "ShortfinMakoRenderer.java",
            "TigerSharkRenderer.java"
    );

    @Test
    void noHurtOverlayMatchesMinecraftNoOverlay() {
        assertEquals(OverlayTexture.NO_OVERLAY, BfsGeoEntityRenderer.noHurtOverlay(0.0F));
    }

    @Test
    void allTwentyTwoMobRenderersExtendBfsGeoEntityRenderer() throws IOException {
        Path rendererDir = Path.of("src/main/java/tfar/bensfintasticsharks/client/renderer");
        if (!Files.isDirectory(rendererDir)) {
            rendererDir = Path.of("forge/src/main/java/tfar/bensfintasticsharks/client/renderer");
        }
        assertTrue(Files.isDirectory(rendererDir), "Expected renderer directory: " + rendererDir.toAbsolutePath());

        for (String fileName : MOB_RENDERERS) {
            String source = Files.readString(rendererDir.resolve(fileName));
            assertTrue(source.contains("extends BfsGeoEntityRenderer<"),
                    fileName + " should extend BfsGeoEntityRenderer");
            assertFalse(source.contains("extends GeoEntityRenderer<"),
                    fileName + " must not extend GeoEntityRenderer directly");
        }
    }
}
