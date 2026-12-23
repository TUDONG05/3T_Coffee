package threet.coffee.chatbot.chat;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;
import threet.coffee.chatbot.rag.ChatGenerationGateway.Product;

/** Application-owned constraints; provider prose is never used as a product/price authority. */
final class MenuRecommendation {
    private static final Pattern INTENT = Pattern.compile("\\b(goi y|tu van|recommend|chon|muon uong|tim mon|chi co|co (do uong|mon) nao)\\b");
    private static final Pattern INFORMATION = Pattern.compile("\\b(huy|hoan tien|don hang|thanh toan|chinh sach|liet ke|tat ca cac mon|gia bao nhieu|bao nhieu tien|khong can goi y)\\b");
    private static final Pattern UNSAFE = Pattern.compile("\\b(di ung|khong sua|khong duong|it duong|it ngot|caffeine|cafein|tieu duong)\\b");
    private static final Pattern COUNT = Pattern.compile("\\b(\\d+|mot|hai|ba|bon|nam|sau|bay|tam|chin|muoi)\\s+(mon|loai|do uong|ly|coc)\\b");
    private static final String NUMBER = "(-?\\d[\\d.,]*|(?:mot|hai|ba|bon|nam|sau|bay|tam|chin|muoi|tram|linh|le|tu|lam|\\s)+)";
    private static final Pattern MONEY = Pattern.compile("\\b(duoi|nho hon|it hon|khong qua|toi da|ngan sach(?: la)?|chi co|khong vuot(?: qua)?|tong(?: cong)?(?: la)?|moi mon(?: la)?)\\s*" + NUMBER + "\\s*(trieu|nghin|ngan|dong|vnd|k|d)?(?=$|[^a-z0-9])");
    private static final Pattern BARE_MONEY = Pattern.compile("-?\\d[\\d.,]*\\s*(?:k|nghin|ngan|trieu|dong|vnd|d)\\b");
    private static final Pattern CATEGORY = Pattern.compile("\\b(tra sua|ca phe|coffee|tra|tea|da xay|sinh to|nuoc ep|do an|an vat|combo)\\b");
    private static final Pattern NEGATIVE_CATEGORY = Pattern.compile("\\b(?:khong(?: lay| chon| uong| an| thich| phai)?|tru|ngoai tru)\\s+(tra sua|ca phe|coffee|tra|tea|da xay|sinh to|nuoc ep|do an|an vat|combo)\\b");
    private static final Set<String> DRINKS = Set.of("ca phe", "tra", "tra sua", "da xay", "sinh to", "nuoc ep", "do uong", "nuoc uong", "soda", "sua");
    private final boolean active, unsafe, totalBudget, explicitCount, invalidBudget;
    private final int count;
    private final Long budget;
    private final Long totalCeiling;
    private final String category;
    private final boolean drinksOnly;
    private final Set<String> excluded;
    private final boolean ambiguousBudget;

    private MenuRecommendation(String message, List<ChatDtos.Message> history) {
        String current = normalize(message);
        boolean priorRecommendation = history.stream().filter(t -> "user".equals(t.role()))
                .anyMatch(t -> INTENT.matcher(normalize(t.content())).find() && !INFORMATION.matcher(normalize(t.content())).find());
        boolean refinement = priorRecommendation && (MONEY.matcher(current).find() || COUNT.matcher(current).find()
                || CATEGORY.matcher(current).find());
        boolean directChoice = COUNT.matcher(current).find() && (MONEY.matcher(current).find()
                || CATEGORY.matcher(current).find() || current.contains("do uong"));
        active = (INTENT.matcher(current).find() || refinement || directChoice) && !INFORMATION.matcher(current).find();
        List<String> turns = new ArrayList<>();
        for (var turn : history) if ("user".equals(turn.role())) turns.add(normalize(turn.content()));
        turns.add(current);
        int requested = 3;
        boolean counted = false, total = false, each = false, invalid = false, ambiguity = false, drinks = false;
        Long ceiling = null, totalLimit = null;
        String kind = null;
        Set<String> exclusions = new HashSet<>();
        boolean sensitive = false;
        for (String turn : turns) {
            sensitive |= UNSAFE.matcher(turn).find();
            var amounts = COUNT.matcher(turn);
            while (amounts.find()) {
                // "40k một món" is a price qualifier, not a new requested count.
                if (turn.substring(0,amounts.start()).matches("(?s).*(?:[0-9]\\s*(?:k|nghin|ngan|dong|d))\\s*$")) continue;
                counted = true;
                try { requested = wordCount(amounts.group(1)); } catch (RuntimeException ex) { requested = 4; }
            }
            var negatives = NEGATIVE_CATEGORY.matcher(turn);
            while (negatives.find()) exclusions.add(kind(negatives.group(1)));
            String positive = negatives.replaceAll(" ");
            var categories = CATEGORY.matcher(positive);
            String latestKind = null;
            while (categories.find()) latestKind = kind(categories.group(1));
            if (latestKind != null) {
                kind = latestKind; exclusions.remove(kind);
                if (Set.of("do an","combo").contains(kind)) drinks = false;
            }
            if (Pattern.compile("\\b(do uong|nuoc uong|drink|beverage)\\b").matcher(positive).find()) {
                drinks = true;
                if (latestKind == null) kind = null;
            }
            var money = MONEY.matcher(turn);
            boolean hasMoney = false;
            while (money.find()) {
                if (!hasMoney) {
                    boolean explicitTotal = Pattern.compile("\\b(tong|cong lai|ca don|ca hai|cho ca|gop lai)\\b").matcher(turn).find();
                    boolean explicitEach = Pattern.compile("\\b(moi (mon|ly|coc)|tung mon|mot mon)\\b").matcher(turn).find();
                    if ((explicitEach && !explicitTotal) || (requested == 1 && !explicitTotal)) totalLimit = null;
                    if (explicitTotal && !explicitEach) ceiling = null;
                }
                hasMoney = true;
                String before = turn.substring(0,money.start()) + money.group(1);
                String after = turn.substring(money.end());
                int totalPosition = lastScope(before, "\\b(tong|cong lai|ca don|ca hai|cho ca|gop lai)\\b");
                int eachPosition = lastScope(before, "\\b(moi (mon|ly|coc)|tung mon|mot mon)\\b");
                boolean thisEach = after.matches("^\\s*(?:moi (?:mon|ly|coc)|mot mon|tung mon)\\b.*") || eachPosition > totalPosition;
                boolean thisTotal = !thisEach && totalPosition >= 0;
                try {
                    long value = amount(money.group(2), money.group(3));
                    boolean strict = Set.of("duoi", "nho hon", "it hon").contains(money.group(1));
                    long limit = strict ? Math.subtractExact(value, 1) : value;
                    invalid = limit < 0;
                    if (thisTotal) totalLimit = limit; else ceiling = limit;
                } catch (RuntimeException ex) { invalid = true; }
                total = totalLimit != null; each = thisEach;
                ambiguity = counted && requested > 1 && !thisTotal && !each;
            }
            if (!hasMoney && BARE_MONEY.matcher(turn).find()) { ambiguity = !(counted && requested == 1); }
            if (!hasMoney && Pattern.compile("\\b(duoi|khong qua|toi da|ngan sach|chi co|khong vuot)\\b").matcher(turn).find()) invalid = true;
        }
        count = requested; explicitCount = counted; totalBudget = total;
        budget = ceiling; totalCeiling = totalLimit; invalidBudget = invalid; ambiguousBudget = ambiguity;
        category = kind; drinksOnly = drinks; excluded = Set.copyOf(exclusions); unsafe = sensitive;
    }

    static MenuRecommendation parse(String message, List<ChatDtos.Message> history) { return new MenuRecommendation(message, history); }
    boolean active() { return active; }
    boolean unsafe() { return unsafe; }
    String clarification() {
        if (count < 1 || count > 3) return "Mình có thể gợi ý từ 1 đến 3 món mỗi lần. Bạn muốn chọn bao nhiêu món trong giới hạn này?";
        if (invalidBudget) return "Mình chưa đọc được ngân sách hợp lệ. Bạn vui lòng ghi số tiền không âm, ví dụ 25.000đ hoặc 25k nhé.";
        if (ambiguousBudget) return "Bạn muốn giới hạn ngân sách cho mỗi món hay tổng tất cả các món? Ví dụ: 2 món, mỗi món không quá 40k; hoặc 2 món, tổng không quá 40k.";
        return null;
    }

    boolean acceptsCategory(String value) {
        String normalized = normalize(value).replace('-', ' ').strip();
        String actual = kind(normalized);
        if (excluded.contains(actual)) return false;
        if (category != null && !category.equals(actual)) return false;
        return !drinksOnly || DRINKS.contains(actual);
    }
    boolean acceptsPrice(Product product) {
        return (budget == null || product.price() <= budget) && (totalCeiling == null || product.price() <= totalCeiling);
    }

    List<Product> select(List<Product> candidates, List<Long> preferred) {
        LinkedHashMap<Long, Product> byId = new LinkedHashMap<>();
        for (var p : candidates) if (acceptsPrice(p)) byId.putIfAbsent(p.id(), p);
        List<Product> ordered = new ArrayList<>();
        if (preferred != null) for (var id : preferred) {
            var p = byId.remove(id);
            if (p != null) ordered.add(p);
        }
        ordered.addAll(byId.values());
        if (!totalBudget || totalCeiling == null) return ordered.stream().limit(count).toList();
        // At most 16 candidates and three items: exhaustive combinations avoid greedy dead ends.
        List<Product> best = List.of();
        for (int size = count; size >= 1; size--) {
            best = combination(ordered, 0, size, totalCeiling, new ArrayList<>());
            if (!best.isEmpty()) return best;
        }
        return best;
    }
    private static List<Product> combination(List<Product> candidates, int start, int needed, long remaining, List<Product> chosen) {
        if (needed == 0) return List.copyOf(chosen);
        for (int i = start; i <= candidates.size() - needed; i++) {
            var p = candidates.get(i);
            if (p.price() > remaining) continue;
            chosen.add(p);
            var result = combination(candidates, i + 1, needed - 1, remaining - p.price(), chosen);
            chosen.removeLast();
            if (!result.isEmpty()) return result;
        }
        return List.of();
    }
    String answer(List<Product> products) {
        if (products.isEmpty()) return "Hiện chưa tìm thấy món đang bán đáp ứng các điều kiện bạn yêu cầu. Bạn có thể tăng ngân sách hoặc thay đổi loại món để mình tìm lại.";
        String intro = products.size() < count && explicitCount
                ? "Hiện chỉ tìm được " + products.size() + "/" + count + " món phù hợp, chưa đủ số lượng bạn yêu cầu:"
                : "Bạn có thể tham khảo " + products.size() + " món phù hợp sau:";
        var answer = new StringBuilder(intro).append("\n\n");
        for (var p : products) answer.append("• ").append(p.name()).append(" — ")
                .append(String.format(Locale.forLanguageTag("vi-VN"), "%,d", p.price())).append("đ\n");
        if (totalBudget) {
            // Three values <= remaining budget were checked during selection, so this sum cannot overflow.
            long sum = products.stream().mapToLong(Product::price).sum();
            answer.append("\nTổng tiền món: ").append(String.format(Locale.forLanguageTag("vi-VN"), "%,d", sum))
                    .append("đ (chưa gồm phí giao hàng).");
        }
        return answer.toString().strip();
    }
    static String dietaryAnswer() {
        return "Mình chưa có đủ dữ liệu thành phần và cách pha chế để bảo đảm món đáp ứng yêu cầu kiêng hoặc dị ứng của bạn. Bạn vui lòng xác nhận với nhân viên trước khi chọn món; có thể có nguy cơ tiếp xúc chéo.";
    }
    private static int lastScope(String text, String pattern) {
        var matcher = Pattern.compile(pattern).matcher(text);
        int last = -1;
        while (matcher.find()) last = matcher.start();
        return last;
    }
    /** Common chat shorthand, applied after accents are stripped so each rule is written once. */
    private static final List<Map.Entry<Pattern, String>> SHORTHAND = List.of(
            rule("<=", " khong qua "), rule("<", " duoi "), rule("\\bmax\\b", "toi da"),
            rule("\\b(?:ko|k0|kh|khg|hok|hong|hem)\\b", "khong"),
            rule("\\b(?:cf|cafe|caphe|cphe)\\b", "ca phe"), rule("\\b(?:ts|tsua)\\b", "tra sua"),
            rule("(\\d)\\s*tr\\b", "$1 trieu"),
            rule("(\\d)(?=(?:mon|loai|ly|coc)\\b)", "$1 "));
    private static Map.Entry<Pattern, String> rule(String regex, String replacement) {
        return Map.entry(Pattern.compile(regex), replacement);
    }
    static String normalize(String value) {
        String text = Normalizer.normalize(value.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").replace('đ', 'd').replace('₫', 'd');
        for (var shorthand : SHORTHAND) text = shorthand.getKey().matcher(text).replaceAll(shorthand.getValue());
        return text;
    }
    private static String kind(String value) {
        return switch (value) { case "coffee" -> "ca phe"; case "tea" -> "tra"; case "an vat" -> "do an"; default -> value; };
    }
    private static int wordCount(String text) {
        return switch (text) {
            case "mot" -> 1; case "hai" -> 2; case "ba" -> 3; case "bon" -> 4; case "nam" -> 5;
            case "sau" -> 6; case "bay" -> 7; case "tam" -> 8; case "chin" -> 9; case "muoi" -> 10;
            default -> Integer.parseInt(text);
        };
    }
    private static long amount(String text, String unit) {
        if (text.isBlank() || text.startsWith("-")) throw new IllegalArgumentException();
        long scale = switch (unit == null ? "" : unit) { case "k", "nghin", "ngan" -> 1000; case "trieu" -> 1_000_000; default -> 1; };
        if (text.matches("\\d[\\d.,]*")) {
            String value;
            if (scale == 1) {
                if (!text.matches("\\d+|\\d{1,3}(?:[.,]\\d{3})+")) throw new IllegalArgumentException();
                value = text.replace(".", "").replace(",", "");
            } else {
                if (!text.matches("\\d+(?:[.,]\\d{1,3})?")) throw new IllegalArgumentException();
                value = text.replace(',', '.');
            }
            return new BigDecimal(value).multiply(BigDecimal.valueOf(scale)).longValueExact();
        }
        String[] words = text.strip().split("\\s+");
        long total = 0, digit = 0;
        for (String word : words) {
            if (word.equals("muoi")) { total += (digit == 0 ? 1 : digit) * 10; digit = 0; }
            else if (word.equals("tram")) { total += digit * 100; digit = 0; }
            else if (!word.equals("linh") && !word.equals("le")) digit = switch (word) { case "tu" -> 4; case "lam" -> 5; default -> wordCount(word); };
        }
        return Math.multiplyExact(total + digit, scale);
    }
}
