package com.minecraftcitiesnetwork.prettymap.shops;

import com.minecraftcitiesnetwork.prettymap.settings.Messages;
import java.math.BigDecimal;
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
    }
}
