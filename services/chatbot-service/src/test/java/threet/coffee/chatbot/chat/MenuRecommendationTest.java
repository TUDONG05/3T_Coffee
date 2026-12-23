package threet.coffee.chatbot.chat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import threet.coffee.chatbot.rag.ChatGenerationGateway.Product;
import static org.assertj.core.api.Assertions.*;

class MenuRecommendationTest {
    private Product p(long id, long price) { return new Product(id,"Món " + id,price,null,null); }
    private MenuRecommendation parse(String text) { return MenuRecommendation.parse(text,List.of()); }

    @ParameterizedTest @ValueSource(strings={"Gợi ý một món dưới 25k", "Gợi ý 1 món dưới 25.000đ", "Gợi ý một món dưới hai mươi lăm nghìn", "Gợi ý 1 món dưới 0,025 triệu"})
    void amountsAndStrictBoundary(String text) {
        var request = parse(text);
        assertThat(request.clarification()).isNull();
        assertThat(request.acceptsPrice(p(1,25000))).isFalse();
        assertThat(request.acceptsPrice(p(2,24999))).isTrue();
    }
    @Test void exactBudgetAllowsEqualityAndTotalDoesNotGreedilyLoseFeasiblePair() {
        var request = parse("Gợi ý 2 món tổng không quá 40k");
        assertThat(request.select(List.of(p(1,35000),p(2,20000),p(3,20000)),List.of(1L,2L,3L)))
                .extracting(Product::id).containsExactly(2L,3L);
        assertThat(request.answer(request.select(List.of(p(2,20000),p(3,20000)),List.of())))
                .contains("40.000đ", "Món 2", "Món 3");
    }
    @Test void explicitDrinkWithExcludedFoodReallyFiltersFoodAndCoffeeCategoryIsExact() {
        var drinks = parse("Gợi ý 1 đồ uống không quá 15k, không lấy đồ ăn");
        assertThat(drinks.acceptsCategory("Đồ Ăn")).isFalse();
        assertThat(drinks.acceptsCategory("ca-phe")).isTrue();
        assertThat(drinks.acceptsCategory("Combo")).isFalse();
        var coffee = parse("Gợi ý 2 món cà phê dưới 40k mỗi món");
        assertThat(coffee.acceptsCategory("Cà Phê")).isTrue();
        assertThat(coffee.acceptsCategory("Trà")).isFalse();
    }
    @Test void latestUserConstraintsOverrideEarlierBudgetAndCategory() {
        var history = List.of(new ChatDtos.Message("user","Gợi ý 2 món cà phê dưới 20k mỗi món"),
                new ChatDtos.Message("assistant","Bạn có muốn tăng ngân sách không?"));
        var changed = MenuRecommendation.parse("Gợi ý 1 món trà không quá 25k", history);
        assertThat(changed.clarification()).isNull();
        assertThat(changed.acceptsCategory("tra")).isTrue();
        assertThat(changed.acceptsCategory("ca-phe")).isFalse();
        assertThat(changed.select(List.of(p(1,25000),p(2,10000)),List.of())).hasSize(1);
    }
    @Test void abbreviatedNegationAndSingleItemBudgetAfterAScopeQuestionDoNotAskAgain() {
        var history = List.of(new ChatDtos.Message("user","Gợi ý 2 món nước uống"),
                new ChatDtos.Message("assistant","Bạn muốn giới hạn ngân sách cho mỗi món hay tổng?"));
        var followUp = MenuRecommendation.parse("1 món nước uống , ko quá 50k", history);
        assertThat(followUp.clarification()).isNull();
        assertThat(followUp.acceptsPrice(p(1,50000))).isTrue();
        assertThat(followUp.acceptsPrice(p(2,50001))).isFalse();
        assertThat(parse("Gợi ý 1 món 50k").clarification()).isNull();
    }
    @ParameterizedTest @ValueSource(strings={"goi y 1 mon ko qua 50k", "gợi ý 1món hok quá 50k", "gợi ý 1 món <50k", "gợi ý 1 món max 50k", "gợi ý 1 cf khg quá 50k", "gợi ý 1 ts dưới 0,05tr", "gợi ý 1 món <=50k"})
    void commonShorthandIsUnderstood(String text) {
        var request = parse(text);
        assertThat(request.active()).isTrue();
        assertThat(request.clarification()).isNull();
        assertThat(request.acceptsPrice(p(1,49000))).isTrue();
        assertThat(request.acceptsPrice(p(2,60000))).isFalse();
    }
    @Test void shorthandCategoriesAndDrinkWordingFilterProducts() {
        assertThat(parse("gợi ý 1 cf ko quá 50k").acceptsCategory("Cà Phê")).isTrue();
        assertThat(parse("gợi ý 1 cf ko quá 50k").acceptsCategory("Trà")).isFalse();
        assertThat(parse("gợi ý 1 ts").acceptsCategory("Trà Sữa")).isTrue();
        assertThat(parse("gợi ý 1 món nước uống ko quá 50k").acceptsCategory("Đồ Ăn")).isFalse();
        assertThat(parse("gợi ý 1 món ko lấy đồ ăn").acceptsCategory("Đồ Ăn")).isFalse();
    }
    @ParameterizedTest @ValueSource(strings={"Gợi ý 2 món 40k", "Gợi ý 2 món dưới 40k", "Gợi ý 4 món", "Gợi ý 0 món", "Gợi ý 1 món dưới -10k", "Gợi ý 1 món dưới 10..000đ", "Gợi ý 1 món dưới 999999999999999999999k"})
    void unsupportedOrAmbiguousConstraintsAskRatherThanSilentlyIgnore(String text) {
        assertThat(parse(text).clarification()).isNotBlank();
    }
    @ParameterizedTest @ValueSource(strings={"Hủy 2 món sau 5 phút được không?", "Liệt kê tất cả món cà phê", "Món thứ hai giá bao nhiêu?", "Quán có món sao hỏa không, không cần gợi ý món khác"})
    void informationalQuestionsAreNotRecommendations(String text) { assertThat(parse(text).active()).isFalse(); }

    @Test void combinedBudgetsAreBothEnforcedAndPerItemWordingDoesNotOverrideCount() {
        var constraints = parse("Gợi ý 2 món mỗi món không quá 15k, tổng không quá 40k");
        assertThat(constraints.clarification()).isNull();
        assertThat(constraints.acceptsPrice(p(1,30000))).isFalse();
        assertThat(constraints.select(List.of(p(1,30000),p(2,15000),p(3,10000)),List.of(1L,2L)))
                .extracting(Product::id).containsExactly(2L,3L);
        var perItem = parse("Gợi ý 2 món dưới 40k một món");
        assertThat(perItem.clarification()).isNull();
        assertThat(perItem.select(List.of(p(1,30000),p(2,20000)),List.of())).hasSize(2);
    }
    @Test void explicitScopeSwitchReplacesInheritedOppositeScope() {
        var history = List.of(new ChatDtos.Message("user","Gợi ý 2 món tổng không quá 40k"),
                new ChatDtos.Message("assistant","Bạn muốn điều chỉnh ngân sách không?"));
        var request = MenuRecommendation.parse("Mỗi món không quá 40k nhé",history);
        assertThat(request.active()).isTrue();
        assertThat(request.clarification()).isNull();
        assertThat(request.select(List.of(p(1,30000),p(2,30000)),List.of())).hasSize(2);
    }
    @ParameterizedTest @ValueSource(strings={"Cho tôi 1 đồ uống không quá 15k", "Tôi muốn 2 món cà phê dưới 40k mỗi món"})
    void naturalDirectChoicesAreEnforced(String text) { assertThat(parse(text).active()).isTrue(); }

    @Test void totalRefinementAndDeliveryFeeQualificationRemainRecommendations() {
        var history = List.of(new ChatDtos.Message("user","Gợi ý 2 món cà phê tổng không quá 40k"),
                new ChatDtos.Message("assistant","Bạn có thể tăng ngân sách không?"));
        var refined = MenuRecommendation.parse("Vậy tổng không quá 30k nhé",history);
        assertThat(refined.active()).isTrue();
        assertThat(refined.select(List.of(p(1,20000),p(2,15000),p(3,10000)),List.of()))
                .extracting(Product::id).containsExactly(1L,3L);
        assertThat(parse("Gợi ý 2 món cà phê tổng không quá 40k chưa gồm phí giao hàng").active()).isTrue();
    }
}
