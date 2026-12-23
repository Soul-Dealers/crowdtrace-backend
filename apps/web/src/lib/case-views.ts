import { useQueryClient } from '@tanstack/react-query';
import { useEffect } from 'react';
import { api, type Schemas } from '@/lib/api/client';

/** Counts one view of an open case per browser per day, so refreshing or opening more tabs does not add more. */
export function useRecordView(caseId: string, ready: boolean) {
  const qc = useQueryClient();
  useEffect(() => {
    if (!ready) return;
    const key = `viewed-case-${caseId}`;
    const today = new Date().toISOString().slice(0, 10);
    try {
      if (localStorage.getItem(key) === today) return;
      // Set before sending, so a second tab opened meanwhile does not count too.
      localStorage.setItem(key, today);
    } catch {
      return; // Storage is blocked, so repeat views could not be told apart.
    }
    const retryNextTime = () => localStorage.removeItem(key);
    api.POST('/api/public/cases/{caseId}/views', { params: { path: { caseId: Number(caseId) } } }).then(({ response }) => {
      if (!response.ok) return retryNextTime();
      qc.setQueryData<Schemas['PublicCaseResponse']>(['public-case', caseId],
        (c) => (c?.viewCount == null ? c : { ...c, viewCount: c.viewCount + 1 }));
    }, retryNextTime);
  }, [caseId, ready, qc]);
}
