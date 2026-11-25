package threet.coffee.chatbot.rag;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.Map;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.Flow;

/** Provider errors deliberately exclude response bodies and request URLs containing secrets. */
public final class RagHttp {
    private static final int RESPONSE_LIMIT = 4 * 1024 * 1024;
    static final ObjectMapper JSON = new ObjectMapper();
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
    private final Duration timeout;
    public RagHttp() { this(Duration.ofSeconds(45)); }
    public RagHttp(Duration timeout) { this.timeout = timeout; }
    public record Result(int status, JsonNode body) {}

    public Result call(String provider, String method, String url, Map<String,String> headers, Object payload) {
        try {
            var builder = HttpRequest.newBuilder(URI.create(url)).timeout(timeout)
                    .header("Accept", "application/json");
            headers.forEach(builder::header);
            if (payload == null) builder.method(method, HttpRequest.BodyPublishers.noBody());
            else builder.header("Content-Type","application/json")
                    .method(method,HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(payload)));
            var future = client.sendAsync(builder.build(), info -> new BoundedBody());
            HttpResponse<byte[]> response;
            try { response = future.get(timeout.toMillis(), TimeUnit.MILLISECONDS); }
            catch (Exception ex) { future.cancel(true); throw ex; }
                if (response.statusCode() == 404) return new Result(404, JSON.createObjectNode());
                if (response.statusCode() < 200 || response.statusCode() >= 300)
                    throw new IllegalStateException(provider + " trả HTTP " + response.statusCode() + ". Kiểm tra cấu hình hoặc thử lại sau.");
                return new Result(response.statusCode(), JSON.readTree(response.body()));
        } catch (IllegalStateException ex) { throw ex; }
        catch (Exception ex) {
            if (ex instanceof InterruptedException) Thread.currentThread().interrupt();
            throw new IllegalStateException("Không kết nối được " + provider + ". Kiểm tra cấu hình và thử lại.");
        }
    }

    private static final class BoundedBody implements HttpResponse.BodySubscriber<byte[]> {
        private final CompletableFuture<byte[]> result = new CompletableFuture<>();
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private Flow.Subscription subscription;
        @Override public CompletionStage<byte[]> getBody() { return result; }
        @Override public void onSubscribe(Flow.Subscription value) { subscription = value; value.request(1); }
        @Override public void onNext(List<ByteBuffer> buffers) {
            for (ByteBuffer buffer : buffers) {
                if ((long) bytes.size() + buffer.remaining() > RESPONSE_LIMIT) {
                    subscription.cancel();
                    result.completeExceptionally(new IllegalStateException("Provider response too large"));
                    return;
                }
                byte[] part = new byte[buffer.remaining()]; buffer.get(part); bytes.writeBytes(part);
            }
            subscription.request(1);
        }
        @Override public void onError(Throwable error) { result.completeExceptionally(error); }
        @Override public void onComplete() { result.complete(bytes.toByteArray()); }
    }

    public static String base(String value) {
        if (value == null || value.isBlank()) return "";
        URI uri = URI.create(value.trim());
        if (!("http".equals(uri.getScheme()) || "https".equals(uri.getScheme())) || uri.getHost() == null
                || uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null)
            throw new IllegalArgumentException("Invalid provider base URL");
        return value.trim().replaceAll("/+$", "");
    }
}
