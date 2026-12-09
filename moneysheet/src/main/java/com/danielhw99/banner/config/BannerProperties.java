package com.danielhw99.banner.config;

import java.nio.file.Path;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties("moneysheet.banners")
public class BannerProperties {
    private boolean enabled;
    private int adminPort;
    private String adminBindAddress = "127.0.0.1";
    private Path storageRoot = Path.of("/var/lib/moneysheet/banners");
    private List<String> allowedExternalHosts = List.of();
    private long maxStorageBytes = 128L * 1024 * 1024;

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public int getAdminPort() { return adminPort; }
    public void setAdminPort(int adminPort) {
        if (adminPort < 0 || adminPort > 65535) throw new IllegalArgumentException("Invalid admin port");
        this.adminPort = adminPort;
    }
    public String getAdminBindAddress() { return adminBindAddress; }
    public void setAdminBindAddress(String address) { this.adminBindAddress = address; }
    public Path getStorageRoot() { return storageRoot; }
    public void setStorageRoot(Path root) { this.storageRoot = root; }
    public List<String> getAllowedExternalHosts() { return allowedExternalHosts; }
    public void setAllowedExternalHosts(List<String> hosts) { this.allowedExternalHosts = List.copyOf(hosts); }
    public long getMaxStorageBytes() { return maxStorageBytes; }
    public void setMaxStorageBytes(long bytes) {
        if (bytes < 2L * 1024 * 1024) throw new IllegalArgumentException("Image quota too small");
        this.maxStorageBytes = bytes;
    }
}
