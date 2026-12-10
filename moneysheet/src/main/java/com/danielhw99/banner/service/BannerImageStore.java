package com.danielhw99.banner.service;

import com.danielhw99.banner.config.BannerProperties;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.LongSupplier;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class BannerImageStore {
    private final BannerProperties properties;
    private static final long AVAILABILITY_TTL_NANOS=10_000_000_000L;
    private static final int MAX_AVAILABILITY_ENTRIES=512;
    private record Verified(String checksum,long size,FileTime modified,Object fileKey,long checked) {}
    private final Map<Path,Verified> verified=new LinkedHashMap<>();
    private final LongSupplier nanoTime;
    @org.springframework.beans.factory.annotation.Autowired
    public BannerImageStore(BannerProperties properties) { this(properties,System::nanoTime); }
    BannerImageStore(BannerProperties properties,LongSupplier nanoTime) { this.properties=properties;this.nanoTime=nanoTime; }
    public synchronized String write(BannerImageNormalizer.Normalized image) {
        Path file=null;
        try {
            Path root=root(); Files.createDirectories(root);
            try(var entries=Files.list(root)) {
                long used=entries.filter(p->Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)).mapToLong(p->{
                    try {return Files.size(p);} catch(IOException error) {throw new IllegalStateException("Banner storage unavailable");}
                }).sum();
                if(used+image.bytes().length>properties.getMaxStorageBytes()) throw new ApiException(ErrorCode.CONFLICT,"file","배너 이미지 저장 공간을 확인해 주세요.");
            }
            String key=UUID.randomUUID().toString(); file=root.resolve(key);
            Files.write(file,image.bytes(),StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE);
            return key;
        } catch(IOException error) {
            if(file!=null) delete(file.getFileName().toString());
            throw new IllegalStateException("Banner storage unavailable");
        }
    }
    public byte[] read(String key,String checksum) {
        try {
            Path file=resolve(key);
            if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS) || Files.size(file)>2*1024*1024) throw new ApiException(ErrorCode.NOT_FOUND);
            byte[] bytes=Files.readAllBytes(file);
            if(!BannerImageNormalizer.checksum(bytes).equals(checksum)) throw new ApiException(ErrorCode.NOT_FOUND);
            return bytes;
        } catch(IOException error) { throw new ApiException(ErrorCode.NOT_FOUND); }
    }
    public synchronized boolean available(String key,String checksum) {
        // UUID content is immutable. Metadata is still checked on every lookup;
        // actual image responses always use read(), never this availability cache.
        Path file=null;
        try {
            file=resolve(key);
            var attributes=Files.readAttributes(file,BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS);
            if(!attributes.isRegularFile() || attributes.size()>2*1024*1024) {verified.remove(file);return false;}
            long now=nanoTime.getAsLong();var cached=verified.get(file);
            if(cached!=null && now-cached.checked()>=0 && now-cached.checked()<AVAILABILITY_TTL_NANOS
                    && cached.checksum().equals(checksum) && cached.size()==attributes.size()
                    && cached.modified().equals(attributes.lastModifiedTime()) && Objects.equals(cached.fileKey(),attributes.fileKey())) return true;
            verified.remove(file);
            read(key,checksum);
            if(verified.size()>=MAX_AVAILABILITY_ENTRIES) verified.remove(verified.keySet().iterator().next());
            verified.put(file,new Verified(checksum,attributes.size(),attributes.lastModifiedTime(),attributes.fileKey(),now));
            return true;
        } catch(ApiException | IOException missing) {verified.remove(file);return false;}
    }
    public synchronized void delete(String key) {
        try { Path file=resolve(key);verified.remove(file);Files.deleteIfExists(file); }
        catch(IOException ignored) { /* Leave an unreferenced immutable file for operator reconciliation. */ }
    }
    private Path resolve(String key) {
        try {if(!UUID.fromString(key).toString().equals(key)) throw new IllegalArgumentException();}
        catch(RuntimeException invalid) {throw new ApiException(ErrorCode.NOT_FOUND);}
        Path file=root().resolve(key);
        if(Files.isSymbolicLink(file)) throw new ApiException(ErrorCode.NOT_FOUND);
        return file;
    }
    private Path root() {
        Path root=properties.getStorageRoot().toAbsolutePath().normalize();
        for(Path current=root;current!=null;current=current.getParent()) {
            if(Files.isSymbolicLink(current)) throw new IllegalStateException("Banner storage cannot use symbolic links");
        }
        return root;
    }
}
