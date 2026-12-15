package com.warehouse.service;

import com.warehouse.domain.*;
import com.warehouse.storage.*;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Issue;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link WarehouseService} with mocked DAOs: no database involved.
 * Master data DAOs (product, bin, supplier, customer) return Optional.empty()
 * when nothing is found (KAN-103); the order DAOs still throw
 * IllegalArgumentException. The mocks reproduce that to test how the service reacts.
 */
@Tag("unit")
@Epic("Warehouse service")
@ExtendWith(MockitoExtension.class)
@DisplayName("WarehouseService")
class WarehouseServiceTest {

    @Mock private Connection connection;
    @Mock private ProductDao productDao;
    @Mock private BinDao binDao;
    @Mock private CustomerDao customerDao;
    @Mock private SupplierDao supplierDao;
    @Mock private StockItemDao stockItemDao;
    @Mock private PurchaseOrderDao purchaseOrderDao;
    @Mock private SalesOrderDao salesOrderDao;
    @Mock private PickingStrategy pickingStrategy;

    private WarehouseService service;

    private final Supplier supplier = new Supplier(7, "Parts Inc", "parts@example.com");
    private final Customer customer = new Customer(8, "Acme", "acme@example.com");
    private final Product widget = new Product(1, "Widget", 5, supplier);
    private final Product gadget = new Product(2, "Gadget", 10, supplier);
    private final Bin binA1 = new Bin(1, "A1");

    @BeforeEach
    void setUp() {
        service = new WarehouseService(connection, productDao, binDao, customerDao, supplierDao,
                stockItemDao, purchaseOrderDao, salesOrderDao, pickingStrategy);
    }

    @Nested
    @Feature("Master data")
    @DisplayName("Master data")
    class MasterData {

        @Test
        @Story("Add product")
        @Severity(SeverityLevel.CRITICAL)
        @DisplayName("Add product with existing supplier stores it with that supplier")
        void addProductWithExistingSupplier() throws Exception {
            when(supplierDao.findById(7)).thenReturn(Optional.of(supplier));

            service.addProduct(1, "Widget", 5, 7);

            ArgumentCaptor<Product> stored = ArgumentCaptor.forClass(Product.class);
            verify(productDao).insert(stored.capture());
            assertAll(
                    () -> assertEquals(1, stored.getValue().getProductId()),
                    () -> assertEquals("Widget", stored.getValue().getName()),
                    () -> assertEquals(5, stored.getValue().getThreshold()),
                    () -> assertSame(supplier, stored.getValue().getSupplier())
            );
        }

        @Test
        @Story("Add product")
        @Severity(SeverityLevel.CRITICAL)
        @DisplayName("Add product with unknown supplier is rejected and nothing is stored")
        void addProductWithUnknownSupplier() throws Exception {
            when(supplierDao.findById(99)).thenReturn(Optional.empty());

            assertThrows(IllegalArgumentException.class, () -> service.addProduct(1, "Widget", 5, 99));
            verify(productDao, never()).insert(any());
        }

        @Test
        @Story("Add bin")
        @DisplayName("Add bin stores id and location code")
        void addBin() throws Exception {
            service.addBin(3, "B2");

            ArgumentCaptor<Bin> stored = ArgumentCaptor.forClass(Bin.class);
            verify(binDao).insert(stored.capture());
            assertAll(
                    () -> assertEquals(3, stored.getValue().getBinId()),
                    () -> assertEquals("B2", stored.getValue().getLocationCode())
            );
        }

        @Test
        @Story("Add customer")
        @DisplayName("Add customer stores id, name and e-mail")
        void addCustomer() throws Exception {
            service.addCustomer(8, "Acme", "acme@example.com");

            ArgumentCaptor<Customer> stored = ArgumentCaptor.forClass(Customer.class);
            verify(customerDao).insert(stored.capture());
            assertAll(
                    () -> assertEquals(8, stored.getValue().getCustomerId()),
                    () -> assertEquals("Acme", stored.getValue().getName()),
                    () -> assertEquals("acme@example.com", stored.getValue().getEmail())
            );
        }

        @Test
        @Story("Add supplier")
        @DisplayName("Add supplier stores id, name and e-mail")
        void addSupplier() throws Exception {
            service.addSupplier(7, "Parts Inc", "parts@example.com");

            ArgumentCaptor<Supplier> stored = ArgumentCaptor.forClass(Supplier.class);
            verify(supplierDao).insert(stored.capture());
            assertAll(
                    () -> assertEquals(7, stored.getValue().getSupplierId()),
                    () -> assertEquals("Parts Inc", stored.getValue().getName()),
                    () -> assertEquals("parts@example.com", stored.getValue().getEmail())
            );
        }
    }

    @Nested
    @Feature("Master data")
    @Issue("KAN-103")
    @DisplayName("KAN-103 - duplicate ID is rejected")
    class DuplicateId {

        @Test
        @Story("Add product")
        @Severity(SeverityLevel.CRITICAL)
        @DisplayName("Add product with existing ID is rejected with a clear message, nothing stored")
        void addProductWithExistingId() throws Exception {
            when(productDao.findById(1)).thenReturn(Optional.of(widget));

            IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                    () -> service.addProduct(1, "Other", 3, 7));
            assertEquals("A product with id 1 already exists.", e.getMessage());
            verify(productDao, never()).insert(any());
        }

        @Test
        @Story("Add supplier")
        @Severity(SeverityLevel.CRITICAL)
        @DisplayName("Add supplier with existing ID is rejected with a clear message, nothing stored")
        void addSupplierWithExistingId() throws Exception {
            when(supplierDao.findById(7)).thenReturn(Optional.of(supplier));

            IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                    () -> service.addSupplier(7, "Other", "other@example.com"));
            assertEquals("A supplier with id 7 already exists.", e.getMessage());
            verify(supplierDao, never()).insert(any());
        }

        @Test
        @Story("Add customer")
        @Severity(SeverityLevel.CRITICAL)
        @DisplayName("Add customer with existing ID is rejected with a clear message, nothing stored")
        void addCustomerWithExistingId() throws Exception {
            when(customerDao.findById(8)).thenReturn(Optional.of(customer));

            IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                    () -> service.addCustomer(8, "Other", "other@example.com"));
            assertEquals("A customer with id 8 already exists.", e.getMessage());
            verify(customerDao, never()).insert(any());
        }

        @Test
        @Story("Add bin")
        @Severity(SeverityLevel.CRITICAL)
        @DisplayName("Add bin with existing ID is rejected with a clear message, nothing stored")
        void addBinWithExistingId() throws Exception {
            when(binDao.findById(1)).thenReturn(Optional.of(binA1));

            IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                    () -> service.addBin(1, "A-02-02"));
            assertEquals("A bin with id 1 already exists.", e.getMessage());
            verify(binDao, never()).insert(any());
        }
    }

    @Nested
    @Feature("Master data")
    @DisplayName("List master data (KAN-95)")
    class ListMasterData {

        @Test
        @Story("List products")
        @DisplayName("List products returns every product from the DAO")
        void listProducts() throws Exception {
            when(productDao.findAll()).thenReturn(List.of(widget, gadget));

            assertEquals(List.of(widget, gadget), service.giveListAllProducts());
        }

        @Test
        @Story("List suppliers")
        @DisplayName("List suppliers returns every supplier from the DAO")
        void listSuppliers() throws Exception {
            when(supplierDao.findAll()).thenReturn(List.of(supplier));

            assertEquals(List.of(supplier), service.giveListAllSuppliers());
        }

        @Test
        @Story("List customers")
        @DisplayName("List customers returns every customer from the DAO")
        void listCustomers() throws Exception {
            when(customerDao.findAll()).thenReturn(List.of(customer));

            assertEquals(List.of(customer), service.giveListAllCustomers());
        }

        @Test
        @Story("List bins")
        @DisplayName("List bins returns every bin from the DAO")
        void listBins() throws Exception {
            when(binDao.findAll()).thenReturn(List.of(binA1));

            assertEquals(List.of(binA1), service.giveListAllBins());
        }

        @Test
        @Story("List products")
        @DisplayName("Empty table gives an empty list, not null")
        void emptyListIsNotNull() throws Exception {
            when(productDao.findAll()).thenReturn(List.of());

            assertEquals(List.of(), service.giveListAllProducts());
        }
    }

    @Nested
    @Feature("Stock")
    @DisplayName("Stock")
    class Stock {

        @Test
        @Story("Add stock")
        @Severity(SeverityLevel.CRITICAL)
        @DisplayName("Add stock for existing product and bin stores it")
        void addStockItem() throws Exception {
            when(productDao.findById(1)).thenReturn(Optional.of(widget));
            when(binDao.findById(1)).thenReturn(Optional.of(binA1));

            service.addStockItem(1, 1, 20);

            ArgumentCaptor<StockItem> stored = ArgumentCaptor.forClass(StockItem.class);
            verify(stockItemDao).insert(stored.capture());
            assertAll(
                    () -> assertSame(widget, stored.getValue().getProduct()),
                    () -> assertSame(binA1, stored.getValue().getBin()),
                    () -> assertEquals(20, stored.getValue().getQuantity())
            );
        }

        @Test
        @Story("Add stock")
        @DisplayName("Add stock for unknown product is rejected and nothing is stored")
        void addStockItemUnknownProduct() throws Exception {
            when(productDao.findById(99)).thenReturn(Optional.empty());

            assertThrows(IllegalArgumentException.class, () -> service.addStockItem(99, 1, 20));
            verify(stockItemDao, never()).insert(any());
        }

        @Test
        @Story("Add stock")
        @DisplayName("Add stock for unknown bin is rejected and nothing is stored")
        void addStockItemUnknownBin() throws Exception {
            when(productDao.findById(1)).thenReturn(Optional.of(widget));
            when(binDao.findById(99)).thenReturn(Optional.empty());

            assertThrows(IllegalArgumentException.class, () -> service.addStockItem(1, 99, 20));
            verify(stockItemDao, never()).insert(any());
        }

        @Test
        @Story("Check stock level")
        @Severity(SeverityLevel.CRITICAL)
        @DisplayName("Stock level is the sum over all bins")
        void stockLevelSumsAllBins() throws Exception {
            when(productDao.findById(1)).thenReturn(Optional.of(widget));
            when(stockItemDao.findByProduct(1)).thenReturn(List.of(
                    new StockItem(widget, new Bin(1, "A1"), 3),
                    new StockItem(widget, new Bin(2, "A2"), 4),
                    new StockItem(widget, new Bin(3, "A3"), 5)));

            assertEquals(12, service.checkStockLevel(1));
        }

        @Test
        @Story("Check stock level")
        @DisplayName("Product without stock has stock level 0")
        void stockLevelWithoutStockIsZero() throws Exception {
            when(productDao.findById(1)).thenReturn(Optional.of(widget));
            when(stockItemDao.findByProduct(1)).thenReturn(List.of());

            assertEquals(0, service.checkStockLevel(1));
        }

        @Test
        @Story("Check stock level")
        @DisplayName("Stock level of unknown product is rejected before stock is queried")
        void stockLevelUnknownProduct() throws Exception {
            when(productDao.findById(99)).thenReturn(Optional.empty());

            assertThrows(IllegalArgumentException.class, () -> service.checkStockLevel(99));
            verify(stockItemDao, never()).findByProduct(anyInt());
        }
    }

    /**
     * KAN-99: the new quantity replaces the old one (stock count), it is not a delta.
     * Quantity 0 removes the stock row.
     */
    @Nested
    @Feature("Stock")
    @Story("Adjust stock")
    @DisplayName("Adjust stock (KAN-99)")
    class AdjustStock {

        private final StockItem widgetInA1 = new StockItem(widget, binA1, 10);

        @ParameterizedTest(name = "10 -> {0}")
        @ValueSource(ints = {8, 15, 1})
        @Severity(SeverityLevel.CRITICAL)
        @DisplayName("AC1/AC2 - new quantity replaces the old one for the same product and bin")
        void newQuantityReplacesOld(int newQuantity) throws Exception {
            when(stockItemDao.findByProductAndBin(1, 1)).thenReturn(Optional.of(widgetInA1));

            service.adjustStock(1, 1, newQuantity);

            ArgumentCaptor<StockItem> updated = ArgumentCaptor.forClass(StockItem.class);
            verify(stockItemDao).update(updated.capture());
            verify(stockItemDao, never()).delete(anyInt(), anyInt());
            assertAll(
                    () -> assertSame(widget, updated.getValue().getProduct()),
                    () -> assertSame(binA1, updated.getValue().getBin()),
                    () -> assertEquals(newQuantity, updated.getValue().getQuantity())
            );
        }

        @Test
        @Severity(SeverityLevel.CRITICAL)
        @DisplayName("AC3 - quantity 0 removes the stock row, no update")
        void zeroRemovesRow() throws Exception {
            when(stockItemDao.findByProductAndBin(1, 1)).thenReturn(Optional.of(widgetInA1));

            service.adjustStock(1, 1, 0);

            verify(stockItemDao).delete(1, 1);
            verify(stockItemDao, never()).update(any());
        }

        @ParameterizedTest(name = "new quantity {0}")
        @ValueSource(ints = {-1, -10})
        @DisplayName("AC4 - negative quantity is rejected and nothing changes")
        void negativeRejected(int newQuantity) throws Exception {
            when(stockItemDao.findByProductAndBin(1, 1)).thenReturn(Optional.of(widgetInA1));

            assertThrows(IllegalArgumentException.class, () -> service.adjustStock(1, 1, newQuantity));
            verify(stockItemDao, never()).update(any());
            verify(stockItemDao, never()).delete(anyInt(), anyInt());
        }

        @Test
        @DisplayName("AC5/AC6 - no stock row for product/bin is rejected and nothing changes")
        void noStockRowRejected() throws Exception {
            when(stockItemDao.findByProductAndBin(1, 2)).thenReturn(Optional.empty());

            assertThrows(IllegalArgumentException.class, () -> service.adjustStock(1, 2, 5));
            verify(stockItemDao, never()).update(any());
            verify(stockItemDao, never()).delete(anyInt(), anyInt());
            verify(stockItemDao, never()).insert(any());
        }
    }

    /**
     * KAN-98: move a quantity of a product from bin A1 (id 1) to bin A2 (id 2).
     * Here: which writes the service sends to the DAO.
     */
    @Nested
    @Feature("Stock")
    @Story("Transfer stock")
    @DisplayName("Transfer stock (KAN-98)")
    class TransferStock {

        private final Bin binA2 = new Bin(2, "A2");
        private final StockItem widgetInA1 = new StockItem(widget, binA1, 10);
        private final StockItem widgetInA2 = new StockItem(widget, binA2, 2);

        private void givenSource() throws Exception {
            when(stockItemDao.findByProductAndBin(1, 1)).thenReturn(Optional.of(widgetInA1));
        }

        private void givenTarget(Optional<StockItem> targetRow) throws Exception {
            when(binDao.findById(2)).thenReturn(Optional.of(binA2));
            when(stockItemDao.findByProductAndBin(1, 2)).thenReturn(targetRow);
        }

        private void assertNoWrites() throws Exception {
            verify(stockItemDao, never()).update(any());
            verify(stockItemDao, never()).insert(any());
            verify(stockItemDao, never()).delete(anyInt(), anyInt());
        }

        private void assertRow(StockItem row, Bin expectedBin, int expectedQuantity) {
            assertAll(
                    () -> assertSame(widget, row.getProduct()),
                    () -> assertEquals(expectedBin.getBinId(), row.getBin().getBinId()),
                    () -> assertEquals(expectedQuantity, row.getQuantity())
            );
        }

        @Test
        @Severity(SeverityLevel.CRITICAL)
        @DisplayName("AC1 - A1=10, A2=2, move 4: both rows updated to 6, nothing inserted or deleted")
        void bothBinsHoldProduct() throws Exception {
            givenSource();
            givenTarget(Optional.of(widgetInA2));

            service.transferStock(1, 1, 2, 4);

            ArgumentCaptor<StockItem> updated = ArgumentCaptor.forClass(StockItem.class);
            verify(stockItemDao, times(2)).update(updated.capture());
            verify(stockItemDao, never()).insert(any());
            verify(stockItemDao, never()).delete(anyInt(), anyInt());
            assertRow(updated.getAllValues().get(0), binA1, 6);
            assertRow(updated.getAllValues().get(1), binA2, 6);
        }

        @Test
        @Severity(SeverityLevel.CRITICAL)
        @DisplayName("AC2 - target bin does not hold the product: source updated, new row inserted in target")
        void targetEmptyInsertsRow() throws Exception {
            givenSource();
            givenTarget(Optional.empty());

            service.transferStock(1, 1, 2, 4);

            ArgumentCaptor<StockItem> updated = ArgumentCaptor.forClass(StockItem.class);
            ArgumentCaptor<StockItem> inserted = ArgumentCaptor.forClass(StockItem.class);
            verify(stockItemDao).update(updated.capture());
            verify(stockItemDao).insert(inserted.capture());
            verify(stockItemDao, never()).delete(anyInt(), anyInt());
            assertRow(updated.getValue(), binA1, 6);
            assertRow(inserted.getValue(), binA2, 4);
        }

        @Test
        @Severity(SeverityLevel.CRITICAL)
        @DisplayName("AC3 - move all 10: source row deleted, target updated to 12")
        void moveAllDeletesSource() throws Exception {
            givenSource();
            givenTarget(Optional.of(widgetInA2));

            service.transferStock(1, 1, 2, 10);

            ArgumentCaptor<StockItem> updated = ArgumentCaptor.forClass(StockItem.class);
            verify(stockItemDao).delete(1, 1);
            verify(stockItemDao).update(updated.capture());
            verify(stockItemDao, never()).insert(any());
            assertRow(updated.getValue(), binA2, 12);
        }

        @Test
        @DisplayName("AC2+AC3 - move all 10 to a bin without the product: source deleted, target inserted with 10")
        void moveAllToEmptyBin() throws Exception {
            givenSource();
            givenTarget(Optional.empty());

            service.transferStock(1, 1, 2, 10);

            ArgumentCaptor<StockItem> inserted = ArgumentCaptor.forClass(StockItem.class);
            verify(stockItemDao).delete(1, 1);
            verify(stockItemDao).insert(inserted.capture());
            verify(stockItemDao, never()).update(any());
            assertRow(inserted.getValue(), binA2, 10);
        }

        @Test
        @DisplayName("AC5 - move 11 while A1 holds 10: rejected, nothing written")
        void moreThanAvailableRejected() throws Exception {
            givenSource();

            assertThrows(IllegalArgumentException.class, () -> service.transferStock(1, 1, 2, 11));
            assertNoWrites();
        }

        @ParameterizedTest(name = "quantity {0}")
        @ValueSource(ints = {0, -1})
        @DisplayName("AC6 - quantity 0 or less: rejected, nothing written")
        void nonPositiveQuantityRejected(int quantity) throws Exception {
            assertThrows(IllegalArgumentException.class, () -> service.transferStock(1, 1, 2, quantity));
            assertNoWrites();
        }

        @Test
        @DisplayName("AC7 - source and target are the same bin: rejected, nothing written")
        void sameBinRejected() throws Exception {
            assertThrows(IllegalArgumentException.class, () -> service.transferStock(1, 1, 1, 4));
            assertNoWrites();
        }

        @Test
        @DisplayName("AC8 - product not in source bin (or unknown product/source bin): rejected, nothing written")
        void noSourceRowRejected() throws Exception {
            when(stockItemDao.findByProductAndBin(1, 1)).thenReturn(Optional.empty());

            assertThrows(IllegalArgumentException.class, () -> service.transferStock(1, 1, 2, 4));
            assertNoWrites();
        }

        @Test
        @DisplayName("AC8 - target bin does not exist: rejected, nothing written")
        void unknownTargetBinRejected() throws Exception {
            givenSource();
            when(binDao.findById(99)).thenReturn(Optional.empty());

            assertThrows(IllegalArgumentException.class, () -> service.transferStock(1, 1, 99, 4));
            assertNoWrites();
        }
    }

    /**
     * KAN-101 (no G/W/T in Jira; criteria derived from the ticket text):
     * C1 commit on success, C2 rollback on any exception and rethrow the original,
     * C3 auto-commit restored afterwards.
     * Here: the order of the calls on the (mocked) connection around the DAO writes.
     */
    @Nested
    @Feature("Data consistency")
    @Story("Transfer stock")
    @Issue("KAN-101")
    @DisplayName("Transfer stock transaction (KAN-101)")
    class TransferStockTransaction {

        private final Bin binA2 = new Bin(2, "A2");
        private final StockItem widgetInA1 = new StockItem(widget, binA1, 10);
        private final StockItem widgetInA2 = new StockItem(widget, binA2, 2);

        /** A1 holds 10; A2 exists and holds {@code targetRow}. */
        private void givenSourceAndTarget(Optional<StockItem> targetRow) throws Exception {
            when(stockItemDao.findByProductAndBin(1, 1)).thenReturn(Optional.of(widgetInA1));
            when(binDao.findById(2)).thenReturn(Optional.of(binA2));
            when(stockItemDao.findByProductAndBin(1, 2)).thenReturn(targetRow);
        }

        @Test
        @Severity(SeverityLevel.CRITICAL)
        @DisplayName("C1+C3 - successful transfer: auto-commit off, both writes, commit, auto-commit on; no rollback")
        void successCommits() throws Exception {
            givenSourceAndTarget(Optional.of(widgetInA2));

            service.transferStock(1, 1, 2, 4);

            InOrder inOrder = inOrder(connection, stockItemDao);
            inOrder.verify(connection).setAutoCommit(false);
            inOrder.verify(stockItemDao, times(2)).update(any());
            inOrder.verify(connection).commit();
            inOrder.verify(connection).setAutoCommit(true);
            verify(connection, never()).rollback();
        }

        @Test
        @Severity(SeverityLevel.CRITICAL)
        @DisplayName("C2+C3 - target insert throws SQLException: rollback, no commit, same exception rethrown, auto-commit on")
        void sqlExceptionOnTargetWriteRollsBack() throws Exception {
            givenSourceAndTarget(Optional.empty());
            SQLException failure = new SQLException("target write failed");
            doThrow(failure).when(stockItemDao).insert(any());

            SQLException thrown = assertThrows(SQLException.class, () -> service.transferStock(1, 1, 2, 4));

            assertSame(failure, thrown);
            InOrder inOrder = inOrder(connection, stockItemDao);
            inOrder.verify(connection).setAutoCommit(false);
            inOrder.verify(stockItemDao).update(any());
            inOrder.verify(stockItemDao).insert(any());
            inOrder.verify(connection).rollback();
            inOrder.verify(connection).setAutoCommit(true);
            verify(connection, never()).commit();
        }

        @Test
        @DisplayName("C2+C3 - target update throws RuntimeException: rollback, no commit, same exception rethrown, auto-commit on")
        void runtimeExceptionOnTargetWriteRollsBack() throws Exception {
            givenSourceAndTarget(Optional.of(widgetInA2));
            IllegalStateException failure = new IllegalStateException("target write failed");
            doNothing().doThrow(failure).when(stockItemDao).update(any()); // 1st (source) ok, 2nd (target) fails

            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                    () -> service.transferStock(1, 1, 2, 4));

            assertSame(failure, thrown);
            InOrder inOrder = inOrder(connection, stockItemDao);
            inOrder.verify(connection).setAutoCommit(false);
            inOrder.verify(stockItemDao, times(2)).update(any());
            inOrder.verify(connection).rollback();
            inOrder.verify(connection).setAutoCommit(true);
            verify(connection, never()).commit();
        }

        @Test
        @DisplayName("Validation first - quantity 0: rejected before the transaction, connection untouched")
        void zeroQuantityDoesNotTouchConnection() {
            assertThrows(IllegalArgumentException.class, () -> service.transferStock(1, 1, 2, 0));
            verifyNoInteractions(connection);
        }

        @Test
        @DisplayName("Validation first - same source and target bin: rejected before the transaction, connection untouched")
        void sameBinDoesNotTouchConnection() {
            assertThrows(IllegalArgumentException.class, () -> service.transferStock(1, 1, 1, 4));
            verifyNoInteractions(connection);
        }

        @Test
        @DisplayName("Validation first - unknown target bin (last check): rejected before the transaction, connection untouched")
        void unknownTargetBinDoesNotTouchConnection() throws Exception {
            when(stockItemDao.findByProductAndBin(1, 1)).thenReturn(Optional.of(widgetInA1));
            when(binDao.findById(99)).thenReturn(Optional.empty());

            assertThrows(IllegalArgumentException.class, () -> service.transferStock(1, 1, 99, 4));
            verifyNoInteractions(connection);
        }
    }

    /**
     * KAN-101 for the order writes: create/cancel purchase and sales order each run
     * their single DAO write (insert or update) inside a service-level transaction.
     * C1 commit on success, C2 rollback on any exception and rethrow the original,
     * C3 auto-commit restored afterwards, V validation and lookups happen before the
     * transaction (connection untouched).
     */
    @Nested
    @Feature("Data consistency")
    @Story("Order transaction")
    @Issue("KAN-101")
    @DisplayName("Order transaction (KAN-101)")
    class OrderTransaction {

        /** The four service methods that write an order. */
        enum OrderWrite { CREATE_PURCHASE_ORDER, CREATE_SALES_ORDER, CANCEL_PURCHASE_ORDER, CANCEL_SALES_ORDER }

        /** Stubs the lookups so that the method gets past validation to the DAO write. */
        private void givenValidInput(OrderWrite write) throws Exception {
            switch (write) {
                case CREATE_PURCHASE_ORDER -> {
                    when(productDao.findById(1)).thenReturn(Optional.of(widget));
                    when(supplierDao.findById(7)).thenReturn(Optional.of(supplier));
                }
                case CREATE_SALES_ORDER -> {
                    when(productDao.findById(1)).thenReturn(Optional.of(widget));
                    when(customerDao.findById(8)).thenReturn(Optional.of(customer));
                }
                case CANCEL_PURCHASE_ORDER -> when(purchaseOrderDao.findById(5)).thenReturn(Optional.of(
                        new PurchaseOrder(5, supplier, LocalDateTime.now(), OrderStatus.OPEN,
                                List.of(new PurchaseOrderLineItem(widget, 3)))));
                case CANCEL_SALES_ORDER -> when(salesOrderDao.findById(5)).thenReturn(Optional.of(
                        new SalesOrder(5, customer, LocalDateTime.now(), OrderStatus.OPEN,
                                List.of(new SalesOrderLineItem(widget, 3)))));
            }
        }

        private void run(OrderWrite write) throws SQLException {
            switch (write) {
                case CREATE_PURCHASE_ORDER -> service.createPurchaseOrder(7, Map.of(1, 3));
                case CREATE_SALES_ORDER -> service.createSalesOrder(8, Map.of(1, 3));
                case CANCEL_PURCHASE_ORDER -> service.cancelPurchaseOrder(5);
                case CANCEL_SALES_ORDER -> service.cancelSalesOrder(5);
            }
        }

        /** Makes the DAO write of {@code write} throw {@code failure}. */
        private void daoWriteThrows(OrderWrite write, Exception failure) throws Exception {
            switch (write) {
                case CREATE_PURCHASE_ORDER -> doThrow(failure).when(purchaseOrderDao).insert(any());
                case CREATE_SALES_ORDER -> doThrow(failure).when(salesOrderDao).insert(any());
                case CANCEL_PURCHASE_ORDER -> doThrow(failure).when(purchaseOrderDao).update(any());
                case CANCEL_SALES_ORDER -> doThrow(failure).when(salesOrderDao).update(any());
            }
        }

        /** Verifies in order: auto-commit off, the DAO write of {@code write}. */
        private InOrder verifyTransactionStartedAndDaoWritten(OrderWrite write) throws Exception {
            InOrder inOrder = inOrder(connection, purchaseOrderDao, salesOrderDao);
            inOrder.verify(connection).setAutoCommit(false);
            switch (write) {
                case CREATE_PURCHASE_ORDER -> inOrder.verify(purchaseOrderDao).insert(any());
                case CREATE_SALES_ORDER -> inOrder.verify(salesOrderDao).insert(any());
                case CANCEL_PURCHASE_ORDER -> inOrder.verify(purchaseOrderDao).update(any());
                case CANCEL_SALES_ORDER -> inOrder.verify(salesOrderDao).update(any());
            }
            return inOrder;
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(OrderWrite.class)
        @Severity(SeverityLevel.CRITICAL)
        @DisplayName("C1+C3 - success: auto-commit off, DAO write, commit, auto-commit on; no rollback")
        void successCommits(OrderWrite write) throws Exception {
            givenValidInput(write);

            run(write);

            InOrder inOrder = verifyTransactionStartedAndDaoWritten(write);
            inOrder.verify(connection).commit();
            inOrder.verify(connection).setAutoCommit(true);
            verify(connection, never()).rollback();
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(OrderWrite.class)
        @Severity(SeverityLevel.CRITICAL)
        @DisplayName("C2+C3 - DAO write throws SQLException: rollback, no commit, same exception rethrown, auto-commit on")
        void sqlExceptionRollsBack(OrderWrite write) throws Exception {
            givenValidInput(write);
            SQLException failure = new SQLException("order write failed");
            daoWriteThrows(write, failure);

            SQLException thrown = assertThrows(SQLException.class, () -> run(write));

            assertSame(failure, thrown);
            InOrder inOrder = verifyTransactionStartedAndDaoWritten(write);
            inOrder.verify(connection).rollback();
            inOrder.verify(connection).setAutoCommit(true);
            verify(connection, never()).commit();
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(OrderWrite.class)
        @DisplayName("C2+C3 - DAO write throws RuntimeException: rollback, no commit, same exception rethrown, auto-commit on")
        void runtimeExceptionRollsBack(OrderWrite write) throws Exception {
            givenValidInput(write);
            IllegalStateException failure = new IllegalStateException("order write failed");
            daoWriteThrows(write, failure);

            IllegalStateException thrown = assertThrows(IllegalStateException.class, () -> run(write));

            assertSame(failure, thrown);
            InOrder inOrder = verifyTransactionStartedAndDaoWritten(write);
            inOrder.verify(connection).rollback();
            inOrder.verify(connection).setAutoCommit(true);
            verify(connection, never()).commit();
        }

        @Test
        @DisplayName("V - create purchase order with unknown product: rejected before the transaction, connection untouched")
        void createPurchaseOrderUnknownProduct() throws Exception {
            when(productDao.findById(99)).thenReturn(Optional.empty());

            assertThrows(IllegalArgumentException.class, () -> service.createPurchaseOrder(7, Map.of(99, 3)));
            verifyNoInteractions(connection);
        }

        @Test
        @DisplayName("V - create purchase order with unknown supplier: rejected before the transaction, connection untouched")
        void createPurchaseOrderUnknownSupplier() throws Exception {
            when(productDao.findById(1)).thenReturn(Optional.of(widget));
            when(supplierDao.findById(99)).thenReturn(Optional.empty());

            assertThrows(IllegalArgumentException.class, () -> service.createPurchaseOrder(99, Map.of(1, 3)));
            verifyNoInteractions(connection);
        }

        @Test
        @DisplayName("V - create purchase order without line items: rejected before the transaction, connection untouched")
        void createPurchaseOrderWithoutLineItems() throws Exception {
            when(supplierDao.findById(7)).thenReturn(Optional.of(supplier));

            assertThrows(IllegalArgumentException.class, () -> service.createPurchaseOrder(7, new HashMap<>()));
            verifyNoInteractions(connection);
        }

        @Test
        @DisplayName("V - create sales order with unknown product: rejected before the transaction, connection untouched")
        void createSalesOrderUnknownProduct() throws Exception {
            when(productDao.findById(99)).thenReturn(Optional.empty());

            assertThrows(IllegalArgumentException.class, () -> service.createSalesOrder(8, Map.of(99, 3)));
            verifyNoInteractions(connection);
        }

        @Test
        @DisplayName("V - create sales order with unknown customer: rejected before the transaction, connection untouched")
        void createSalesOrderUnknownCustomer() throws Exception {
            when(productDao.findById(1)).thenReturn(Optional.of(widget));
            when(customerDao.findById(99)).thenReturn(Optional.empty());

            assertThrows(IllegalArgumentException.class, () -> service.createSalesOrder(99, Map.of(1, 3)));
            verifyNoInteractions(connection);
        }

        @Test
        @DisplayName("V - create sales order without line items: rejected before the transaction, connection untouched")
        void createSalesOrderWithoutLineItems() throws Exception {
            when(customerDao.findById(8)).thenReturn(Optional.of(customer));

            assertThrows(IllegalArgumentException.class, () -> service.createSalesOrder(8, new HashMap<>()));
            verifyNoInteractions(connection);
        }

        @Test
        @DisplayName("V - cancel already cancelled purchase order: rejected before the transaction, connection untouched")
        void cancelCancelledPurchaseOrder() throws Exception {
            when(purchaseOrderDao.findById(5)).thenReturn(Optional.of(new PurchaseOrder(5, supplier, LocalDateTime.now(),
                    OrderStatus.CANCELLED, List.of(new PurchaseOrderLineItem(widget, 3)))));

            assertThrows(IllegalStateException.class, () -> service.cancelPurchaseOrder(5));
            verifyNoInteractions(connection);
        }

        @Test
        @DisplayName("V - cancel unknown purchase order: rejected before the transaction, connection untouched")
        void cancelUnknownPurchaseOrder() throws Exception {
            when(purchaseOrderDao.findById(99)).thenReturn(Optional.empty());

            IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> service.cancelPurchaseOrder(99));
            assertEquals("No purchase order found with ID: 99.", e.getMessage());
            verifyNoInteractions(connection);
        }

        @Test
        @DisplayName("V - cancel already cancelled sales order: rejected before the transaction, connection untouched")
        void cancelCancelledSalesOrder() throws Exception {
            when(salesOrderDao.findById(5)).thenReturn(Optional.of(new SalesOrder(5, customer, LocalDateTime.now(),
                    OrderStatus.CANCELLED, List.of(new SalesOrderLineItem(widget, 3)))));

            assertThrows(IllegalStateException.class, () -> service.cancelSalesOrder(5));
            verifyNoInteractions(connection);
        }

        @Test
        @DisplayName("V - cancel unknown sales order: rejected before the transaction, connection untouched")
        void cancelUnknownSalesOrder() throws Exception {
            when(salesOrderDao.findById(99)).thenReturn(Optional.empty());

            IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> service.cancelSalesOrder(99));
            assertEquals("No sales order found with ID: 99.", e.getMessage());
            verifyNoInteractions(connection);
        }
    }

    @Nested
    @Feature("Purchase order")
    @DisplayName("Purchase orders")
    class PurchaseOrders {

        private PurchaseOrder orderWithStatus(OrderStatus status) {
            return new PurchaseOrder(5, supplier, LocalDateTime.now(), status,
                    List.of(new PurchaseOrderLineItem(widget, 3)));
        }

        @Test
        @Story("Create purchase order")
        @Severity(SeverityLevel.CRITICAL)
        @DisplayName("Create stores an OPEN order with supplier and line items, returns the generated id")
        void createPurchaseOrder() throws Exception {
            when(productDao.findById(1)).thenReturn(Optional.of(widget));
            when(productDao.findById(2)).thenReturn(Optional.of(gadget));
            when(supplierDao.findById(7)).thenReturn(Optional.of(supplier));
            when(purchaseOrderDao.insert(any())).thenReturn(42);
            Map<Integer, Integer> lines = new LinkedHashMap<>();
            lines.put(1, 3);
            lines.put(2, 4);

            int id = service.createPurchaseOrder(7, lines);

            ArgumentCaptor<PurchaseOrder> stored = ArgumentCaptor.forClass(PurchaseOrder.class);
            verify(purchaseOrderDao).insert(stored.capture());
            Map<Integer, Integer> storedLines = stored.getValue().getPurchaseOrderLineItems().stream()
                    .collect(Collectors.toMap(l -> l.getProduct().getProductId(), PurchaseOrderLineItem::getQuantity));
            assertAll(
                    () -> assertEquals(42, id),
                    () -> assertEquals(OrderStatus.OPEN, stored.getValue().getOrderStatus()),
                    () -> assertSame(supplier, stored.getValue().getSupplier()),
                    () -> assertEquals(Map.of(1, 3, 2, 4), storedLines)
            );
        }

        @Test
        @Story("Create purchase order")
        @DisplayName("Create with unknown product is rejected and nothing is stored")
        void createWithUnknownProduct() throws Exception {
            when(productDao.findById(99)).thenReturn(Optional.empty());

            assertThrows(IllegalArgumentException.class, () -> service.createPurchaseOrder(7, Map.of(99, 3)));
            verify(purchaseOrderDao, never()).insert(any());
        }

        @Test
        @Story("Create purchase order")
        @DisplayName("Create with unknown supplier is rejected and nothing is stored")
        void createWithUnknownSupplier() throws Exception {
            when(productDao.findById(1)).thenReturn(Optional.of(widget));
            when(supplierDao.findById(99)).thenReturn(Optional.empty());

            assertThrows(IllegalArgumentException.class, () -> service.createPurchaseOrder(99, Map.of(1, 3)));
            verify(purchaseOrderDao, never()).insert(any());
        }

        @Test
        @Story("Create purchase order")
        @DisplayName("Create without line items is rejected and nothing is stored")
        void createWithoutLineItems() throws Exception {
            when(supplierDao.findById(7)).thenReturn(Optional.of(supplier));

            assertThrows(IllegalArgumentException.class, () -> service.createPurchaseOrder(7, new HashMap<>()));
            verify(purchaseOrderDao, never()).insert(any());
        }

        @Test
        @Story("Cancel purchase order")
        @Severity(SeverityLevel.CRITICAL)
        @DisplayName("Cancel OPEN order stores it as CANCELLED")
        void cancelOpenOrder() throws Exception {
            PurchaseOrder order = orderWithStatus(OrderStatus.OPEN);
            when(purchaseOrderDao.findById(5)).thenReturn(Optional.of(order));

            service.cancelPurchaseOrder(5);

            verify(purchaseOrderDao).update(order);
            assertEquals(OrderStatus.CANCELLED, order.getOrderStatus());
        }

        @Test
        @Story("Cancel purchase order")
        @DisplayName("Cancel already cancelled order is rejected and nothing is updated")
        void cancelCancelledOrder() throws Exception {
            when(purchaseOrderDao.findById(5)).thenReturn(Optional.of(orderWithStatus(OrderStatus.CANCELLED)));

            assertThrows(IllegalStateException.class, () -> service.cancelPurchaseOrder(5));
            verify(purchaseOrderDao, never()).update(any());
        }

        @Test
        @Story("Cancel purchase order")
        @DisplayName("Cancel unknown order is rejected and nothing is updated")
        void cancelUnknownOrder() throws Exception {
            when(purchaseOrderDao.findById(99)).thenReturn(Optional.empty());

            IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> service.cancelPurchaseOrder(99));
            assertEquals("No purchase order found with ID: 99.", e.getMessage());
            verify(purchaseOrderDao, never()).update(any());
        }
    }

    /**
     * KAN-96 receive purchase order into one bin. Here: which DAO calls the service
     * makes, in which order, and that nothing is written on an error.
     */
    @Nested
    @Feature("Purchase order")
    @Story("Receive purchase order")
    @Issue("KAN-96")
    @DisplayName("Receive purchase order (KAN-96)")
    class ReceivePurchaseOrder {

        private final StockItem gadgetInA1 = new StockItem(gadget, binA1, 5);

        /** Order 5 with widget x 10 and gadget x 3. */
        private PurchaseOrder orderWithStatus(OrderStatus status) {
            return new PurchaseOrder(5, supplier, LocalDateTime.now(), status,
                    List.of(new PurchaseOrderLineItem(widget, 10), new PurchaseOrderLineItem(gadget, 3)));
        }

        private void givenBinAndOrder(PurchaseOrder order) throws Exception {
            when(binDao.findById(1)).thenReturn(Optional.of(binA1));
            when(purchaseOrderDao.findById(5)).thenReturn(Optional.of(order));
        }

        private void assertNoWrites() throws Exception {
            verify(stockItemDao, never()).insert(any());
            verify(stockItemDao, never()).update(any());
            verify(purchaseOrderDao, never()).update(any());
        }

        private void assertRow(StockItem row, Product expectedProduct, int expectedQuantity) {
            assertAll(
                    () -> assertSame(expectedProduct, row.getProduct()),
                    () -> assertEquals(1, row.getBin().getBinId()),
                    () -> assertEquals(expectedQuantity, row.getQuantity())
            );
        }

        @Test
        @Severity(SeverityLevel.CRITICAL)
        @DisplayName("AC1 - every line written to the bin, then order stored as COMPLETED, then commit; auto-commit restored")
        void everyLineWrittenThenOrderCompleted() throws Exception {
            PurchaseOrder order = orderWithStatus(OrderStatus.OPEN);
            givenBinAndOrder(order);
            when(stockItemDao.findByProductAndBin(1, 1)).thenReturn(Optional.empty());
            when(stockItemDao.findByProductAndBin(2, 1)).thenReturn(Optional.of(gadgetInA1));

            service.receivePurchaseOrder(5, 1);

            ArgumentCaptor<PurchaseOrder> stored = ArgumentCaptor.forClass(PurchaseOrder.class);
            InOrder inOrder = inOrder(connection, stockItemDao, purchaseOrderDao);
            inOrder.verify(connection).setAutoCommit(false);
            inOrder.verify(stockItemDao).insert(any());
            inOrder.verify(stockItemDao).update(any());
            inOrder.verify(purchaseOrderDao).update(stored.capture());
            inOrder.verify(connection).commit();
            inOrder.verify(connection).setAutoCommit(true);
            verify(connection, never()).rollback();
            assertAll(
                    () -> assertSame(order, stored.getValue()),
                    () -> assertEquals(OrderStatus.COMPLETED, stored.getValue().getOrderStatus())
            );
        }

        @Test
        @Severity(SeverityLevel.CRITICAL)
        @DisplayName("AC2 - bin already holds gadget (5), order has gadget x 10: row updated to 15, no insert")
        void existingRowUpdatedWithSum() throws Exception {
            givenBinAndOrder(new PurchaseOrder(5, supplier, LocalDateTime.now(), OrderStatus.OPEN,
                    List.of(new PurchaseOrderLineItem(gadget, 10))));
            when(stockItemDao.findByProductAndBin(2, 1)).thenReturn(Optional.of(gadgetInA1));

            service.receivePurchaseOrder(5, 1);

            ArgumentCaptor<StockItem> updated = ArgumentCaptor.forClass(StockItem.class);
            verify(stockItemDao).update(updated.capture());
            verify(stockItemDao, never()).insert(any());
            assertRow(updated.getValue(), gadget, 15);
        }

        @Test
        @Severity(SeverityLevel.CRITICAL)
        @DisplayName("AC3 - bin does not hold widget, order has widget x 10: row inserted with 10, no update")
        void missingRowInserted() throws Exception {
            givenBinAndOrder(new PurchaseOrder(5, supplier, LocalDateTime.now(), OrderStatus.OPEN,
                    List.of(new PurchaseOrderLineItem(widget, 10))));
            when(stockItemDao.findByProductAndBin(1, 1)).thenReturn(Optional.empty());

            service.receivePurchaseOrder(5, 1);

            ArgumentCaptor<StockItem> inserted = ArgumentCaptor.forClass(StockItem.class);
            verify(stockItemDao).insert(inserted.capture());
            verify(stockItemDao, never()).update(any());
            assertRow(inserted.getValue(), widget, 10);
        }

        @ParameterizedTest(name = "{0} order")
        @EnumSource(value = OrderStatus.class, names = {"CANCELLED", "COMPLETED"})
        @DisplayName("AC4 - order not OPEN: IllegalStateException, nothing written, connection untouched")
        void nonOpenOrderRejected(OrderStatus status) throws Exception {
            PurchaseOrder order = orderWithStatus(status);
            givenBinAndOrder(order);

            assertThrows(IllegalStateException.class, () -> service.receivePurchaseOrder(5, 1));

            assertNoWrites();
            verifyNoInteractions(connection);
            assertEquals(status, order.getOrderStatus());
        }

        @Test
        @DisplayName("AC5 - unknown order: IllegalArgumentException, nothing written, connection untouched")
        void unknownOrderRejected() throws Exception {
            when(binDao.findById(1)).thenReturn(Optional.of(binA1));
            when(purchaseOrderDao.findById(99)).thenReturn(Optional.empty());

            IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> service.receivePurchaseOrder(99, 1));
            assertEquals("No purchase order found with ID: 99.", e.getMessage());

            assertNoWrites();
            verifyNoInteractions(connection);
        }

        @Test
        @DisplayName("AC6 - unknown bin: IllegalArgumentException, order not read or written, no stock calls")
        void unknownBinRejected() throws Exception {
            when(binDao.findById(99)).thenReturn(Optional.empty());

            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> service.receivePurchaseOrder(5, 99));

            assertEquals("No bin found with id: 99.", thrown.getMessage());
            verifyNoInteractions(purchaseOrderDao, stockItemDao, connection);
        }

        @Test
        @Severity(SeverityLevel.CRITICAL)
        @DisplayName("AC7 - 2nd stock write throws SQLException: rollback, order not stored, no commit, same exception, auto-commit on")
        void sqlExceptionOnSecondLineRollsBack() throws Exception {
            givenBinAndOrder(orderWithStatus(OrderStatus.OPEN));
            when(stockItemDao.findByProductAndBin(anyInt(), anyInt())).thenReturn(Optional.empty());
            SQLException failure = new SQLException("stock write failed");
            doNothing().doThrow(failure).when(stockItemDao).insert(any()); // widget ok, gadget fails

            SQLException thrown = assertThrows(SQLException.class, () -> service.receivePurchaseOrder(5, 1));

            assertSame(failure, thrown);
            InOrder inOrder = inOrder(connection, stockItemDao);
            inOrder.verify(connection).setAutoCommit(false);
            inOrder.verify(stockItemDao, times(2)).insert(any());
            inOrder.verify(connection).rollback();
            inOrder.verify(connection).setAutoCommit(true);
            verify(connection, never()).commit();
            verify(purchaseOrderDao, never()).update(any());
        }

        @Test
        @DisplayName("AC7 - storing the order (last step) throws RuntimeException: rollback after the stock writes, no commit")
        void runtimeExceptionOnOrderUpdateRollsBack() throws Exception {
            givenBinAndOrder(orderWithStatus(OrderStatus.OPEN));
            when(stockItemDao.findByProductAndBin(anyInt(), anyInt())).thenReturn(Optional.empty());
            IllegalStateException failure = new IllegalStateException("order write failed");
            doThrow(failure).when(purchaseOrderDao).update(any());

            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                    () -> service.receivePurchaseOrder(5, 1));

            assertSame(failure, thrown);
            InOrder inOrder = inOrder(connection, stockItemDao, purchaseOrderDao);
            inOrder.verify(connection).setAutoCommit(false);
            inOrder.verify(stockItemDao, times(2)).insert(any());
            inOrder.verify(purchaseOrderDao).update(any());
            inOrder.verify(connection).rollback();
            inOrder.verify(connection).setAutoCommit(true);
            verify(connection, never()).commit();
        }

        /**
         * The domain accepts two line items for the same product (the DB schema does not:
         * PK productId+purchaseOrderId), so this can only be shown with mocks: the service
         * looks the row up again per line, so the 2nd line sees the row the 1st inserted.
         */
        @Test
        @DisplayName("Edge - two lines for widget (10 + 4): 1st inserts 10, 2nd updates the same row to 14")
        void twoLinesSameProductSummed() throws Exception {
            givenBinAndOrder(new PurchaseOrder(5, supplier, LocalDateTime.now(), OrderStatus.OPEN,
                    List.of(new PurchaseOrderLineItem(widget, 10), new PurchaseOrderLineItem(widget, 4))));
            when(stockItemDao.findByProductAndBin(1, 1))
                    .thenReturn(Optional.empty(), Optional.of(new StockItem(widget, binA1, 10)));

            service.receivePurchaseOrder(5, 1);

            ArgumentCaptor<StockItem> inserted = ArgumentCaptor.forClass(StockItem.class);
            ArgumentCaptor<StockItem> updated = ArgumentCaptor.forClass(StockItem.class);
            verify(stockItemDao).insert(inserted.capture());
            verify(stockItemDao).update(updated.capture());
            assertRow(inserted.getValue(), widget, 10);
            assertRow(updated.getValue(), widget, 14);
        }
    }

    @Nested
    @Feature("Sales order")
    @Story("Ship sales order")
    @Issue("KAN-97")
    @DisplayName("Ship sales order (KAN-97)")
    class ShipSalesOrder {

        private final Bin binB1 = new Bin(2, "B1");
        private final Bin binC1 = new Bin(3, "C1");

        /** Widget spread over three bins, as in the AC2 example: A = 8, B = 3, C = 20 (total 31). */
        private final StockItem widgetInA = new StockItem(widget, binA1, 8);
        private final StockItem widgetInB = new StockItem(widget, binB1, 3);
        private final StockItem widgetInC = new StockItem(widget, binC1, 20);
        private final List<StockItem> widgetRows = List.of(widgetInA, widgetInB, widgetInC);

        /** Gadget only in bin A: 3. */
        private final StockItem gadgetInA = new StockItem(gadget, binA1, 3);
        private final List<StockItem> gadgetRows = List.of(gadgetInA);

        private SalesOrder order(OrderStatus status, SalesOrderLineItem... lines) {
            return new SalesOrder(6, customer, LocalDateTime.now(), status, List.of(lines));
        }

        private SalesOrder givenOrder(OrderStatus status, SalesOrderLineItem... lines) throws Exception {
            SalesOrder order = order(status, lines);
            when(salesOrderDao.findById(6)).thenReturn(Optional.of(order));
            return order;
        }

        /** Product exists and its stock rows are these (used by the stock check and by the picking). */
        private void givenStock(Product product, List<StockItem> rows) throws Exception {
            when(productDao.findById(product.getProductId())).thenReturn(Optional.of(product));
            when(stockItemDao.findByProduct(product.getProductId())).thenReturn(rows);
        }

        /** The strategy picks these bins (binId -> quantity) and the service finds each picked row. */
        private void givenPick(List<StockItem> rows, int quantity, Map<Integer, Integer> picked) throws Exception {
            when(pickingStrategy.pick(rows, quantity)).thenReturn(picked);
            for (Integer binId : picked.keySet()) {
                StockItem row = rows.stream().filter(r -> r.getBin().getBinId() == binId).findFirst().orElseThrow();
                when(stockItemDao.findByProductAndBin(row.getProduct().getProductId(), binId)).thenReturn(Optional.of(row));
            }
        }

        private void assertNoWrites() throws Exception {
            verify(stockItemDao, never()).update(any());
            verify(stockItemDao, never()).delete(anyInt(), anyInt());
            verify(salesOrderDao, never()).update(any());
        }

        private void assertRow(StockItem row, Product expectedProduct, int expectedBinId, int expectedQuantity) {
            assertAll(
                    () -> assertSame(expectedProduct, row.getProduct()),
                    () -> assertEquals(expectedBinId, row.getBin().getBinId()),
                    () -> assertEquals(expectedQuantity, row.getQuantity())
            );
        }

        @Test
        @Severity(SeverityLevel.CRITICAL)
        @DisplayName("AC1 - widget x 10 + gadget x 3: stock lowered per line, order stored as COMPLETED, then commit; auto-commit restored")
        void everyLinePickedThenOrderCompleted() throws Exception {
            SalesOrder order = givenOrder(OrderStatus.OPEN,
                    new SalesOrderLineItem(widget, 10), new SalesOrderLineItem(gadget, 3));
            givenStock(widget, widgetRows);
            givenStock(gadget, gadgetRows);
            givenPick(widgetRows, 10, Map.of(3, 10));
            givenPick(gadgetRows, 3, Map.of(1, 3));

            service.shipSalesOrder(6);

            ArgumentCaptor<StockItem> updated = ArgumentCaptor.forClass(StockItem.class);
            ArgumentCaptor<SalesOrder> stored = ArgumentCaptor.forClass(SalesOrder.class);
            InOrder inOrder = inOrder(connection, stockItemDao, salesOrderDao);
            inOrder.verify(connection).setAutoCommit(false);
            inOrder.verify(stockItemDao).update(updated.capture());
            inOrder.verify(stockItemDao).delete(2, 1);
            inOrder.verify(salesOrderDao).update(stored.capture());
            inOrder.verify(connection).commit();
            inOrder.verify(connection).setAutoCommit(true);
            verify(connection, never()).rollback();
            assertRow(updated.getValue(), widget, 3, 10);
            assertAll(
                    () -> assertSame(order, stored.getValue()),
                    () -> assertEquals(OrderStatus.COMPLETED, stored.getValue().getOrderStatus())
            );
        }

        @Test
        @Severity(SeverityLevel.CRITICAL)
        @DisplayName("AC2 - widget in A = 8, B = 3, C = 20, order needs 10: strategy gets all rows + 10, only the picked bin C is lowered to 10")
        void onlyBinsChosenByStrategyAreChanged() throws Exception {
            givenOrder(OrderStatus.OPEN, new SalesOrderLineItem(widget, 10));
            givenStock(widget, widgetRows);
            givenPick(widgetRows, 10, Map.of(3, 10));

            service.shipSalesOrder(6);

            verify(pickingStrategy).pick(widgetRows, 10);
            ArgumentCaptor<StockItem> updated = ArgumentCaptor.forClass(StockItem.class);
            verify(stockItemDao).update(updated.capture());       // exactly one row: A and B untouched
            verify(stockItemDao, never()).delete(anyInt(), anyInt());
            assertRow(updated.getValue(), widget, 3, 10);
        }

        @Test
        @Severity(SeverityLevel.CRITICAL)
        @DisplayName("AC3 - order needs 22, strategy takes C = 20 and A = 2: row C deleted (0 left), row A updated to 6")
        void binThatReachesZeroIsDeleted() throws Exception {
            givenOrder(OrderStatus.OPEN, new SalesOrderLineItem(widget, 22));
            givenStock(widget, widgetRows);
            Map<Integer, Integer> picked = new LinkedHashMap<>();
            picked.put(3, 20);
            picked.put(1, 2);
            givenPick(widgetRows, 22, picked);

            service.shipSalesOrder(6);

            verify(stockItemDao).delete(1, 3);
            ArgumentCaptor<StockItem> updated = ArgumentCaptor.forClass(StockItem.class);
            verify(stockItemDao).update(updated.capture());
            assertRow(updated.getValue(), widget, 1, 6);
        }

        @Test
        @Severity(SeverityLevel.CRITICAL)
        @DisplayName("AC4 - 2nd line short (gadget x 5, stock 3): error names the product, nothing written, order stays OPEN, no transaction")
        void insufficientStockOnAnyLineRejectsWholeOrder() throws Exception {
            SalesOrder order = givenOrder(OrderStatus.OPEN,
                    new SalesOrderLineItem(widget, 10), new SalesOrderLineItem(gadget, 5));
            givenStock(widget, widgetRows);
            givenStock(gadget, gadgetRows);

            IllegalStateException e = assertThrows(IllegalStateException.class, () -> service.shipSalesOrder(6));

            assertEquals("Not enough stock for Gadget: requested 5, available 3.", e.getMessage());
            assertNoWrites();
            verifyNoInteractions(pickingStrategy, connection);
            assertEquals(OrderStatus.OPEN, order.getOrderStatus());
        }

        @ParameterizedTest(name = "{0} order")
        @EnumSource(value = OrderStatus.class, names = {"CANCELLED", "COMPLETED"})
        @Severity(SeverityLevel.CRITICAL)
        @DisplayName("AC5 - order not OPEN (enough stock): IllegalStateException, nothing written, no transaction")
        void nonOpenOrderRejected(OrderStatus status) throws Exception {
            SalesOrder order = givenOrder(status, new SalesOrderLineItem(widget, 10));
            givenStock(widget, widgetRows);

            assertThrows(IllegalStateException.class, () -> service.shipSalesOrder(6));

            assertNoWrites();
            verifyNoInteractions(pickingStrategy, connection);
            assertEquals(status, order.getOrderStatus());
        }

        @Test
        @DisplayName("AC6 - unknown order: IllegalArgumentException with the id, no stock calls, no transaction")
        void unknownOrderRejected() throws Exception {
            when(salesOrderDao.findById(99)).thenReturn(Optional.empty());

            IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> service.shipSalesOrder(99));

            assertEquals("No sales order found with ID: 99.", e.getMessage());
            verifyNoInteractions(stockItemDao, pickingStrategy, connection);
            verify(salesOrderDao, never()).update(any());
        }

        @Test
        @Severity(SeverityLevel.CRITICAL)
        @DisplayName("AC7 - 2nd stock write throws SQLException: rollback, order not stored, no commit, same exception, auto-commit on")
        void sqlExceptionOnSecondLineRollsBack() throws Exception {
            givenOrder(OrderStatus.OPEN, new SalesOrderLineItem(widget, 10), new SalesOrderLineItem(gadget, 2));
            givenStock(widget, widgetRows);
            givenStock(gadget, gadgetRows);
            givenPick(widgetRows, 10, Map.of(3, 10));
            givenPick(gadgetRows, 2, Map.of(1, 2));
            SQLException failure = new SQLException("stock write failed");
            doNothing().doThrow(failure).when(stockItemDao).update(any()); // widget ok, gadget fails

            SQLException thrown = assertThrows(SQLException.class, () -> service.shipSalesOrder(6));

            assertSame(failure, thrown);
            InOrder inOrder = inOrder(connection, stockItemDao);
            inOrder.verify(connection).setAutoCommit(false);
            inOrder.verify(stockItemDao, times(2)).update(any());
            inOrder.verify(connection).rollback();
            inOrder.verify(connection).setAutoCommit(true);
            verify(connection, never()).commit();
            verify(salesOrderDao, never()).update(any());
        }

        @Test
        @DisplayName("AC7 - storing the order (last step) throws RuntimeException: rollback after the stock writes, no commit")
        void runtimeExceptionOnOrderUpdateRollsBack() throws Exception {
            givenOrder(OrderStatus.OPEN, new SalesOrderLineItem(widget, 10));
            givenStock(widget, widgetRows);
            givenPick(widgetRows, 10, Map.of(3, 10));
            IllegalStateException failure = new IllegalStateException("order write failed");
            doThrow(failure).when(salesOrderDao).update(any());

            IllegalStateException thrown = assertThrows(IllegalStateException.class, () -> service.shipSalesOrder(6));

            assertSame(failure, thrown);
            InOrder inOrder = inOrder(connection, stockItemDao, salesOrderDao);
            inOrder.verify(connection).setAutoCommit(false);
            inOrder.verify(stockItemDao).update(any());
            inOrder.verify(salesOrderDao).update(any());
            inOrder.verify(connection).rollback();
            inOrder.verify(connection).setAutoCommit(true);
            verify(connection, never()).commit();
        }
    }

    @Nested
    @Feature("Sales order")
    @DisplayName("Sales orders")
    class SalesOrders {

        private SalesOrder orderWithStatus(OrderStatus status) {
            return new SalesOrder(5, customer, LocalDateTime.now(), status,
                    List.of(new SalesOrderLineItem(widget, 3)));
        }

        @Test
        @Story("Create sales order")
        @Severity(SeverityLevel.CRITICAL)
        @DisplayName("Create stores an OPEN order with customer and line items, returns the generated id")
        void createSalesOrder() throws Exception {
            when(productDao.findById(1)).thenReturn(Optional.of(widget));
            when(productDao.findById(2)).thenReturn(Optional.of(gadget));
            when(customerDao.findById(8)).thenReturn(Optional.of(customer));
            when(salesOrderDao.insert(any())).thenReturn(43);
            Map<Integer, Integer> lines = new LinkedHashMap<>();
            lines.put(1, 3);
            lines.put(2, 4);

            int id = service.createSalesOrder(8, lines);

            ArgumentCaptor<SalesOrder> stored = ArgumentCaptor.forClass(SalesOrder.class);
            verify(salesOrderDao).insert(stored.capture());
            Map<Integer, Integer> storedLines = stored.getValue().getSalesOrderLineItems().stream()
                    .collect(Collectors.toMap(l -> l.getProduct().getProductId(), SalesOrderLineItem::getQuantity));
            assertAll(
                    () -> assertEquals(43, id),
                    () -> assertEquals(OrderStatus.OPEN, stored.getValue().getOrderStatus()),
                    () -> assertSame(customer, stored.getValue().getCustomer()),
                    () -> assertEquals(Map.of(1, 3, 2, 4), storedLines)
            );
        }

        @Test
        @Story("Create sales order")
        @DisplayName("Create with unknown product is rejected and nothing is stored")
        void createWithUnknownProduct() throws Exception {
            when(productDao.findById(99)).thenReturn(Optional.empty());

            assertThrows(IllegalArgumentException.class, () -> service.createSalesOrder(8, Map.of(99, 3)));
            verify(salesOrderDao, never()).insert(any());
        }

        @Test
        @Story("Create sales order")
        @DisplayName("Create with unknown customer is rejected and nothing is stored")
        void createWithUnknownCustomer() throws Exception {
            when(productDao.findById(1)).thenReturn(Optional.of(widget));
            when(customerDao.findById(99)).thenReturn(Optional.empty());

            assertThrows(IllegalArgumentException.class, () -> service.createSalesOrder(99, Map.of(1, 3)));
            verify(salesOrderDao, never()).insert(any());
        }

        @Test
        @Story("Create sales order")
        @DisplayName("Create without line items is rejected and nothing is stored")
        void createWithoutLineItems() throws Exception {
            when(customerDao.findById(8)).thenReturn(Optional.of(customer));

            assertThrows(IllegalArgumentException.class, () -> service.createSalesOrder(8, new HashMap<>()));
            verify(salesOrderDao, never()).insert(any());
        }

        @Test
        @Story("Cancel sales order")
        @Severity(SeverityLevel.CRITICAL)
        @DisplayName("Cancel OPEN order stores it as CANCELLED")
        void cancelOpenOrder() throws Exception {
            SalesOrder order = orderWithStatus(OrderStatus.OPEN);
            when(salesOrderDao.findById(5)).thenReturn(Optional.of(order));

            service.cancelSalesOrder(5);

            verify(salesOrderDao).update(order);
            assertEquals(OrderStatus.CANCELLED, order.getOrderStatus());
        }

        @Test
        @Story("Cancel sales order")
        @DisplayName("Cancel already cancelled order is rejected and nothing is updated")
        void cancelCancelledOrder() throws Exception {
            when(salesOrderDao.findById(5)).thenReturn(Optional.of(orderWithStatus(OrderStatus.CANCELLED)));

            assertThrows(IllegalStateException.class, () -> service.cancelSalesOrder(5));
            verify(salesOrderDao, never()).update(any());
        }

        @Test
        @Story("Cancel sales order")
        @DisplayName("Cancel unknown order is rejected and nothing is updated")
        void cancelUnknownOrder() throws Exception {
            when(salesOrderDao.findById(99)).thenReturn(Optional.empty());

            IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> service.cancelSalesOrder(99));
            assertEquals("No sales order found with ID: 99.", e.getMessage());
            verify(salesOrderDao, never()).update(any());
        }
    }

    // ---- Specification tests: written before the fix, enable when working on the ticket ----

    @Nested
    @Feature("Purchase order")
    @Issue("KAN-89")
    @DisplayName("KAN-89 - null line items")
    class NullLineItems {

        @Test
        @Story("Create purchase order")
        @DisplayName("Create purchase order with null line items gives IllegalArgumentException, nothing stored")
        void createPurchaseOrderWithNullLineItems() throws Exception {
            assertThrows(IllegalArgumentException.class, () -> service.createPurchaseOrder(7, null));
            verify(purchaseOrderDao, never()).insert(any());
        }

        @Test
        @Story("Create sales order")
        @DisplayName("Create sales order with null line items gives IllegalArgumentException, nothing stored")
        void createSalesOrderWithNullLineItems() throws Exception {
            assertThrows(IllegalArgumentException.class, () -> service.createSalesOrder(8, null));
            verify(salesOrderDao, never()).insert(any());
        }
    }

    @Nested
    @Feature("Input validation")
    @Issue("KAN-87")
    @DisplayName("KAN-87 AC1 - line item quantity must be above 0")
    class LineItemQuantity {

        @ParameterizedTest(name = "quantity {0} is rejected")
        @ValueSource(ints = {0, -1})
        @Story("Reject invalid input")
        @DisplayName("Purchase order with quantity <= 0 is rejected, nothing stored")
        void purchaseOrderQuantityRejected(int quantity) throws Exception {
            when(productDao.findById(1)).thenReturn(Optional.of(widget));

            assertThrows(IllegalArgumentException.class, () -> service.createPurchaseOrder(7, Map.of(1, quantity)));
            verify(purchaseOrderDao, never()).insert(any());
        }

        @ParameterizedTest(name = "quantity {0} is rejected")
        @ValueSource(ints = {0, -1})
        @Story("Reject invalid input")
        @DisplayName("Sales order with quantity <= 0 is rejected, nothing stored")
        void salesOrderQuantityRejected(int quantity) throws Exception {
            when(productDao.findById(1)).thenReturn(Optional.of(widget));

            assertThrows(IllegalArgumentException.class, () -> service.createSalesOrder(8, Map.of(1, quantity)));
            verify(salesOrderDao, never()).insert(any());
        }
    }
}
