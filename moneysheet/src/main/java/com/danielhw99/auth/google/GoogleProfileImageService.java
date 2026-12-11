package com.danielhw99.auth.google;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Semaphore;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicReference;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.user.service.AvatarNormalizer;
import org.springframework.stereotype.Service;

/** Optional, bounded import of a picture claim from a verified Google identity. */
@Service
public class GoogleProfileImageService {
 private static final Set<String> HOSTS=Set.of("lh3.googleusercontent.com","lh4.googleusercontent.com","lh5.googleusercontent.com","lh6.googleusercontent.com");
 private final AvatarNormalizer normalizer;
 private final Semaphore permits=new Semaphore(2);
 public GoogleProfileImageService(AvatarNormalizer normalizer){this.normalizer=normalizer;}
 static URI allowedUri(String value){
  if(value==null||value.length()>2048)return null;
  try{var uri=URI.create(value);return "https".equalsIgnoreCase(uri.getScheme())&&uri.getHost()!=null&&HOSTS.contains(uri.getHost().toLowerCase(Locale.ROOT))
   &&uri.getRawUserInfo()==null&&uri.getRawFragment()==null&&(uri.getPort()==-1||uri.getPort()==443)?uri:null;
  }catch(IllegalArgumentException invalid){return null;}
 }
 HttpURLConnection open(URI uri)throws IOException{return (HttpURLConnection)uri.toURL().openConnection();}
 long timeoutMillis(){return 4000L;}
 public byte[] load(String value){
  URI uri=allowedUri(value);if(uri==null||!permits.tryAcquire())return null;
  long deadline=System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(timeoutMillis());
  var opened=new AtomicReference<HttpURLConnection>();
  var task=new FutureTask<byte[]>(()->fetch(uri,deadline,opened));
  Thread.ofVirtual().name("google-photo").start(()->{try{task.run();}finally{permits.release();}});
  try{return task.get(Math.max(1L,deadline-System.nanoTime()),TimeUnit.NANOSECONDS);}
  catch(InterruptedException interrupted){Thread.currentThread().interrupt();return null;}
  catch(TimeoutException|ExecutionException unavailable){return null;}
  finally{if(!task.isDone()){task.cancel(true);var connection=opened.get();if(connection!=null)Thread.ofVirtual().name("google-photo-close").start(connection::disconnect);}}
 }
 private byte[] fetch(URI uri,long deadline,AtomicReference<HttpURLConnection> opened){
  HttpURLConnection connection=null;
  try{
   connection=open(uri);opened.set(connection);if(Thread.currentThread().isInterrupted()||System.nanoTime()>=deadline)return null;connection.setConnectTimeout(2000);connection.setReadTimeout(2000);connection.setInstanceFollowRedirects(false);connection.setUseCaches(false);
   connection.setRequestProperty("Accept","image/jpeg,image/png");
   if(System.nanoTime()>=deadline||connection.getResponseCode()!=200||System.nanoTime()>=deadline)return null;
   String type=connection.getContentType();if(type==null)return null;type=type.split(";",2)[0].strip().toLowerCase(Locale.ROOT);
   if(!Set.of("image/jpeg","image/png").contains(type)||connection.getContentLengthLong()>AvatarNormalizer.MAX_UPLOAD_BYTES)return null;
   try(var input=connection.getInputStream();var output=new ByteArrayOutputStream()){
    byte[] chunk=new byte[8192];int count;
    while((count=input.read(chunk))!=-1){
     if(System.nanoTime()>deadline||output.size()+count>AvatarNormalizer.MAX_UPLOAD_BYTES)return null;
     output.write(chunk,0,count);
    }
    if(System.nanoTime()>deadline)return null;
    return normalizer.normalize(output.toByteArray(),type);
   }
  }catch(IOException|IllegalArgumentException|ApiException unavailable){return null;}
  finally{if(connection!=null)connection.disconnect();}
 }
}
