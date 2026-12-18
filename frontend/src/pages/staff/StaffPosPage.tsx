import React, { useCallback, useEffect, useState } from 'react';
import { useAuthStore } from '@/store/useAuthStore';
import { useCatalogStore } from '@/store/useCatalogStore';
import { useUiStore } from '@/store/useUiStore';
import {
  PosCatalogSku,
  PosCustomerLookup,
  posAndInventoryService,
} from '@/services/posAndInventoryService';
import { promotionAndLoyaltyService } from '@/services/promotionAndLoyaltyService';
import { getApiErrorMessage } from '@/services/apiClient';
import { Order } from '@/types/models';
import { PosCatalogGrid } from '@/components/operations/PosCatalogGrid';
import {
  PosCartLine,
  PosCartSidebar,
} from '@/components/operations/PosCartSidebar';
import { PosReceiptModal } from '@/components/operations/PosReceiptModal';
import { PosVietQrWaitingModal } from '@/components/operations/PosVietQrWaitingModal';

export const StaffPosPage: React.FC = () => {
  const user = useAuthStore((s) => s.user);
  const fetchCatalog = useCatalogStore((s) => s.fetchCatalog);
  const showToast = useUiStore((s) => s.showToast);

  const lockedStoreId = user?.storeId || 1;

  const [catalog, setCatalog] = useState<PosCatalogSku[]>([]);
  const [keyword, setKeyword] = useState('');
  const [isLoading, setIsLoading] = useState(true);

  const [cart, setCart] = useState<PosCartLine[]>([]);
  const [customerLookupQuery, setCustomerLookupQuery] = useState('');
  const [matchedMember, setMatchedMember] = useState<PosCustomerLookup | null>(null);
  const [customerName, setCustomerName] = useState('Khách mua tại quầy');
  const [customerPhone, setCustomerPhone] = useState('');
  const [customerEmail, setCustomerEmail] = useState('');

  // Voucher, Loyalty OTP & VAT at POS (CN 40, 42, 43)
  const [voucherCode, setVoucherCode] = useState('');
  const [pointsToRedeem, setPointsToRedeem] = useState<number>(0);
  const [loyaltyOtpCode, setLoyaltyOtpCode] = useState('');
  const [otpDevHint, setOtpDevHint] = useState<string | null>(null);

  const [requiresVat, setRequiresVat] = useState(false);
  const [vatTaxCode, setVatTaxCode] = useState('');
  const [vatCompanyName, setVatCompanyName] = useState('');
  const [vatAddress, setVatAddress] = useState('');
  const [vatEmail, setVatEmail] = useState('');

  const [paymentMethod, setPaymentMethod] = useState<'CASH' | 'VIETQR'>('CASH');
  const [note, setNote] = useState('');
  const [isBusy, setIsBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [receiptOrder, setReceiptOrder] = useState<Order | null>(null);
  const [waitingQrOrder, setWaitingQrOrder] = useState<Order | null>(null);

  const loadCatalog = useCallback(async () => {
    setIsLoading(true);
    try {
      const list = await posAndInventoryService.getPosCatalog(
        lockedStoreId,
        keyword
      );
      setCatalog(list);
    } catch (err) {
      showToast(
        getApiErrorMessage(err, 'Không thể tải danh mục bán hàng tại quầy.'),
        'warning'
      );
    } finally {
      setIsLoading(false);
    }
  }, [lockedStoreId, keyword, showToast]);

  useEffect(() => {
    loadCatalog();
  }, [loadCatalog]);

  const handleLookupCustomer = async () => {
    if (!customerLookupQuery.trim()) return;
    try {
      const found = await posAndInventoryService.lookupCustomer(
        customerLookupQuery
      );
      if (found) {
        setMatchedMember(found);
        setCustomerName(found.fullName);
        if (found.phoneNumber) setCustomerPhone(found.phoneNumber);
        if (found.email) {
          setCustomerEmail(found.email);
          setVatEmail(found.email);
        }
        setPointsToRedeem(0);
        setLoyaltyOtpCode('');
        setOtpDevHint(null);
        showToast(`Đã định danh thành viên: ${found.fullName}`, 'success');
      } else {
        setMatchedMember(null);
        setPointsToRedeem(0);
        showToast(
          'Chưa tìm thấy tài khoản thành viên, áp dụng thông tin khách mua lẻ.',
          'info'
        );
        if (/^0[0-9]{9}$/.test(customerLookupQuery.trim())) {
          setCustomerPhone(customerLookupQuery.trim());
        }
      }
    } catch (err) {
      showToast(getApiErrorMessage(err), 'warning');
    }
  };

  const handleSendLoyaltyOtp = async () => {
    if (!matchedMember || pointsToRedeem <= 0) return;
    try {
      const res = await promotionAndLoyaltyService.sendPosCustomerRedeemOtp(
        matchedMember.userId,
        pointsToRedeem
      );
      if (res.devOtpCode) {
        setLoyaltyOtpCode(res.devOtpCode);
        setOtpDevHint(
          `Đã gửi tới ${res.maskedDestination} (Mã dev: ${res.devOtpCode})`
        );
      } else {
        setOtpDevHint(`Đã gửi mã OTP tới ${res.maskedDestination}`);
      }
      showToast(`Đã gửi mã OTP 6 số tới khách hàng.`, 'success');
    } catch (err) {
      showToast(getApiErrorMessage(err, 'Không thể gửi OTP tiêu điểm.'), 'warning');
    }
  };

  const handleLookupVatTaxCode = async () => {
    if (!vatTaxCode.trim()) return;
    try {
      const info = await promotionAndLoyaltyService.lookupTaxCode(vatTaxCode.trim());
      setVatCompanyName(info.companyName);
      setVatAddress(info.address);
      showToast('Đã tự động điền thông tin công ty theo MST.', 'success');
    } catch (err) {
      showToast(getApiErrorMessage(err, 'Không tìm thấy MST.'), 'warning');
    }
  };

  const handleAddToCart = (sku: PosCatalogSku) => {
    if (sku.availableQuantity <= 0) {
      showToast('Sản phẩm đã hết hàng tại cửa hàng.', 'warning');
      return;
    }
    setCart((prev) => {
      const existing = prev.find((l) => l.sku.skuId === sku.skuId);
      if (existing) {
        if (existing.quantity >= sku.availableQuantity) {
          showToast('Đã đạt tối đa số lượng sẵn có tại quầy.', 'warning');
          return prev;
        }
        return prev.map((l) =>
          l.sku.skuId === sku.skuId ? { ...l, quantity: l.quantity + 1 } : l
        );
      }
      return [
        ...prev,
        {
          sku,
          quantity: 1,
          imeis: [],
          imeiInput: '',
        },
      ];
    });
  };

  const handleScanImei = async (skuId: number, rawImei?: string) => {
    const line = cart.find((l) => l.sku.skuId === skuId);
    if (!line) return;

    const clean = (rawImei ?? line.imeiInput).trim().replace(/\s+/g, '');
    if (!/^[0-9]{15}$/.test(clean)) {
      setError('Mã IMEI cần gồm đúng 15 chữ số.');
      return;
    }
    if (cart.some((l) => l.imeis.includes(clean))) {
      setError(`Mã IMEI ${clean} đã có trong hóa đơn hiện tại.`);
      return;
    }

    setError(null);
    try {
      await posAndInventoryService.validatePosImei({
        storeId: lockedStoreId,
        skuId,
        imei: clean,
      });

      setCart((prev) =>
        prev.map((l) => {
          if (l.sku.skuId !== skuId) return l;
          const nextImeis = [...l.imeis, clean];
          return {
            ...l,
            imeis: nextImeis,
            quantity: Math.max(l.quantity, nextImeis.length),
            imeiInput: '',
          };
        })
      );
      showToast(`Đã quét mã IMEI ${clean}.`, 'success');
    } catch (err) {
      setError(getApiErrorMessage(err));
    }
  };

  const handleSubmitSale = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);

    if (cart.length === 0) {
      setError('Vui lòng chọn sản phẩm vào hóa đơn.');
      return;
    }

    const cleanPhone = customerPhone.trim().replace(/\s+/g, '');
    if (!/^0[0-9]{9}$/.test(cleanPhone)) {
      setError(
        'Vui lòng nhập số điện thoại khách hàng gồm 10 chữ số để kích hoạt bảo hành.'
      );
      return;
    }

    for (const line of cart) {
      if (line.sku.requiresSerial && line.imeis.length !== line.quantity) {
        setError(
          `Sản phẩm "${line.sku.productName} (${line.sku.skuName})" cần quét đủ ${line.quantity} mã IMEI.`
        );
        return;
      }
    }

    setIsBusy(true);
    try {
      const created = await posAndInventoryService.createPosOrder({
        storeId: lockedStoreId,
        customerIdentifier: customerLookupQuery.trim() || cleanPhone,
        customerName: customerName.trim(),
        customerPhone: cleanPhone,
        customerEmail: customerEmail.trim() || vatEmail.trim() || undefined,
        paymentMethod,
        voucherCode: voucherCode.trim() || undefined,
        loyaltyPointsToRedeem: pointsToRedeem > 0 ? pointsToRedeem : 0,
        loyaltyOtpCode: loyaltyOtpCode.trim() || undefined,
        requiresVatInvoice: requiresVat,
        vatInvoiceInfo: requiresVat
          ? {
              buyerTaxCode: vatTaxCode.trim(),
              buyerCompanyName: vatCompanyName.trim(),
              buyerAddress: vatAddress.trim(),
              receiverEmail: vatEmail.trim(),
            }
          : undefined,
        note: note.trim() || undefined,
        items: cart.map((l) => ({
          skuId: l.sku.skuId,
          quantity: l.quantity,
          imeis: l.sku.requiresSerial ? l.imeis : undefined,
        })),
      });

      setCart([]);
      setVoucherCode('');
      setPointsToRedeem(0);
      setLoyaltyOtpCode('');
      setOtpDevHint(null);
      setRequiresVat(false);
      setNote('');
      loadCatalog();
      fetchCatalog(true);

      if (created.paymentStatus === 'PAID') {
        setReceiptOrder(created);
        showToast(`Đã tạo hóa đơn ${created.orderCode} thành công.`, 'success');
      } else {
        setWaitingQrOrder(created);
        showToast(
          `Đã khởi tạo mã QR cho hóa đơn ${created.orderCode}. Vui lòng mời khách quét mã thanh toán.`,
          'info'
        );
      }
    } catch (err) {
      setError(getApiErrorMessage(err, 'Không thể hoàn tất hóa đơn.'));
    } finally {
      setIsBusy(false);
    }
  };

  return (
    <div className="grid grid-cols-1 lg:grid-cols-12 gap-5 items-start">
      <div className="lg:col-span-7 xl:col-span-8">
        <PosCatalogGrid
          items={catalog}
          isLoading={isLoading}
          keyword={keyword}
          onKeywordChange={setKeyword}
          onSearch={loadCatalog}
          onAddToCart={handleAddToCart}
        />
      </div>

      <div className="lg:col-span-5 xl:col-span-4 lg:sticky lg:top-20">
        <PosCartSidebar
          cart={cart}
          customerLookupQuery={customerLookupQuery}
          onCustomerLookupQueryChange={setCustomerLookupQuery}
          onLookupCustomer={handleLookupCustomer}
          matchedMember={matchedMember}
          customerName={customerName}
          onCustomerNameChange={setCustomerName}
          customerPhone={customerPhone}
          onCustomerPhoneChange={setCustomerPhone}
          voucherCode={voucherCode}
          onVoucherCodeChange={setVoucherCode}
          pointsToRedeem={pointsToRedeem}
          onPointsToRedeemChange={setPointsToRedeem}
          loyaltyOtpCode={loyaltyOtpCode}
          onLoyaltyOtpCodeChange={setLoyaltyOtpCode}
          onSendLoyaltyOtp={handleSendLoyaltyOtp}
          otpDevHint={otpDevHint}
          requiresVat={requiresVat}
          onRequiresVatChange={setRequiresVat}
          vatTaxCode={vatTaxCode}
          onVatTaxCodeChange={setVatTaxCode}
          onLookupVatTaxCode={handleLookupVatTaxCode}
          vatCompanyName={vatCompanyName}
          onVatCompanyNameChange={setVatCompanyName}
          vatAddress={vatAddress}
          onVatAddressChange={setVatAddress}
          vatEmail={vatEmail}
          onVatEmailChange={setVatEmail}
          paymentMethod={paymentMethod}
          onPaymentMethodChange={setPaymentMethod}
          note={note}
          onNoteChange={setNote}
          onUpdateQty={(skuId, nextQty) =>
            setCart((prev) =>
              prev.map((l) =>
                l.sku.skuId === skuId
                  ? { ...l, quantity: Math.max(1, nextQty) }
                  : l
              )
            )
          }
          onRemoveLine={(skuId) =>
            setCart((prev) => prev.filter((l) => l.sku.skuId !== skuId))
          }
          onImeiInputChange={(skuId, val) =>
            setCart((prev) =>
              prev.map((l) =>
                l.sku.skuId === skuId ? { ...l, imeiInput: val } : l
              )
            )
          }
          onScanImei={handleScanImei}
          onRemoveImei={(skuId, imei) =>
            setCart((prev) =>
              prev.map((l) =>
                l.sku.skuId === skuId
                  ? {
                      ...l,
                      imeis: l.imeis.filter((x) => x !== imei),
                    }
                  : l
              )
            )
          }
          isBusy={isBusy}
          error={error}
          onSubmitSale={handleSubmitSale}
        />
      </div>

      <PosVietQrWaitingModal
        order={waitingQrOrder}
        onPaymentConfirmed={(completedOrder) => {
          setWaitingQrOrder(null);
          setReceiptOrder(completedOrder);
          loadCatalog();
          fetchCatalog(true);
        }}
        onOrderCancelled={() => {
          setWaitingQrOrder(null);
          loadCatalog();
          fetchCatalog(true);
        }}
      />

      <PosReceiptModal
        order={receiptOrder}
        onClose={() => setReceiptOrder(null)}
      />
    </div>
  );
};
