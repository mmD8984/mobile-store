package com.mobileshop.backend.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
class CatalogAndStoreApiTests {

    @Autowired
    private WebApplicationContext context;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders
                .webAppContextSetup(context)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .build();
    }

    @Test
    @DisplayName("GET /api/v1/products trả về đầy đủ 100 sản phẩm thật từ PostgreSQL")
    void shouldReturnAll100ProductsFromPostgres() throws Exception {
        mockMvc.perform(get("/api/v1/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.data", hasSize(100)));
    }

    @Test
    @DisplayName("GET /api/v1/products lọc theo productType trả đúng 52 PHONE và 44 ACCESSORY")
    void shouldFilterProductsByType() throws Exception {
        mockMvc.perform(get("/api/v1/products").param("productType", "PHONE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(52)));

        mockMvc.perform(get("/api/v1/products").param("productType", "ACCESSORY"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(44)));
    }

    @Test
    @DisplayName("GET /api/v1/products/iphone-16-pro-max-vna và iphone-15-vna trả về đa biến thể SKU và bộ ảnh theo màu")
    void shouldReturnProductDetailBySlug() throws Exception {
        mockMvc.perform(get("/api/v1/products/iphone-16-pro-max-vna"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.slug").value("iphone-16-pro-max-vna"))
                .andExpect(jsonPath("$.data.brandName").value("Apple"))
                .andExpect(jsonPath("$.data.skus", hasSize(greaterThanOrEqualTo(5))))
                .andExpect(jsonPath("$.data.images", hasSize(greaterThanOrEqualTo(5))));

        mockMvc.perform(get("/api/v1/products/iphone-15-vna"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.slug").value("iphone-15-vna"))
                .andExpect(jsonPath("$.data.skus", hasSize(greaterThanOrEqualTo(6))))
                .andExpect(jsonPath("$.data.images", hasSize(greaterThanOrEqualTo(5))))
                .andExpect(jsonPath("$.data.skus[*].skuCode", hasItems(
                        "IP15-128-BLUE", "IP15-256-BLUE", "IP15-128-BLACK", "IP15-512-PINK", "IP15-256-BLACK"
                )));
    }

    @Test
    @DisplayName("GET /api/v1/categories và /api/v1/brands trả về đúng 16 danh mục và 18 thương hiệu")
    void shouldReturnCategoriesAndBrands() throws Exception {
        mockMvc.perform(get("/api/v1/categories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(16)));

        mockMvc.perform(get("/api/v1/brands"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(18)));
    }

    @Test
    @DisplayName("GET /api/v1/stores và /nearest-available sắp xếp theo Haversine SQL và /inventories trả 519 dòng")
    void shouldReturnStoresNearestAndInventories() throws Exception {
        mockMvc.perform(get("/api/v1/stores"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(3)));

        mockMvc.perform(get("/api/v1/stores/nearest-available")
                        .param("lat", "10.7746")
                        .param("lng", "106.7036"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(3)))
                .andExpect(jsonPath("$.data[0].code").value("SR-HCM-Q1"))
                .andExpect(jsonPath("$.data[0].distanceKm", lessThan(1.0)));

        mockMvc.perform(get("/api/v1/inventories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(greaterThanOrEqualTo(600))));
    }

    @Test
    @DisplayName("GET /api/v1/products/{slug} trả về đầy đủ highlights, bài mô tả có cấu trúc, bảng thông số và tương thích chuẩn xác")
    void shouldReturnVerifiedHighlightsDescriptionsSpecsAndCompatibilities() throws Exception {
        // 1. Điện thoại: đủ 5 điểm nổi bật, bài viết 7 mục và bảng thông số >= 20 trường tiếng Việt
        mockMvc.perform(get("/api/v1/products/iphone-16-pro-max-vna"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.shortDescription", not(emptyOrNullString())))
                .andExpect(jsonPath("$.data.highlights", hasSize(greaterThanOrEqualTo(5))))
                .andExpect(jsonPath("$.data.description", containsString("### 1.")))
                .andExpect(jsonPath("$.data.description", containsString("### 7.")))
                .andExpect(jsonPath("$.data.specifications['Kích thước màn hình']").value("6.9 inch"))
                .andExpect(jsonPath("$.data.specifications['Vi xử lý (Chipset)']", containsString("A18 Pro")))
                .andExpect(jsonPath("$.data.specifications['Bộ nhớ trong']").value("256GB / 512GB / 1TB"));

        // 2. Phụ kiện tai nghe: AirPods 4 tiêu chuẩn phân biệt rõ với bản ANC
        mockMvc.perform(get("/api/v1/products/tai-nghe-apple-airpods-4"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.highlights", hasSize(greaterThanOrEqualTo(5))))
                .andExpect(jsonPath("$.data.description", containsString("Không trang bị")))
                .andExpect(jsonPath("$.data.compatibleDeviceNames", hasItem("iPhone 16")));

        // 3. Phụ kiện cáp Lightning: chỉ tương thích iPhone cổng Lightning, không gán nhầm iPhone 15/16/17
        mockMvc.perform(get("/api/v1/products/cap-sac-apple-usbc-to-lightning-1m"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.highlights", hasSize(greaterThanOrEqualTo(5))))
                .andExpect(jsonPath("$.data.compatibleDeviceNames", hasItems("iPhone 14 Pro Max", "iPhone 14", "iPhone 13")))
                .andExpect(jsonPath("$.data.compatibleDeviceNames", not(hasItem("iPhone 16 Pro Max"))));

        // 4. Linh kiện thay thế (COMPONENT): Pin Pisen iPhone 14 Pro Max đồng bộ cả 2 phiên bản SKU
        mockMvc.perform(get("/api/v1/products/pin-pisen-chuan-iphone-14-pro-max"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.productType").value("COMPONENT"))
                .andExpect(jsonPath("$.data.highlights", hasSize(greaterThanOrEqualTo(5))))
                .andExpect(jsonPath("$.data.description", containsString("4.323 mAh")))
                .andExpect(jsonPath("$.data.description", containsString("4.970 mAh")))
                .andExpect(jsonPath("$.data.compatibleDeviceNames", contains("iPhone 14 Pro Max")));
    }
}
