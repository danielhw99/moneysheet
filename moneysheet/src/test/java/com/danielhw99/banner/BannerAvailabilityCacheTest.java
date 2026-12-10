package com.danielhw99.banner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.danielhw99.banner.config.BannerProperties;
import com.danielhw99.banner.service.BannerImageNormalizer;
import com.danielhw99.banner.service.BannerImageStore;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BannerAvailabilityCacheTest {
    @TempDir Path directory;
    private BannerImageStore store() {
        var properties=new BannerProperties();properties.setStorageRoot(directory);
        return spy(new BannerImageStore(properties));
    }
    private BannerImageNormalizer.Normalized image() {
        byte[] bytes={1,2,3};String hash=BannerImageNormalizer.checksum(bytes);
        return new BannerImageNormalizer.Normalized(bytes,"image/png",1,1,hash,hash);
    }
    @Test void repeatedAvailabilityAvoidsFullFileReadsButImageResponsesStillVerify() {
        var store=store();var image=image();String key=store.write(image);
        assertThat(store.available(key,image.checksum())).isTrue();
        assertThat(store.available(key,image.checksum())).isTrue();
        verify(store,times(1)).read(key,image.checksum());
        assertThat(store.read(key,image.checksum())).containsExactly(image.bytes());
        verify(store,times(2)).read(key,image.checksum());
    }
    @Test void missingChangedAndWrongChecksumAreNotHiddenByCache() throws Exception {
        var store=store();var image=image();String key=store.write(image);Path path=directory.resolve(key);
        assertThat(store.available(key,image.checksum())).isTrue();
        assertThat(store.available(key,"a".repeat(64))).isFalse();
        Files.write(path,new byte[]{3,2,1});Files.setLastModifiedTime(path,FileTime.fromMillis(System.currentTimeMillis()+5000));
        assertThat(store.available(key,image.checksum())).isFalse();
        Files.delete(path);assertThat(store.available(key,image.checksum())).isFalse();
    }
}
