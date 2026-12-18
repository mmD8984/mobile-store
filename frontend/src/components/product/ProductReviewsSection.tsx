import React, { useCallback, useEffect, useState } from 'react';
import {
  Camera,
  CheckCircle2,
  Edit3,
  Flag,
  ImagePlus,
  Send,
  Star,
  ThumbsUp,
  Trash2,
  X,
} from 'lucide-react';
import { useAuthStore } from '@/store/useAuthStore';
import { useUiStore } from '@/store/useUiStore';
import { getApiErrorMessage } from '@/services/apiClient';
import {
  EligibleOrderItemForReview,
  ProductReviewsPage,
  ReviewItem,
  ReviewMediaItem,
  reviewService,
} from '@/services/reviewService';
import { Pagination } from '@/components/ui/Pagination';
import { formatDateTimeVi } from '@/utils/formatters';

interface ProductReviewsSectionProps {
  productId: number;
  productName: string;
}

const REPORT_REASONS = [
  'Nội dung quảng cáo, spam không liên quan sản phẩm',
  'Ngôn từ thiếu chuẩn mực hoặc xúc phạm',
  'Hình ảnh không phù hợp hoặc sai sản phẩm',
  'Thông tin sai lệch gây hiểu nhầm',
];

export const ProductReviewsSection: React.FC<ProductReviewsSectionProps> = ({
  productId,
  productName,
}) => {
  const user = useAuthStore((s) => s.user);
  const showToast = useUiStore((s) => s.showToast);

  const [reviewsPage, setReviewsPage] = useState<ProductReviewsPage | null>(null);
  const [ratingFilter, setRatingFilter] = useState<number | undefined>(undefined);
  const [hasMediaFilter, setHasMediaFilter] = useState<boolean | undefined>(undefined);
  const [sortBy, setSortBy] = useState<'NEWEST' | 'HELPFUL'>('NEWEST');
  const [page, setPage] = useState(0);
  const [loading, setLoading] = useState(true);

  // Eligible items for writing verified review (CN 32)
  const [eligibleItems, setEligibleItems] = useState<EligibleOrderItemForReview[]>([]);
  const [selectedOrderItemId, setSelectedOrderItemId] = useState<number | null>(null);
  const [newRating, setNewRating] = useState<number>(5);
  const [newContent, setNewContent] = useState<string>('');
  const [newMedia, setNewMedia] = useState<ReviewMediaItem[]>([]);
  const [uploadingMedia, setUploadingMedia] = useState(false);
  const [submittingReview, setSubmittingReview] = useState(false);

  // Inline edit own review (CN 33)
  const [editingReviewId, setEditingReviewId] = useState<number | null>(null);
  const [editRating, setEditRating] = useState<number>(5);
  const [editContent, setEditContent] = useState<string>('');
  const [editMedia, setEditMedia] = useState<ReviewMediaItem[]>([]);

  // Report modal (CN 31)
  const [reportingReview, setReportingReview] = useState<ReviewItem | null>(null);
  const [reportReason, setReportReason] = useState<string>(REPORT_REASONS[0]);

  // Lightbox image
  const [previewMediaUrl, setPreviewMediaUrl] = useState<string | null>(null);

  const loadReviews = useCallback(async () => {
    setLoading(true);
    try {
      const data = await reviewService.getProductReviews(productId, {
        rating: ratingFilter,
        hasMedia: hasMediaFilter,
        sortBy,
        page,
        size: 6,
      });
      setReviewsPage(data);
    } catch {
      setReviewsPage(null);
    } finally {
      setLoading(false);
    }
  }, [productId, ratingFilter, hasMediaFilter, sortBy, page]);

  const loadEligible = useCallback(async () => {
    if (!user || user.role !== 'CUSTOMER') {
      setEligibleItems([]);
      return;
    }
    try {
      const items = await reviewService.getEligibleItems(productId);
      setEligibleItems(items);
      if (items.length > 0) {
        setSelectedOrderItemId(items[0].orderItemId);
      } else {
        setSelectedOrderItemId(null);
      }
    } catch {
      setEligibleItems([]);
    }
  }, [user, productId]);

  useEffect(() => {
    loadReviews();
  }, [loadReviews]);

  useEffect(() => {
    loadEligible();
  }, [loadEligible]);

  const handleUploadFiles = async (
    files: FileList | null,
    target: 'CREATE' | 'EDIT'
  ) => {
    if (!files || files.length === 0) return;
    setUploadingMedia(true);
    try {
      for (const file of Array.from(files).slice(0, 4)) {
        const uploaded = await reviewService.uploadMedia(file);
        if (target === 'CREATE') {
          setNewMedia((prev) => [...prev, uploaded].slice(0, 6));
        } else {
          setEditMedia((prev) => [...prev, uploaded].slice(0, 6));
        }
      }
      showToast('Đã tải tệp đính kèm lên thành công.', 'success');
    } catch (err) {
      showToast(getApiErrorMessage(err, 'Tải tệp đính kèm không thành công.'), 'warning');
    } finally {
      setUploadingMedia(false);
    }
  };

  const handleSubmitNewReview = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selectedOrderItemId) return;
    if (newContent.trim().length < 10) {
      showToast('Vui lòng nhập cảm nhận tối thiểu 10 ký tự.', 'warning');
      return;
    }
    setSubmittingReview(true);
    try {
      await reviewService.createReview({
        orderItemId: selectedOrderItemId,
        rating: newRating,
        content: newContent.trim(),
        media: newMedia,
      });
      showToast('Cảm ơn bạn đã gửi đánh giá sản phẩm!', 'success');
      setNewContent('');
      setNewMedia([]);
      setNewRating(5);
      await Promise.all([loadReviews(), loadEligible()]);
    } catch (err) {
      showToast(getApiErrorMessage(err, 'Không thể gửi đánh giá.'), 'warning');
    } finally {
      setSubmittingReview(false);
    }
  };

  const handleStartEdit = (rev: ReviewItem) => {
    setEditingReviewId(rev.id);
    setEditRating(rev.rating);
    setEditContent(rev.content);
    setEditMedia(rev.media || []);
  };

  const handleSaveEdit = async (reviewId: number) => {
    if (editContent.trim().length < 10) {
      showToast('Nội dung đánh giá phải từ 10 ký tự trở lên.', 'warning');
      return;
    }
    try {
      await reviewService.updateMyReview(reviewId, {
        rating: editRating,
        content: editContent.trim(),
        media: editMedia,
      });
      showToast('Đã cập nhật đánh giá sản phẩm.', 'success');
      setEditingReviewId(null);
      await loadReviews();
    } catch (err) {
      showToast(getApiErrorMessage(err, 'Không thể chỉnh sửa đánh giá.'), 'warning');
    }
  };

  const handleDeleteOwn = async (reviewId: number) => {
    if (!window.confirm('Bạn có chắc chắn muốn xóa đánh giá này không?')) return;
    try {
      await reviewService.deleteMyReview(reviewId);
      showToast('Đã xóa đánh giá sản phẩm.', 'success');
      await Promise.all([loadReviews(), loadEligible()]);
    } catch (err) {
      showToast(getApiErrorMessage(err, 'Không thể xóa đánh giá.'), 'warning');
    }
  };

  const handleHelpful = async (rev: ReviewItem) => {
    if (!user) {
      showToast('Vui lòng đăng nhập để bình chọn đánh giá hữu ích.', 'info');
      return;
    }
    try {
      const res = await reviewService.markHelpful(rev.id);
      setReviewsPage((prev) =>
        prev
          ? {
              ...prev,
              items: prev.items.map((it) =>
                it.id === rev.id ? { ...it, helpfulCount: res.helpfulCount } : it
              ),
            }
          : prev
      );
    } catch (err) {
      showToast(getApiErrorMessage(err, 'Không thể ghi nhận lượt thích.'), 'warning');
    }
  };

  const handleReportSubmit = async () => {
    if (!reportingReview) return;
    if (!user) {
      showToast('Vui lòng đăng nhập để gửi báo cáo vi phạm.', 'info');
      return;
    }
    try {
      await reviewService.reportViolation(reportingReview.id, reportReason);
      showToast('Đã gửi báo cáo để quản trị viên kiểm duyệt.', 'success');
      setReportingReview(null);
    } catch (err) {
      showToast(getApiErrorMessage(err, 'Không thể gửi báo cáo.'), 'warning');
    }
  };

  const totalReviews = reviewsPage?.totalReviews ?? 0;
  const ratingAvg = reviewsPage?.ratingAvg ?? 0;
  const distribution = reviewsPage?.starDistribution ?? [5, 4, 3, 2, 1].map((star) => ({
    star,
    count: 0,
    percentage: 0,
  }));

  return (
    <section className="rounded-3xl border border-line bg-container p-5 sm:p-6 space-y-6 shadow-sm">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2">
        <div>
          <h2 className="m-0 text-section font-bold text-fg">
            Đánh giá &amp; Nhận xét {productName}
          </h2>
          <p className="m-0 text-caption text-fg-muted">
            100% đánh giá hiển thị từ khách hàng đã nhận hàng thành công tại MobileStore
          </p>
        </div>
      </div>

      {/* Tổng quan điểm sao + Biểu đồ phân bổ 1-5 sao */}
      <div className="grid grid-cols-1 md:grid-cols-12 gap-5 p-4 sm:p-5 rounded-2xl bg-muted/35 border border-line">
        <div className="md:col-span-4 flex flex-col items-center justify-center text-center border-b md:border-b-0 md:border-r border-line pb-4 md:pb-0 md:pr-4">
          <div className="text-display font-extrabold mono text-fg">
            {Number(ratingAvg || 0).toFixed(1)}
            <span className="text-section text-fg-muted font-semibold">/5</span>
          </div>
          <div className="flex items-center gap-1 my-1.5">
            {[1, 2, 3, 4, 5].map((s) => (
              <Star
                key={s}
                className={`w-5 h-5 ${
                  s <= Math.round(ratingAvg || 5)
                    ? 'text-warning fill-warning'
                    : 'text-line-strong'
                }`}
              />
            ))}
          </div>
          <div className="text-caption text-fg-muted">
            Dựa trên <strong className="text-fg">{totalReviews}</strong> lượt đánh giá thực tế
          </div>
        </div>

        <div className="md:col-span-8 flex flex-col justify-center space-y-2">
          {distribution.map((bucket) => (
            <button
              key={bucket.star}
              type="button"
              onClick={() => {
                setRatingFilter((prev) => (prev === bucket.star ? undefined : bucket.star));
                setPage(0);
              }}
              className="flex items-center gap-3 text-left group cursor-pointer"
            >
              <span className="w-12 text-caption font-semibold text-fg inline-flex items-center gap-1 shrink-0">
                <span className="mono">{bucket.star}</span>
                <Star className="w-3.5 h-3.5 text-warning fill-warning" />
              </span>
              <div className="flex-1 h-2.5 rounded-full bg-muted overflow-hidden border border-line/60">
                <div
                  className="h-full bg-warning rounded-full transition-all"
                  style={{ width: `${Math.min(100, bucket.percentage || 0)}%` }}
                />
              </div>
              <span className="w-20 text-right text-[12px] text-fg-muted mono shrink-0 group-hover:text-fg">
                {bucket.count} ({Math.round(bucket.percentage || 0)}%)
              </span>
            </button>
          ))}
        </div>
      </div>

      {/* Form gửi đánh giá sản phẩm đã mua (chỉ hiển thị khi khách có đơn COMPLETED chưa đánh giá) */}
      {eligibleItems.length > 0 && (
        <form
          onSubmit={handleSubmitNewReview}
          className="rounded-2xl border-2 border-accent-strong/35 bg-accent-tint/25 p-4 sm:p-5 space-y-3.5"
        >
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="flex items-center gap-2">
              <CheckCircle2 className="w-4 h-4 text-success" />
              <span className="text-meta font-bold text-fg">
                Bạn đã mua sản phẩm này — Hãy chia sẻ cảm nhận thực tế
              </span>
            </div>
            {eligibleItems.length > 1 && (
              <select
                value={selectedOrderItemId ?? ''}
                onChange={(e) => setSelectedOrderItemId(Number(e.target.value))}
                className="h-8 px-2.5 rounded-xl border border-line bg-container text-caption font-medium text-fg"
              >
                {eligibleItems.map((it) => (
                  <option key={it.orderItemId} value={it.orderItemId}>
                    Đơn {it.orderCode} — {it.skuName}
                  </option>
                ))}
              </select>
            )}
          </div>

          <div className="flex items-center gap-2">
            <span className="text-caption font-semibold text-fg">Mức độ hài lòng:</span>
            <div className="flex items-center gap-1">
              {[1, 2, 3, 4, 5].map((star) => (
                <button
                  key={star}
                  type="button"
                  onClick={() => setNewRating(star)}
                  className="p-1 cursor-pointer"
                >
                  <Star
                    className={`w-6 h-6 transition-transform hover:scale-110 ${
                      star <= newRating ? 'text-warning fill-warning' : 'text-line-strong'
                    }`}
                  />
                </button>
              ))}
            </div>
          </div>

          <textarea
            rows={3}
            value={newContent}
            onChange={(e) => setNewContent(e.target.value)}
            placeholder="Chia sẻ trải nghiệm về hiệu năng, pin, camera, chất lượng đóng gói (tối thiểu 10 ký tự)..."
            className="w-full rounded-2xl border border-line bg-container p-3 text-caption text-fg outline-none focus:border-fg"
          />

          {newMedia.length > 0 && (
            <div className="flex flex-wrap gap-2">
              {newMedia.map((m, idx) => (
                <div
                  key={`${m.mediaUrl}-${idx}`}
                  className="relative w-16 h-16 rounded-xl border border-line overflow-hidden bg-muted"
                >
                  <img
                    src={reviewService.resolveUploadUrl(m.mediaUrl)}
                    alt="Ảnh đánh giá"
                    className="w-full h-full object-cover"
                  />
                  <button
                    type="button"
                    onClick={() =>
                      setNewMedia((prev) => prev.filter((_, i) => i !== idx))
                    }
                    className="absolute top-0.5 right-0.5 w-5 h-5 rounded-full bg-black/70 text-white flex items-center justify-center cursor-pointer"
                  >
                    <X className="w-3 h-3" />
                  </button>
                </div>
              ))}
            </div>
          )}

          <div className="flex flex-wrap items-center justify-between gap-3">
            <label className="inline-flex items-center gap-1.5 h-9 px-3 rounded-xl border border-line bg-container hover:bg-hover text-caption font-semibold text-fg cursor-pointer">
              <ImagePlus className="w-4 h-4 text-accent-strong" />
              <span>{uploadingMedia ? 'Đang tải ảnh...' : 'Thêm ảnh / video thực tế'}</span>
              <input
                type="file"
                accept="image/*,video/mp4,video/webm"
                multiple
                disabled={uploadingMedia}
                onChange={(e) => handleUploadFiles(e.target.files, 'CREATE')}
                className="hidden"
              />
            </label>

            <button
              type="submit"
              disabled={submittingReview}
              className="h-9 px-4 rounded-xl bg-primary text-on-primary text-caption font-bold shadow-button hover:opacity-95 disabled:opacity-50 inline-flex items-center gap-1.5 cursor-pointer"
            >
              <Send className="w-3.5 h-3.5" />
              <span>{submittingReview ? 'Đang gửi...' : 'Gửi đánh giá'}</span>
            </button>
          </div>
        </form>
      )}

      {/* Bộ lọc sao, lọc ảnh/video và sắp xếp */}
      <div className="flex flex-wrap items-center justify-between gap-3 pb-3 border-b border-line">
        <div className="flex flex-wrap items-center gap-1.5">
          <button
            type="button"
            onClick={() => {
              setRatingFilter(undefined);
              setHasMediaFilter(undefined);
              setPage(0);
            }}
            className={`px-3 py-1.5 rounded-xl text-caption font-semibold border cursor-pointer ${
              !ratingFilter && !hasMediaFilter
                ? 'bg-primary text-on-primary border-primary'
                : 'bg-muted/40 text-fg-muted border-line hover:text-fg'
            }`}
          >
            Tất cả ({totalReviews})
          </button>

          {[5, 4, 3, 2, 1].map((s) => (
            <button
              key={s}
              type="button"
              onClick={() => {
                setRatingFilter((prev) => (prev === s ? undefined : s));
                setPage(0);
              }}
              className={`px-2.5 py-1.5 rounded-xl text-caption font-semibold border inline-flex items-center gap-1 cursor-pointer ${
                ratingFilter === s
                  ? 'bg-primary text-on-primary border-primary'
                  : 'bg-container text-fg-muted border-line hover:text-fg'
              }`}
            >
              <span>{s}</span>
              <Star className="w-3 h-3 text-warning fill-warning" />
            </button>
          ))}

          <button
            type="button"
            onClick={() => {
              setHasMediaFilter((prev) => (prev ? undefined : true));
              setPage(0);
            }}
            className={`px-3 py-1.5 rounded-xl text-caption font-semibold border inline-flex items-center gap-1 cursor-pointer ${
              hasMediaFilter
                ? 'bg-primary text-on-primary border-primary'
                : 'bg-container text-fg-muted border-line hover:text-fg'
            }`}
          >
            <Camera className="w-3.5 h-3.5" />
            <span>Có ảnh/video ({reviewsPage?.withMediaCount ?? 0})</span>
          </button>
        </div>

        <select
          aria-label="Sắp xếp đánh giá"
          value={sortBy}
          onChange={(e) => {
            setSortBy(e.target.value as 'NEWEST' | 'HELPFUL');
            setPage(0);
          }}
          className="h-9 px-3 rounded-xl border border-line bg-muted/50 text-caption font-semibold text-fg outline-none cursor-pointer"
        >
          <option value="NEWEST">Mới nhất</option>
          <option value="HELPFUL">Hữu ích nhất</option>
        </select>
      </div>

      {/* Danh sách đánh giá */}
      {loading ? (
        <div className="py-8 text-center text-caption text-fg-muted">
          Đang tải đánh giá từ khách hàng...
        </div>
      ) : !reviewsPage || reviewsPage.items.length === 0 ? (
        <div className="py-8 text-center text-caption text-fg-muted">
          Chưa có đánh giá nào khớp với bộ lọc hiện tại.
        </div>
      ) : (
        <div className="space-y-3.5">
          {reviewsPage.items.map((rev) => {
            const isOwner = Boolean(user && user.id === rev.userId);
            const isEditing = editingReviewId === rev.id;

            return (
              <div
                key={rev.id}
                className="p-4 rounded-2xl border border-line bg-muted/20 space-y-2.5"
              >
                <div className="flex flex-wrap items-start justify-between gap-2">
                  <div className="space-y-0.5">
                    <div className="flex items-center gap-2 flex-wrap">
                      <span className="font-bold text-meta text-fg">
                        {rev.reviewerName}
                      </span>
                      {rev.isVerifiedPurchase && (
                        <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-md bg-success-tint text-success text-[11px] font-semibold">
                          <CheckCircle2 className="w-3 h-3" />
                          <span>Đã mua tại MobileStore</span>
                        </span>
                      )}
                      {rev.isEdited && (
                        <span className="text-[11px] text-fg-subtle italic">
                          (Đã chỉnh sửa)
                        </span>
                      )}
                    </div>
                    <div className="text-[11.5px] text-fg-subtle">
                      Phiên bản: <strong className="text-fg-muted">{rev.skuName}</strong> •{' '}
                      {formatDateTimeVi(rev.createdAt)}
                    </div>
                  </div>

                  <div className="flex items-center gap-0.5">
                    {[1, 2, 3, 4, 5].map((s) => (
                      <Star
                        key={s}
                        className={`w-4 h-4 ${
                          s <= rev.rating
                            ? 'text-warning fill-warning'
                            : 'text-line-strong'
                        }`}
                      />
                    ))}
                  </div>
                </div>

                {isEditing ? (
                  <div className="space-y-2.5 pt-2 border-t border-line">
                    <div className="flex items-center gap-1">
                      {[1, 2, 3, 4, 5].map((s) => (
                        <button
                          key={s}
                          type="button"
                          onClick={() => setEditRating(s)}
                          className="p-0.5 cursor-pointer"
                        >
                          <Star
                            className={`w-5 h-5 ${
                              s <= editRating
                                ? 'text-warning fill-warning'
                                : 'text-line-strong'
                            }`}
                          />
                        </button>
                      ))}
                    </div>
                    <textarea
                      rows={3}
                      value={editContent}
                      onChange={(e) => setEditContent(e.target.value)}
                      className="w-full rounded-xl border border-line bg-container p-2.5 text-caption text-fg outline-none"
                    />
                    <div className="flex items-center gap-2 justify-end">
                      <button
                        type="button"
                        onClick={() => setEditingReviewId(null)}
                        className="h-8 px-3 rounded-lg border border-line bg-container text-caption font-semibold text-fg cursor-pointer"
                      >
                        Hủy
                      </button>
                      <button
                        type="button"
                        onClick={() => handleSaveEdit(rev.id)}
                        className="h-8 px-3 rounded-lg bg-primary text-on-primary text-caption font-semibold cursor-pointer"
                      >
                        Lưu chỉnh sửa (1 lần duy nhất)
                      </button>
                    </div>
                  </div>
                ) : (
                  <>
                    <p className="m-0 text-caption text-fg leading-relaxed whitespace-pre-line">
                      {rev.content}
                    </p>

                    {rev.media && rev.media.length > 0 && (
                      <div className="flex flex-wrap gap-2 pt-1">
                        {rev.media.map((m, idx) => {
                          const fullUrl = reviewService.resolveUploadUrl(m.mediaUrl);
                          return m.mediaType === 'VIDEO' ? (
                            <video
                              key={idx}
                              src={fullUrl}
                              controls
                              className="w-28 h-24 rounded-xl object-cover border border-line bg-black"
                            />
                          ) : (
                            <button
                              key={idx}
                              type="button"
                              onClick={() => setPreviewMediaUrl(fullUrl)}
                              className="w-20 h-20 rounded-xl overflow-hidden border border-line bg-container hover:opacity-90 cursor-pointer"
                            >
                              <img
                                src={fullUrl}
                                alt="Ảnh thực tế khách chụp"
                                className="w-full h-full object-cover"
                              />
                            </button>
                          );
                        })}
                      </div>
                    )}

                    <div className="pt-2 flex flex-wrap items-center justify-between gap-2 text-[12px] text-fg-muted">
                      <div className="flex items-center gap-3">
                        <button
                          type="button"
                          onClick={() => handleHelpful(rev)}
                          className="inline-flex items-center gap-1 hover:text-fg font-semibold cursor-pointer"
                        >
                          <ThumbsUp className="w-3.5 h-3.5" />
                          <span>Hữu ích ({rev.helpfulCount || 0})</span>
                        </button>

                        {!isOwner && (
                          <button
                            type="button"
                            onClick={() => setReportingReview(rev)}
                            className="inline-flex items-center gap-1 text-fg-subtle hover:text-danger cursor-pointer"
                          >
                            <Flag className="w-3 h-3" />
                            <span>Báo cáo</span>
                          </button>
                        )}
                      </div>

                      {isOwner && (
                        <div className="flex items-center gap-2">
                          {rev.canOwnerEdit && (
                            <button
                              type="button"
                              onClick={() => handleStartEdit(rev)}
                              className="inline-flex items-center gap-1 text-accent-strong hover:underline font-semibold cursor-pointer"
                            >
                              <Edit3 className="w-3.5 h-3.5" />
                              <span>Sửa đánh giá</span>
                            </button>
                          )}
                          <button
                            type="button"
                            onClick={() => handleDeleteOwn(rev.id)}
                            className="inline-flex items-center gap-1 text-danger hover:underline font-semibold cursor-pointer"
                          >
                            <Trash2 className="w-3.5 h-3.5" />
                            <span>Xóa</span>
                          </button>
                        </div>
                      )}
                    </div>
                  </>
                )}
              </div>
            );
          })}

          {reviewsPage.totalPages > 1 && (
            <Pagination
              currentPage={page + 1}
              totalPages={reviewsPage.totalPages}
              totalItems={reviewsPage.filteredTotalElements}
              pageSize={reviewsPage.size}
              onPageChange={(p) => setPage(p - 1)}
            />
          )}
        </div>
      )}

      {/* Modal báo cáo đánh giá vi phạm */}
      {reportingReview && (
        <div className="fixed inset-0 z-50 bg-black/50 flex items-center justify-center p-4">
          <div className="w-full max-w-md rounded-3xl border border-line bg-container p-5 space-y-4 shadow-pop">
            <div className="flex items-center justify-between">
              <h3 className="m-0 text-subsection font-bold text-fg">
                Báo cáo đánh giá không phù hợp
              </h3>
              <button
                type="button"
                onClick={() => setReportingReview(null)}
                className="w-8 h-8 rounded-xl hover:bg-hover flex items-center justify-center cursor-pointer"
              >
                <X className="w-4 h-4" />
              </button>
            </div>
            <div className="space-y-2">
              {REPORT_REASONS.map((r) => (
                <label
                  key={r}
                  className="flex items-center gap-2.5 p-2.5 rounded-xl border border-line hover:bg-muted/40 cursor-pointer text-caption text-fg"
                >
                  <input
                    type="radio"
                    name="reportReason"
                    checked={reportReason === r}
                    onChange={() => setReportReason(r)}
                  />
                  <span>{r}</span>
                </label>
              ))}
            </div>
            <div className="flex justify-end gap-2">
              <button
                type="button"
                onClick={() => setReportingReview(null)}
                className="h-9 px-4 rounded-xl border border-line bg-container text-caption font-semibold text-fg cursor-pointer"
              >
                Đóng
              </button>
              <button
                type="button"
                onClick={handleReportSubmit}
                className="h-9 px-4 rounded-xl bg-danger text-white text-caption font-bold cursor-pointer"
              >
                Gửi báo cáo
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Lightbox xem ảnh phóng to */}
      {previewMediaUrl && (
        <div
          onClick={() => setPreviewMediaUrl(null)}
          className="fixed inset-0 z-50 bg-black/80 flex items-center justify-center p-4 cursor-zoom-out"
        >
          <img
            src={previewMediaUrl}
            alt="Ảnh đánh giá thực tế"
            className="max-w-full max-h-[88vh] rounded-2xl object-contain"
          />
        </div>
      )}
    </section>
  );
};
