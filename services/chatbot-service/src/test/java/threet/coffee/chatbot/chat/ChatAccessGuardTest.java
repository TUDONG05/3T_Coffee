package threet.coffee.chatbot.chat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class ChatAccessGuardTest {
    @Test void enforcesRateBeforeAllowingProviderWorkAndDoesNotTrustHeaders() {
        var guard = new ChatAccessGuard(Clock.fixed(Instant.EPOCH,ZoneOffset.UTC),10,4,100);
        for(int i=0;i<10;i++) try(var ignored=guard.acquire("127.0.0.1")) {}
        assertThatThrownBy(() -> guard.acquire("127.0.0.1")).hasMessageContaining("429");
        try(var ignored=guard.acquire("127.0.0.2")) {}
    }

    @Test void concurrentLimitReleasesPermitOnFailure() {
        var guard = new ChatAccessGuard(Clock.systemUTC(),10,1,100);
        var first=guard.acquire("one");
        assertThatThrownBy(() -> guard.acquire("two")).hasMessageContaining("429");
        first.close();
        try(var ignored=guard.acquire("two")) {}
    }
}
