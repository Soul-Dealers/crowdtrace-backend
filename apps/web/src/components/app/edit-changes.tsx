import { PrivateCasePhoto } from '@/components/app/private-case-photo';
import type { Schemas } from '@/lib/api/client';
import { editChanges, photoChanges, type EditableCase } from '@/lib/case-edits';

/** What an edit would change on the public page: old and new values, then photos. */
export function EditChanges({ caseId, current, currentPhotos, edit, as }: {
  caseId: number;
  current: EditableCase;
  currentPhotos: number[];
  edit: Schemas['CaseEditResponse'];
  as: 'reporter' | 'moderator';
}) {
  const photos = photoChanges(currentPhotos, edit.photoIds ?? []);
  return (
    <dl className="divide-y divide-border">
      {editChanges(current, edit).map((c) => (
        <div key={c.label} className="grid gap-1 px-4 py-3 text-sm sm:grid-cols-[10rem_1fr]">
          <dt className="text-muted-foreground">{c.label}</dt>
          <dd className="min-w-0 space-y-1 whitespace-pre-line [overflow-wrap:anywhere]">
            <del className="block text-text-subtle"><span className="sr-only">Now: </span>{c.before}</del>
            <ins className="block no-underline"><span className="sr-only">New: </span>{c.after}</ins>
          </dd>
        </div>
      ))}
      {([['New photos', photos.added], ['Photos to remove', photos.removed]] as const).map(([label, ids]) =>
        ids.length > 0 && (
          <div key={label} className="grid gap-2 px-4 py-3 text-sm sm:grid-cols-[10rem_1fr]">
            <dt className="text-muted-foreground">{label}</dt>
            <dd className="flex flex-wrap gap-2">
              {ids.map((id, i) => (
                <PrivateCasePhoto key={id} caseId={caseId} photoId={id} alt={`${label} ${i + 1}`} as={as}
                  className={as === 'moderator' ? 'size-40 rounded-xl' : 'size-24 rounded-xl'} />
              ))}
            </dd>
          </div>
        ))}
    </dl>
  );
}
