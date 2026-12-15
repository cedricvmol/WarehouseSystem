package com.warehouse.service;

import com.warehouse.domain.*;
import com.warehouse.storage.*;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.*;

public class WarehouseService {

    private ProductDao productDao;
    private BinDao binDao;
    private CustomerDao customerDao;
    private SupplierDao supplierDao;
    private StockItemDao stockItemDao;
    private PurchaseOrderDao purchaseOrderDao;
    private SalesOrderDao salesOrderDao;
    private Connection connection;
    private final PickingStrategy pickingStrategy;

    public WarehouseService(Connection connection, ProductDao productDao, BinDao binDao, CustomerDao customerDao, SupplierDao supplierDao, StockItemDao stockItemDao, PurchaseOrderDao purchaseOrderDao, SalesOrderDao salesOrderDao, PickingStrategy pickingStrategy){
        this.productDao = productDao;
        this.binDao = binDao;
        this.customerDao = customerDao;
        this.supplierDao = supplierDao;
        this.stockItemDao = stockItemDao;
        this.purchaseOrderDao = purchaseOrderDao;
        this.salesOrderDao = salesOrderDao;
        this.connection = connection;
        this.pickingStrategy = pickingStrategy;
    }

    public void addProduct(int productId,String name, int threshold,int supplierId) throws SQLException {
        if(productDao.findById(productId).isPresent()){
            throw new IllegalArgumentException("A product with id "+ productId +" already exists.");
        }

        Supplier supplier = findSupplier(supplierId);
        Product product = new Product(productId,name,threshold,supplier);
        productDao.insert(product);
    }

    public void addBin(int binId,String locationCode) throws SQLException{
        if(binDao.findById(binId).isPresent()){
            throw new IllegalArgumentException("A bin with id "+ binId + " already exists.");
        }
        Bin bin = new Bin(binId,locationCode);
        binDao.insert(bin);
    }

    public void addCustomer(int id,String name,String email) throws SQLException{
        if(customerDao.findById(id).isPresent()){
            throw new IllegalArgumentException("A customer with id "+ id + " already exists.");
        }
        Customer customer = new Customer(id,name,email);
        customerDao.insert(customer);
    }

    public void addSupplier(int id,String name,String email) throws SQLException{
        if(supplierDao.findById(id).isPresent()){
            throw new IllegalArgumentException("A supplier with id "+ id + " already exists.");
        }
        Supplier supplier = new Supplier(id,name,email);
        supplierDao.insert(supplier);
    }

    public void addStockItem(int productId,int binId,int quantity) throws SQLException{
        Product product = findProduct(productId);
        Bin bin = findBin(binId);
        StockItem stockItem = new StockItem(product,bin,quantity);
        stockItemDao.insert(stockItem);
    }

    public Product findProduct(int productId) throws SQLException {
        return productDao.findById(productId).orElseThrow(() -> new IllegalArgumentException("No product found with id: "+ productId + "."));
    }

    public Bin findBin(int binId) throws SQLException{
        return binDao.findById(binId).orElseThrow(()-> new IllegalArgumentException("No bin found with id: "+ binId + "."));
    }

    public Supplier findSupplier(int supplierId) throws SQLException{
        return supplierDao.findById(supplierId).orElseThrow(()-> new IllegalArgumentException("No supplier found with id: "+ supplierId + "."));
    }

    public Customer findCustomer(int customerId) throws SQLException{
        return customerDao.findById(customerId).orElseThrow(()-> new IllegalArgumentException("No customer found with id: "+ customerId + "."));
    }

    public int checkStockLevel(int productId) throws SQLException{
        findProduct(productId);
        List<StockItem> stockItemForProductId = stockItemDao.findByProduct(productId);
        int stockLevel = 0;

        for(StockItem item : stockItemForProductId){
            stockLevel += item.getQuantity();
        }

        return stockLevel;
    }

    public int createPurchaseOrder(int supplierId, Map<Integer,Integer> lineItems) throws SQLException {
        if(lineItems == null){
            throw new IllegalArgumentException("No line items were given for the purchase order.");
        }

        List<PurchaseOrderLineItem> purchaseOrderLineItems = new ArrayList<>();

        for(Map.Entry<Integer,Integer> item : lineItems.entrySet())
        {
            Product product = findProduct(item.getKey());
            PurchaseOrderLineItem purchaseOrderLineItem = new PurchaseOrderLineItem(product,item.getValue());
            purchaseOrderLineItems.add(purchaseOrderLineItem);
        }
        Supplier supplier = findSupplier(supplierId);

        PurchaseOrder purchaseOrder = new PurchaseOrder(supplier,purchaseOrderLineItems);

        connection.setAutoCommit(false);
        try {

            int purchaseOrderId = purchaseOrderDao.insert(purchaseOrder);
            connection.commit();
            return purchaseOrderId;
        } catch (Exception e) {
            connection.rollback();
            throw e;
        }finally {
            connection.setAutoCommit(true);
        }
    }

    public int createSalesOrder(int customerId, Map<Integer, Integer> lineItems) throws SQLException {
        if (lineItems == null) {
            throw new IllegalArgumentException("No line items were given for the sales order.");
        }
        List<SalesOrderLineItem> salesOrderLineItems = new ArrayList<>();
        for (Map.Entry<Integer, Integer> item : lineItems.entrySet()) {
            Product product = findProduct(item.getKey());
            SalesOrderLineItem salesOrderLineItem = new SalesOrderLineItem(product, item.getValue());
            salesOrderLineItems.add(salesOrderLineItem);
        }

        Customer customer = findCustomer(customerId);
        SalesOrder salesOrder = new SalesOrder(customer, salesOrderLineItems);

        connection.setAutoCommit(false);

        try {
            int salesOrderId = salesOrderDao.insert(salesOrder);
            connection.commit();
            return salesOrderId;
        } catch (Exception e) {
            connection.rollback();
            throw e;
        } finally {
            connection.setAutoCommit(true);
        }
    }


    public void cancelPurchaseOrder(int purchaseOrderId) throws SQLException {
        PurchaseOrder purchaseOrder = purchaseOrderDao.findById(purchaseOrderId).orElseThrow(() -> new IllegalArgumentException("No purchase order found with ID: " + purchaseOrderId + "."));
        purchaseOrder.cancel();

        connection.setAutoCommit(false);
        try {
            purchaseOrderDao.update(purchaseOrder);
            connection.commit();
        }catch (Exception e){
            connection.rollback();
            throw e;
        }finally {
            connection.setAutoCommit(true);
        }
    }

    public void cancelSalesOrder(int salesOrderId) throws SQLException {
        SalesOrder salesOrder = salesOrderDao.findById(salesOrderId).orElseThrow(() -> new IllegalArgumentException("No sales order found with ID: "+ salesOrderId + "."));
        salesOrder.cancel();

        connection.setAutoCommit(false);
        try{
            salesOrderDao.update(salesOrder);
            connection.commit();
        }catch (Exception e){
            connection.rollback();
            throw e;
        }finally {
            connection.setAutoCommit(true);
        }

    }

    public List<Product> giveListAllProducts() throws SQLException{
        return productDao.findAll();
    }

    public List<Supplier> giveListAllSuppliers() throws SQLException{
        return supplierDao.findAll();
    }

    public List<Customer> giveListAllCustomers() throws SQLException{
        return customerDao.findAll();
    }

    public List<Bin> giveListAllBins() throws SQLException{
        return binDao.findAll();
    }

    public void adjustStock(int productId, int binId, int newQuantity) throws SQLException{
        StockItem stockItem = stockItemDao.findByProductAndBin(productId,binId).orElseThrow(()-> new IllegalArgumentException("No stockItem found with productId: " + productId + " and binId: " + binId + "."));
        Product product = stockItem.getProduct();
        Bin bin = stockItem.getBin();

        if(newQuantity == 0){
            stockItemDao.delete(productId,binId);
        }else{
            StockItem updatedStockItem = new StockItem(product,bin,newQuantity);
            stockItemDao.update(updatedStockItem);
        }


    }

    public void transferStock(int productId,int binIdFrom, int binIdTo, int quantity) throws SQLException{
        if(quantity <= 0){
            throw new IllegalArgumentException("Quantity to be moved has to be > 0.");
        }
        if(binIdFrom == binIdTo){
            throw new IllegalArgumentException("Location from and location to cannot be the same.");
        }

        StockItem stockItemFrom = stockItemDao.findByProductAndBin(productId,binIdFrom).orElseThrow(()-> new IllegalArgumentException("No stockItem found with productId: " + productId + " and binId: " + binIdFrom + "."));

        if(quantity> stockItemFrom.getQuantity()){
            throw new IllegalArgumentException("Not enough stock in bin " + binIdFrom + ": requested "+ quantity + ", available "+ stockItemFrom.getQuantity() +".");
        }

        Bin binTo = binDao.findById(binIdTo).orElseThrow(()-> new IllegalArgumentException("No bin found with id: " + binIdTo + "."));
        Optional<StockItem> stockItemToOpt = stockItemDao.findByProductAndBin(productId,binIdTo);

        connection.setAutoCommit(false);

        try{
            //happy path bron
            Product product = stockItemFrom.getProduct();
            Bin binFrom = stockItemFrom.getBin();
            int updatedQuantityFrom = stockItemFrom.getQuantity() - quantity;

            if(updatedQuantityFrom == 0){
                stockItemDao.delete(productId,binIdFrom);
            }else {
                StockItem updatedStockItemFrom = new StockItem(product,binFrom,updatedQuantityFrom);
                stockItemDao.update(updatedStockItemFrom);
            }

            //doel
            if(stockItemToOpt.isEmpty()){
                StockItem newStockItemTo = new StockItem(product,binTo,quantity);
                stockItemDao.insert(newStockItemTo);
            }else {
                StockItem stockItemTo = stockItemToOpt.get();
                int updatedQuantityTo = stockItemTo.getQuantity() + quantity;
                StockItem updatedStockItemTo = new StockItem(product,binTo,updatedQuantityTo);
                stockItemDao.update(updatedStockItemTo);
            }
            connection.commit();
        }catch (SQLException | RuntimeException e){
            connection.rollback();
            throw e;
        } finally {
            connection.setAutoCommit(true);
        }
    }

    public void receivePurchaseOrder(int orderId, int binId) throws SQLException{

        Bin binTo = binDao.findById(binId).orElseThrow(()-> new IllegalArgumentException("No bin found with id: " + binId + "."));
        PurchaseOrder order = purchaseOrderDao.findById(orderId).orElseThrow(() -> new IllegalArgumentException("No purchase order found with ID: " + orderId + "."));
        order.complete();

        connection.setAutoCommit(false);

        try{
            for(PurchaseOrderLineItem item : order.getPurchaseOrderLineItems()){
                int productId = item.getProduct().getProductId();

                if(stockItemDao.findByProductAndBin(productId,binId).isEmpty()){
                    StockItem stockItem = new StockItem(item.getProduct(),binTo,item.getQuantity());
                    stockItemDao.insert(stockItem);
                }else{
                    StockItem stockItem = stockItemDao.findByProductAndBin(productId,binId).get();
                    int updatedQuantity = stockItem.getQuantity() + item.getQuantity();
                    StockItem updatedStockItem = new StockItem(item.getProduct(),binTo,updatedQuantity);
                    stockItemDao.update(updatedStockItem);
                }

            }
            purchaseOrderDao.update(order);
            connection.commit();
        }catch (SQLException | RuntimeException e){
            connection.rollback();
            throw e;
        }finally {
            connection.setAutoCommit(true);
        }
    }

    public void shipSalesOrder(int orderId) throws SQLException{
        SalesOrder order = salesOrderDao.findById(orderId).orElseThrow(() -> new IllegalArgumentException("No sales order found with ID: " + orderId + "."));

        for(SalesOrderLineItem item : order.getSalesOrderLineItems()){
            int itemStock = checkStockLevel(item.getProduct().getProductId());
            if(item.getQuantity() > itemStock){
                throw new IllegalStateException("Not enough stock for " + item.getProduct().getName() + ": requested " + item.getQuantity() + ", available " +itemStock+ "." );
            }
        }
        order.complete();

        connection.setAutoCommit(false);
        try {
            for(SalesOrderLineItem item : order.getSalesOrderLineItems()){
                Map<Integer,Integer> quantityPerBin = pickingStrategy.pick(stockItemDao.findByProduct(item.getProduct().getProductId()),item.getQuantity());
                for(Map.Entry<Integer,Integer> pair : quantityPerBin.entrySet()){
                    StockItem stockItem = stockItemDao.findByProductAndBin(item.getProduct().getProductId(),pair.getKey()).orElseThrow();
                    int restValue = stockItem.getQuantity() - pair.getValue();
                    if(restValue == 0){
                        stockItemDao.delete(item.getProduct().getProductId(),pair.getKey());
                    }else{
                        StockItem updatedStockItem = new StockItem(item.getProduct(),stockItem.getBin(),restValue);
                        stockItemDao.update(updatedStockItem);
                    }
                }
            }
            salesOrderDao.update(order);
            connection.commit();

        } catch (SQLException | RuntimeException e) {
            connection.rollback();
            throw e;
        }finally {
            connection.setAutoCommit(true);
        }
    }
}
