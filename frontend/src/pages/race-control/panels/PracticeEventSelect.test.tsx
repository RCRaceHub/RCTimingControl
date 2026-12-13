import { describe, it, expect, vi } from 'vitest';
import { render, screen } from '@testing-library/react';
import { PracticeEventSelect } from './PracticeEventSelect';

const events = [
  { id: 3, name: 'Club Night', eventDate: '2026-12-13', status: 'IN_PROGRESS' },
  { id: 9, name: 'Old Meeting', eventDate: '2026-10-01', status: 'COMPLETED' },
];
vi.mock('@/hooks/admin/useAdminEvents', () => ({ useAdminEventsList: () => ({ data: events }) }));

describe('PracticeEventSelect', () => {
  it('keeps the session\'s own event selectable when it is finished', () => {
    render(<PracticeEventSelect id="e" value={9} onChange={vi.fn()} />);
    expect(screen.getByRole('combobox')).toHaveValue('9');
  });
});
