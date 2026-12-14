package com.warehouse.domain;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Issue;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * KAN-100: PickingStrategy (Strategy pattern). Pure domain logic, no DB, no mocks.
 *
 * Shared stock for one product (distinct quantities, so the sort order is unambiguous):
 *   bin 1 = 5, bin 2 = 20, bin 3 = 12   (total 37)
 * Largest first picks in order  bin 2 (20) -> bin 3 (12) -> bin 1 (5).
 * Smallest first picks in order bin 1 (5)  -> bin 3 (12) -> bin 2 (20).
 */
@Tag("unit")
@Epic("Stock")
@Feature("Picking strategy")
@Issue("KAN-100")
@DisplayName("PickingStrategy")
class PickingStrategyTest {

    private static final Product PRODUCT =
            new Product(1, "Widget", 5, new Supplier(1, "Parts Inc", "parts@example.com"));

    private static final StockItem BIN_1_QTY_5 = stock(1, 5);
    private static final StockItem BIN_2_QTY_20 = stock(2, 20);
    private static final StockItem BIN_3_QTY_12 = stock(3, 12);

    private static final int TOTAL_STOCK = 37;

    private static StockItem stock(int binId, int quantity) {
        return new StockItem(PRODUCT, new Bin(binId, "A" + binId), quantity);
    }

    /** Shared stock in input order bin 1, bin 2, bin 3 (neither ascending nor descending). */
    private static List<StockItem> stockItems() {
        return List.of(BIN_1_QTY_5, BIN_2_QTY_20, BIN_3_QTY_12);
    }

    /** Builds the shared stock in the given bin order, e.g. "3,1,2". */
    private static List<StockItem> stockItemsInOrder(String binOrder) {
        Map<Integer, StockItem> byBin = Map.of(1, BIN_1_QTY_5, 2, BIN_2_QTY_20, 3, BIN_3_QTY_12);
        return Arrays.stream(binOrder.split(","))
                .map(id -> byBin.get(Integer.parseInt(id.trim())))
                .toList();
    }

    @Nested
    @DisplayName("LargestQuantityFirstStrategy")
    class LargestQuantityFirst {

        private final PickingStrategy strategy = new LargestQuantityFirstStrategy();

        @Test
        @Story("Largest quantity first")
        @Severity(SeverityLevel.CRITICAL)
        @DisplayName("Fits in one bin -> only the largest bin is used, with the needed quantity")
        void fitsInOneBin() {
            Map<Integer, Integer> result = strategy.pick(stockItems(), 7);

            assertEquals(Map.of(2, 7), result);
        }

        @Test
        @Story("Largest quantity first")
        @Severity(SeverityLevel.CRITICAL)
        @DisplayName("Spread over bins -> largest bin emptied, remainder from the next largest")
        void spreadOverBins() {
            Map<Integer, Integer> result = strategy.pick(stockItems(), 25);

            assertEquals(Map.of(2, 20, 3, 5), result);
        }

        @Test
        @Story("Largest quantity first")
        @DisplayName("Exactly the total stock -> every bin taken in full")
        void exactlyTotalStock() {
            Map<Integer, Integer> result = strategy.pick(stockItems(), TOTAL_STOCK);

            assertEquals(Map.of(1, 5, 2, 20, 3, 12), result);
        }

        @Test
        @Story("Largest quantity first")
        @DisplayName("Need equals the largest bin -> stops there, other bins not in the map")
        void stopsWhenRemainingIsZero() {
            Map<Integer, Integer> result = strategy.pick(stockItems(), 20);

            assertEquals(Map.of(2, 20), result);
        }

        @ParameterizedTest(name = "input bin order {0}")
        @Story("Largest quantity first")
        @DisplayName("Result does not depend on the order of the input list")
        @ValueSource(strings = {"1,2,3", "1,3,2", "2,1,3", "2,3,1", "3,1,2", "3,2,1"})
        void independentOfInputOrder(String binOrder) {
            Map<Integer, Integer> result = strategy.pick(stockItemsInOrder(binOrder), 25);

            assertEquals(Map.of(2, 20, 3, 5), result);
        }
    }

    @Nested
    @DisplayName("SmallestQuantityFirstStrategy")
    class SmallestQuantityFirst {

        private final PickingStrategy strategy = new SmallestQuantityFirstStrategy();

        @Test
        @Story("Smallest quantity first")
        @Severity(SeverityLevel.CRITICAL)
        @DisplayName("Fits in one bin -> only the smallest bin is used, with the needed quantity")
        void fitsInOneBin() {
            Map<Integer, Integer> result = strategy.pick(stockItems(), 3);

            assertEquals(Map.of(1, 3), result);
        }

        @Test
        @Story("Smallest quantity first")
        @Severity(SeverityLevel.CRITICAL)
        @DisplayName("Spread over bins -> smallest bin emptied, remainder from the next smallest")
        void spreadOverBins() {
            Map<Integer, Integer> result = strategy.pick(stockItems(), 10);

            assertEquals(Map.of(1, 5, 3, 5), result);
        }

        @Test
        @Story("Smallest quantity first")
        @DisplayName("Exactly the total stock -> every bin taken in full")
        void exactlyTotalStock() {
            Map<Integer, Integer> result = strategy.pick(stockItems(), TOTAL_STOCK);

            assertEquals(Map.of(1, 5, 2, 20, 3, 12), result);
        }

        @Test
        @Story("Smallest quantity first")
        @DisplayName("Need equals the two smallest bins -> stops there, largest bin not in the map")
        void stopsWhenRemainingIsZero() {
            Map<Integer, Integer> result = strategy.pick(stockItems(), 17);

            assertEquals(Map.of(1, 5, 3, 12), result);
        }

        @ParameterizedTest(name = "input bin order {0}")
        @Story("Smallest quantity first")
        @DisplayName("Result does not depend on the order of the input list")
        @ValueSource(strings = {"1,2,3", "1,3,2", "2,1,3", "2,3,1", "3,1,2", "3,2,1"})
        void independentOfInputOrder(String binOrder) {
            Map<Integer, Integer> result = strategy.pick(stockItemsInOrder(binOrder), 10);

            assertEquals(Map.of(1, 5, 3, 5), result);
        }
    }

    @Test
    @Story("Strategy pattern")
    @Severity(SeverityLevel.CRITICAL)
    @DisplayName("Same stock, same need -> the two strategies pick different bins")
    void strategiesPickDifferently() {
        Map<Integer, Integer> largest = new LargestQuantityFirstStrategy().pick(stockItems(), 15);
        Map<Integer, Integer> smallest = new SmallestQuantityFirstStrategy().pick(stockItems(), 15);

        assertAll(
                () -> assertEquals(Map.of(2, 15), largest),
                () -> assertEquals(Map.of(1, 5, 3, 10), smallest)
        );
    }
}
