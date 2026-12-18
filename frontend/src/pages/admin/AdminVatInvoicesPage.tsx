import React, { useCallback, useEffect, useState } from 'react';
import { Download, FileText, RefreshCw, Search, Send } from 'lucide-react';
import { VatInvoiceRecord } from '@/types/models';
import { promotionAndLoyaltyService } from '@/services/promotionAndLoyaltyService';
import { getApiErrorMessage } from '@/services/apiClient';
import { useUiStore } from '@/store/useUiStore';
import { Button } from '@/components/ui/Button';
import { LoadingState } from '@/components/ui/StateViews';
import { formatCurrencyVnd, formatDateTimeVi } from '@/utils/formatters';

export const AdminVatInvoicesPage: React.FC = () => {
  const showToast = useUiStore((s) => s.showToast);

  const [invoices, setInvoices] = useState<VatInvoiceRecord[]>([]);
  const [keyword, setKeyword] = useState('');
  const [loading, setLoading] = useState(true);
  const [issuingOrderId, setIssuingOrderId] = useState<number | null>(null);

  const loadInvoices = useCallback(async () => {
    setLoading(true);
    try {
      const list = await promotionAndLoyaltyService.getAllInvoicesAdmin();
      setInvoices(list);
    } catch (err) {
      showToast(getApiErrorMessage(err, 'Không thể tải danh sách hóa đơn điện tử.'), 'warning');
    } finally {
      setLoading(false);
    }
  }, [showToast]);

  useEffect(() => {
    loadInvoices();
  }, [loadInvoices]);

  const handleIssueOrRetry = async (orderId: number) => {
    setIssuingOrderId(orderId);
    try {
      await promotionAndLoyaltyService.issueInvoiceAdmin(orderId);
      showToast('Đã phát hành hóa đơn điện tử GTGT thành công!', 'success');
      await loadInvoices();
    } catch (err) {
      showToast(getApiErrorMessage(err, 'Chưa đủ điều kiện phát hành hóa đơn.'), 'warning');
    } finally {
      setIssuingOrderId(null);
    }
  };

  const filtered = invoices.filter((inv) => {
    if (!keyword.trim()) return true;
    const kw = keyword.trim().toLowerCase();
    return (
      inv.orderCode?.toLowerCase().includes(kw) ||
      inv.buyerTaxCode?.toLowerCase().includes(kw) ||
      inv.buyerCompanyName?.toLowerCase().includes(kw) ||
      (inv.invoiceNumber || '').toLowerCase().includes(kw)
    );
  });

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="m-0 text-title font-bold text-fg flex items-center gap-2">
            <FileText className="w-5 h-5 text-accent-strong" />
            <span>Quản lý Hóa đơn Điện tử GTGT (VAT)</span>
          </h2>
          <p className="m-0 mt-1 text-caption text-fg-muted">
            Theo dõi trạng thái phát hành hóa đơn điện tử tự động cho doanh nghiệp và tải bản thể hiện PDF / XML chuẩn thuế.
          </p>
        </div>

        <div className="flex items-center gap-2">
          <div className="relative w-64">
            <Search className="w-4 h-4 text-fg-subtle absolute left-3 top-1/2 -translate-y-1/2" />
            <input
              type="text"
              value={keyword}
              onChange={(e) => setKeyword(e.target.value)}
              placeholder="Tìm MST, tên công ty, mã đơn..."
              className="w-full h-9 pl-9 pr-3 rounded-xl border border-line bg-container text-caption text-fg outline-none"
            />
          </div>
          <Button
            variant="secondary"
            size="sm"
            leftIcon={<RefreshCw className="w-3.5 h-3.5" />}
            onClick={loadInvoices}
          >
            Làm mới
          </Button>
        </div>
      </div>

      {loading ? (
        <LoadingState message="Đang tải danh sách hóa đơn điện tử..." rows={3} />
      ) : (
        <div className="rounded-3xl border border-line bg-container overflow-hidden shadow-sm">
          <div className="overflow-x-auto">
            <table className="w-full text-left border-collapse text-caption">
              <thead>
                <tr className="bg-muted/50 border-b border-line text-fg-muted">
                  <th className="p-3.5 font-bold">Mã đơn</th>
                  <th className="p-3.5 font-bold">Doanh nghiệp mua hàng</th>
                  <th className="p-3.5 font-bold">Số hóa đơn / Ký hiệu</th>
                  <th className="p-3.5 font-bold text-right">Tổng thanh toán</th>
                  <th className="p-3.5 font-bold">Trạng thái</th>
                  <th className="p-3.5 font-bold">Ngày phát hành</th>
                  <th className="p-3.5 font-bold text-right">Tệp &amp; Thao tác</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-line">
                {filtered.length === 0 ? (
                  <tr>
                    <td colSpan={7} className="p-8 text-center text-fg-muted">
                      Chưa có yêu cầu xuất hóa đơn điện tử GTGT nào.
                    </td>
                  </tr>
                ) : (
                  filtered.map((inv) => (
                    <tr key={inv.id} className="hover:bg-muted/20">
                      <td className="p-3.5 mono font-bold text-fg">{inv.orderCode}</td>
                      <td className="p-3.5">
                        <div className="font-bold text-fg">{inv.buyerCompanyName}</div>
                        <div className="mono text-[11px] text-fg-muted">
                          MST: {inv.buyerTaxCode} • {inv.receiverEmail}
                        </div>
                      </td>
                      <td className="p-3.5 mono">
                        {inv.invoiceNumber
                          ? `${inv.invoiceSeries}-${inv.invoiceNumber}`
                          : 'Chờ cấp số'}
                      </td>
                      <td className="p-3.5 text-right mono font-bold text-danger">
                        {formatCurrencyVnd(inv.totalAmountWithVat)}
                      </td>
                      <td className="p-3.5">
                        <span
                          className={`px-2.5 py-0.5 rounded-md text-[11px] font-bold ${
                            inv.status === 'ISSUED'
                              ? 'bg-success-tint text-success'
                              : 'bg-warning-tint text-warning'
                          }`}
                        >
                          {inv.status === 'ISSUED' ? 'Đã phát hành' : 'Chờ phát hành'}
                        </span>
                      </td>
                      <td className="p-3.5 mono text-fg-muted">
                        {formatDateTimeVi(inv.issuedAt || inv.createdAt)}
                      </td>
                      <td className="p-3.5 text-right space-x-1.5">
                        {inv.status === 'ISSUED' ? (
                          <>
                            <a
                              href={promotionAndLoyaltyService.getInvoicePdfUrl(inv.id)}
                              target="_blank"
                              rel="noreferrer"
                              className="inline-flex items-center gap-1 h-8 px-2.5 rounded-xl bg-primary text-on-primary text-[11.5px] font-semibold no-underline"
                            >
                              <Download className="w-3 h-3" />
                              <span>PDF</span>
                            </a>
                            <a
                              href={promotionAndLoyaltyService.getInvoiceXmlUrl(inv.id)}
                              target="_blank"
                              rel="noreferrer"
                              className="inline-flex items-center gap-1 h-8 px-2.5 rounded-xl border border-line bg-container text-fg text-[11.5px] font-semibold no-underline"
                            >
                              <span>XML</span>
                            </a>
                          </>
                        ) : (
                          <Button
                            size="sm"
                            variant="primary"
                            isLoading={issuingOrderId === inv.orderId}
                            leftIcon={<Send className="w-3.5 h-3.5" />}
                            onClick={() => handleIssueOrRetry(inv.orderId)}
                          >
                            Phát hành ngay
                          </Button>
                        )}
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
