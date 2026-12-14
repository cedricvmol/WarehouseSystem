package com.warehouse.domain;

import java.util.List;
import java.util.Map;

public interface PickingStrategy {
    Map<Integer,Integer> pick(List<StockItem> stockItems, int quantityNeeded);
}
