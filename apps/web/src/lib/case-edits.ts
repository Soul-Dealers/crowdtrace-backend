import type { Schemas } from '@/lib/api/client';
import { formatPhone, formatShortDate, humanRegion } from '@/lib/case-display';
import { humanize } from '@/lib/enums';

type Edit = Schemas['CaseEditResponse'];
/** The fields a case and an edit of it share. */
type Shared = Omit<Edit, 'id' | 'status' | 'note' | 'submittedAt' | 'version' | 'photoIds'>;
export type EditableCase = { [K in keyof Shared]?: Shared[K] | null };

export type Change = { label: string; before: string; after: string };

export function phoneList(c: EditableCase): string {
  return [c.publicContactNumber, ...(c.additionalContactNumbers ?? [])].filter(Boolean)
    .map((n) => formatPhone(n!)).join(', ');
}

const FIELDS: [string, (c: EditableCase) => string][] = [
  ['Name', (c) => c.fullName ?? ''],
  ['Age', (c) => String(c.age ?? '')],
  ['Gender', (c) => humanize(c.gender)],
  ['Region', (c) => (c.region ? humanRegion(c.region) : '')],
  ['Last seen', (c) => (c.lastSeenDate ? formatShortDate(c.lastSeenDate) : '')],
  ['Last seen at', (c) => c.lastSeenLocation ?? ''],
  ['Phone', phoneList],
  ['Physical description', (c) => c.physicalDescription ?? ''],
  ['Clothing', (c) => c.clothing ?? ''],
  ['Circumstances', (c) => c.circumstances ?? ''],
];

/** Only the details the edit would change, in the order the case page shows them. */
export function editChanges(current: EditableCase, edit: EditableCase): Change[] {
  return FIELDS.map(([label, read]) => ({ label, before: read(current), after: read(edit) }))
    .filter((change) => change.before !== change.after);
}

export function photoChanges(current: number[], edit: number[]): { added: number[]; removed: number[] } {
  return {
    added: edit.filter((id) => !current.includes(id)),
    removed: current.filter((id) => !edit.includes(id)),
  };
}
