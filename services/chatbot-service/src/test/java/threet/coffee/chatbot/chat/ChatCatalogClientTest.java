package threet.coffee.chatbot.chat;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class ChatCatalogClientTest {
    @Test void drinkRequestDoesNotRecommendSnacksEvenWhenDescriptionMatches()throws Exception {
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/api/products",exchange->{
            byte[] body=("{\"content\":["
                    +"{\"id\":37,\"name\":\"Hướng dương\",\"description\":\"Gói ăn kèm đồ uống\",\"categoryName\":\"Đồ Ăn\",\"price\":10000,\"available\":true},"
                    +"{\"id\":1,\"name\":\"Cà phê sữa\",\"categoryName\":\"Cà Phê\",\"price\":30000,\"available\":true}]}" ).getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200,body.length);exchange.getResponseBody().write(body);exchange.close();
        });
        server.start();
        try {
            var products=new ChatCatalogClient("http://127.0.0.1:"+server.getAddress().getPort()).products("Gợi ý một món đồ uống");
            assertThat(products).extracting(p->p.id()).containsExactly(1L);
        } finally {server.stop(0);}
    }
    @Test void ranksRealAvailableProductsAndDropsUnsafeImageUrls()throws Exception {
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/api/products",exchange->{
            byte[] body=("{\"content\":["
                    +"{\"id\":1,\"name\":\"Trà đào\",\"categoryName\":\"Trà\",\"price\":20000,\"available\":true},"
                    +"{\"id\":2,\"name\":\"Cà phê sữa\",\"categoryName\":\"Cà Phê\",\"price\":30000,\"available\":true,\"imageUrl\":\"javascript:bad\"},"
                    +"{\"id\":3,\"name\":\"Cà phê đã ngừng bán\",\"price\":10000,\"available\":false}]}" ).getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200,body.length);exchange.getResponseBody().write(body);exchange.close();
        });
        server.start();
        try {
            var client=new ChatCatalogClient("http://127.0.0.1:"+server.getAddress().getPort());
            var products=client.products("Tư vấn cà phê sữa");
            assertThat(products).hasSize(1);
            assertThat(products.getFirst().id()).isEqualTo(2);
            assertThat(products.getFirst().price()).isEqualTo(30000);
            assertThat(products.getFirst().imageUrl()).isNull();
        } finally { server.stop(0); }
    }

    @Test void budgetAndCategoryAreFilteredBeforeCandidateLimit() throws Exception {
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        var entries=new java.util.ArrayList<String>();
        for (int i=1;i<=18;i++) entries.add("{\"id\":"+i+",\"name\":\"Cà phê đắt\",\"categorySlug\":\"ca-phe\",\"price\":50000,\"available\":true}");
        entries.add("{\"id\":99,\"name\":\"Cà phê rẻ\",\"categorySlug\":\"ca-phe\",\"price\":10000,\"available\":true}");
        entries.add("{\"id\":100,\"name\":\"Trà cà phê\",\"categorySlug\":\"tra\",\"price\":10000,\"available\":true}");
        server.createContext("/api/products",exchange->{
            byte[] body=("{\"content\":["+String.join(",",entries)+"]}").getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200,body.length);exchange.getResponseBody().write(body);exchange.close();
        });
        server.start();
        try {
            var products=new ChatCatalogClient("http://127.0.0.1:"+server.getAddress().getPort()).products("Gợi ý 1 món cà phê không quá 15k");
            assertThat(products).extracting(p->p.id()).containsExactly(99L);
        } finally { server.stop(0); }
    }
}
