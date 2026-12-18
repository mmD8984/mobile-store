import React, { useCallback, useEffect, useState } from 'react';
import {
  CheckCircle2,
  EyeOff,
  Flag,
  MessageSquareWarning,
  ShieldCheck,
  Star,
  Trash2,
} from 'lucide-react';
import { ReviewItem, reviewService } from '@/services/reviewService';
import { getApiErrorMessage } from '@/services/apiClient';
import { useUiStore } from '@/store/useUiStore';
import { LoadingState } from '@/components/ui/StateViews';
import { formatDateTimeVi } from '@/utils/formatters';

export const AdminReviewsPage: React.FC = () => {
  const showToast = useUiStore((s) => s.showToast);

  const [reviews, setReviews] = useState<ReviewItem[]>([]);
  const [statusFilter, setStatusFilter] = useState<string>('ALL');
  const [reportedOnly, setReportedOnly] = useState<boolean>(false);
  const [keyword, setKeyword] = useState('');
  const [loading, setLoading] = useState(true);

  const loadReviews = useCallback(async () => {
    setLoading(true);
    try {
      const list = await reviewService.getAllReviewsAdmin({
        moderationStatus: statusFilter,
        reportedOnly,
        keyword,
      });
      setReviews(list);
    } catch (err) {
      showToast(getApiErrorMessage(err, 'Không thể tải danh sách đánh giá.'), 'warning');
    } finally {
      setLoading(false);
    }
  }, [statusFilter, reportedOnly, keyword, showToast]);

  useEffect(() => {
    loadReviews();
  }, [loadReviews]);

  const handleModerate = async (
    reviewId: number,
    nextStatus: 'APPROVED' | 'HIDDEN'
  ) => {
    try {
      await reviewService.moderateReviewAdmin(
        reviewId,
        nextStatus,
        nextStatus === 'HIDDEN'
          ? 'Ẩn nội dung vi phạm tiêu chuẩn cộng đồng'
          : 'Khôi phục hiển thị đánh giá hợp lệ'
      );
      showToast('Đã cập nhật trạng thái kiểm duyệt và đồng bộ điểm sao.', 'success');
      await loadReviews();
    } catch (err) {
      showToast(getApiErrorMessage(err), 'warning');
    }
  };

  const handleDismissReports = async (reviewId: number) => {
    try {
      await reviewService.dismissReportsAdmin(reviewId);
      showToast('Đã xóa cờ báo cáo vi phạm cho đánh giá hợp lệ.', 'info');
      await loadReviews();
    } catch (err) {
      showToast(getApiErrorMessage(err), 'warning');
    }
  };

  const handleDelete = async (reviewId: number) => {
    if (!window.confirm('Gỡ bỏ vĩnh viễn đánh giá này khỏi hệ thống?')) return;
    try {
      await reviewService.deleteReviewAdmin(reviewId);
      showToast('Đã xóa vĩnh viễn đánh giá.', 'info');
      await loadReviews();
    } catch (err) {
      showToast(getApiErrorMessage(err), 'warning');
    }
  };

  return (
    <div className="space-y-5">
      <div>
        <h2 className="m-0 text-title font-bold text-fg flex items-center gap-2">
          <MessageSquareWarning className="w-5 h-5 text-accent-strong" />
          <span>Kiểm duyệt Đánh giá &amp; Báo cáo Vi phạm</span>
        </h2>
        <p className="m-0 mt-1 text-caption text-fg-muted">
          Xử lý các nhận xét bị gắn cờ báo cáo, ẩn hoặc gỡ bỏ đánh giá spam và tự động tính lại điểm sao trung bình sản phẩm.
        </p>
      </div>

      {/* Filters */}
      <div className="rounded-3xl border border-line bg-container p-4 flex flex-wrap items-center justify-between gap-3 text-caption shadow-sm">
        <div className="flex flex-wrap items-center gap-2">
          {[
            { val: 'ALL', label: 'Tất cả đánh giá' },
            { val: 'APPROVED', label: 'Đang hiển thị' },
            { val: 'HIDDEN', label: 'Đã ẩn' },
          ].map((t) => (
            <button
              key={t.val}
              type="button"
              onClick={() => setStatusFilter(t.val)}
              className={`h-9 px-3 rounded-xl font-semibold border cursor-pointer ${
                statusFilter === t.val
                  ? 'bg-primary text-on-primary border-primary'
                  : 'bg-muted/40 text-fg-muted border-line'
              }`}
            >
              {t.label}
            </button>
          ))}

          <label className="inline-flex items-center gap-2 h-9 px-3 rounded-xl border border-line bg-muted/30 font-semibold text-fg cursor-pointer select-none">
            <input
              type="checkbox"
              checked={reportedOnly}
              onChange={(e) => setReportedOnly(e.target.checked)}
            />
            <Flag className="w-3.5 h-3.5 text-danger" />
            <span>Chỉ xem mục bị báo cáo</span>
          </label>
        </div>

        <input
          type="text"
          value={keyword}
          onChange={(e) => setKeyword(e.target.value)}
          placeholder="Tìm sản phẩm, tên người gửi, nội dung..."
          className="w-full sm:w-72 h-9 px-3 rounded-xl border border-line bg-muted/40 text-fg outline-none"
        />
      </div>

      {loading ? (
        <LoadingState message="Đang tải danh sách đánh giá..." rows={3} />
      ) : (
        <div className="space-y-3">
          {reviews.length === 0 ? (
            <div className="p-8 rounded-3xl border border-line bg-container text-center text-caption text-fg-muted">
              Không có đánh giá nào khớp bộ lọc kiểm duyệt.
            </div>
          ) : (
            reviews.map((rev) => (
              <div
                key={rev.id}
                className="rounded-3xl border border-line bg-container p-4 sm:p-5 space-y-2.5 text-caption shadow-sm"
              >
                <div className="flex flex-wrap items-start justify-between gap-2">
                  <div>
                    <div className="font-bold text-meta text-fg">
                      {rev.productName} — <span className="text-fg-muted">{rev.skuName}</span>
                    </div>
                    <div className="text-[11.5px] text-fg-muted">
                      Khách hàng: <strong className="text-fg">{rev.reviewerName}</strong> •{' '}
                      {formatDateTimeVi(rev.createdAt)}
                    </div>
                  </div>

                  <div className="flex items-center gap-2">
                    {rev.reportedCount > 0 && (
                      <span className="px-2.5 py-0.5 rounded-md bg-danger-tint text-danger font-bold text-[11px]">
                        Bị báo cáo: {rev.reportedCount} lần
                      </span>
                    )}
                    <span
                      className={`px-2.5 py-0.5 rounded-md font-bold text-[11px] ${
                        rev.moderationStatus === 'APPROVED'
                          ? 'bg-success-tint text-success'
                          : 'bg-warning-tint text-warning'
                      }`}
                    >
                      {rev.moderationStatus === 'APPROVED' ? 'Đang hiển thị' : 'Đã ẩn'}
                    </span>
                    <span className="inline-flex items-center gap-1 font-bold text-warning">
                      <Star className="w-3.5 h-3.5 fill-warning" />
                      {rev.rating}/5
                    </span>
                  </div>
                </div>

                <p className="m-0 text-fg">{rev.content}</p>

                <div className="pt-2 border-t border-line flex flex-wrap items-center justify-end gap-2">
                  {rev.reportedCount > 0 && (
                    <button
                      type="button"
                      onClick={() => handleDismissReports(rev.id)}
                      className="inline-flex items-center gap-1 h-8 px-3 rounded-xl border border-line bg-container hover:bg-hover font-semibold text-fg cursor-pointer"
                    >
                      <ShieldCheck className="w-3.5 h-3.5 text-success" />
                      <span>Giữ hiển thị &amp; Xóa cờ báo cáo</span>
                    </button>
                  )}

                  {rev.moderationStatus === 'APPROVED' ? (
                    <button
                      type="button"
                      onClick={() => handleModerate(rev.id, 'HIDDEN')}
                      className="inline-flex items-center gap-1 h-8 px-3 rounded-xl bg-warning-tint text-warning font-bold cursor-pointer"
                    >
                      <EyeOff className="w-3.5 h-3.5" />
                      <span>Ẩn khỏi trang sản phẩm</span>
                    </button>
                  ) : (
                    <button
                      type="button"
                      onClick={() => handleModerate(rev.id, 'APPROVED')}
                      className="inline-flex items-center gap-1 h-8 px-3 rounded-xl bg-success-tint text-success font-bold cursor-pointer"
                    >
                      <CheckCircle2 className="w-3.5 h-3.5" />
                      <span>Khôi phục hiển thị</span>
                    </button>
                  )}

                  <button
                    type="button"
                    onClick={() => handleDelete(rev.id)}
                    className="inline-flex items-center gap-1 h-8 px-3 rounded-xl bg-danger-tint text-danger font-bold cursor-pointer"
                  >
                    <Trash2 className="w-3.5 h-3.5" />
                    <span>Xóa vĩnh viễn</span>
                  </button>
                </div>
              </div>
            ))
          )}
        </div>
      )}
    </div>
  );
};
