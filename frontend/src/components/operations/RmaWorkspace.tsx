import React, { useCallback, useEffect, useState } from 'react';
import {
  AlertCircle,
  CheckCircle2,
  Printer,
  RefreshCcw,
  Search,
  ShieldAlert,
  Sparkles,
} from 'lucide-react';
import { useCatalogStore } from '@/store/useCatalogStore';
import { useUiStore } from '@/store/useUiStore';
import { getApiErrorMessage } from '@/services/apiClient';
import {
  enterpriseOpsService,
  ImeiRmaLookupResult,
  RmaRecord,
} from '@/services/enterpriseOpsService';
import { Button } from '@/components/ui/Button';
import { LoadingState } from '@/components/ui/StateViews';
import { formatCurrencyVnd, formatDateTimeVi } from '@/utils/formatters';

interface RmaWorkspaceProps {
  lockedStoreId?: number;
  isAdminMode?: boolean;
}

const RMA_TYPE_LABELS: Record<string, string> = {
  EXCHANGE_SAME_SKU: 'Đổi mới 1-1 cùng phiên bản',
  EXCHANGE_OTHER_SKU: 'Đổi sang phiên bản khác (bù/hoàn chênh lệch)',
  RETURN_REFUND: 'Thu hồi máy lỗi & Hoàn tiền',
};

export const RmaWorkspace: React.FC<RmaWorkspaceProps> = ({
  lockedStoreId,
  isAdminMode = false,
}) => {
  const { stores, fetchCatalog } = useCatalogStore();
  const showToast = useUiStore((s) => s.showToast);

  const [storeId, setStoreId] = useState<number>(lockedStoreId || 1);
  const [imeiQuery, setImeiQuery] = useState('');
  const [lookupResult, setLookupResult] = useState<ImeiRmaLookupResult | null>(null);
  const [lookingUp, setLookingUp] = useState(false);

  const [rmaType, setRmaType] = useState<
    'EXCHANGE_SAME_SKU' | 'EXCHANGE_OTHER_SKU' | 'RETURN_REFUND'
  >('EXCHANGE_SAME_SKU');
  const [defectReason, setDefectReason] = useState('');
  const [technicalAssessment, setTechnicalAssessment] = useState('');
  const [replacementImei, setReplacementImei] = useState('');
  const [submitting, setSubmitting] = useState(false);

  const [records, setRecords] = useState<RmaRecord[]>([]);
  const [loadingList, setLoadingList] = useState(true);

  useEffect(() => {
    if (stores.length === 0) fetchCatalog();
  }, [stores.length, fetchCatalog]);

  const loadList = useCallback(async () => {
    setLoadingList(true);
    try {
      const list = await enterpriseOpsService.listRmaRequests(lockedStoreId);
      setRecords(list);
    } catch (err) {
      showToast(getApiErrorMessage(err, 'Không thể tải danh sách hồ sơ đổi trả.'), 'warning');
    } finally {
      setLoadingList(false);
    }
  }, [lockedStoreId, showToast]);

  useEffect(() => {
    loadList();
  }, [loadList]);

  const handleLookup = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!/^[0-9]{15}$/.test(imeiQuery.trim())) {
      showToast('Vui lòng nhập đúng 15 chữ số IMEI máy khách mang tới.', 'warning');
      return;
    }
    setLookingUp(true);
    setLookupResult(null);
    try {
      const res = await enterpriseOpsService.lookupRmaImei(
        imeiQuery.trim(),
        lockedStoreId || storeId
      );
      setLookupResult(res);
      if (res.availableReplacementImeisAtStore?.length > 0) {
        setReplacementImei(res.availableReplacementImeisAtStore[0]);
      } else {
        setReplacementImei('');
      }
    } catch (err) {
      showToast(getApiErrorMessage(err, 'Không tìm thấy mã IMEI.'), 'warning');
    } finally {
      setLookingUp(false);
    }
  };

  const handleSubmitRma = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!lookupResult) return;
    if (!defectReason.trim()) {
      showToast('Vui lòng ghi rõ nguyên nhân lỗi phần cứng.', 'warning');
      return;
    }
    if (rmaType !== 'RETURN_REFUND' && !/^[0-9]{15}$/.test(replacementImei.trim())) {
      showToast('Vui lòng quét mã IMEI 15 số của chiếc máy mới xuất đổi cho khách.', 'warning');
      return;
    }

    setSubmitting(true);
    try {
      const created = await enterpriseOpsService.createRma({
        storeId: lockedStoreId || storeId,
        defectiveImei: lookupResult.serialNumber,
        rmaType,
        defectReason: defectReason.trim(),
        technicalAssessment: technicalAssessment.trim() || undefined,
        replacementImei: rmaType !== 'RETURN_REFUND' ? replacementImei.trim() : undefined,
      });
      showToast(`Đã hoàn tất biên bản đổi/trả bảo hành ${created.rmaCode}!`, 'success');
      setLookupResult(null);
      setImeiQuery('');
      setDefectReason('');
      setTechnicalAssessment('');
      setReplacementImei('');
      await loadList();
      fetchCatalog(true);
    } catch (err) {
      showToast(getApiErrorMessage(err, 'Không thể xử lý đổi trả.'), 'warning');
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="space-y-6">
      <div>
        <h2 className="m-0 text-title font-bold text-fg flex items-center gap-2">
          <RefreshCcw className="w-5 h-5 text-accent-strong" />
          <span>Đổi mới 1-1 &amp; Trả hàng Bảo hành 30 ngày</span>
        </h2>
        <p className="m-0 mt-1 text-caption text-fg-muted">
          Tra cứu IMEI thiết bị đã bán, thẩm định lỗi phần cứng, tách máy lỗi về kho riêng và xuất máy mới kế thừa bảo hành.
        </p>
      </div>

      {/* Tra cứu IMEI máy lỗi */}
      <div className="rounded-3xl border border-line bg-container p-5 space-y-4 shadow-sm">
        <form onSubmit={handleLookup} className="flex flex-col sm:flex-row gap-3">
          {isAdminMode && (
            <select
              value={storeId}
              onChange={(e) => setStoreId(Number(e.target.value))}
              className="h-10 px-3 rounded-xl border border-line bg-muted/40 text-caption font-semibold text-fg"
            >
              {stores.map((s) => (
                <option key={s.id} value={s.id}>
                  {s.name}
                </option>
              ))}
            </select>
          )}
          <input
            type="text"
            maxLength={15}
            value={imeiQuery}
            onChange={(e) => setImeiQuery(e.target.value.replace(/\D/g, ''))}
            placeholder="Quét hoặc nhập mã IMEI 15 chữ số của máy cần đổi/trả..."
            className="flex-1 h-10 px-3.5 rounded-xl border border-line bg-muted/40 focus:bg-container mono text-caption text-fg outline-none"
          />
          <Button
            type="submit"
            variant="primary"
            isLoading={lookingUp}
            leftIcon={<Search className="w-4 h-4" />}
          >
            Kiểm tra điều kiện 30 ngày
          </Button>
        </form>

        {lookupResult && (
          <div className="pt-3 border-t border-line space-y-4">
            <div
              className={`p-4 rounded-2xl border flex items-start gap-3 text-caption ${
                lookupResult.eligible
                  ? 'bg-success-tint/60 border-success/30 text-fg'
                  : 'bg-danger-tint border-danger/30 text-danger'
              }`}
            >
              {lookupResult.eligible ? (
                <CheckCircle2 className="w-5 h-5 text-success shrink-0 mt-0.5" />
              ) : (
                <AlertCircle className="w-5 h-5 shrink-0 mt-0.5" />
              )}
              <div className="space-y-1">
                <div className="font-bold text-meta">
                  {lookupResult.productName} — {lookupResult.skuName} (IMEI:{' '}
                  <span className="mono">{lookupResult.serialNumber}</span>)
                </div>
                <div>
                  Đơn gốc: <strong className="mono">{lookupResult.orderCode}</strong> •
                  Khách hàng: <strong>{lookupResult.customerName}</strong> (
                  {lookupResult.customerPhone}) • Đã mua {lookupResult.daysSinceSold}/
                  {lookupResult.maxWindowDays} ngày
                </div>
                {!lookupResult.eligible && lookupResult.ineligibilityReason && (
                  <div className="font-semibold">{lookupResult.ineligibilityReason}</div>
                )}
              </div>
            </div>

            {lookupResult.eligible && (
              <form
                onSubmit={handleSubmitRma}
                className="p-4 rounded-2xl bg-muted/30 border border-line space-y-3.5 text-caption"
              >
                <div className="grid grid-cols-1 sm:grid-cols-3 gap-2.5">
                  {(
                    [
                      'EXCHANGE_SAME_SKU',
                      'EXCHANGE_OTHER_SKU',
                      'RETURN_REFUND',
                    ] as const
                  ).map((type) => (
                    <button
                      key={type}
                      type="button"
                      onClick={() => setRmaType(type)}
                      className={`p-3 rounded-xl border text-left font-semibold cursor-pointer ${
                        rmaType === type
                          ? 'border-fg bg-accent-tint/60 text-fg'
                          : 'border-line bg-container text-fg-muted'
                      }`}
                    >
                      {RMA_TYPE_LABELS[type]}
                    </button>
                  ))}
                </div>

                <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                  <div>
                    <label className="block font-semibold text-fg mb-1">
                      Nguyên nhân lỗi phần cứng nhà sản xuất *
                    </label>
                    <input
                      type="text"
                      required
                      value={defectReason}
                      onChange={(e) => setDefectReason(e.target.value)}
                      placeholder="VD: Lỗi sọc màn hình / Mất nguồn tự nhiên..."
                      className="w-full h-9 px-3 rounded-xl border border-line bg-container text-fg"
                    />
                  </div>
                  <div>
                    <label className="block font-semibold text-fg mb-1">
                      Biên bản thẩm định kỹ thuật
                    </label>
                    <input
                      type="text"
                      value={technicalAssessment}
                      onChange={(e) => setTechnicalAssessment(e.target.value)}
                      placeholder="Máy nguyên tem, không rơi vỡ hay vào nước..."
                      className="w-full h-9 px-3 rounded-xl border border-line bg-container text-fg"
                    />
                  </div>
                </div>

                {rmaType !== 'RETURN_REFUND' ? (
                  <div className="space-y-2">
                    <label className="block font-semibold text-fg">
                      Quét mã IMEI 15 số của máy mới xuất đổi cho khách *
                    </label>
                    <input
                      type="text"
                      maxLength={15}
                      value={replacementImei}
                      onChange={(e) =>
                        setReplacementImei(e.target.value.replace(/\D/g, ''))
                      }
                      placeholder="Nhập hoặc quét IMEI máy mới tại quầy..."
                      className="w-full h-9 px-3 rounded-xl border border-line bg-container mono text-fg"
                    />
                    {lookupResult.availableReplacementImeisAtStore?.length > 0 && (
                      <div className="flex flex-wrap items-center gap-1.5">
                        <Sparkles className="w-3.5 h-3.5 text-accent-strong" />
                        <span className="text-[11px] text-fg-muted">
                          IMEI cùng phiên bản đang sẵn kho:
                        </span>
                        {lookupResult.availableReplacementImeisAtStore.map((im) => (
                          <button
                            key={im}
                            type="button"
                            onClick={() => setReplacementImei(im)}
                            className="mono text-[11px] px-2 py-0.5 rounded bg-accent-tint text-accent-strong font-semibold cursor-pointer"
                          >
                            {im}
                          </button>
                        ))}
                      </div>
                    )}
                  </div>
                ) : (
                  <div className="p-3 rounded-xl bg-warning-tint/60 border border-warning/30 flex items-center justify-between">
                    <span className="font-semibold text-fg flex items-center gap-1.5">
                      <ShieldAlert className="w-4 h-4 text-warning" />
                      <span>Số tiền dự kiến hoàn trả cho chiếc máy lỗi này:</span>
                    </span>
                    <strong className="mono text-meta text-danger">
                      {formatCurrencyVnd(lookupResult.estimatedSingleUnitRefundAmount)}
                    </strong>
                  </div>
                )}

                <div className="flex justify-end">
                  <Button type="submit" variant="primary" isLoading={submitting}>
                    Xác nhận thực hiện đổi / trả bảo hành
                  </Button>
                </div>
              </form>
            )}
          </div>
        )}
      </div>

      {/* Danh sách biên bản RMA */}
      {loadingList ? (
        <LoadingState message="Đang tải lịch sử đổi trả bảo hành..." rows={2} />
      ) : (
        <div className="rounded-3xl border border-line bg-container overflow-hidden shadow-sm">
          <div className="px-5 py-3.5 border-b border-line font-bold text-fg">
            Lịch sử hồ sơ đổi / trả bảo hành ({records.length})
          </div>
          <div className="overflow-x-auto">
            <table className="w-full text-left border-collapse text-caption">
              <thead>
                <tr className="bg-muted/50 border-b border-line text-fg-muted">
                  <th className="p-3.5 font-bold">Mã biên bản</th>
                  <th className="p-3.5 font-bold">Đơn gốc</th>
                  <th className="p-3.5 font-bold">Phương án</th>
                  <th className="p-3.5 font-bold">IMEI máy lỗi thu hồi</th>
                  <th className="p-3.5 font-bold">IMEI máy mới / Hoàn tiền</th>
                  <th className="p-3.5 font-bold">Thời gian</th>
                  <th className="p-3.5 font-bold text-right">Phiếu in</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-line">
                {records.length === 0 ? (
                  <tr>
                    <td colSpan={7} className="p-8 text-center text-fg-muted">
                      Chưa có biên bản đổi/trả bảo hành nào.
                    </td>
                  </tr>
                ) : (
                  records.map((r) => (
                    <tr key={r.id} className="hover:bg-muted/20">
                      <td className="p-3.5 mono font-bold text-fg">{r.rmaCode}</td>
                      <td className="p-3.5 mono text-fg">{r.orderCode}</td>
                      <td className="p-3.5 font-medium text-fg">
                        {RMA_TYPE_LABELS[r.rmaType] || r.rmaType}
                      </td>
                      <td className="p-3.5">
                        <div className="font-semibold text-fg">
                          {r.returnedProductName}
                        </div>
                        <div className="mono text-[11px] text-danger">
                          {r.returnedImei}
                        </div>
                      </td>
                      <td className="p-3.5">
                        {r.replacementImei ? (
                          <div>
                            <div className="font-semibold text-fg">
                              {r.replacementSkuName}
                            </div>
                            <div className="mono text-[11px] text-success">
                              Mới: {r.replacementImei}
                            </div>
                          </div>
                        ) : (
                          <span className="mono font-bold text-warning">
                            Hoàn {formatCurrencyVnd(r.refundAmount)}
                          </span>
                        )}
                      </td>
                      <td className="p-3.5 mono text-fg-muted">
                        {formatDateTimeVi(r.createdAt)}
                      </td>
                      <td className="p-3.5 text-right">
                        <a
                          href={enterpriseOpsService.getRmaPrintUrl(r.id)}
                          target="_blank"
                          rel="noreferrer"
                          className="inline-flex items-center gap-1 h-8 px-3 rounded-xl border border-line bg-container hover:bg-hover font-semibold text-fg no-underline"
                        >
                          <Printer className="w-3.5 h-3.5 text-accent-strong" />
                          <span>In biên bản</span>
                        </a>
                      </td>
                    </tr>
                  ))
                )}
              </tbody>
            </table>
          </div>
        </div>
      )}
    </div>
  );
};
