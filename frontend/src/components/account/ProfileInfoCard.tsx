import React, { useState } from 'react';
import { AlertCircle, Lock, Mail, Phone, Save, User as UserIcon } from 'lucide-react';
import { User } from '@/types/models';
import { Input } from '@/components/ui/Input';
import { Button } from '@/components/ui/Button';
import { UserAvatar } from '@/components/ui/ToastViewport';

interface ProfileInfoCardProps {
  profile: User | null;
  accountChannel: 'PHONE' | 'GOOGLE';
  initialFullName: string;
  initialDateOfBirth: string;
  initialAvatarUrl: string;
  isSaving: boolean;
  error: string | null;
  onSave: (payload: {
    fullName: string;
    dateOfBirth: string | null;
    avatarUrl: string | null;
  }) => Promise<void>;
}

export const ProfileInfoCard: React.FC<ProfileInfoCardProps> = ({
  profile,
  accountChannel,
  initialFullName,
  initialDateOfBirth,
  initialAvatarUrl,
  isSaving,
  error,
  onSave,
}) => {
  const [fullName, setFullName] = useState(initialFullName);
  const [dateOfBirth, setDateOfBirth] = useState(initialDateOfBirth);
  const [avatarUrl, setAvatarUrl] = useState(initialAvatarUrl);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    await onSave({
      fullName: fullName.trim(),
      dateOfBirth: dateOfBirth.trim() ? dateOfBirth.trim() : null,
      avatarUrl: avatarUrl.trim() ? avatarUrl.trim() : null,
    });
  };

  return (
    <form
      onSubmit={handleSubmit}
      className="rounded-3xl border border-line bg-container p-6 space-y-5 shadow-sm"
    >
      <div className="flex items-center gap-3 pb-3.5 border-b border-line">
        <UserAvatar
          avatarUrl={avatarUrl || profile?.avatarUrl}
          fullName={fullName || profile?.fullName}
          className="w-12 h-12 rounded-2xl"
          textClassName="text-section"
        />
        <div>
          <h2 className="m-0 text-subsection font-bold text-fg">
            Thông tin cá nhân
          </h2>
          <div className="text-[12px] text-fg-muted flex items-center gap-1 mt-0.5">
            <UserIcon className="w-3.5 h-3.5 text-accent-strong" />
            <span>
              {accountChannel === 'GOOGLE'
                ? 'Đăng nhập bằng tài khoản Google'
                : 'Đăng nhập bằng số điện thoại'}
            </span>
          </div>
        </div>
      </div>

      {error && (
        <div className="p-3 rounded-2xl bg-danger-tint border border-danger/30 text-danger text-caption flex items-start gap-2">
          <AlertCircle className="w-4 h-4 shrink-0 mt-0.5" />
          <span>{error}</span>
        </div>
      )}

      {/* Locked Login Identifier (Hide opposite channel completely) */}
      {accountChannel === 'PHONE' ? (
        <div className="p-3.5 rounded-2xl border border-line bg-muted/50 space-y-1">
          <div className="flex items-center justify-between text-caption">
            <span className="inline-flex items-center gap-1.5 font-semibold text-fg">
              <Phone className="w-3.5 h-3.5 text-accent-strong" />
              <span>Số điện thoại đăng nhập</span>
            </span>
            <span className="inline-flex items-center gap-1 text-[10.5px] px-2 py-0.5 rounded-md bg-container border border-line text-fg-muted font-semibold">
              <Lock className="w-3 h-3" />
              <span>Cố định</span>
            </span>
          </div>
          <div className="mono text-meta font-bold text-fg pt-0.5">
            {profile?.phoneNumber}
          </div>
        </div>
      ) : (
        <div className="p-3.5 rounded-2xl border border-line bg-muted/50 space-y-1">
          <div className="flex items-center justify-between text-caption">
            <span className="inline-flex items-center gap-1.5 font-semibold text-fg">
              <Mail className="w-3.5 h-3.5 text-accent-strong" />
              <span>Địa chỉ email Google</span>
            </span>
            <span className="inline-flex items-center gap-1 text-[10.5px] px-2 py-0.5 rounded-md bg-container border border-line text-fg-muted font-semibold">
              <Lock className="w-3 h-3" />
              <span>Cố định</span>
            </span>
          </div>
          <div className="mono text-meta font-bold text-fg pt-0.5 break-all">
            {profile?.email}
          </div>
          <div className="text-[11.5px] text-fg-subtle">
            Số điện thoại liên hệ giao hàng được quản lý riêng trong sổ địa chỉ bên cạnh.
          </div>
        </div>
      )}

      <div className="space-y-3.5">
        <Input
          label="Họ và tên"
          required
          value={fullName}
          onChange={(e) => setFullName(e.target.value)}
          placeholder="Nhập họ và tên của bạn"
        />

        <Input
          label="Ngày sinh"
          type="date"
          value={dateOfBirth}
          onChange={(e) => setDateOfBirth(e.target.value)}
        />

        <Input
          label="Đường dẫn ảnh đại diện"
          type="url"
          value={avatarUrl}
          onChange={(e) => setAvatarUrl(e.target.value)}
          placeholder="https://..."
        />
      </div>

      <Button
        type="submit"
        variant="primary"
        fullWidth
        isLoading={isSaving}
        leftIcon={<Save className="w-4 h-4" />}
      >
        Lưu thông tin cá nhân
      </Button>
    </form>
  );
};
