package com.danielhw99.banner.security;

import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

/** Bounded in-process protection for optional public banner reads only. */
public class BannerReadLimiter {
    private record Window(int count,long expires) {}
    private final Map<String,Window> clients=new HashMap<>();
    private final int maxClients,clientLimit,clientSeconds,globalLimit;
    private Window global;
    public BannerReadLimiter() {this(4096,120,60,60);}
    BannerReadLimiter(int maxClients,int clientLimit,int clientSeconds,int globalLimit) {
        if(maxClients<1 || clientLimit<1 || clientSeconds<1 || globalLimit<1) throw new IllegalArgumentException("Invalid banner read limits");
        this.maxClients=maxClients;this.clientLimit=clientLimit;this.clientSeconds=clientSeconds;this.globalLimit=globalLimit;
    }
    public synchronized void request(String client,Instant instant) {
        long now=instant.getEpochSecond();
        if(global!=null && global.expires()>now && global.count()>=globalLimit) limited(global.expires()-now);
        var current=clients.get(client);
        if(current!=null && current.expires()<=now) {clients.remove(client);current=null;}
        if(current!=null && current.count()>=clientLimit) limited(current.expires()-now);
        if(current==null && clients.size()>=maxClients) {
            clients.values().removeIf(value->value.expires()<=now);
            if(clients.size()>=maxClients) limited(1);
        }
        clients.put(client,new Window(current==null?1:current.count()+1,current==null?now+clientSeconds:current.expires()));
        global=new Window(global==null || global.expires()<=now?1:global.count()+1,global==null || global.expires()<=now?now+1:global.expires());
    }
    private static void limited(long seconds) {throw new ApiException(ErrorCode.RATE_LIMITED,Math.max(1,seconds));}
}
