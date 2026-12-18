import React, { useEffect, useMemo, useState } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import {
  AlertCircle,
  ArrowRight,
  Award,
  Building2,
  CheckCircle2,
  Clock,
  CreditCard,
  FileText,
  KeyRound,
  QrCode,
  Search,
  ShieldCheck,
  ShoppingBag,
  Store,
  Ticket,
  Truck,
} from 'lucide-react';
import { OrderChannel, PaymentMethod } from '@/types/enums';
import { useCartStore } from '@/store/useCartStore';
import { useLocationStore } from '@/store/useLocationStore';
import { useAuthStore } from '@/store/useAuthStore';
import { useUiStore } from '@/store/useUiStore';
import { useCatalogStore } from '@/store/useCatalogStore';
import { orderService } from '@/services/orderService';
import { profileService } from '@/services/profileService';
import { geocodingService } from '@/services/geocodingService';
import {
  LoyaltySummary,
  promotionAndLoyaltyService,
  VoucherItem,
  VoucherPreviewResult,
} from '@/services/promotionAndLoyaltyService';
import { CarrierQuote, enterpriseOpsService } from '@/services/enterpriseOpsService';
import { getApiErrorMessage } from '@/services/apiClient';
import { FulfillmentEvaluation, Order, UserAddress } from '@/types/models';
import { CartItemList } from '@/components/cart/CartItemList';
import { BranchFulfillmentCard } from '@/components/cart/BranchFulfillmentCard';
import { ShippingAddressSelector } from '@/components/cart/ShippingAddressSelector';
import { VietQrModal } from '@/components/cart/VietQrModal';
import { EmptyState } from '@/components/ui/StateViews';
import { Button } from '@/components/ui/Button';
import { formatCurrencyVnd, formatDistanceKm } from '@/utils/formatters';

export const CartAndCheckoutPage: React.FC = () => {
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const {
    items,
    orderChannel: storeChannel,
    selectedStoreId,
    fetchCart,
    updateQuantity,
    toggleSelectItem,
    toggleSelectAll,
    selectOnlySkuSubset,
    removeItem,
    removeBatch,
    setOrderChannel,
    setSelectedStoreId,
    getSubtotal,
  } = useCartStore();

  const {
    latitude: browserLat,
    longitude: browserLng,
    isLocating,
    detectBrowserGps,
  } = useLocationStore();
  const { user } = useAuthStore();
  const showToast = useUiStore((s) => s.showToast);
  const { stores: catalogStores, fetchCatalog } = useCatalogStore();

  // Kênh nhận hàng: DELIVERY (Giao tận nơi) hoặc CLICK_AND_COLLECT (Nhận tại cửa hàng 24h)
  const [channel, setChannel] = useState<OrderChannel>(() => {
    const urlCh = searchParams.get('channel');
    if (urlCh === 'CLICK_AND_COLLECT' || urlCh === 'DELIVERY') return urlCh;
    return storeChannel === 'CLICK_AND_COLLECT' ? 'CLICK_AND_COLLECT' : 'DELIVERY';
  });

  const [pickupStoreId, setPickupStoreId] = useState<number | null>(() => {
    const fromUrl = Number(searchParams.get('pickupStoreId') || '');
    return fromUrl > 0 ? fromUrl : selectedStoreId;
  });
  const [expectedPickupHours, setExpectedPickupHours] = useState<number>(4);

  const [savedAddresses, setSavedAddresses] = useState<UserAddress[]>([]);
  const [addressMode, setAddressMode] = useState<'SAVED' | 'NEW'>('NEW');
  const [selectedAddressId, setSelectedAddressId] = useState<number | undefined>();

  const [recipientName, setRecipientName] = useState(user?.fullName || '');
  const [recipientPhone, setRecipientPhone] = useState(user?.phoneNumber || '');
  const [province, setProvince] = useState('TP. Hồ Chí Minh');
  const [district, setDistrict] = useState('TP. Thủ Đức');
  const [ward, setWard] = useState('Phường Linh Trung');
  const [streetAddress, setStreetAddress] = useState('');
  const [customLat, setCustomLat] = useState<number>(browserLat);
  const [customLng, setCustomLng] = useState<number>(browserLng);
  const [saveToAddressBook, setSaveToAddressBook] = useState<boolean>(true);
  const [orderNote, setOrderNote] = useState('');
  const [geocodingBusy, setGeocodingBusy] = useState(false);

  // Đơn vị vận chuyển 3PL (CN 41) & Xác nhận tách đơn đa kho (CN 24)
  const [carrierCode, setCarrierCode] = useState<'GHN' | 'GHTK'>('GHN');
  const [carrierQuotes, setCarrierQuotes] = useState<CarrierQuote[]>([]);
  const [allowSplitOrder, setAllowSplitOrder] = useState<boolean>(false);

  // Thanh toán (CN 13)
  const [paymentMethod, setPaymentMethod] = useState<PaymentMethod>('VIETQR');
  const [evaluation, setEvaluation] = useState<FulfillmentEvaluation | null>(null);
  const [isEvaluating, setIsEvaluating] = useState(false);

  // Voucher (CN 40)
  const [availableVouchers, setAvailableVouchers] = useState<VoucherItem[]>([]);
  const [voucherInput, setVoucherInput] = useState('');
  const [appliedVoucher, setAppliedVoucher] = useState<VoucherPreviewResult | null>(null);
  const [voucherBusy, setVoucherBusy] = useState(false);

  // Điểm thưởng VIP Loyalty & Xác thực OTP >= 50 điểm (CN 43)
  const [loyaltySummary, setLoyaltySummary] = useState<LoyaltySummary | null>(null);
  const [pointsToRedeem, setPointsToRedeem] = useState<number>(0);
  const [loyaltyOtpCode, setLoyaltyOtpCode] = useState<string>('');
  const [otpSentInfo, setOtpSentInfo] = useState<{
    maskedDestination: string;
    devOtpCode?: string;
  } | null>(null);
  const [sendingOtp, setSendingOtp] = useState(false);

  // Hóa đơn điện tử VAT cho công ty (CN 42)
  const [requiresVatInvoice, setRequiresVatInvoice] = useState<boolean>(false);
  const [buyerTaxCode, setBuyerTaxCode] = useState('');
  const [buyerCompanyName, setBuyerCompanyName] = useState('');
  const [buyerAddress, setBuyerAddress] = useState('');
  const [receiverEmail, setReceiverEmail] = useState(user?.email || '');
  const [lookingUpTax, setLookingUpTax] = useState(false);

  const [formError, setFormError] = useState<string | null>(null);
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [createdVietQrOrder, setCreatedVietQrOrder] = useState<Order | null>(null);

  useEffect(() => {
    fetchCart();
    if (catalogStores.length === 0) {
      fetchCatalog();
    }
    profileService
      .getAddresses()
      .then((list) => {
        setSavedAddresses(list);
        if (list.length > 0) {
          const def = list.find((a) => a.isDefault) || list[0];
          setSelectedAddressId(def.id);
          setAddressMode('SAVED');
        } else {
          setAddressMode('NEW');
        }
      })
      .catch(() => undefined);

    promotionAndLoyaltyService
      .getAvailableVouchers()
      .then(setAvailableVouchers)
      .catch(() => setAvailableVouchers([]));

    promotionAndLoyaltyService
      .getMyLoyalty()
      .then(setLoyaltySummary)
      .catch(() => setLoyaltySummary(null));
  }, [fetchCart, catalogStores.length, fetchCatalog]);

  useEffect(() => {
    setCustomLat(browserLat);
    setCustomLng(browserLng);
  }, [browserLat, browserLng]);

  useEffect(() => {
    if (user?.fullName && !recipientName) setRecipientName(user.fullName);
    if (user?.phoneNumber && !recipientPhone) setRecipientPhone(user.phoneNumber);
    if (user?.email && !receiverEmail) setReceiverEmail(user.email);
  }, [user, recipientName, recipientPhone, receiverEmail]);

  const selectedItems = useMemo(() => items.filter((i) => i.selected), [items]);
  const allSelected = items.length > 0 && items.every((i) => Boolean(i.selected));
  const hasFlashSaleSelected = useMemo(
    () => selectedItems.some((i) => Boolean(i.isFlashSaleApplied)),
    [selectedItems]
  );

  useEffect(() => {
    if (selectedItems.length === 0) {
      setEvaluation(null);
      return;
    }

    let cancelled = false;
    setIsEvaluating(true);

    const payload =
      channel === 'DELIVERY' && addressMode === 'SAVED' && selectedAddressId
        ? {
            addressId: selectedAddressId,
            carrierCode,
            items: selectedItems.map((i) => ({
              skuId: i.skuId,
              quantity: i.quantity,
              crossSellComboId: i.crossSellComboId ?? null,
            })),
          }
        : {
            latitude: customLat,
            longitude: customLng,
            carrierCode,
            items: selectedItems.map((i) => ({
              skuId: i.skuId,
              quantity: i.quantity,
              crossSellComboId: i.crossSellComboId ?? null,
            })),
          };

    orderService
      .evaluateFulfillment(payload)
      .then((res) => {
        if (cancelled) return;
        setEvaluation(res);
        if (res.recommendedStore) {
          const currentMatch = res.storeEvaluations.find(
            (st) => st.storeId === selectedStoreId && st.canFulfillAllItems
          );
          if (!currentMatch) {
            setSelectedStoreId(res.recommendedStore.storeId);
          }
          if (!pickupStoreId) {
            setPickupStoreId(res.recommendedStore.storeId);
          }
        }
      })
      .catch(() => undefined)
      .finally(() => {
        if (!cancelled) setIsEvaluating(false);
      });

    return () => {
      cancelled = true;
    };
  }, [
    selectedItems,
    channel,
    addressMode,
    selectedAddressId,
    customLat,
    customLng,
    carrierCode,
    selectedStoreId,
    pickupStoreId,
    setSelectedStoreId,
  ]);

  const subtotal = getSubtotal();

  // Tự động kiểm tra lại voucher nếu tạm tính thay đổi
  useEffect(() => {
    if (!appliedVoucher) return;
    if (subtotal <= 0 || subtotal < appliedVoucher.minOrderAmount) {
      setAppliedVoucher(null);
      return;
    }
    promotionAndLoyaltyService
      .previewVoucher(appliedVoucher.code, subtotal)
      .then(setAppliedVoucher)
      .catch(() => setAppliedVoucher(null));
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [subtotal]);

  const chosenStoreMatch = useMemo(() => {
    if (!evaluation) return null;
    return (
      evaluation.storeEvaluations.find(
        (s) => s.storeId === selectedStoreId && s.canFulfillAllItems
      ) ||
      evaluation.recommendedStore ||
      null
    );
  }, [evaluation, selectedStoreId]);

  // Lấy báo giá vận chuyển GHN / GHTK thực tế từ Backend (CN 41)
  useEffect(() => {
    if (channel !== 'DELIVERY' || selectedItems.length === 0) {
      setCarrierQuotes([]);
      return;
    }
    const dist = chosenStoreMatch?.distanceKm ?? 4;
    enterpriseOpsService
      .calculateShippingQuotes({
        distanceKm: dist,
        totalWeightGrams: Math.max(300, selectedItems.reduce((s, i) => s + 250 * i.quantity, 0)),
        subtotalAmount: subtotal,
      })
      .then(setCarrierQuotes)
      .catch(() => setCarrierQuotes([]));
  }, [channel, selectedItems, chosenStoreMatch?.distanceKm, subtotal]);

  const totalListPrice = useMemo(
    () =>
      selectedItems.reduce(
        (sum, i) =>
          sum +
          (i.listPrice > i.unitPrice ? i.listPrice : i.unitPrice) * i.quantity,
        0
      ),
    [selectedItems]
  );
  const totalSavings = Math.max(0, totalListPrice - subtotal);

  const estimatedShippingFee = useMemo(() => {
    if (selectedItems.length === 0 || channel === 'CLICK_AND_COLLECT') return 0;
    if (evaluation?.requiresSplitCartByStore && allowSplitOrder) {
      if (evaluation.totalEstimatedShippingFee !== undefined) {
        return evaluation.totalEstimatedShippingFee;
      }
      return evaluation.splitCartSuggestions.reduce(
        (s, g) => s + (g.estimatedShippingFee ?? 0),
        0
      );
    }
    const quote = carrierQuotes.find((q) => q.carrierCode === carrierCode);
    if (quote) return quote.shippingFee;
    if (subtotal >= 2000000) return 0;
    const dist = chosenStoreMatch?.distanceKm ?? 3;
    return dist <= 5 ? 25000 : 35000;
  }, [
    selectedItems.length,
    channel,
    evaluation,
    allowSplitOrder,
    carrierQuotes,
    carrierCode,
    subtotal,
    chosenStoreMatch,
  ]);

  const voucherDiscount = appliedVoucher?.appliedDiscountAmount ?? 0;
  const pointValueVnd = loyaltySummary?.pointValueVnd ?? 1000;
  const otpThreshold = loyaltySummary?.otpThresholdPoints ?? 50;
  const maxRedeemablePoints = useMemo(() => {
    const balance = loyaltySummary?.currentPoints ?? 0;
    const capByAmount = Math.floor(
      Math.max(0, subtotal - voucherDiscount) / pointValueVnd
    );
    return Math.max(0, Math.min(balance, capByAmount));
  }, [loyaltySummary?.currentPoints, subtotal, voucherDiscount, pointValueVnd]);

  const safePointsToRedeem = Math.max(0, Math.min(pointsToRedeem, maxRedeemablePoints));
  const loyaltyDiscount = safePointsToRedeem * pointValueVnd;
  const requiresOtpForPoints = safePointsToRedeem >= otpThreshold;

  const totalAmount = Math.max(
    0,
    subtotal + estimatedShippingFee - voucherDiscount - loyaltyDiscount
  );

  // Danh sách showroom khả dụng cho Click & Collect (CN 25)
  const clickCollectStores = useMemo(() => {
    if (!evaluation) return [];
    return evaluation.storeEvaluations.filter((st) => st.canFulfillAllItems);
  }, [evaluation]);

  const handleApplyVoucher = async (codeToApply?: string) => {
    const code = (codeToApply ?? voucherInput).trim();
    if (!code) {
      showToast('Vui lòng nhập hoặc chọn mã ưu đãi.', 'warning');
      return;
    }
    setVoucherBusy(true);
    try {
      const res = await promotionAndLoyaltyService.previewVoucher(code, subtotal);
      setAppliedVoucher(res);
      setVoucherInput(res.code);
      showToast(
        `Đã áp dụng mã ${res.code}: Giảm ${formatCurrencyVnd(res.appliedDiscountAmount)}!`,
        'success'
      );
    } catch (err) {
      showToast(getApiErrorMessage(err, 'Mã ưu đãi chưa đủ điều kiện áp dụng.'), 'warning');
    } finally {
      setVoucherBusy(false);
    }
  };

  const handleSendLoyaltyOtp = async () => {
    if (safePointsToRedeem < 1) return;
    setSendingOtp(true);
    try {
      const res = await promotionAndLoyaltyService.sendCustomerRedeemOtp(safePointsToRedeem);
      setOtpSentInfo({
        maskedDestination: res.maskedDestination,
        devOtpCode: res.devOtpCode,
      });
      if (res.devOtpCode) {
        setLoyaltyOtpCode(res.devOtpCode);
      }
      showToast(
        `Đã gửi mã OTP 6 chữ số tới ${res.maskedDestination}.`,
        'success'
      );
    } catch (err) {
      showToast(getApiErrorMessage(err, 'Không thể gửi mã xác thực OTP.'), 'warning');
    } finally {
      setSendingOtp(false);
    }
  };

  const handleLookupTaxCode = async () => {
    if (!buyerTaxCode.trim()) {
      showToast('Vui lòng nhập mã số thuế doanh nghiệp cần tra cứu.', 'warning');
      return;
    }
    setLookingUpTax(true);
    try {
      const info = await promotionAndLoyaltyService.lookupTaxCode(buyerTaxCode.trim());
      setBuyerCompanyName(info.companyName);
      setBuyerAddress(info.address);
      showToast('Đã tự động điền tên công ty và địa chỉ đăng ký thuế.', 'success');
    } catch (err) {
      showToast(
        getApiErrorMessage(err, 'Không tìm thấy mã số thuế. Bạn có thể tự nhập thông tin công ty.'),
        'warning'
      );
    } finally {
      setLookingUpTax(false);
    }
  };

  const handleGeocodeNewAddress = async () => {
    const query = [streetAddress, ward, district, province]
      .filter((x) => x && x.trim())
      .join(', ');
    if (query.length < 5) {
      setFormError(
        'Vui lòng nhập Số nhà/Tên đường, Phường/Xã và Quận/Huyện trước khi xác định vị trí.'
      );
      return;
    }
    setGeocodingBusy(true);
    setFormError(null);
    try {
      const geo = await geocodingService.forwardGeocode(query);
      setCustomLat(Number(geo.latitude.toFixed(6)));
      setCustomLng(Number(geo.longitude.toFixed(6)));
      showToast('Đã cập nhật cửa hàng gần địa chỉ nhận hàng.', 'info');
    } catch (err) {
      setFormError(getApiErrorMessage(err));
    } finally {
      setGeocodingBusy(false);
    }
  };

  const handlePlaceOrder = async (e: React.FormEvent) => {
    e.preventDefault();
    setFormError(null);

    if (selectedItems.length === 0) {
      setFormError('Vui lòng chọn ít nhất 1 sản phẩm trong giỏ hàng để đặt mua.');
      return;
    }

    if (evaluation && !evaluation.chainHasEnoughStock) {
      setFormError(
        `Một số sản phẩm hiện không đủ hàng: ${evaluation.chainOutOfStockSkus.join(', ')}`
      );
      return;
    }

    if (channel === 'CLICK_AND_COLLECT') {
      if (!pickupStoreId || !clickCollectStores.some((s) => s.storeId === pickupStoreId)) {
        setFormError(
          'Vui lòng chọn một cửa hàng có đủ toàn bộ sản phẩm để đặt giữ nhận tại quầy.'
        );
        return;
      }
      if (recipientName.trim().length < 2) {
        setFormError('Vui lòng nhập họ tên người đến nhận hàng.');
        return;
      }
      const cleanPhone = recipientPhone.trim().replace(/\s+/g, '');
      if (!/^0[0-9]{9}$/.test(cleanPhone)) {
        setFormError('Số điện thoại người nhận phải gồm 10 chữ số bắt đầu bằng số 0.');
        return;
      }
    } else {
      if (evaluation?.requiresSplitCartByStore && !allowSplitOrder) {
        setFormError(
          'Sản phẩm đang nằm ở nhiều cửa hàng. Vui lòng tích xác nhận tách kiện hàng tự động hoặc chọn đặt riêng từng nhóm hàng.'
        );
        return;
      }

      if (addressMode === 'SAVED') {
        if (!selectedAddressId) {
          setFormError('Vui lòng chọn một địa chỉ nhận hàng.');
          return;
        }
      } else {
        if (recipientName.trim().length < 2) {
          setFormError('Vui lòng nhập họ tên người nhận (tối thiểu 2 ký tự).');
          return;
        }
        const cleanPhone = recipientPhone.trim().replace(/\s+/g, '');
        if (!/^0[0-9]{9}$/.test(cleanPhone)) {
          setFormError(
            'Số điện thoại người nhận phải gồm đúng 10 chữ số bắt đầu bằng số 0.'
          );
          return;
        }
        if (
          !streetAddress.trim() ||
          !ward.trim() ||
          !district.trim() ||
          !province.trim()
        ) {
          setFormError('Vui lòng nhập đầy đủ địa chỉ nhận hàng.');
          return;
        }
      }
    }

    if (requiresOtpForPoints && !/^[0-9]{6}$/.test(loyaltyOtpCode.trim())) {
      setFormError(
        `Đơn hàng tiêu từ ${otpThreshold} điểm thưởng trở lên yêu cầu nhập mã xác thực OTP 6 chữ số.`
      );
      return;
    }

    if (requiresVatInvoice) {
      if (
        !buyerTaxCode.trim() ||
        !buyerCompanyName.trim() ||
        !buyerAddress.trim() ||
        !receiverEmail.trim()
      ) {
        setFormError(
          'Vui lòng điền đầy đủ Mã số thuế, Tên công ty, Địa chỉ đăng ký và Email nhận Hóa đơn VAT.'
        );
        return;
      }
    }

    setIsSubmitting(true);
    try {
      const expectedPickupIso =
        channel === 'CLICK_AND_COLLECT'
          ? new Date(Date.now() + expectedPickupHours * 3600 * 1000).toISOString()
          : undefined;

      const order = await orderService.placeDeliveryOrder({
        orderChannel: channel,
        pickupStoreId: channel === 'CLICK_AND_COLLECT' ? pickupStoreId ?? undefined : undefined,
        expectedPickupAt: expectedPickupIso,
        addressId:
          channel === 'DELIVERY' && addressMode === 'SAVED'
            ? selectedAddressId
            : undefined,
        preferredStoreId:
          channel === 'DELIVERY' ? chosenStoreMatch?.storeId : undefined,
        allowSplitOrder: channel === 'DELIVERY' ? allowSplitOrder : false,
        carrierCode: channel === 'DELIVERY' ? carrierCode : undefined,
        recipientName:
          channel === 'CLICK_AND_COLLECT' || addressMode === 'NEW'
            ? recipientName.trim()
            : undefined,
        recipientPhone:
          channel === 'CLICK_AND_COLLECT' || addressMode === 'NEW'
            ? recipientPhone.trim().replace(/\s+/g, '')
            : undefined,
        province:
          channel === 'DELIVERY' && addressMode === 'NEW'
            ? province.trim()
            : undefined,
        district:
          channel === 'DELIVERY' && addressMode === 'NEW'
            ? district.trim()
            : undefined,
        ward:
          channel === 'DELIVERY' && addressMode === 'NEW' ? ward.trim() : undefined,
        streetAddress:
          channel === 'DELIVERY' && addressMode === 'NEW'
            ? streetAddress.trim()
            : undefined,
        latitude:
          channel === 'DELIVERY' && addressMode === 'NEW' ? customLat : undefined,
        longitude:
          channel === 'DELIVERY' && addressMode === 'NEW' ? customLng : undefined,
        saveToAddressBook:
          channel === 'DELIVERY' && addressMode === 'NEW'
            ? saveToAddressBook
            : false,
        paymentMethod,
        applyFlashSale: hasFlashSaleSelected,
        voucherCode: appliedVoucher?.code,
        loyaltyPointsToRedeem: safePointsToRedeem > 0 ? safePointsToRedeem : 0,
        loyaltyOtpCode: requiresOtpForPoints ? loyaltyOtpCode.trim() : undefined,
        requiresVatInvoice,
        vatInvoiceInfo: requiresVatInvoice
          ? {
              buyerTaxCode: buyerTaxCode.trim(),
              buyerCompanyName: buyerCompanyName.trim(),
              buyerAddress: buyerAddress.trim(),
              receiverEmail: receiverEmail.trim(),
            }
          : undefined,
        note: orderNote.trim() || undefined,
      });

      await fetchCart();
      fetchCatalog(true);

      if (paymentMethod === 'VIETQR' && order.paymentInfo?.vietqrImageUrl) {
        setCreatedVietQrOrder(order);
        showToast(
          `Đã tạo đơn hàng ${order.orderCode}. Vui lòng quét mã QR để thanh toán.`,
          'success'
        );
      } else {
        showToast(
          channel === 'CLICK_AND_COLLECT'
            ? `Đặt giữ hàng thành công (${order.orderCode})! Mã nhận hàng: ${
                order.pickupCode || ''
              }`
            : `Đặt hàng thành công (${order.orderCode})!`,
          'success'
        );
        navigate('/orders');
      }
    } catch (err) {
      setFormError(getApiErrorMessage(err, 'Không thể hoàn tất đặt hàng.'));
    } finally {
      setIsSubmitting(false);
    }
  };

  if (items.length === 0 && !createdVietQrOrder) {
    return (
      <EmptyState
        icon={<ShoppingBag className="w-6 h-6" />}
        title="Giỏ hàng của bạn đang trống"
        description="Hãy khám phá các dòng điện thoại và phụ kiện chính hãng để thêm vào giỏ hàng."
        action={
          <Link
            to="/"
            className="inline-flex items-center gap-2 h-10 px-5 rounded-xl bg-primary text-on-primary text-caption font-semibold no-underline shadow-button"
          >
            <span>Tiếp tục mua sắm</span>
            <ArrowRight className="w-4 h-4" />
          </Link>
        }
      />
    );
  }

  return (
    <div className="space-y-6">
      <div>
        <h1 className="m-0 text-title font-bold text-fg">
          Giỏ hàng &amp; Thanh toán
        </h1>
        <p className="m-0 mt-1 text-caption text-fg-muted">
          Chọn giao tận nơi hoặc giữ máy nhận tại cửa hàng, áp dụng ưu đãi và hoàn tất đơn hàng.
        </p>
      </div>

      <form
        onSubmit={handlePlaceOrder}
        className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start"
      >
        {/* Left Column */}
        <div className="lg:col-span-8 space-y-5">
          {items.length > 0 && (
            <CartItemList
              items={items}
              allSelected={allSelected}
              selectedCount={selectedItems.length}
              onToggleSelectAll={(checked) => toggleSelectAll(checked)}
              onRemoveSelectedBatch={async () => {
                await removeBatch(selectedItems.map((i) => i.skuId));
                showToast('Đã xóa các sản phẩm đã chọn.', 'info');
              }}
              onToggleSelectItem={(skuId, checked, cartItemId) =>
                toggleSelectItem(skuId, checked, cartItemId)
              }
              onUpdateQuantity={async (skuId, qty, cartItemId) => {
                try {
                  await updateQuantity(skuId, qty, cartItemId);
                } catch (err) {
                  showToast(getApiErrorMessage(err), 'warning');
                }
              }}
              onRemoveItem={(skuId, cartItemId) => removeItem(skuId, cartItemId)}
            />
          )}

          {/* Chọn hình thức nhận hàng: Giao tận nơi vs Nhận tại cửa hàng 24h (CN 25) */}
          <div className="rounded-3xl border border-line bg-container p-5 space-y-4 shadow-sm">
            <h3 className="m-0 text-subsection font-bold text-fg">
              Hình thức nhận sản phẩm
            </h3>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
              <button
                type="button"
                onClick={() => {
                  setChannel('DELIVERY');
                  setOrderChannel('DELIVERY');
                }}
                className={`p-4 rounded-2xl border text-left transition-all cursor-pointer flex items-start gap-3 ${
                  channel === 'DELIVERY'
                    ? 'border-fg bg-accent-tint/50 shadow-sm'
                    : 'border-line bg-muted/30 hover:bg-container'
                }`}
              >
                <Truck className="w-5 h-5 text-accent-strong shrink-0 mt-0.5" />
                <div>
                  <div className="font-bold text-meta text-fg">Giao hàng tận nơi</div>
                  <div className="text-caption text-fg-muted mt-0.5">
                    Đóng gói nguyên seal và giao nhanh từ cửa hàng gần bạn nhất
                  </div>
                </div>
              </button>

              <button
                type="button"
                onClick={() => {
                  setChannel('CLICK_AND_COLLECT');
                  setOrderChannel('CLICK_AND_COLLECT');
                }}
                className={`p-4 rounded-2xl border text-left transition-all cursor-pointer flex items-start gap-3 ${
                  channel === 'CLICK_AND_COLLECT'
                    ? 'border-fg bg-accent-tint/50 shadow-sm'
                    : 'border-line bg-muted/30 hover:bg-container'
                }`}
              >
                <Store className="w-5 h-5 text-accent-strong shrink-0 mt-0.5" />
                <div>
                  <div className="font-bold text-meta text-fg">
                    Nhận tại cửa hàng (Giữ máy 24 giờ)
                  </div>
                  <div className="text-caption text-fg-muted mt-0.5">
                    Miễn phí vận chuyển • Giữ suất máy sẵn tại quầy để bạn ghé trải nghiệm
                  </div>
                </div>
              </button>
            </div>
          </div>

          {channel === 'DELIVERY' ? (
            <>
              <ShippingAddressSelector
                savedAddresses={savedAddresses}
                addressMode={addressMode}
                onAddressModeChange={setAddressMode}
                selectedAddressId={selectedAddressId}
                onSelectAddressId={setSelectedAddressId}
                recipientName={recipientName}
                onRecipientNameChange={setRecipientName}
                recipientPhone={recipientPhone}
                onRecipientPhoneChange={setRecipientPhone}
                province={province}
                onProvinceChange={setProvince}
                district={district}
                onDistrictChange={setDistrict}
                ward={ward}
                onWardChange={setWard}
                streetAddress={streetAddress}
                onStreetAddressChange={setStreetAddress}
                saveToAddressBook={saveToAddressBook}
                onSaveToAddressBookChange={setSaveToAddressBook}
                orderNote={orderNote}
                onOrderNoteChange={setOrderNote}
                geocodingBusy={geocodingBusy}
                onGeocodeAddress={handleGeocodeNewAddress}
                isLocating={isLocating}
                onDetectBrowserGps={detectBrowserGps}
              />

              {/* Đơn vị vận chuyển 3PL (CN 41) */}
              {carrierQuotes.length > 0 && (
                <div className="rounded-3xl border border-line bg-container p-5 space-y-3 shadow-sm">
                  <h3 className="m-0 text-subsection font-bold text-fg flex items-center gap-2">
                    <Truck className="w-4 h-4 text-accent-strong" />
                    <span>Đơn vị vận chuyển</span>
                  </h3>
                  <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                    {carrierQuotes.map((q) => (
                      <button
                        key={q.carrierCode}
                        type="button"
                        onClick={() => setCarrierCode(q.carrierCode)}
                        className={`p-3.5 rounded-2xl border text-left transition-all cursor-pointer flex items-center justify-between gap-2 ${
                          carrierCode === q.carrierCode
                            ? 'border-fg bg-accent-tint/50 shadow-sm'
                            : 'border-line bg-muted/30 hover:bg-container'
                        }`}
                      >
                        <div>
                          <div className="font-bold text-caption text-fg">
                            {q.carrierName}
                          </div>
                          <div className="text-[11.5px] text-fg-muted mt-0.5">
                            {q.estimatedDeliveryText}
                          </div>
                        </div>
                        <span className="mono font-bold text-caption text-accent-strong shrink-0">
                          {q.shippingFee === 0
                            ? 'Miễn phí'
                            : formatCurrencyVnd(q.shippingFee)}
                        </span>
                      </button>
                    ))}
                  </div>
                </div>
              )}

              <BranchFulfillmentCard
                evaluation={evaluation}
                isEvaluating={isEvaluating}
                selectedStoreId={selectedStoreId}
                onSelectStore={(id) => setSelectedStoreId(id)}
                allowSplitOrder={allowSplitOrder}
                onAllowSplitOrderChange={setAllowSplitOrder}
                onSplitCartToBranch={async (skuIds, storeId, storeName) => {
                  await selectOnlySkuSubset(skuIds);
                  setSelectedStoreId(storeId);
                  setAllowSplitOrder(false);
                  setFormError(null);
                  showToast(
                    `Đã chọn các sản phẩm sẵn có tại ${storeName}. Các món còn lại vẫn lưu trong giỏ cho đơn sau.`,
                    'success'
                  );
                }}
              />
            </>
          ) : (
            /* Khu vực Nhận tại cửa hàng Click & Collect 24h (CN 25) */
            <div className="rounded-3xl border border-line bg-container p-5 space-y-4 shadow-sm">
              <div className="flex items-center justify-between gap-2">
                <h3 className="m-0 text-subsection font-bold text-fg flex items-center gap-2">
                  <Store className="w-4 h-4 text-accent-strong" />
                  <span>Chọn cửa hàng đến nhận máy</span>
                </h3>
                <span className="inline-flex items-center gap-1 px-2.5 py-1 rounded-xl bg-accent-tint text-accent-strong text-[11.5px] font-bold">
                  <Clock className="w-3.5 h-3.5" />
                  <span>Giữ hàng 24 giờ</span>
                </span>
              </div>

              {clickCollectStores.length === 0 ? (
                <div className="p-4 rounded-2xl bg-warning-tint/70 border border-warning/30 text-caption text-fg">
                  Hiện chưa có một cửa hàng đơn lẻ nào đủ đồng thời tất cả sản phẩm đã chọn để nhận 1 lần tại quầy. Vui lòng bỏ bớt sản phẩm hoặc chuyển sang <strong>Giao hàng tận nơi</strong> để hệ thống hỗ trợ điều phối từ nhiều kho.
                </div>
              ) : (
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5">
                  {clickCollectStores.map((st) => {
                    const active = pickupStoreId === st.storeId;
                    return (
                      <button
                        key={st.storeId}
                        type="button"
                        onClick={() => setPickupStoreId(st.storeId)}
                        className={`p-3.5 rounded-2xl border text-left transition-all cursor-pointer ${
                          active
                            ? 'border-fg bg-accent-tint/60 shadow-sm'
                            : 'border-line bg-muted/30 hover:bg-container'
                        }`}
                      >
                        <div className="flex items-center justify-between gap-2">
                          <span className="font-bold text-caption text-fg truncate">
                            {st.storeName}
                          </span>
                          <span className="mono text-[11px] font-bold text-accent-strong">
                            {formatDistanceKm(st.distanceKm)}
                          </span>
                        </div>
                        <div className="text-[11.5px] text-fg-muted truncate mt-0.5">
                          {st.storeAddress}
                        </div>
                        <div className="mt-1.5 inline-flex items-center gap-1 text-[11px] font-semibold text-success">
                          <CheckCircle2 className="w-3.5 h-3.5" />
                          <span>Sẵn hàng nhận ngay tại quầy</span>
                        </div>
                      </button>
                    );
                  })}
                </div>
              )}

              <div className="grid grid-cols-1 sm:grid-cols-3 gap-3 pt-2 border-t border-line">
                <div>
                  <label className="block text-[12px] font-semibold text-fg mb-1">
                    Họ tên người đến nhận *
                  </label>
                  <input
                    type="text"
                    value={recipientName}
                    onChange={(e) => setRecipientName(e.target.value)}
                    placeholder="Nguyễn Văn A"
                    className="w-full h-10 px-3 rounded-xl border border-line bg-muted/40 focus:bg-container text-caption text-fg outline-none"
                  />
                </div>
                <div>
                  <label className="block text-[12px] font-semibold text-fg mb-1">
                    Số điện thoại nhận mã *
                  </label>
                  <input
                    type="tel"
                    value={recipientPhone}
                    onChange={(e) => setRecipientPhone(e.target.value)}
                    placeholder="0901234567"
                    className="w-full h-10 px-3 rounded-xl border border-line bg-muted/40 focus:bg-container text-caption text-fg mono outline-none"
                  />
                </div>
                <div>
                  <label className="block text-[12px] font-semibold text-fg mb-1">
                    Thời gian dự kiến ghé shop
                  </label>
                  <select
                    value={expectedPickupHours}
                    onChange={(e) => setExpectedPickupHours(Number(e.target.value))}
                    className="w-full h-10 px-3 rounded-xl border border-line bg-muted/40 text-caption font-semibold text-fg outline-none cursor-pointer"
                  >
                    <option value={2}>Trong 2 giờ tới</option>
                    <option value={4}>Trong 4 giờ tới</option>
                    <option value={8}>Cuối ngày hôm nay</option>
                    <option value={20}>Ngày mai (trong vòng 24 giờ)</option>
                  </select>
                </div>
              </div>
            </div>
          )}

          {/* Xuất Hóa đơn điện tử GTGT (VAT) cho doanh nghiệp (CN 42) */}
          <div className="rounded-3xl border border-line bg-container p-5 space-y-3.5 shadow-sm">
            <label className="flex items-center justify-between gap-3 cursor-pointer select-none">
              <div className="flex items-center gap-2.5">
                <input
                  type="checkbox"
                  checked={requiresVatInvoice}
                  onChange={(e) => setRequiresVatInvoice(e.target.checked)}
                  className="w-4 h-4 rounded accent-emerald-600 cursor-pointer"
                />
                <div>
                  <div className="font-bold text-subsection text-fg flex items-center gap-1.5">
                    <FileText className="w-4 h-4 text-accent-strong" />
                    <span>Xuất hóa đơn điện tử công ty (VAT)</span>
                  </div>
                  <div className="text-[11.5px] text-fg-muted">
                    Hóa đơn điện tử hợp lệ sẽ tự động phát hành và gửi về email khi hoàn tất đơn hàng
                  </div>
                </div>
              </div>
            </label>

            {requiresVatInvoice && (
              <div className="pt-3 border-t border-line grid grid-cols-1 sm:grid-cols-12 gap-3">
                <div className="sm:col-span-5">
                  <label className="block text-[12px] font-semibold text-fg mb-1">
                    Mã số thuế doanh nghiệp *
                  </label>
                  <div className="flex gap-1.5">
                    <input
                      type="text"
                      value={buyerTaxCode}
                      onChange={(e) => setBuyerTaxCode(e.target.value)}
                      placeholder="VD: 0100109106"
                      className="flex-1 h-9 px-3 rounded-xl border border-line bg-muted/40 text-caption mono text-fg outline-none"
                    />
                    <button
                      type="button"
                      disabled={lookingUpTax}
                      onClick={handleLookupTaxCode}
                      className="h-9 px-3 rounded-xl bg-primary text-on-primary text-[12px] font-semibold inline-flex items-center gap-1 cursor-pointer shrink-0"
                    >
                      <Search className="w-3.5 h-3.5" />
                      <span>{lookingUpTax ? 'Đang tra...' : 'Tra cứu'}</span>
                    </button>
                  </div>
                </div>

                <div className="sm:col-span-7">
                  <label className="block text-[12px] font-semibold text-fg mb-1">
                    Tên đơn vị / công ty *
                  </label>
                  <div className="relative">
                    <Building2 className="w-3.5 h-3.5 text-fg-subtle absolute left-3 top-1/2 -translate-y-1/2" />
                    <input
                      type="text"
                      value={buyerCompanyName}
                      onChange={(e) => setBuyerCompanyName(e.target.value)}
                      placeholder="CÔNG TY TNHH ..."
                      className="w-full h-9 pl-8 pr-3 rounded-xl border border-line bg-muted/40 text-caption text-fg outline-none"
                    />
                  </div>
                </div>

                <div className="sm:col-span-7">
                  <label className="block text-[12px] font-semibold text-fg mb-1">
                    Địa chỉ đăng ký kinh doanh *
                  </label>
                  <input
                    type="text"
                    value={buyerAddress}
                    onChange={(e) => setBuyerAddress(e.target.value)}
                    placeholder="Số nhà, đường, phường/xã, quận/huyện, tỉnh/thành..."
                    className="w-full h-9 px-3 rounded-xl border border-line bg-muted/40 text-caption text-fg outline-none"
                  />
                </div>

                <div className="sm:col-span-5">
                  <label className="block text-[12px] font-semibold text-fg mb-1">
                    Email nhận hóa đơn điện tử *
                  </label>
                  <input
                    type="email"
                    value={receiverEmail}
                    onChange={(e) => setReceiverEmail(e.target.value)}
                    placeholder="ketoan@congty.vn"
                    className="w-full h-9 px-3 rounded-xl border border-line bg-muted/40 text-caption text-fg outline-none"
                  />
                </div>
              </div>
            )}
          </div>
        </div>

        {/* Right Column: Voucher, Loyalty, Payment & Order Summary */}
        <div className="lg:col-span-4 space-y-4 lg:sticky lg:top-24">
          {/* Voucher Khuyến mại (CN 40) */}
          <div className="rounded-3xl border border-line bg-container p-5 space-y-3 shadow-sm">
            <h3 className="m-0 text-subsection font-bold text-fg flex items-center gap-2">
              <Ticket className="w-4 h-4 text-accent-strong" />
              <span>Mã ưu đãi giảm giá</span>
            </h3>

            <div className="flex gap-2">
              <input
                type="text"
                value={voucherInput}
                onChange={(e) => setVoucherInput(e.target.value.toUpperCase())}
                placeholder="Nhập mã ưu đãi..."
                className="flex-1 h-9 px-3 rounded-xl border border-line bg-muted/40 text-caption font-bold mono uppercase text-fg outline-none"
              />
              {appliedVoucher ? (
                <button
                  type="button"
                  onClick={() => {
                    setAppliedVoucher(null);
                    setVoucherInput('');
                  }}
                  className="h-9 px-3 rounded-xl bg-danger-tint text-danger text-caption font-semibold cursor-pointer"
                >
                  Bỏ mã
                </button>
              ) : (
                <button
                  type="button"
                  disabled={voucherBusy || subtotal <= 0}
                  onClick={() => handleApplyVoucher()}
                  className="h-9 px-3.5 rounded-xl bg-primary text-on-primary text-caption font-semibold disabled:opacity-45 cursor-pointer"
                >
                  Áp dụng
                </button>
              )}
            </div>

            {availableVouchers.length > 0 && !appliedVoucher && (
              <div className="space-y-1.5 max-h-36 overflow-y-auto pr-1">
                {availableVouchers.slice(0, 4).map((v) => {
                  const eligible = subtotal >= v.minOrderAmount;
                  return (
                    <div
                      key={v.id}
                      className="p-2.5 rounded-xl border border-line bg-muted/25 flex items-center justify-between gap-2 text-[11.5px]"
                    >
                      <div className="min-w-0">
                        <div className="font-bold mono text-fg">{v.code}</div>
                        <div className="text-fg-muted truncate">
                          {v.name} (Đơn từ {formatCurrencyVnd(v.minOrderAmount)})
                        </div>
                      </div>
                      <button
                        type="button"
                        disabled={!eligible || voucherBusy}
                        onClick={() => handleApplyVoucher(v.code)}
                        className="px-2.5 py-1 rounded-lg bg-accent-tint text-accent-strong font-bold disabled:opacity-40 cursor-pointer shrink-0"
                      >
                        Dùng
                      </button>
                    </div>
                  );
                })}
              </div>
            )}
          </div>

          {/* Đổi điểm thưởng Thành viên VIP & OTP >= 50 điểm (CN 43) */}
          {loyaltySummary && loyaltySummary.currentPoints > 0 && (
            <div className="rounded-3xl border border-line bg-container p-5 space-y-3 shadow-sm">
              <div className="flex items-center justify-between gap-2">
                <h3 className="m-0 text-subsection font-bold text-fg flex items-center gap-2">
                  <Award className="w-4 h-4 text-warning" />
                  <span>Điểm thưởng thành viên</span>
                </h3>
                <span className="px-2 py-0.5 rounded-md bg-warning-tint text-warning text-[11px] font-bold">
                  {loyaltySummary.currentTier?.name || 'Thành viên'}
                </span>
              </div>

              <div className="text-caption text-fg-muted">
                Số dư hiện có:{' '}
                <strong className="mono text-fg">
                  {loyaltySummary.currentPoints} điểm
                </strong>{' '}
                (= {formatCurrencyVnd(loyaltySummary.currentPoints * pointValueVnd)})
              </div>

              <div className="flex items-center gap-2">
                <input
                  type="number"
                  min={0}
                  max={maxRedeemablePoints}
                  value={pointsToRedeem || ''}
                  onChange={(e) => {
                    const val = Math.max(0, Number(e.target.value || 0));
                    setPointsToRedeem(Math.min(val, maxRedeemablePoints));
                  }}
                  placeholder="Nhập số điểm muốn dùng"
                  className="flex-1 h-9 px-3 rounded-xl border border-line bg-muted/40 text-caption mono text-fg outline-none"
                />
                <button
                  type="button"
                  onClick={() => setPointsToRedeem(maxRedeemablePoints)}
                  className="h-9 px-2.5 rounded-xl border border-line bg-muted/60 hover:bg-hover text-[11.5px] font-semibold text-fg cursor-pointer"
                >
                  Dùng tối đa
                </button>
              </div>

              {requiresOtpForPoints && (
                <div className="p-3 rounded-2xl bg-accent-tint/45 border border-accent-strong/30 space-y-2 text-caption">
                  <div className="text-[11.5px] text-fg font-medium">
                    Tiêu từ <strong>{otpThreshold} điểm</strong> trở lên cần xác nhận mã OTP bảo vệ tài khoản:
                  </div>
                  <div className="flex gap-1.5">
                    <div className="relative flex-1">
                      <KeyRound className="w-3.5 h-3.5 text-fg-subtle absolute left-2.5 top-1/2 -translate-y-1/2" />
                      <input
                        type="text"
                        maxLength={6}
                        value={loyaltyOtpCode}
                        onChange={(e) =>
                          setLoyaltyOtpCode(e.target.value.replace(/\D/g, ''))
                        }
                        placeholder="Mã OTP 6 số"
                        className="w-full h-9 pl-8 pr-2 rounded-xl border border-line bg-container mono font-bold text-caption text-fg outline-none"
                      />
                    </div>
                    <button
                      type="button"
                      disabled={sendingOtp}
                      onClick={handleSendLoyaltyOtp}
                      className="h-9 px-3 rounded-xl bg-primary text-on-primary text-[11.5px] font-semibold cursor-pointer shrink-0"
                    >
                      {sendingOtp ? 'Đang gửi...' : 'Nhận mã OTP'}
                    </button>
                  </div>
                  {otpSentInfo && (
                    <div className="text-[11px] text-success font-medium">
                      Đã gửi tới {otpSentInfo.maskedDestination}
                      {otpSentInfo.devOtpCode
                        ? ` (Mã thử nghiệm môi trường dev: ${otpSentInfo.devOtpCode})`
                        : ''}
                    </div>
                  )}
                </div>
              )}
            </div>
          )}

          {/* Payment Methods (CN 13) */}
          <div className="rounded-3xl border border-line bg-container p-5 space-y-2.5 shadow-sm">
            <h3 className="m-0 text-subsection font-bold text-fg flex items-center gap-2">
              <CreditCard className="w-4 h-4 text-accent-strong" />
              <span>Phương thức thanh toán</span>
            </h3>

            {[
              {
                value: 'VIETQR' as PaymentMethod,
                title: 'Chuyển khoản QR ngân hàng',
                desc: 'Tạo mã VietQR tự động đúng số tiền & nội dung',
                icon: <QrCode className="w-4 h-4 text-accent-strong" />,
              },
              {
                value: 'COD' as PaymentMethod,
                title:
                  channel === 'CLICK_AND_COLLECT'
                    ? 'Thanh toán khi đến nhận tại cửa hàng'
                    : 'Thanh toán khi nhận hàng (COD)',
                desc:
                  channel === 'CLICK_AND_COLLECT'
                    ? 'Thanh toán bằng tiền mặt hoặc chuyển khoản khi đến nhận tại cửa hàng'
                    : 'Kiểm tra nguyên hộp và thanh toán cho bưu tá',
                icon: <Truck className="w-4 h-4 text-success" />,
              },
            ].map((pm) => (
              <label
                key={pm.value}
                className={`block p-3 rounded-2xl border transition-all cursor-pointer ${
                  paymentMethod === pm.value
                    ? 'border-fg bg-accent-tint/50'
                    : 'border-line bg-muted/30 hover:bg-container'
                }`}
              >
                <div className="flex items-start gap-2.5">
                  <input
                    type="radio"
                    name="paymentMethod"
                    checked={paymentMethod === pm.value}
                    onChange={() => setPaymentMethod(pm.value)}
                    className="mt-1 accent-emerald-600 cursor-pointer"
                  />
                  <div className="text-caption">
                    <div className="font-bold text-fg flex items-center gap-1.5">
                      {pm.icon}
                      <span>{pm.title}</span>
                    </div>
                    <div className="text-fg-muted text-[11.5px] mt-0.5">{pm.desc}</div>
                  </div>
                </div>
              </label>
            ))}
          </div>

          {/* Totals */}
          <div className="rounded-3xl border border-line bg-container p-5 space-y-4 shadow-sm">
            <h3 className="m-0 text-subsection font-bold text-fg">
              Tóm tắt đơn hàng
            </h3>

            <div className="space-y-2 text-caption">
              <div className="flex items-center justify-between text-fg-muted">
                <span>Tạm tính ({selectedItems.length} dòng sản phẩm)</span>
                <span className="mono font-semibold text-fg">
                  {formatCurrencyVnd(subtotal)}
                </span>
              </div>

              {totalSavings > 0 && (
                <div className="flex items-center justify-between text-success">
                  <span>Tiết kiệm giá niêm yết / mua kèm</span>
                  <span className="mono font-semibold">
                    -{formatCurrencyVnd(totalSavings)}
                  </span>
                </div>
              )}

              {voucherDiscount > 0 && (
                <div className="flex items-center justify-between text-success">
                  <span>Mã ưu đãi ({appliedVoucher?.code})</span>
                  <span className="mono font-semibold">
                    -{formatCurrencyVnd(voucherDiscount)}
                  </span>
                </div>
              )}

              {loyaltyDiscount > 0 && (
                <div className="flex items-center justify-between text-success">
                  <span>Đổi {safePointsToRedeem} điểm thành viên</span>
                  <span className="mono font-semibold">
                    -{formatCurrencyVnd(loyaltyDiscount)}
                  </span>
                </div>
              )}

              <div className="flex items-center justify-between text-fg-muted">
                <span>
                  {channel === 'CLICK_AND_COLLECT'
                    ? 'Phí nhận tại cửa hàng'
                    : 'Phí vận chuyển'}
                </span>
                <span className="mono font-semibold text-fg">
                  {estimatedShippingFee === 0
                    ? 'Miễn phí'
                    : formatCurrencyVnd(estimatedShippingFee)}
                </span>
              </div>

              <div className="pt-3 border-t border-line flex items-baseline justify-between">
                <span className="text-meta font-bold text-fg">Tổng thanh toán</span>
                <span className="text-title font-extrabold mono text-danger">
                  {formatCurrencyVnd(totalAmount)}
                </span>
              </div>
            </div>

            {formError && (
              <div className="p-3 rounded-2xl bg-danger-tint border border-danger/30 text-danger text-caption flex items-start gap-2">
                <AlertCircle className="w-4 h-4 shrink-0 mt-0.5" />
                <span>{formError}</span>
              </div>
            )}

            <Button
              type="submit"
              variant="danger"
              size="lg"
              fullWidth
              isLoading={isSubmitting}
              disabled={
                selectedItems.length === 0 ||
                (channel === 'DELIVERY' &&
                  Boolean(evaluation?.requiresSplitCartByStore) &&
                  !allowSplitOrder) ||
                (channel === 'CLICK_AND_COLLECT' && clickCollectStores.length === 0) ||
                (evaluation !== null && !evaluation.chainHasEnoughStock)
              }
            >
              {channel === 'CLICK_AND_COLLECT'
                ? 'Xác nhận giữ hàng tại shop'
                : 'Đặt hàng ngay'}
            </Button>

            <div className="flex items-center justify-center gap-1.5 text-[11.5px] text-fg-muted">
              <ShieldCheck className="w-3.5 h-3.5 text-accent-strong" />
              <span>Đã bao gồm thuế VAT • Bảo hành chính hãng</span>
            </div>
          </div>
        </div>
      </form>

      <VietQrModal
        order={createdVietQrOrder}
        onClose={() => {
          setCreatedVietQrOrder(null);
          navigate('/orders');
        }}
        onGoToOrders={() => {
          setCreatedVietQrOrder(null);
          navigate('/orders');
        }}
      />
    </div>
  );
};
