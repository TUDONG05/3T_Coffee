package threet.coffee.chatbot.admin;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import threet.coffee.chatbot.knowledge.KnowledgeService;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.mock;

class AdminChatTest {
    private static void reply(HttpExchange exchange, int status, String json) throws java.io.IOException {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, body.length);
        exchange.getResponseBody().write(body);
        exchange.close();
    }
    private static HttpServer server() throws Exception { return HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0); }
    private static String url(HttpServer server) { return "http://127.0.0.1:" + server.getAddress().getPort(); }
    private static AdminTools tools(String base) { return new AdminTools(base, base, base, base, mock(KnowledgeService.class)); }

    @Test void orderListForwardsTheAdminTokenAndOmitsContactDetails() throws Exception {
        var server = server();
        var seen = new ArrayList<String>();
        server.createContext("/api/orders/admin", exchange -> {
            seen.add(exchange.getRequestHeaders().getFirst("Authorization") + " " + exchange.getRequestURI().getRawQuery());
            reply(exchange, 200, "{\"totalElements\":1,\"content\":[{\"id\":7,\"orderCode\":\"ORD-1\",\"customerName\":\"An\","
                    + "\"customerPhone\":\"0900000000\",\"shippingAddress\":\"1 Nguyen Hue\",\"status\":\"PENDING\",\"paymentStatus\":\"UNPAID\","
                    + "\"paymentMethod\":\"COD\",\"totalAmount\":35000,\"items\":[{\"productName\":\"Latte\"}]}]}");
        });
        server.start();
        try {
            var result = tools(url(server)).execute("list_orders", AdminTools.JSON.readTree("{\"status\":\"PENDING\",\"search\":\"an & co\"}"), "Bearer abc");
            assertThat(seen.getFirst()).startsWith("Bearer abc").contains("status=PENDING").contains("search=an+%26+co");
            assertThat(result.path("orders").get(0).path("orderCode").asText()).isEqualTo("ORD-1");
            assertThat(result.path("orders").get(0).path("itemCount").asInt()).isEqualTo(1);
            assertThat(result.toString()).doesNotContain("0900000000").doesNotContain("Nguyen Hue");
        } finally { server.stop(0); }
    }

    @Test void revenueComesFromTheOrderServiceInsteadOfBeingSummedByTheModel() throws Exception {
        var server = server();
        var seen = new ArrayList<String>();
        server.createContext("/api/orders/admin/revenue", exchange -> {
            seen.add(exchange.getRequestHeaders().getFirst("Authorization") + " " + exchange.getRequestURI().getRawQuery());
            reply(exchange, 200, "{\"from\":\"2026-12-25\",\"to\":\"2026-12-25\",\"timezone\":\"Asia/Ho_Chi_Minh\","
                    + "\"revenue\":89000,\"paidOrders\":2,\"totalOrders\":8}");
        });
        server.start();
        try {
            var result = tools(url(server)).execute("get_revenue", AdminTools.JSON.readTree("{\"from\":\"2026-12-25\",\"to\":\"2026-12-25\"}"), "Bearer abc");
            assertThat(seen.getFirst()).startsWith("Bearer abc").contains("from=2026-12-25").contains("to=2026-12-25");
            assertThat(result.path("revenue").asLong()).isEqualTo(89000);
            assertThat(result.path("paidOrders").asInt()).isEqualTo(2);
            assertThat(result.path("totalOrders").asInt()).isEqualTo(8);
            assertThat(result.path("definition").asText()).contains("đã thanh toán");

            seen.clear();
            tools(url(server)).execute("get_revenue", AdminTools.JSON.createObjectNode(), "Bearer abc");
            assertThat(seen.getFirst()).isEqualTo("Bearer abc null");
            var bad = tools(url(server)).execute("get_revenue", AdminTools.JSON.readTree("{\"from\":\"hôm nay\"}"), "Bearer abc");
            assertThat(bad.path("error").asText()).contains("yyyy-MM-dd");
            assertThat(seen).hasSize(1);
        } finally { server.stop(0); }
    }

    @Test void namedPeriodsAreResolvedFromTheShopCalendarNotByTheModel() {
        var today = java.time.LocalDate.of(2026, 12, 25);
        assertThat(AdminTools.periodRange("today", today)).containsExactly(today, today);
        assertThat(AdminTools.periodRange("yesterday", today)).containsExactly(today.minusDays(1), today.minusDays(1));
        assertThat(AdminTools.periodRange("this_week", today)).containsExactly(java.time.LocalDate.of(2026, 12, 21), today);
        assertThat(AdminTools.periodRange("last_7_days", today)).containsExactly(java.time.LocalDate.of(2026, 12, 19), today);
        assertThat(AdminTools.periodRange("this_month", today)).containsExactly(java.time.LocalDate.of(2026, 12, 1), today);
        assertThat(AdminTools.periodRange("last_month", today)).containsExactly(java.time.LocalDate.of(2026, 11, 1), java.time.LocalDate.of(2026, 11, 30));
        assertThat(AdminTools.periodRange("last_month", java.time.LocalDate.of(2026, 1, 15)))
                .containsExactly(java.time.LocalDate.of(2025, 12, 1), java.time.LocalDate.of(2025, 12, 31));
        assertThatThrownBy(() -> AdminTools.periodRange("forever", today)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test void revenueByPeriodAsksTheOrderServiceForThatRange() throws Exception {
        var server = server();
        var seen = new ArrayList<String>();
        server.createContext("/api/orders/admin/revenue", exchange -> {
            seen.add(exchange.getRequestURI().getRawQuery());
            reply(exchange, 200, "{\"revenue\":1,\"paidOrders\":1,\"totalOrders\":1}");
        });
        server.start();
        try {
            tools(url(server)).execute("get_revenue", AdminTools.JSON.readTree("{\"period\":\"this_month\",\"from\":\"2001-01-01\"}"), "Bearer abc");
            var today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
            assertThat(seen.getFirst()).contains("from=" + today.withDayOfMonth(1)).contains("to=" + today).doesNotContain("2001");
        } finally { server.stop(0); }
    }

    @Test void knowledgeSearchReturnsTrimmedExcerptsFromTheKnowledgeBase() throws Exception {
        var knowledge = mock(KnowledgeService.class);
        org.mockito.Mockito.when(knowledge.search("đổi trả")).thenReturn(List.of(
                new threet.coffee.chatbot.knowledge.KnowledgeDtos.SearchResult(1L, "Chính sách", "policy.pdf", 0, "x".repeat(2000), 0.9)));
        var tools = new AdminTools("http://127.0.0.1:1", "http://127.0.0.1:1", "http://127.0.0.1:1", "http://127.0.0.1:1", knowledge);
        var result = tools.execute("search_knowledge", AdminTools.JSON.readTree("{\"q\":\"đổi trả\"}"), "Bearer abc");
        assertThat(result.path("results").get(0).path("title").asText()).isEqualTo("Chính sách");
        assertThat(result.path("results").get(0).path("text").asText()).hasSize(700);
        assertThat(tools.execute("search_knowledge", AdminTools.JSON.createObjectNode(), "Bearer abc").has("error")).isTrue();
    }

    @Test void downstreamForbiddenAndMissingTokenBecomeErrorsNotExceptions() throws Exception {
        var server = server();
        server.createContext("/api/users", exchange -> reply(exchange, 403, "{}"));
        server.start();
        try {
            var tools = tools(url(server));
            assertThat(tools.execute("list_users", AdminTools.JSON.createObjectNode(), "Bearer abc").has("error")).isTrue();
            assertThat(tools.execute("list_users", AdminTools.JSON.createObjectNode(), null).path("error").asText()).contains("đăng nhập");
            assertThat(tools.execute("delete_everything", AdminTools.JSON.createObjectNode(), "Bearer abc").has("error")).isTrue();
            assertThat(tools.knows("delete_everything")).isFalse();
        } finally { server.stop(0); }
    }

    @Test void modelCallsAToolThenAnswersFromItsResult() throws Exception {
        var catalog = server();
        var catalogAuth = new ArrayList<String>();
        catalog.createContext("/api/categories", exchange -> {
            catalogAuth.add(exchange.getRequestHeaders().getFirst("Authorization"));
            reply(exchange, 200, "[{\"id\":1,\"name\":\"Cà phê\",\"slug\":\"ca-phe\",\"productCount\":9}]");
        });
        catalog.start();
        var gemini = server();
        var bodies = new ArrayList<String>();
        gemini.createContext("/models/", exchange -> {
            bodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            if (bodies.size() == 1) reply(exchange, 200, "{\"candidates\":[{\"finishReason\":\"STOP\",\"content\":{\"role\":\"model\",\"parts\":"
                    + "[{\"functionCall\":{\"name\":\"list_categories\",\"args\":{}}}]}}]}");
            else reply(exchange, 200, "{\"candidates\":[{\"finishReason\":\"STOP\",\"content\":{\"role\":\"model\",\"parts\":[{\"text\":\"Có 1 danh mục: Cà phê (9 món).\"}]}}]}");
        });
        gemini.start();
        try {
            var client = new GeminiAdminChatClient("key", "gemini-3.5-flash-lite", url(gemini), tools(url(catalog)));
            var result = client.generate("Có những danh mục nào?", List.of(), "Bearer admin-token");
            assertThat(result.answer()).contains("Cà phê");
            assertThat(result.tools()).containsExactly("list_categories");
            assertThat(catalogAuth).containsExactly("Bearer admin-token");
            assertThat(bodies.getFirst()).contains("functionDeclarations").contains("list_orders").contains("Hôm nay là").contains(java.time.LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh")).toString());
            assertThat(bodies.get(1)).contains("functionResponse").contains("ca-phe");
        } finally { gemini.stop(0); catalog.stop(0); }
    }

    @Test void productCardsOnlyShowOrderableProductsTheModelActuallySearchedFor() throws Exception {
        var catalog = server();
        catalog.createContext("/api/products/admin", exchange -> reply(exchange, 200, "{\"totalElements\":2,\"content\":["
                + "{\"id\":1,\"name\":\"Latte\",\"categoryName\":\"Cà phê\",\"price\":45000,\"available\":true,"
                + "\"imageUrl\":\"/uploads/latte.jpg\",\"description\":\"Béo nhẹ\"},"
                + "{\"id\":2,\"name\":\"Mocha\",\"categoryName\":\"Cà phê\",\"price\":50000,\"available\":false}]}"));
        catalog.start();
        var gemini = server();
        var rounds = new java.util.concurrent.atomic.AtomicInteger();
        gemini.createContext("/models/", exchange -> {
            exchange.getRequestBody().readAllBytes();
            int round = rounds.incrementAndGet();
            if (round == 1) reply(exchange, 200, "{\"candidates\":[{\"finishReason\":\"STOP\",\"content\":{\"role\":\"model\",\"parts\":"
                    + "[{\"functionCall\":{\"name\":\"search_products\",\"args\":{\"q\":\"latte\"}}}]}}]}");
            else if (round == 2) reply(exchange, 200, "{\"candidates\":[{\"finishReason\":\"STOP\",\"content\":{\"role\":\"model\",\"parts\":"
                    + "[{\"functionCall\":{\"name\":\"show_products\",\"args\":{\"productIds\":[1,2,999]}}}]}}]}");
            else reply(exchange, 200, "{\"candidates\":[{\"finishReason\":\"STOP\",\"content\":{\"role\":\"model\",\"parts\":[{\"text\":\"Bạn thử Latte nhé.\"}]}}]}");
        });
        gemini.start();
        try {
            var client = new GeminiAdminChatClient("key", "gemini-3.5-flash-lite", url(gemini), tools(url(catalog)));
            var result = client.generate("Gợi ý món béo nhẹ", List.of(), "Bearer admin-token");
            assertThat(result.answer()).contains("Latte");
            assertThat(result.products()).hasSize(1);
            var card = result.products().getFirst();
            assertThat(card.id()).isEqualTo(1);
            assertThat(card.price()).isEqualTo(45000);
            assertThat(card.imageUrl()).isEqualTo("/uploads/latte.jpg");
            assertThat(card.description()).isEqualTo("Béo nhẹ");
        } finally { gemini.stop(0); catalog.stop(0); }
    }

    @Test void aModelThatNeverStopsCallingToolsIsCutOff() throws Exception {
        var catalog = server();
        catalog.createContext("/api/categories", exchange -> reply(exchange, 200, "[]"));
        catalog.start();
        var gemini = server();
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        gemini.createContext("/models/", exchange -> {
            calls.incrementAndGet();
            reply(exchange, 200, "{\"candidates\":[{\"finishReason\":\"STOP\",\"content\":{\"role\":\"model\",\"parts\":"
                    + "[{\"functionCall\":{\"name\":\"list_categories\",\"args\":{}}}]}}]}");
        });
        gemini.start();
        try {
            var client = new GeminiAdminChatClient("key", "gemini-3.5-flash-lite", url(gemini), tools(url(catalog)));
            assertThatThrownBy(() -> client.generate("lặp", List.of(), "Bearer t")).isInstanceOf(IllegalStateException.class);
            assertThat(calls.get()).isLessThanOrEqualTo(GeminiAdminChatClient.MAX_ROUNDS);
        } finally { gemini.stop(0); catalog.stop(0); }
    }
}
