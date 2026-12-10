package com.danielhw99.auth.google;
import java.net.URI;
import org.springframework.boot.context.properties.ConfigurationProperties;
@ConfigurationProperties("moneysheet.google")
public record GoogleProperties(boolean enabled,String clientId,String clientSecret,URI redirectUri) {
 public GoogleProperties {
  if(enabled && (clientId==null||clientId.isBlank()||clientSecret==null||clientSecret.isBlank()||redirectUri==null
    ||redirectUri.getHost()==null||redirectUri.getRawQuery()!=null||redirectUri.getFragment()!=null||redirectUri.getUserInfo()!=null
    ||!"/api/v1/auth/google/callback".equals(redirectUri.getPath())
    ||!("https".equals(redirectUri.getScheme())||("http".equals(redirectUri.getScheme())&&("127.0.0.1".equals(redirectUri.getHost())||"localhost".equals(redirectUri.getHost()))))))throw new IllegalArgumentException("Invalid Google OAuth configuration");
 }
 @Override public String toString(){return "GoogleProperties[enabled="+enabled+"]";}
}
