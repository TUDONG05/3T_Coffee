package threet.coffee.chatbot.chat;

import java.time.Clock;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/** Per-instance cost protection. Request keys come only from the server's remote address. */
@Component
public class ChatAccessGuard {
    private final Clock clock;
    private final int requestsPerMinute;
    private final int maximumAddresses;
    private final Semaphore concurrent;
    private final Map<String,Window> windows = new HashMap<>();

    public ChatAccessGuard() { this(Clock.systemUTC(),10,4,2000); }

    ChatAccessGuard(Clock clock, int requestsPerMinute, int maximumConcurrent, int maximumAddresses) {
        this.clock=clock;
        this.requestsPerMinute=requestsPerMinute;
        this.maximumAddresses=maximumAddresses;
        this.concurrent=new Semaphore(maximumConcurrent);
    }

    public Permit acquire(String address) {
        if (!concurrent.tryAcquire()) throw busy();
        try {
            synchronized (windows) {
                long minute=clock.millis()/60000;
                windows.entrySet().removeIf(entry -> entry.getValue().minute != minute);
                String key=address == null ? "unknown" : address;
                Window window=windows.get(key);
                if (window == null) {
                    if (windows.size() >= maximumAddresses) throw busy();
                    window=new Window(minute,0);
                }
                if (window.requests >= requestsPerMinute) throw busy();
                windows.put(key,new Window(minute,window.requests+1));
            }
            return new Permit(concurrent);
        } catch (RuntimeException ex) {
            concurrent.release();
            throw ex;
        }
    }

    private record Window(long minute,int requests) {}

    private static ResponseStatusException busy() {
        return new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                "Chatbot đang nhận nhiều yêu cầu. Bạn vui lòng chờ một lát rồi thử lại.");
    }

    public static final class Permit implements AutoCloseable {
        private final Semaphore semaphore;
        private final AtomicBoolean closed=new AtomicBoolean();
        private Permit(Semaphore semaphore) { this.semaphore=semaphore; }
        @Override public void close() { if (closed.compareAndSet(false,true)) semaphore.release(); }
    }
}
