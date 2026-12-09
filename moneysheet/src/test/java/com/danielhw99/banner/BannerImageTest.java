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
    @Test void rejectsTruncatedJpegButKeepsValidJpeg() throws Exception {
        var bytes=new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(40,20,BufferedImage.TYPE_INT_RGB),"jpeg",bytes);
        byte[] jpeg=bytes.toByteArray();var normalizer=new BannerImageNormalizer();
        assertThat(normalizer.normalize(new MockMultipartFile("file","valid.jpg","image/jpeg",jpeg)).width()).isEqualTo(40);
        byte[] truncated=java.util.Arrays.copyOf(jpeg,jpeg.length-2);
        assertThatThrownBy(()->normalizer.normalize(new MockMultipartFile("file","truncated.jpg","image/jpeg",truncated)))
                .isInstanceOf(ApiException.class);
    }
    @Test void rejectsPngWithBadAncillaryChunkCrc() throws Exception {
        var bytes=new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(10,10,BufferedImage.TYPE_INT_RGB),"png",bytes);
        byte[] png=bytes.toByteArray();
        var chunk=new ByteArrayOutputStream();var data=new java.io.DataOutputStream(chunk);
        data.writeInt(3);data.writeBytes("tEXt");data.write(new byte[]{'a',0,'b'});data.writeInt(0);
        var corrupt=new ByteArrayOutputStream();corrupt.write(png,0,33);corrupt.write(chunk.toByteArray());corrupt.write(png,33,png.length-33);
        assertThatThrownBy(()->new BannerImageNormalizer().normalize(new MockMultipartFile("file","bad-crc.png","image/png",corrupt.toByteArray())))
                .isInstanceOf(ApiException.class);
    }
    @Test void rejectsAnimatedPngEvenWhenJdkReaderOnlyReportsDefaultFrame() throws Exception {
        var bytes=new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(10,10,BufferedImage.TYPE_INT_RGB),"png",bytes);
        byte[] png=bytes.toByteArray();
        var chunk=new ByteArrayOutputStream();var data=new java.io.DataOutputStream(chunk);
        data.writeInt(8);data.writeBytes("acTL");data.writeInt(2);data.writeInt(0);
        var crc=new java.util.zip.CRC32();crc.update(chunk.toByteArray(),4,12);data.writeInt((int)crc.getValue());
        var animated=new ByteArrayOutputStream();animated.write(png,0,33);animated.write(chunk.toByteArray());animated.write(png,33,png.length-33);
        assertThatThrownBy(()->new BannerImageNormalizer().normalize(new MockMultipartFile("file","animated.png","image/png",animated.toByteArray())))
                .isInstanceOf(ApiException.class);
    }
}
