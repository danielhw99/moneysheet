package com.danielhw99.auth.google;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import javax.imageio.ImageIO;
import com.danielhw99.user.service.AvatarNormalizer;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class GoogleProfileImageServiceTest {
 static class Connection extends HttpURLConnection {
  int code=200;String type="image/png";byte[] bytes;long length=-1;boolean disconnected;boolean inputRead;
  Connection(byte[] bytes)throws Exception{super(URI.create("https://lh3.googleusercontent.com/a/picture").toURL());this.bytes=bytes;}
  @Override public void connect(){} @Override public void disconnect(){disconnected=true;} @Override public boolean usingProxy(){return false;}
  @Override public int getResponseCode(){return code;} @Override public String getContentType(){return type;} @Override public long getContentLengthLong(){return length;}
  @Override public java.io.InputStream getInputStream()throws IOException{inputRead=true;return new ByteArrayInputStream(bytes);}
 }
 private GoogleProfileImageService service(Connection connection){return new GoogleProfileImageService(new AvatarNormalizer()){@Override HttpURLConnection open(URI uri){return connection;}};}
 private byte[] png()throws Exception{var image=new BufferedImage(8,4,BufferedImage.TYPE_INT_RGB);var out=new ByteArrayOutputStream();ImageIO.write(image,"png",out);return out.toByteArray();}
 @Test void rejectsExternalLocalAndCredentialBearingUrlsBeforeOpeningAConnection(){
  var service=new GoogleProfileImageService(new AvatarNormalizer()){@Override HttpURLConnection open(URI uri){throw new AssertionError("Network must not be used");}};
  for(String url:new String[]{"http://lh3.googleusercontent.com/a/x","https://127.0.0.1/x","https://169.254.169.254/latest/meta-data/","https://lh3.googleusercontent.com.evil.invalid/x","https://lh3.googleusercontent.com@evil.invalid/x","https://user@lh3.googleusercontent.com/x","https://lh3.googleusercontent.com:8443/x","https://lh3.googleusercontent.com/x#fragment"})assertThat(service.load(url)).isNull();
 }
 @Test void normalizesAllowedPhotosToOurOwnJpegAndClosesTheConnection()throws Exception{
  var connection=new Connection(png());byte[] bytes=service(connection).load("https://lh3.googleusercontent.com/a/photo");
  var image=ImageIO.read(new ByteArrayInputStream(bytes));assertThat(image.getWidth()).isEqualTo(256);assertThat(image.getHeight()).isEqualTo(256);
  assertThat(connection.getInstanceFollowRedirects()).isFalse();assertThat(connection.getConnectTimeout()).isEqualTo(2000);assertThat(connection.getReadTimeout()).isEqualTo(2000);assertThat(connection.disconnected).isTrue();
 }
 @Test void redirectsWrongTypesAndOversizedHeadersDoNotReadTheBody()throws Exception{
  for(int scenario=0;scenario<3;scenario++){var connection=new Connection(png());if(scenario==0)connection.code=302;else if(scenario==1)connection.type="text/html";else connection.length=AvatarNormalizer.MAX_UPLOAD_BYTES+1L;
   assertThat(service(connection).load("https://lh3.googleusercontent.com/a/photo")).isNull();assertThat(connection.inputRead).isFalse();assertThat(connection.disconnected).isTrue();}
 }
 @Test void chunkedOversizedAndCorruptImagesFallBackToNoPhoto()throws Exception{
  for(byte[] bytes:new byte[][]{new byte[AvatarNormalizer.MAX_UPLOAD_BYTES+1],new byte[]{1,2,3}}){var connection=new Connection(bytes);assertThat(service(connection).load("https://lh3.googleusercontent.com/a/photo")).isNull();assertThat(connection.disconnected).isTrue();}
 }
 @Test void timeoutsAreOptionalAndDoNotPreventSignup()throws Exception{
  var service=new GoogleProfileImageService(new AvatarNormalizer()){@Override HttpURLConnection open(URI uri)throws IOException{throw new java.net.SocketTimeoutException();}};
  assertThat(service.load("https://lh3.googleusercontent.com/a/photo")).isNull();
 }
 @Test void normalizesNamesAndDoesNotExposeOrMutatePhotoBytes(){
  byte[] photo={1,2};var identity=new GoogleIdentity("subject","person@gmail.com",true," Name\n ",photo);photo[0]=9;var returned=identity.photo();returned[0]=8;
  assertThat(identity.name()).isEqualTo("Name");assertThat(identity.photo()[0]).isEqualTo((byte)1);assertThat(identity.toString()).doesNotContain("person@gmail.com","Name");
  assertThat(new GoogleIdentity("subject","person@gmail.com",true,"가".repeat(60),null).name()).hasSize(50);
 }

 @Test void totalDeadlineDisconnectsBlockedHeadersAndAllowsOptionalFallback()throws Exception{
  var closedSignal=new java.util.concurrent.CountDownLatch(1);
  var connection=new Connection(png()){
   @Override public int getResponseCode(){while(closedSignal.getCount()>0)try{closedSignal.await();}catch(InterruptedException ignored){}return 200;}
   @Override public void disconnect(){super.disconnect();closedSignal.countDown();}
  };
  var service=new GoogleProfileImageService(new AvatarNormalizer()){@Override HttpURLConnection open(URI uri){return connection;}@Override long timeoutMillis(){return 100L;}};
  long start=System.nanoTime();assertThat(service.load("https://lh3.googleusercontent.com/a/photo")).isNull();assertThat(java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start)).isLessThan(1500L);assertThat(closedSignal.await(1,java.util.concurrent.TimeUnit.SECONDS)).isTrue();
 }
 @Test void totalDeadlineIncludesStreamCleanup()throws Exception{
  var closedSignal=new java.util.concurrent.CountDownLatch(1);byte[] png=png();
  var connection=new Connection(png){
   @Override public java.io.InputStream getInputStream(){return new ByteArrayInputStream(png){@Override public void close(){while(closedSignal.getCount()>0)try{closedSignal.await();}catch(InterruptedException ignored){}}};}
   @Override public void disconnect(){super.disconnect();closedSignal.countDown();}
  };
  var service=new GoogleProfileImageService(new AvatarNormalizer()){@Override HttpURLConnection open(URI uri){return connection;}@Override long timeoutMillis(){return 100L;}};
  assertThat(service.load("https://lh3.googleusercontent.com/a/photo")).isNull();assertThat(closedSignal.await(1,java.util.concurrent.TimeUnit.SECONDS)).isTrue();
 }

}
