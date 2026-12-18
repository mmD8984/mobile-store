package com.mobileshop.backend.controller;

import com.mobileshop.backend.dto.response.ApiResponse;
import com.mobileshop.backend.dto.response.BrandResponse;
import com.mobileshop.backend.dto.response.CategoryResponse;
import com.mobileshop.backend.service.CatalogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@Tag(
    name = "CN 05, 21, 22 - Danh mục Đa cấp, Thương hiệu & Dòng máy Tương thích",
    description = "API lấy cây danh mục cha/con kèm template JSONB, danh sách thương hiệu và danh sách dòng máy điện thoại tương thích"
)
public class CatalogController {

    private final CatalogService catalogService;

    @GetMapping("/categories")
    @Operation(summary = "1. Lấy toàn bộ cây danh mục sản phẩm đang hoạt động (kèm spec_filter_template JSONB)")
    public ResponseEntity<ApiResponse<List<CategoryResponse>>> getCategories() {
        List<CategoryResponse> categories = catalogService.getAllCategories();
        return ResponseEntity.ok(ApiResponse.<List<CategoryResponse>>builder()
                .status(200)
                .message("Lấy danh sách danh mục thành công.")
                .data(categories)
                .build());
    }

    @GetMapping("/brands")
    @Operation(summary = "2. Lấy toàn bộ danh sách thương hiệu đang hoạt động")
    public ResponseEntity<ApiResponse<List<BrandResponse>>> getBrands() {
        List<BrandResponse> brands = catalogService.getAllBrands();
        return ResponseEntity.ok(ApiResponse.<List<BrandResponse>>builder()
                .status(200)
                .message("Lấy danh sách thương hiệu thành công.")
                .data(brands)
                .build());
    }

    @GetMapping("/device-models")
    @Operation(summary = "3. Lấy danh sách các dòng máy điện thoại phục vụ lọc phụ kiện tương thích (CN 22)")
    public ResponseEntity<ApiResponse<List<CatalogService.DeviceModelDto>>> getDeviceModels(
            @RequestParam(required = false) String brandSlug
    ) {
        List<CatalogService.DeviceModelDto> models = catalogService.getActiveDeviceModels(brandSlug);
        return ResponseEntity.ok(ApiResponse.<List<CatalogService.DeviceModelDto>>builder()
                .status(200)
                .message("Lấy danh sách dòng máy tương thích thành công.")
                .data(models)
                .build());
    }
}
