import React from 'react';
import {
  AlertCircle,
  Award,
  Barcode,
  FileText,
  KeyRound,
  Minus,
  Plus,
  Search,
  ShoppingCart,
  Sparkles,
  Ticket,
  Trash2,
  UserCheck,
} from 'lucide-react';
import { PosCatalogSku, PosCustomerLookup } from '@/services/posAndInventoryService';
import { Button } from '@/components/ui/Button';
import { Input } from '@/components/ui/Input';
import { formatCurrencyVnd } from '@/utils/formatters';

export interface PosCartLine {
  sku: PosCatalogSku;
  quantity: number;
  imeis: string[];
  imeiInput: string;
}

interface PosCartSidebarProps {
  cart: PosCartLine[];
  customerLookupQuery: string;
  onCustomerLookupQueryChange: (val: string) => void;
  onLookupCustomer: () => void;
  matchedMember?: PosCustomerLookup | null;
  customerName: string;
  onCustomerNameChange: (val: string) => void;
  customerPhone: string;
  onCustomerPhoneChange: (val: string) => void;
  voucherCode?: string;
  onVoucherCodeChange?: (val: string) => void;
  pointsToRedeem?: number;
  onPointsToRedeemChange?: (val: number) => void;
  loyaltyOtpCode?: string;
  onLoyaltyOtpCodeChange?: (val: string) => void;
  onSendLoyaltyOtp?: () => void;
  otpDevHint?: string | null;
  requiresVat?: boolean;
  onRequiresVatChange?: (val: boolean) => void;
  vatTaxCode?: string;
  onVatTaxCodeChange?: (val: string) => void;
  onLookupVatTaxCode?: () => void;
  vatCompanyName?: string;
  onVatCompanyNameChange?: (val: string) => void;
  vatAddress?: string;
  onVatAddressChange?: (val: string) => void;
  vatEmail?: string;
  onVatEmailChange?: (val: string) => void;
  paymentMethod: 'CASH' | 'VIETQR';
  onPaymentMethodChange: (method: 'CASH' | 'VIETQR') => void;
  note: string;
  onNoteChange: (val: string) => void;
  onUpdateQty: (skuId: number, nextQty: number) => void;
  onRemoveLine: (skuId: number) => void;
  onImeiInputChange: (skuId: number, val: string) => void;
  onScanImei: (skuId: number, rawImei?: string) => void;
  onRemoveImei: (skuId: number, imei: string) => void;
  isBusy: boolean;
  error: string | null;
  onSubmitSale: (e: React.FormEvent) => void;
}

export const PosCartSidebar: React.FC<PosCartSidebarProps> = ({
  cart,
  customerLookupQuery,
  onCustomerLookupQueryChange,
  onLookupCustomer,
  matchedMember,
  customerName,
  onCustomerNameChange,
  customerPhone,
  onCustomerPhoneChange,
  voucherCode = '',
  onVoucherCodeChange,
  pointsToRedeem = 0,
  onPointsToRedeemChange,
  loyaltyOtpCode = '',
  onLoyaltyOtpCodeChange,
  onSendLoyaltyOtp,
  otpDevHint,
  requiresVat = false,
  onRequiresVatChange,
  vatTaxCode = '',
  onVatTaxCodeChange,
  onLookupVatTaxCode,
  vatCompanyName = '',
  onVatCompanyNameChange,
  vatAddress = '',
  onVatAddressChange,
  vatEmail = '',
  onVatEmailChange,
  paymentMethod,
  onPaymentMethodChange,
  note,
  onNoteChange,
  onUpdateQty,
  onRemoveLine,
  onImeiInputChange,
  onScanImei,
  onRemoveImei,
  isBusy,
  error,
  onSubmitSale,
}) => {
  const subtotal = cart.reduce(
    (sum, l) => sum + l.sku.salePrice * l.quantity,
    0
  );
  const otpThreshold = matchedMember?.otpThresholdPoints ?? 50;
  const maxPoints = matchedMember
    ? Math.min(matchedMember.loyaltyPoints, Math.floor(subtotal / 1000))
    : 0;
  const safePoints = Math.max(0, Math.min(pointsToRedeem, maxPoints));
  const pointsDiscount = safePoints * 1000;
  const totalAmount = Math.max(0, subtotal - pointsDiscount);

  return (
    <form
      onSubmit={onSubmitSale}
      className="rounded-3xl border border-line bg-container p-5 space-y-4 shadow-sm"
    >
      <div className="flex items-center justify-between pb-3 border-b border-line">
        <h2 className="m-0 text-subsection font-bold text-fg flex items-center gap-2">
          <ShoppingCart className="w-4 h-4 text-accent-strong" />
          <span>Hóa đơn tại quầy ({cart.length})</span>
        </h2>
      </div>

      {/* Customer Lookup */}
      <div className="p-3.5 rounded-2xl bg-muted/40 border border-line space-y-3">
        <div className="flex items-center gap-2">
          <input
            type="text"
            value={customerLookupQuery}
            onChange={(e) => onCustomerLookupQueryChange(e.target.value)}
            onKeyDown={(e) => {
              if (e.key === 'Enter') {
                e.preventDefault();
                onLookupCustomer();
              }
            }}
            placeholder="Tìm khách thành viên (SĐT hoặc Email)..."
            className="flex-1 h-9 px-3 rounded-xl border border-line bg-container text-caption text-fg outline-none"
          />
          <Button
            variant="secondary"
            size="sm"
            onClick={onLookupCustomer}
            leftIcon={<UserCheck className="w-3.5 h-3.5" />}
          >
            Tra cứu
          </Button>
        </div>

        {matchedMember && (
          <div className="p-2.5 rounded-xl bg-accent-tint/60 border border-accent-strong/30 flex items-center justify-between gap-2 text-[11.5px]">
            <div className="flex items-center gap-1.5 font-bold text-fg">
              <Award className="w-3.5 h-3.5 text-warning" />
              <span>{matchedMember.loyaltyTierName || 'Thành viên'}</span>
            </div>
            <span className="mono font-bold text-accent-strong">
              Khả dụng: {matchedMember.loyaltyPoints} điểm
            </span>
          </div>
        )}

        <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5">
          <Input
            label="Tên khách hàng"
            required
            value={customerName}
            onChange={(e) => onCustomerNameChange(e.target.value)}
          />
          <Input
            label="Số điện thoại bảo hành"
            required
            maxLength={10}
            value={customerPhone}
            onChange={(e) =>
              onCustomerPhoneChange(e.target.value.replace(/\D/g, ''))
            }
          />
        </div>
      </div>

      {/* Cart Lines */}
      {cart.length === 0 ? (
        <div className="py-8 text-center text-caption text-fg-muted border border-dashed border-line rounded-2xl">
          Chọn sản phẩm bên trái để thêm vào hóa đơn bán hàng
        </div>
      ) : (
        <div className="space-y-3 max-h-[340px] overflow-y-auto pr-1">
          {cart.map((line) => (
            <div
              key={line.sku.skuId}
              className="p-3.5 rounded-2xl border border-line bg-muted/20 space-y-2.5 text-caption"
            >
              <div className="flex items-start justify-between gap-2">
                <div>
                  <div className="font-bold text-fg">
                    {line.sku.productName} — {line.sku.skuName}
                  </div>
                  <div className="mono font-semibold text-danger">
                    {formatCurrencyVnd(line.sku.salePrice)}
                  </div>
                </div>
                <button
                  type="button"
                  onClick={() => onRemoveLine(line.sku.skuId)}
                  className="text-fg-subtle hover:text-danger p-1 cursor-pointer"
                >
                  <Trash2 className="w-4 h-4" />
                </button>
              </div>

              <div className="flex items-center justify-between">
                <div className="inline-flex items-center rounded-xl border border-line bg-container p-0.5">
                  <button
                    type="button"
                    disabled={line.quantity <= Math.max(1, line.imeis.length)}
                    onClick={() => onUpdateQty(line.sku.skuId, line.quantity - 1)}
                    className="w-7 h-7 rounded-lg hover:bg-hover disabled:opacity-40 flex items-center justify-center cursor-pointer"
                  >
                    <Minus className="w-3 h-3" />
                  </button>
                  <span className="w-8 text-center mono font-bold">
                    {line.quantity}
                  </span>
                  <button
                    type="button"
                    disabled={line.quantity >= line.sku.availableQuantity}
                    onClick={() => onUpdateQty(line.sku.skuId, line.quantity + 1)}
                    className="w-7 h-7 rounded-lg hover:bg-hover disabled:opacity-40 flex items-center justify-center cursor-pointer"
                  >
                    <Plus className="w-3 h-3" />
                  </button>
                </div>

                <span className="mono font-bold text-fg">
                  {formatCurrencyVnd(line.sku.salePrice * line.quantity)}
                </span>
              </div>

              {line.sku.requiresSerial && (
                <div className="pt-2 border-t border-line/70 space-y-2">
                  <div className="flex items-center justify-between text-[11.5px]">
                    <span className="inline-flex items-center gap-1 font-semibold text-fg">
                      <Barcode className="w-3.5 h-3.5 text-accent-strong" />
                      <span>
                        Mã IMEI ({line.imeis.length}/{line.quantity})
                      </span>
                    </span>
                  </div>

                  {line.imeis.length < line.quantity && (
                    <>
                      <div className="flex items-center gap-1.5">
                        <input
                          type="text"
                          inputMode="numeric"
                          maxLength={15}
                          value={line.imeiInput}
                          onChange={(e) =>
                            onImeiInputChange(
                              line.sku.skuId,
                              e.target.value.replace(/\D/g, '')
                            )
                          }
                          onKeyDown={(e) => {
                            if (e.key === 'Enter') {
                              e.preventDefault();
                              onScanImei(line.sku.skuId);
                            }
                          }}
                          placeholder="Quét mã IMEI 15 số..."
                          className="flex-1 h-8 px-2.5 rounded-lg border border-line bg-container mono text-[12px] text-fg outline-none"
                        />
                        <Button
                          variant="secondary"
                          size="sm"
                          onClick={() => onScanImei(line.sku.skuId)}
                        >
                          Quét
                        </Button>
                      </div>

                      {line.sku.availableSampleImeis &&
                        line.sku.availableSampleImeis.length > 0 && (
                          <div className="flex flex-wrap items-center gap-1">
                            <Sparkles className="w-3 h-3 text-accent-strong shrink-0" />
                            {line.sku.availableSampleImeis
                              .filter((s) => !line.imeis.includes(s))
                              .slice(0, 3)
                              .map((sample) => (
                                <button
                                  key={sample}
                                  type="button"
                                  onClick={() =>
                                    onScanImei(line.sku.skuId, sample)
                                  }
                                  className="mono text-[10.5px] px-1.5 py-0.5 rounded bg-accent-tint text-accent-strong font-semibold hover:opacity-85 cursor-pointer"
                                >
                                  + {sample}
                                </button>
                              ))}
                          </div>
                        )}
                    </>
                  )}

                  {line.imeis.length > 0 && (
                    <div className="flex flex-wrap gap-1">
                      {line.imeis.map((im) => (
                        <span
                          key={im}
                          className="inline-flex items-center gap-1 mono text-[11px] px-2 py-0.5 rounded bg-container border border-line text-fg font-semibold"
                        >
                          <span>{im}</span>
                          <button
                            type="button"
                            onClick={() => onRemoveImei(line.sku.skuId, im)}
                            className="text-fg-subtle hover:text-danger cursor-pointer"
                          >
                            ×
                          </button>
                        </span>
                      ))}
                    </div>
                  )}
                </div>
              )}
            </div>
          ))}
        </div>
      )}

      {/* Voucher & Loyalty Redemption at POS (CN 40, CN 43) */}
      {cart.length > 0 && (
        <div className="space-y-2.5 p-3 rounded-2xl bg-muted/30 border border-line text-caption">
          {onVoucherCodeChange && (
            <div className="flex items-center gap-2">
              <Ticket className="w-4 h-4 text-accent-strong shrink-0" />
              <input
                type="text"
                value={voucherCode}
                onChange={(e) => onVoucherCodeChange(e.target.value.toUpperCase())}
                placeholder="Mã ưu đãi Voucher (nếu có)..."
                className="flex-1 h-8 px-2.5 rounded-lg border border-line bg-container mono uppercase font-semibold text-fg outline-none"
              />
            </div>
          )}

          {matchedMember && matchedMember.loyaltyPoints > 0 && onPointsToRedeemChange && (
            <div className="space-y-2 pt-2 border-t border-line/60">
              <div className="flex items-center justify-between gap-2">
                <span className="font-semibold text-fg">Tiêu điểm thành viên:</span>
                <input
                  type="number"
                  min={0}
                  max={maxPoints}
                  value={pointsToRedeem || ''}
                  onChange={(e) =>
                    onPointsToRedeemChange(
                      Math.max(0, Math.min(maxPoints, Number(e.target.value || 0)))
                    )
                  }
                  placeholder={`Tối đa ${maxPoints} điểm`}
                  className="w-32 h-8 px-2.5 rounded-lg border border-line bg-container mono text-fg outline-none"
                />
              </div>

              {safePoints >= otpThreshold && onLoyaltyOtpCodeChange && (
                <div className="space-y-1.5 p-2.5 rounded-xl bg-accent-tint/50 border border-accent-strong/30">
                  <div className="text-[11px] font-medium text-fg">
                    Tiêu từ {otpThreshold} điểm cần khách đọc mã OTP 6 số:
                  </div>
                  <div className="flex gap-1.5">
                    <div className="relative flex-1">
                      <KeyRound className="w-3 h-3 text-fg-subtle absolute left-2 top-1/2 -translate-y-1/2" />
                      <input
                        type="text"
                        maxLength={6}
                        value={loyaltyOtpCode}
                        onChange={(e) =>
                          onLoyaltyOtpCodeChange(e.target.value.replace(/\D/g, ''))
                        }
                        placeholder="OTP 6 số"
                        className="w-full h-8 pl-7 pr-2 rounded-lg border border-line bg-container mono font-bold text-fg outline-none"
                      />
                    </div>
                    <button
                      type="button"
                      onClick={onSendLoyaltyOtp}
                      className="h-8 px-2.5 rounded-lg bg-primary text-on-primary text-[11px] font-semibold cursor-pointer"
                    >
                      Gửi OTP
                    </button>
                  </div>
                  {otpDevHint && (
                    <div className="text-[10.5px] text-success font-medium">
                      {otpDevHint}
                    </div>
                  )}
                </div>
              )}
            </div>
          )}
        </div>
      )}

      {/* Optional VAT E-Invoice at POS (CN 42) */}
      {onRequiresVatChange && (
        <div className="p-3 rounded-2xl border border-line bg-muted/25 space-y-2.5 text-caption">
          <label className="flex items-center gap-2 font-semibold text-fg cursor-pointer select-none">
            <input
              type="checkbox"
              checked={requiresVat}
              onChange={(e) => onRequiresVatChange(e.target.checked)}
              className="w-4 h-4 rounded accent-emerald-600 cursor-pointer"
            />
            <FileText className="w-3.5 h-3.5 text-accent-strong" />
            <span>Xuất Hóa đơn điện tử công ty (VAT)</span>
          </label>

          {requiresVat && (
            <div className="space-y-2 pt-1">
              <div className="flex gap-1.5">
                <input
                  type="text"
                  value={vatTaxCode}
                  onChange={(e) => onVatTaxCodeChange?.(e.target.value)}
                  placeholder="Mã số thuế DN..."
                  className="flex-1 h-8 px-2.5 rounded-lg border border-line bg-container mono text-fg outline-none"
                />
                <button
                  type="button"
                  onClick={onLookupVatTaxCode}
                  className="h-8 px-2.5 rounded-lg bg-primary text-on-primary text-[11px] font-semibold inline-flex items-center gap-1 cursor-pointer"
                >
                  <Search className="w-3 h-3" />
                  <span>Tra MST</span>
                </button>
              </div>
              <input
                type="text"
                value={vatCompanyName}
                onChange={(e) => onVatCompanyNameChange?.(e.target.value)}
                placeholder="Tên công ty..."
                className="w-full h-8 px-2.5 rounded-lg border border-line bg-container text-fg outline-none"
              />
              <input
                type="text"
                value={vatAddress}
                onChange={(e) => onVatAddressChange?.(e.target.value)}
                placeholder="Địa chỉ đăng ký kinh doanh..."
                className="w-full h-8 px-2.5 rounded-lg border border-line bg-container text-fg outline-none"
              />
              <input
                type="email"
                value={vatEmail}
                onChange={(e) => onVatEmailChange?.(e.target.value)}
                placeholder="Email nhận hóa đơn điện tử..."
                className="w-full h-8 px-2.5 rounded-lg border border-line bg-container text-fg outline-none"
              />
            </div>
          )}
        </div>
      )}

      {/* Payment Method */}
      <div className="grid grid-cols-2 gap-2">
        <button
          type="button"
          onClick={() => onPaymentMethodChange('CASH')}
          className={`h-10 rounded-xl border text-caption font-semibold cursor-pointer ${
            paymentMethod === 'CASH'
              ? 'border-fg bg-accent-tint text-fg'
              : 'border-line bg-muted/40 text-fg-muted'
          }`}
        >
          Tiền mặt tại quầy
        </button>
        <button
          type="button"
          onClick={() => onPaymentMethodChange('VIETQR')}
          className={`h-10 rounded-xl border text-caption font-semibold cursor-pointer ${
            paymentMethod === 'VIETQR'
              ? 'border-fg bg-accent-tint text-fg'
              : 'border-line bg-muted/40 text-fg-muted'
          }`}
        >
          Chuyển khoản QR
        </button>
      </div>

      <Input
        label="Ghi chú hóa đơn"
        value={note}
        onChange={(e) => onNoteChange(e.target.value)}
        placeholder="Ghi chú khuyến mãi đi kèm (nếu có)..."
      />

      {error && (
        <div className="p-3 rounded-2xl bg-danger-tint border border-danger/30 text-danger text-caption flex items-start gap-2">
          <AlertCircle className="w-4 h-4 shrink-0 mt-0.5" />
          <span>{error}</span>
        </div>
      )}

      <div className="pt-3 border-t border-line space-y-2.5">
        {pointsDiscount > 0 && (
          <div className="flex justify-between text-caption text-success">
            <span>Trừ {safePoints} điểm thành viên</span>
            <span className="mono font-semibold">
              -{formatCurrencyVnd(pointsDiscount)}
            </span>
          </div>
        )}
        <div className="flex items-baseline justify-between">
          <span className="text-meta font-bold text-fg">Khách cần trả</span>
          <span className="mono text-title font-extrabold text-danger">
            {formatCurrencyVnd(totalAmount)}
          </span>
        </div>

        <Button
          type="submit"
          variant="primary"
          size="lg"
          fullWidth
          isLoading={isBusy}
          disabled={cart.length === 0}
        >
          Thanh toán &amp; Xuất hóa đơn
        </Button>
      </div>
    </form>
  );
};
