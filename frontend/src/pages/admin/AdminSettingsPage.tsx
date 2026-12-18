import React, { useCallback, useEffect, useState } from 'react';
import { Award, Save, Settings } from 'lucide-react';
import {
  LoyaltyTierInfo,
  promotionAndLoyaltyService,
  SystemConfigItem,
} from '@/services/promotionAndLoyaltyService';
import { getApiErrorMessage } from '@/services/apiClient';
import { useUiStore } from '@/store/useUiStore';
import { Button } from '@/components/ui/Button';
import { LoadingState } from '@/components/ui/StateViews';
import { formatCurrencyVnd } from '@/utils/formatters';

const FRIENDLY_CONFIG_LABELS: Record<string, string> = {
  ONLINE_PAYMENT_TIMEOUT_MINUTES: 'Thời hạn chờ thanh toán trực tuyến (phút)',
  CLICK_AND_COLLECT_HOLD_HOURS: 'Thời hạn giữ hàng nhận tại cửa hàng (giờ)',
  REVIEW_MAX_EDIT_COUNT: 'Số lần khách hàng được chỉnh sửa đánh giá tối đa',
  REVIEW_EDIT_WINDOW_DAYS: 'Thời hạn cho phép chỉnh sửa đánh giá (ngày)',
  RMA_EXCHANGE_WINDOW_DAYS: 'Thời hạn đổi mới / trả hàng bảo hành phần cứng (ngày)',
  LOYALTY_EARN_RATE_PERCENT: 'Tỷ lệ tích điểm thưởng cơ bản trên giá trị đơn (%)',
  LOYALTY_POINT_VALUE_VND: 'Giá trị quy đổi của 1 điểm thưởng (VNĐ)',
  LOYALTY_OTP_THRESHOLD_POINTS: 'Ngưỡng tiêu điểm bắt buộc xác thực mã OTP (điểm)',
  FREE_SHIPPING_MIN_ORDER_VND: 'Giá trị đơn hàng tối thiểu được miễn phí giao hàng (VNĐ)',
};

function cleanDescription(cfg: SystemConfigItem): string {
  if (FRIENDLY_CONFIG_LABELS[cfg.configKey]) {
    return FRIENDLY_CONFIG_LABELS[cfg.configKey];
  }
  const raw = cfg.description || 'Tham số cấu hình vận hành';
  return raw
    .replace(/\s*\([^)]*CN\s*\d+[^)]*\)/gi, '')
    .replace(/\bCN\s*\d+\b/gi, '')
    .trim();
}

export const AdminSettingsPage: React.FC = () => {
  const showToast = useUiStore((s) => s.showToast);

  const [tiers, setTiers] = useState<LoyaltyTierInfo[]>([]);
  const [configs, setConfigs] = useState<SystemConfigItem[]>([]);
  const [configEdits, setConfigEdits] = useState<Record<string, string>>({});
  const [loading, setLoading] = useState(true);

  const loadSettings = useCallback(async () => {
    setLoading(true);
    try {
      const [tierList, cfgList] = await Promise.all([
        promotionAndLoyaltyService.getAllTiersAdmin(),
        promotionAndLoyaltyService.getSystemConfigs(),
      ]);
      setTiers(tierList);
      setConfigs(cfgList);
      const map: Record<string, string> = {};
      for (const c of cfgList) {
        map[c.configKey] = c.configValue;
      }
      setConfigEdits(map);
    } catch (err) {
      showToast(getApiErrorMessage(err, 'Không thể tải cấu hình hệ thống.'), 'warning');
    } finally {
      setLoading(false);
    }
  }, [showToast]);

  useEffect(() => {
    loadSettings();
  }, [loadSettings]);

  const handleSaveConfig = async (key: string) => {
    try {
      await promotionAndLoyaltyService.updateSystemConfig(
        key,
        configEdits[key] ?? ''
      );
      showToast('Đã cập nhật tham số vận hành hệ thống.', 'success');
      await loadSettings();
    } catch (err) {
      showToast(getApiErrorMessage(err), 'warning');
    }
  };

  if (loading) {
    return <LoadingState message="Đang tải cấu hình hạng thẻ & hệ thống..." rows={3} />;
  }

  return (
    <div className="space-y-6">
      <div>
        <h2 className="m-0 text-title font-bold text-fg flex items-center gap-2">
          <Settings className="w-5 h-5 text-accent-strong" />
          <span>Cấu hình Hạng thẻ Thành viên &amp; Tham số Vận hành</span>
        </h2>
        <p className="m-0 mt-1 text-caption text-fg-muted">
          Thiết lập ngưỡng thăng hạng tự động, tỷ lệ tích điểm và các ngưỡng thời gian vận hành chuỗi cửa hàng.
        </p>
      </div>

      {/* Loyalty Tiers */}
      <div className="rounded-3xl border border-line bg-container p-5 space-y-4 shadow-sm">
        <h3 className="m-0 text-subsection font-bold text-fg flex items-center gap-2">
          <Award className="w-4 h-4 text-warning" />
          <span>Chính sách Hạng thẻ Thành viên</span>
        </h3>

        <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-4 gap-3.5">
          {tiers.map((t) => (
            <div
              key={t.id}
              className="p-4 rounded-2xl border border-line bg-muted/25 space-y-2 text-caption"
            >
              <div className="flex items-center justify-between">
                <span className="font-bold text-meta text-fg">{t.name}</span>
                <span className="mono text-[11px] px-2 py-0.5 rounded bg-container border border-line">
                  {t.code}
                </span>
              </div>
              <div>
                Mốc chi tiêu năm:{' '}
                <strong className="mono text-fg">
                  {formatCurrencyVnd(t.minAnnualSpend)}
                </strong>
              </div>
              <div>
                Tỷ lệ tích điểm:{' '}
                <strong className="mono text-success">{t.earnRatePercent}%</strong>
              </div>
              <p className="m-0 text-[11.5px] text-fg-muted">
                {t.benefitsDescription}
              </p>
            </div>
          ))}
        </div>
      </div>

      {/* System Runtime Configs */}
      <div className="rounded-3xl border border-line bg-container overflow-hidden shadow-sm">
        <div className="px-5 py-3.5 border-b border-line font-bold text-fg">
          Tham số vận hành hệ thống
        </div>
        <div className="divide-y divide-line text-caption">
          {configs.map((cfg) => (
            <div
              key={cfg.configKey}
              className="p-4 flex flex-col sm:flex-row sm:items-center justify-between gap-3"
            >
              <div className="space-y-0.5">
                <div className="font-bold text-fg">{cleanDescription(cfg)}</div>
                <div className="text-[11px] text-fg-muted">
                  Kiểu giá trị: {cfg.dataType === 'INTEGER' ? 'Số nguyên' : 'Số thực / Văn bản'}
                </div>
              </div>
              <div className="flex items-center gap-2 shrink-0">
                <input
                  type="text"
                  value={configEdits[cfg.configKey] ?? ''}
                  onChange={(e) =>
                    setConfigEdits((prev) => ({
                      ...prev,
                      [cfg.configKey]: e.target.value,
                    }))
                  }
                  className="w-40 h-9 px-3 rounded-xl border border-line bg-muted/40 mono font-bold text-fg outline-none"
                />
                <Button
                  size="sm"
                  variant="secondary"
                  leftIcon={<Save className="w-3.5 h-3.5" />}
                  onClick={() => handleSaveConfig(cfg.configKey)}
                >
                  Lưu
                </Button>
              </div>
            </div>
          ))}
        </div>
      </div>
    </div>
  );
};
