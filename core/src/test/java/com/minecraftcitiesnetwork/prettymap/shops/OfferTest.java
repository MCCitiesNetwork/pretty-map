package com.minecraftcitiesnetwork.prettymap.shops;

import com.minecraftcitiesnetwork.prettymap.settings.Currency;
import com.minecraftcitiesnetwork.prettymap.settings.Messages;
import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class OfferTest {

    private static final BigDecimal PRICE = new BigDecimal("8000");

    private static Map<String, String> values(Offer offer) {
        return offer.values(Messages.english(), price -> "$" + price.stripTrailingZeros().toPlainString().replace("8000", "8,000"));
    }

    @Test
    void whoeverSellsTellsTheStockAndWhoeverBuysTheRoom() {
        Assertions.assertEquals(Map.of("amount", "2", "price", "$4000", "each", "$4000", "buyprice", "$8,000", "buy", "2 for $8,000 (5 in stock)", "stock", "5"),
                values(new Offer(2, PRICE, null, 5, 7)));
        Assertions.assertEquals(Map.of("amount", "1", "price", "(buys for $8000)", "each", "$8000", "sellprice", "$8,000", "sell", "1 for $8,000", "room", "7"),
                values(new Offer(1, null, PRICE, 5, 7)));
    }

    @Test
    void lessThanOneDealIsSoldOutOrFullAndWhatNobodyKnowsIsNot() {
        Assertions.assertFalse(new Offer(2, PRICE, null, 1, null).canBuy());
        Assertions.assertTrue(new Offer(2, PRICE, null, null, null).canBuy());
        Assertions.assertFalse(new Offer(2, null, PRICE, null, 1).canSell());
        Assertions.assertTrue(new Offer(2, null, PRICE, null, null).canSell());
        Assertions.assertEquals("2 for $8,000", values(new Offer(2, PRICE, null, null, null)).get("buy"));
        Assertions.assertEquals("$4000 (sold out)", values(new Offer(2, PRICE, null, 1, null)).get("price"));
        Assertions.assertEquals("(buys for $4000) (full)", values(new Offer(2, null, PRICE, null, 1)).get("price"));
        Assertions.assertEquals("$4000", values(new Offer(2, PRICE, null, 1, null)).get("each"));
    }

    @Test
    void theSearchCanSortPricesInAllLanguages() {
        Messages english = Messages.english();
        for (String language : List.of("en", "de", "fr", "de-CH", "nb", "es", "pl")) {
            Locale locale = Locale.forLanguageTag(language);
            Messages words = new Messages(locale, english.clock(), english.texts(), english.changed());
            Assertions.assertEquals("$1234567", new Offer(1, new BigDecimal("1234567"), null, null, null)
                    .values(words, price -> new Currency("${amount}").of(price.doubleValue(), locale)).get("price"), language);
        }
        Assertions.assertEquals("0.125", new Offer(1, BigDecimal.ONE, null, null, null).values(english, price -> "0.125").get("price"));
    }
}
