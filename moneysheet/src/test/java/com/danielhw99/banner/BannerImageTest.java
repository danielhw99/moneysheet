package com.danielhw99.banner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import com.danielhw99.banner.config.BannerProperties;
import com.danielhw99.banner.service.BannerImageNormalizer;
import com.danielhw99.banner.service.BannerImageStore;
import com.danielhw99.common.error.ApiException;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

class BannerImageTest {
    @TempDir Path directory;
    @Test void preservesAspectRatioAndUsesImmutableVerifiedStorage() throws Exception {
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(3200, 800, BufferedImage.TYPE_INT_RGB), "png", bytes);
        var image = new BannerImageNormalizer().normalize(new MockMultipartFile("file", "../x.svg", "image/png", bytes.toByteArray()));
        assertThat(image.width()).isEqualTo(2048);
        assertThat(image.height()).isEqualTo(512);
        var properties = new BannerProperties(); properties.setStorageRoot(directory);
        var store = new BannerImageStore(properties);
        String key = store.write(image);
        assertThat(store.read(key, image.checksum())).containsExactly(image.bytes());
        Files.write(directory.resolve(key), new byte[] {1});
        assertThatThrownBy(() -> store.read(key, image.checksum())).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> store.read("../outside", image.checksum())).isInstanceOf(ApiException.class);
    }
    @Test void rejectsExecutableOrMismatchedContent() throws Exception {
        var normalizer = new BannerImageNormalizer();
        assertThatThrownBy(() -> normalizer.normalize(new MockMultipartFile("file", "x.svg", "image/svg+xml", "<svg/>".getBytes())))
                .isInstanceOf(ApiException.class);
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB), "png", bytes);
        assertThatThrownBy(() -> normalizer.normalize(new MockMultipartFile("file", "x.jpg", "image/jpeg", bytes.toByteArray())))
                .isInstanceOf(ApiException.class);
    }
}
