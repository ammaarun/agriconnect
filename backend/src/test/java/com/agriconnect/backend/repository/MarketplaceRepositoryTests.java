package com.agriconnect.backend.repository;

import com.agriconnect.backend.entity.Category;
import com.agriconnect.backend.entity.FarmerProfile;
import com.agriconnect.backend.entity.Order;
import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.entity.User;
import com.agriconnect.backend.enums.AccountStatus;
import com.agriconnect.backend.enums.ApprovalStatus;
import com.agriconnect.backend.enums.FarmingType;
import com.agriconnect.backend.enums.MeasurementUnit;
import com.agriconnect.backend.enums.OrderStatus;
import com.agriconnect.backend.enums.PaymentMethod;
import com.agriconnect.backend.enums.Role;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class MarketplaceRepositoryTests {

    @Autowired
    private UserRepository userRepository;
    @Autowired
    private FarmerProfileRepository farmerProfileRepository;
    @Autowired
    private CategoryRepository categoryRepository;
    @Autowired
    private ProductRepository productRepository;
    @Autowired
    private OrderRepository orderRepository;

    @Test
    void userEmailLookupIsCaseInsensitive() {
        String unique = "repo-user-" + UUID.randomUUID() + "@test.com";
        User user = new User();
        user.setEmail(unique.toLowerCase());
        user.setPasswordHash("hash");
        user.setFullName("Repo Consumer");
        user.setRole(Role.CONSUMER);
        user.setStatus(AccountStatus.ACTIVE);
        userRepository.saveAndFlush(user);

        assertThat(userRepository.existsByEmail(unique.toUpperCase())).isTrue();
        assertThat(userRepository.findByEmail(unique.toUpperCase())).isPresent();
    }

    @Test
    void publicCatalogSpecificationFiltersApprovedActiveProductsOnly() {
        User farmerUser = new User();
        farmerUser.setEmail("repo-farmer-" + UUID.randomUUID() + "@test.com");
        farmerUser.setPasswordHash("hash");
        farmerUser.setFullName("Farmer Repo");
        farmerUser.setRole(Role.FARMER);
        farmerUser.setStatus(AccountStatus.ACTIVE);
        farmerUser = userRepository.saveAndFlush(farmerUser);

        FarmerProfile farmer = new FarmerProfile();
        farmer.setUser(farmerUser);
        farmer.setFarmName("Repo Harvest Farm");
        farmer.setCity("Mysuru");
        farmer.setState("Karnataka");
        farmer.setApprovalStatus(ApprovalStatus.APPROVED);
        farmer = farmerProfileRepository.saveAndFlush(farmer);

        String slug = "repo-cat-" + UUID.randomUUID();
        Category category = new Category();
        category.setName("Repo Cat " + UUID.randomUUID());
        category.setSlug(slug);
        category.setActive(true);
        category = categoryRepository.saveAndFlush(category);

        Product visible = buildProduct(farmer, category, "Fresh Repo Tomatoes", "50.00", ApprovalStatus.APPROVED, true);
        Product hiddenPending = buildProduct(farmer, category, "Pending Repo Carrots", "40.00", ApprovalStatus.PENDING, true);
        Product hiddenInactive = buildProduct(farmer, category, "Deleted Repo Beans", "30.00", ApprovalStatus.APPROVED, false);
        productRepository.saveAndFlush(visible);
        productRepository.saveAndFlush(hiddenPending);
        productRepository.saveAndFlush(hiddenInactive);

        Page<Product> page = productRepository.findAll(
                ProductSpecifications.publicCatalog("repo", null, slug, null, null, null, true),
                PageRequest.of(0, 10));

        assertThat(page.getContent())
                .extracting(Product::getName)
                .containsExactly("Fresh Repo Tomatoes");
    }

    @Test
    void orderRepositoryFindsByIdempotencyKeyAndSumsNonCancelledSpend() {
        User buyer = new User();
        buyer.setEmail("repo-buyer-" + UUID.randomUUID() + "@test.com");
        buyer.setPasswordHash("hash");
        buyer.setFullName("Buyer Repo");
        buyer.setRole(Role.CONSUMER);
        buyer.setStatus(AccountStatus.ACTIVE);
        buyer = userRepository.saveAndFlush(buyer);

        Order placed = buildOrder(buyer, "ORD-REPO-1-" + UUID.randomUUID().toString().substring(0, 8),
                OrderStatus.PLACED, "350.00", "idem-repo-1");
        Order cancelled = buildOrder(buyer, "ORD-REPO-2-" + UUID.randomUUID().toString().substring(0, 8),
                OrderStatus.CANCELLED, "900.00", "idem-repo-2");
        orderRepository.saveAndFlush(placed);
        orderRepository.saveAndFlush(cancelled);

        assertThat(orderRepository.findByUserIdAndIdempotencyKey(buyer.getId(), "idem-repo-1")).isPresent();
        assertThat(orderRepository.sumTotalSpentByUserId(buyer.getId(), OrderStatus.CANCELLED))
                .isEqualByComparingTo("350.00");
    }

    private Product buildProduct(FarmerProfile farmer, Category category, String name,
                                 String price, ApprovalStatus status, boolean active) {
        Product p = new Product();
        p.setFarmer(farmer);
        p.setCategory(category);
        p.setName(name);
        p.setPrice(new BigDecimal(price));
        p.setUnit(MeasurementUnit.KG);
        p.setAvailableQuantity(new BigDecimal("10.00"));
        p.setFarmingType(FarmingType.ORGANIC);
        p.setApprovalStatus(status);
        p.setActive(active);
        return p;
    }

    private Order buildOrder(User buyer, String orderNumber, OrderStatus status,
                             String total, String idempotencyKey) {
        Order order = new Order();
        order.setUser(buyer);
        order.setOrderNumber(orderNumber);
        order.setPaymentMethod(PaymentMethod.COD);
        order.setStatus(status);
        order.setSubtotal(new BigDecimal(total));
        order.setDeliveryCharge(BigDecimal.ZERO);
        order.setTotalAmount(new BigDecimal(total));
        order.setShippingName("Buyer Repo");
        order.setShippingPhone("9876543210");
        order.setShippingAddressLine1("12 Farm Rd");
        order.setShippingCity("Bengaluru");
        order.setShippingState("Karnataka");
        order.setShippingPincode("560001");
        order.setIdempotencyKey(idempotencyKey);
        return order;
    }
}
