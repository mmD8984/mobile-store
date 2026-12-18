import React, { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { Clock, Flame, Zap } from 'lucide-react';
import {
  FlashSaleCampaign,
  promotionAndLoyaltyService,
} from '@/services/promotionAndLoyaltyService';
import { formatCurrencyVnd } from '@/utils/formatters';

function formatRemainingTime(endAtIso: string, nowMs: number): string {
  const diffSec = Math.max(0, Math.floor((new Date(endAtIso).getTime() - nowMs) / 1000));
  const hours = Math.floor(diffSec / 3600);
  const mins = Math.floor((diffSec % 3600) / 60);
  const secs = diffSec % 60;
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${pad(hours)}:${pad(mins)}:${pad(secs)}`;
}

export const FlashSaleBannerSection: React.FC = () => {
  const [campaigns, setCampaigns] = useState<FlashSaleCampaign[]>([]);
  const [nowMs, setNowMs] = useState(() => Date.now());

  useEffect(() => {
    promotionAndLoyaltyService
      .getLiveFlashSales()
      .then((list) => setCampaigns(list))
      .catch(() => setCampaigns([]));
  }, []);

  useEffect(() => {
    if (campaigns.length === 0) return;
    const timer = window.setInterval(() => setNowMs(Date.now()), 1000);
    return () => window.clearInterval(timer);
  }, [campaigns.length]);

  const activeCampaign = campaigns.find((c) => c.items && c.items.length > 0);
  if (!activeCampaign) return null;

  const countdown = formatRemainingTime(activeCampaign.endAt, nowMs);

  return (
    <section className="rounded-3xl border-2 border-danger/30 bg-gradient-to-br from-danger/10 via-container to-warning/10 p-4 sm:p-6 space-y-4 shadow-sm">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div className="flex items-center gap-2.5">
          <div className="w-10 h-10 rounded-2xl bg-danger text-white flex items-center justify-center shadow-sm">
            <Zap className="w-5 h-5 fill-current" />
          </div>
          <div>
            <div className="flex items-center gap-2 flex-wrap">
              <h2 className="m-0 text-section sm:text-title font-extrabold text-fg tracking-tight">
                {activeCampaign.name}
              </h2>
              <span className="px-2 py-0.5 rounded-full bg-danger text-white text-[11px] font-bold uppercase tracking-wider">
                Giờ vàng giá sốc
              </span>
            </div>
            <p className="m-0 text-caption text-fg-muted">
              Số lượng suất ưu đãi có hạn — tự động về giá thường khi hết suất hoặc hết giờ
            </p>
          </div>
        </div>

        <div className="inline-flex items-center gap-2 px-3.5 py-2 rounded-2xl bg-primary text-on-primary self-start sm:self-auto">
          <Clock className="w-4 h-4 text-accent" />
          <span className="text-[12px] font-medium">Kết thúc sau</span>
          <span className="mono text-[15px] font-extrabold tracking-wider text-accent">
            {countdown}
          </span>
        </div>
      </div>

      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3.5">
        {activeCampaign.items.slice(0, 8).map((item) => {
          const soldPct =
            item.quotaQuantity > 0
              ? Math.min(100, Math.round((item.soldQuantity / item.quotaQuantity) * 100))
              : 100;
          const soldOut = item.remainingQuantity <= 0;

          return (
            <Link
              key={item.id}
              to={`/products/${item.productSlug}`}
              className="group rounded-2xl border border-line bg-container hover:border-danger/50 hover:shadow-pop transition-all p-3.5 flex flex-col justify-between gap-3 no-underline"
            >
              <div className="space-y-2.5">
                <div className="relative aspect-[4/3] rounded-xl bg-muted/40 pt-8 pb-3 px-3 flex items-center justify-center overflow-hidden">
                  {item.thumbnailUrl ? (
                    <img
                      src={item.thumbnailUrl}
                      alt={item.productName}
                      loading="lazy"
                      className="max-h-full max-w-full object-contain group-hover:scale-105 transition-transform"
                    />
                  ) : (
                    <Flame className="w-8 h-8 text-danger/50" />
                  )}
                  {item.discountPercent > 0 && (
                    <span className="absolute top-2 left-2 px-2 py-0.5 rounded-lg bg-danger text-white text-[11px] font-bold">
                      -{item.discountPercent}%
                    </span>
                  )}
                  <span className="absolute top-2 right-2 px-2 py-0.5 rounded-lg bg-container/90 border border-line text-[10.5px] font-semibold text-fg">
                    Tối đa {item.maxPerCustomer} máy/khách
                  </span>
                </div>

                <div>
                  <div className="text-[11px] font-semibold text-fg-muted uppercase">
                    {item.brandName}
                  </div>
                  <div className="text-[14px] font-bold text-fg group-hover:text-link line-clamp-1">
                    {item.productName}
                  </div>
                  <div className="text-[11.5px] text-fg-muted line-clamp-1">{item.skuName}</div>
                </div>
              </div>

              <div className="space-y-2">
                <div className="flex items-baseline gap-2 flex-wrap">
                  <span className="text-[18px] font-extrabold mono text-danger">
                    {formatCurrencyVnd(item.flashSalePrice)}
                  </span>
                  <span className="text-[11.5px] mono text-fg-subtle line-through">
                    {formatCurrencyVnd(item.regularSalePrice || item.listPrice)}
                  </span>
                </div>

                <div className="space-y-1">
                  <div className="h-5 rounded-full bg-danger/15 overflow-hidden relative flex items-center justify-center">
                    <div
                      className="absolute left-0 top-0 bottom-0 bg-danger transition-all"
                      style={{ width: `${Math.max(soldPct, 12)}%` }}
                    />
                    <span className="relative z-10 text-[11px] font-bold text-fg">
                      {soldOut
                        ? 'Đã hết suất ưu đãi'
                        : `Đã bán ${item.soldQuantity}/${item.quotaQuantity} suất`}
                    </span>
                  </div>
                </div>
              </div>
            </Link>
          );
        })}
      </div>
    </section>
  );
};
