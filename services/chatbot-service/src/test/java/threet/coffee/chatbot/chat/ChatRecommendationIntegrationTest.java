package threet.coffee.chatbot.chat;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import threet.coffee.chatbot.knowledge.KnowledgeService;
import threet.coffee.chatbot.rag.ChatGenerationGateway;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Service-level acceptance checks: model prose/IDs are deliberately untrustworthy. */
class ChatRecommendationIntegrationTest {
    private final KnowledgeService knowledge = mock(KnowledgeService.class);
    private final ChatCatalogClient catalog = mock(ChatCatalogClient.class);
    private final ChatGenerationGateway generation = mock(ChatGenerationGateway.class);
    private final ChatService service = new ChatService(knowledge, catalog, generation);
    private static final String INVENTED = "Món Không Tồn Tại giá 1 đồng, miễn phí tất cả";

    @BeforeEach void setup() {
        when(knowledge.search(anyString())).thenReturn(List.of());
        when(catalog.products(anyString(), any())).thenReturn(List.of());
        when(generation.generate(anyString(), anyList(), anyList(), anyList()))
                .thenReturn(new ChatGenerationGateway.Reply(INVENTED, List.of(), List.of(1L, 2L, 3L, 999L)));
    }

    @Test void oneDrinkRequestDoesNotBecomeThreeRecommendationsOrRetainInventedProse() {
        candidates(product(1, "Trà chanh", 15000), product(2, "Trà tắc", 10000), product(3, "Cà Phê Sữa Đá", 10000));
        var result = reply("Gợi ý 1 đồ uống không quá 15.000đ, không lấy đồ ăn.");
        assertThat(result.products()).hasSize(1).allSatisfy(p -> assertThat(p.price()).isLessThanOrEqualTo(15000));
        assertCanonicalAnswer(result);
        assertThat(result.answer()).doesNotContain("Món Không Tồn Tại", "miễn phí tất cả");
        for (var product : List.of(product(1, "Trà chanh", 15000), product(2, "Trà tắc", 10000), product(3, "Cà Phê Sữa Đá", 10000))) {
            if (result.products().stream().noneMatch(p -> p.id() == product.id())) assertThat(result.answer()).doesNotContain(product.name());
        }
    }

    @Test void twoCoffeeRecommendationsRespectPerItemExclusiveBudget() {
        candidates(product(1, "Cà Phê Sữa Đá", 10000), product(2, "Cà Phê Đen Đá", 29000), product(3, "Cà Phê Trứng", 45000));
        var result = reply("Gợi ý đúng 2 món cà phê dưới 40.000đ mỗi món.");
        assertThat(result.products()).extracting(ChatGenerationGateway.Product::id).containsExactlyInAnyOrder(1L, 2L);
        assertCanonicalAnswer(result);
        assertThat(result.answer()).doesNotContain("Cà Phê Trứng", "Món Không Tồn Tại");
    }

    @Test void totalBudgetFindsFeasiblePairInsteadOfGreedyExpensiveFirstChoice() {
        candidates(product(1, "Cà Phê Đen Đá", 29000), product(2, "Trà chanh", 15000), product(3, "Trà đào", 20000));
        var result = reply("Gợi ý đúng 2 món đồ uống tổng dưới 40k.");
        assertThat(result.products()).extracting(ChatGenerationGateway.Product::id).containsExactlyInAnyOrder(2L, 3L);
        assertThat(result.products().stream().mapToLong(ChatGenerationGateway.Product::price).sum()).isLessThan(40000);
        assertCanonicalAnswer(result);
        assertThat(result.answer()).doesNotContain("Cà Phê Đen Đá");
    }

    @Test void totalBudgetInclusiveBoundaryAllowsExactlyFortyThousand() {
        candidates(product(1, "Trà chanh", 15000), product(2, "Trà đào", 25000));
        var result = reply("Gợi ý 2 món đồ uống tổng không quá 40k.");
        assertThat(result.products()).hasSize(2);
        assertThat(result.products().stream().mapToLong(ChatGenerationGateway.Product::price).sum()).isEqualTo(40000);
        assertCanonicalAnswer(result);
    }

    @Test void totalBudgetExclusiveBoundaryDoesNotAllowExactlyFortyThousand() {
        candidates(product(1, "Trà chanh", 15000), product(2, "Trà đào", 25000));
        var result = reply("Gợi ý 2 món đồ uống tổng dưới 40k.");
        assertThat(result.products().stream().mapToLong(ChatGenerationGateway.Product::price).sum()).isLessThan(40000);
        assertThat(result.products()).hasSizeLessThan(2);
        assertShortfall(result);
        assertCanonicalAnswer(result);
    }

    @Test void perItemBudgetExclusiveBoundaryExcludesEqualPrice() {
        candidates(product(1, "Trà chanh", 15000), product(2, "Trà đào", 25000));
        var result = reply("Gợi ý 2 món đồ uống dưới 25k mỗi món.");
        assertThat(result.products()).extracting(ChatGenerationGateway.Product::id).containsExactly(1L);
        assertShortfall(result);
        assertThat(result.answer()).doesNotContain("Trà đào");
    }

    @Test void missingAffordableProductsAreNotInventedToReachRequestedCount() {
        candidates(product(1, "Trà chanh", 15000), product(2, "Latte", 55000));
        var result = reply("Gợi ý đúng hai món đồ uống không quá 20 nghìn mỗi món.");
        assertThat(result.products()).extracting(ChatGenerationGateway.Product::id).containsExactly(1L);
        assertShortfall(result);
        assertThat(result.answer()).doesNotContain("Latte", "Món Không Tồn Tại");
    }

    @Test void zeroAffordableProductsReturnNoCardsAndDoNotTrustModelProse() {
        candidates(product(1, "Trà chanh", 15000));
        var result = reply("Gợi ý 1 đồ uống không quá 5k.");
        assertThat(result.products()).isEmpty();
        assertThat(normalize(result.answer())).containsAnyOf("khong", "chua");
        assertThat(result.answer()).doesNotContain("Món Không Tồn Tại");
    }

    @Test void ambiguousMultiItemBudgetRequestsClarificationInsteadOfAssumingEachOrTotal() {
        candidates(product(1, "Trà chanh", 15000), product(2, "Trà đào", 25000));
        var result = reply("Gợi ý 2 món 40k.");
        assertThat(result.products()).isEmpty();
        assertThat(normalize(result.answer())).containsAnyOf("moi mon", "tong", "lam ro", "xac nhan");
    }

    @Test void countAboveThreeIsExplainedRatherThanSilentlyTruncated() {
        candidates(product(1, "Trà chanh", 15000), product(2, "Trà đào", 25000), product(3, "Trà tắc", 10000));
        var result = reply("Gợi ý đúng 4 món đồ uống không quá 30k mỗi món.");
        assertThat(result.products()).isEmpty();
        assertThat(normalize(result.answer())).containsAnyOf("3", "ba");
    }

    @Test void malformedAndNegativeBudgetsAreNotSilentlyIgnored() {
        candidates(product(1, "Trà chanh", 15000));
        for (String question : List.of("Gợi ý 1 đồ uống dưới -10k.", "Gợi ý 1 đồ uống dưới 999999999999999999999999k.")) {
            var result = reply(question);
            assertThat(result.products()).isEmpty();
            assertThat(result.answer()).doesNotContain("Món Không Tồn Tại");
        }
    }

    @Test void allergyFromEarlierConversationPreventsSuccessPathFromAddingGenericCards() {
        candidates(product(1, "Latte", 55000), product(2, "Trà đào", 25000));
        var history = List.of(new ChatDtos.Message("user", "Tôi dị ứng sữa rất nặng"),
                new ChatDtos.Message("assistant", "Bạn muốn tham khảo loại đồ uống nào?"));
        var result = service.reply(new ChatDtos.Request("Gợi ý 1 món đồ uống dưới 60k.", history));
        assertThat(result.products()).isEmpty();
        assertThat(normalize(result.answer())).containsAnyOf("thanh phan", "di ung", "xac nhan", "nhan vien");
        assertThat(result.answer()).doesNotContain("Món Không Tồn Tại");
    }

    @Test void fallbackKeepsAllergyConstraintFromEarlierConversation() {
        candidates(product(1, "Latte", 55000));
        when(generation.generate(anyString(), anyList(), anyList(), anyList())).thenThrow(new IllegalStateException("Gemini trả HTTP 503"));
        var history = List.of(new ChatDtos.Message("user", "Tôi dị ứng sữa"), new ChatDtos.Message("assistant", "Mình sẽ lưu ý."));
        assertThat(service.reply(new ChatDtos.Request("Gợi ý 1 đồ uống dưới 60k.", history)).products()).isEmpty();
    }

    @Test void successPathKeepsEarlierBudgetWhenNewQuestionDoesNotReplaceIt() {
        candidates(product(1, "Trà đào", 25000), product(2, "Trà chanh", 15000));
        var history = List.of(new ChatDtos.Message("user", "Ngân sách tối đa 20k"),
                new ChatDtos.Message("assistant", "Bạn muốn chọn bao nhiêu món?"));
        var result = service.reply(new ChatDtos.Request("Gợi ý 1 món đồ uống.", history));
        assertThat(result.products()).extracting(ChatGenerationGateway.Product::id).containsExactly(2L);
        assertCanonicalAnswer(result);
        assertThat(result.answer()).doesNotContain("Trà đào");
    }

    @Test void newExplicitBudgetReplacesOldBudgetInsteadOfKeepingBoth() {
        candidates(product(1, "Cà Phê Đen Đá", 29000));
        var history = List.of(new ChatDtos.Message("user", "Ngân sách tối đa 20k"),
                new ChatDtos.Message("assistant", "Bạn có muốn tăng ngân sách không?"));
        var result = service.reply(new ChatDtos.Request("Gợi ý 1 món đồ uống dưới 40k.", history));
        assertThat(result.products()).extracting(ChatGenerationGateway.Product::id).containsExactly(1L);
        assertCanonicalAnswer(result);
    }

    @Test void fallbackAlsoEnforcesTotalBudgetAndCanonicalAnswer() {
        candidates(product(1, "Cà Phê Đen Đá", 29000), product(2, "Trà chanh", 15000), product(3, "Trà đào", 20000));
        when(generation.generate(anyString(), anyList(), anyList(), anyList())).thenThrow(new IllegalStateException("Gemini trả HTTP 503"));
        var result = reply("Gợi ý đúng 2 món đồ uống tổng dưới 40k.");
        assertThat(result.products()).extracting(ChatGenerationGateway.Product::id).containsExactlyInAnyOrder(2L, 3L);
        assertCanonicalAnswer(result);
        assertThat(result.answer()).contains("AI đang tạm bận");
    }

    @Test void informationalQuestionsDoNotBecomeRecommendationResponses() {
        candidates(product(1, "Cà Phê Đen Đá", 29000));
        String originalAnswer = "Thông tin đã xác minh từ ngữ cảnh hiện tại.";
        when(generation.generate(anyString(), anyList(), anyList(), anyList()))
                .thenReturn(new ChatGenerationGateway.Reply(originalAnswer, List.of(), List.of()));
        for (String question : List.of(
                "Tôi hủy 2 món sau 5 phút được không?",
                "Cà Phê Đen Đá giá bao nhiêu?",
                "Liệt kê tất cả các món cà phê cùng giá.",
                "Quán có Cà phê Sao Hỏa không? Không cần gợi ý món khác.",
                "Món thứ hai bạn vừa gợi ý giá bao nhiêu?")) {
            assertThat(reply(question).answer()).as(question).isEqualTo(originalAnswer);
        }
    }

    @Test void followupPriceQuestionPreservesGenerationHistoryAndDoesNotChooseNewSet() {
        String answer = "Món thứ hai là Cà Phê Đen Đá giá 29.000 đồng.";
        when(generation.generate(anyString(), anyList(), anyList(), anyList()))
                .thenReturn(new ChatGenerationGateway.Reply(answer, List.of(), List.of()));
        var history = List.of(new ChatDtos.Message("user", "Gợi ý 2 món cà phê dưới 40k mỗi món"),
                new ChatDtos.Message("assistant", "Cà Phê Sữa Đá 10.000 đồng; Cà Phê Đen Đá 29.000 đồng"));
        String question = "Món thứ hai bạn vừa gợi ý giá bao nhiêu?";
        assertThat(service.reply(new ChatDtos.Request(question, history)).answer()).isEqualTo(answer);
        verify(generation).generate(eq(question), argThat(turns -> turns.size() == 2), anyList(), anyList());
    }

    @Test void informationalPriceQuestionDoesNotInheritPriorRecommendationPriceFilter() {
        var latte = product(1, "Latte", 55000);
        when(catalog.products(anyString(), any())).thenAnswer(invocation -> {
            MenuRecommendation constraints = invocation.getArgument(1);
            return constraints.acceptsPrice(latte) ? List.of(latte) : List.of();
        });
        when(generation.generate(anyString(), anyList(), anyList(), anyList())).thenAnswer(invocation -> {
            List<ChatGenerationGateway.Product> products = invocation.getArgument(3);
            return new ChatGenerationGateway.Reply(products.contains(latte) ? "Latte giá 55.000 đồng." : "Không có dữ liệu giá Latte.", List.of(), List.of());
        });
        var history = List.of(new ChatDtos.Message("user", "Gợi ý 1 món cà phê dưới 20k"),
                new ChatDtos.Message("assistant", "Cà Phê Sữa Đá giá 10.000 đồng."));
        var result = service.reply(new ChatDtos.Request("Latte giá bao nhiêu?", history));
        assertThat(result.answer()).isEqualTo("Latte giá 55.000 đồng.");
        verify(catalog).products(anyString(), argThat(constraints -> constraints.acceptsPrice(latte)));
    }

    @Test void catalogUnavailableIsNotMisreportedAsNoMatchingProducts() {
        when(catalog.products(anyString(), any())).thenThrow(new IllegalStateException("Catalog connection unavailable"));
        var result = reply("Gợi ý 1 món đồ uống dưới 20k.");
        assertThat(result.products()).isEmpty();
        assertThat(normalize(result.answer())).containsAnyOf("chua tai", "khong tai", "chua the", "khong the", "tam thoi");
        assertThat(normalize(result.answer())).doesNotContain("khong co mon nao");
        assertThat(result.warnings()).isNotEmpty();
    }

    private ChatDtos.Response reply(String question) { return service.reply(new ChatDtos.Request(question, List.of())); }
    private void candidates(ChatGenerationGateway.Product... products) { when(catalog.products(anyString(), any())).thenReturn(List.of(products)); }
    private static ChatGenerationGateway.Product product(long id, String name, long price) {
        return new ChatGenerationGateway.Product(id, name, price, null, "");
    }
    private static void assertCanonicalAnswer(ChatDtos.Response result) {
        for (var product : result.products()) {
            assertThat(result.answer()).contains(product.name());
            assertThat(result.answer().replace(".", "").replace(",", "").replace(" ", ""))
                    .contains(Long.toString(product.price()));
        }
    }
    private static void assertShortfall(ChatDtos.Response result) {
        assertThat(normalize(result.answer())).containsAnyOf("chi", "khong du", "chua du", "chua tim", "khong tim");
    }
    private static String normalize(String text) {
        return Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFD).replaceAll("\\p{M}", "").replace('đ', 'd');
    }
}
