package com.danielhw99.banner.config;

import java.net.InetAddress;
import java.net.UnknownHostException;
import org.apache.catalina.connector.Connector;
import org.apache.coyote.AbstractProtocol;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class AdminConnectorConfiguration {
    @Bean
    public WebServerFactoryCustomizer<TomcatServletWebServerFactory> bannerAdminConnector(BannerProperties properties) {
        return factory -> {
            if (!properties.isEnabled() || properties.getAdminPort() == 0) return;
            if (properties.getAdminPort() == factory.getPort())
                throw new IllegalStateException("Admin and public listeners must differ");
            var connector = new Connector(TomcatServletWebServerFactory.DEFAULT_PROTOCOL);
            connector.setThrowOnFailure(true);
            connector.setPort(properties.getAdminPort());
            try {
                ((AbstractProtocol<?>) connector.getProtocolHandler()).setAddress(
                        InetAddress.getByName(properties.getAdminBindAddress()));
            } catch (UnknownHostException invalid) {
                throw new IllegalStateException("Invalid admin bind address");
            }
            factory.addAdditionalConnectors(connector);
        };
    }
}
