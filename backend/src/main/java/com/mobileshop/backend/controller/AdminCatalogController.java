package com.mobileshop.backend.controller;

import com.mobileshop.backend.dto.response.*;
import com.mobileshop.backend.service.AdminCatalogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(
    name = "CN 08 & CN 09 - Admin: Quản lý Danh mục, Thương hiệu, Sản phẩm & Biến thể SKU",
    description = "API quản trị cây danh mục, thương hiệu, sản phẩm, cờ IMEI và biến thể SKU dành riêng cho ADMIN"
)
public class AdminCatalogController {

    private final AdminCatalogService adminCatalogService;

    @Data
    public static class VisibilityPatchRequest {
        private Boolean isActive;
    }

    // --- CN 08: Categories ---
    @GetMapping("/categories")
    @Operation(summary = "1. Xem & tìm kiếm toàn bộ cây danh mục (bao gồm cả đang ẩn)")
    public ResponseEntity<ApiResponse<List<CategoryResponse>>> getCategories(
            @RequestParam(required = false) String keyword
    ) {
        return ResponseEntity.ok(ApiResponse.<List<CategoryResponse>>builder()
                .status(200)
                .message("Lấy danh sách danh mục quản trị thành công.")
                .data(adminCatalogService.getAllCategoriesAdmin(keyword))
                .build());
    }

    @PostMapping("/categories")
    @Operation(summary = "2. Thêm mới danh mục cha/con")
    public ResponseEntity<ApiResponse<CategoryResponse>> createCategory(
            @Valid @RequestBody AdminCatalogService.UpsertCategoryRequest request
    ) {
        CategoryResponse created = adminCatalogService.createCategory(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.<CategoryResponse>builder()
                .status(201)
                .message("Tạo danh mục mới thành công.")
                .data(created)
                .build());
    }

    @PutMapping("/categories/{id}")
    @Operation(summary = "3. Cập nhật thông tin danh mục")
    public ResponseEntity<ApiResponse<CategoryResponse>> updateCategory(
            @PathVariable Long id,
            @Valid @RequestBody AdminCatalogService.UpsertCategoryRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.<CategoryResponse>builder()
                .status(200)
                .message("Cập nhật danh mục thành công.")
                .data(adminCatalogService.updateCategory(id, request))
                .build());
    }

    @PatchMapping("/categories/{id}/visibility")
    @Operation(summary = "4. Ẩn / Hiện danh mục trên website")
    public ResponseEntity<ApiResponse<CategoryResponse>> toggleCategoryVisibility(
            @PathVariable Long id,
            @RequestBody VisibilityPatchRequest request
    ) {
        boolean active = request.getIsActive() != null ? request.getIsActive() : true;
        return ResponseEntity.ok(ApiResponse.<CategoryResponse>builder()
                .status(200)
                .message(active ? "Đã bật hiển thị danh mục." : "Đã ẩn danh mục trên website.")
                .data(adminCatalogService.toggleCategoryVisibility(id, active))
                .build());
    }

    @DeleteMapping("/categories/{id}")
    @Operation(summary = "5. Xóa danh mục (chặn nếu có danh mục con hoặc sản phẩm đang liên kết)")
    public ResponseEntity<ApiResponse<Void>> deleteCategory(@PathVariable Long id) {
        adminCatalogService.deleteCategory(id);
        return ResponseEntity.ok(ApiResponse.<Void>builder()
                .status(200)
                .message("Đã xóa danh mục thành công.")
                .build());
    }

    // --- CN 08: Brands ---
    @GetMapping("/brands")
    @Operation(summary = "6. Xem & tìm kiếm danh sách thương hiệu")
    public ResponseEntity<ApiResponse<List<BrandResponse>>> getBrands(
            @RequestParam(required = false) String keyword
    ) {
        return ResponseEntity.ok(ApiResponse.<List<BrandResponse>>builder()
                .status(200)
                .message("Lấy danh sách thương hiệu thành công.")
                .data(adminCatalogService.getAllBrandsAdmin(keyword))
                .build());
    }

    @PostMapping("/brands")
    @Operation(summary = "7. Thêm mới thương hiệu")
    public ResponseEntity<ApiResponse<BrandResponse>> createBrand(
            @Valid @RequestBody AdminCatalogService.UpsertBrandRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.<BrandResponse>builder()
                .status(201)
                .message("Tạo thương hiệu mới thành công.")
                .data(adminCatalogService.createBrand(request))
                .build());
    }

    @PutMapping("/brands/{id}")
    @Operation(summary = "8. Cập nhật thông tin thương hiệu")
    public ResponseEntity<ApiResponse<BrandResponse>> updateBrand(
            @PathVariable Long id,
            @Valid @RequestBody AdminCatalogService.UpsertBrandRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.<BrandResponse>builder()
                .status(200)
                .message("Cập nhật thương hiệu thành công.")
                .data(adminCatalogService.updateBrand(id, request))
                .build());
    }

    @DeleteMapping("/brands/{id}")
    @Operation(summary = "9. Xóa thương hiệu (chặn nếu đang có sản phẩm liên kết)")
    public ResponseEntity<ApiResponse<Void>> deleteBrand(@PathVariable Long id) {
        adminCatalogService.deleteBrand(id);
        return ResponseEntity.ok(ApiResponse.<Void>builder()
                .status(200)
                .message("Đã xóa thương hiệu thành công.")
                .build());
    }

    // --- CN 09: Products, SKUs & Image Upload ---
    @GetMapping("/products")
    @Operation(summary = "10. Xem danh sách toàn bộ sản phẩm & biến thể SKU (kèm sản phẩm đang ẩn)")
    public ResponseEntity<ApiResponse<List<ProductResponse>>> getProducts(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) Long brandId,
            @RequestParam(required = false) String productType
    ) {
        return ResponseEntity.ok(ApiResponse.<List<ProductResponse>>builder()
                .status(200)
                .message("Lấy danh sách sản phẩm quản trị thành công.")
                .data(adminCatalogService.getAllProductsAdmin(keyword, categoryId, brandId, productType))
                .build());
    }

    @PostMapping("/products")
    @Operation(summary = "11. Tạo mới sản phẩm (bắt buộc requires_serial=true với Điện thoại, khóa sửa tồn kho)")
    public ResponseEntity<ApiResponse<ProductResponse>> createProduct(
            @Valid @RequestBody AdminCatalogService.UpsertProductRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.<ProductResponse>builder()
                .status(201)
                .message("Tạo sản phẩm mới thành công.")
                .data(adminCatalogService.createProduct(request))
                .build());
    }

    @PutMapping("/products/{id}")
    @Operation(summary = "12. Cập nhật sản phẩm & cờ IMEI")
    public ResponseEntity<ApiResponse<ProductResponse>> updateProduct(
            @PathVariable Long id,
            @Valid @RequestBody AdminCatalogService.UpsertProductRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.<ProductResponse>builder()
                .status(200)
                .message("Cập nhật sản phẩm thành công.")
                .data(adminCatalogService.updateProduct(id, request))
                .build());
    }

    @PatchMapping("/products/{id}/visibility")
    @Operation(summary = "13. Ẩn / Hiện hoặc tạm ngừng kinh doanh sản phẩm")
    public ResponseEntity<ApiResponse<ProductResponse>> toggleProductVisibility(
            @PathVariable Long id,
            @RequestBody VisibilityPatchRequest request
    ) {
        boolean active = request.getIsActive() != null ? request.getIsActive() : true;
        return ResponseEntity.ok(ApiResponse.<ProductResponse>builder()
                .status(200)
                .message(active ? "Đã mở kinh doanh sản phẩm." : "Đã tạm ngừng kinh doanh sản phẩm.")
                .data(adminCatalogService.toggleProductVisibility(id, active))
                .build());
    }

    @PutMapping("/products/{id}/images")
    @Operation(summary = "13b. Cập nhật thư viện ảnh đa góc chụp và ảnh theo màu của sản phẩm")
    public ResponseEntity<ApiResponse<ProductResponse>> updateProductImages(
            @PathVariable Long id,
            @Valid @RequestBody List<AdminCatalogService.UpsertProductImageRequest> images
    ) {
        return ResponseEntity.ok(ApiResponse.<ProductResponse>builder()
                .status(200)
                .message("Cập nhật thư viện hình ảnh sản phẩm thành công.")
                .data(adminCatalogService.updateProductImages(id, images))
                .build());
    }

    @PostMapping("/products/{productId}/skus")
    @Operation(summary = "14. Thêm mới biến thể SKU cho sản phẩm")
    public ResponseEntity<ApiResponse<ProductSkuResponse>> createSku(
            @PathVariable Long productId,
            @Valid @RequestBody AdminCatalogService.UpsertSkuRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.<ProductSkuResponse>builder()
                .status(201)
                .message("Tạo biến thể SKU thành công.")
                .data(adminCatalogService.createSku(productId, request))
                .build());
    }

    @PutMapping("/skus/{skuId}")
    @Operation(summary = "15. Cập nhật thông tin biến thể SKU (giá niêm yết, giá bán, thuộc tính)")
    public ResponseEntity<ApiResponse<ProductSkuResponse>> updateSku(
            @PathVariable Long skuId,
            @Valid @RequestBody AdminCatalogService.UpsertSkuRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.<ProductSkuResponse>builder()
                .status(200)
                .message("Cập nhật biến thể SKU thành công.")
                .data(adminCatalogService.updateSku(skuId, request))
                .build());
    }

    @PatchMapping("/skus/{skuId}/visibility")
    @Operation(summary = "16. Ẩn / Hiện biến thể SKU")
    public ResponseEntity<ApiResponse<ProductSkuResponse>> toggleSkuVisibility(
            @PathVariable Long skuId,
            @RequestBody VisibilityPatchRequest request
    ) {
        boolean active = request.getIsActive() != null ? request.getIsActive() : true;
        return ResponseEntity.ok(ApiResponse.<ProductSkuResponse>builder()
                .status(200)
                .message(active ? "Đã mở bán biến thể SKU." : "Đã tạm ngừng biến thể SKU.")
                .data(adminCatalogService.toggleSkuVisibility(skuId, active))
                .build());
    }

    @PostMapping(value = "/uploads/image", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "17. Upload tệp hình ảnh sản phẩm/showroom và nhận đường dẫn URL")
    public ResponseEntity<ApiResponse<Map<String, String>>> uploadImage(
            @RequestParam("file") MultipartFile file
    ) {
        String url = adminCatalogService.uploadProductImage(file);
        return ResponseEntity.ok(ApiResponse.<Map<String, String>>builder()
                .status(200)
                .message("Tải ảnh lên thành công.")
                .data(Map.of("imageUrl", url))
                .build());
    }

    // --- CN 22: Device Models & Accessory Compatibility ---
    @GetMapping("/device-models")
    @Operation(summary = "18. Xem danh sách toàn bộ dòng máy điện thoại (CN 22)")
    public ResponseEntity<ApiResponse<List<com.mobileshop.backend.service.CatalogService.DeviceModelDto>>> getDeviceModels() {
        return ResponseEntity.ok(ApiResponse.<List<com.mobileshop.backend.service.CatalogService.DeviceModelDto>>builder()
                .status(200)
                .message("Lấy danh sách dòng máy thành công.")
                .data(adminCatalogService.getAllDeviceModelsAdmin())
                .build());
    }

    @PostMapping("/device-models")
    @Operation(summary = "19. Thêm mới dòng máy điện thoại phục vụ lọc tương thích (CN 22)")
    public ResponseEntity<ApiResponse<com.mobileshop.backend.service.CatalogService.DeviceModelDto>> createDeviceModel(
            @Valid @RequestBody AdminCatalogService.UpsertDeviceModelRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.<com.mobileshop.backend.service.CatalogService.DeviceModelDto>builder()
                .status(201)
                .message("Thêm mới dòng máy thành công.")
                .data(adminCatalogService.createDeviceModel(request))
                .build());
    }

    @GetMapping("/products/{productId}/compatibilities")
    @Operation(summary = "20. Xem danh sách dòng máy tương thích của sản phẩm phụ kiện/linh kiện (CN 22)")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getProductCompatibilities(
            @PathVariable Long productId
    ) {
        return ResponseEntity.ok(ApiResponse.<List<Map<String, Object>>>builder()
                .status(200)
                .message("Lấy danh sách dòng máy tương thích thành công.")
                .data(adminCatalogService.getProductCompatibilitiesAdmin(productId))
                .build());
    }

    @PutMapping("/products/{productId}/compatibilities")
    @Operation(summary = "21. Cập nhật danh sách dòng máy tương thích cho sản phẩm phụ kiện/linh kiện (CN 22)")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> updateProductCompatibilities(
            @PathVariable Long productId,
            @Valid @RequestBody List<AdminCatalogService.CompatibilityItemRequest> items
    ) {
        return ResponseEntity.ok(ApiResponse.<List<Map<String, Object>>>builder()
                .status(200)
                .message("Cập nhật dòng máy tương thích thành công.")
                .data(adminCatalogService.updateProductCompatibilities(productId, items))
                .build());
    }

    // --- CN 23: Cross-selling Combos ---
    @GetMapping("/products/{productId}/cross-sell-combos")
    @Operation(summary = "22. Xem danh sách combo mua kèm trợ giá của sản phẩm (CN 23)")
    public ResponseEntity<ApiResponse<List<com.mobileshop.backend.service.CatalogService.CrossSellComboDto>>> getCrossSellCombos(
            @PathVariable Long productId
    ) {
        return ResponseEntity.ok(ApiResponse.<List<com.mobileshop.backend.service.CatalogService.CrossSellComboDto>>builder()
                .status(200)
                .message("Lấy danh sách combo mua kèm thành công.")
                .data(adminCatalogService.getCrossSellCombosAdmin(productId))
                .build());
    }

    @PostMapping("/products/{productId}/cross-sell-combos")
    @Operation(summary = "23. Tạo hoặc cập nhật combo phụ kiện mua kèm trợ giá cho sản phẩm (CN 23)")
    public ResponseEntity<ApiResponse<com.mobileshop.backend.service.CatalogService.CrossSellComboDto>> upsertCrossSellCombo(
            @PathVariable Long productId,
            @Valid @RequestBody AdminCatalogService.UpsertCrossSellComboRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.<com.mobileshop.backend.service.CatalogService.CrossSellComboDto>builder()
                .status(200)
                .message("Lưu cấu hình phụ kiện mua kèm ưu đãi thành công.")
                .data(adminCatalogService.upsertCrossSellCombo(productId, request))
                .build());
    }

    @DeleteMapping("/cross-sell-combos/{comboId}")
    @Operation(summary = "24. Xóa cấu hình combo phụ kiện mua kèm (CN 23)")
    public ResponseEntity<ApiResponse<Void>> deleteCrossSellCombo(@PathVariable Long comboId) {
        adminCatalogService.deleteCrossSellCombo(comboId);
        return ResponseEntity.ok(ApiResponse.<Void>builder()
                .status(200)
                .message("Đã xóa cấu hình combo mua kèm.")
                .build());
    }
}
