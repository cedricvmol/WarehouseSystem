package com.warehouse.storage;

import com.warehouse.domain.Customer;
import com.warehouse.domain.OrderStatus;
import com.warehouse.domain.Product;
import com.warehouse.domain.PurchaseOrder;
import com.warehouse.domain.PurchaseOrderLineItem;
import com.warehouse.domain.SalesOrder;
import com.warehouse.domain.SalesOrderLineItem;
import com.warehouse.domain.Supplier;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Issue;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInfo;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Contract of the order DAOs since KAN-101: they do <b>not</b> manage transactions
 * themselves, they join the caller's transaction. The service starts the
 * transaction, commits or rolls back (see storage/OrderTransactionIntegrationTest);
 * that replaces the DAO-level atomicity of KAN-92 (insert) and KAN-93 (update/delete).
 *
 * Proven here: with auto-commit off, a rollback by the caller undoes every write
 * of insert/update/delete, and the DAO calls leave the connection's auto-commit
 * state as they found it. Plus the valid update/delete results.
 *
 * Not tested on purpose: a DAO call on an auto-commit connection is no longer
 * atomic (accepted by the student; no service method uses delete()).
 */
@Tag("integration")
@Epic("Orders")
@Feature("Data consistency")
@Issue("KAN-101")
@DisplayName("Order DAOs join the caller's transaction")
class OrderDaoTransactionTest {

    private TestDatabase db;
    private SalesOrderDao salesOrderDao;
    private PurchaseOrderDao purchaseOrderDao;

    private final Supplier supplier = new Supplier(1, "Parts Inc", "parts@example.com");
    private final Product product = new Product(1, "Widget", 5, supplier);
    private final Customer customer = new Customer(1, "Acme", "acme@example.com");

    @BeforeEach
    void setUp(TestInfo info) throws Exception {
        String testClass = info.getTestClass().orElseThrow().getSimpleName();
        String testMethod = info.getTestMethod().orElseThrow().getName();
        db = TestDatabase.fresh("OrderDaoTransactionTest_" + testClass + "_" + testMethod
                + "_" + Math.abs(info.getDisplayName().hashCode()));
        SupplierDao supplierDao = new SupplierDao(db.connection);
        ProductDao productDao = new ProductDao(db.connection, supplierDao);
        CustomerDao customerDao = new CustomerDao(db.connection);
        salesOrderDao = new SalesOrderDao(db.connection, productDao, customerDao);
        purchaseOrderDao = new PurchaseOrderDao(db.connection, supplierDao, productDao);

        supplierDao.insert(supplier);
        productDao.insert(product);
        customerDao.insert(customer);
    }

    @AfterEach
    void tearDown() throws Exception {
        db.close();
    }

    /** Stores (committed, auto-commit on) an OPEN sales order with one line item: product x 2. */
    private int existingSalesOrder() throws SQLException {
        return salesOrderDao.insert(new SalesOrder(customer, List.of(new SalesOrderLineItem(product, 2))));
    }

    /** Stores (committed, auto-commit on) an OPEN purchase order with one line item: product x 2. */
    private int existingPurchaseOrder() throws SQLException {
        return purchaseOrderDao.insert(new PurchaseOrder(supplier, List.of(new PurchaseOrderLineItem(product, 2))));
    }

    private SalesOrder cancelledSalesOrder(int id, int quantity) {
        return new SalesOrder(id, customer, LocalDateTime.now(), OrderStatus.CANCELLED,
                List.of(new SalesOrderLineItem(product, quantity)));
    }

    private PurchaseOrder cancelledPurchaseOrder(int id, int quantity) {
        return new PurchaseOrder(id, supplier, LocalDateTime.now(), OrderStatus.CANCELLED,
                List.of(new PurchaseOrderLineItem(product, quantity)));
    }

    @Nested
    @DisplayName("rollback by the caller undoes the DAO write")
    class CallerRollback {

        // Each test switches auto-commit off itself, after its committed setup.

        @Test
        @DisplayName("sales order insert: header and line item written inside the transaction, gone after rollback")
        void salesOrderInsert() throws Exception {
            db.connection.setAutoCommit(false);

            salesOrderDao.insert(new SalesOrder(customer, List.of(new SalesOrderLineItem(product, 2))));
            assertEquals(1, db.queryInt("SELECT COUNT(*) FROM salesOrders"), "DAO did not write");
            db.connection.rollback();

            assertAll(
                    () -> assertEquals(0, db.queryInt("SELECT COUNT(*) FROM salesOrders")),
                    () -> assertEquals(0, db.queryInt("SELECT COUNT(*) FROM salesOrderLineItems")));
        }

        @Test
        @DisplayName("purchase order insert: header and line item written inside the transaction, gone after rollback")
        void purchaseOrderInsert() throws Exception {
            db.connection.setAutoCommit(false);

            purchaseOrderDao.insert(new PurchaseOrder(supplier, List.of(new PurchaseOrderLineItem(product, 2))));
            assertEquals(1, db.queryInt("SELECT COUNT(*) FROM purchaseOrders"), "DAO did not write");
            db.connection.rollback();

            assertAll(
                    () -> assertEquals(0, db.queryInt("SELECT COUNT(*) FROM purchaseOrders")),
                    () -> assertEquals(0, db.queryInt("SELECT COUNT(*) FROM purchaseOrderLineItems")));
        }

        @Test
        @DisplayName("sales order update: after rollback header is OPEN again and the line item has its old quantity")
        void salesOrderUpdate() throws Exception {
            int id = existingSalesOrder();
            db.connection.setAutoCommit(false);

            salesOrderDao.update(cancelledSalesOrder(id, 7));
            assertEquals("CANCELLED", db.queryString("SELECT orderStatus FROM salesOrders WHERE salesOrderId = ?", id),
                    "DAO did not write");
            db.connection.rollback();

            assertAll(
                    () -> assertEquals("OPEN", db.queryString("SELECT orderStatus FROM salesOrders WHERE salesOrderId = ?", id)),
                    () -> assertEquals(1, db.queryInt("SELECT COUNT(*) FROM salesOrderLineItems WHERE salesOrderId = ?", id)),
                    () -> assertEquals(2, db.queryInt("SELECT quantity FROM salesOrderLineItems WHERE salesOrderId = ?", id)));
        }

        @Test
        @DisplayName("purchase order update: after rollback header is OPEN again and the line item has its old quantity")
        void purchaseOrderUpdate() throws Exception {
            int id = existingPurchaseOrder();
            db.connection.setAutoCommit(false);

            purchaseOrderDao.update(cancelledPurchaseOrder(id, 7));
            assertEquals("CANCELLED", db.queryString("SELECT orderStatus FROM purchaseOrders WHERE purchaseOrderId = ?", id),
                    "DAO did not write");
            db.connection.rollback();

            assertAll(
                    () -> assertEquals("OPEN", db.queryString("SELECT orderStatus FROM purchaseOrders WHERE purchaseOrderId = ?", id)),
                    () -> assertEquals(1, db.queryInt("SELECT COUNT(*) FROM purchaseOrderLineItems WHERE purchaseOrderId = ?", id)),
                    () -> assertEquals(2, db.queryInt("SELECT quantity FROM purchaseOrderLineItems WHERE purchaseOrderId = ?", id)));
        }

        @Test
        @DisplayName("sales order delete: after rollback header and line item are back")
        void salesOrderDelete() throws Exception {
            int id = existingSalesOrder();
            db.connection.setAutoCommit(false);

            salesOrderDao.delete(id);
            assertEquals(0, db.queryInt("SELECT COUNT(*) FROM salesOrders"), "DAO did not write");
            db.connection.rollback();

            assertAll(
                    () -> assertEquals(1, db.queryInt("SELECT COUNT(*) FROM salesOrders WHERE salesOrderId = ?", id)),
                    () -> assertEquals(1, db.queryInt("SELECT COUNT(*) FROM salesOrderLineItems WHERE salesOrderId = ?", id)));
        }

        @Test
        @DisplayName("purchase order delete: after rollback header and line item are back")
        void purchaseOrderDelete() throws Exception {
            int id = existingPurchaseOrder();
            db.connection.setAutoCommit(false);

            purchaseOrderDao.delete(id);
            assertEquals(0, db.queryInt("SELECT COUNT(*) FROM purchaseOrders"), "DAO did not write");
            db.connection.rollback();

            assertAll(
                    () -> assertEquals(1, db.queryInt("SELECT COUNT(*) FROM purchaseOrders WHERE purchaseOrderId = ?", id)),
                    () -> assertEquals(1, db.queryInt("SELECT COUNT(*) FROM purchaseOrderLineItems WHERE purchaseOrderId = ?", id)));
        }
    }

    @Nested
    @DisplayName("DAO calls leave the connection's auto-commit state alone")
    class AutoCommitUntouched {

        @ParameterizedTest(name = "auto-commit {0}")
        @ValueSource(booleans = {true, false})
        @DisplayName("sales order: insert, update and delete keep auto-commit as it was")
        void salesOrderDao(boolean autoCommit) throws Exception {
            db.connection.setAutoCommit(autoCommit);

            int id = existingSalesOrder();
            assertEquals(autoCommit, db.connection.getAutoCommit(), "changed by insert");
            salesOrderDao.update(cancelledSalesOrder(id, 3));
            assertEquals(autoCommit, db.connection.getAutoCommit(), "changed by update");
            salesOrderDao.delete(id);
            assertEquals(autoCommit, db.connection.getAutoCommit(), "changed by delete");
        }

        @ParameterizedTest(name = "auto-commit {0}")
        @ValueSource(booleans = {true, false})
        @DisplayName("purchase order: insert, update and delete keep auto-commit as it was")
        void purchaseOrderDao(boolean autoCommit) throws Exception {
            db.connection.setAutoCommit(autoCommit);

            int id = existingPurchaseOrder();
            assertEquals(autoCommit, db.connection.getAutoCommit(), "changed by insert");
            purchaseOrderDao.update(cancelledPurchaseOrder(id, 3));
            assertEquals(autoCommit, db.connection.getAutoCommit(), "changed by update");
            purchaseOrderDao.delete(id);
            assertEquals(autoCommit, db.connection.getAutoCommit(), "changed by delete");
        }
    }

    @Nested
    @DisplayName("valid writes (auto-commit on)")
    class ValidWrites {

        @Test
        @DisplayName("sales order: valid update stores header and line items")
        void salesOrderValidUpdate() throws Exception {
            int id = existingSalesOrder();

            salesOrderDao.update(cancelledSalesOrder(id, 7));

            assertAll(
                    () -> assertEquals("CANCELLED", db.queryString("SELECT orderStatus FROM salesOrders WHERE salesOrderId = ?", id)),
                    () -> assertEquals(1, db.queryInt("SELECT COUNT(*) FROM salesOrderLineItems WHERE salesOrderId = ?", id)),
                    () -> assertEquals(7, db.queryInt("SELECT quantity FROM salesOrderLineItems WHERE salesOrderId = ?", id)));
        }

        @Test
        @DisplayName("purchase order: valid update stores header and line items")
        void purchaseOrderValidUpdate() throws Exception {
            int id = existingPurchaseOrder();

            purchaseOrderDao.update(cancelledPurchaseOrder(id, 7));

            assertAll(
                    () -> assertEquals("CANCELLED", db.queryString("SELECT orderStatus FROM purchaseOrders WHERE purchaseOrderId = ?", id)),
                    () -> assertEquals(1, db.queryInt("SELECT COUNT(*) FROM purchaseOrderLineItems WHERE purchaseOrderId = ?", id)),
                    () -> assertEquals(7, db.queryInt("SELECT quantity FROM purchaseOrderLineItems WHERE purchaseOrderId = ?", id)));
        }

        @Test
        @DisplayName("sales order: valid delete removes header and line items")
        void salesOrderValidDelete() throws Exception {
            int id = existingSalesOrder();

            salesOrderDao.delete(id);

            assertAll(
                    () -> assertEquals(0, db.queryInt("SELECT COUNT(*) FROM salesOrders")),
                    () -> assertEquals(0, db.queryInt("SELECT COUNT(*) FROM salesOrderLineItems")));
        }

        @Test
        @DisplayName("purchase order: valid delete removes header and line items")
        void purchaseOrderValidDelete() throws Exception {
            int id = existingPurchaseOrder();

            purchaseOrderDao.delete(id);

            assertAll(
                    () -> assertEquals(0, db.queryInt("SELECT COUNT(*) FROM purchaseOrders")),
                    () -> assertEquals(0, db.queryInt("SELECT COUNT(*) FROM purchaseOrderLineItems")));
        }
    }
}
