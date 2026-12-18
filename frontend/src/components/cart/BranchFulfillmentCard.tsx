import React from 'react';
import {
  AlertCircle,
  CheckCircle2,
  Loader2,
  PackageCheck,
  Split,
  Store,
} from 'lucide-react';
import { FulfillmentEvaluation } from '@/types/models';
import { formatCurrencyVnd, formatDistanceKm } from '@/utils/formatters';

interface BranchFulfillmentCardProps {
  evaluation: FulfillmentEvaluation | null;
  isEvaluating: boolean;
  selectedStoreId: number | null;
  onSelectStore: (storeId: number) => void;
  allowSplitOrder?: boolean;
  onAllowSplitOrderChange?: (allowed: boolean) => void;
  onSplitCartToBranch: (skuIds: number[], storeId: number, storeName: string) => void;
}

export const BranchFulfillmentCard: React.FC<BranchFulfillmentCardProps> = ({
  evaluation,
  isEvaluating,
  selectedStoreId,
  onSelectStore,
  allowSplitOrder = false,
  onAllowSplitOrderChange,
  onSplitCartToBranch,
}) => {
  if (isEvaluating) {
    return (
      <div className="rounded-3xl border border-line bg-container p-5 flex items-center gap-2.5 text-caption text-fg-muted">
        <Loader2 className="w-4 h-4 animate-spin text-accent-strong" />
        <span>Đang kiểm tra cửa hàng gần địa chỉ nhận hàng...</span>
      </div>
    );
  }

  if (!evaluation) return null;

  return (
    <div className="rounded-3xl border border-line bg-container p-5 space-y-4 shadow-sm">
      <div className="flex items-center justify-between gap-2">
        <h3 className="m-0 text-subsection font-bold text-fg flex items-center gap-2">
          <Store className="w-4 h-4 text-accent-strong" />
          <span>Cửa hàng xuất kho &amp; giao hàng</span>
        </h3>
      </div>

      {!evaluation.chainHasEnoughStock && (
        <div className="p-3.5 rounded-2xl bg-danger-tint border border-danger/30 text-danger text-caption flex items-start gap-2">
          <AlertCircle className="w-4 h-4 shrink-0 mt-0.5" />
          <div>
            <div className="font-semibold">Một số sản phẩm hiện không đủ số lượng:</div>
            <div className="mt-0.5">{evaluation.chainOutOfStockSkus.join(', ')}</div>
          </div>
        </div>
      )}

      {evaluation.requiresSplitCartByStore &&
        evaluation.splitCartSuggestions.length > 0 && (
          <div className="p-4 rounded-2xl bg-warning-tint/70 border border-warning/35 space-y-3.5 text-caption">
            <div className="flex items-start gap-2 text-fg">
              <Split className="w-4 h-4 text-warning shrink-0 mt-0.5" />
              <div>
                <div className="font-bold">
                  Sản phẩm của bạn đang phân bổ tại {evaluation.splitCartSuggestions.length}{' '}
                  cửa hàng gần nhất
                </div>
                <p className="m-0 mt-0.5 text-fg-muted">
                  Bạn có thể xác nhận <strong>giao toàn bộ trong 1 lần đặt</strong> (hệ thống tự
                  động tách thành {evaluation.splitCartSuggestions.length} kiện hàng gửi song song
                  để về tay nhanh nhất), hoặc chọn đặt lẻ từng cửa hàng.
                </p>
              </div>
            </div>

            <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5">
              {evaluation.splitCartSuggestions.map((group, idx) => (
                <div
                  key={group.storeId}
                  className="p-3 rounded-2xl bg-container border border-line space-y-2 flex flex-col justify-between"
                >
                  <div>
                    <div className="font-bold text-fg flex items-center justify-between gap-2">
                      <span>
                        Kiện {idx + 1}: {group.storeName}
                      </span>
                      <span className="mono text-[11px] text-accent-strong">
                        {formatDistanceKm(group.distanceKm)}
                      </span>
                    </div>
                    <ul className="m-0 mt-1 pl-4 text-[11.5px] text-fg-muted space-y-0.5">
                      {group.skuLabels.map((lbl) => (
                        <li key={lbl}>{lbl}</li>
                      ))}
                    </ul>
                    {group.estimatedShippingFee !== undefined && (
                      <div className="mt-1.5 text-[11px] text-fg-muted">
                        Phí giao kiện này:{' '}
                        <strong className="mono text-fg">
                          {group.estimatedShippingFee === 0
                            ? 'Miễn phí'
                            : formatCurrencyVnd(group.estimatedShippingFee)}
                        </strong>
                      </div>
                    )}
                  </div>

                  <button
                    type="button"
                    onClick={() =>
                      onSplitCartToBranch(
                        group.skuIds,
                        group.storeId,
                        group.storeName
                      )
                    }
                    className="w-full h-8 px-3 rounded-xl border border-line-strong bg-muted/50 hover:bg-hover text-fg text-[11.5px] font-semibold cursor-pointer"
                  >
                    Chỉ đặt riêng nhóm hàng này
                  </button>
                </div>
              ))}
            </div>

            {onAllowSplitOrderChange && (
              <label className="flex items-start gap-2.5 p-3 rounded-2xl bg-container border-2 border-accent-strong/40 cursor-pointer select-none">
                <input
                  type="checkbox"
                  checked={allowSplitOrder}
                  onChange={(e) => onAllowSplitOrderChange(e.target.checked)}
                  className="mt-0.5 w-4 h-4 rounded accent-emerald-600 cursor-pointer shrink-0"
                />
                <div className="space-y-0.5">
                  <div className="font-bold text-fg flex items-center gap-1.5">
                    <PackageCheck className="w-4 h-4 text-accent-strong" />
                    <span>
                      Xác nhận đặt chung toàn bộ và tự động tách thành{' '}
                      {evaluation.splitCartSuggestions.length} kiện hàng
                    </span>
                  </div>
                  <div className="text-[11.5px] text-fg-muted">
                    Mỗi chi nhánh sẽ đóng gói và giao song song cho bạn. Bạn chỉ cần thanh toán 1 lần duy nhất.
                  </div>
                </div>
              </label>
            )}
          </div>
        )}

      {evaluation.singleStoreCanFulfillAll && (
        <div className="space-y-2">
          <div className="text-caption text-fg-muted">
            Hệ thống tự động chọn cửa hàng gần bạn nhất có đủ toàn bộ sản phẩm. Bạn cũng có thể đổi sang cửa hàng khác nếu muốn:
          </div>
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5">
            {evaluation.storeEvaluations
              .filter((st) => st.canFulfillAllItems)
              .map((st) => {
                const isChosen =
                  (selectedStoreId ?? evaluation.recommendedStore?.storeId) ===
                  st.storeId;
                const isRecommended =
                  evaluation.recommendedStore?.storeId === st.storeId;

                return (
                  <button
                    key={st.storeId}
                    type="button"
                    onClick={() => onSelectStore(st.storeId)}
                    className={`p-3.5 rounded-2xl border text-left transition-all cursor-pointer ${
                      isChosen
                        ? 'border-fg bg-accent-tint/60 shadow-sm'
                        : 'border-line bg-muted/30 hover:bg-container'
                    }`}
                  >
                    <div className="flex items-center justify-between gap-2">
                      <span className="font-bold text-caption text-fg truncate">
                        {st.storeName}
                      </span>
                      <span className="mono text-[11px] font-bold text-accent-strong shrink-0">
                        {formatDistanceKm(st.distanceKm)}
                      </span>
                    </div>
                    <div className="text-[11.5px] text-fg-muted truncate mt-0.5">
                      {st.storeAddress}
                    </div>
                    <div className="mt-1.5 flex items-center gap-1.5 text-[11px] font-semibold text-success">
                      <CheckCircle2 className="w-3.5 h-3.5" />
                      <span>Đủ toàn bộ sản phẩm</span>
                      {isRecommended && (
                        <span className="px-1.5 py-0.5 rounded bg-accent text-on-accent text-[10px] font-bold">
                          Gần nhất
                        </span>
                      )}
                    </div>
                  </button>
                );
              })}
          </div>
        </div>
      )}
    </div>
  );
};
