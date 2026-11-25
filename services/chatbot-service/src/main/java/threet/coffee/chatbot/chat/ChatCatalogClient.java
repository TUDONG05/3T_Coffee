package threet.coffee.chatbot.chat;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import threet.coffee.chatbot.rag.ChatGenerationGateway;
import threet.coffee.chatbot.rag.RagHttp;

@Component
public class ChatCatalogClient {
    private final String base;
    private final RagHttp http=new RagHttp(java.time.Duration.ofSeconds(6));
    private static final Set<String> STOP_WORDS=Set.of("toi","minh","ban","co","gi","khong","cho","mot","loai","mon","nao","la","va","voi","cua","duoc","muon","tu","van","the","thi","nay","that","nhu","bao","nhieu","goi","do","uong");

    public ChatCatalogClient(@Value("${app.services.catalog-url:http://localhost:8082}") String base) {
        this.base=RagHttp.base(base);
    }

    public List<ChatGenerationGateway.Product> products(String question) {
        return products(question, MenuRecommendation.parse(question, List.of()));
    }

    List<ChatGenerationGateway.Product> products(String question, MenuRecommendation constraints) {
        var result=http.call("Catalog","GET",base+"/api/products?size=100&page=0",Map.of(),null);
        var content=result.body().path("content");
        if (result.status()!=200 || !content.isArray() || content.size()>100)
            throw new IllegalStateException("Catalog response unavailable");
        List<ChatGenerationGateway.Product> products=new ArrayList<>();
        Set<Long> ids=new HashSet<>();
        for(var node:content) {
            String category = node.path("categorySlug").asText("");
            if (category.isBlank()) category = node.path("categoryName").asText("");
            if (!constraints.acceptsCategory(category)) continue;
            long id=node.path("id").asLong(0),price=node.path("price").asLong(-1);
            String name=node.path("name").asText("");
            if(id<=0 || price<0 || name.isBlank() || name.length()>255 || !node.path("available").asBoolean(false) || !ids.add(id)) continue;
            String description=node.path("description").isTextual()?node.path("description").asText():null;
            if(description!=null) description=description.substring(0,Math.min(600,description.length()));
            // Client-facing links are constructed from numeric product IDs, never provider URLs.
            String image=node.path("imageUrl").isTextual()?safeImage(node.path("imageUrl").asText()):null;
            var product = new ChatGenerationGateway.Product(id,name,price,image,description);
            if (constraints.acceptsPrice(product)) products.add(product);
        }
        Set<String> terms=new HashSet<>(Arrays.asList(normalize(question).split("\\s+")));
        terms.removeIf(term->term.length()<2 || STOP_WORDS.contains(term));
        products.sort(Comparator.comparingInt((ChatGenerationGateway.Product product)->score(product,terms)).reversed());
        // Preserve a feasible combination from the full snapshot before the model's context cap.
        var retained = new LinkedHashMap<Long,ChatGenerationGateway.Product>();
        if (constraints.active() && constraints.clarification() == null)
            for (var product : constraints.select(products,List.of())) retained.put(product.id(),product);
        for (var product : products) {
            if (retained.size() == 16) break;
            retained.putIfAbsent(product.id(),product);
        }
        return List.copyOf(retained.values());
    }

    private static int score(ChatGenerationGateway.Product product,Set<String> terms) {
        String name=normalize(product.name()),description=normalize(product.description()==null?"":product.description());
        int score=0;
        for(String term:terms) {
            if(name.contains(term)) score+=3;
            else if(description.contains(term)) score++;
        }
        return score;
    }

    private static String normalize(String value) {
        return Normalizer.normalize(value.toLowerCase(Locale.ROOT),Normalizer.Form.NFD)
                .replaceAll("\\p{M}","").replace('đ','d').replaceAll("[^a-z0-9\\s]"," ");
    }

    private static String safeImage(String value) {
        if(value.length()>2048) return null;
        if(value.startsWith("/") && !value.startsWith("//")) return value;
        return value.startsWith("https://")?value:null;
    }
}
