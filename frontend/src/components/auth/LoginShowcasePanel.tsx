import React from 'react';
import { ShieldCheck, Smartphone, Store, Truck } from 'lucide-react';

/**
 * Phần minh họa bên phải trang Đăng nhập (LoginPage Right Panel)
 * - Bố cục thích ứng chiều cao viewport máy tính (bao gồm laptop 1366×768) không gây cuộn dọc.
 * - Nội dung: giữ nguyên nhãn, tiêu đề, mô tả, 3 thẻ thông tin và chân trang thương mại.
 * - Giao diện & Hiệu ứng: nền lưới chấm nhỏ, 3 vòng tròn đồng tâm lan tỏa (animate-auth-ripple),
 *   1 thẻ trung tâm và 2 thẻ phụ kính mờ chuyển động lên xuống lệch nhịp (animate-auth-float).
 */
export const LoginShowcasePanel: React.FC = () => {
  return (
    <aside
      aria-label="Giới thiệu hệ thống bán lẻ MobileStore"
      className="hidden lg:flex flex-1 min-w-0 min-h-0 rounded-3xl border border-line bg-container relative overflow-hidden flex-col justify-between p-6 xl:p-7 compact-h:p-5 tall:p-11 select-none"
    >
      {/* Nền chấm nhỏ (Radial Dot Grid Background) */}
      <div
        aria-hidden="true"
        className="absolute inset-0 opacity-45 pointer-events-none"
        style={{
          backgroundImage:
            'radial-gradient(var(--erp-line-strong) 1.25px, transparent 1.25px)',
          backgroundSize: '22px 22px',
        }}
      />

      {/* Quầng sáng trang trí nhẹ phía góc tạo chiều sâu cho lớp kính mờ */}
      <div
        aria-hidden="true"
        className="absolute -top-24 -right-24 w-72 h-72 rounded-full bg-accent/15 blur-3xl pointer-events-none"
      />
      <div
        aria-hidden="true"
        className="absolute -bottom-24 -left-20 w-72 h-72 rounded-full bg-accent-strong/10 blur-3xl pointer-events-none"
      />

      {/* Hàng trên: Nhãn thương hiệu */}
      <div className="relative z-10 shrink-0 flex items-center justify-between">
        <div className="inline-flex items-center gap-2 px-3 py-1 rounded-full border border-line bg-muted/80 backdrop-blur text-caption font-semibold text-fg shadow-sm">
          <span className="w-2 h-2 rounded-full bg-accent-strong animate-pulse shrink-0" />
          <ShieldCheck className="w-3.5 h-3.5 text-accent-strong shrink-0" />
          <span>Hệ thống bán lẻ chính hãng</span>
        </div>
      </div>

      {/* Khu vực trung tâm: 3 vòng tròn đồng tâm lan tỏa + 1 thẻ trung tâm + 2 thẻ phụ bố trí chéo 3 cột không chồng lấn */}
      <div className="relative z-10 flex-1 min-h-0 my-2 compact-h:my-1.5 tall:my-4 flex items-center justify-center">
        {/* Ba vòng tròn đồng tâm lan tỏa (@keyframes auth-ripple) */}
        <div
          aria-hidden="true"
          className="pointer-events-none absolute inset-0 flex items-center justify-center"
        >
          <div className="absolute left-1/2 top-1/2 w-44 h-44 compact-h:w-36 compact-h:h-36 tall:w-56 tall:h-56 rounded-full border border-accent-strong/35 animate-auth-ripple" />
          <div
            className="absolute left-1/2 top-1/2 w-60 h-60 compact-h:w-52 compact-h:h-52 tall:w-80 tall:h-80 rounded-full border border-line animate-auth-ripple"
            style={{ animationDelay: '1.6s' }}
          />
          <div
            className="absolute left-1/2 top-1/2 w-[19.5rem] h-[19.5rem] compact-h:w-[17rem] compact-h:h-[17rem] tall:w-[26rem] tall:h-[26rem] rounded-full border border-line/60 animate-auth-ripple"
            style={{ animationDelay: '3.2s' }}
          />
        </div>

        {/* Cụm 3 thẻ thông tin: 1 thẻ trung tâm tại tâm sóng và 2 thẻ phụ lệch tầng trái - phải */}
        <div className="relative z-10 w-full max-w-[780px] mx-auto grid grid-cols-12 items-center gap-2.5 xl:gap-4">
          {/* Thẻ phụ 1 (Bên trái nhô cao - chuyển động lệch nhịp 0.8s) */}
          <div className="col-span-4 min-w-0 -translate-y-4 compact-h:-translate-y-2.5 tall:-translate-y-6">
            <div
              className="animate-auth-float rounded-2xl border border-line bg-container/95 backdrop-blur-xl p-3 xl:px-4 xl:py-3.5 compact-h:p-3 tall:px-4 tall:py-4 shadow-pop"
              style={{ animationDelay: '0.8s' }}
            >
              <div className="flex items-center gap-2">
                <div className="w-7 h-7 xl:w-8 xl:h-8 rounded-xl bg-accent-tint border border-accent-strong/30 flex items-center justify-center text-accent-strong shrink-0">
                  <Store className="w-3.5 h-3.5 xl:w-4 xl:h-4" />
                </div>
                <div className="font-bold text-[12px] xl:text-caption text-fg leading-snug">
                  Tồn kho trực tuyến
                </div>
                <span className="ml-auto w-2 h-2 rounded-full bg-success shrink-0" />
              </div>
              <p className="m-0 mt-1.5 text-[11px] xl:text-[11.5px] text-fg-muted leading-snug">
                Xem ngay số lượng sẵn có tại cửa hàng gần bạn nhất
              </p>
            </div>
          </div>

          {/* Thẻ trung tâm (Ngay tâm 3 vòng tròn đồng tâm - nhịp chính 0s) */}
          <div className="col-span-4 min-w-0">
            <div className="animate-auth-float rounded-3xl border border-line bg-container/95 backdrop-blur-xl p-4 xl:p-5 compact-h:p-3.5 tall:p-6 shadow-pop text-center">
              <div className="w-11 h-11 xl:w-12 xl:h-12 compact-h:w-10 compact-h:h-10 tall:w-14 tall:h-14 mx-auto rounded-2xl bg-accent-tint border border-accent-strong/30 flex items-center justify-center text-accent-strong">
                <Smartphone className="w-5 h-5 xl:w-6 xl:h-6 compact-h:w-5 compact-h:h-5 tall:w-7 tall:h-7" />
              </div>
              <div className="mt-2.5 compact-h:mt-2 font-bold text-[14px] xl:text-subsection text-fg">
                100% Chính hãng
              </div>
              <p className="m-0 mt-1 text-[11.5px] xl:text-caption text-fg-muted leading-snug">
                Nguyên hộp, đầy đủ hóa đơn và bảo hành tiêu chuẩn
              </p>
            </div>
          </div>

          {/* Thẻ phụ 2 (Bên phải hạ thấp - chuyển động lệch nhịp 1.9s) */}
          <div className="col-span-4 min-w-0 translate-y-4 compact-h:translate-y-2.5 tall:translate-y-6">
            <div
              className="animate-auth-float rounded-2xl border border-line bg-container/95 backdrop-blur-xl p-3 xl:px-4 xl:py-3.5 compact-h:p-3 tall:px-4 tall:py-4 shadow-pop"
              style={{ animationDelay: '1.9s' }}
            >
              <div className="flex items-center gap-2">
                <div className="w-7 h-7 xl:w-8 xl:h-8 rounded-xl bg-accent-tint border border-accent-strong/30 flex items-center justify-center text-accent-strong shrink-0">
                  <Truck className="w-3.5 h-3.5 xl:w-4 xl:h-4" />
                </div>
                <div className="font-bold text-[12px] xl:text-caption text-fg leading-snug">
                  Giao hàng tận tâm
                </div>
              </div>
              <p className="m-0 mt-1.5 text-[11px] xl:text-[11.5px] text-fg-muted leading-snug">
                Thanh toán linh hoạt tiền mặt hoặc chuyển khoản QR
              </p>
            </div>
          </div>
        </div>
      </div>

      {/* Khu vực nội dung tiêu đề, mô tả và chân trang */}
      <div className="relative z-10 shrink-0 space-y-2.5 xl:space-y-3 compact-h:space-y-2 tall:space-y-4">
        <div className="space-y-1.5 xl:space-y-2 compact-h:space-y-1">
          <h2 className="m-0 text-[24px] xl:text-[28px] compact-h:text-[22px] tall:text-display font-bold text-fg max-w-xl leading-[1.16] tracking-tight">
            Mua sắm điện thoại chính hãng,
            <br />
            giao nhanh từ cửa hàng gần bạn.
          </h2>
          <p className="m-0 text-caption xl:text-meta compact-h:text-caption text-fg-muted max-w-xl leading-relaxed compact-h:leading-snug">
            Kiểm tra tình trạng còn hàng trực tiếp tại từng chi nhánh, theo dõi
            đơn hàng minh bạch và tra cứu bảo hành điện tử theo mã IMEI bất cứ
            lúc nào.
          </p>
        </div>

        <div className="pt-2.5 xl:pt-3 compact-h:pt-2 tall:pt-3.5 border-t border-line text-[11.5px] xl:text-[12px] text-fg-subtle">
          © {new Date().getFullYear()} MobileStore • Điện thoại, Phụ kiện &amp;
          Linh kiện chính hãng
        </div>
      </div>
    </aside>
  );
};
