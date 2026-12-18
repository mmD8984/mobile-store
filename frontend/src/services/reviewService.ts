import { apiClient } from './apiClient';
import { ApiResponse } from '@/types/models';

export interface ReviewMediaItem {
  id?: number;
  mediaType: 'IMAGE' | 'VIDEO';
  mediaUrl: string;
  thumbnailUrl?: string;
}

export interface ReviewItem {
  id: number;
  productId: number;
  productSlug: string;
  productName: string;
  skuId: number;
  skuName: string;
  orderId: number;
  orderItemId: number;
  userId: number;
  reviewerName: string;
  rating: number;
  content: string;
  isVerifiedPurchase: boolean;
  isEdited: boolean;
  editCount: number;
  canOwnerEdit?: boolean;
  editDeadlineAt?: string;
  helpfulCount: number;
  reportedCount: number;
  reportedReasons?: Array<Record<string, any>>;
  moderationStatus: 'APPROVED' | 'HIDDEN';
  moderationReason?: string;
  media: ReviewMediaItem[];
  createdAt: string;
  updatedAt?: string;
}

export interface StarBucket {
  star: number;
  count: number;
  percentage: number;
}

export interface ProductReviewsPage {
  productId: number;
  ratingAvg: number;
  totalReviews: number;
  withMediaCount: number;
  starDistribution: StarBucket[];
  items: ReviewItem[];
  page: number;
  size: number;
  filteredTotalElements: number;
  totalPages: number;
}

export interface EligibleOrderItemForReview {
  orderItemId: number;
  orderId: number;
  orderCode: string;
  productId: number;
  productSlug: string;
  productName: string;
  skuId: number;
  skuName: string;
  thumbnailUrl?: string;
  completedAt?: string;
}

const resolveUploadUrl = (rawUrl: string): string => {
  if (rawUrl && rawUrl.startsWith('/uploads/')) {
    const apiOrigin = (import.meta.env.VITE_API_BASE_URL || 'http://localhost:8080/api/v1').replace(
      /\/api\/v1\/?$/,
      ''
    );
    return `${apiOrigin}${rawUrl}`;
  }
  return rawUrl;
};

export const reviewService = {
  resolveUploadUrl,

  async getProductReviews(
    productId: number,
    params?: {
      rating?: number;
      hasMedia?: boolean;
      sortBy?: 'NEWEST' | 'HELPFUL';
      page?: number;
      size?: number;
    }
  ): Promise<ProductReviewsPage> {
    const clean: Record<string, string | number | boolean> = {};
    if (params?.rating) clean.rating = params.rating;
    if (params?.hasMedia !== undefined) clean.hasMedia = params.hasMedia;
    if (params?.sortBy) clean.sortBy = params.sortBy;
    if (params?.page !== undefined) clean.page = params.page;
    if (params?.size !== undefined) clean.size = params.size;

    const res = await apiClient.get<ApiResponse<ProductReviewsPage>>(
      `/reviews/product/${productId}`,
      { params: clean }
    );
    return res.data.data;
  },

  async getEligibleItems(productId?: number): Promise<EligibleOrderItemForReview[]> {
    const res = await apiClient.get<ApiResponse<EligibleOrderItemForReview[]>>(
      '/reviews/eligible-items',
      { params: productId ? { productId } : {} }
    );
    return res.data.data ?? [];
  },

  async uploadMedia(file: File): Promise<{ mediaUrl: string; mediaType: 'IMAGE' | 'VIDEO' }> {
    const formData = new FormData();
    formData.append('file', file);
    const res = await apiClient.post<ApiResponse<{ mediaUrl: string; mediaType: string }>>(
      '/reviews/upload-media',
      formData,
      { headers: { 'Content-Type': 'multipart/form-data' } }
    );
    return {
      mediaUrl: resolveUploadUrl(res.data.data.mediaUrl),
      mediaType: res.data.data.mediaType === 'VIDEO' ? 'VIDEO' : 'IMAGE',
    };
  },

  async createReview(payload: {
    orderItemId: number;
    rating: number;
    content: string;
    media?: ReviewMediaItem[];
  }): Promise<ReviewItem> {
    const res = await apiClient.post<ApiResponse<ReviewItem>>('/reviews', payload);
    return res.data.data;
  },

  async getMyReviews(): Promise<ReviewItem[]> {
    const res = await apiClient.get<ApiResponse<ReviewItem[]>>('/reviews/my-reviews');
    return res.data.data ?? [];
  },

  async updateMyReview(
    reviewId: number,
    payload: { rating: number; content: string; media?: ReviewMediaItem[] }
  ): Promise<ReviewItem> {
    const res = await apiClient.put<ApiResponse<ReviewItem>>(`/reviews/${reviewId}`, payload);
    return res.data.data;
  },

  async deleteMyReview(reviewId: number): Promise<void> {
    await apiClient.delete(`/reviews/${reviewId}`);
  },

  async markHelpful(reviewId: number): Promise<{ helpfulCount: number }> {
    const res = await apiClient.post<ApiResponse<{ helpfulCount: number }>>(
      `/reviews/${reviewId}/helpful`
    );
    return res.data.data;
  },

  async reportViolation(reviewId: number, reason: string): Promise<void> {
    await apiClient.post(`/reviews/${reviewId}/report`, { reason: reason.trim() });
  },

  // --- Admin Moderation (CN 34) ---
  async getAllReviewsAdmin(params?: {
    moderationStatus?: string;
    rating?: number;
    reportedOnly?: boolean;
    keyword?: string;
  }): Promise<ReviewItem[]> {
    const clean: Record<string, string | number | boolean> = {};
    if (params?.moderationStatus && params.moderationStatus !== 'ALL') {
      clean.moderationStatus = params.moderationStatus;
    }
    if (params?.rating) clean.rating = params.rating;
    if (params?.reportedOnly) clean.reportedOnly = true;
    if (params?.keyword?.trim()) clean.keyword = params.keyword.trim();

    const res = await apiClient.get<ApiResponse<ReviewItem[]>>('/admin/reviews', {
      params: clean,
    });
    return res.data.data ?? [];
  },

  async moderateReviewAdmin(
    reviewId: number,
    moderationStatus: 'APPROVED' | 'HIDDEN',
    moderationReason?: string
  ): Promise<ReviewItem> {
    const res = await apiClient.patch<ApiResponse<ReviewItem>>(
      `/admin/reviews/${reviewId}/moderate`,
      { moderationStatus, moderationReason }
    );
    return res.data.data;
  },

  async dismissReportsAdmin(reviewId: number): Promise<ReviewItem> {
    const res = await apiClient.patch<ApiResponse<ReviewItem>>(
      `/admin/reviews/${reviewId}/dismiss-reports`
    );
    return res.data.data;
  },

  async deleteReviewAdmin(reviewId: number): Promise<void> {
    await apiClient.delete(`/admin/reviews/${reviewId}`);
  },
};
