package com.warehouse.domain;

import java.time.LocalDateTime;
import java.util.List;

public class PurchaseOrder {

    private int purchaseOrderId;
    private Supplier supplier;
    private LocalDateTime orderDate;
    private OrderStatus orderStatus;
    private final List<PurchaseOrderLineItem> purchaseOrderLineItems;

    public PurchaseOrder(int purchaseOrderId,Supplier supplier,LocalDateTime orderDate,OrderStatus orderStatus,List<PurchaseOrderLineItem> purchaseOrderLineItems){
        if(purchaseOrderLineItems == null || purchaseOrderLineItems.isEmpty()) throw new IllegalArgumentException("There are no line items in your purchase order.");
        if(supplier == null) throw new IllegalArgumentException("You don't have a valid supplier for this order");
        this.purchaseOrderId = purchaseOrderId;
        this.supplier = supplier;
        this.orderDate = orderDate;
        this.orderStatus = orderStatus;
        this.purchaseOrderLineItems = List.copyOf(purchaseOrderLineItems);
    }

    public PurchaseOrder(Supplier supplier, List<PurchaseOrderLineItem> purchaseOrderLineItems){
        this(0,supplier,LocalDateTime.now(),OrderStatus.OPEN,purchaseOrderLineItems);
    }


    public int getPurchaseOrderId() {
        return purchaseOrderId;
    }

    public Supplier getSupplier() {
        return supplier;
    }

    public LocalDateTime getOrderDate() {
        return orderDate;
    }

    public OrderStatus getOrderStatus(){
        return orderStatus;
    }

    public List<PurchaseOrderLineItem> getPurchaseOrderLineItems() {
        return purchaseOrderLineItems;
    }

    public void cancel(){
        if(this.orderStatus != OrderStatus.OPEN){
            throw new IllegalStateException("Order is already " + this.orderStatus + ".");
        }
        this.orderStatus = OrderStatus.CANCELLED;
    }

    public void complete(){
        if(this.orderStatus != OrderStatus.OPEN){
            throw new IllegalStateException("Order is already " + this.orderStatus + ".");
        }
        this.orderStatus = OrderStatus.COMPLETED;
    }
}
