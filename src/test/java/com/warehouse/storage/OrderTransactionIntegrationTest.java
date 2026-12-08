package com.warehouse.storage;

import com.warehouse.domain.Customer;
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
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestInfo;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * KAN-101 for the order writes: real service + DAOs on a fresh SQLite file,
 * verified with SQL. C1 commit on success, C2 rollback on any exception (the
 * original exception reaches the caller), C3 auto-commit restored afterwards.
 *
 * An unknown product cannot be used for fault injection (the service rejects it
 * before the transaction starts), so a test-only trigger blocks the INSERT of the
 * line item for product 2. Product 1 is written first, so by the time the trigger
 * fires the header (create) or the status change and line item delete (cancel)
 * have already been executed on the connection.
 *
 * Given for every test: supplier 1, customer 1, products 1 and 2.
 */
@Tag("integration")
@Epic("Orders")
@Feature("Data consistency")
@Story("Order transaction")
@Issue("KAN-101")
@DisplayName("Order transaction (KAN-101, database)")
class OrderTransactionIntegrationTest {

    private static final String TRIGGER = "fail_line_item_write";
    private static final String TRIGGER_MESSAGE = "test: line item write blocked";

    /** Sales and purchase order behave the same; only service method and tables differ. */
    enum OrderKind {
        SALES("salesOrders", "salesOrderLineItems", "salesOrderId") {
            @Override int create(WarehouseService service, Map<Integer, Integer> lines) throws SQLException {
                return service.createSalesOrder(1, lines);
            }
            @Override void cancel(WarehouseService service, int orderId) throws SQLException {
                service.cancelSalesOrder(orderId);
            }
        },
        PURCHASE("purchaseOrders", "purchaseOrderLineItems", "purchaseOrderId") {
            @Override int create(WarehouseService service, Map<Integer, Integer> lines) throws SQLException {
                return service.createPurchaseOrder(1, lines);
            }
            @Override void cancel(WarehouseService service, int orderId) throws SQLException {
                service.cancelPurchaseOrder(orderId);
            }
        };

        final String headerTable;
        final String lineItemTable;
        final String idColumn;

        OrderKind(String headerTable, String lineItemTable, String idColumn) {
            this.headerTable = headerTable;
            this.lineItemTable = lineItemTable;
            this.idColumn = idColumn;
        }

        abstract int create(WarehouseService service, Map<Integer, Integer> lines) throws SQLException;

        abstract void cancel(WarehouseService service, int orderId) throws SQLException;
    }

    private TestDatabase db;
    private WarehouseService service;

    @BeforeEach
    void setUp(TestInfo info) throws Exception {
        db = TestDatabase.fresh("OrderTransactionIntegrationTest_" + info.getTestMethod().orElseThrow().getName()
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
        customerDao.insert(new Customer(1, "Acme", "acme@example.com"));
    }

    @AfterEach
    void tearDown() throws Exception {
        db.close();
    }

    /** Product 1 x 2, then product 2 x 5 (insertion order matters for the trigger). */
    private static Map<Integer, Integer> twoLines() {
        Map<Integer, Integer> lines = new LinkedHashMap<>();
        lines.put(1, 2);
        lines.put(2, 5);
        return lines;
    }

    /** Test-only fault injection: inserting a line item for product 2 fails. */
    private void blockLineItemForProduct2(OrderKind kind) throws SQLException {
        db.execute("CREATE TRIGGER " + TRIGGER + " BEFORE INSERT ON " + kind.lineItemTable
                + " WHEN NEW.productId = 2"
                + " BEGIN SELECT RAISE(ABORT, '" + TRIGGER_MESSAGE + "'); END");
    }

    private void unblock() throws SQLException {
        db.execute("DROP TRIGGER " + TRIGGER);
    }

    private void assertFailureFromTrigger(SQLException thrown) {
        assertTrue(thrown.getMessage().contains(TRIGGER_MESSAGE),
                "expected the trigger's exception, got: " + thrown.getMessage());
    }

    private int count(String sql, Object... params) throws SQLException {
        return db.queryInt(sql, params);
    }

    /** Second connection: only committed data is visible there. */
    private Connection otherConnection() throws SQLException {
        return new DatabaseManager(db.url).getConnection();
    }

    private static int intVia(Connection other, String sql, Object... params) throws SQLException {
        try (PreparedStatement ps = other.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                ps.setObject(i + 1, params[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                assertTrue(rs.next(), "no row for: " + sql);
                return rs.getInt(1);
            }
        }
    }

    private static String stringVia(Connection other, String sql, Object... params) throws SQLException {
        try (PreparedStatement ps = other.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                ps.setObject(i + 1, params[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                assertTrue(rs.next(), "no row for: " + sql);
                return rs.getString(1);
            }
        }
    }

    // ---- C2: rollback ----

    @ParameterizedTest(name = "{0} order")
    @EnumSource(OrderKind.class)
    @Severity(SeverityLevel.CRITICAL)
    @DisplayName("C2 - create: 2nd line item insert fails after header + 1st line item: no header, no line items, exception reaches caller")
    void failingCreateRollsBack(OrderKind kind) throws Exception {
        blockLineItemForProduct2(kind);

        SQLException thrown = assertThrows(SQLException.class, () -> kind.create(service, twoLines()));

        assertFailureFromTrigger(thrown);
        assertAll(
                () -> assertEquals(0, count("SELECT COUNT(*) FROM " + kind.headerTable), "orphan header"),
                () -> assertEquals(0, count("SELECT COUNT(*) FROM " + kind.lineItemTable), "partial line items")
        );
    }

    @ParameterizedTest(name = "{0} order")
    @EnumSource(OrderKind.class)
    @Severity(SeverityLevel.CRITICAL)
    @DisplayName("C2 - cancel: line item re-insert fails after status update + line item delete: still OPEN, original line items intact")
    void failingCancelRollsBack(OrderKind kind) throws Exception {
        int id = kind.create(service, twoLines());
        blockLineItemForProduct2(kind);

        SQLException thrown = assertThrows(SQLException.class, () -> kind.cancel(service, id));

        assertFailureFromTrigger(thrown);
        String lineQuantity = "SELECT quantity FROM " + kind.lineItemTable
                + " WHERE " + kind.idColumn + " = ? AND productId = ?";
        assertAll(
                () -> assertEquals("OPEN", db.queryString(
                        "SELECT orderStatus FROM " + kind.headerTable + " WHERE " + kind.idColumn + " = ?", id)),
                () -> assertEquals(2, count(
                        "SELECT COUNT(*) FROM " + kind.lineItemTable + " WHERE " + kind.idColumn + " = ?", id)),
                () -> assertEquals(2, count(lineQuantity, id, 1)),
                () -> assertEquals(5, count(lineQuantity, id, 2))
        );
    }

    // ---- C3: auto-commit restored, connection usable ----

    @ParameterizedTest(name = "{0} order")
    @EnumSource(OrderKind.class)
    @DisplayName("C3 - after a failed create auto-commit is on and the next create is committed (visible on a second connection)")
    void nextCreateCommittedAfterFailedCreate(OrderKind kind) throws Exception {
        blockLineItemForProduct2(kind);
        assertThrows(SQLException.class, () -> kind.create(service, twoLines()));
        assertTrue(db.connection.getAutoCommit(), "auto-commit not restored");
        unblock();

        int id = kind.create(service, twoLines());

        try (Connection other = otherConnection()) {
            assertAll(
                    () -> assertEquals(1, intVia(other, "SELECT COUNT(*) FROM " + kind.headerTable)),
                    () -> assertEquals(2, intVia(other,
                            "SELECT COUNT(*) FROM " + kind.lineItemTable + " WHERE " + kind.idColumn + " = ?", id))
            );
        }
    }

    @ParameterizedTest(name = "{0} order")
    @EnumSource(OrderKind.class)
    @DisplayName("C3 - after a failed cancel auto-commit is on and a retried cancel is committed (visible on a second connection)")
    void retriedCancelCommittedAfterFailedCancel(OrderKind kind) throws Exception {
        int id = kind.create(service, twoLines());
        blockLineItemForProduct2(kind);
        assertThrows(SQLException.class, () -> kind.cancel(service, id));
        assertTrue(db.connection.getAutoCommit(), "auto-commit not restored");
        unblock();

        kind.cancel(service, id);

        try (Connection other = otherConnection()) {
            assertEquals("CANCELLED", stringVia(other,
                    "SELECT orderStatus FROM " + kind.headerTable + " WHERE " + kind.idColumn + " = ?", id));
        }
    }

    // ---- C1: commit on success ----

    @ParameterizedTest(name = "{0} order")
    @EnumSource(OrderKind.class)
    @Severity(SeverityLevel.CRITICAL)
    @DisplayName("C1+C3 - successful create is committed (header OPEN + line items on a second connection), auto-commit on")
    void successfulCreateCommitted(OrderKind kind) throws Exception {
        int id = kind.create(service, twoLines());

        assertTrue(db.connection.getAutoCommit());
        String lineQuantity = "SELECT quantity FROM " + kind.lineItemTable
                + " WHERE " + kind.idColumn + " = ? AND productId = ?";
        try (Connection other = otherConnection()) {
            assertAll(
                    () -> assertEquals("OPEN", stringVia(other,
                            "SELECT orderStatus FROM " + kind.headerTable + " WHERE " + kind.idColumn + " = ?", id)),
                    () -> assertEquals(2, intVia(other, lineQuantity, id, 1)),
                    () -> assertEquals(5, intVia(other, lineQuantity, id, 2))
            );
        }
    }

    @ParameterizedTest(name = "{0} order")
    @EnumSource(OrderKind.class)
    @Severity(SeverityLevel.CRITICAL)
    @DisplayName("C1+C3 - successful cancel is committed (CANCELLED, line items kept, on a second connection), auto-commit on")
    void successfulCancelCommitted(OrderKind kind) throws Exception {
        int id = kind.create(service, twoLines());

        kind.cancel(service, id);

        assertTrue(db.connection.getAutoCommit());
        try (Connection other = otherConnection()) {
            assertAll(
                    () -> assertEquals("CANCELLED", stringVia(other,
                            "SELECT orderStatus FROM " + kind.headerTable + " WHERE " + kind.idColumn + " = ?", id)),
                    () -> assertEquals(2, intVia(other,
                            "SELECT COUNT(*) FROM " + kind.lineItemTable + " WHERE " + kind.idColumn + " = ?", id))
            );
        }
    }
}
