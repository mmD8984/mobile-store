package com.mobileshop.backend.controller;

import com.mobileshop.backend.dto.response.ApiResponse;
import com.mobileshop.backend.entity.User;
import com.mobileshop.backend.service.CartService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/cart")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(
    name = "CN 10 & CN 23 - Quản lý Giỏ hàng Bền vững & Combo Mua kèm",
    description = "Lưu trữ giỏ hàng bền vững trên PostgreSQL, cập nhật giá Flash Sale & trợ giá Combo mua kèm"
)
public class CartController {

    private final CartService cartService;

    @GetMapping
    @Operation(summary = "Xem giỏ hàng của tài khoản hiện tại")
    public ResponseEntity<ApiResponse<CartService.CartDto>> getMyCart(
            @AuthenticationPrincipal User currentUser
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Lấy dữ liệu giỏ hàng thành công.", cartService.getMyCart(currentUser)));
    }

    @PostMapping("/items")
    @Operation(summary = "Thêm biến thể SKU vào giỏ hàng")
    public ResponseEntity<ApiResponse<CartService.CartDto>> addItem(
            @AuthenticationPrincipal User currentUser,
            @Valid @RequestBody CartService.AddCartItemRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Đã thêm sản phẩm vào giỏ hàng.", cartService.addItem(currentUser, request)));
    }

    @PostMapping("/items/combo")
    @Operation(summary = "CN 23: Thêm máy chính kèm các phụ kiện trợ giá Combo vào giỏ hàng")
    public ResponseEntity<ApiResponse<CartService.CartDto>> addComboBundle(
            @AuthenticationPrincipal User currentUser,
            @Valid @RequestBody CartService.AddComboBundleRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Đã thêm trọn bộ sản phẩm và phụ kiện mua kèm ưu đãi vào giỏ hàng.",
                cartService.addComboBundle(currentUser, request)
        ));
    }

    @PutMapping("/items/{skuId}")
    @Operation(summary = "Cập nhật số lượng của một biến thể SKU trong giỏ")
    public ResponseEntity<ApiResponse<CartService.CartDto>> updateQuantity(
            @AuthenticationPrincipal User currentUser,
            @PathVariable Long skuId,
            @Valid @RequestBody CartService.UpdateCartItemQuantityRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Đã cập nhật số lượng sản phẩm trong giỏ.",
                cartService.updateItemQuantity(currentUser, skuId, request.getQuantity())
        ));
    }

    @PutMapping("/item-rows/{cartItemId}")
    public ResponseEntity<ApiResponse<CartService.CartDto>> updateRowQuantity(
            @AuthenticationPrincipal User currentUser,
            @PathVariable Long cartItemId,
            @Valid @RequestBody CartService.UpdateCartItemQuantityRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Đã cập nhật số lượng sản phẩm.",
                cartService.updateCartItemRowById(currentUser, cartItemId, request.getQuantity())
        ));
    }

    @PatchMapping("/items/{skuId}/select")
    public ResponseEntity<ApiResponse<CartService.CartDto>> toggleSelectItem(
            @AuthenticationPrincipal User currentUser,
            @PathVariable Long skuId,
            @Valid @RequestBody CartService.ToggleSelectRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Đã cập nhật trạng thái chọn sản phẩm.",
                cartService.toggleSelectItem(currentUser, skuId, request.getSelected())
        ));
    }

    @PatchMapping("/item-rows/{cartItemId}/select")
    public ResponseEntity<ApiResponse<CartService.CartDto>> toggleSelectRow(
            @AuthenticationPrincipal User currentUser,
            @PathVariable Long cartItemId,
            @Valid @RequestBody CartService.ToggleSelectRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Đã cập nhật trạng thái chọn dòng sản phẩm.",
                cartService.toggleSelectItemRowById(currentUser, cartItemId, request.getSelected())
        ));
    }

    @PatchMapping("/select-all")
    public ResponseEntity<ApiResponse<CartService.CartDto>> toggleSelectAll(
            @AuthenticationPrincipal User currentUser,
            @Valid @RequestBody CartService.ToggleSelectRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Đã cập nhật trạng thái chọn toàn bộ giỏ hàng.",
                cartService.toggleSelectAll(currentUser, request.getSelected())
        ));
    }

    @PostMapping("/select-subset")
    public ResponseEntity<ApiResponse<CartService.CartDto>> selectSubset(
            @AuthenticationPrincipal User currentUser,
            @Valid @RequestBody CartService.BatchSkuIdsRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Đã tách chọn nhóm sản phẩm cùng chi nhánh để đặt hàng.",
                cartService.selectOnlySkuSubset(currentUser, request.getSkuIds())
        ));
    }

    @DeleteMapping("/items/{skuId}")
    public ResponseEntity<ApiResponse<CartService.CartDto>> removeItem(
            @AuthenticationPrincipal User currentUser,
            @PathVariable Long skuId
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Đã xóa sản phẩm khỏi giỏ hàng.", cartService.removeItem(currentUser, skuId)));
    }

    @DeleteMapping("/item-rows/{cartItemId}")
    public ResponseEntity<ApiResponse<CartService.CartDto>> removeItemRow(
            @AuthenticationPrincipal User currentUser,
            @PathVariable Long cartItemId
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Đã xóa dòng sản phẩm khỏi giỏ hàng.", cartService.removeCartItemRowById(currentUser, cartItemId)));
    }

    @PostMapping("/items/remove-batch")
    public ResponseEntity<ApiResponse<CartService.CartDto>> removeBatch(
            @AuthenticationPrincipal User currentUser,
            @Valid @RequestBody CartService.BatchSkuIdsRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Đã xóa các sản phẩm được chọn khỏi giỏ hàng.",
                cartService.removeItemsBatch(currentUser, request.getSkuIds())
        ));
    }

    @DeleteMapping
    public ResponseEntity<ApiResponse<CartService.CartDto>> clearCart(
            @AuthenticationPrincipal User currentUser
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Đã làm trống giỏ hàng.", cartService.clearCart(currentUser)));
    }
}
