import { useCallback, useEffect, useRef, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { WarrantyRecord } from '@/types/models';
import { warrantyService } from '@/services/warrantyService';
import { getApiErrorMessage } from '@/services/apiClient';

export function useWarrantyLookup() {
  const [searchParams, setSearchParams] = useSearchParams();

  const [mode, setMode] = useState<'IMEI' | 'PHONE_ORDER'>('IMEI');
  const [imei, setImei] = useState(searchParams.get('imei') || '');
  const [phone, setPhone] = useState('');
  const [orderCode, setOrderCode] = useState('');

  const [results, setResults] = useState<WarrantyRecord[]>([]);
  const [hasSearched, setHasSearched] = useState(false);
  const [isLoading, setIsLoading] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  const searchByImei = useCallback(
    async (rawImei: string, syncUrl = true) => {
      const clean = rawImei.trim().replace(/\s+/g, '');
      if (!/^[0-9]{15}$/.test(clean)) {
        setErrorMessage('Mã IMEI cần gồm đúng 15 chữ số.');
        return;
      }

      setIsLoading(true);
      setErrorMessage(null);
      setHasSearched(true);
      try {
        const list = await warrantyService.lookupByImei(clean);
        setResults(list);
        if (syncUrl) {
          setSearchParams({ imei: clean }, { replace: true });
        }
      } catch (err) {
        setResults([]);
        setErrorMessage(getApiErrorMessage(err, 'Không tìm thấy thông tin bảo hành phù hợp.'));
      } finally {
        setIsLoading(false);
      }
    },
    [setSearchParams]
  );

  const searchByPhoneAndOrder = useCallback(async () => {
    const cleanPhone = phone.trim().replace(/\s+/g, '');
    const cleanOrder = orderCode.trim();
    if (!cleanPhone || !cleanOrder) {
      setErrorMessage('Vui lòng nhập đầy đủ số điện thoại mua hàng và mã đơn hàng.');
      return;
    }

    setIsLoading(true);
    setErrorMessage(null);
    setHasSearched(true);
    try {
      const list = await warrantyService.lookupByPhoneAndOrderCode(cleanPhone, cleanOrder);
      setResults(list);
    } catch (err) {
      setResults([]);
      setErrorMessage(getApiErrorMessage(err, 'Không tìm thấy thông tin bảo hành cho đơn hàng này.'));
    } finally {
      setIsLoading(false);
    }
  }, [phone, orderCode]);

  const initialUrlImeiRef = useRef(searchParams.get('imei'));
  const didInitSearchRef = useRef(false);

  useEffect(() => {
    if (didInitSearchRef.current) return;
    didInitSearchRef.current = true;
    const urlImei = initialUrlImeiRef.current;
    if (urlImei && /^[0-9]{15}$/.test(urlImei.trim())) {
      setMode('IMEI');
      setImei(urlImei.trim());
      searchByImei(urlImei.trim(), false);
    }
  }, [searchByImei]);

  return {
    mode,
    setMode,
    imei,
    setImei,
    phone,
    setPhone,
    orderCode,
    setOrderCode,
    results,
    hasSearched,
    isLoading,
    errorMessage,
    setErrorMessage,
    searchByImei,
    searchByPhoneAndOrder,
  };
}
