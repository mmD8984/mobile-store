import React from 'react';
import {
  AlertCircle,
  Barcode,
  CheckCircle2,
  Clock,
  FileSpreadsheet,
  RefreshCw,
  Search,
  ShieldCheck,
  Smartphone,
  Store as StoreIcon,
  XCircle,
} from 'lucide-react';
import { useWarrantyLookup } from '@/hooks/useWarrantyLookup';
import { formatDateTimeVi } from '@/utils/formatters';

interface WarrantyLookupSectionProps {
  title?: string;
  subtitle?: string;
}

export const WarrantyLookupSection: React.FC<WarrantyLookupSectionProps> = ({
  title = 'Tra cứu bảo hành điện tử',
  subtitle = 'Kiểm tra thời hạn bảo hành chính hãng theo số IMEI 15 chữ số hoặc theo số điện thoại mua hàng kèm mã đơn hàng.',
}) => {
  const {
    mode,
    setMode,
    imei,
    setImei,
    phone,
    setPhone,
    orderCode,
    setOrderCode,
    results,
    hasSearched,
    isLoading,
    errorMessage,
    setErrorMessage,
    searchByImei,
    searchByPhoneAndOrder,
  } = useWarrantyLookup();

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (mode === 'IMEI') {
      searchByImei(imei);
    } else {
      searchByPhoneAndOrder();
    }
  };

  return (
    <div className="space-y-6 max-w-5xl mx-auto">
      <div className="rounded-3xl border border-line bg-container p-6 sm:p-8 shadow-sm space-y-5">
        <div className="space-y-1.5">
          <div className="inline-flex items-center gap-1.5 px-3 py-1 rounded-full bg-accent-tint text-accent-strong text-caption font-semibold">
            <ShieldCheck className="w-4 h-4" />
            <span>Bảo hành chính hãng</span>
          </div>
          <h2 className="m-0 text-title font-bold text-fg">{title}</h2>
          <p className="m-0 text-caption sm:text-meta text-fg-muted max-w-2xl">
            {subtitle}
          </p>
        </div>

        {/* Mode Tabs */}
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-2 p-1.5 rounded-2xl bg-muted/60 border border-line">
          <button
            type="button"
            onClick={() => {
              setMode('IMEI');
              setErrorMessage(null);
            }}
            className={`h-10 px-4 rounded-xl text-caption font-semibold flex items-center justify-center gap-2 transition-all cursor-pointer ${
              mode === 'IMEI'
                ? 'bg-container text-fg shadow-sm border border-line'
                : 'text-fg-muted hover:text-fg'
            }`}
          >
            <Barcode className="w-4 h-4 text-accent-strong" />
            <span>Tra cứu theo mã IMEI (15 số)</span>
          </button>

          <button
            type="button"
            onClick={() => {
              setMode('PHONE_ORDER');
              setErrorMessage(null);
            }}
            className={`h-10 px-4 rounded-xl text-caption font-semibold flex items-center justify-center gap-2 transition-all cursor-pointer ${
              mode === 'PHONE_ORDER'
                ? 'bg-container text-fg shadow-sm border border-line'
                : 'text-fg-muted hover:text-fg'
            }`}
          >
            <FileSpreadsheet className="w-4 h-4 text-info" />
            <span>Tra cứu theo SĐT & Mã đơn hàng</span>
          </button>
        </div>

        {/* Lookup Form */}
        <form onSubmit={handleSubmit} className="space-y-3">
          {mode === 'IMEI' ? (
            <div className="flex flex-col sm:flex-row gap-2.5">
              <input
                type="text"
                inputMode="numeric"
                maxLength={15}
                value={imei}
                onChange={(e) => setImei(e.target.value.replace(/\D/g, ''))}
                placeholder="Nhập 15 chữ số IMEI (bấm *#06# trên điện thoại để xem)..."
                className="flex-1 h-12 px-4 rounded-2xl border border-line-strong bg-muted/40 focus:bg-container focus:border-fg mono text-meta text-fg outline-none"
              />
              <button
                type="submit"
                disabled={isLoading}
                className="h-12 px-6 rounded-2xl bg-primary text-on-primary font-bold text-meta shadow-button hover:opacity-95 flex items-center justify-center gap-2 cursor-pointer shrink-0"
              >
                <Search className="w-4 h-4" />
                <span>{isLoading ? 'Đang kiểm tra...' : 'Kiểm tra bảo hành'}</span>
              </button>
            </div>
          ) : (
            <div className="grid grid-cols-1 sm:grid-cols-12 gap-2.5">
              <input
                type="tel"
                maxLength={10}
                value={phone}
                onChange={(e) => setPhone(e.target.value.replace(/\D/g, ''))}
                placeholder="Số điện thoại mua hàng"
                className="sm:col-span-4 h-12 px-4 rounded-2xl border border-line-strong bg-muted/40 focus:bg-container focus:border-fg mono text-meta text-fg outline-none"
              />
              <input
                type="text"
                value={orderCode}
                onChange={(e) => setOrderCode(e.target.value)}
                placeholder="Mã đơn hàng (ví dụ: ORD-...)"
                className="sm:col-span-5 h-12 px-4 rounded-2xl border border-line-strong bg-muted/40 focus:bg-container focus:border-fg mono text-meta text-fg outline-none"
              />
              <button
                type="submit"
                disabled={isLoading}
                className="sm:col-span-3 h-12 px-4 rounded-2xl bg-primary text-on-primary font-bold text-caption shadow-button hover:opacity-95 flex items-center justify-center gap-2 cursor-pointer"
              >
                <Search className="w-4 h-4" />
                <span>Tra cứu</span>
              </button>
            </div>
          )}
        </form>

        {errorMessage && (
          <div className="p-3.5 rounded-2xl bg-danger-tint border border-danger/30 text-danger text-caption flex items-start gap-2">
            <AlertCircle className="w-4 h-4 shrink-0 mt-0.5" />
            <span>{errorMessage}</span>
          </div>
        )}
      </div>

      {/* Results */}
      {hasSearched && !isLoading && !errorMessage && (
        <div className="space-y-4">
          {results.length === 0 ? (
            <div className="rounded-3xl border border-line bg-container p-10 text-center space-y-2.5 shadow-sm">
              <XCircle className="w-10 h-10 text-fg-subtle mx-auto" />
              <h3 className="m-0 text-section font-bold text-fg">
                Chưa tìm thấy thông tin bảo hành
              </h3>
              <p className="m-0 text-caption text-fg-muted max-w-lg mx-auto">
                Thiết bị chưa được kích hoạt bảo hành hoặc thông tin tra cứu chưa trùng khớp. Bảo hành điện tử được kích hoạt ngay khi đơn hàng hoàn tất giao máy.
              </p>
            </div>
          ) : (
            <div className="space-y-4">
              <div className="px-1">
                <h3 className="m-0 text-subsection font-bold text-fg">
                  Thông tin bảo hành ({results.length} thiết bị)
                </h3>
              </div>

              {results.map((rec) => {
                const isActive = rec.effectiveWarrantyStatus === 'ACTIVE';
                const isReplaced =
                  rec.effectiveWarrantyStatus === 'RETURNED_DEFECTIVE';

                return (
                  <div
                    key={rec.imei}
                    className={`rounded-3xl border bg-container p-6 shadow-sm space-y-4 ${
                      isActive
                        ? 'border-accent-strong/50 rail-success'
                        : isReplaced
                        ? 'border-warning/50 rail-warning'
                        : 'border-line'
                    }`}
                  >
                    <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 pb-4 border-b border-line">
                      <div className="flex items-center gap-3.5">
                        {rec.thumbnailUrl ? (
                          <img
                            src={rec.thumbnailUrl}
                            alt={rec.productName}
                            className="w-16 h-16 rounded-2xl object-contain p-1.5 border border-line bg-muted/40 shrink-0"
                          />
                        ) : (
                          <div className="w-16 h-16 rounded-2xl bg-muted border border-line flex items-center justify-center shrink-0">
                            <Smartphone className="w-7 h-7 text-accent-strong" />
                          </div>
                        )}
                        <div>
                          <div className="flex items-center gap-2 flex-wrap">
                            <span className="mono text-caption px-2 py-0.5 rounded-md bg-muted border border-line font-semibold text-fg">
                              IMEI: {rec.imei}
                            </span>
                            {rec.orderCode && (
                              <span className="mono text-caption text-fg-muted">
                                Mã đơn: <strong className="text-fg">{rec.orderCode}</strong>
                              </span>
                            )}
                          </div>
                          <h4 className="m-0 mt-1 text-section font-bold text-fg">
                            {rec.productName} — {rec.variantName}
                          </h4>
                          <div className="text-caption text-fg-muted mt-0.5">
                            Thời hạn bảo hành tiêu chuẩn: {rec.warrantyMonths} tháng
                          </div>
                        </div>
                      </div>

                      <div className="text-left sm:text-right shrink-0 space-y-1">
                        <span
                          className={`inline-flex items-center gap-1.5 px-3.5 py-1.5 rounded-xl text-caption font-bold ${
                            isActive
                              ? 'bg-success-tint text-success'
                              : isReplaced
                              ? 'bg-warning-tint text-warning'
                              : 'bg-danger-tint text-danger'
                          }`}
                        >
                          {isActive ? (
                            <CheckCircle2 className="w-4 h-4" />
                          ) : (
                            <Clock className="w-4 h-4" />
                          )}
                          <span>{rec.statusLabel}</span>
                        </span>
                        {isActive && (
                          <div className="mono text-[12px] font-bold text-accent-strong">
                            Còn {rec.remainingDays} ngày bảo hành
                          </div>
                        )}
                      </div>
                    </div>

                    <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3 text-caption">
                      <div className="p-3 rounded-2xl bg-muted/40 border border-line">
                        <div className="text-[11px] text-fg-subtle">Khách hàng</div>
                        <div className="font-bold text-fg mt-0.5">
                          {rec.customerNameMasked}
                        </div>
                      </div>
                      <div className="p-3 rounded-2xl bg-muted/40 border border-line">
                        <div className="text-[11px] text-fg-subtle">Ngày kích hoạt</div>
                        <div className="mono font-bold text-fg mt-0.5">
                          {formatDateTimeVi(rec.warrantyActivatedAt || rec.soldAt)}
                        </div>
                      </div>
                      <div className="p-3 rounded-2xl bg-muted/40 border border-line">
                        <div className="text-[11px] text-fg-subtle">Ngày hết hạn</div>
                        <div className="mono font-bold text-fg mt-0.5">
                          {formatDateTimeVi(rec.warrantyExpiresAt)}
                        </div>
                      </div>
                      <div className="p-3 rounded-2xl bg-muted/40 border border-line">
                        <div className="text-[11px] text-fg-subtle">Cửa hàng bán ra</div>
                        <div className="font-semibold text-fg mt-0.5 flex items-center gap-1">
                          <StoreIcon className="w-3.5 h-3.5 text-accent-strong shrink-0" />
                          <span className="truncate">{rec.soldStoreName}</span>
                        </div>
                      </div>
                    </div>

                    {rec.replacedByImei && (
                      <div className="p-3.5 rounded-2xl bg-info-tint border border-info/30 text-caption flex flex-wrap items-center justify-between gap-2">
                        <span className="text-fg">
                          Thiết bị này đã được đổi bảo hành sang máy mới mang số IMEI:{' '}
                          <strong className="mono text-info">{rec.replacedByImei}</strong>
                        </span>
                        <button
                          type="button"
                          onClick={() => {
                            setMode('IMEI');
                            setImei(rec.replacedByImei || '');
                            searchByImei(rec.replacedByImei || '');
                          }}
                          className="inline-flex items-center gap-1 px-3 py-1.5 rounded-xl bg-primary text-on-primary font-semibold cursor-pointer"
                        >
                          <RefreshCw className="w-3 h-3" />
                          <span>Xem máy đổi mới</span>
                        </button>
                      </div>
                    )}
                  </div>
                );
              })}
            </div>
          )}
        </div>
      )}
    </div>
  );
};
