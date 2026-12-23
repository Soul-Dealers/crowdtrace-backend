import { describe, expect, it } from 'vitest';
import { editChanges, photoChanges } from './case-edits';

const base = {
  fullName: 'Ama Serwaa', age: 9, gender: 'FEMALE', region: 'GREATER_ACCRA', lastSeenDate: '2026-12-01',
  lastSeenLocation: 'Madina', physicalDescription: 'Slim', clothing: 'Blue dress', circumstances: 'After school',
  publicContactNumber: '0240000000', additionalContactNumbers: [],
};

describe('editChanges', () => {
  it('lists only what differs, with both values', () => {
    expect(editChanges(base, { ...base, fullName: 'Ama Serwah', additionalContactNumbers: ['0201112222'] })).toEqual([
      { label: 'Name', before: 'Ama Serwaa', after: 'Ama Serwah' },
      { label: 'Phone', before: '024 000 0000', after: '024 000 0000, 020 111 2222' },
    ]);
    expect(editChanges(base, base)).toEqual([]);
  });
});

describe('photoChanges', () => {
  it('splits photos into added and removed', () => {
    expect(photoChanges([1, 2], [2, 3])).toEqual({ added: [3], removed: [1] });
  });
});
