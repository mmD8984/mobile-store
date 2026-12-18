package com.mobileshop.backend.controller;

import com.mobileshop.backend.dto.response.ApiResponse;
import com.mobileshop.backend.dto.response.ProductResponse;
import com.mobileshop.backend.dto.response.ProductReviewResponse;
import com.mobileshop.backend.service.CatalogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.*;

@RestController
@RequestMapping("/api/v1/products")
@RequiredArgsConstructor
@Tag(
    name = "CN 05, 06, 07, 21, 22, 23 - Sản phẩm, Lọc Động JSONB, Tương thích Dòng máy & Mua kèm",
    description = "Tra cứu danh sách sản phẩm phân trang dưới PostgreSQL, lọc JSONB GIN (@>), lọc phụ kiện tương thích và combo mua kèm trợ giá"
)
public class ProductController {

    private final CatalogService catalogService;

    @GetMapping
    @Operation(summary = "1. Lấy danh sách sản phẩm kèm biến thể SKU, bộ lọc đa tiêu chí, JSONB & tương thích dòng máy")
    public ResponseEntity<ApiResponse<List<ProductResponse>>> getProducts(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String productType,
            @RequestParam(required = false) String brandName,
            @RequestParam(required = false) String categorySlug,
            @RequestParam(required = false) BigDecimal minPrice,
            @RequestParam(required = false) BigDecimal maxPrice,
            @RequestParam(required = false) Boolean inStock,
            @RequestParam(required = false) String deviceModelSlug,
            @RequestParam(required = false, defaultValue = "DEFAULT") String sortBy,
            @RequestParam MultiValueMap<String, String> allQueryParams
    ) {
        Map<String, List<String>> specFilters = extractSpecFilters(allQueryParams);
        List<ProductResponse> products = catalogService.getProducts(
                keyword, productType, brandName, categorySlug,
                minPrice, maxPrice, inStock, deviceModelSlug, specFilters, sortBy
        );
        return ResponseEntity.ok(ApiResponse.<List<ProductResponse>>builder()
                .status(200)
                .message("Lấy danh sách sản phẩm thành công (" + products.size() + " sản phẩm).")
                .data(products)
                .build());
    }

    @GetMapping("/paged")
    @Operation(summary = "2. Lấy danh sách sản phẩm phân trang trực tiếp từ PostgreSQL (CN 05, 06, 21, 22)")
    public ResponseEntity<ApiResponse<CatalogService.PagedProductResult>> getProductsPaged(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String productType,
            @RequestParam(required = false) String brandName,
            @RequestParam(required = false) String categorySlug,
            @RequestParam(required = false) BigDecimal minPrice,
            @RequestParam(required = false) BigDecimal maxPrice,
            @RequestParam(required = false) Boolean inStock,
            @RequestParam(required = false) String deviceModelSlug,
            @RequestParam(required = false, defaultValue = "DEFAULT") String sortBy,
            @RequestParam(required = false, defaultValue = "1") int page,
            @RequestParam(required = false, defaultValue = "16") int size,
            @RequestParam MultiValueMap<String, String> allQueryParams
    ) {
        Map<String, List<String>> specFilters = extractSpecFilters(allQueryParams);
        CatalogService.PagedProductResult result = catalogService.getProductsPaged(
                keyword, productType, brandName, categorySlug,
                minPrice, maxPrice, inStock, deviceModelSlug, specFilters,
                sortBy, page, size
        );
        return ResponseEntity.ok(ApiResponse.<CatalogService.PagedProductResult>builder()
                .status(200)
                .message("Lấy trang sản phẩm thành công.")
                .data(result)
                .build());
    }

    @GetMapping("/{idOrSlug}")
    @Operation(summary = "3. Xem chi tiết sản phẩm kèm bộ sưu tập ảnh & biến thể SKU theo ID hoặc Slug (CN 07)")
    public ResponseEntity<ApiResponse<ProductResponse>> getProductByIdOrSlug(
            @PathVariable String idOrSlug
    ) {
        ProductResponse product = catalogService.getProductByIdOrSlug(idOrSlug);
        return ResponseEntity.ok(ApiResponse.<ProductResponse>builder()
                .status(200)
                .message("Lấy chi tiết sản phẩm thành công.")
                .data(product)
                .build());
    }

    @GetMapping("/{productId}/cross-sell-combos")
    @Operation(summary = "4. Lấy danh sách combo phụ kiện mua kèm trợ giá tương thích với máy (CN 23)")
    public ResponseEntity<ApiResponse<List<CatalogService.CrossSellComboDto>>> getCrossSellCombos(
            @PathVariable Long productId
    ) {
        List<CatalogService.CrossSellComboDto> combos = catalogService.getActiveCrossSellCombos(productId);
        return ResponseEntity.ok(ApiResponse.<List<CatalogService.CrossSellComboDto>>builder()
                .status(200)
                .message("Lấy danh sách phụ kiện mua kèm ưu đãi thành công.")
                .data(combos)
                .build());
    }

    @GetMapping("/{productId}/reviews")
    @Operation(summary = "5. Lấy danh sách đánh giá đã duyệt của sản phẩm")
    public ResponseEntity<ApiResponse<List<ProductReviewResponse>>> getProductReviews(
            @PathVariable Long productId
    ) {
        List<ProductReviewResponse> reviews = catalogService.getApprovedReviews(productId);
        return ResponseEntity.ok(ApiResponse.<List<ProductReviewResponse>>builder()
                .status(200)
                .message("Lấy danh sách đánh giá sản phẩm thành công.")
                .data(reviews)
                .build());
    }

    /**
     * Trích xuất các tham số lọc động theo quy ước `spec_<key>=val1,val2` từ URL query string.
     */
    private static Map<String, List<String>> extractSpecFilters(MultiValueMap<String, String> allQueryParams) {
        if (allQueryParams == null || allQueryParams.isEmpty()) {
            return Map.of();
        }
        Map<String, List<String>> map = new LinkedHashMap<>();
        for (Map.Entry<String, List<String>> entry : allQueryParams.entrySet()) {
            String paramName = entry.getKey();
            if (paramName != null && paramName.startsWith("spec_") && paramName.length() > 5) {
                String specKey = paramName.substring(5).trim();
                List<String> parsed = new ArrayList<>();
                if (entry.getValue() != null) {
                    for (String raw : entry.getValue()) {
                        if (raw != null) {
                            for (String token : raw.split(",")) {
                                String trimmed = token.trim();
                                if (!trimmed.isEmpty()) {
                                    parsed.add(trimmed);
                                }
                            }
                        }
                    }
                }
                if (!parsed.isEmpty()) {
                    map.put(specKey, parsed);
                }
            }
        }
        return map;
    }
}
