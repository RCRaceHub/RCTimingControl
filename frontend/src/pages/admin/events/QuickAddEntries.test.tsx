import { beforeEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';

import { PasteListButton, QuickAddRow } from './QuickAddEntries';

const add = vi.fn();
vi.mock('@/hooks/admin/useQuickAddEntry', () => ({ useQuickAddEntry: () => ({ add }) }));
vi.mock('sonner', () => ({ toast: { success: vi.fn(), warning: vi.fn(), error: vi.fn() } }));

describe('QuickAddRow', () => {
  beforeEach(() => add.mockReset());

  it('adds the driver and clears the boxes for the next one', async () => {
    add.mockResolvedValue({ ok: true, warnings: [] });
    render(<QuickAddRow eventId={5} classId={11} />);
    fireEvent.change(screen.getByLabelText('Quick add name'), { target: { value: 'Sam Speed' } });
    fireEvent.change(screen.getByLabelText('Quick add transponder'), { target: { value: '123456' } });
    fireEvent.submit(screen.getByRole('form', { name: 'Quick add a walk-in' }));
    await waitFor(() => expect(add).toHaveBeenCalledWith('Sam Speed', '123456'));
    await waitFor(() => expect(screen.getByLabelText('Quick add name')).toHaveValue(''));
  });

  it('asks for both boxes before calling the server', () => {
    render(<QuickAddRow eventId={5} classId={11} />);
    fireEvent.submit(screen.getByRole('form', { name: 'Quick add a walk-in' }));
    expect(screen.getByRole('alert')).toHaveTextContent('Enter a name and a transponder number.');
    expect(add).not.toHaveBeenCalled();
  });

  it('keeps what was typed and shows the reason when refused', async () => {
    add.mockResolvedValue({ ok: false, reason: 'Looks like an existing driver (Sam Speed).' });
    render(<QuickAddRow eventId={5} classId={11} />);
    fireEvent.change(screen.getByLabelText('Quick add name'), { target: { value: 'Sam Spede' } });
    fireEvent.change(screen.getByLabelText('Quick add transponder'), { target: { value: '1' } });
    fireEvent.submit(screen.getByRole('form', { name: 'Quick add a walk-in' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('Looks like an existing driver');
    expect(screen.getByLabelText('Quick add name')).toHaveValue('Sam Spede');
  });
});

describe('PasteListButton', () => {
  beforeEach(() => add.mockReset());

  it('adds every line and leaves only the refused ones in the box', async () => {
    add.mockImplementation(async (name: string) =>
      name === 'Ruth' ? { ok: false, reason: 'No.' } : { ok: true, warnings: [] });
    render(<PasteListButton eventId={5} classId={11} />);
    fireEvent.click(screen.getByRole('button', { name: 'Paste a list…' }));
    fireEvent.change(screen.getByLabelText('Drivers to add'), { target: { value: 'Sam, 1\nRuth, 2' } });
    fireEvent.click(screen.getByRole('button', { name: 'Add 2 entries' }));
    await waitFor(() => expect(screen.getByLabelText('Drivers to add')).toHaveValue('Ruth, 2'));
    expect(add).toHaveBeenCalledTimes(2);
    expect(screen.getByRole('alert')).toHaveTextContent('Ruth: No.');
  });
});
