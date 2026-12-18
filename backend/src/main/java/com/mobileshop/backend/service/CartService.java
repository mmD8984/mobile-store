package com.mobileshop.backend.service;

import com.mobileshop.backend.entity.*;
import com.mobileshop.backend.exception.AppException;
import com.mobileshop.backend.repository.*;
import com.mobileshop.backend.security.StoreScopeGuard;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/**
 * CN 10, CN 23 & CN 40: Quản lý Giỏ hàng Bền vững theo Tài khoản,
 * đồng bộ giá Giờ vàng Flash Sale và Gợi ý Mua kèm Trợ giá Phụ kiện (Cross-selling Combo).
 */
@Service
@RequiredArgsConstructor
public class CartService {

    private final CartRepository cartRepository;
    private final CartItemRepository cartItemRepository;
    private final ProductSkuRepository productSkuRepository;
    private final StoreInventoryRepository storeInventoryRepository;
    private final CrossSellComboRepository crossSellComboRepository;
    private final FlashSaleItemRepository flashSaleItemRepository;
    private final StoreScopeGuard storeScopeGuard;

    @Data
    public static class AddCartItemRequest {
        @NotNull(message = "Mã biến thể SKU là bắt buộc")
        private Long skuId;

        @Min(value = 1, message = "Số lượng thêm vào giỏ phải tối thiểu là 1")
        private int quantity = 1;

        private Long crossSellComboId;
    }

    @Data
    public static class AddComboBundleRequest {
        @NotNull(message = "Mã biến thể sản phẩm chính là bắt buộc")
        private Long mainSkuId;

        @Min(value = 1, message = "Số lượng sản phẩm chính tối thiểu là 1")
        private int mainQuantity = 1;

        @NotEmpty(message = "Vui lòng chọn ít nhất 1 phụ kiện mua kèm ưu đãi")
        private List<Long> comboIds;
    }

    @Data
    public static class UpdateCartItemQuantityRequest {
        @Min(value = 0, message = "Số lượng không hợp lệ")
        private int quantity;
    }

    @Data
    public static class ToggleSelectRequest {
        @NotNull(message = "Trạng thái chọn không được để trống")
        private Boolean selected;
    }

    @Data
    public static class BatchSkuIdsRequest {
        @NotEmpty(message = "Danh sách SKU không được để trống")
        private List<Long> skuIds;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CartItemDto {
        private Long id;
        private Long skuId;
        private Long productId;
        private String productSlug;
        private String productName;
        private String brandName;
        private String skuName;
        private String skuCode;
        private Map<String, Object> variantAttributes;
        private String productType;
        private Boolean requiresSerial;
        private BigDecimal unitPrice;
        private BigDecimal regularSalePrice;
        private BigDecimal listPrice;
        private Integer quantity;
        private Boolean selected;
        private String thumbnailUrl;
        private Long chainAvailableQuantity;
        private Boolean isDiscontinued;
        private Boolean insufficientStock;
        private Long crossSellComboId;
        private Boolean isComboDiscountApplied;
        private BigDecimal comboSavingsAmount;
        private Boolean isFlashSaleApplied;
        private BigDecimal lineSubtotal;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CartDto {
        private Long cartId;
        private Long userId;
        private List<CartItemDto> items;
        private Integer totalItemsCount;
        private Integer selectedItemsCount;
        private BigDecimal selectedSubtotal;
        private BigDecimal selectedComboSavings;
        private BigDecimal selectedSavings;
    }

    @Transactional
    public CartDto getMyCart(User currentUser) {
        storeScopeGuard.requireAuthenticated(currentUser);
        Cart cart = getOrCreateCart(currentUser.getId());
        return buildCartDto(cart);
    }

    @Transactional
    public CartDto addItem(User currentUser, AddCartItemRequest req) {
        storeScopeGuard.requireAuthenticated(currentUser);
        Cart cart = getOrCreateCart(currentUser.getId());
        addOrIncrementCartRow(cart, req.getSkuId(), req.getQuantity(), req.getCrossSellComboId());
        return buildCartDto(cart);
    }

    /**
     * CN 23 Bước 5-6: Thêm đồng thời máy chính và các phụ kiện mua kèm trợ giá vào giỏ hàng.
     */
    @Transactional
    public CartDto addComboBundle(User currentUser, AddComboBundleRequest req) {
        storeScopeGuard.requireAuthenticated(currentUser);
        ProductSku mainSku = productSkuRepository.findByIdWithProduct(req.getMainSkuId())
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy biến thể máy chính."));

        List<CrossSellCombo> combos = crossSellComboRepository.findByIdInWithCompanion(req.getComboIds());
        if (combos.isEmpty()) {
            throw new AppException(HttpStatus.NOT_FOUND, "COMBO_NOT_FOUND", "Không tìm thấy cấu hình phụ kiện mua kèm.");
        }

        for (CrossSellCombo combo : combos) {
            if (!Boolean.TRUE.equals(combo.getIsActive())
                    || !combo.getMainProductId().equals(mainSku.getProduct().getId())) {
                throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_COMBO_FOR_MAIN_PRODUCT",
                        "Phụ kiện mua kèm không thuộc danh sách ưu đãi của sản phẩm '" + mainSku.getProduct().getName() + "'.");
            }
        }

        Cart cart = getOrCreateCart(currentUser.getId());
        addOrIncrementCartRow(cart, mainSku.getId(), req.getMainQuantity(), null);
        for (CrossSellCombo combo : combos) {
            addOrIncrementCartRow(cart, combo.getCompanionSku().getId(), 1, combo.getId());
        }
        return buildCartDto(cart);
    }

    @Transactional
    public CartDto updateItemQuantity(User currentUser, Long skuId, int quantity) {
        storeScopeGuard.requireAuthenticated(currentUser);
        Cart cart = getOrCreateCart(currentUser.getId());
        CartItem item = findFirstRowBySkuId(cart.getId(), skuId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "CART_ITEM_NOT_FOUND",
                        "Không tìm thấy sản phẩm này trong giỏ hàng."));

        return updateCartItemRowInternal(cart, item, quantity);
    }

    @Transactional
    public CartDto updateCartItemRowById(User currentUser, Long cartItemId, int quantity) {
        storeScopeGuard.requireAuthenticated(currentUser);
        Cart cart = getOrCreateCart(currentUser.getId());
        CartItem item = cartItemRepository.findByIdAndCartId(cartItemId, cart.getId())
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "CART_ITEM_NOT_FOUND",
                        "Không tìm thấy dòng sản phẩm trong giỏ hàng."));
        return updateCartItemRowInternal(cart, item, quantity);
    }

    @Transactional
    public CartDto toggleSelectItem(User currentUser, Long skuId, boolean selected) {
        storeScopeGuard.requireAuthenticated(currentUser);
        Cart cart = getOrCreateCart(currentUser.getId());
        CartItem item = findFirstRowBySkuId(cart.getId(), skuId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "CART_ITEM_NOT_FOUND",
                        "Không tìm thấy sản phẩm trong giỏ hàng."));
        item.setIsSelected(selected);
        cartItemRepository.save(item);
        return buildCartDto(cart);
    }

    @Transactional
    public CartDto toggleSelectItemRowById(User currentUser, Long cartItemId, boolean selected) {
        storeScopeGuard.requireAuthenticated(currentUser);
        Cart cart = getOrCreateCart(currentUser.getId());
        CartItem item = cartItemRepository.findByIdAndCartId(cartItemId, cart.getId())
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "CART_ITEM_NOT_FOUND",
                        "Không tìm thấy dòng sản phẩm trong giỏ hàng."));
        item.setIsSelected(selected);
        cartItemRepository.save(item);
        return buildCartDto(cart);
    }

    @Transactional
    public CartDto toggleSelectAll(User currentUser, boolean selected) {
        storeScopeGuard.requireAuthenticated(currentUser);
        Cart cart = getOrCreateCart(currentUser.getId());
        List<CartItem> items = cartItemRepository.findAllByCartIdWithSkuAndProduct(cart.getId());
        for (CartItem item : items) {
            item.setIsSelected(selected);
        }
        cartItemRepository.saveAll(items);
        return buildCartDto(cart);
    }

    @Transactional
    public CartDto selectOnlySkuSubset(User currentUser, List<Long> targetSkuIds) {
        storeScopeGuard.requireAuthenticated(currentUser);
        Cart cart = getOrCreateCart(currentUser.getId());
        Set<Long> targetSet = new HashSet<>(targetSkuIds);
        List<CartItem> items = cartItemRepository.findAllByCartIdWithSkuAndProduct(cart.getId());
        for (CartItem item : items) {
            item.setIsSelected(targetSet.contains(item.getSku().getId()));
        }
        cartItemRepository.saveAll(items);
        return buildCartDto(cart);
    }

    @Transactional
    public CartDto removeItem(User currentUser, Long skuId) {
        storeScopeGuard.requireAuthenticated(currentUser);
        Cart cart = getOrCreateCart(currentUser.getId());
        findFirstRowBySkuId(cart.getId(), skuId).ifPresent(cartItemRepository::delete);
        return buildCartDto(cart);
    }

    @Transactional
    public CartDto removeCartItemRowById(User currentUser, Long cartItemId) {
        storeScopeGuard.requireAuthenticated(currentUser);
        Cart cart = getOrCreateCart(currentUser.getId());
        cartItemRepository.findByIdAndCartId(cartItemId, cart.getId()).ifPresent(cartItemRepository::delete);
        return buildCartDto(cart);
    }

    @Transactional
    public CartDto removeItemsBatch(User currentUser, List<Long> skuIds) {
        storeScopeGuard.requireAuthenticated(currentUser);
        Cart cart = getOrCreateCart(currentUser.getId());
        if (skuIds != null && !skuIds.isEmpty()) {
            cartItemRepository.deleteByCartIdAndSkuIds(cart.getId(), skuIds);
        }
        return buildCartDto(cart);
    }

    @Transactional
    public CartDto clearCart(User currentUser) {
        storeScopeGuard.requireAuthenticated(currentUser);
        Cart cart = getOrCreateCart(currentUser.getId());
        cartItemRepository.deleteByCartId(cart.getId());
        return buildCartDto(cart);
    }

    public Cart getOrCreateCart(Long userId) {
        return cartRepository.findByUserId(userId)
                .orElseGet(() -> cartRepository.save(Cart.builder().userId(userId).build()));
    }

    public static BigDecimal computeComboUnitPrice(BigDecimal basePrice, CrossSellCombo combo) {
        if (combo == null || !Boolean.TRUE.equals(combo.getIsActive())) {
            return basePrice;
        }
        String type = combo.getDiscountType() != null ? combo.getDiscountType().toUpperCase(Locale.ROOT) : "PERCENTAGE";
        BigDecimal val = combo.getDiscountValue() != null ? combo.getDiscountValue() : BigDecimal.ZERO;
        BigDecimal discounted;
        if ("PERCENTAGE".equals(type)) {
            BigDecimal off = basePrice.multiply(val).divide(new BigDecimal("100"), 0, RoundingMode.HALF_UP);
            discounted = basePrice.subtract(off);
        } else if ("FIXED_AMOUNT".equals(type)) {
            discounted = basePrice.subtract(val);
        } else if ("COMBO_PRICE".equals(type)) {
            discounted = val;
        } else {
            discounted = basePrice;
        }
        return discounted.max(BigDecimal.ZERO).min(basePrice).setScale(2, RoundingMode.HALF_UP);
    }

    private void addOrIncrementCartRow(Cart cart, Long skuId, int deltaQty, Long comboId) {
        ProductSku sku = productSkuRepository.findByIdWithProduct(skuId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "SKU_NOT_FOUND",
                        "Không tìm thấy biến thể sản phẩm SKU #" + skuId));

        if (!Boolean.TRUE.equals(sku.getIsActive()) || !Boolean.TRUE.equals(sku.getProduct().getIsActive())) {
            throw new AppException(HttpStatus.BAD_REQUEST, "SKU_INACTIVE",
                    "Biến thể sản phẩm này hiện đã ngừng kinh doanh.");
        }

        long chainAvail = Optional.ofNullable(storeInventoryRepository.sumAvailableQuantityBySkuId(sku.getId())).orElse(0L);
        if (chainAvail <= 0) {
            throw new AppException(HttpStatus.CONFLICT, "OUT_OF_STOCK",
                    "Sản phẩm '" + sku.getName() + "' hiện đã hết hàng trên toàn chuỗi.");
        }

        List<CartItem> allRows = cartItemRepository.findAllByCartIdWithSkuAndProduct(cart.getId());
        int currentTotalSkuInCart = allRows.stream()
                .filter(ci -> ci.getSku().getId().equals(skuId))
                .mapToInt(CartItem::getQuantity)
                .sum();

        if (currentTotalSkuInCart + deltaQty > chainAvail) {
            throw new AppException(HttpStatus.CONFLICT, "INSUFFICIENT_CHAIN_STOCK",
                    "Tổng số lượng trong giỏ (" + (currentTotalSkuInCart + deltaQty)
                            + ") vượt quá tồn kho khả dụng toàn chuỗi (" + chainAvail + " sản phẩm).");
        }

        Optional<CartItem> existingOpt = comboId == null
                ? cartItemRepository.findByCartIdAndSkuIdWithoutCombo(cart.getId(), skuId)
                : cartItemRepository.findByCartIdAndSkuIdWithCombo(cart.getId(), skuId, comboId);

        if (existingOpt.isPresent()) {
            CartItem existing = existingOpt.get();
            existing.setQuantity(existing.getQuantity() + deltaQty);
            existing.setIsSelected(true);
            cartItemRepository.save(existing);
        } else {
            cartItemRepository.save(CartItem.builder()
                    .cartId(cart.getId())
                    .sku(sku)
                    .quantity(deltaQty)
                    .isSelected(true)
                    .crossSellComboId(comboId)
                    .build());
        }
    }

    private CartDto updateCartItemRowInternal(Cart cart, CartItem item, int nextQuantity) {
        if (nextQuantity <= 0) {
            cartItemRepository.delete(item);
            return buildCartDto(cart);
        }

        Long skuId = item.getSku().getId();
        long chainAvail = Optional.ofNullable(storeInventoryRepository.sumAvailableQuantityBySkuId(skuId)).orElse(0L);
        List<CartItem> allRows = cartItemRepository.findAllByCartIdWithSkuAndProduct(cart.getId());
        int otherRowsQty = allRows.stream()
                .filter(ci -> ci.getSku().getId().equals(skuId) && !ci.getId().equals(item.getId()))
                .mapToInt(CartItem::getQuantity)
                .sum();

        if (otherRowsQty + nextQuantity > chainAvail) {
            throw new AppException(HttpStatus.CONFLICT, "INSUFFICIENT_CHAIN_STOCK",
                    "Số lượng yêu cầu vượt quá tổng tồn khả dụng toàn chuỗi (" + chainAvail + " sản phẩm).");
        }

        item.setQuantity(nextQuantity);
        cartItemRepository.save(item);
        return buildCartDto(cart);
    }

    private Optional<CartItem> findFirstRowBySkuId(Long cartId, Long skuId) {
        Optional<CartItem> noCombo = cartItemRepository.findByCartIdAndSkuIdWithoutCombo(cartId, skuId);
        if (noCombo.isPresent()) return noCombo;
        return cartItemRepository.findAllByCartIdWithSkuAndProduct(cartId).stream()
                .filter(ci -> ci.getSku().getId().equals(skuId))
                .findFirst();
    }

    private CartDto buildCartDto(Cart cart) {
        List<CartItem> rows = cartItemRepository.findAllByCartIdWithSkuAndProduct(cart.getId());
        if (rows.isEmpty()) {
            return CartDto.builder()
                    .cartId(cart.getId())
                    .userId(cart.getUserId())
                    .items(List.of())
                    .totalItemsCount(0)
                    .selectedItemsCount(0)
                    .selectedSubtotal(BigDecimal.ZERO)
                    .selectedComboSavings(BigDecimal.ZERO)
                    .selectedSavings(BigDecimal.ZERO)
                    .build();
        }

        List<Long> skuIds = rows.stream().map(r -> r.getSku().getId()).distinct().toList();
        Map<Long, Long> availBySku = new HashMap<>();
        for (Object[] row : storeInventoryRepository.sumAvailableQuantityGroupBySkuId(skuIds)) {
            availBySku.put(((Number) row[0]).longValue(), row[1] != null ? ((Number) row[1]).longValue() : 0L);
        }

        Instant now = Instant.now();
        Map<Long, FlashSaleItem> flashBySku = new HashMap<>();
        for (FlashSaleItem fi : flashSaleItemRepository.findActiveFlashItemsForSkuIds(skuIds, now)) {
            flashBySku.putIfAbsent(fi.getSku().getId(), fi);
        }

        Set<Long> comboIds = rows.stream()
                .map(CartItem::getCrossSellComboId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, CrossSellCombo> comboMap = comboIds.isEmpty()
                ? Map.of()
                : crossSellComboRepository.findByIdInWithCompanion(comboIds).stream()
                        .collect(Collectors.toMap(CrossSellCombo::getId, c -> c));

        // Tập hợp các sản phẩm chính đang được tích chọn trong giỏ (phục vụ kiểm tra điều kiện trợ giá Combo CN 23)
        Set<Long> selectedProductIds = rows.stream()
                .filter(ci -> Boolean.TRUE.equals(ci.getIsSelected())
                        && Boolean.TRUE.equals(ci.getSku().getIsActive())
                        && Boolean.TRUE.equals(ci.getSku().getProduct().getIsActive()))
                .map(ci -> ci.getSku().getProduct().getId())
                .collect(Collectors.toSet());

        Map<Long, Integer> totalRequestedBySku = rows.stream()
                .collect(Collectors.groupingBy(ci -> ci.getSku().getId(), Collectors.summingInt(CartItem::getQuantity)));

        List<CartItemDto> itemDtos = new ArrayList<>();
        int totalQty = 0;
        int selectedQty = 0;
        BigDecimal selectedSub = BigDecimal.ZERO;
        BigDecimal selectedComboSavings = BigDecimal.ZERO;
        BigDecimal selectedListTotal = BigDecimal.ZERO;

        for (CartItem ci : rows) {
            ProductSku sku = ci.getSku();
            Product prod = sku.getProduct();
            long avail = availBySku.getOrDefault(sku.getId(), 0L);
            boolean discontinued = !Boolean.TRUE.equals(sku.getIsActive()) || !Boolean.TRUE.equals(prod.getIsActive());
            boolean insufficient = discontinued || totalRequestedBySku.getOrDefault(sku.getId(), ci.getQuantity()) > avail;

            BigDecimal regularPrice = sku.getSalePrice();
            BigDecimal listPrice = sku.getListPrice().compareTo(regularPrice) > 0 ? sku.getListPrice() : regularPrice;
            BigDecimal effectiveUnitPrice = regularPrice;
            BigDecimal lineSub;
            BigDecimal comboSavings = BigDecimal.ZERO;
            boolean comboApplied = false;
            boolean flashApplied = false;

            if (ci.getCrossSellComboId() != null) {
                CrossSellCombo combo = comboMap.get(ci.getCrossSellComboId());
                if (combo != null && Boolean.TRUE.equals(combo.getIsActive())
                        && selectedProductIds.contains(combo.getMainProductId())) {
                    BigDecimal comboUnit = computeComboUnitPrice(regularPrice, combo);
                    int eligibleQty = Math.min(ci.getQuantity(), Math.max(1, combo.getMaxQuantityPerOrder()));
                    int regularQty = ci.getQuantity() - eligibleQty;
                    lineSub = comboUnit.multiply(BigDecimal.valueOf(eligibleQty))
                            .add(regularPrice.multiply(BigDecimal.valueOf(regularQty)));
                    comboSavings = regularPrice.multiply(BigDecimal.valueOf(ci.getQuantity())).subtract(lineSub).max(BigDecimal.ZERO);
                    comboApplied = comboSavings.compareTo(BigDecimal.ZERO) > 0;
                    effectiveUnitPrice = eligibleQty == ci.getQuantity()
                            ? comboUnit
                            : lineSub.divide(BigDecimal.valueOf(ci.getQuantity()), 2, RoundingMode.HALF_UP);
                } else {
                    lineSub = regularPrice.multiply(BigDecimal.valueOf(ci.getQuantity()));
                }
            } else {
                FlashSaleItem fi = flashBySku.get(sku.getId());
                if (fi != null && fi.getFlashSalePrice().compareTo(regularPrice) < 0
                        && ci.getQuantity() <= fi.getMaxPerCustomer()
                        && (fi.getQuotaQuantity() - fi.getSoldQuantity()) >= ci.getQuantity()) {
                    effectiveUnitPrice = fi.getFlashSalePrice();
                    flashApplied = true;
                }
                lineSub = effectiveUnitPrice.multiply(BigDecimal.valueOf(ci.getQuantity()));
            }

            totalQty += ci.getQuantity();
            if (Boolean.TRUE.equals(ci.getIsSelected()) && !discontinued) {
                selectedQty += ci.getQuantity();
                selectedSub = selectedSub.add(lineSub);
                selectedComboSavings = selectedComboSavings.add(comboSavings);
                selectedListTotal = selectedListTotal.add(listPrice.multiply(BigDecimal.valueOf(ci.getQuantity())));
            }

            itemDtos.add(CartItemDto.builder()
                    .id(ci.getId())
                    .skuId(sku.getId())
                    .productId(prod.getId())
                    .productSlug(prod.getSlug())
                    .productName(prod.getName())
                    .brandName(prod.getBrand().getName())
                    .skuName(sku.getName())
                    .skuCode(sku.getSkuCode())
                    .variantAttributes(sku.getVariantAttributes() != null ? sku.getVariantAttributes() : Map.of())
                    .productType(prod.getProductType())
                    .requiresSerial(prod.getRequiresSerial())
                    .unitPrice(effectiveUnitPrice)
                    .regularSalePrice(regularPrice)
                    .listPrice(listPrice)
                    .quantity(ci.getQuantity())
                    .selected(ci.getIsSelected())
                    .thumbnailUrl(sku.getThumbnailUrl() != null ? sku.getThumbnailUrl() : prod.getThumbnailUrl())
                    .chainAvailableQuantity(avail)
                    .isDiscontinued(discontinued)
                    .insufficientStock(insufficient)
                    .crossSellComboId(ci.getCrossSellComboId())
                    .isComboDiscountApplied(comboApplied)
                    .comboSavingsAmount(comboSavings)
                    .isFlashSaleApplied(flashApplied)
                    .lineSubtotal(lineSub)
                    .build());
        }

        return CartDto.builder()
                .cartId(cart.getId())
                .userId(cart.getUserId())
                .items(itemDtos)
                .totalItemsCount(totalQty)
                .selectedItemsCount(selectedQty)
                .selectedSubtotal(selectedSub)
                .selectedComboSavings(selectedComboSavings)
                .selectedSavings(selectedListTotal.subtract(selectedSub).max(BigDecimal.ZERO))
                .build();
    }
}
