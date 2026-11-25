package threet.coffee.chatbot.chat;

import java.net.InetAddress;
import java.time.Clock;
import java.util.*;
import java.util.function.Function;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Only a configured, directly connected proxy may supply an original client IP. */
@Component
public class ChatClientAddress {
    private final String proxyHost;
    private final Function<String,List<InetAddress>> lookup;
    private final Clock clock;
    private volatile long refreshAt;
    private volatile List<InetAddress> trusted=List.of();

    @Autowired
    public ChatClientAddress(@Value("${app.chat.trusted-proxy-host:}") String proxyHost) {
        this(proxyHost,name->{
            try {return Arrays.asList(InetAddress.getAllByName(name));}
            catch(Exception ex){return List.of();}
        },Clock.systemUTC());
    }

    ChatClientAddress(String proxyHost,Function<String,List<InetAddress>> lookup,Clock clock) {
        this.proxyHost=proxyHost==null?"":proxyHost.trim();
        if(!this.proxyHost.isEmpty() && !this.proxyHost.matches("[A-Za-z0-9_.:-]{1,253}"))
            throw new IllegalArgumentException("Invalid trusted chat proxy hostname");
        this.lookup=lookup;this.clock=clock;
    }

    public String resolve(HttpServletRequest request) {
        String remote=request.getRemoteAddr();
        InetAddress direct=literal(remote);
        if(proxyHost.isBlank() || direct==null || !trustedAddresses().contains(direct)) return remote;
        InetAddress original=literal(request.getHeader("X-Real-IP"));
        return original==null?remote:original.getHostAddress();
    }

    private List<InetAddress> trustedAddresses() {
        if(clock.millis()>=refreshAt) {
            synchronized(this) {
                long now=clock.millis();
                if(now>=refreshAt) {
                    try {trusted=List.copyOf(lookup.apply(proxyHost));}
                    catch(RuntimeException ex){trusted=List.of();}
                    refreshAt=now+30000;
                }
            }
        }
        return trusted;
    }

    private static InetAddress literal(String value) {
        if(value==null || value.isBlank() || !value.equals(value.trim())) return null;
        try {
            if(value.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}")) {
                String[] parts=value.split("\\.");byte[] bytes=new byte[4];
                for(int i=0;i<4;i++){int number=Integer.parseInt(parts[i]);if(number>255)return null;bytes[i]=(byte)number;}
                return InetAddress.getByAddress(bytes);
            }
            // A colon and this restricted alphabet prevent this call from resolving a hostname.
            if(value.contains(":") && value.matches("[0-9a-fA-F:.]{2,45}")) return InetAddress.getByName(value);
        } catch(Exception ex) {return null;}
        return null;
    }
}
