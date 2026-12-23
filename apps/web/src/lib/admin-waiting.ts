import { useQuery } from '@tanstack/react-query';
import { api, unwrap, type Schemas } from '@/lib/api/client';
import { isAdmin, useSession } from '@/lib/auth';

/** Invalidate after a decision so the menu badges drop at once. */
export const ADMIN_WAITING = ['admin-waiting'];

const one = { params: { query: { page: 0, size: 1 } } };

/** How much waits for a moderator, for the menu badges; polled like the notification bell. */
export function useAdminWaiting() {
  const admin = isAdmin(useSession());
  const reviews = useQuery({
    queryKey: [...ADMIN_WAITING, 'reviews'],
    enabled: admin,
    refetchInterval: 30_000,
    queryFn: async () => {
      const [cases, edits] = await Promise.all([
        api.GET('/api/v1/admin/review/cases', one),
        api.GET('/api/v1/admin/review/edits', one),
      ]);
      return unwrap<Schemas['ReviewQueuePageResponse']>(cases).totalElements!
        + unwrap<Schemas['CaseEditPageResponse']>(edits).totalElements!;
    },
  });
  const verifications = useQuery({
    queryKey: [...ADMIN_WAITING, 'verifications'],
    enabled: admin,
    refetchInterval: 30_000,
    queryFn: async () => unwrap<Schemas['AdminVerificationPageResponse']>(
      await api.GET('/api/v1/admin/verification-requests', {
        params: { query: { ...one.params.query, status: 'PENDING' } },
      })).totalElements!,
  });
  return { reviews: admin ? reviews.data ?? 0 : 0, verifications: admin ? verifications.data ?? 0 : 0 };
}
