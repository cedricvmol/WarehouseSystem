package com.warehouse.domain;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class LargestQuantityFirstStrategy implements PickingStrategy{



    @Override
    public Map<Integer, Integer> pick(List<StockItem> stockItems, int quantityNeeded) {

        List<StockItem> sortedStockItems = stockItems.stream().sorted(Comparator.comparing(StockItem::getQuantity).reversed()).toList();
        Map<Integer,Integer> quantityPerBin = new HashMap<>();
        int remaining = quantityNeeded;


        for(StockItem item : sortedStockItems){
            if(remaining == 0){
                break;
            }
            int takenValue = Math.min(item.getQuantity(),remaining);
            quantityPerBin.put(item.getBin().getBinId(),takenValue);
            remaining -= takenValue;
        }
        return quantityPerBin;
    }
}
