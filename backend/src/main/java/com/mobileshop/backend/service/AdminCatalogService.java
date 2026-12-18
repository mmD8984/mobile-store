package com.mobileshop.backend.service;

import com.mobileshop.backend.dto.response.*;
import com.mobileshop.backend.entity.*;
import com.mobileshop.backend.exception.AppException;
import com.mobileshop.backend.repository.*;
import com.mobileshop.backend.util.SlugUtils;
import jakarta.validation.constraints.*;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.stream.Collectors;

/**
 * CN 08: Quản lý Cây Danh mục Đa cấp & Thương hiệu (ràng buộc chặn xóa khi có SP liên kết).
 * CN 09: Quản lý Sản phẩm, Biến thể SKU & Cờ IMEI (khóa tuyệt đối không cho sửa số lượng tồn kho tại đây).
 */
@Service
@RequiredArgsConstructor
public class AdminCatalogService {

    private static final Set<String> VALID_PRODUCT_TYPES = Set.of("PHONE", "ACCESSORY", "COMPONENT");
    private static final Set<BigDecimal> VALID_VAT_RATES = Set.of(
            new BigDecimal("0.00"), new BigDecimal("5.00"), new BigDecimal("8.00"), new BigDecimal("10.00")
    );

    private final CategoryRepository categoryRepository;
    private final BrandRepository brandRepository;
    private final ProductRepository productRepository;
    private final ProductSkuRepository productSkuRepository;
    private final ProductImageRepository productImageRepository;
    private final StoreInventoryRepository storeInventoryRepository;
    private final StoreRepository storeRepository;
    private final DeviceModelRepository deviceModelRepository;
    private final AccessoryDeviceCompatibilityRepository compatibilityRepository;
    private final CrossSellComboRepository crossSellComboRepository;
    private final CatalogService catalogService;

    @Value("${app.upload.dir:uploads}")
    private String uploadDir;

    @Data
    public static class UpsertCategoryRequest {
        private Long parentId;

        @NotBlank(message = "Tên danh mục không được để trống")
        @Size(min = 2, max = 150, message = "Tên danh mục phải từ 2 đến 150 ký tự")
        private String name;

        @Size(max = 180, message = "Slug danh mục tối đa 180 ký tự")
        private String slug;

        private String description;

        @Size(max = 500)
        private String iconUrl;

        private List<Map<String, Object>> specFilterTemplate;

        private Integer displayOrder = 0;
        private Boolean isActive = true;
    }

    @Data
    public static class UpsertDeviceModelRequest {
        @NotNull(message = "Thương hiệu dòng máy là bắt buộc")
        private Long brandId;

        private Long productId;

        @NotBlank(message = "Tên dòng máy không được để trống")
        @Size(max = 150)
        private String modelName;

        @Size(max = 180)
        private String slug;

        private Short releaseYear;
        private Boolean isActive = true;
    }

    @Data
    public static class CompatibilityItemRequest {
        @NotNull
        private Long deviceModelId;
        private String compatibilityNote;
    }

    @Data
    public static class UpsertCrossSellComboRequest {
        @NotNull(message = "SKU phụ kiện mua kèm là bắt buộc")
        private Long companionSkuId;

        @NotBlank(message = "Loại giảm giá là bắt buộc (PERCENTAGE | FIXED_AMOUNT | COMBO_PRICE)")
        private String discountType = "PERCENTAGE";

        @NotNull(message = "Giá trị ưu đãi là bắt buộc")
        @DecimalMin(value = "0", message = "Giá trị ưu đãi không được âm")
        private BigDecimal discountValue;

        @Min(1)
        @Max(20)
        private Short maxQuantityPerOrder = 1;

        private Short displayOrder = 0;
        private Boolean isActive = true;
    }

    @Data
    public static class UpsertBrandRequest {
        @NotBlank(message = "Tên thương hiệu không được để trống")
        @Size(min = 1, max = 120, message = "Tên thương hiệu phải từ 1 đến 120 ký tự")
        private String name;

        @Size(max = 150, message = "Slug thương hiệu tối đa 150 ký tự")
        private String slug;

        @Size(max = 500)
        private String logoUrl;

        private String description;
        private Integer displayOrder = 0;
        private Boolean isActive = true;
    }

    @Data
    public static class UpsertProductRequest {
        @NotNull(message = "Danh mục sản phẩm là bắt buộc")
        private Long categoryId;

        @NotNull(message = "Thương hiệu sản phẩm là bắt buộc")
        private Long brandId;

        @NotBlank(message = "Tên sản phẩm không được để trống")
        @Size(min = 2, max = 255, message = "Tên sản phẩm phải từ 2 đến 255 ký tự")
        private String name;

        @Size(max = 280)
        private String slug;

        @NotBlank(message = "Loại sản phẩm là bắt buộc (PHONE | ACCESSORY | COMPONENT)")
        private String productType;

        private Boolean requiresSerial;

        @Min(value = 0, message = "Số tháng bảo hành không được âm")
        @Max(value = 120, message = "Số tháng bảo hành tối đa 120 tháng")
        private Short warrantyMonths = 12;

        private BigDecimal vatRate = new BigDecimal("10.00");
        private String shortDescription;
        private List<String> highlights;
        private String description;

        @Size(max = 500)
        private String thumbnailUrl;

        @Size(max = 600)
        private String sourceUrl;

        private Map<String, Object> specifications;
        private List<String> galleryImageUrls;
        private List<UpsertProductImageRequest> galleryImages;
        private Boolean isActive = true;

        // Trường bẫy kiểm tra CN 09 Bước 6: Chặn sửa tồn kho tại màn hình sản phẩm
        private Integer quantity;
        private Integer availableQuantity;
        private List<UpsertSkuRequest> skus;
    }

    @Data
    public static class UpsertProductImageRequest {
        @NotBlank(message = "Đường dẫn hình ảnh không được để trống")
        @Size(max = 500)
        private String imageUrl;

        @Size(max = 255)
        private String altText;

        @Size(max = 100)
        private String colorLabel;

        private Long skuId;
        private Short displayOrder;
        private Boolean isPrimary;

        @Size(max = 600)
        private String sourcePageUrl;
    }

    @Data
    public static class UpsertSkuRequest {
        @NotBlank(message = "Mã SKU không được để trống")
        @Size(min = 2, max = 80, message = "Mã SKU phải từ 2 đến 80 ký tự")
        private String skuCode;

        @Size(max = 80, message = "Barcode tối đa 80 ký tự")
        private String barcode;

        @NotBlank(message = "Tên biến thể SKU không được để trống")
        @Size(min = 2, max = 255)
        private String name;

        private Map<String, Object> variantAttributes;
        private Map<String, Object> techSpecs;

        @NotNull(message = "Giá niêm yết không được để trống")
        @DecimalMin(value = "0", message = "Giá niêm yết không được âm")
        private BigDecimal listPrice;

        @NotNull(message = "Giá bán / khuyến mại không được để trống")
        @DecimalMin(value = "0", message = "Giá bán không được âm")
        private BigDecimal salePrice;

        @Min(value = 1, message = "Trọng lượng SKU phải lớn hơn 0 gram")
        private Integer weightGrams = 250;

        @Size(max = 500)
        private String thumbnailUrl;

        private Boolean isActive = true;

        // Trường bẫy kiểm tra CN 09 Bước 6: Chặn sửa tồn kho trực tiếp trên SKU
        private Integer quantity;
        private Integer availableQuantity;
    }

    // =========================================================================
    // CN 08: DANH MỤC ĐA CẤP & THƯƠNG HIỆU
    // =========================================================================

    @Transactional(readOnly = true)
    public List<CategoryResponse> getAllCategoriesAdmin(String keyword) {
        List<Category> all = categoryRepository.findAllByOrderByDisplayOrderAscIdAsc();
        Map<Long, String> nameById = all.stream().collect(Collectors.toMap(Category::getId, Category::getName));
        String kw = keyword != null ? keyword.trim().toLowerCase(Locale.ROOT) : "";

        return all.stream()
                .filter(c -> kw.isEmpty()
                        || c.getName().toLowerCase(Locale.ROOT).contains(kw)
                        || c.getSlug().toLowerCase(Locale.ROOT).contains(kw))
                .map(c -> CategoryResponse.builder()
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
                        .productCount(productRepository.countByCategory_Id(c.getId()))
                        .build())
                .toList();
    }

    @Transactional
    public CategoryResponse createCategory(UpsertCategoryRequest req) {
        String slug = (req.getSlug() != null && !req.getSlug().isBlank())
                ? SlugUtils.toSlug(req.getSlug())
                : SlugUtils.toSlug(req.getName());
        if (slug.isEmpty()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_SLUG", "Mã slug danh mục không hợp lệ.");
        }
        if (categoryRepository.existsBySlug(slug)) {
            throw new AppException(HttpStatus.CONFLICT, "DUPLICATE_CATEGORY_SLUG",
                    "Mã slug danh mục '" + slug + "' đã tồn tại.");
        }
        Category parent = null;
        if (req.getParentId() != null) {
            parent = categoryRepository.findById(req.getParentId())
                    .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy danh mục cha."));
        }

        Category category = Category.builder()
                .parentId(parent != null ? parent.getId() : null)
                .name(req.getName().trim())
                .slug(slug)
                .description(req.getDescription())
                .iconUrl(req.getIconUrl())
                .specFilterTemplate(req.getSpecFilterTemplate() != null ? req.getSpecFilterTemplate() : new ArrayList<>())
                .displayOrder(req.getDisplayOrder() != null ? req.getDisplayOrder() : 0)
                .isActive(req.getIsActive() != null ? req.getIsActive() : true)
                .build();

        Category saved = categoryRepository.save(category);
        return CategoryResponse.builder()
                .id(saved.getId())
                .parentId(saved.getParentId())
                .parentName(parent != null ? parent.getName() : null)
                .name(saved.getName())
                .slug(saved.getSlug())
                .description(saved.getDescription())
                .iconUrl(saved.getIconUrl())
                .specFilterTemplate(saved.getSpecFilterTemplate() != null ? saved.getSpecFilterTemplate() : List.of())
                .displayOrder(saved.getDisplayOrder())
                .isActive(saved.getIsActive())
                .productCount(0L)
                .build();
    }

    @Transactional
    public CategoryResponse updateCategory(Long id, UpsertCategoryRequest req) {
        Category cat = categoryRepository.findById(id)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy danh mục #" + id));

        String slug = (req.getSlug() != null && !req.getSlug().isBlank())
                ? SlugUtils.toSlug(req.getSlug())
                : SlugUtils.toSlug(req.getName());
        if (categoryRepository.existsBySlugAndIdNot(slug, id)) {
            throw new AppException(HttpStatus.CONFLICT, "DUPLICATE_CATEGORY_SLUG",
                    "Mã slug danh mục '" + slug + "' đã được sử dụng bởi danh mục khác.");
        }

        Category parent = null;
        if (req.getParentId() != null) {
            if (req.getParentId().equals(id)) {
                throw new AppException(HttpStatus.BAD_REQUEST, "CATEGORY_SELF_PARENT",
                        "Danh mục không thể chọn chính nó làm danh mục cha.");
            }
            parent = categoryRepository.findById(req.getParentId())
                    .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy danh mục cha."));
            if (id.equals(parent.getParentId())) {
                throw new AppException(HttpStatus.BAD_REQUEST, "CATEGORY_CYCLE",
                        "Không cho phép tạo vòng lặp phân cấp cha - con giữa 2 danh mục.");
            }
        }

        cat.setParentId(parent != null ? parent.getId() : null);
        cat.setName(req.getName().trim());
        cat.setSlug(slug);
        cat.setDescription(req.getDescription());
        cat.setIconUrl(req.getIconUrl());
        if (req.getSpecFilterTemplate() != null) {
            cat.setSpecFilterTemplate(req.getSpecFilterTemplate());
        }
        if (req.getDisplayOrder() != null) cat.setDisplayOrder(req.getDisplayOrder());
        if (req.getIsActive() != null) cat.setIsActive(req.getIsActive());

        Category saved = categoryRepository.save(cat);
        return CategoryResponse.builder()
                .id(saved.getId())
                .parentId(saved.getParentId())
                .parentName(parent != null ? parent.getName() : null)
                .name(saved.getName())
                .slug(saved.getSlug())
                .description(saved.getDescription())
                .iconUrl(saved.getIconUrl())
                .specFilterTemplate(saved.getSpecFilterTemplate() != null ? saved.getSpecFilterTemplate() : List.of())
                .displayOrder(saved.getDisplayOrder())
                .isActive(saved.getIsActive())
                .productCount(productRepository.countByCategory_Id(saved.getId()))
                .build();
    }

    @Transactional
    public CategoryResponse toggleCategoryVisibility(Long id, boolean isActive) {
        Category cat = categoryRepository.findById(id)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy danh mục #" + id));
        cat.setIsActive(isActive);
        Category saved = categoryRepository.save(cat);
        return CategoryResponse.builder()
                .id(saved.getId())
                .parentId(saved.getParentId())
                .name(saved.getName())
                .slug(saved.getSlug())
                .description(saved.getDescription())
                .iconUrl(saved.getIconUrl())
                .displayOrder(saved.getDisplayOrder())
                .isActive(saved.getIsActive())
                .productCount(productRepository.countByCategory_Id(saved.getId()))
                .build();
    }

    @Transactional
    public void deleteCategory(Long id) {
        Category cat = categoryRepository.findById(id)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy danh mục #" + id));

        if (categoryRepository.existsByParentId(id)) {
            throw new AppException(HttpStatus.CONFLICT, "CATEGORY_HAS_CHILDREN",
                    "Không thể xóa danh mục cha đang có danh mục con trực thuộc.");
        }
        long linkedProducts = productRepository.countByCategory_Id(id);
        if (linkedProducts > 0) {
            throw new AppException(HttpStatus.CONFLICT, "CATEGORY_HAS_PRODUCTS",
                    "Không thể xóa danh mục '" + cat.getName()
                            + "' vì đang có " + linkedProducts + " sản phẩm liên kết.");
        }
        categoryRepository.delete(cat);
    }

    @Transactional(readOnly = true)
    public List<BrandResponse> getAllBrandsAdmin(String keyword) {
        String kw = keyword != null ? keyword.trim().toLowerCase(Locale.ROOT) : "";
        return brandRepository.findAllByOrderByDisplayOrderAscIdAsc()
                .stream()
                .filter(b -> kw.isEmpty()
                        || b.getName().toLowerCase(Locale.ROOT).contains(kw)
                        || b.getSlug().toLowerCase(Locale.ROOT).contains(kw))
                .map(b -> BrandResponse.builder()
                        .id(b.getId())
                        .name(b.getName())
                        .slug(b.getSlug())
                        .logoUrl(b.getLogoUrl())
                        .description(b.getDescription())
                        .displayOrder(b.getDisplayOrder())
                        .isActive(b.getIsActive())
                        .productCount(productRepository.countByBrand_Id(b.getId()))
                        .build())
                .toList();
    }

    @Transactional
    public BrandResponse createBrand(UpsertBrandRequest req) {
        String cleanName = req.getName().trim();
        String slug = (req.getSlug() != null && !req.getSlug().isBlank())
                ? SlugUtils.toSlug(req.getSlug())
                : SlugUtils.toSlug(cleanName);
        if (brandRepository.existsByNameIgnoreCase(cleanName)) {
            throw new AppException(HttpStatus.CONFLICT, "DUPLICATE_BRAND_NAME",
                    "Thương hiệu '" + cleanName + "' đã tồn tại.");
        }
        if (brandRepository.existsBySlug(slug)) {
            throw new AppException(HttpStatus.CONFLICT, "DUPLICATE_BRAND_SLUG",
                    "Slug thương hiệu '" + slug + "' đã tồn tại.");
        }

        Brand saved = brandRepository.save(Brand.builder()
                .name(cleanName)
                .slug(slug)
                .logoUrl(req.getLogoUrl())
                .description(req.getDescription())
                .displayOrder(req.getDisplayOrder() != null ? req.getDisplayOrder() : 0)
                .isActive(req.getIsActive() != null ? req.getIsActive() : true)
                .build());

        return BrandResponse.builder()
                .id(saved.getId())
                .name(saved.getName())
                .slug(saved.getSlug())
                .logoUrl(saved.getLogoUrl())
                .description(saved.getDescription())
                .displayOrder(saved.getDisplayOrder())
                .isActive(saved.getIsActive())
                .productCount(0L)
                .build();
    }

    @Transactional
    public BrandResponse updateBrand(Long id, UpsertBrandRequest req) {
        Brand brand = brandRepository.findById(id)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy thương hiệu #" + id));

        String cleanName = req.getName().trim();
        String slug = (req.getSlug() != null && !req.getSlug().isBlank())
                ? SlugUtils.toSlug(req.getSlug())
                : SlugUtils.toSlug(cleanName);

        if (brandRepository.existsByNameIgnoreCaseAndIdNot(cleanName, id)) {
            throw new AppException(HttpStatus.CONFLICT, "DUPLICATE_BRAND_NAME",
                    "Tên thương hiệu '" + cleanName + "' đã tồn tại.");
        }
        if (brandRepository.existsBySlugAndIdNot(slug, id)) {
            throw new AppException(HttpStatus.CONFLICT, "DUPLICATE_BRAND_SLUG",
                    "Slug thương hiệu '" + slug + "' đã tồn tại.");
        }

        brand.setName(cleanName);
        brand.setSlug(slug);
        brand.setLogoUrl(req.getLogoUrl());
        brand.setDescription(req.getDescription());
        if (req.getDisplayOrder() != null) brand.setDisplayOrder(req.getDisplayOrder());
        if (req.getIsActive() != null) brand.setIsActive(req.getIsActive());

        Brand saved = brandRepository.save(brand);
        return BrandResponse.builder()
                .id(saved.getId())
                .name(saved.getName())
                .slug(saved.getSlug())
                .logoUrl(saved.getLogoUrl())
                .description(saved.getDescription())
                .displayOrder(saved.getDisplayOrder())
                .isActive(saved.getIsActive())
                .productCount(productRepository.countByBrand_Id(saved.getId()))
                .build();
    }

    @Transactional
    public void deleteBrand(Long id) {
        Brand brand = brandRepository.findById(id)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy thương hiệu #" + id));

        long linkedProducts = productRepository.countByBrand_Id(id);
        if (linkedProducts > 0) {
            throw new AppException(HttpStatus.CONFLICT, "BRAND_HAS_PRODUCTS",
                    "Không thể xóa thương hiệu '" + brand.getName()
                            + "' vì đang có " + linkedProducts + " sản phẩm liên kết.");
        }
        brandRepository.delete(brand);
    }

    // =========================================================================
    // CN 09: QUẢN LÝ SẢN PHẨM, BIẾN THỂ SKU, UPLOAD ẢNH & CỜ IMEI
    // =========================================================================

    @Transactional(readOnly = true)
    public List<ProductResponse> getAllProductsAdmin(String keyword, Long categoryId, Long brandId, String productType) {
        List<Product> allProducts = productRepository.findAllWithCategoryAndBrand();
        if (allProducts.isEmpty()) return List.of();

        List<Long> productIds = allProducts.stream().map(Product::getId).toList();
        List<ProductSku> rawSkus = productSkuRepository.findByProductIdInOrderBySalePriceAscIdAsc(productIds);
        Map<Long, Long> stockBySkuId = catalogService.loadAvailableStockBySkuIds(rawSkus);
        Map<Long, List<ProductSkuResponse>> skusByProd = rawSkus.stream()
                .map(s -> catalogService.toSkuResponse(s, stockBySkuId.getOrDefault(s.getId(), 0L)))
                .collect(Collectors.groupingBy(ProductSkuResponse::getProductId));

        Map<Long, List<ProductResponse.ProductImageDto>> imgsByProd = productImageRepository
                .findByProductIdInOrderByIsPrimaryDescDisplayOrderAscIdAsc(productIds)
                .stream()
                .map(catalogService::toImageDto)
                .collect(Collectors.groupingBy(ProductResponse.ProductImageDto::getProductId));

        Map<Long, Long> stockByProd = new HashMap<>();
        for (Object[] row : storeInventoryRepository.sumAvailableQuantityGroupByProductId()) {
            stockByProd.put(((Number) row[0]).longValue(), row[1] != null ? ((Number) row[1]).longValue() : 0L);
        }

        String kw = keyword != null ? keyword.trim().toLowerCase(Locale.ROOT) : "";
        String type = productType != null ? productType.trim() : "";

        return allProducts.stream()
                .filter(p -> {
                    if (categoryId != null && !p.getCategory().getId().equals(categoryId)) return false;
                    if (brandId != null && !p.getBrand().getId().equals(brandId)) return false;
                    if (!type.isEmpty() && !"ALL".equalsIgnoreCase(type) && !p.getProductType().equalsIgnoreCase(type)) {
                        return false;
                    }
                    if (!kw.isEmpty()) {
                        List<ProductSkuResponse> skus = skusByProd.getOrDefault(p.getId(), List.of());
                        boolean mName = p.getName().toLowerCase(Locale.ROOT).contains(kw);
                        boolean mSlug = p.getSlug().toLowerCase(Locale.ROOT).contains(kw);
                        boolean mSku = skus.stream().anyMatch(s -> s.getSkuCode().toLowerCase(Locale.ROOT).contains(kw));
                        return mName || mSlug || mSku;
                    }
                    return true;
                })
                .map(p -> catalogService.toProductResponse(
                        p,
                        skusByProd.getOrDefault(p.getId(), List.of()),
                        imgsByProd.getOrDefault(p.getId(), List.of()),
                        List.of(),
                        stockByProd.getOrDefault(p.getId(), 0L)
                ))
                .toList();
    }

    @Transactional
    public ProductResponse createProduct(UpsertProductRequest req) {
        rejectDirectStockMutation(req.getQuantity(), req.getAvailableQuantity());

        Category category = categoryRepository.findById(req.getCategoryId())
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy danh mục sản phẩm."));
        Brand brand = brandRepository.findById(req.getBrandId())
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy thương hiệu."));

        String type = req.getProductType().trim().toUpperCase(Locale.ROOT);
        if (!VALID_PRODUCT_TYPES.contains(type)) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_PRODUCT_TYPE",
                    "Loại sản phẩm không hợp lệ (chỉ chấp nhận PHONE, ACCESSORY, COMPONENT).");
        }

        // CN 09 Bước 3: Bắt buộc kích hoạt cờ requires_serial = true cho Điện thoại (PHONE)
        boolean requiresSerial = "PHONE".equals(type) || Boolean.TRUE.equals(req.getRequiresSerial());

        BigDecimal vatRate = normalizeVatRate(req.getVatRate());
        String slug = (req.getSlug() != null && !req.getSlug().isBlank())
                ? SlugUtils.toSlug(req.getSlug())
                : SlugUtils.toSlug(req.getName());
        if (productRepository.existsBySlug(slug)) {
            throw new AppException(HttpStatus.CONFLICT, "DUPLICATE_PRODUCT_SLUG",
                    "Đường dẫn slug sản phẩm '" + slug + "' đã tồn tại.");
        }

        Product product = Product.builder()
                .category(category)
                .brand(brand)
                .name(req.getName().trim())
                .slug(slug)
                .productType(type)
                .requiresSerial(requiresSerial)
                .warrantyMonths(req.getWarrantyMonths() != null ? req.getWarrantyMonths() : (short) 12)
                .vatRate(vatRate)
                .shortDescription(req.getShortDescription())
                .highlights(sanitizeHighlights(req.getHighlights()))
                .description(req.getDescription())
                .thumbnailUrl(req.getThumbnailUrl())
                .sourceUrl(req.getSourceUrl() != null && !req.getSourceUrl().isBlank() ? req.getSourceUrl().trim() : null)
                .specifications(req.getSpecifications() != null ? req.getSpecifications() : new HashMap<>())
                .minPrice(BigDecimal.ZERO)
                .maxPrice(BigDecimal.ZERO)
                .isActive(req.getIsActive() != null ? req.getIsActive() : true)
                .build();

        Product savedProduct = productRepository.save(product);

        if (req.getGalleryImages() != null && !req.getGalleryImages().isEmpty()) {
            saveStructuredGalleryImages(savedProduct, req.getGalleryImages());
        } else if (req.getGalleryImageUrls() != null && !req.getGalleryImageUrls().isEmpty()) {
            saveGalleryImages(savedProduct.getId(), req.getGalleryImageUrls(), savedProduct.getName(), savedProduct.getSourceUrl());
        }

        if (req.getSkus() != null && !req.getSkus().isEmpty()) {
            for (UpsertSkuRequest skuReq : req.getSkus()) {
                createSkuInternal(savedProduct, skuReq);
            }
            recalculateProductPriceRange(savedProduct);
        }

        return getAdminProductById(savedProduct.getId());
    }

    @Transactional
    public ProductResponse updateProduct(Long id, UpsertProductRequest req) {
        rejectDirectStockMutation(req.getQuantity(), req.getAvailableQuantity());

        Product product = productRepository.findByIdWithCategoryAndBrand(id)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy sản phẩm #" + id));

        Category category = categoryRepository.findById(req.getCategoryId())
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy danh mục sản phẩm."));
        Brand brand = brandRepository.findById(req.getBrandId())
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy thương hiệu."));

        String type = req.getProductType().trim().toUpperCase(Locale.ROOT);
        if (!VALID_PRODUCT_TYPES.contains(type)) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_PRODUCT_TYPE", "Loại sản phẩm không hợp lệ.");
        }

        boolean requiresSerial = "PHONE".equals(type) || Boolean.TRUE.equals(req.getRequiresSerial());

        String slug = (req.getSlug() != null && !req.getSlug().isBlank())
                ? SlugUtils.toSlug(req.getSlug())
                : SlugUtils.toSlug(req.getName());
        if (productRepository.existsBySlugAndIdNot(slug, id)) {
            throw new AppException(HttpStatus.CONFLICT, "DUPLICATE_PRODUCT_SLUG",
                    "Đường dẫn slug sản phẩm '" + slug + "' đã được sử dụng.");
        }

        product.setCategory(category);
        product.setBrand(brand);
        product.setName(req.getName().trim());
        product.setSlug(slug);
        product.setProductType(type);
        product.setRequiresSerial(requiresSerial);
        if (req.getWarrantyMonths() != null) product.setWarrantyMonths(req.getWarrantyMonths());
        if (req.getVatRate() != null) product.setVatRate(normalizeVatRate(req.getVatRate()));
        product.setShortDescription(req.getShortDescription());
        if (req.getHighlights() != null) {
            product.setHighlights(sanitizeHighlights(req.getHighlights()));
        }
        product.setDescription(req.getDescription());
        product.setThumbnailUrl(req.getThumbnailUrl());
        if (req.getSourceUrl() != null) {
            product.setSourceUrl(req.getSourceUrl().isBlank() ? null : req.getSourceUrl().trim());
        }
        if (req.getSpecifications() != null) product.setSpecifications(req.getSpecifications());
        if (req.getIsActive() != null) product.setIsActive(req.getIsActive());

        productRepository.save(product);

        if (req.getGalleryImages() != null) {
            productImageRepository.deleteByProductId(id);
            saveStructuredGalleryImages(product, req.getGalleryImages());
        } else if (req.getGalleryImageUrls() != null) {
            productImageRepository.deleteByProductId(id);
            saveGalleryImages(id, req.getGalleryImageUrls(), product.getName(), product.getSourceUrl());
        }

        recalculateProductPriceRange(product);
        return getAdminProductById(id);
    }

    @Transactional
    public ProductResponse updateProductImages(Long productId, List<UpsertProductImageRequest> images) {
        Product product = productRepository.findByIdWithCategoryAndBrand(productId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy sản phẩm #" + productId));
        productImageRepository.deleteByProductId(productId);
        if (images != null && !images.isEmpty()) {
            saveStructuredGalleryImages(product, images);
        } else {
            product.setThumbnailUrl(null);
            productRepository.save(product);
        }
        return getAdminProductById(productId);
    }

    @Transactional
    public ProductResponse toggleProductVisibility(Long id, boolean isActive) {
        Product product = productRepository.findByIdWithCategoryAndBrand(id)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy sản phẩm #" + id));
        product.setIsActive(isActive);
        productRepository.save(product);
        return getAdminProductById(id);
    }

    @Transactional
    public ProductSkuResponse createSku(Long productId, UpsertSkuRequest req) {
        Product product = productRepository.findByIdWithCategoryAndBrand(productId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy sản phẩm #" + productId));
        ProductSku created = createSkuInternal(product, req);
        recalculateProductPriceRange(product);
        return catalogService.toSkuResponse(created);
    }

    @Transactional
    public ProductSkuResponse updateSku(Long skuId, UpsertSkuRequest req) {
        rejectDirectStockMutation(req.getQuantity(), req.getAvailableQuantity());

        ProductSku sku = productSkuRepository.findByIdWithProduct(skuId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy biến thể SKU #" + skuId));

        validatePrices(req.getListPrice(), req.getSalePrice());
        String cleanCode = req.getSkuCode().trim().toUpperCase(Locale.ROOT);
        if (productSkuRepository.existsBySkuCodeIgnoreCaseAndIdNot(cleanCode, skuId)) {
            throw new AppException(HttpStatus.CONFLICT, "DUPLICATE_SKU_CODE",
                    "Mã SKU '" + cleanCode + "' đã tồn tại.");
        }

        String cleanBarcode = req.getBarcode() != null && !req.getBarcode().isBlank() ? req.getBarcode().trim() : null;
        if (cleanBarcode != null && productSkuRepository.existsByBarcodeAndIdNot(cleanBarcode, skuId)) {
            throw new AppException(HttpStatus.CONFLICT, "DUPLICATE_BARCODE",
                    "Mã Barcode '" + cleanBarcode + "' đã tồn tại.");
        }

        Map<String, Object> nextAttrs = req.getVariantAttributes() != null
                ? sanitizeVariantAttributes(req.getVariantAttributes())
                : (sku.getVariantAttributes() != null ? sku.getVariantAttributes() : new HashMap<>());
        assertUniqueVariantCombination(sku.getProduct().getId(), nextAttrs, skuId);

        sku.setSkuCode(cleanCode);
        sku.setBarcode(cleanBarcode);
        sku.setName(req.getName().trim());
        if (req.getVariantAttributes() != null) sku.setVariantAttributes(nextAttrs);
        if (req.getTechSpecs() != null) sku.setTechSpecs(req.getTechSpecs());
        sku.setListPrice(req.getListPrice());
        sku.setSalePrice(req.getSalePrice());
        if (req.getWeightGrams() != null) sku.setWeightGrams(req.getWeightGrams());
        sku.setThumbnailUrl(req.getThumbnailUrl());
        if (req.getIsActive() != null) sku.setIsActive(req.getIsActive());

        ProductSku saved = productSkuRepository.save(sku);
        recalculateProductPriceRange(sku.getProduct());
        return catalogService.toSkuResponse(saved);
    }

    @Transactional
    public ProductSkuResponse toggleSkuVisibility(Long skuId, boolean isActive) {
        ProductSku sku = productSkuRepository.findByIdWithProduct(skuId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy biến thể SKU #" + skuId));
        sku.setIsActive(isActive);
        ProductSku saved = productSkuRepository.save(sku);
        recalculateProductPriceRange(sku.getProduct());
        return catalogService.toSkuResponse(saved);
    }

    public String uploadProductImage(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "EMPTY_FILE", "Vui lòng chọn tệp hình ảnh cần tải lên.");
        }
        String contentType = file.getContentType() != null ? file.getContentType().toLowerCase(Locale.ROOT) : "";
        if (!contentType.startsWith("image/")) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_IMAGE_TYPE",
                    "Chỉ cho phép tải lên tệp hình ảnh (PNG, JPG, WEBP, SVG).");
        }

        try {
            Path dir = Paths.get(uploadDir).toAbsolutePath().normalize();
            Files.createDirectories(dir);
            String original = file.getOriginalFilename() != null ? file.getOriginalFilename() : "image.png";
            String ext = original.contains(".") ? original.substring(original.lastIndexOf('.')) : ".png";
            ext = ext.replaceAll("[^a-zA-Z0-9.]", "");
            String filename = "prod_" + System.currentTimeMillis() + "_" + UUID.randomUUID().toString().substring(0, 8) + ext;
            Path target = dir.resolve(filename);
            Files.copy(file.getInputStream(), target, StandardCopyOption.REPLACE_EXISTING);
            return "/uploads/" + filename;
        } catch (IOException e) {
            throw new AppException(HttpStatus.INTERNAL_SERVER_ERROR, "UPLOAD_FAILED",
                    "Không thể lưu tệp hình ảnh tải lên.");
        }
    }

    private ProductSku createSkuInternal(Product product, UpsertSkuRequest req) {
        rejectDirectStockMutation(req.getQuantity(), req.getAvailableQuantity());
        validatePrices(req.getListPrice(), req.getSalePrice());

        String cleanCode = req.getSkuCode().trim().toUpperCase(Locale.ROOT);
        if (productSkuRepository.existsBySkuCodeIgnoreCase(cleanCode)) {
            throw new AppException(HttpStatus.CONFLICT, "DUPLICATE_SKU_CODE",
                    "Mã SKU '" + cleanCode + "' đã tồn tại trên hệ thống.");
        }

        String cleanBarcode = req.getBarcode() != null && !req.getBarcode().isBlank() ? req.getBarcode().trim() : null;
        if (cleanBarcode != null && productSkuRepository.existsByBarcode(cleanBarcode)) {
            throw new AppException(HttpStatus.CONFLICT, "DUPLICATE_BARCODE",
                    "Mã Barcode '" + cleanBarcode + "' đã tồn tại trên hệ thống.");
        }

        Map<String, Object> cleanVariantAttrs = sanitizeVariantAttributes(req.getVariantAttributes());
        assertUniqueVariantCombination(product.getId(), cleanVariantAttrs, null);

        ProductSku sku = ProductSku.builder()
                .product(product)
                .skuCode(cleanCode)
                .barcode(cleanBarcode)
                .name(req.getName().trim())
                .variantAttributes(cleanVariantAttrs)
                .techSpecs(req.getTechSpecs() != null ? req.getTechSpecs() : new HashMap<>())
                .listPrice(req.getListPrice())
                .salePrice(req.getSalePrice())
                .weightGrams(req.getWeightGrams() != null ? req.getWeightGrams() : 250)
                .thumbnailUrl(req.getThumbnailUrl() != null ? req.getThumbnailUrl() : product.getThumbnailUrl())
                .isActive(req.getIsActive() != null ? req.getIsActive() : true)
                .build();
        ProductSku savedSku = productSkuRepository.save(sku);
        initializeZeroStoreInventoriesForSku(savedSku);
        return savedSku;
    }

    private void initializeZeroStoreInventoriesForSku(ProductSku sku) {
        List<Store> stores = storeRepository.findAll();
        for (Store store : stores) {
            storeInventoryRepository.save(StoreInventory.builder()
                    .store(store)
                    .sku(sku)
                    .quantity(0)
                    .reservedQuantity(0)
                    .transferHoldQuantity(0)
                    .build());
        }
    }

    private Map<String, Object> sanitizeVariantAttributes(Map<String, Object> raw) {
        Map<String, Object> clean = new LinkedHashMap<>();
        if (raw == null) {
            return clean;
        }
        for (Map.Entry<String, Object> entry : raw.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null) continue;
            String key = entry.getKey().trim();
            String valStr = String.valueOf(entry.getValue()).trim();
            if (key.isEmpty() || valStr.isEmpty()) continue;
            clean.put(key, entry.getValue() instanceof String ? valStr : entry.getValue());
        }
        return clean;
    }

    private String canonicalizeVariantSignature(Map<String, Object> attrs) {
        if (attrs == null || attrs.isEmpty()) {
            return "";
        }
        TreeMap<String, String> sorted = new TreeMap<>();
        for (Map.Entry<String, Object> entry : attrs.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null) continue;
            String k = entry.getKey().trim().toLowerCase(Locale.ROOT);
            if ("storage".equals(k) || "capacity".equals(k)) {
                k = "rom";
            }
            String v = String.valueOf(entry.getValue()).trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
            if (!k.isEmpty() && !v.isEmpty()) {
                sorted.put(k, v);
            }
        }
        return sorted.entrySet().stream()
                .map(e -> e.getKey() + "=" + e.getValue())
                .collect(Collectors.joining("|"));
    }

    private void assertUniqueVariantCombination(Long productId, Map<String, Object> attrs, Long excludeSkuId) {
        String candidateSig = canonicalizeVariantSignature(attrs);
        List<ProductSku> existingSkus = productSkuRepository.findByProductIdOrderBySalePriceAscIdAsc(productId);
        for (ProductSku existing : existingSkus) {
            if (excludeSkuId != null && excludeSkuId.equals(existing.getId())) {
                continue;
            }
            String existingSig = canonicalizeVariantSignature(existing.getVariantAttributes());
            if (candidateSig.equals(existingSig)) {
                throw new AppException(HttpStatus.CONFLICT, "DUPLICATE_VARIANT_COMBINATION",
                        "Tổ hợp thuộc tính phiên bản này đã tồn tại trong sản phẩm (trùng với mã SKU '" + existing.getSkuCode() + "').");
            }
        }
    }

    private void recalculateProductPriceRange(Product product) {
        List<ProductSku> activeSkus = productSkuRepository.findByProductIdAndIsActiveTrueOrderBySalePriceAscIdAsc(product.getId());
        if (activeSkus.isEmpty()) {
            activeSkus = productSkuRepository.findByProductIdOrderBySalePriceAscIdAsc(product.getId());
        }
        if (!activeSkus.isEmpty()) {
            BigDecimal min = activeSkus.stream().map(ProductSku::getSalePrice).min(BigDecimal::compareTo).orElse(BigDecimal.ZERO);
            BigDecimal max = activeSkus.stream().map(ProductSku::getSalePrice).max(BigDecimal::compareTo).orElse(BigDecimal.ZERO);
            product.setMinPrice(min);
            product.setMaxPrice(max);
            productRepository.save(product);
        }
    }

    private void saveGalleryImages(Long productId, List<String> urls, String altText, String sourcePageUrl) {
        short idx = 0;
        Set<String> seenUrls = new HashSet<>();
        for (String url : urls) {
            if (url == null || url.isBlank()) continue;
            String trimmed = url.trim();
            if (!seenUrls.add(trimmed)) continue;
            productImageRepository.save(ProductImage.builder()
                    .productId(productId)
                    .imageUrl(trimmed)
                    .altText(altText)
                    .sourcePageUrl(sourcePageUrl)
                    .displayOrder(idx)
                    .isPrimary(idx == 0)
                    .build());
            idx++;
        }
    }

    private void saveStructuredGalleryImages(Product product, List<UpsertProductImageRequest> items) {
        if (items == null || items.isEmpty()) {
            return;
        }
        List<UpsertProductImageRequest> validItems = items.stream()
                .filter(it -> it != null && it.getImageUrl() != null && !it.getImageUrl().isBlank())
                .toList();
        if (validItems.isEmpty()) {
            return;
        }

        boolean hasExplicitPrimary = validItems.stream().anyMatch(it -> Boolean.TRUE.equals(it.getIsPrimary()));
        short idx = 0;
        boolean primaryAssigned = false;
        String primaryUrl = null;
        Set<String> seenKeys = new HashSet<>();

        for (UpsertProductImageRequest item : validItems) {
            String cleanUrl = item.getImageUrl().trim();
            String cleanColor = item.getColorLabel() != null && !item.getColorLabel().isBlank()
                    ? item.getColorLabel().trim()
                    : null;
            String dedupKey = cleanUrl + "|" + (cleanColor != null ? cleanColor.toLowerCase(Locale.ROOT) : "") + "|" + (item.getSkuId() != null ? item.getSkuId() : "");
            if (!seenKeys.add(dedupKey)) {
                continue;
            }
            boolean isPrim = !primaryAssigned && (hasExplicitPrimary ? Boolean.TRUE.equals(item.getIsPrimary()) : idx == 0);
            if (isPrim) {
                primaryAssigned = true;
                primaryUrl = cleanUrl;
            }
            short order = item.getDisplayOrder() != null ? item.getDisplayOrder() : idx;
            productImageRepository.save(ProductImage.builder()
                    .productId(product.getId())
                    .skuId(item.getSkuId())
                    .imageUrl(cleanUrl)
                    .altText(item.getAltText() != null && !item.getAltText().isBlank() ? item.getAltText().trim() : product.getName())
                    .colorLabel(cleanColor)
                    .sourcePageUrl(item.getSourcePageUrl() != null && !item.getSourcePageUrl().isBlank()
                            ? item.getSourcePageUrl().trim()
                            : product.getSourceUrl())
                    .displayOrder(order)
                    .isPrimary(isPrim)
                    .build());
            idx++;
        }

        if (primaryUrl != null && (product.getThumbnailUrl() == null || product.getThumbnailUrl().isBlank())) {
            product.setThumbnailUrl(primaryUrl);
            productRepository.save(product);
        }
    }

    private ProductResponse getAdminProductById(Long productId) {
        Product p = productRepository.findByIdWithCategoryAndBrand(productId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy sản phẩm."));
        List<ProductSku> rawSkus = productSkuRepository.findByProductIdOrderBySalePriceAscIdAsc(productId);
        Map<Long, Long> stockBySkuId = catalogService.loadAvailableStockBySkuIds(rawSkus);
        List<ProductSkuResponse> skus = rawSkus.stream()
                .map(s -> catalogService.toSkuResponse(s, stockBySkuId.getOrDefault(s.getId(), 0L)))
                .toList();
        List<ProductResponse.ProductImageDto> images = productImageRepository
                .findByProductIdOrderByIsPrimaryDescDisplayOrderAscIdAsc(productId)
                .stream()
                .map(catalogService::toImageDto)
                .toList();
        Long stock = storeInventoryRepository.sumAvailableQuantityByProductId(productId);
        return catalogService.toProductResponse(p, skus, images, List.of(), stock != null ? stock : 0L);
    }

    private void rejectDirectStockMutation(Integer quantity, Integer availableQuantity) {
        if (quantity != null || availableQuantity != null) {
            throw new AppException(HttpStatus.BAD_REQUEST, "DIRECT_STOCK_EDIT_FORBIDDEN",
                    "Không được phép chỉnh sửa số lượng tồn kho trực tiếp tại màn hình sản phẩm. Vui lòng thực hiện tại mục Nhập kho hoặc Kiểm kê.");
        }
    }

    private void validatePrices(BigDecimal listPrice, BigDecimal salePrice) {
        if (salePrice.compareTo(listPrice) > 0) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_SKU_PRICES",
                    "Giá bán khuyến mại không được lớn hơn giá niêm yết.");
        }
    }

    private List<String> sanitizeHighlights(List<String> raw) {
        if (raw == null) {
            return new ArrayList<>();
        }
        return raw.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toCollection(ArrayList::new));
    }

    private BigDecimal normalizeVatRate(BigDecimal raw) {
        if (raw == null) return new BigDecimal("10.00");
        BigDecimal scaled = raw.setScale(2, java.math.RoundingMode.HALF_UP);
        if (!VALID_VAT_RATES.contains(scaled)) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_VAT_RATE",
                    "Thuế suất VAT chỉ chấp nhận các mức: 0%, 5%, 8% hoặc 10%.");
        }
        return scaled;
    }

    // =========================================================================
    // CN 22: ADMIN QUẢN LÝ DÒNG MÁY ĐIỆN THOẠI & TƯƠNG THÍCH PHỤ KIỆN
    // =========================================================================

    @Transactional(readOnly = true)
    public List<CatalogService.DeviceModelDto> getAllDeviceModelsAdmin() {
        return deviceModelRepository.findAllWithBrand()
                .stream()
                .map(dm -> CatalogService.DeviceModelDto.builder()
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

    @Transactional
    public CatalogService.DeviceModelDto createDeviceModel(UpsertDeviceModelRequest req) {
        Brand brand = brandRepository.findById(req.getBrandId())
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy thương hiệu."));
        String slug = (req.getSlug() != null && !req.getSlug().isBlank())
                ? SlugUtils.toSlug(req.getSlug())
                : "model-" + SlugUtils.toSlug(req.getModelName());
        if (deviceModelRepository.existsBySlugIgnoreCase(slug)) {
            throw new AppException(HttpStatus.CONFLICT, "DUPLICATE_DEVICE_MODEL",
                    "Dòng máy có slug '" + slug + "' đã tồn tại.");
        }
        DeviceModel saved = deviceModelRepository.save(DeviceModel.builder()
                .brand(brand)
                .productId(req.getProductId())
                .modelName(req.getModelName().trim())
                .slug(slug)
                .releaseYear(req.getReleaseYear())
                .isActive(req.getIsActive() != null ? req.getIsActive() : true)
                .build());

        return CatalogService.DeviceModelDto.builder()
                .id(saved.getId())
                .brandId(brand.getId())
                .brandName(brand.getName())
                .brandSlug(brand.getSlug())
                .productId(saved.getProductId())
                .modelName(saved.getModelName())
                .slug(saved.getSlug())
                .releaseYear(saved.getReleaseYear())
                .isActive(saved.getIsActive())
                .build();
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getProductCompatibilitiesAdmin(Long productId) {
        return compatibilityRepository.findByAccessoryProductIdWithDeviceModel(productId)
                .stream()
                .map(adc -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", adc.getId());
                    m.put("deviceModelId", adc.getDeviceModel().getId());
                    m.put("modelName", adc.getDeviceModel().getModelName());
                    m.put("slug", adc.getDeviceModel().getSlug());
                    m.put("brandName", adc.getDeviceModel().getBrand().getName());
                    m.put("compatibilityNote", adc.getCompatibilityNote());
                    return m;
                })
                .toList();
    }

    @Transactional
    public List<Map<String, Object>> updateProductCompatibilities(
            Long productId,
            List<CompatibilityItemRequest> items
    ) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy sản phẩm."));
        compatibilityRepository.deleteByAccessoryProductId(product.getId());
        compatibilityRepository.flush();

        if (items != null) {
            Set<Long> seenModelIds = new HashSet<>();
            for (CompatibilityItemRequest item : items) {
                if (item.getDeviceModelId() == null || !seenModelIds.add(item.getDeviceModelId())) {
                    continue;
                }
                DeviceModel dm = deviceModelRepository.findById(item.getDeviceModelId())
                        .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND,
                                "Không tìm thấy dòng máy #" + item.getDeviceModelId()));
                compatibilityRepository.save(AccessoryDeviceCompatibility.builder()
                        .accessoryProductId(product.getId())
                        .deviceModel(dm)
                        .compatibilityNote(item.getCompatibilityNote())
                        .build());
            }
        }
        return getProductCompatibilitiesAdmin(productId);
    }

    // =========================================================================
    // CN 23: ADMIN QUẢN LÝ COMBO MUA KÈM TRỢ GIÁ (CROSS-SELLING)
    // =========================================================================

    @Transactional(readOnly = true)
    public List<CatalogService.CrossSellComboDto> getCrossSellCombosAdmin(Long mainProductId) {
        List<CrossSellCombo> combos = crossSellComboRepository.findAllCombosByMainProductIdAdmin(mainProductId);
        List<ProductSku> skus = combos.stream().map(CrossSellCombo::getCompanionSku).toList();
        Map<Long, Long> stockBySkuId = catalogService.loadAvailableStockBySkuIds(skus);
        return combos.stream()
                .map(c -> catalogService.toCrossSellComboDto(c, stockBySkuId.getOrDefault(c.getCompanionSku().getId(), 0L)))
                .toList();
    }

    @Transactional
    public CatalogService.CrossSellComboDto upsertCrossSellCombo(
            Long mainProductId,
            UpsertCrossSellComboRequest req
    ) {
        Product mainProd = productRepository.findById(mainProductId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy sản phẩm chính."));
        ProductSku companionSku = productSkuRepository.findById(req.getCompanionSkuId())
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy SKU phụ kiện mua kèm."));
        if (companionSku.getProduct().getId().equals(mainProd.getId())) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_COMPANION_SKU",
                    "Không thể chọn chính sản phẩm đó làm phụ kiện mua kèm.");
        }

        String dType = req.getDiscountType().trim().toUpperCase(Locale.ROOT);
        if (!Set.of("PERCENTAGE", "FIXED_AMOUNT", "COMBO_PRICE").contains(dType)) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_DISCOUNT_TYPE",
                    "Loại ưu đãi chỉ chấp nhận PERCENTAGE, FIXED_AMOUNT hoặc COMBO_PRICE.");
        }
        if ("PERCENTAGE".equals(dType) && req.getDiscountValue().compareTo(new BigDecimal("100")) > 0) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_DISCOUNT_VALUE",
                    "Tỷ lệ giảm giá phần trăm không được vượt quá 100%.");
        }

        CrossSellCombo entity = crossSellComboRepository
                .findByMainProductIdAndCompanionSku_Id(mainProductId, companionSku.getId())
                .orElseGet(() -> CrossSellCombo.builder()
                        .mainProductId(mainProductId)
                        .companionSku(companionSku)
                        .build());

        entity.setDiscountType(dType);
        entity.setDiscountValue(req.getDiscountValue());
        entity.setMaxQuantityPerOrder(req.getMaxQuantityPerOrder() != null ? req.getMaxQuantityPerOrder() : 1);
        entity.setDisplayOrder(req.getDisplayOrder() != null ? req.getDisplayOrder() : 0);
        entity.setIsActive(req.getIsActive() != null ? req.getIsActive() : true);

        CrossSellCombo saved = crossSellComboRepository.save(entity);
        Long avail = storeInventoryRepository.sumAvailableQuantityBySkuId(companionSku.getId());
        return catalogService.toCrossSellComboDto(saved, avail != null ? avail : 0L);
    }

    @Transactional
    public void deleteCrossSellCombo(Long comboId) {
        CrossSellCombo combo = crossSellComboRepository.findById(comboId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy cấu hình combo mua kèm."));
        crossSellComboRepository.delete(combo);
    }
}
