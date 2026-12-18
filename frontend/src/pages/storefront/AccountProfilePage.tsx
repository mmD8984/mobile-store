import React, { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import {
  Award,
  Edit3,
  MessageSquare,
  Star,
  Trash2,
  UserCheck,
} from 'lucide-react';
import { profileService, UpsertAddressPayload } from '@/services/profileService';
import {
  LoyaltySummary,
  promotionAndLoyaltyService,
} from '@/services/promotionAndLoyaltyService';
import { ReviewItem, reviewService } from '@/services/reviewService';
import { getApiErrorMessage } from '@/services/apiClient';
import { useAuthStore } from '@/store/useAuthStore';
import { useUiStore } from '@/store/useUiStore';
import { User, UserAddress } from '@/types/models';
import { ProfileInfoCard } from '@/components/account/ProfileInfoCard';
import { AddressBookCard } from '@/components/account/AddressBookCard';
import { AddressFormModal } from '@/components/account/AddressFormModal';
import { LoadingState } from '@/components/ui/StateViews';
import { formatCurrencyVnd, formatDateTimeVi } from '@/utils/formatters';

const DEFAULT_ADDR: UpsertAddressPayload = {
  label: 'Nhà riêng',
  recipientName: '',
  recipientPhone: '',
  province: 'TP. Hồ Chí Minh',
  district: 'TP. Thủ Đức',
  ward: 'Phường Linh Trung',
  streetAddress: '',
  latitude: 10.8712,
  longitude: 106.7918,
  isDefault: false,
};

type AccountTab = 'PROFILE' | 'LOYALTY' | 'REVIEWS';

export const AccountProfilePage: React.FC = () => {
  const { user, updateUserLocal } = useAuthStore();
  const showToast = useUiStore((s) => s.showToast);

  const [activeTab, setActiveTab] = useState<AccountTab>('PROFILE');
  const [profile, setProfile] = useState<User | null>(null);
  const [addresses, setAddresses] = useState<UserAddress[]>([]);
  const [loyalty, setLoyalty] = useState<LoyaltySummary | null>(null);
  const [myReviews, setMyReviews] = useState<ReviewItem[]>([]);
  const [isLoading, setIsLoading] = useState(true);

  const [profileSaving, setProfileSaving] = useState(false);
  const [profileError, setProfileError] = useState<string | null>(null);

  const [modalOpen, setModalOpen] = useState(false);
  const [editingAddressId, setEditingAddressId] = useState<number | null>(null);
  const [addrInitialValues, setAddrInitialValues] =
    useState<UpsertAddressPayload>(DEFAULT_ADDR);
  const [addrSaving, setAddrSaving] = useState(false);
  const [addrError, setAddrError] = useState<string | null>(null);

  // Chỉnh sửa đánh giá của tôi (CN 33)
  const [editingReviewId, setEditingReviewId] = useState<number | null>(null);
  const [editRating, setEditRating] = useState<number>(5);
  const [editContent, setEditContent] = useState<string>('');

  const loadAll = async () => {
    setIsLoading(true);
    try {
      const [bundle, loyaltyRes, reviewsRes] = await Promise.all([
        profileService.getMyProfile(),
        promotionAndLoyaltyService.getMyLoyalty().catch(() => null),
        reviewService.getMyReviews().catch(() => []),
      ]);
      setProfile(bundle.profile);
      setAddresses(bundle.addresses || []);
      setLoyalty(loyaltyRes);
      setMyReviews(reviewsRes);
    } catch (err) {
      showToast(
        getApiErrorMessage(err, 'Không thể tải thông tin tài khoản.'),
        'warning'
      );
    } finally {
      setIsLoading(false);
    }
  };

  useEffect(() => {
    loadAll();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const accountChannel: 'PHONE' | 'GOOGLE' =
    profile?.accountType ||
    user?.accountType ||
    (profile?.email && !profile?.phoneNumber ? 'GOOGLE' : 'PHONE');

  const handleSaveProfile = async (payload: {
    fullName: string;
    dateOfBirth: string | null;
    avatarUrl: string | null;
  }) => {
    setProfileError(null);
    if (payload.fullName.length < 2) {
      setProfileError('Họ và tên cần có ít nhất 2 ký tự.');
      return;
    }

    setProfileSaving(true);
    try {
      const updated = await profileService.updateMyProfile(payload);
      setProfile(updated);
      updateUserLocal(updated);
      showToast('Đã cập nhật thông tin tài khoản.', 'success');
    } catch (err) {
      setProfileError(getApiErrorMessage(err, 'Không thể lưu thông tin.'));
    } finally {
      setProfileSaving(false);
    }
  };

  const handleOpenAdd = () => {
    setEditingAddressId(null);
    setAddrError(null);
    setAddrInitialValues({
      ...DEFAULT_ADDR,
      recipientName: profile?.fullName || user?.fullName || '',
      recipientPhone: profile?.phoneNumber || '',
      isDefault: addresses.length === 0,
    });
    setModalOpen(true);
  };

  const handleOpenEdit = (addr: UserAddress) => {
    setEditingAddressId(addr.id);
    setAddrError(null);
    setAddrInitialValues({
      label: addr.label || 'Nhà riêng',
      recipientName: addr.recipientName,
      recipientPhone: addr.recipientPhone,
      province: addr.province,
      district: addr.district,
      ward: addr.ward,
      streetAddress: addr.streetAddress,
      latitude: addr.latitude ?? 10.8712,
      longitude: addr.longitude ?? 106.7918,
      isDefault: addr.isDefault,
    });
    setModalOpen(true);
  };

  const handleSubmitAddress = async (values: UpsertAddressPayload) => {
    setAddrError(null);
    const cleanPhone = values.recipientPhone.trim().replace(/\s+/g, '');
    if (!/^0[0-9]{9}$/.test(cleanPhone)) {
      setAddrError(
        'Số điện thoại người nhận phải gồm đúng 10 chữ số bắt đầu bằng số 0.'
      );
      return;
    }
    if (
      values.recipientName.trim().length < 2 ||
      !values.streetAddress.trim() ||
      !values.ward.trim() ||
      !values.district.trim() ||
      !values.province.trim()
    ) {
      setAddrError('Vui lòng điền đầy đủ thông tin người nhận và địa chỉ.');
      return;
    }

    setAddrSaving(true);
    try {
      const cleanPayload: UpsertAddressPayload = {
        ...values,
        recipientName: values.recipientName.trim(),
        recipientPhone: cleanPhone,
        province: values.province.trim(),
        district: values.district.trim(),
        ward: values.ward.trim(),
        streetAddress: values.streetAddress.trim(),
      };

      if (editingAddressId) {
        await profileService.updateAddress(editingAddressId, cleanPayload);
        showToast('Đã cập nhật địa chỉ nhận hàng.', 'success');
      } else {
        await profileService.addAddress(cleanPayload);
        showToast('Đã thêm địa chỉ nhận hàng mới.', 'success');
      }
      setModalOpen(false);
      const fresh = await profileService.getAddresses();
      setAddresses(fresh);
    } catch (err) {
      setAddrError(getApiErrorMessage(err, 'Không thể lưu địa chỉ nhận hàng.'));
    } finally {
      setAddrSaving(false);
    }
  };

  const handleSaveReviewEdit = async (reviewId: number, media: any[]) => {
    if (editContent.trim().length < 10) {
      showToast('Nội dung đánh giá cần tối thiểu 10 ký tự.', 'warning');
      return;
    }
    try {
      await reviewService.updateMyReview(reviewId, {
        rating: editRating,
        content: editContent.trim(),
        media,
      });
      showToast('Đã cập nhật đánh giá sản phẩm.', 'success');
      setEditingReviewId(null);
      setMyReviews(await reviewService.getMyReviews());
    } catch (err) {
      showToast(getApiErrorMessage(err, 'Không thể chỉnh sửa đánh giá.'), 'warning');
    }
  };

  const handleDeleteReview = async (reviewId: number) => {
    if (!window.confirm('Bạn có chắc chắn muốn xóa đánh giá này?')) return;
    try {
      await reviewService.deleteMyReview(reviewId);
      showToast('Đã xóa đánh giá sản phẩm.', 'info');
      setMyReviews(await reviewService.getMyReviews());
    } catch (err) {
      showToast(getApiErrorMessage(err, 'Không thể xóa đánh giá.'), 'warning');
    }
  };

  if (isLoading) {
    return <LoadingState message="Đang tải thông tin tài khoản..." rows={2} />;
  }

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <h1 className="m-0 text-title font-bold text-fg">
            Trung tâm Tài khoản Thành viên
          </h1>
          <p className="m-0 mt-1 text-caption text-fg-muted">
            Quản lý thông tin cá nhân, sổ địa chỉ, hạng thẻ thành viên và đánh giá sản phẩm.
          </p>
        </div>

        <div className="inline-flex items-center gap-1 p-1 rounded-2xl border border-line bg-container self-start">
          {[
            {
              id: 'PROFILE' as AccountTab,
              label: 'Hồ sơ & Địa chỉ',
              icon: <UserCheck className="w-3.5 h-3.5" />,
            },
            {
              id: 'LOYALTY' as AccountTab,
              label: 'Hạng thẻ & Điểm thưởng',
              icon: <Award className="w-3.5 h-3.5" />,
            },
            {
              id: 'REVIEWS' as AccountTab,
              label: `Đánh giá của tôi (${myReviews.length})`,
              icon: <MessageSquare className="w-3.5 h-3.5" />,
            },
          ].map((tab) => (
            <button
              key={tab.id}
              type="button"
              onClick={() => setActiveTab(tab.id)}
              className={`h-9 px-3 rounded-xl text-caption font-semibold inline-flex items-center gap-1.5 transition-colors cursor-pointer ${
                activeTab === tab.id
                  ? 'bg-primary text-on-primary shadow-sm'
                  : 'text-fg-muted hover:text-fg'
              }`}
            >
              {tab.icon}
              <span>{tab.label}</span>
            </button>
          ))}
        </div>
      </div>

      {activeTab === 'PROFILE' && (
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
          <div className="lg:col-span-5">
            <ProfileInfoCard
              profile={profile}
              accountChannel={accountChannel}
              initialFullName={profile?.fullName || ''}
              initialDateOfBirth={profile?.dateOfBirth || ''}
              initialAvatarUrl={profile?.avatarUrl || ''}
              isSaving={profileSaving}
              error={profileError}
              onSave={handleSaveProfile}
            />
          </div>

          <div className="lg:col-span-7">
            <AddressBookCard
              addresses={addresses}
              onAdd={handleOpenAdd}
              onEdit={handleOpenEdit}
              onSetDefault={async (addressId) => {
                try {
                  await profileService.setDefaultAddress(addressId);
                  setAddresses(await profileService.getAddresses());
                  showToast('Đã đặt làm địa chỉ mặc định.', 'success');
                } catch (err) {
                  showToast(getApiErrorMessage(err), 'warning');
                }
              }}
              onDelete={async (addressId) => {
                try {
                  await profileService.deleteAddress(addressId);
                  setAddresses(await profileService.getAddresses());
                  showToast('Đã xóa địa chỉ nhận hàng.', 'info');
                } catch (err) {
                  showToast(getApiErrorMessage(err), 'warning');
                }
              }}
            />
          </div>
        </div>
      )}

      {activeTab === 'LOYALTY' && loyalty && (
        <div className="space-y-5">
          {/* VIP Card */}
          <div className="rounded-3xl bg-gradient-to-br from-primary via-primary to-zinc-800 text-on-primary p-6 shadow-pop grid grid-cols-1 md:grid-cols-12 gap-5 items-center">
            <div className="md:col-span-7 space-y-2">
              <div className="inline-flex items-center gap-1.5 px-3 py-1 rounded-full bg-white/15 text-accent text-caption font-bold">
                <Award className="w-4 h-4" />
                <span>{loyalty.currentTier?.name || 'Thành viên Mới'}</span>
              </div>
              <div className="text-display font-extrabold mono">
                {loyalty.currentPoints} điểm
              </div>
              <div className="text-caption opacity-85">
                Giá trị quy đổi tương đương:{' '}
                <strong className="mono text-accent">
                  {formatCurrencyVnd(loyalty.currentPoints * loyalty.pointValueVnd)}
                </strong>{' '}
                (1 điểm = {formatCurrencyVnd(loyalty.pointValueVnd)})
              </div>
            </div>

            <div className="md:col-span-5 rounded-2xl bg-white/10 p-4 space-y-2 text-caption">
              <div className="flex justify-between">
                <span className="opacity-80">Chi tiêu tích lũy trong năm</span>
                <strong className="mono">{formatCurrencyVnd(loyalty.annualSpend)}</strong>
              </div>
              <div className="flex justify-between">
                <span className="opacity-80">Tổng chi tiêu toàn thời gian</span>
                <strong className="mono">{formatCurrencyVnd(loyalty.lifetimeSpend)}</strong>
              </div>
              {loyalty.nextTier ? (
                <div className="pt-2 border-t border-white/15 text-accent font-semibold">
                  Cần mua thêm {formatCurrencyVnd(loyalty.amountToNextTier)} để thăng hạng{' '}
                  {loyalty.nextTier.name}
                </div>
              ) : (
                <div className="pt-2 border-t border-white/15 text-accent font-semibold">
                  Bạn đang ở hạng thẻ cao nhất toàn hệ thống!
                </div>
              )}
            </div>
          </div>

          {/* All Tiers Benefits */}
          <div className="rounded-3xl border border-line bg-container p-5 space-y-3">
            <h2 className="m-0 text-subsection font-bold text-fg">
              Quyền lợi các hạng thẻ thành viên
            </h2>
            <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3">
              {loyalty.allTiers.map((t) => {
                const isCurrent = loyalty.currentTier?.id === t.id;
                return (
                  <div
                    key={t.id}
                    className={`p-4 rounded-2xl border space-y-1.5 text-caption ${
                      isCurrent
                        ? 'border-accent-strong bg-accent-tint/40'
                        : 'border-line bg-muted/25'
                    }`}
                  >
                    <div className="flex items-center justify-between">
                      <span className="font-bold text-meta text-fg">{t.name}</span>
                      {isCurrent && (
                        <span className="px-2 py-0.5 rounded bg-accent text-on-accent text-[10px] font-bold">
                          Hạng hiện tại
                        </span>
                      )}
                    </div>
                    <div className="mono text-fg-muted">
                      Mốc chi tiêu: {formatCurrencyVnd(t.minAnnualSpend)}
                    </div>
                    <div className="text-success font-semibold">
                      Tích điểm {t.earnRatePercent}% giá trị đơn
                    </div>
                    {t.benefitsDescription && (
                      <p className="m-0 text-[11.5px] text-fg-muted">
                        {t.benefitsDescription}
                      </p>
                    )}
                  </div>
                );
              })}
            </div>
          </div>

          {/* Point Transactions History */}
          <div className="rounded-3xl border border-line bg-container overflow-hidden">
            <div className="px-5 py-3.5 border-b border-line font-bold text-fg">
              Lịch sử biến động điểm thưởng
            </div>
            {loyalty.recentTransactions.length === 0 ? (
              <div className="p-6 text-center text-caption text-fg-muted">
                Chưa có giao dịch cộng hoặc sử dụng điểm thưởng nào.
              </div>
            ) : (
              <div className="divide-y divide-line">
                {loyalty.recentTransactions.map((tx) => (
                  <div
                    key={tx.id}
                    className="px-5 py-3.5 flex items-center justify-between gap-3 text-caption"
                  >
                    <div className="space-y-0.5">
                      <div className="font-semibold text-fg">
                        {tx.note || tx.transactionType}
                      </div>
                      <div className="text-[11.5px] text-fg-subtle mono">
                        {formatDateTimeVi(tx.createdAt)}
                      </div>
                    </div>
                    <div className="text-right">
                      <div
                        className={`mono font-extrabold text-meta ${
                          tx.pointsDelta >= 0 ? 'text-success' : 'text-danger'
                        }`}
                      >
                        {tx.pointsDelta >= 0 ? `+${tx.pointsDelta}` : tx.pointsDelta} điểm
                      </div>
                      <div className="text-[11px] text-fg-muted mono">
                        Số dư sau GD: {tx.pointsBalanceAfter} điểm
                      </div>
                    </div>
                  </div>
                ))}
              </div>
            )}
          </div>
        </div>
      )}

      {activeTab === 'REVIEWS' && (
        <div className="rounded-3xl border border-line bg-container p-5 space-y-4">
          <div className="flex items-center justify-between">
            <h2 className="m-0 text-subsection font-bold text-fg">
              Đánh giá sản phẩm đã gửi ({myReviews.length})
            </h2>
            <span className="text-[11.5px] text-fg-muted">
              Hỗ trợ chỉnh sửa tối đa 1 lần trong vòng 7 ngày kể từ lúc đăng
            </span>
          </div>

          {myReviews.length === 0 ? (
            <div className="py-8 text-center text-caption text-fg-muted">
              Bạn chưa gửi đánh giá sản phẩm nào. Khi đơn hàng hoàn tất, bạn có thể chia sẻ cảm nhận ngay trên trang sản phẩm!
            </div>
          ) : (
            <div className="space-y-3">
              {myReviews.map((rev) => {
                const isEditing = editingReviewId === rev.id;
                return (
                  <div
                    key={rev.id}
                    className="p-4 rounded-2xl border border-line bg-muted/25 space-y-2 text-caption"
                  >
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <div>
                        <Link
                          to={`/products/${rev.productSlug}`}
                          className="font-bold text-meta text-fg hover:text-link no-underline"
                        >
                          {rev.productName}
                        </Link>
                        <div className="text-[11.5px] text-fg-muted">
                          Phiên bản: {rev.skuName} • Đăng lúc{' '}
                          {formatDateTimeVi(rev.createdAt)}
                        </div>
                      </div>
                      <div className="flex items-center gap-1">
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
                        <div className="flex justify-end gap-2">
                          <button
                            type="button"
                            onClick={() => setEditingReviewId(null)}
                            className="h-8 px-3 rounded-lg border border-line bg-container font-semibold cursor-pointer"
                          >
                            Hủy
                          </button>
                          <button
                            type="button"
                            onClick={() =>
                              handleSaveReviewEdit(rev.id, rev.media || [])
                            }
                            className="h-8 px-3 rounded-lg bg-primary text-on-primary font-semibold cursor-pointer"
                          >
                            Lưu chỉnh sửa
                          </button>
                        </div>
                      </div>
                    ) : (
                      <>
                        <p className="m-0 text-fg">{rev.content}</p>
                        <div className="flex flex-wrap items-center justify-between gap-2 pt-1 text-[11.5px]">
                          <span className="text-fg-subtle">
                            {rev.isEdited
                              ? 'Đã sử dụng lượt chỉnh sửa'
                              : rev.canOwnerEdit && rev.editDeadlineAt
                              ? `Còn quyền sửa đến ${formatDateTimeVi(rev.editDeadlineAt)}`
                              : 'Hết thời hạn chỉnh sửa'}
                          </span>
                          <div className="flex items-center gap-3">
                            {rev.canOwnerEdit && (
                              <button
                                type="button"
                                onClick={() => {
                                  setEditingReviewId(rev.id);
                                  setEditRating(rev.rating);
                                  setEditContent(rev.content);
                                }}
                                className="inline-flex items-center gap-1 text-accent-strong font-semibold hover:underline cursor-pointer"
                              >
                                <Edit3 className="w-3.5 h-3.5" />
                                <span>Sửa</span>
                              </button>
                            )}
                            <button
                              type="button"
                              onClick={() => handleDeleteReview(rev.id)}
                              className="inline-flex items-center gap-1 text-danger font-semibold hover:underline cursor-pointer"
                            >
                              <Trash2 className="w-3.5 h-3.5" />
                              <span>Xóa</span>
                            </button>
                          </div>
                        </div>
                      </>
                    )}
                  </div>
                );
              })}
            </div>
          )}
        </div>
      )}

      <AddressFormModal
        isOpen={modalOpen}
        isEditing={Boolean(editingAddressId)}
        initialValues={addrInitialValues}
        isSaving={addrSaving}
        error={addrError}
        onClose={() => setModalOpen(false)}
        onSubmit={handleSubmitAddress}
      />
    </div>
  );
};
