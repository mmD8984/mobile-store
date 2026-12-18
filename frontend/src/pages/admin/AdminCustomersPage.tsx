import React, { useCallback, useEffect, useState } from 'react';
import {
  Award,
  Eye,
  Lock,
  Save,
  Search,
  ShieldCheck,
  Smartphone,
  Unlock,
  Users,
} from 'lucide-react';
import {
  Customer360Detail,
  Customer360Summary,
  enterpriseOpsService,
} from '@/services/enterpriseOpsService';
import { getApiErrorMessage } from '@/services/apiClient';
import { useUiStore } from '@/store/useUiStore';
import { Button } from '@/components/ui/Button';
import { Modal } from '@/components/ui/Modal';
import { OrderStatusBadge } from '@/components/ui/Badge';
import { LoadingState } from '@/components/ui/StateViews';
import { formatCurrencyVnd, formatDateTimeVi } from '@/utils/formatters';

export const AdminCustomersPage: React.FC = () => {
  const showToast = useUiStore((s) => s.showToast);

  const [customers, setCustomers] = useState<Customer360Summary[]>([]);
  const [keyword, setKeyword] = useState('');
  const [tierFilter, setTierFilter] = useState('ALL');
  const [statusFilter, setStatusFilter] = useState('ALL');
  const [loading, setLoading] = useState(true);

  const [detail, setDetail] = useState<Customer360Detail | null>(null);
  const [tagsInput, setTagsInput] = useState('');
  const [notesInput, setNotesInput] = useState('');
  const [savingNotes, setSavingNotes] = useState(false);

  const loadCustomers = useCallback(async () => {
    setLoading(true);
    try {
      const list = await enterpriseOpsService.listCustomers360({
        keyword,
        tierCode: tierFilter,
        status: statusFilter,
      });
      setCustomers(list);
    } catch (err) {
      showToast(getApiErrorMessage(err, 'Không thể tải hồ sơ khách hàng.'), 'warning');
    } finally {
      setLoading(false);
    }
  }, [keyword, tierFilter, statusFilter, showToast]);

  useEffect(() => {
    loadCustomers();
  }, [loadCustomers]);

  const openCustomer360 = async (userId: number) => {
    try {
      const full = await enterpriseOpsService.getCustomer360Detail(userId);
      setDetail(full);
      setTagsInput(full.profile.customerTags || '');
      setNotesInput(full.profile.internalCareNotes || '');
    } catch (err) {
      showToast(getApiErrorMessage(err), 'warning');
    }
  };

  const handleSaveCareNotes = async () => {
    if (!detail) return;
    setSavingNotes(true);
    try {
      const updated = await enterpriseOpsService.updateCustomerCareNotes(
        detail.profile.userId,
        {
          customerTags: tagsInput.trim(),
          internalCareNotes: notesInput.trim(),
        }
      );
      setDetail(updated);
      showToast('Đã lưu ghi chú chăm sóc khách hàng nội bộ.', 'success');
      loadCustomers();
    } catch (err) {
      showToast(getApiErrorMessage(err), 'warning');
    } finally {
      setSavingNotes(false);
    }
  };

  const handleToggleLock = async () => {
    if (!detail) return;
    const nextStatus = detail.profile.status === 'ACTIVE' ? 'LOCKED' : 'ACTIVE';
    const reason =
      nextStatus === 'LOCKED'
        ? window.prompt('Lý do tạm khóa tài khoản khách hàng:', 'Tỷ lệ hoàn/bom hàng cao bất thường')
        : 'Mở khóa tài khoản khách hàng';
    if (nextStatus === 'LOCKED' && !reason) return;

    try {
      const updated = await enterpriseOpsService.updateCustomerStatus(
        detail.profile.userId,
        nextStatus,
        reason || undefined
      );
      setDetail(updated);
      showToast(
        nextStatus === 'LOCKED'
          ? 'Đã khóa tài khoản khách hàng và thu hồi phiên đăng nhập.'
          : 'Đã mở khóa tài khoản khách hàng.',
        'info'
      );
      loadCustomers();
    } catch (err) {
      showToast(getApiErrorMessage(err), 'warning');
    }
  };

  return (
    <div className="space-y-5">
      <div>
        <h2 className="m-0 text-title font-bold text-fg flex items-center gap-2">
          <Users className="w-5 h-5 text-accent-strong" />
          <span>Hồ sơ Khách hàng 360 Độ &amp; Lịch sử Thiết bị</span>
        </h2>
        <p className="m-0 mt-1 text-caption text-fg-muted">
          Tra cứu toàn diện chi tiêu tích lũy, hạng thẻ thành viên, tỷ lệ hủy đơn và danh sách IMEI thiết bị đã sở hữu.
        </p>
      </div>

      {/* Filters */}
      <div className="rounded-3xl border border-line bg-container p-4 flex flex-wrap items-center justify-between gap-3 text-caption shadow-sm">
        <div className="relative flex-1 min-w-[240px]">
          <Search className="w-4 h-4 text-fg-subtle absolute left-3 top-1/2 -translate-y-1/2" />
          <input
            type="text"
            value={keyword}
            onChange={(e) => setKeyword(e.target.value)}
            placeholder="Tìm họ tên, số điện thoại hoặc email..."
            className="w-full h-9 pl-9 pr-3 rounded-xl border border-line bg-muted/40 text-fg outline-none"
          />
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <select
            value={tierFilter}
            onChange={(e) => setTierFilter(e.target.value)}
            className="h-9 px-3 rounded-xl border border-line bg-muted/40 font-semibold text-fg"
          >
            <option value="ALL">Mọi hạng thẻ</option>
            <option value="MEMBER">Thành viên Mới</option>
            <option value="SILVER">Hạng Bạc</option>
            <option value="GOLD">Hạng Vàng</option>
            <option value="DIAMOND">Hạng Kim Cương</option>
          </select>

          <select
            value={statusFilter}
            onChange={(e) => setStatusFilter(e.target.value)}
            className="h-9 px-3 rounded-xl border border-line bg-muted/40 font-semibold text-fg"
          >
            <option value="ALL">Mọi trạng thái</option>
            <option value="ACTIVE">Đang hoạt động</option>
            <option value="LOCKED">Đang bị khóa</option>
          </select>
        </div>
      </div>

      {loading ? (
        <LoadingState message="Đang tải danh sách khách hàng..." rows={3} />
      ) : (
        <div className="rounded-3xl border border-line bg-container overflow-hidden shadow-sm">
          <div className="overflow-x-auto">
            <table className="w-full text-left border-collapse text-caption">
              <thead>
                <tr className="bg-muted/50 border-b border-line text-fg-muted">
                  <th className="p-3.5 font-bold">Khách hàng</th>
                  <th className="p-3.5 font-bold">Định danh xác thực</th>
                  <th className="p-3.5 font-bold">Hạng thẻ &amp; Điểm</th>
                  <th className="p-3.5 font-bold text-right">Tổng chi tiêu</th>
                  <th className="p-3.5 font-bold text-center">Hoàn tất / Hủy</th>
                  <th className="p-3.5 font-bold text-center">Thiết bị IMEI</th>
                  <th className="p-3.5 font-bold">Trạng thái</th>
                  <th className="p-3.5 font-bold text-right">Hồ sơ 360</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-line">
                {customers.length === 0 ? (
                  <tr>
                    <td colSpan={8} className="p-8 text-center text-fg-muted">
                      Không tìm thấy khách hàng phù hợp.
                    </td>
                  </tr>
                ) : (
                  customers.map((c) => (
                    <tr key={c.userId} className="hover:bg-muted/20">
                      <td className="p-3.5 font-bold text-fg">{c.fullName}</td>
                      <td className="p-3.5 mono text-fg-muted">
                        {c.phoneNumber || c.email || '—'}
                      </td>
                      <td className="p-3.5">
                        <span className="px-2 py-0.5 rounded bg-warning-tint text-warning font-bold text-[11px]">
                          {c.loyaltyTierName || 'Thành viên'}
                        </span>
                        <span className="ml-2 mono font-semibold text-fg">
                          {c.loyaltyPoints} đ
                        </span>
                      </td>
                      <td className="p-3.5 text-right mono font-bold text-danger">
                        {formatCurrencyVnd(c.lifetimeSpend)}
                      </td>
                      <td className="p-3.5 text-center mono">
                        <span className="text-success font-bold">
                          {c.completedOrdersCount}
                        </span>{' '}
                        / <span className="text-danger">{c.cancelledOrdersCount}</span> (
                        {Number(c.cancelRatePercent || 0).toFixed(0)}%)
                      </td>
                      <td className="p-3.5 text-center mono font-bold">
                        {c.ownedDevicesCount} máy
                      </td>
                      <td className="p-3.5">
                        <span
                          className={`px-2 py-0.5 rounded text-[11px] font-bold ${
                            c.status === 'ACTIVE'
                              ? 'bg-success-tint text-success'
                              : 'bg-danger-tint text-danger'
                          }`}
                        >
                          {c.status === 'ACTIVE' ? 'Hoạt động' : 'Đã khóa'}
                        </span>
                      </td>
                      <td className="p-3.5 text-right">
                        <button
                          type="button"
                          onClick={() => openCustomer360(c.userId)}
                          className="inline-flex items-center gap-1 h-8 px-3 rounded-xl bg-primary text-on-primary text-[11.5px] font-semibold cursor-pointer"
                        >
                          <Eye className="w-3.5 h-3.5" />
                          <span>Xem 360°</span>
                        </button>
                      </td>
                    </tr>
                  ))
                )}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {/* Modal Hồ sơ 360 Độ */}
      <Modal
        isOpen={Boolean(detail)}
        onClose={() => setDetail(null)}
        title={detail ? `Hồ sơ Khách hàng 360° — ${detail.profile.fullName}` : ''}
        subtitle={
          detail
            ? `Tham gia từ ${formatDateTimeVi(detail.profile.memberSince)} • Định danh gốc được khóa bảo mật`
            : ''
        }
        size="xl"
      >
        {detail && (
          <div className="space-y-5 text-caption">
            {/* Read-only Identity + Lock Button */}
            <div className="grid grid-cols-1 md:grid-cols-3 gap-3">
              <div className="p-3.5 rounded-2xl border border-line bg-muted/30 space-y-1">
                <div className="text-[11px] font-bold uppercase text-fg-subtle">
                  Thông tin định danh gốc (Chỉ đọc)
                </div>
                <div className="mono font-bold text-fg">
                  SĐT: {detail.profile.phoneNumber || 'Chưa liên kết'}
                </div>
                <div className="mono text-fg-muted">
                  Email: {detail.profile.email || 'Chưa liên kết'}
                </div>
              </div>

              <div className="p-3.5 rounded-2xl border border-line bg-muted/30 space-y-1">
                <div className="text-[11px] font-bold uppercase text-fg-subtle flex items-center gap-1">
                  <Award className="w-3.5 h-3.5 text-warning" />
                  <span>Hạng thẻ &amp; Chi tiêu</span>
                </div>
                <div className="font-bold text-fg">
                  {detail.profile.loyaltyTierName} • {detail.profile.loyaltyPoints} điểm
                </div>
                <div className="mono text-danger font-bold">
                  Tổng chi: {formatCurrencyVnd(detail.profile.lifetimeSpend)}
                </div>
              </div>

              <div className="p-3.5 rounded-2xl border border-line bg-muted/30 flex flex-col justify-between gap-2">
                <div className="text-[11px] font-bold uppercase text-fg-subtle">
                  Kiểm soát rủi ro tài khoản
                </div>
                <Button
                  size="sm"
                  variant={detail.profile.status === 'ACTIVE' ? 'danger' : 'primary'}
                  leftIcon={
                    detail.profile.status === 'ACTIVE' ? (
                      <Lock className="w-3.5 h-3.5" />
                    ) : (
                      <Unlock className="w-3.5 h-3.5" />
                    )
                  }
                  onClick={handleToggleLock}
                >
                  {detail.profile.status === 'ACTIVE'
                    ? 'Khóa tài khoản vi phạm'
                    : 'Mở khóa tài khoản'}
                </Button>
              </div>
            </div>

            {/* Internal Care Notes & Tags */}
            <div className="p-4 rounded-2xl border border-line bg-muted/20 space-y-3">
              <div className="font-bold text-fg">Ghi chú chăm sóc nội bộ &amp; Nhãn phân loại</div>
              <div className="grid grid-cols-1 sm:grid-cols-12 gap-3">
                <input
                  type="text"
                  value={tagsInput}
                  onChange={(e) => setTagsInput(e.target.value)}
                  placeholder="Nhãn: Khách VIP, Ưa chuộng iPhone..."
                  className="sm:col-span-4 h-9 px-3 rounded-xl border border-line bg-container text-fg"
                />
                <input
                  type="text"
                  value={notesInput}
                  onChange={(e) => setNotesInput(e.target.value)}
                  placeholder="Ghi chú hỗ trợ sau bán hàng..."
                  className="sm:col-span-6 h-9 px-3 rounded-xl border border-line bg-container text-fg"
                />
                <div className="sm:col-span-2">
                  <Button
                    size="sm"
                    variant="primary"
                    fullWidth
                    isLoading={savingNotes}
                    leftIcon={<Save className="w-3.5 h-3.5" />}
                    onClick={handleSaveCareNotes}
                  >
                    Lưu
                  </Button>
                </div>
              </div>
            </div>

            {/* Owned IMEI Devices */}
            <div className="rounded-2xl border border-line overflow-hidden">
              <div className="px-4 py-2.5 bg-muted/60 border-b border-line font-bold text-fg flex items-center gap-1.5">
                <Smartphone className="w-4 h-4 text-accent-strong" />
                <span>Thiết bị IMEI đã mua &amp; Thời hạn bảo hành ({detail.devices.length})</span>
              </div>
              {detail.devices.length === 0 ? (
                <div className="p-4 text-center text-fg-muted">
                  Khách hàng chưa sở hữu thiết bị gắn mã IMEI nào.
                </div>
              ) : (
                <div className="divide-y divide-line max-h-52 overflow-y-auto">
                  {detail.devices.map((dv) => (
                    <div
                      key={dv.serialId}
                      className="p-3 flex flex-wrap items-center justify-between gap-2"
                    >
                      <div>
                        <div className="font-bold text-fg">
                          {dv.productName} — {dv.skuName}
                        </div>
                        <div className="mono text-[11.5px] text-accent-strong flex items-center gap-1">
                          <ShieldCheck className="w-3.5 h-3.5" />
                          <span>IMEI: {dv.serialNumber}</span>
                          {dv.replacedByImei && (
                            <span className="text-warning">
                              (Đã đổi sang {dv.replacedByImei})
                            </span>
                          )}
                        </div>
                      </div>
                      <div className="text-right">
                        <span className="px-2 py-0.5 rounded bg-muted border border-line font-semibold text-[11px]">
                          {dv.warrantyStatus} ({dv.remainingWarrantyDays} ngày)
                        </span>
                        <div className="text-[11px] text-fg-muted mt-0.5">
                          {dv.soldStoreName}
                        </div>
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </div>

            {/* Recent Orders */}
            <div className="rounded-2xl border border-line overflow-hidden">
              <div className="px-4 py-2.5 bg-muted/60 border-b border-line font-bold text-fg">
                Lịch sử đơn hàng ({detail.orders.length})
              </div>
              <div className="divide-y divide-line max-h-56 overflow-y-auto">
                {detail.orders.map((ord) => (
                  <div
                    key={ord.id}
                    className="p-3 flex flex-wrap items-center justify-between gap-2"
                  >
                    <div>
                      <span className="mono font-bold text-fg">{ord.orderCode}</span> •{' '}
                      <span className="text-fg-muted">{ord.storeName}</span> •{' '}
                      <span className="mono text-[11px] text-fg-subtle">
                        {formatDateTimeVi(ord.createdAt)}
                      </span>
                    </div>
                    <div className="flex items-center gap-2">
                      <OrderStatusBadge status={ord.orderStatus} />
                      <strong className="mono text-danger">
                        {formatCurrencyVnd(ord.totalAmount)}
                      </strong>
                    </div>
                  </div>
                ))}
              </div>
            </div>
          </div>
        )}
      </Modal>
    </div>
  );
};
