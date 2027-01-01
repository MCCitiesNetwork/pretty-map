package com.minecraftcitiesnetwork.prettymap.shops;

import com.minecraftcitiesnetwork.prettymap.settings.Messages;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormatSymbols;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What people can do at a shop, and how cards say it. For modules.
 *
 * @param amount how many items change hands at once
 * @param buy    what somebody pays for so many, or null when the shop does not sell
 * @param sell   what somebody gets for so many, or null when the shop does not buy
 * @param stock  how many items are there, or null when nobody knows or it has no end
 * @param room   for how many more there is room, or null likewise
 */
public record Offer(int amount, @Nullable BigDecimal buy, @Nullable BigDecimal sell, @Nullable Integer stock, @Nullable Integer room) {

    /** What languages write between thousands. A dot is that only in some of them. */
    private static final Pattern THOUSANDS = Pattern.compile("(?<=\\d)[,.'\u2019 \u00A0\u202F](?=\\d{3})");
    private static final BigDecimal LEAST = new BigDecimal("0.01");
    private static final String PRICE = "price";

    public boolean isSoldOut() {
        return this.stock != null && this.stock < this.amount;
    }

    public boolean isFull() {
        return this.room != null && this.room < this.amount;
    }

    public boolean canBuy() {
        return this.buy != null && !isSoldOut();
    }

    public boolean canSell() {
        return this.sell != null && !isFull();
    }

    /** Where there is no room for all, and in the search: after places and plots, and first what can be bought. */
    public int importance() {
        return canBuy() ? -1 : canSell() ? -2 : -3;
    }

    /**
     * The words for {@code CardText}. The price in the title is that of one item, as the search sorts equal items by it, and says when nobody
     * can trade for it.
     *
     * @param money writes an amount
     */
    public @NotNull Map<String, String> values(@NotNull Messages words, @NotNull Function<BigDecimal, String> money) {
        Map<String, String> values = new HashMap<>(Map.of("amount", String.valueOf(this.amount)));
        if (this.sell != null) {
            String each = each(this.sell, words, money);
            String price = words.of("cards.buys-for", PRICE, each);
            values.put(PRICE, isFull() ? words.of("cards.full", "deal", price) : price);
            values.put("each", each);
            values.put("sellprice", money.apply(this.sell));
            String deal = deal(words, money.apply(this.sell));
            values.put("sell", isFull() ? words.of("cards.full", "deal", deal) : deal);
            if (this.room != null) {
                values.put("room", String.valueOf(this.room));
            }
        }
        if (this.buy != null) {
            String each = each(this.buy, words, money);
            values.put(PRICE, isSoldOut() ? words.of("cards.sold-out", "deal", each) : each);
            values.put("each", each);
            values.put("buyprice", money.apply(this.buy));
            String deal = deal(words, money.apply(this.buy));
            values.put("buy", isSoldOut() ? words.of("cards.sold-out", "deal", deal) : this.stock == null ? deal
                    : words.of("cards.in-stock", "deal", deal).replace("{count}", String.valueOf(this.stock)));
            if (this.stock != null) {
                values.put("stock", String.valueOf(this.stock));
            }
        }
        return values;
    }

    private @NotNull String deal(@NotNull Messages words, @NotNull String price) {
        return words.of("cards.deal", "amount", this.amount).replace("{price}", price);
    }

    private @NotNull String each(@NotNull BigDecimal price, @NotNull Messages words, @NotNull Function<BigDecimal, String> money) {
        BigDecimal one = price.divide(BigDecimal.valueOf(Math.max(1, this.amount)), 2, RoundingMode.HALF_UP);
        // Without what stands between thousands, or 1,200 would be listed before 900
        return THOUSANDS.matcher(money.apply(price.signum() > 0 ? one.max(LEAST) : one))
                .replaceAll(mark -> mark.group().equals(".") && DecimalFormatSymbols.getInstance(words.language()).getGroupingSeparator() != '.' ? "." : "");
    }
}
