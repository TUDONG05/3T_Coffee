package threet.coffee.chatbot.chat;

import java.net.InetAddress;
import java.time.Clock;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import static org.assertj.core.api.Assertions.*;

class ChatClientAddressTest {
    @Test void clientsBehindConfiguredProxyHaveSeparateRateKeys()throws Exception {
        var resolver=new ChatClientAddress("api-gateway", name->List.of(address("172.20.0.2")), Clock.systemUTC());
        var first=request("172.20.0.2","203.0.113.5");
        var second=request("172.20.0.2","203.0.113.6");
        assertThat(resolver.resolve(first)).isEqualTo("203.0.113.5");
        assertThat(resolver.resolve(second)).isEqualTo("203.0.113.6");
    }

    @Test void directCallerCannotSpoofHeaderAndDefaultDoesNotTrustProxy()throws Exception {
        var resolver=new ChatClientAddress("api-gateway", name->List.of(address("172.20.0.2")), Clock.systemUTC());
        var direct=request("203.0.113.20","198.51.100.8");
        direct.addHeader("X-Forwarded-For","198.51.100.9");
        assertThat(resolver.resolve(direct)).isEqualTo("203.0.113.20");
        assertThat(new ChatClientAddress("").resolve(request("172.20.0.2","198.51.100.8"))).isEqualTo("172.20.0.2");
    }

    @Test void malformedHeaderIsRejectedWithoutDnsLookup()throws Exception {
        var resolver=new ChatClientAddress("api-gateway", name->List.of(address("172.20.0.2")), Clock.systemUTC());
        for(String value:List.of("evil.example","203.0.113.5, 203.0.113.6","999.2.3.4","127.1","::bad::address","fe80::1%eth0"))
            assertThat(resolver.resolve(request("172.20.0.2",value))).as(value).isEqualTo("172.20.0.2");
    }

    @Test void acceptsLiteralIpv6AndFailsClosedWhenProxyDnsFails()throws Exception {
        var resolver=new ChatClientAddress("api-gateway", name->List.of(address("172.20.0.2")), Clock.systemUTC());
        assertThat(resolver.resolve(request("172.20.0.2","2001:db8::1"))).isEqualTo(address("2001:db8::1").getHostAddress());
        var unresolved=new ChatClientAddress("api-gateway", name->List.of(), Clock.systemUTC());
        assertThat(unresolved.resolve(request("172.20.0.2","203.0.113.9"))).isEqualTo("172.20.0.2");
    }

    private static MockHttpServletRequest request(String remote,String header) {
        var request=new MockHttpServletRequest();request.setRemoteAddr(remote);request.addHeader("X-Real-IP",header);return request;
    }
    private static InetAddress address(String literal) {
        try {return InetAddress.getByName(literal);} catch(Exception ex){throw new IllegalArgumentException(ex);}
    }
}
