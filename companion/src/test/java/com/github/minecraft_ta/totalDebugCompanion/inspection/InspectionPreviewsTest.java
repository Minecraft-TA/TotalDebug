package com.github.minecraft_ta.totalDebugCompanion.inspection;

import static org.junit.jupiter.api.Assertions.*;

import com.github.minecraft_ta.totaldebug.protocol.inspection.InspectionAppearance;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import javax.imageio.ImageIO;

class InspectionPreviewsTest {
    @TempDir Path directory;

    @Test
    void aFailedResourceSwitchDoesNotPreventReturningToThePreviousPack() throws Exception {
        var texture = directory.resolve("layers/0/assets/test/textures/item/sample.png");
        var model = directory.resolve("layers/0/assets/test/models/item/sample.json");
        Files.createDirectories(texture.getParent());
        Files.createDirectories(model.getParent());
        var image = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, 0xFF12AB34);
        ImageIO.write(image, "png", texture.toFile());
        Files.writeString(
                model,
                """
                {"parent":"builtin/generated","gui_light":"front","textures":{"layer0":"test:item/sample"}}
                """);
        try (var previews = new InspectionPreviews()) {
            var valid = appearance(directory);
            assertEquals(
                    0xFF12AB34,
                    previews.render(valid)
                            .get(5, TimeUnit.SECONDS)
                            .get("test:sample")
                            .getRGB(64, 64));
            assertThrows(
                    ExecutionException.class,
                    () ->
                            previews.render(appearance(directory.resolve("missing.zip")))
                                    .get(5, TimeUnit.SECONDS));
            assertEquals(
                    0xFF12AB34,
                    previews.render(valid)
                            .get(5, TimeUnit.SECONDS)
                            .get("test:sample")
                            .getRGB(64, 64));
        }
    }

    private static InspectionAppearance appearance(Path root) {
        return new InspectionAppearance(
                root.toString(),
                1,
                Map.of("test:sample", new InspectionAppearance.Item("test:item/sample", Map.of())),
                InspectionAppearance.State.READY,
                "");
    }
}
