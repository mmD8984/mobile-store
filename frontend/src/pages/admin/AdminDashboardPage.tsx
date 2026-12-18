import React, { useCallback, useEffect, useState } from 'react';
import {
  AlertTriangle,
  BarChart3,
  CheckCircle2,
  Download,
  Printer,
  RefreshCw,
  Store,
  TrendingUp,
} from 'lucide-react';
import { useCatalogStore } from '@/store/useCatalogStore';
import { useUiStore } from '@/store/useUiStore';
import { getApiErrorMessage } from '@/services/apiClient';
import {
  DashboardKpiReport,
  enterpriseOpsService,
} from '@/services/enterpriseOpsService';
import { Button } from '@/components/ui/Button';
import { LoadingState } from '@/components/ui/StateViews';
import { formatCurrencyVnd } from '@/utils/formatters';

export const AdminDashboardPage: React.FC = () => {
  const { stores, categories, fetchCatalog } = useCatalogStore();
  const showToast = useUiStore((s) => s.showToast);

  const [startDate, setStartDate] = useState<string>(() => {
    const d = new Date();
    d.setDate(d.getDate() - 30);
    return d.toISOString().slice(0, 10);
  });
  const [endDate, setEndDate] = useState<string>(() =>
    new Date().toISOString().slice(0, 10)
  );
  const [storeId, setStoreId] = useState<number | undefined>(undefined);
  const [categoryId, setCategoryId] = useState<number | undefined>(undefined);
  const [orderChannel, setOrderChannel] = useState<string>('ALL');

  const [report, setReport] = useState<DashboardKpiReport | null>(null);
  const [loading, setLoading] = useState(true);
  const [exporting, setExporting] = useState(false);

  useEffect(() => {
    if (stores.length === 0 || categories.length === 0) fetchCatalog();
  }, [stores.length, categories.length, fetchCatalog]);

  const loadReport = useCallback(async () => {
    setLoading(true);
    try {
      const res = await enterpriseOpsService.getDashboardKpi({
        startDate,
        endDate,
        storeId,
        categoryId,
        orderChannel,
      });
      setReport(res);
    } catch (err) {
      showToast(
        getApiErrorMessage(err, 'Không thể tải báo cáo quản trị chuỗi.'),
        'warning'
      );
    } finally {
      setLoading(false);
    }
  }, [startDate, endDate, storeId, categoryId, orderChannel, showToast]);

  useEffect(() => {
    loadReport();
  }, [loadReport]);

  const handleExportExcel = async () => {
    setExporting(true);
    try {
      await enterpriseOpsService.downloadDashboardExcel({
        startDate,
        endDate,
        storeId,
        categoryId,
        orderChannel,
      });
      showToast('Đã xuất tệp báo cáo Excel (.xlsx) thành công.', 'success');
    } catch (err) {
      showToast(getApiErrorMessage(err, 'Không thể xuất tệp Excel.'), 'warning');
    } finally {
      setExporting(false);
    }
  };

  const maxDailyRev = Math.max(
    1,
    ...(report?.dailySeries.map((d) => d.realizedRevenue) ?? [1])
  );

  return (
    <div className="space-y-6">
      {/* Header & Export */}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="m-0 text-title font-bold text-fg flex items-center gap-2">
            <BarChart3 className="w-5 h-5 text-accent-strong" />
            <span>Tổng quan Kinh doanh &amp; Phân bổ Doanh thu Đa kênh</span>
          </h2>
          <p className="m-0 mt-1 text-caption text-fg-muted">
            Doanh thu thực nhận từ các đơn hoàn tất và đã thanh toán, tự động khấu trừ hoàn tiền và loại trừ trùng lặp đơn tách kho.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <Button
            variant="secondary"
            size="sm"
            leftIcon={<Printer className="w-4 h-4" />}
            onClick={() => window.print()}
          >
            In báo cáo
          </Button>
          <Button
            variant="primary"
            size="sm"
            isLoading={exporting}
            leftIcon={<Download className="w-4 h-4" />}
            onClick={handleExportExcel}
          >
            Xuất Excel (.xlsx)
          </Button>
        </div>
      </div>

      {/* Filters */}
      <div className="rounded-3xl border border-line bg-container p-4 grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-6 gap-3 text-caption shadow-sm">
        <div>
          <label className="block font-semibold text-fg-muted mb-1">Từ ngày</label>
          <input
            type="date"
            value={startDate}
            onChange={(e) => setStartDate(e.target.value)}
            className="w-full h-9 px-3 rounded-xl border border-line bg-muted/40 text-fg mono"
          />
        </div>
        <div>
          <label className="block font-semibold text-fg-muted mb-1">Đến ngày</label>
          <input
            type="date"
            value={endDate}
            onChange={(e) => setEndDate(e.target.value)}
            className="w-full h-9 px-3 rounded-xl border border-line bg-muted/40 text-fg mono"
          />
        </div>
        <div>
          <label className="block font-semibold text-fg-muted mb-1">Chi nhánh</label>
          <select
            value={storeId ?? ''}
            onChange={(e) =>
              setStoreId(e.target.value ? Number(e.target.value) : undefined)
            }
            className="w-full h-9 px-3 rounded-xl border border-line bg-muted/40 text-fg font-semibold"
          >
            <option value="">Toàn chuỗi cửa hàng</option>
            {stores.map((s) => (
              <option key={s.id} value={s.id}>
                {s.name}
              </option>
            ))}
          </select>
        </div>
        <div>
          <label className="block font-semibold text-fg-muted mb-1">Danh mục</label>
          <select
            value={categoryId ?? ''}
            onChange={(e) =>
              setCategoryId(e.target.value ? Number(e.target.value) : undefined)
            }
            className="w-full h-9 px-3 rounded-xl border border-line bg-muted/40 text-fg font-semibold"
          >
            <option value="">Tất cả danh mục</option>
            {categories.map((c) => (
              <option key={c.id} value={c.id}>
                {c.name}
              </option>
            ))}
          </select>
        </div>
        <div>
          <label className="block font-semibold text-fg-muted mb-1">Kênh bán</label>
          <select
            value={orderChannel}
            onChange={(e) => setOrderChannel(e.target.value)}
            className="w-full h-9 px-3 rounded-xl border border-line bg-muted/40 text-fg font-semibold"
          >
            <option value="ALL">Mọi kênh bán hàng</option>
            <option value="DELIVERY">Giao hàng tận nơi</option>
            <option value="CLICK_AND_COLLECT">Nhận tại cửa hàng</option>
            <option value="IN_STORE_POS">Bán trực tiếp tại quầy</option>
          </select>
        </div>
        <div className="flex items-end">
          <Button
            variant="secondary"
            fullWidth
            leftIcon={<RefreshCw className="w-3.5 h-3.5" />}
            onClick={loadReport}
          >
            Làm mới số liệu
          </Button>
        </div>
      </div>

      {loading || !report ? (
        <LoadingState message="Đang tổng hợp dữ liệu doanh thu đa kênh..." rows={4} />
      ) : (
        <>
          {/* KPI Cards */}
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
            <div className="rounded-3xl border border-accent-strong/30 bg-accent-tint/35 p-5 space-y-1">
              <div className="text-caption font-semibold text-fg-muted flex items-center justify-between">
                <span>Doanh thu thuần thực nhận</span>
                <TrendingUp className="w-4 h-4 text-accent-strong" />
              </div>
              <div className="text-title font-extrabold mono text-fg">
                {formatCurrencyVnd(report.realizedNetRevenue)}
              </div>
              <div className="text-[11.5px] text-fg-muted">
                Tổng thu gộp: {formatCurrencyVnd(report.grossRevenue)} (Hoàn:{' '}
                {formatCurrencyVnd(report.totalRefundedAmount)})
              </div>
            </div>

            <div className="rounded-3xl border border-line bg-container p-5 space-y-1">
              <div className="text-caption font-semibold text-fg-muted">
                Giá trị đơn trung bình (AOV)
              </div>
              <div className="text-title font-extrabold mono text-fg">
                {formatCurrencyVnd(report.averageOrderValue)}
              </div>
              <div className="text-[11.5px] text-fg-muted">
                Trên {report.completedOrdersCount} đơn hàng hoàn tất
              </div>
            </div>

            <div className="rounded-3xl border border-line bg-container p-5 space-y-1">
              <div className="text-caption font-semibold text-fg-muted flex items-center justify-between">
                <span>Tỷ lệ hoàn tất đơn hàng</span>
                <CheckCircle2 className="w-4 h-4 text-success" />
              </div>
              <div className="text-title font-extrabold mono text-success">
                {report.completionRatePercent.toFixed(1)}%
              </div>
              <div className="text-[11.5px] text-fg-muted">
                Đang xử lý: {report.processingOrdersCount} đơn / Tổng{' '}
                {report.totalOrdersCount} đơn
              </div>
            </div>

            <div className="rounded-3xl border border-line bg-container p-5 space-y-1">
              <div className="text-caption font-semibold text-fg-muted">
                Tỷ lệ đơn hủy
              </div>
              <div className="text-title font-extrabold mono text-warning">
                {report.cancelRatePercent.toFixed(1)}%
              </div>
              <div className="text-[11.5px] text-fg-muted">
                Số đơn đã hủy: {report.cancelledOrdersCount} đơn
              </div>
            </div>
          </div>

          {/* 3-Channel Breakdown & Daily Chart */}
          <div className="grid grid-cols-1 lg:grid-cols-12 gap-5">
            <div className="lg:col-span-5 rounded-3xl border border-line bg-container p-5 space-y-4">
              <h3 className="m-0 text-subsection font-bold text-fg">
                Tỷ trọng doanh thu theo 3 kênh O2O
              </h3>
              <div className="space-y-3.5">
                {report.channelBreakdown.map((ch) => (
                  <div key={ch.orderChannel} className="space-y-1.5 text-caption">
                    <div className="flex items-center justify-between">
                      <span className="font-bold text-fg">
                        {ch.channelLabel} ({ch.ordersCount} đơn)
                      </span>
                      <span className="mono font-bold text-fg">
                        {formatCurrencyVnd(ch.realizedRevenue)} (
                        {ch.revenueSharePercent.toFixed(1)}%)
                      </span>
                    </div>
                    <div className="h-2.5 rounded-full bg-muted overflow-hidden">
                      <div
                        className="h-full bg-accent-strong rounded-full transition-all"
                        style={{
                          width: `${Math.min(100, Math.max(4, ch.revenueSharePercent))}%`,
                        }}
                      />
                    </div>
                  </div>
                ))}
              </div>
            </div>

            <div className="lg:col-span-7 rounded-3xl border border-line bg-container p-5 space-y-4">
              <h3 className="m-0 text-subsection font-bold text-fg">
                Biến động doanh thu theo ngày
              </h3>
              {report.dailySeries.length === 0 ? (
                <div className="py-12 text-center text-caption text-fg-muted">
                  Chưa có phát sinh doanh thu hoàn tất trong giai đoạn lọc.
                </div>
              ) : (
                <div className="flex items-end gap-2 h-44 pt-4 overflow-x-auto pb-1">
                  {report.dailySeries.slice(-14).map((pt) => {
                    const heightPct = Math.max(
                      8,
                      Math.round((pt.realizedRevenue / maxDailyRev) * 100)
                    );
                    return (
                      <div
                        key={pt.reportDate}
                        className="flex-1 min-w-[42px] flex flex-col items-center gap-1.5 h-full justify-end"
                        title={`${pt.reportDate}: ${formatCurrencyVnd(
                          pt.realizedRevenue
                        )} (${pt.completedOrdersCount} đơn)`}
                      >
                        <div
                          className="w-full max-w-[28px] rounded-t-lg bg-primary hover:bg-accent-strong transition-colors"
                          style={{ height: `${heightPct}%` }}
                        />
                        <span className="mono text-[10px] text-fg-muted">
                          {pt.reportDate.slice(5)}
                        </span>
                      </div>
                    );
                  })}
                </div>
              )}
            </div>
          </div>

          {/* Branch O2O Revenue Attribution Table */}
          <div className="rounded-3xl border border-line bg-container overflow-hidden shadow-sm">
            <div className="px-5 py-3.5 border-b border-line font-bold text-fg flex items-center gap-2">
              <Store className="w-4 h-4 text-accent-strong" />
              <span>Bảng ghi công doanh thu O2O theo từng cửa hàng thực xuất kho</span>
            </div>
            <div className="overflow-x-auto">
              <table className="w-full text-left border-collapse text-caption">
                <thead>
                  <tr className="bg-muted/50 border-b border-line text-fg-muted">
                    <th className="p-3.5 font-bold">Chi nhánh</th>
                    <th className="p-3.5 font-bold text-right">Đơn hoàn tất</th>
                    <th className="p-3.5 font-bold text-right">Giao tận nơi</th>
                    <th className="p-3.5 font-bold text-right">Nhận tại shop</th>
                    <th className="p-3.5 font-bold text-right">Bán tại quầy</th>
                    <th className="p-3.5 font-bold text-right">Hoàn trả</th>
                    <th className="p-3.5 font-bold text-right">Doanh thu thuần</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-line">
                  {report.branchAttributions.map((br) => (
                    <tr key={br.storeId} className="hover:bg-muted/20">
                      <td className="p-3.5 font-bold text-fg">
                        {br.storeName}{' '}
                        <span className="mono text-[11px] text-fg-subtle">
                          ({br.storeCode})
                        </span>
                      </td>
                      <td className="p-3.5 text-right mono">{br.completedOrdersCount}</td>
                      <td className="p-3.5 text-right mono">
                        {formatCurrencyVnd(br.deliveryRevenue)}
                      </td>
                      <td className="p-3.5 text-right mono">
                        {formatCurrencyVnd(br.clickCollectRevenue)}
                      </td>
                      <td className="p-3.5 text-right mono">
                        {formatCurrencyVnd(br.posRevenue)}
                      </td>
                      <td className="p-3.5 text-right mono text-warning">
                        -{formatCurrencyVnd(br.refundedAmount)}
                      </td>
                      <td className="p-3.5 text-right mono font-extrabold text-accent-strong">
                        {formatCurrencyVnd(br.realizedRevenue)}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>

          {/* Top Selling SKUs & Low Stock Alerts */}
          <div className="grid grid-cols-1 lg:grid-cols-2 gap-5">
            <div className="rounded-3xl border border-line bg-container overflow-hidden">
              <div className="px-5 py-3.5 border-b border-line font-bold text-fg">
                Top sản phẩm bán chạy nhất
              </div>
              <div className="divide-y divide-line text-caption">
                {report.topSellingSkus.length === 0 ? (
                  <div className="p-6 text-center text-fg-muted">
                    Chưa có dữ liệu bán hàng trong giai đoạn này.
                  </div>
                ) : (
                  report.topSellingSkus.slice(0, 8).map((sku, idx) => (
                    <div
                      key={sku.skuId}
                      className="px-5 py-3 flex items-center justify-between gap-3"
                    >
                      <div className="min-w-0">
                        <div className="font-bold text-fg truncate">
                          #{idx + 1} {sku.productName} — {sku.skuName}
                        </div>
                        <div className="mono text-[11px] text-fg-muted">
                          {sku.skuCode} • Đã bán: {sku.unitsSold} sản phẩm
                        </div>
                      </div>
                      <span className="mono font-bold text-danger shrink-0">
                        {formatCurrencyVnd(sku.revenue)}
                      </span>
                    </div>
                  ))
                )}
              </div>
            </div>

            <div className="rounded-3xl border border-line bg-container overflow-hidden">
              <div className="px-5 py-3.5 border-b border-line font-bold text-fg flex items-center gap-1.5">
                <AlertTriangle className="w-4 h-4 text-warning" />
                <span>
                  Cảnh báo sắp hết hàng theo chi nhánh ({report.lowStockAlerts.length})
                </span>
              </div>
              <div className="divide-y divide-line max-h-80 overflow-y-auto text-caption">
                {report.lowStockAlerts.length === 0 ? (
                  <div className="p-6 text-center text-fg-muted">
                    Tất cả chi nhánh đều đảm bảo định mức tồn kho an toàn.
                  </div>
                ) : (
                  report.lowStockAlerts.slice(0, 12).map((al) => (
                    <div
                      key={`${al.storeId}-${al.skuId}`}
                      className="px-5 py-3 flex items-center justify-between gap-3"
                    >
                      <div className="min-w-0">
                        <div className="font-bold text-fg truncate">
                          {al.productName} ({al.skuName})
                        </div>
                        <div className="text-[11.5px] text-fg-muted">
                          {al.storeName} • Ngưỡng tối thiểu: {al.lowStockThreshold}
                        </div>
                      </div>
                      <span className="px-2.5 py-1 rounded-lg bg-danger-tint text-danger mono font-bold shrink-0">
                        Khả dụng: {al.availableQuantity}
                      </span>
                    </div>
                  ))
                )}
              </div>
            </div>
          </div>
        </>
      )}
    </div>
  );
};
