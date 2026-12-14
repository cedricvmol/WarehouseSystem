package com.warehouse.storage;

import com.warehouse.domain.Bin;
import com.warehouse.domain.Product;
import com.warehouse.domain.Supplier;
import com.warehouse.service.WarehouseService;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Issue;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInfo;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * KAN-96 receive purchase order end-to-end below the CLI: real service + DAOs on a
 * fresh SQLite file, every acceptance criterion verified with SQL on stockItems and
 * purchaseOrders.
 *
 * Given for every test: product 1 (Widget) lies in bin 1 with quantity 5, product 2
 * (Gadget) lies in bin 2 with quantity 7 and not in bin 1. Order {@code order} is OPEN
 * with Widget x 10 and Gadget x 4 (in that order).
 */
@Tag("integration")
@Epic("Orders")
@Feature("Purchase order")
@Story("Receive purchase order")
@Issue("KAN-96")
@DisplayName("Receive purchase order (KAN-96, database)")
class ReceivePurchaseOrderIntegrationTest {

    private TestDatabase db;
    private WarehouseService service;
    private int order;

    @BeforeEach
    void setUp(TestInfo info) throws Exception {
        db = TestDatabase.fresh("ReceivePurchaseOrderIntegrationTest_" + info.getTestMethod().orElseThrow().getName()
                + "_" + Math.abs(info.getDisplayName().hashCode()));
        SupplierDao supplierDao = new SupplierDao(db.connection);
        ProductDao productDao = new ProductDao(db.connection, supplierDao);
        BinDao binDao = new BinDao(db.connection);
        CustomerDao customerDao = new CustomerDao(db.connection);
        StockItemDao stockItemDao = new StockItemDao(db.connection, binDao, productDao);
        service = new WarehouseService(db.connection, productDao, binDao, customerDao, supplierDao, stockItemDao,
                new PurchaseOrderDao(db.connection, supplierDao, productDao),
                new SalesOrderDao(db.connection, productDao, customerDao));

        Supplier supplier = new Supplier(1, "Parts Inc", "parts@example.com");
        supplierDao.insert(supplier);
        productDao.insert(new Product(1, "Widget", 5, supplier));
        productDao.insert(new Product(2, "Gadget", 5, supplier));
        binDao.insert(new Bin(1, "A1"));
        binDao.insert(new Bin(2, "A2"));
        service.addStockItem(1, 1, 5);
        service.addStockItem(2, 2, 7);

        Map<Integer, Integer> lines = new LinkedHashMap<>();
        lines.put(1, 10);
        lines.put(2, 4);
        order = service.createPurchaseOrder(1, lines);
    }

    @AfterEach
    void tearDown() throws Exception {
        db.close();
    }

    private int quantity(int productId, int binId) throws Exception {
        return db.queryInt("SELECT quantity FROM stockItems WHERE productId = ? AND binId = ?", productId, binId);
    }

    private int rows(int productId, int binId) throws Exception {
        return db.queryInt("SELECT COUNT(*) FROM stockItems WHERE productId = ? AND binId = ?", productId, binId);
    }

    private String status(int orderId) throws Exception {
        return db.queryString("SELECT orderStatus FROM purchaseOrders WHERE purchaseOrderId = ?", orderId);
    }

    private void assertStockUnchanged() throws Exception {
        assertAll(
                () -> assertEquals(2, db.queryInt("SELECT COUNT(*) FROM stockItems")),
                () -> assertEquals(5, quantity(1, 1)),
                () -> assertEquals(7, quantity(2, 2)),
                () -> assertEquals(0, rows(2, 1))
        );
    }

    @Test
    @Severity(SeverityLevel.CRITICAL)
    @DisplayName("AC1 - receive Widget x 10 + Gadget x 4 into bin 1: Widget 5 -> 15, Gadget 0 -> 4, order COMPLETED")
    void receiveIntoBin() throws Exception {
        service.receivePurchaseOrder(order, 1);

        assertAll(
                () -> assertEquals(15, quantity(1, 1)),
                () -> assertEquals(4, quantity(2, 1)),
                () -> assertEquals(7, quantity(2, 2), "other bin must not change"),
                () -> assertEquals("COMPLETED", status(order)),
                () -> assertEquals(2, db.queryInt(
                        "SELECT COUNT(*) FROM purchaseOrderLineItems WHERE purchaseOrderId = ?", order),
                        "line items must survive the status update")
        );
    }

    @Test
    @Severity(SeverityLevel.CRITICAL)
    @DisplayName("AC2 - bin 1 holds Widget (5), receive Widget x 10: one row Widget/1 with 15")
    void existingRowSummed() throws Exception {
        int widgetOnly = service.createPurchaseOrder(1, Map.of(1, 10));

        service.receivePurchaseOrder(widgetOnly, 1);

        assertAll(
                () -> assertEquals(1, rows(1, 1)),
                () -> assertEquals(15, quantity(1, 1)),
                () -> assertEquals("COMPLETED", status(widgetOnly))
        );
    }

    @Test
    @Severity(SeverityLevel.CRITICAL)
    @DisplayName("AC3 - bin 1 does not hold Gadget, receive Gadget x 10: row Gadget/1 created with 10")
    void newRowCreated() throws Exception {
        int gadgetOnly = service.createPurchaseOrder(1, Map.of(2, 10));

        service.receivePurchaseOrder(gadgetOnly, 1);

        assertAll(
                () -> assertEquals(1, rows(2, 1)),
                () -> assertEquals(10, quantity(2, 1)),
                () -> assertEquals(7, quantity(2, 2)),
                () -> assertEquals("COMPLETED", status(gadgetOnly))
        );
    }

    @ParameterizedTest(name = "{0} order")
    @ValueSource(strings = {"CANCELLED", "COMPLETED"})
    @DisplayName("AC4 - order not OPEN: error, stock and status unchanged")
    void nonOpenOrderRejected(String orderStatus) throws Exception {
        db.execute("UPDATE purchaseOrders SET orderStatus = '" + orderStatus + "' WHERE purchaseOrderId = " + order);

        assertThrows(IllegalStateException.class, () -> service.receivePurchaseOrder(order, 1));

        assertStockUnchanged();
        assertEquals(orderStatus, status(order));
    }

    @Test
    @DisplayName("AC4 - cancelled via the service, then received: error, stock unchanged, still CANCELLED")
    void cancelledViaServiceRejected() throws Exception {
        service.cancelPurchaseOrder(order);

        assertThrows(IllegalStateException.class, () -> service.receivePurchaseOrder(order, 1));

        assertStockUnchanged();
        assertEquals("CANCELLED", status(order));
    }

    @Test
    @Severity(SeverityLevel.CRITICAL)
    @DisplayName("AC4 - receiving the same order twice: second time rejected, stock not doubled")
    void receiveTwiceRejected() throws Exception {
        service.receivePurchaseOrder(order, 1);

        assertThrows(IllegalStateException.class, () -> service.receivePurchaseOrder(order, 1));

        assertAll(
                () -> assertEquals(15, quantity(1, 1)),
                () -> assertEquals(4, quantity(2, 1)),
                () -> assertEquals("COMPLETED", status(order))
        );
    }

    @Test
    @DisplayName("AC5 - unknown order ID: error, stock unchanged, existing order still OPEN")
    void unknownOrderRejected() throws Exception {
        assertThrows(IllegalArgumentException.class, () -> service.receivePurchaseOrder(999, 1));

        assertStockUnchanged();
        assertEquals("OPEN", status(order));
    }

    @Test
    @DisplayName("AC6 - unknown bin ID: error, no stock row created, order stays OPEN")
    void unknownBinRejected() throws Exception {
        assertThrows(IllegalArgumentException.class, () -> service.receivePurchaseOrder(order, 999));

        assertStockUnchanged();
        assertEquals(0, db.queryInt("SELECT COUNT(*) FROM stockItems WHERE binId = 999"));
        assertEquals("OPEN", status(order));
    }

    /**
     * AC7 all-or-nothing. A test-only trigger makes one specific write fail after
     * earlier writes in the same receive have already been executed on the connection.
     */
    @Nested
    @Feature("Data consistency")
    @DisplayName("AC7 - all-or-nothing")
    class Rollback {

        private static final String TRIGGER = "fail_receive_write";

        private void assertFailureFromTrigger(SQLException thrown) {
            assertTrue(thrown.getMessage().contains("test: write blocked"),
                    "expected the trigger's exception, got: " + thrown.getMessage());
        }

        @Test
        @Severity(SeverityLevel.CRITICAL)
        @DisplayName("AC7 - Gadget insert (2nd line) fails after Widget was updated to 15: Widget back to 5, order OPEN")
        void secondLineFailsRollsBackFirstLine() throws Exception {
            db.execute("CREATE TRIGGER " + TRIGGER + " BEFORE INSERT ON stockItems WHEN NEW.productId = 2"
                    + " BEGIN SELECT RAISE(ABORT, 'test: write blocked'); END");

            SQLException thrown = assertThrows(SQLException.class, () -> service.receivePurchaseOrder(order, 1));

            assertFailureFromTrigger(thrown);
            assertStockUnchanged();
            assertEquals("OPEN", status(order));
        }

        @Test
        @Severity(SeverityLevel.CRITICAL)
        @DisplayName("AC7 - order status update (last step) fails after both stock writes: stock unchanged, order OPEN")
        void orderUpdateFailsRollsBackStock() throws Exception {
            db.execute("CREATE TRIGGER " + TRIGGER + " BEFORE UPDATE ON purchaseOrders"
                    + " BEGIN SELECT RAISE(ABORT, 'test: write blocked'); END");

            SQLException thrown = assertThrows(SQLException.class, () -> service.receivePurchaseOrder(order, 1));

            assertFailureFromTrigger(thrown);
            assertStockUnchanged();
            assertEquals("OPEN", status(order));
            assertEquals(2, db.queryInt("SELECT COUNT(*) FROM purchaseOrderLineItems WHERE purchaseOrderId = ?", order));
        }

        @Test
        @DisplayName("AC7 - after a rolled-back receive auto-commit is on and a retry is committed")
        void retryAfterRollbackCommitted() throws Exception {
            db.execute("CREATE TRIGGER " + TRIGGER + " BEFORE INSERT ON stockItems WHEN NEW.productId = 2"
                    + " BEGIN SELECT RAISE(ABORT, 'test: write blocked'); END");
            assertThrows(SQLException.class, () -> service.receivePurchaseOrder(order, 1));
            assertTrue(db.connection.getAutoCommit());
            db.execute("DROP TRIGGER " + TRIGGER);

            service.receivePurchaseOrder(order, 1);

            // Read through a second connection: only committed data is visible there.
            try (Connection other = new DatabaseManager(db.url).getConnection()) {
                assertAll(
                        () -> assertEquals("15", queryVia(other,
                                "SELECT quantity FROM stockItems WHERE productId = 1 AND binId = 1")),
                        () -> assertEquals("4", queryVia(other,
                                "SELECT quantity FROM stockItems WHERE productId = 2 AND binId = 1")),
                        () -> assertEquals("COMPLETED", queryVia(other,
                                "SELECT orderStatus FROM purchaseOrders WHERE purchaseOrderId = " + order))
                );
            }
        }

        private String queryVia(Connection other, String sql) throws SQLException {
            try (PreparedStatement ps = other.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                assertTrue(rs.next(), "no row for: " + sql);
                return rs.getString(1);
            }
        }
    }
}
