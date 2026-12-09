package com.danielhw99.banner.service;

import com.danielhw99.banner.config.BannerProperties;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class BannerImageStore {
    private final BannerProperties properties;
    public BannerImageStore(BannerProperties properties) { this.properties=properties; }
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
    public boolean available(String key,String checksum) {
        try {read(key,checksum);return true;} catch(ApiException missing) {return false;}
    }
    public void delete(String key) {
        try { Files.deleteIfExists(resolve(key)); }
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
