package threet.coffee.chatbot.chat;

import java.util.*;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import threet.coffee.chatbot.knowledge.KnowledgeService;
import threet.coffee.chatbot.rag.ChatGenerationGateway;

@Service
public class ChatService {
    private static final Logger LOG = LoggerFactory.getLogger(ChatService.class);
    private static final Pattern PROVIDER_STATUS = Pattern.compile("\\bHTTP (\\d{3})\\b");
    private final KnowledgeService knowledge;
    private final ChatCatalogClient catalog;
    private final ChatGenerationGateway generation;

    public ChatService(KnowledgeService knowledge,ChatCatalogClient catalog,ChatGenerationGateway generation) {
        this.knowledge=knowledge; this.catalog=catalog; this.generation=generation;
    }

    public void validate(ChatDtos.Request request) {
        if (request==null || request.message()==null || request.message().isBlank() || request.message().length()>2000)
            throw bad();
        var history=request.history()==null?List.<ChatDtos.Message>of():request.history();
        if (history.size()>12 || history.size()%2!=0) throw bad();
        int total=request.message().length();
        for (int i=0;i<history.size();i++) {
            var message=history.get(i);
            if (message==null || message.content()==null || message.content().isBlank() || message.content().length()>2000
                    || !(i%2==0?"user":"assistant").equals(message.role())) throw bad();
            total+=message.content().length();
        }
        if (total>12000) throw bad();
    }

    public ChatDtos.Response reply(ChatDtos.Request request) {
        validate(request);
        var history=request.history()==null?List.<ChatDtos.Message>of():request.history();
        var menu = MenuRecommendation.parse(request.message(), history);
        if (menu.active()) {
            String clarification = menu.clarification();
            if (clarification != null) return new ChatDtos.Response(clarification,List.of(),List.of(),List.of());
            if (menu.unsafe()) return new ChatDtos.Response(MenuRecommendation.dietaryAnswer(),List.of(),List.of(),List.of());
        }
        String query=contextQuery(request.message(),history);
        List<String> warnings=new ArrayList<>();
        List<ChatGenerationGateway.Source> sources=new ArrayList<>();
        try {
            var found=knowledge.search(query);
            for (var source:found) {
                if (sources.size()==3) break;
                sources.add(new ChatGenerationGateway.Source(source.documentId(),source.title(),source.filename(),
                        source.chunkIndex(),source.text().substring(0,Math.min(1800,source.text().length()))));
            }
        } catch (RuntimeException ex) {
            warnings.add("Một số tài liệu hiện chưa tra cứu được. Câu trả lời chỉ dựa trên thông tin đang có.");
        }
        List<ChatGenerationGateway.Product> products;
        try { products=catalog.products(query, menu.active() ? menu : MenuRecommendation.parse("", List.of())); }
        catch (RuntimeException ex) {
            products=List.of();
            warnings.add("Thực đơn hiện chưa tải được. Bạn có thể mở trang Thực đơn để kiểm tra sản phẩm và giá.");
            if (menu.active()) return new ChatDtos.Response(
                    "Thực đơn hiện chưa tải được nên mình chưa thể xác nhận món phù hợp với yêu cầu. Bạn vui lòng thử lại sau nhé.",
                    List.of(),List.of(),List.copyOf(warnings));
        }
        if (menu.active() && products.isEmpty()) return new ChatDtos.Response(menu.answer(List.of()),List.of(),List.of(),List.copyOf(warnings));
        try {
            var turns=history.stream().map(message -> new ChatGenerationGateway.Turn(message.role(),message.content())).toList();
            var reply=generation.generate(request.message().strip(),turns,List.copyOf(sources),products);
            if (reply==null || reply.answer()==null || reply.answer().isBlank() || reply.answer().length()>6000)
                throw new IllegalStateException("Invalid generated answer");
            if (menu.active()) {
                var selected = menu.select(products, reply.productIds());
                return new ChatDtos.Response(menu.answer(selected),List.of(),selected,List.copyOf(warnings));
            }
            List<ChatGenerationGateway.Source> cited=new ArrayList<>();
            for (Integer index:reply.sourceIds()==null?List.<Integer>of():reply.sourceIds()) {
                if (index!=null && index>=1 && index<=sources.size() && cited.size()<3) {
                    var source=sources.get(index-1);
                    var excerpt=new ChatGenerationGateway.Source(source.documentId(),source.title(),source.filename(),source.chunkIndex(),
                            source.text().substring(0,Math.min(500,source.text().length())));
                    if (!cited.contains(excerpt)) cited.add(excerpt);
                }
            }
            List<ChatGenerationGateway.Product> recommended=new ArrayList<>();
            Map<Long,ChatGenerationGateway.Product> candidates=new HashMap<>();
            for (var product:products) candidates.put(product.id(),product);
            Set<Long> selected=new HashSet<>();
            for (Long id:reply.productIds()==null?List.<Long>of():reply.productIds()) {
                if(id!=null && candidates.containsKey(id) && selected.add(id) && recommended.size()<3)
                    recommended.add(candidates.get(id));
            }
            return new ChatDtos.Response(reply.answer().strip(),List.copyOf(cited),List.copyOf(recommended),List.copyOf(warnings));
        } catch (RuntimeException ex) {
            var status = PROVIDER_STATUS.matcher(ex.getMessage() == null ? "" : ex.getMessage());
            String category = status.find() ? "provider-http-" + status.group(1)
                    : ex.getMessage() != null && ex.getMessage().startsWith("Không kết nối được Gemini")
                    ? "provider-connection" : "invalid-provider-response";
            LOG.warn("Chat generation unavailable [{}]", category);
            if (menu.active()) {
                var selected = menu.select(products,List.of());
                return new ChatDtos.Response("AI đang tạm bận. Các món dưới đây được lọc trực tiếp từ thực đơn theo yêu cầu của bạn.\n\n"
                        + menu.answer(selected),List.of(),selected,List.copyOf(warnings));
            }
            return new ChatDtos.Response(
                    "AI đang tạm bận nên mình chưa thể xác nhận thông tin bạn hỏi. Bạn có thể xem Thực đơn hoặc gửi lại câu hỏi sau một lát.",
                    List.of(),List.of(),List.copyOf(warnings));
        }
    }

    private String contextQuery(String message,List<ChatDtos.Message> history) {
        StringBuilder query=new StringBuilder();
        for (int i=Math.max(0,history.size()-4);i<history.size();i++) {
            if ("user".equals(history.get(i).role())) query.append(history.get(i).content()).append('\n');
        }
        query.append(message);
        String result=query.toString();
        return result.substring(Math.max(0,result.length()-2000));
    }

    private static ResponseStatusException bad() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Tin nhắn hoặc lịch sử hội thoại không hợp lệ. Vui lòng bắt đầu cuộc trò chuyện mới.");
    }
}
