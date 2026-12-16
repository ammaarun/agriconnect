package com.agriconnect.backend.service;

import com.agriconnect.backend.entity.FarmerOrder;
import com.agriconnect.backend.entity.InventoryTransaction;
import com.agriconnect.backend.entity.OrderItem;
import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.entity.User;
import com.agriconnect.backend.enums.InventoryTransactionType;
import com.agriconnect.backend.repository.InventoryTransactionRepository;
import com.agriconnect.backend.repository.ProductRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class StockRestorationService {

    private final ProductRepository productRepository;
    private final InventoryTransactionRepository inventoryTransactionRepository;

    public StockRestorationService(ProductRepository productRepository,
                                   InventoryTransactionRepository inventoryTransactionRepository) {
        this.productRepository = productRepository;
        this.inventoryTransactionRepository = inventoryTransactionRepository;
    }

    @Transactional
    public void restoreFarmerOrderStock(FarmerOrder farmerOrder, User actor, String note) {
        List<OrderItem> items = farmerOrder.getItems();
        if (items.isEmpty()) {
            return;
        }

        List<UUID> sortedProductIds = items.stream()
                .map(i -> i.getProduct().getId())
                .distinct()
                .sorted()
                .toList();

        Map<UUID, Product> lockedProducts = productRepository.findAllByIdInForUpdate(sortedProductIds).stream()
                .collect(Collectors.toMap(Product::getId, Function.identity()));

        List<InventoryTransaction> restorations = new ArrayList<>();
        for (OrderItem item : items) {
            Product product = lockedProducts.get(item.getProduct().getId());
            BigDecimal restoredQty = product.getAvailableQuantity().add(item.getQuantity());
            product.setAvailableQuantity(restoredQty);
            productRepository.save(product);

            InventoryTransaction tx = new InventoryTransaction();
            tx.setProduct(product);
            tx.setFarmerOrder(farmerOrder);
            tx.setType(InventoryTransactionType.CANCELLATION_RESTORE);
            tx.setQuantityChange(item.getQuantity());
            tx.setQuantityAfter(restoredQty);
            tx.setNote(note);
            tx.setCreatedBy(actor);
            restorations.add(tx);
        }

        inventoryTransactionRepository.saveAll(restorations);
    }
}
