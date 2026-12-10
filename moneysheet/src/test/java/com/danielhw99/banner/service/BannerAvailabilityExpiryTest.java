package com.danielhw99.banner.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import com.danielhw99.banner.config.BannerProperties;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BannerAvailabilityExpiryTest {
    @TempDir Path root;
    @Test void sameMetadataCannotKeepCorruptionHiddenAfterTenSeconds() throws Exception {
        var config=new BannerProperties();config.setStorageRoot(root);var time=new AtomicLong();
        var store=spy(new BannerImageStore(config,time::get));byte[] bytes={1,2,3};String hash=BannerImageNormalizer.checksum(bytes);
        String key=store.write(new BannerImageNormalizer.Normalized(bytes,"image/png",1,1,hash,hash));
        assertThat(store.available(key,hash)).isTrue();
        var path=root.resolve(key);var modified=java.nio.file.Files.getLastModifiedTime(path);
        java.nio.file.Files.write(path,new byte[]{3,2,1});java.nio.file.Files.setLastModifiedTime(path,modified);
        time.set(10_000_000_000L);
        assertThat(store.available(key,hash)).isFalse();verify(store,times(2)).read(key,hash);
    }
    @Test void availabilityCacheIsBoundedTo512SuccessfulFiles() {
        var config=new BannerProperties();config.setStorageRoot(root);
        var store=spy(new BannerImageStore(config,()->0L));byte[] bytes={1};String hash=BannerImageNormalizer.checksum(bytes);
        var image=new BannerImageNormalizer.Normalized(bytes,"image/png",1,1,hash,hash);
        String first=store.write(image);assertThat(store.available(first,hash)).isTrue();
        for(int i=0;i<512;i++)assertThat(store.available(store.write(image),hash)).isTrue();
        assertThat(store.available(first,hash)).isTrue();verify(store,times(2)).read(first,hash);
    }
}
