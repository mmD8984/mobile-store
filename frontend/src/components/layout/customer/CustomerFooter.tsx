import React from 'react';
import { Link } from 'react-router-dom';
import { PhoneCall, ShieldCheck, Smartphone, Truck, MapPin } from 'lucide-react';

export const CustomerFooter: React.FC = () => {
  return (
    <footer className="border-t border-line bg-container mt-14 pb-20 md:pb-0">
      {/* Trust commitments */}
      <div className="border-b border-line bg-muted/30">
        <div className="max-w-7xl mx-auto px-4 sm:px-6 py-6 grid grid-cols-1 sm:grid-cols-3 gap-4">
          <div className="flex items-center gap-3">
            <div className="w-10 h-10 rounded-2xl bg-accent-tint text-accent-strong flex items-center justify-center shrink-0">
              <ShieldCheck className="w-5 h-5" />
            </div>
            <div>
              <div className="text-caption font-bold text-fg">
                Hàng chính hãng nguyên seal
              </div>
              <div className="text-[12px] text-fg-muted">
                Bảo hành điện tử minh bạch theo mã IMEI
              </div>
            </div>
          </div>

          <div className="flex items-center gap-3">
            <div className="w-10 h-10 rounded-2xl bg-info-tint text-info flex items-center justify-center shrink-0">
              <Truck className="w-5 h-5" />
            </div>
            <div>
              <div className="text-caption font-bold text-fg">
                Giao nhanh từ cửa hàng gần nhất
              </div>
              <div className="text-[12px] text-fg-muted">
                Kiểm tra máy và thanh toán thuận tiện khi nhận hàng
              </div>
            </div>
          </div>

          <div className="flex items-center gap-3">
            <div className="w-10 h-10 rounded-2xl bg-warning-tint text-warning flex items-center justify-center shrink-0">
              <PhoneCall className="w-5 h-5" />
            </div>
            <div>
              <div className="text-caption font-bold text-fg">
                Tổng đài tư vấn miễn phí 1800 6868
              </div>
              <div className="text-[12px] text-fg-muted">
                Phục vụ từ 08:00 đến 22:00 tất cả các ngày trong tuần
              </div>
            </div>
          </div>
        </div>
      </div>

      {/* Main footer links */}
      <div className="max-w-7xl mx-auto px-4 sm:px-6 py-10 grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-8 text-caption">
        <div className="space-y-3">
          <div className="inline-flex items-center gap-2.5">
            <div className="w-9 h-9 rounded-xl bg-primary text-on-primary flex items-center justify-center">
              <Smartphone className="w-4 h-4 text-accent" />
            </div>
            <span className="text-section font-extrabold text-fg">
              MobileStore
            </span>
          </div>
          <p className="m-0 text-fg-muted leading-relaxed">
            Hệ thống bán lẻ điện thoại di động, phụ kiện và linh kiện chính hãng
            với mạng lưới cửa hàng phục vụ tận tâm.
          </p>
          <div className="inline-flex items-center gap-1.5 text-fg-muted">
            <MapPin className="w-4 h-4 text-accent-strong shrink-0" />
            <span>TP. Hồ Chí Minh • Hà Nội</span>
          </div>
        </div>

        <div className="space-y-2.5">
          <h4 className="m-0 text-meta font-bold text-fg">Danh mục sản phẩm</h4>
          <ul className="list-none p-0 m-0 space-y-2">
            <li>
              <Link to="/?type=PHONE" className="text-fg-muted hover:text-fg no-underline">
                Điện thoại thông minh
              </Link>
            </li>
            <li>
              <Link to="/?type=ACCESSORY" className="text-fg-muted hover:text-fg no-underline">
                Phụ kiện âm thanh & sạc cáp
              </Link>
            </li>
            <li>
              <Link to="/?type=COMPONENT" className="text-fg-muted hover:text-fg no-underline">
                Linh kiện thay thế chính hãng
              </Link>
            </li>
            <li>
              <Link to="/stores" className="text-fg-muted hover:text-fg no-underline">
                Hệ thống cửa hàng
              </Link>
            </li>
          </ul>
        </div>

        <div className="space-y-2.5">
          <h4 className="m-0 text-meta font-bold text-fg">Dịch vụ khách hàng</h4>
          <ul className="list-none p-0 m-0 space-y-2">
            <li>
              <Link to="/warranty" className="text-fg-muted hover:text-fg no-underline">
                Tra cứu thời hạn bảo hành
              </Link>
            </li>
            <li>
              <Link to="/orders" className="text-fg-muted hover:text-fg no-underline">
                Theo dõi đơn đặt hàng
              </Link>
            </li>
            <li>
              <Link to="/account" className="text-fg-muted hover:text-fg no-underline">
                Quản lý sổ địa chỉ nhận hàng
              </Link>
            </li>
          </ul>
        </div>

        <div className="space-y-2.5">
          <h4 className="m-0 text-meta font-bold text-fg">Liên hệ hỗ trợ</h4>
          <div className="space-y-1.5 text-fg-muted">
            <div>
              Mua hàng: <strong className="text-fg">1800 6868</strong>
            </div>
            <div>
              Bảo hành & kỹ thuật: <strong className="text-fg">1800 6869</strong>
            </div>
            <div>Email: cskh@mobilestore.vn</div>
            <div>Giờ mở cửa cửa hàng: 08:00 – 21:30</div>
          </div>
        </div>
      </div>

      <div className="border-t border-line py-4 text-center text-[12px] text-fg-subtle">
        © {new Date().getFullYear()} MobileStore. Hệ thống bán lẻ thiết bị di động chính hãng.
      </div>
    </footer>
  );
};
