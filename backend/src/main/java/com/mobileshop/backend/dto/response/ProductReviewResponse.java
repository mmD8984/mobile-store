package com.mobileshop.backend.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProductReviewResponse {
    private Long id;
    private Long productId;
    private String productName;
    private String productSlug;
    private Long skuId;
    private String skuName;
    private Long orderId;
    private Long orderItemId;
    private Long userId;
    private String userFullName;
    private Short rating;
    private String content;
    private Boolean isVerifiedPurchase;
    private Boolean isEdited;
    private Short editCount;
    private Boolean canEdit;
    private Integer helpfulCount;
    private Integer reportedCount;
    private String moderationStatus;
    private String moderationReason;
    private List<ReviewMediaDto> media;
    private String createdAt;
    private String updatedAt;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ReviewMediaDto {
        private Long id;
        private String mediaType;
        private String mediaUrl;
        private String thumbnailUrl;
        private Short displayOrder;
    }
}
