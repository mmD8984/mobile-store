package com.mobileshop.backend.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@Transactional
class CatalogSqlAndPhase2FilterTests {

    @Autowired
    private WebApplicationContext context;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .build();
    }

    @Test
    @DisplayName("Mục 2.4 & CN21: Phân trang SQL chính xác + Lọc động JSONB GIN (spec_ram, spec_5g, spec_magsafe)")
    void sqlPaginationAndDynamicJsonbFilters_workAccurately() throws Exception {
        // 1. Phân trang trang 1, size 16 trên toàn bộ 100 sản phẩm
        mockMvc.perform(get("/api/v1/products/paged")
                        .param("page", "1")
                        .param("size", "16"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements", greaterThanOrEqualTo(100)))
                .andExpect(jsonPath("$.data.items", hasSize(16)))
                .andExpect(jsonPath("$.data.totalPages", greaterThanOrEqualTo(7)));

        // 2. Lọc thông số JSONB: Điện thoại có RAM 12GB + Hỗ trợ 5G + Tần số quét 120Hz
        mockMvc.perform(get("/api/v1/products/paged")
                        .param("productType", "PHONE")
                        .param("spec_ram", "12GB")
                        .param("spec_5g", "true")
                        .param("spec_refresh_rate", "120Hz")
                        .param("sortBy", "PRICE_ASC"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements", greaterThan(5)))
                .andExpect(jsonPath("$.data.items[*].productType", everyItem(is("PHONE"))));

        // 3. Lọc phụ kiện hỗ trợ MagSafe + tìm không dấu tiếng Việt (unaccent)
        mockMvc.perform(get("/api/v1/products/paged")
                        .param("keyword", "op lung")
                        .param("spec_magsafe", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements", greaterThan(0)));
    }

    @Test
    @DisplayName("CN22 & CN23: Lọc phụ kiện theo dòng máy tương thích + Lấy danh sách Combo mua kèm trợ giá")
    void deviceCompatibilityAndCrossSellCombos_workAccurately() throws Exception {
        // Danh sách dòng máy
        mockMvc.perform(get("/api/v1/device-models").param("brandSlug", "apple"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", not(empty())));

        // Lọc phụ kiện tương thích với iPhone 16 Pro Max
        mockMvc.perform(get("/api/v1/products/paged")
                        .param("deviceModelSlug", "model-iphone-16-pro-max"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements", greaterThanOrEqualTo(2)))
                .andExpect(jsonPath("$.data.items[*].compatibleDeviceNames", everyItem(hasItem("iPhone 16 Pro Max"))));

        // Combo mua kèm trợ giá cho sản phẩm #1 (iPhone 16 Pro Max)
        mockMvc.perform(get("/api/v1/products/1/cross-sell-combos"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", not(empty())))
                .andExpect(jsonPath("$.data[0].savingsAmount", greaterThan(0.0)));
    }
}
