package com.mobileshop.backend.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mobileshop.backend.dto.response.*;
import com.mobileshop.backend.entity.*;
import com.mobileshop.backend.exception.AppException;
import com.mobileshop.backend.repository.*;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Mục 2.4 & CN 05, 06, 07, 21, 22, 23:
 * Dịch vụ Danh mục Sản phẩm thực thi Lọc đa tiêu chí, Lọc động JSONB GIN (@>),
 * Lọc tương thích dòng máy, Sắp xếp và Phân trang trực tiếp dưới CSDL PostgreSQL.
 * Nạp dữ liệu liên quan theo lô (batch hydration) để triệt tiêu hoàn toàn N+1 query.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CatalogService {

    private static final Pattern SAFE_JSONB_KEY_PATTERN = Pattern.compile("^[a-zA-Z0-9_]{1,50}$");
    private static final Pattern INTEGER_LITERAL_PATTERN = Pattern.compile("^-?\\d{1,12}$");
    private static final DateTimeFormatter REVIEW_DATE_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.of("Asia/Ho_Chi_Minh"));

    private final ProductRepository productRepository;
    private final ProductSkuRepository productSkuRepository;
    private final ProductImageRepository productImageRepository;
    private final CategoryRepository categoryRepository;
    private final BrandRepository brandRepository;
    private final StoreInventoryRepository storeInventoryRepository;
    private final DeviceModelRepository deviceModelRepository;
    private final AccessoryDeviceCompatibilityRepository compatibilityRepository;
    private final CrossSellComboRepository crossSellComboRepository;
    private final FlashSaleItemRepository flashSaleItemRepository;
    private final ProductReviewRepository productReviewRepository;
    private final ProductReviewMediaRepository productReviewMediaRepository;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @PersistenceContext
    private EntityManager entityManager;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PagedProductResult {
        private List<ProductResponse> items;
        private int page;
        private int size;
        private int totalElements;
        private int totalPages;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DeviceModelDto {
        private Long id;
        private Long brandId;
        private String brandName;
        private String brandSlug;
        private Long productId;
        private String modelName;
        private String slug;
        private Short releaseYear;
        private Boolean isActive;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CrossSellComboDto {
        private Long comboId;
        private Long mainProductId;
        private Long companionSkuId;
        private Long companionProductId;
        private String companionProductName;
        private String companionProductSlug;
        private String companionSkuCode;
        private String companionSkuName;
        private String thumbnailUrl;
        private BigDecimal originalPrice;
        private String discountType;
        private BigDecimal discountValue;
        private BigDecimal comboUnitPrice;
        private BigDecimal savingsAmount;
        private Short maxQuantityPerOrder;
        private Long availableQuantity;
        private Short displayOrder;
        private Boolean isActive;
    }

    public List<CategoryResponse> getAllCategories() {
        List<Category> list = categoryRepository.findByIsActiveTrueOrderByDisplayOrderAscIdAsc();
        Map<Long, String> nameById = list.stream()
                .collect(Collectors.toMap(Category::getId, Category::getName));

        // Đếm số lượng sản phẩm active theo category_id trong 1 câu SQL duy nhất
        @SuppressWarnings("unchecked")
        List<Object[]> countRows = entityManager.createNativeQuery("""
                SELECT p.category_id, COUNT(p.id)
                FROM products p
                JOIN brands b ON b.id = p.brand_id AND b.is_active = TRUE
                WHERE p.is_active = TRUE
                GROUP BY p.category_id
                """).getResultList();

        Map<Long, Long> directCountByCatId = new HashMap<>();
        for (Object[] row : countRows) {
            directCountByCatId.put(((Number) row[0]).longValue(), ((Number) row[1]).longValue());
        }

        return list.stream()
                .map(c -> {
                    long count = directCountByCatId.getOrDefault(c.getId(), 0L);
                    if (c.getParentId() == null) {
                        for (Category child : list) {
                            if (c.getId().equals(child.getParentId())) {
                                count += directCountByCatId.getOrDefault(child.getId(), 0L);
                            }
                        }
                    }
                    return CategoryResponse.builder()
                            .id(c.getId())
                            .parentId(c.getParentId())
                            .parentName(c.getParentId() != null ? nameById.get(c.getParentId()) : null)
                            .name(c.getName())
                            .slug(c.getSlug())
                            .description(c.getDescription())
                            .iconUrl(c.getIconUrl())
                            .specFilterTemplate(c.getSpecFilterTemplate() != null ? c.getSpecFilterTemplate() : List.of())
                            .displayOrder(c.getDisplayOrder())
                            .isActive(c.getIsActive())
                            .productCount(count)
                            .build();
                })
                .toList();
    }

    public List<BrandResponse> getAllBrands() {
        return brandRepository.findByIsActiveTrueOrderByDisplayOrderAscIdAsc()
                .stream()
                .map(b -> BrandResponse.builder()
                        .id(b.getId())
                        .name(b.getName())
                        .slug(b.getSlug())
                        .logoUrl(b.getLogoUrl())
                        .description(b.getDescription())
                        .displayOrder(b.getDisplayOrder())
                        .isActive(b.getIsActive())
                        .build())
                .toList();
    }

    public List<DeviceModelDto> getActiveDeviceModels(String brandSlug) {
        String cleanBrand = brandSlug != null ? brandSlug.trim().toLowerCase(Locale.ROOT) : "";
        return deviceModelRepository.findAllActiveWithBrand()
                .stream()
                .filter(dm -> cleanBrand.isEmpty() || "all".equals(cleanBrand)
                        || dm.getBrand().getSlug().equalsIgnoreCase(cleanBrand)
                        || dm.getBrand().getName().equalsIgnoreCase(cleanBrand))
                .map(dm -> DeviceModelDto.builder()
                        .id(dm.getId())
                        .brandId(dm.getBrand().getId())
                        .brandName(dm.getBrand().getName())
                        .brandSlug(dm.getBrand().getSlug())
                        .productId(dm.getProductId())
                        .modelName(dm.getModelName())
                        .slug(dm.getSlug())
                        .releaseYear(dm.getReleaseYear())
                        .isActive(dm.getIsActive())
                        .build())
                .toList();
    }

    public List<CrossSellComboDto> getActiveCrossSellCombos(Long mainProductId) {
        List<CrossSellCombo> combos = crossSellComboRepository.findActiveCombosByMainProductId(mainProductId);
        if (combos.isEmpty()) {
            return List.of();
        }
        List<ProductSku> companionSkus = combos.stream().map(CrossSellCombo::getCompanionSku).toList();
        Map<Long, Long> stockBySkuId = loadAvailableStockBySkuIds(companionSkus);

        return combos.stream()
                .map(combo -> toCrossSellComboDto(combo, stockBySkuId.getOrDefault(combo.getCompanionSku().getId(), 0L)))
                .filter(dto -> dto.getAvailableQuantity() > 0)
                .toList();
    }

    public CrossSellComboDto toCrossSellComboDto(CrossSellCombo combo, long availableQty) {
        ProductSku sku = combo.getCompanionSku();
        Product prod = sku.getProduct();
        BigDecimal basePrice = sku.getSalePrice();
        BigDecimal comboPrice = computeCrossSellUnitPrice(basePrice, combo.getDiscountType(), combo.getDiscountValue());
        BigDecimal savings = basePrice.subtract(comboPrice).max(BigDecimal.ZERO);
        String thumb = (sku.getThumbnailUrl() != null && !sku.getThumbnailUrl().isBlank())
                ? sku.getThumbnailUrl()
                : prod.getThumbnailUrl();

        return CrossSellComboDto.builder()
                .comboId(combo.getId())
                .mainProductId(combo.getMainProductId())
                .companionSkuId(sku.getId())
                .companionProductId(prod.getId())
                .companionProductName(prod.getName())
                .companionProductSlug(prod.getSlug())
                .companionSkuCode(sku.getSkuCode())
                .companionSkuName(sku.getName())
                .thumbnailUrl(thumb)
                .originalPrice(basePrice)
                .discountType(combo.getDiscountType())
                .discountValue(combo.getDiscountValue())
                .comboUnitPrice(comboPrice)
                .savingsAmount(savings)
                .maxQuantityPerOrder(combo.getMaxQuantityPerOrder())
                .availableQuantity(availableQty)
                .displayOrder(combo.getDisplayOrder())
                .isActive(combo.getIsActive())
                .build();
    }

    public static BigDecimal computeCrossSellUnitPrice(
            BigDecimal baseSalePrice,
            String discountType,
            BigDecimal discountValue
    ) {
        if (baseSalePrice == null || discountValue == null) {
            return baseSalePrice != null ? baseSalePrice : BigDecimal.ZERO;
        }
        BigDecimal result;
        if ("PERCENTAGE".equalsIgnoreCase(discountType)) {
            BigDecimal pct = discountValue.min(new BigDecimal("100")).max(BigDecimal.ZERO);
            BigDecimal discount = baseSalePrice.multiply(pct)
                    .divide(new BigDecimal("100"), 0, RoundingMode.HALF_UP);
            result = baseSalePrice.subtract(discount);
        } else if ("FIXED_AMOUNT".equalsIgnoreCase(discountType)) {
            result = baseSalePrice.subtract(discountValue);
        } else if ("COMBO_PRICE".equalsIgnoreCase(discountType)) {
            result = discountValue;
        } else {
            result = baseSalePrice;
        }
        return result.max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
    }

    // =========================================================================
    // CÁC PHƯƠNG THỨC TRA CỨU & PHÂN TRANG DƯỚI POSTGRESQL (TƯƠNG THÍCH NGƯỢC + MỞ RỘNG)
    // =========================================================================

    public List<ProductResponse> getProducts(
            String keyword,
            String productType,
            String brandName,
            String categorySlug,
            BigDecimal minPrice,
            BigDecimal maxPrice,
            String sortBy
    ) {
        return getProducts(keyword, productType, brandName, categorySlug, minPrice, maxPrice, null, sortBy);
    }

    public List<ProductResponse> getProducts(
            String keyword,
            String productType,
            String brandName,
            String categorySlug,
            BigDecimal minPrice,
            BigDecimal maxPrice,
            Boolean inStock,
            String sortBy
    ) {
        return getProducts(keyword, productType, brandName, categorySlug, minPrice, maxPrice, inStock, null, Map.of(), sortBy);
    }

    public List<ProductResponse> getProducts(
            String keyword,
            String productType,
            String brandName,
            String categorySlug,
            BigDecimal minPrice,
            BigDecimal maxPrice,
            Boolean inStock,
            String deviceModelSlug,
            Map<String, List<String>> specFilters,
            String sortBy
    ) {
        PagedProductResult res = getProductsPaged(
                keyword, productType, brandName, categorySlug,
                minPrice, maxPrice, inStock, deviceModelSlug, specFilters,
                sortBy, 1, 500
        );
        return res.getItems();
    }

    public PagedProductResult getProductsPaged(
            String keyword,
            String productType,
            String brandName,
            String categorySlug,
            BigDecimal minPrice,
            BigDecimal maxPrice,
            Boolean inStock,
            String sortBy,
            int page,
            int size
    ) {
        return getProductsPaged(
                keyword, productType, brandName, categorySlug,
                minPrice, maxPrice, inStock, null, Map.of(),
                sortBy, page, size
        );
    }

    public PagedProductResult getProductsPaged(
            String keyword,
            String productType,
            String brandName,
            String categorySlug,
            BigDecimal minPrice,
            BigDecimal maxPrice,
            Boolean inStock,
            String deviceModelSlug,
            Map<String, List<String>> specFilters,
            String sortBy,
            int page,
            int size
    ) {
        int safeSize = Math.max(1, Math.min(500, size));
        Set<Long> allowedCategoryIds = resolveCategoryFilterIds(categorySlug);
        if (allowedCategoryIds != null && allowedCategoryIds.contains(-1L)) {
            return PagedProductResult.builder()
                    .items(List.of())
                    .page(1)
                    .size(safeSize)
                    .totalElements(0)
                    .totalPages(1)
                    .build();
        }

        Map<String, Object> params = new LinkedHashMap<>();
        StringBuilder cteSql = new StringBuilder("""
                WITH sku_stats AS (
                    SELECT s.product_id,
                           MIN(s.sale_price) AS eff_min_price,
                           MAX(CASE WHEN s.list_price > 0 AND s.list_price > s.sale_price
                                    THEN ROUND(((s.list_price - s.sale_price) * 100.0) / s.list_price, 2)
                                    ELSE 0 END) AS max_discount_pct
                    FROM product_skus s
                    WHERE s.is_active = TRUE
                    GROUP BY s.product_id
                ),
                stock_stats AS (
                    SELECT ps.product_id,
                           COALESCE(SUM(GREATEST(0, si.available_quantity)), 0) AS total_avail
                    FROM product_skus ps
                    JOIN store_inventories si ON si.sku_id = ps.id
                    JOIN stores st ON st.id = si.store_id AND st.is_active = TRUE
                    WHERE ps.is_active = TRUE
                    GROUP BY ps.product_id
                )
                """);

        StringBuilder fromWhere = new StringBuilder("""
                FROM products p
                JOIN categories c ON c.id = p.category_id AND c.is_active = TRUE
                JOIN brands b ON b.id = p.brand_id AND b.is_active = TRUE
                LEFT JOIN sku_stats ss ON ss.product_id = p.id
                LEFT JOIN stock_stats sts ON sts.product_id = p.id
                WHERE p.is_active = TRUE
                """);

        if (productType != null && !productType.isBlank() && !"ALL".equalsIgnoreCase(productType.trim())) {
            fromWhere.append(" AND UPPER(p.product_type) = UPPER(:productType)");
            params.put("productType", productType.trim());
        }

        if (brandName != null && !brandName.isBlank() && !"ALL".equalsIgnoreCase(brandName.trim())) {
            fromWhere.append(" AND (LOWER(b.name) = LOWER(:brandParam) OR LOWER(b.slug) = LOWER(:brandParam))");
            params.put("brandParam", brandName.trim());
        }

        if (allowedCategoryIds != null && !allowedCategoryIds.isEmpty()) {
            fromWhere.append(" AND p.category_id IN (:categoryIds)");
            params.put("categoryIds", allowedCategoryIds);
        }

        if (minPrice != null) {
            fromWhere.append(" AND COALESCE(ss.eff_min_price, p.min_price) >= :minPrice");
            params.put("minPrice", minPrice);
        }

        if (maxPrice != null) {
            fromWhere.append(" AND COALESCE(ss.eff_min_price, p.min_price) <= :maxPrice");
            params.put("maxPrice", maxPrice);
        }

        if (inStock != null) {
            if (inStock) {
                fromWhere.append(" AND COALESCE(sts.total_avail, 0) > 0");
            } else {
                fromWhere.append(" AND COALESCE(sts.total_avail, 0) <= 0");
            }
        }

        // CN 22: Lọc phụ kiện / linh kiện theo dòng máy tương thích trực tiếp bằng SQL
        if (deviceModelSlug != null && !deviceModelSlug.isBlank() && !"ALL".equalsIgnoreCase(deviceModelSlug.trim())) {
            String cleanDm = deviceModelSlug.trim();
            if (cleanDm.chars().allMatch(Character::isDigit)) {
                fromWhere.append("""
                         AND EXISTS (
                             SELECT 1 FROM accessory_device_compatibilities adc
                             JOIN device_models dm ON dm.id = adc.device_model_id
                             WHERE adc.accessory_product_id = p.id
                               AND dm.is_active = TRUE
                               AND dm.id = :deviceModelId
                         )
                        """);
                params.put("deviceModelId", Long.parseLong(cleanDm));
            } else {
                fromWhere.append("""
                         AND EXISTS (
                             SELECT 1 FROM accessory_device_compatibilities adc
                             JOIN device_models dm ON dm.id = adc.device_model_id
                             WHERE adc.accessory_product_id = p.id
                               AND dm.is_active = TRUE
                               AND (LOWER(dm.slug) = LOWER(:deviceModelSlug)
                                    OR LOWER(dm.slug) = LOWER('model-' || :deviceModelSlug))
                         )
                        """);
                params.put("deviceModelSlug", cleanDm);
            }
        }

        // CN 21: Lọc thông số kỹ thuật động bằng toán tử containment JSONB @> (tận dụng GIN jsonb_path_ops)
        if (specFilters != null && !specFilters.isEmpty()) {
            int keyIdx = 0;
            for (Map.Entry<String, List<String>> entry : specFilters.entrySet()) {
                String rawKey = entry.getKey() != null ? entry.getKey().trim() : "";
                if (!SAFE_JSONB_KEY_PATTERN.matcher(rawKey).matches()) {
                    continue;
                }
                List<String> values = entry.getValue() == null ? List.of() : entry.getValue().stream()
                        .filter(Objects::nonNull)
                        .map(String::trim)
                        .filter(s -> !s.isEmpty())
                        .distinct()
                        .toList();
                if (values.isEmpty()) {
                    continue;
                }

                List<String> orBranches = new ArrayList<>();
                int valIdx = 0;
                for (String val : values) {
                    List<String> candidateJsons = buildCandidateJsonbLiterals(rawKey, val);
                    for (int cIdx = 0; cIdx < candidateJsons.size(); cIdx++) {
                        String pName = "specJson_" + keyIdx + "_" + valIdx + "_" + cIdx;
                        params.put(pName, candidateJsons.get(cIdx));
                        orBranches.add("psf.tech_specs @> CAST(:" + pName + " AS jsonb)");
                        orBranches.add("psf.variant_attributes @> CAST(:" + pName + " AS jsonb)");
                        orBranches.add("p.specifications @> CAST(:" + pName + " AS jsonb)");
                    }
                    valIdx++;
                }

                if (!orBranches.isEmpty()) {
                    fromWhere.append(" AND EXISTS (SELECT 1 FROM product_skus psf WHERE psf.product_id = p.id AND psf.is_active = TRUE AND (")
                            .append(String.join(" OR ", orBranches))
                            .append("))");
                }
                keyIdx++;
            }
        }

        // CN 06: Tìm kiếm từ khóa tiếng Việt có/không dấu với unaccent() trên PostgreSQL
        if (keyword != null && !keyword.isBlank()) {
            String kwLike = "%" + keyword.trim().toLowerCase(Locale.ROOT) + "%";
            fromWhere.append("""
                     AND (
                         unaccent(LOWER(p.name)) LIKE unaccent(:kwLike)
                         OR unaccent(LOWER(b.name)) LIKE unaccent(:kwLike)
                         OR unaccent(LOWER(COALESCE(p.short_description, ''))) LIKE unaccent(:kwLike)
                         OR EXISTS (
                             SELECT 1 FROM product_skus ks
                             WHERE ks.product_id = p.id
                               AND ks.is_active = TRUE
                               AND (
                                   LOWER(ks.sku_code) LIKE :kwLike
                                   OR LOWER(COALESCE(ks.barcode, '')) LIKE :kwLike
                                   OR unaccent(LOWER(ks.name)) LIKE unaccent(:kwLike)
                                   OR unaccent(LOWER(ks.variant_attributes::text)) LIKE unaccent(:kwLike)
                               )
                         )
                     )
                    """);
            params.put("kwLike", kwLike);
        }

        // 1. Đếm tổng số kết quả chính xác dưới PostgreSQL
        String countSql = cteSql + " SELECT COUNT(p.id) " + fromWhere;
        Query countQuery = entityManager.createNativeQuery(countSql);
        params.forEach(countQuery::setParameter);
        int totalElements = ((Number) countQuery.getSingleResult()).intValue();

        int totalPages = Math.max(1, (int) Math.ceil((double) totalElements / safeSize));
        int safePage = Math.max(1, Math.min(totalPages, page));
        int offset = (safePage - 1) * safeSize;

        if (totalElements == 0) {
            return PagedProductResult.builder()
                    .items(List.of())
                    .page(safePage)
                    .size(safeSize)
                    .totalElements(0)
                    .totalPages(1)
                    .build();
        }

        // 2. Lấy danh sách ID của đúng trang yêu cầu kèm ORDER BY trực tiếp dưới PostgreSQL
        String orderByClause = buildOrderByClause(sortBy);
        String idSql = cteSql + " SELECT p.id " + fromWhere + " " + orderByClause + " LIMIT :limitVal OFFSET :offsetVal";
        Query idQuery = entityManager.createNativeQuery(idSql);
        params.forEach(idQuery::setParameter);
        idQuery.setParameter("limitVal", safeSize);
        idQuery.setParameter("offsetVal", offset);

        @SuppressWarnings("unchecked")
        List<Number> rawIds = idQuery.getResultList();
        List<Long> pageIds = rawIds.stream().map(Number::longValue).toList();

        List<ProductResponse> hydrated = hydrateProductsInOrder(pageIds);

        return PagedProductResult.builder()
                .items(hydrated)
                .page(safePage)
                .size(safeSize)
                .totalElements(totalElements)
                .totalPages(totalPages)
                .build();
    }

    private String buildOrderByClause(String sortBy) {
        String norm = sortBy != null ? sortBy.trim().toUpperCase(Locale.ROOT) : "DEFAULT";
        return switch (norm) {
            case "PRICE_ASC" -> "ORDER BY COALESCE(ss.eff_min_price, p.min_price) ASC, p.id ASC";
            case "PRICE_DESC" -> "ORDER BY COALESCE(ss.eff_min_price, p.min_price) DESC, p.id ASC";
            case "DISCOUNT_DESC" -> "ORDER BY COALESCE(ss.max_discount_pct, 0) DESC, COALESCE(sts.total_avail, 0) DESC, p.id ASC";
            case "RATING_DESC", "POPULAR", "MOST_VIEWED" ->
                    "ORDER BY p.rating_count DESC, p.rating_avg DESC, COALESCE(sts.total_avail, 0) DESC, p.id ASC";
            case "NEWEST" -> "ORDER BY p.created_at DESC, p.id DESC";
            default -> "ORDER BY CASE WHEN COALESCE(sts.total_avail, 0) > 0 THEN 0 ELSE 1 END ASC, p.id ASC";
        };
    }

    private List<String> buildCandidateJsonbLiterals(String key, String rawVal) {
        List<String> list = new ArrayList<>();
        try {
            if ("true".equalsIgnoreCase(rawVal) || "false".equalsIgnoreCase(rawVal)) {
                boolean boolVal = Boolean.parseBoolean(rawVal);
                list.add(objectMapper.writeValueAsString(Map.of(key, boolVal)));
                list.add(objectMapper.writeValueAsString(Map.of(key, rawVal.toLowerCase(Locale.ROOT))));
            } else if (INTEGER_LITERAL_PATTERN.matcher(rawVal).matches()) {
                long numVal = Long.parseLong(rawVal);
                list.add(objectMapper.writeValueAsString(Map.of(key, numVal)));
                list.add(objectMapper.writeValueAsString(Map.of(key, rawVal)));
            } else {
                list.add(objectMapper.writeValueAsString(Map.of(key, rawVal)));
            }
        } catch (Exception ignored) {
        }
        return list;
    }

    public List<ProductResponse> hydrateProductsInOrder(List<Long> orderedProductIds) {
        if (orderedProductIds == null || orderedProductIds.isEmpty()) {
            return List.of();
        }
        Instant now = Instant.now();

        Map<Long, Product> productById = productRepository.findByIdInWithCategoryAndBrand(orderedProductIds)
                .stream()
                .collect(Collectors.toMap(Product::getId, p -> p));

        List<ProductSku> rawSkus = productSkuRepository
                .findByProductIdInAndIsActiveTrueOrderBySalePriceAscIdAsc(orderedProductIds);

        Map<Long, Long> stockBySkuId = loadAvailableStockBySkuIds(rawSkus);
        Map<Long, FlashSaleItem> flashBySkuId = loadActiveFlashSaleBySkuIds(rawSkus, now);

        Map<Long, List<ProductSkuResponse>> skusByProductId = rawSkus.stream()
                .map(s -> toSkuResponse(
                        s,
                        stockBySkuId.getOrDefault(s.getId(), 0L),
                        flashBySkuId.get(s.getId())
                ))
                .collect(Collectors.groupingBy(ProductSkuResponse::getProductId));

        Map<Long, Long> stockByProductId = new HashMap<>();
        for (ProductSku s : rawSkus) {
            stockByProductId.merge(
                    s.getProduct().getId(),
                    stockBySkuId.getOrDefault(s.getId(), 0L),
                    Long::sum
            );
        }

        Map<Long, List<ProductResponse.ProductImageDto>> imagesByProductId = productImageRepository
                .findByProductIdInOrderByIsPrimaryDescDisplayOrderAscIdAsc(orderedProductIds)
                .stream()
                .map(this::toImageDto)
                .collect(Collectors.groupingBy(ProductResponse.ProductImageDto::getProductId));

        Map<Long, List<String>> compatByProductId = new HashMap<>();
        for (AccessoryDeviceCompatibility adc : compatibilityRepository.findActiveByAccessoryProductIdIn(orderedProductIds)) {
            compatByProductId
                    .computeIfAbsent(adc.getAccessoryProductId(), k -> new ArrayList<>())
                    .add(adc.getDeviceModel().getModelName());
        }

        List<ProductResponse> result = new ArrayList<>(orderedProductIds.size());
        for (Long id : orderedProductIds) {
            Product p = productById.get(id);
            if (p != null) {
                result.add(toProductResponse(
                        p,
                        skusByProductId.getOrDefault(id, List.of()),
                        imagesByProductId.getOrDefault(id, List.of()),
                        compatByProductId.getOrDefault(id, List.of()),
                        stockByProductId.getOrDefault(id, 0L)
                ));
            }
        }
        return result;
    }

    public ProductResponse getProductByIdOrSlug(String idOrSlug) {
        if (idOrSlug == null || idOrSlug.isBlank()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Mã hoặc đường dẫn sản phẩm không hợp lệ.");
        }

        String trimmed = idOrSlug.trim();
        Optional<Product> productOpt = trimmed.chars().allMatch(Character::isDigit)
                ? productRepository.findActiveByIdWithCategoryAndBrand(Long.parseLong(trimmed))
                : productRepository.findActiveBySlugWithCategoryAndBrand(trimmed);

        Product product = productOpt.orElseThrow(() ->
                new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy sản phẩm: " + trimmed));

        List<ProductSku> rawSkus = productSkuRepository
                .findByProductIdAndIsActiveTrueOrderBySalePriceAscIdAsc(product.getId());
        Map<Long, Long> stockBySkuId = loadAvailableStockBySkuIds(rawSkus);
        Map<Long, FlashSaleItem> flashBySkuId = loadActiveFlashSaleBySkuIds(rawSkus, Instant.now());

        List<ProductSkuResponse> skus = rawSkus.stream()
                .map(s -> toSkuResponse(
                        s,
                        stockBySkuId.getOrDefault(s.getId(), 0L),
                        flashBySkuId.get(s.getId())
                ))
                .toList();

        List<ProductResponse.ProductImageDto> images = productImageRepository
                .findByProductIdOrderByIsPrimaryDescDisplayOrderAscIdAsc(product.getId())
                .stream()
                .map(this::toImageDto)
                .toList();

        List<String> compatibleDevices = productRepository
                .findCompatibleDeviceMappingsByProductId(product.getId())
                .stream()
                .map(row -> (String) row[1])
                .toList();

        Long totalStock = storeInventoryRepository.sumAvailableQuantityByProductId(product.getId());

        return toProductResponse(product, skus, images, compatibleDevices, totalStock != null ? totalStock : 0L);
    }

    public List<ProductReviewResponse> getApprovedReviews(Long productId) {
        List<ProductReview> reviews = productReviewRepository.findApprovedByProductId(productId);
        if (reviews.isEmpty()) {
            return List.of();
        }
        List<Long> reviewIds = reviews.stream().map(ProductReview::getId).toList();
        Map<Long, List<ProductReviewResponse.ReviewMediaDto>> mediaByReviewId =
                productReviewMediaRepository.findByReviewIdInOrderByDisplayOrderAscIdAsc(reviewIds)
                        .stream()
                        .collect(Collectors.groupingBy(
                                ProductReviewMedia::getReviewId,
                                Collectors.mapping(m -> ProductReviewResponse.ReviewMediaDto.builder()
                                        .id(m.getId())
                                        .mediaType(m.getMediaType())
                                        .mediaUrl(m.getMediaUrl())
                                        .thumbnailUrl(m.getThumbnailUrl())
                                        .displayOrder(m.getDisplayOrder())
                                        .build(), Collectors.toList())
                        ));

        return reviews.stream()
                .map(r -> ProductReviewResponse.builder()
                        .id(r.getId())
                        .productId(r.getProductId())
                        .productName(r.getSku().getProduct().getName())
                        .productSlug(r.getSku().getProduct().getSlug())
                        .skuId(r.getSku().getId())
                        .skuName(r.getSku().getName())
                        .orderId(r.getOrderId())
                        .orderItemId(r.getOrderItemId())
                        .userId(r.getUser().getId())
                        .userFullName(r.getUser().getFullName())
                        .rating(r.getRating())
                        .content(r.getContent())
                        .isVerifiedPurchase(r.getIsVerifiedPurchase())
                        .isEdited(r.getIsEdited())
                        .editCount(r.getEditCount())
                        .helpfulCount(r.getHelpfulCount())
                        .reportedCount(r.getReportedCount())
                        .moderationStatus(r.getModerationStatus())
                        .media(mediaByReviewId.getOrDefault(r.getId(), List.of()))
                        .createdAt(r.getCreatedAt() != null ? REVIEW_DATE_FMT.format(r.getCreatedAt()) : null)
                        .updatedAt(r.getUpdatedAt() != null ? REVIEW_DATE_FMT.format(r.getUpdatedAt()) : null)
                        .build())
                .toList();
    }

    public Set<Long> resolveCategoryFilterIds(String categorySlug) {
        if (categorySlug == null || categorySlug.isBlank() || "ALL".equalsIgnoreCase(categorySlug.trim())) {
            return null;
        }
        String targetSlug = categorySlug.trim().toLowerCase(Locale.ROOT);
        List<Category> allCategories = categoryRepository.findByIsActiveTrueOrderByDisplayOrderAscIdAsc();
        Optional<Category> rootOpt = allCategories.stream()
                .filter(c -> c.getSlug().equalsIgnoreCase(targetSlug))
                .findFirst();

        if (rootOpt.isEmpty()) {
            return Set.of(-1L);
        }

        Set<Long> matchedIds = new HashSet<>();
        matchedIds.add(rootOpt.get().getId());

        boolean added;
        do {
            added = false;
            for (Category c : allCategories) {
                if (c.getParentId() != null && matchedIds.contains(c.getParentId()) && matchedIds.add(c.getId())) {
                    added = true;
                }
            }
        } while (added);

        return matchedIds;
    }

    public Map<Long, Long> loadAvailableStockBySkuIds(Collection<ProductSku> skus) {
        if (skus == null || skus.isEmpty()) {
            return Map.of();
        }
        List<Long> skuIds = skus.stream()
                .map(ProductSku::getId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (skuIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, Long> stockBySkuId = new HashMap<>();
        for (StoreInventory si : storeInventoryRepository.findBySkuIdInAndActiveStores(skuIds)) {
            long avail = si.getAvailableQuantity() != null ? Math.max(0, si.getAvailableQuantity()) : 0L;
            stockBySkuId.merge(si.getSku().getId(), avail, Long::sum);
        }
        return stockBySkuId;
    }

    public Map<Long, FlashSaleItem> loadActiveFlashSaleBySkuIds(Collection<ProductSku> skus, Instant now) {
        if (skus == null || skus.isEmpty() || flashSaleItemRepository == null) {
            return Map.of();
        }
        List<Long> skuIds = skus.stream()
                .map(ProductSku::getId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (skuIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, FlashSaleItem> map = new HashMap<>();
        for (FlashSaleItem fi : flashSaleItemRepository.findActiveFlashItemsForSkuIds(skuIds, now)) {
            map.putIfAbsent(fi.getSku().getId(), fi);
        }
        return map;
    }

    public ProductSkuResponse toSkuResponse(ProductSku sku) {
        Long avail = sku.getId() != null ? storeInventoryRepository.sumAvailableQuantityBySkuId(sku.getId()) : 0L;
        return toSkuResponse(sku, avail != null ? avail : 0L, null);
    }

    public ProductSkuResponse toSkuResponse(ProductSku sku, Long availableQuantity) {
        return toSkuResponse(sku, availableQuantity, null);
    }

    public ProductSkuResponse toSkuResponse(ProductSku sku, Long availableQuantity, FlashSaleItem flashItem) {
        return ProductSkuResponse.builder()
                .id(sku.getId())
                .productId(sku.getProduct().getId())
                .skuCode(sku.getSkuCode())
                .barcode(sku.getBarcode())
                .name(sku.getName())
                .variantAttributes(sku.getVariantAttributes() != null ? sku.getVariantAttributes() : Map.of())
                .techSpecs(sku.getTechSpecs() != null ? sku.getTechSpecs() : Map.of())
                .listPrice(sku.getListPrice())
                .salePrice(sku.getSalePrice())
                .weightGrams(sku.getWeightGrams())
                .thumbnailUrl(sku.getThumbnailUrl())
                .isActive(sku.getIsActive())
                .availableQuantity(availableQuantity != null ? availableQuantity : 0L)
                .flashSaleItemId(flashItem != null ? flashItem.getId() : null)
                .flashSalePrice(flashItem != null ? flashItem.getFlashSalePrice() : null)
                .flashSaleQuota(flashItem != null ? flashItem.getQuotaQuantity() : null)
                .flashSaleSold(flashItem != null ? flashItem.getSoldQuantity() : null)
                .flashSaleEndAt(flashItem != null && flashItem.getCampaign() != null && flashItem.getCampaign().getEndAt() != null
                        ? flashItem.getCampaign().getEndAt().toString()
                        : null)
                .build();
    }

    public ProductResponse.ProductImageDto toImageDto(ProductImage img) {
        return ProductResponse.ProductImageDto.builder()
                .id(img.getId())
                .productId(img.getProductId())
                .skuId(img.getSkuId())
                .imageUrl(img.getImageUrl())
                .altText(img.getAltText())
                .colorLabel(img.getColorLabel())
                .sourcePageUrl(img.getSourcePageUrl())
                .displayOrder(img.getDisplayOrder())
                .isPrimary(img.getIsPrimary())
                .build();
    }

    public ProductResponse toProductResponse(
            Product p,
            List<ProductSkuResponse> skus,
            List<ProductResponse.ProductImageDto> images,
            List<String> compatibleDevices,
            Long totalAvailableStock
    ) {
        List<ProductResponse.ProductImageDto> finalImages = images != null ? new ArrayList<>(images) : new ArrayList<>();
        if (finalImages.isEmpty() && p.getThumbnailUrl() != null && !p.getThumbnailUrl().isBlank()) {
            finalImages.add(ProductResponse.ProductImageDto.builder()
                    .id(0L)
                    .productId(p.getId())
                    .imageUrl(p.getThumbnailUrl())
                    .altText(p.getName())
                    .sourcePageUrl(p.getSourceUrl())
                    .displayOrder((short) 0)
                    .isPrimary(true)
                    .build());
        }

        BigDecimal effectiveMin = p.getMinPrice();
        BigDecimal effectiveMax = p.getMaxPrice();
        if (skus != null && !skus.isEmpty()) {
            List<BigDecimal> activePrices = skus.stream()
                    .filter(s -> Boolean.TRUE.equals(s.getIsActive()) && s.getSalePrice() != null)
                    .map(s -> s.getFlashSalePrice() != null && s.getFlashSalePrice().compareTo(s.getSalePrice()) < 0
                            ? s.getFlashSalePrice()
                            : s.getSalePrice())
                    .toList();
            if (!activePrices.isEmpty()) {
                effectiveMin = activePrices.stream().min(BigDecimal::compareTo).orElse(p.getMinPrice());
                effectiveMax = activePrices.stream().max(BigDecimal::compareTo).orElse(p.getMaxPrice());
            }
        }

        return ProductResponse.builder()
                .id(p.getId())
                .categoryId(p.getCategory().getId())
                .categoryName(p.getCategory().getName())
                .categorySlug(p.getCategory().getSlug())
                .brandId(p.getBrand().getId())
                .brandName(p.getBrand().getName())
                .brandSlug(p.getBrand().getSlug())
                .name(p.getName())
                .slug(p.getSlug())
                .productType(p.getProductType())
                .requiresSerial(p.getRequiresSerial())
                .warrantyMonths(p.getWarrantyMonths())
                .vatRate(p.getVatRate())
                .shortDescription(p.getShortDescription())
                .highlights(p.getHighlights() != null ? p.getHighlights() : List.of())
                .description(p.getDescription())
                .thumbnailUrl(p.getThumbnailUrl())
                .sourceUrl(p.getSourceUrl())
                .specifications(p.getSpecifications() != null ? p.getSpecifications() : Map.of())
                .minPrice(effectiveMin)
                .maxPrice(effectiveMax)
                .ratingAvg(p.getRatingAvg())
                .ratingCount(p.getRatingCount())
                .isActive(p.getIsActive())
                .totalAvailableStock(totalAvailableStock)
                .skus(skus)
                .images(finalImages)
                .compatibleDeviceNames(compatibleDevices)
                .build();
    }
}
