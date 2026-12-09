package com.danielhw99.banner.service;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.concurrent.Semaphore;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;

@Component
public class BannerImageNormalizer {
    private final Semaphore decoding=new Semaphore(1);
    public record Normalized(byte[] bytes,String mime,int width,int height,String checksum,String sourceChecksum) {}
    public Normalized normalize(MultipartFile file) {
        if(file==null || file.isEmpty() || file.getSize()>5L*1024*1024) throw BannerPolicy.invalid("file");
        String content=file.getContentType();
        if(!"image/jpeg".equals(content) && !"image/png".equals(content)) throw BannerPolicy.invalid("file");
        if(!decoding.tryAcquire()) throw new ApiException(ErrorCode.RATE_LIMITED,2L);
        try {
            byte[] source=file.getBytes();
            if(source.length>5*1024*1024 || (content.equals("image/png") && animatedPng(source))) throw BannerPolicy.invalid("file");
            try(var input=new MemoryCacheImageInputStream(new ByteArrayInputStream(source))) {
            var readers=ImageIO.getImageReaders(input);
            if(!readers.hasNext()) throw BannerPolicy.invalid("file");
            var reader=readers.next();
            try {
                boolean[] warned={false};
                reader.addIIOReadWarningListener((sourceReader,message)->warned[0]=true);
                reader.setInput(input,false,true);
                String format=reader.getFormatName().toLowerCase(Locale.ROOT);
                if(!((format.equals("jpeg") && content.equals("image/jpeg")) || (format.equals("png") && content.equals("image/png"))))
                    throw BannerPolicy.invalid("file");
                int width=reader.getWidth(0),height=reader.getHeight(0);
                if(width<1 || height<1 || width>8192 || height>8192 || (long)width*height>24_000_000
                        || reader.getNumImages(true)!=1) throw BannerPolicy.invalid("file");
                var parameter=reader.getDefaultReadParam();
                int sample=Math.max(1,Math.max(width,height)/2048);
                parameter.setSourceSubsampling(sample,sample,0,0);
                BufferedImage original=reader.read(0,parameter);
                if(warned[0]) {original.flush();throw BannerPolicy.invalid("file");}
                double ratio=Math.min(1.0,2048.0/Math.max(width,height));
                int outputWidth=Math.max(1,(int)Math.round(width*ratio)),outputHeight=Math.max(1,(int)Math.round(height*ratio));
                BufferedImage result=new BufferedImage(outputWidth,outputHeight,
                        format.equals("png")?BufferedImage.TYPE_INT_ARGB:BufferedImage.TYPE_INT_RGB);
                Graphics2D graphics=result.createGraphics();
                try {
                    graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                    graphics.drawImage(original,0,0,outputWidth,outputHeight,null);
                } finally { graphics.dispose(); original.flush(); }
                var output=new ByteArrayOutputStream();
                ImageIO.write(result,format,output); result.flush();
                byte[] bytes=output.toByteArray();
                if(bytes.length==0 || bytes.length>2*1024*1024) throw BannerPolicy.invalid("file");
                return new Normalized(bytes,content,outputWidth,outputHeight,checksum(bytes),checksum(source));
            } finally { reader.dispose(); }
            }
        } catch(IOException | IllegalArgumentException invalid) { throw BannerPolicy.invalid("file"); }
        finally { decoding.release(); }
    }
    private boolean animatedPng(byte[] source) {
        // The JDK PNG reader ignores APNG animation chunks and reports only one image.
        int offset=8;
        while(offset+12<=source.length) {
            int length=java.nio.ByteBuffer.wrap(source,offset,4).getInt();
            if(length<0 || length>source.length-offset-12) throw BannerPolicy.invalid("file");
            var crc=new java.util.zip.CRC32();
            crc.update(source,offset+4,length+4);
            long stored=Integer.toUnsignedLong(java.nio.ByteBuffer.wrap(source,offset+8+length,4).getInt());
            if(crc.getValue()!=stored) throw BannerPolicy.invalid("file");
            if(source[offset+4]=='a' && source[offset+5]=='c' && source[offset+6]=='T' && source[offset+7]=='L') return true;
            offset+=12+length;
        }
        return false;
    }
    public static String checksum(byte[] bytes) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch(NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
}
