'use client';

import { useQuery, useQueryClient } from '@tanstack/react-query';
import { ArrowLeft, ImagePlus, X } from 'lucide-react';
import Link from 'next/link';
import { useParams, useRouter } from 'next/navigation';
import { useEffect, useState } from 'react';
import { CaseFields, publicDetails } from '@/components/app/case-fields';
import { FormMessage, formValues } from '@/components/app/form';
import { PrivateCasePhoto } from '@/components/app/private-case-photo';
import { RequireAuth } from '@/components/app/require-auth';
import { Panel } from '@/components/ct/panel';
import { Button, buttonVariants } from '@/components/ui/button';
import { api, unwrap, uploadCaseFile, type Schemas } from '@/lib/api/client';

const MAX_PHOTOS = 5;

type NewPhoto = { file: File; preview: string; uploadedId?: number };

function RemoveButton({ label, onClick }: { label: string; onClick: () => void }) {
  return (
    <button type="button" aria-label={label} onClick={onClick}
      className="absolute right-1.5 top-1.5 grid size-8 place-items-center rounded-full bg-black/70 text-white hover:bg-black">
      <X className="size-4" aria-hidden />
    </button>
  );
}

function EditForm({ c }: { c: Schemas['ReporterCaseResponse'] }) {
  const router = useRouter();
  const qc = useQueryClient();
  const live = c.reviewStatus === 'APPROVED';
  // A waiting edit is continued, not started over.
  const from = c.edit?.status === 'PENDING' ? c.edit : c;
  const [kept, setKept] = useState<number[]>(from.photoIds ?? []);
  const [added, setAdded] = useState<NewPhoto[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const room = MAX_PHOTOS - kept.length - added.length;

  function addPhotos(e: React.ChangeEvent<HTMLInputElement>) {
    const files = [...(e.target.files ?? [])];
    e.target.value = '';
    setError(files.length > room ? `A case can have at most ${MAX_PHOTOS} photos.` : null);
    setAdded((now) => [...now, ...files.slice(0, room).map((file) => ({ file, preview: URL.createObjectURL(file) }))]);
  }

  function dropNew(photo: NewPhoto) {
    URL.revokeObjectURL(photo.preview);
    setAdded((now) => now.filter((p) => p !== photo));
  }

  async function onSubmit(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    setError(null);
    setSaving(true);
    const details = publicDetails(formValues(e.currentTarget));
    try {
      // Remembered on the photo, so trying again after an error doesn't upload it twice.
      for (const photo of added) photo.uploadedId ??= (await uploadCaseFile(photo.file, 'PHOTO')).id!;
      const saved = unwrap<Schemas['ReporterCaseResponse']>(
        await api.PUT('/api/user/cases/{id}/details', {
          params: { path: { id: c.id! } },
          body: {
            ...details,
            expectedCaseVersion: c.version!,
            photoFileIds: [...kept, ...added.map((photo) => photo.uploadedId!)],
          },
        }),
      );
      qc.setQueryData(['reporter-case', c.id], saved);
      await qc.invalidateQueries({ queryKey: ['my-cases'] });
      router.push(`/my/cases/${c.id}`);
    } catch (err) {
      setError((err as Error).message);
      setSaving(false);
    }
  }

  return (
    <form onSubmit={onSubmit} className="grid max-w-3xl gap-5">
      {live && (
        <p className="rounded-xl border border-border bg-panel p-3.5 text-sm text-text-secondary">
          A moderator checks your changes before they go public. Until then, people see the current version.
        </p>
      )}
      <Panel title="Photos" meta={`${kept.length + added.length} of ${MAX_PHOTOS}`} bodyClassName="p-4 sm:p-5">
        <ul className="grid grid-cols-3 gap-3 sm:grid-cols-5">
          {kept.map((id, i) => (
            <li key={id} className="relative">
              <PrivateCasePhoto caseId={c.id!} photoId={id} alt={`Photo ${i + 1}`} className="aspect-square rounded-xl" />
              <RemoveButton label={`Remove photo ${i + 1}`} onClick={() => setKept(kept.filter((k) => k !== id))} />
            </li>
          ))}
          {added.map((photo, i) => (
            <li key={photo.preview} className="relative">
              <img src={photo.preview} alt={`New photo ${i + 1}`}
                className="aspect-square w-full rounded-xl object-cover ring-1 ring-white/5" />
              <RemoveButton label={`Remove new photo ${i + 1}`} onClick={() => dropNew(photo)} />
            </li>
          ))}
          {room > 0 && (
            <li>
              <label className="grid aspect-square cursor-pointer place-content-center justify-items-center gap-1.5 rounded-xl border border-dashed border-white/20 text-sm text-text-secondary focus-within:ring-2 focus-within:ring-ring hover:border-white/40 hover:text-foreground">
                <ImagePlus className="size-5" aria-hidden /> Add photo
                <input type="file" accept="image/jpeg,image/png" multiple className="sr-only" onChange={addPhotos} />
              </label>
            </li>
          )}
        </ul>
      </Panel>
      <Panel title="Details" bodyClassName="p-4 sm:p-5">
        <CaseFields defaults={from} />
      </Panel>
      <FormMessage error={error} />
      <div className="flex flex-wrap gap-3">
        <Button size="lg" disabled={saving}>
          {saving ? 'Saving…' : live ? 'Send for review' : 'Save changes'}
        </Button>
        <Link href={`/my/cases/${c.id}`} className={buttonVariants({ size: 'lg', variant: 'ghost' })}>Cancel</Link>
      </div>
    </form>
  );
}

function EditCase({ id }: { id: number }) {
  const router = useRouter();
  // Always loaded fresh and then left alone, so a background refetch never resets what is being typed.
  const query = useQuery({
    queryKey: ['reporter-case-edit', id],
    gcTime: 0,
    staleTime: Infinity,
    queryFn: async () =>
      unwrap<Schemas['ReporterCaseResponse']>(await api.GET('/api/user/cases/{id}', { params: { path: { id } } })),
  });
  const c = query.data;
  const closed = c?.reviewStatus === 'REJECTED' || c?.reviewStatus === 'TAKEN_DOWN';
  useEffect(() => {
    if (closed) router.replace(`/my/cases/${id}`);
  }, [closed, id, router]);

  if (query.isError) return <FormMessage error={(query.error as Error).message} />;
  if (!c || closed) return <div className="h-60 animate-pulse rounded-2xl bg-muted" aria-busy />;
  return <EditForm c={c} />;
}

export default function EditCasePage() {
  const { id } = useParams<{ id: string }>();
  return (
    <div className="space-y-5">
      <header>
        <Link href={`/my/cases/${id}`}
          className="mb-2 inline-flex items-center gap-1 text-sm text-text-secondary hover:text-foreground">
          <ArrowLeft className="size-4" aria-hidden /> Back to case
        </Link>
        <h1 className="text-2xl font-semibold sm:text-3xl">Edit case</h1>
      </header>
      <RequireAuth><EditCase id={Number(id)} /></RequireAuth>
    </div>
  );
}
