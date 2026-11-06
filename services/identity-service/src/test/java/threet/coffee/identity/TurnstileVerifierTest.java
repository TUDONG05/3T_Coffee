package threet.coffee.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.server.ResponseStatusException;
import threet.coffee.identity.service.TurnstileVerifier;

class TurnstileVerifierTest {
    private final HttpClient client = mock(HttpClient.class);

    private TurnstileVerifier verifier(String hosts) {
        return new TurnstileVerifier(true, "public-site", "private-secret", hosts, client);
    }

    @SuppressWarnings("unchecked")
    private void response(int status, String body) throws Exception {
        HttpResponse<String> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(status);
        when(response.body()).thenReturn(body);
        when(client.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(response);
    }

    @Test
    void disabledIsExplicitAndDoesNotContactCloudflare() {
        TurnstileVerifier disabled = new TurnstileVerifier(false, "", "", "", client);
        assertThatCode(() -> disabled.verify(null)).doesNotThrowAnyException();
        assertThat(disabled.getSiteKey()).isEmpty();
        verifyNoInteractions(client);
    }

    @Test
    void enabledRequiresBothKeys() {
        assertThatThrownBy(() -> new TurnstileVerifier(true, "", "secret", "", client))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new TurnstileVerifier(true, "site", "", "", client))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void missingBlankAndOversizeTokensAreRejectedWithoutNetworkCall() {
        for (String token : new String[] {null, " ", "x".repeat(2049)}) {
            assertThatThrownBy(() -> verifier("").verify(token)).isInstanceOfSatisfying(
                    ResponseStatusException.class, ex -> assertThat(ex.getStatusCode().value()).isEqualTo(400));
        }
        verifyNoInteractions(client);
    }

    @Test
    void verifiesWithHttpsPostAndTimeout() throws Exception {
        response(200, "{\"success\":true,\"hostname\":\"coffee.example.com\"}");
        verifier("coffee.example.com").verify("valid-token");
        ArgumentCaptor<HttpRequest> request = ArgumentCaptor.forClass(HttpRequest.class);
        org.mockito.Mockito.verify(client).send(request.capture(), any(HttpResponse.BodyHandler.class));
        assertThat(request.getValue().uri().toString())
                .isEqualTo("https://challenges.cloudflare.com/turnstile/v0/siteverify");
        assertThat(request.getValue().method()).isEqualTo("POST");
        assertThat(request.getValue().timeout()).isPresent();
    }

    @Test
    void rejectedExpiredReplayedAndWrongHostTokensFailClosed() throws Exception {
        response(200, "{\"success\":false,\"error-codes\":[\"timeout-or-duplicate\"]}");
        assertThatThrownBy(() -> verifier("").verify("expired")).isInstanceOfSatisfying(
                ResponseStatusException.class, ex -> assertThat(ex.getStatusCode().value()).isEqualTo(400));
        response(200, "{\"success\":true,\"hostname\":\"attacker.example\"}");
        assertThatThrownBy(() -> verifier("coffee.example.com").verify("wrong-host"))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        ex -> assertThat(ex.getStatusCode().value()).isEqualTo(400));
    }

    @Test
    void upstreamFailureAndMalformedDataReturnUnavailable() throws Exception {
        for (String body : new String[] {"not-json", "{}", "null", "{\"success\":\"true\"}"}) {
            response(200, body);
            assertThatThrownBy(() -> verifier("").verify("token")).isInstanceOfSatisfying(
                    ResponseStatusException.class, ex -> assertThat(ex.getStatusCode().value()).isEqualTo(503));
        }
        response(500, "{}");
        assertThatThrownBy(() -> verifier("").verify("token")).isInstanceOfSatisfying(
                ResponseStatusException.class, ex -> assertThat(ex.getStatusCode().value()).isEqualTo(503));
        when(client.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenThrow(new IOException("network unavailable"));
        assertThatThrownBy(() -> verifier("").verify("token")).isInstanceOfSatisfying(
                ResponseStatusException.class, ex -> assertThat(ex.getStatusCode().value()).isEqualTo(503));
    }
}
