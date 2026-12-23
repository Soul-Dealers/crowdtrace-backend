import { useQueryClient } from '@tanstack/react-query';
import { useRouter } from 'next/navigation';
import { api } from '@/lib/api/client';
import { clearSession } from '@/lib/auth';

export function useLogout() {
  const router = useRouter();
  const qc = useQueryClient();
  return async function logout() {
    await api.POST('/api/v1/auth/logout').catch(() => undefined);
    clearSession();
    qc.clear(); // don't leak the previous account's cached data to the next login
    router.push('/');
  };
}
