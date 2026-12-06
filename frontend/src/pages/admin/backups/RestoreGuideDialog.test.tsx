import { describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen } from '@testing-library/react';

import { RestoreGuideDialog } from './RestoreGuideDialog';

vi.mock('sonner', () => ({ toast: { success: vi.fn(), error: vi.fn() } }));

const backup = { name: 'rctiming-20261004-020000-nightly.db', sizeBytes: 1, createdAt: '2026-10-04T02:00:00Z', reason: 'nightly' };

describe('RestoreGuideDialog', () => {
  it('shows the stop, restore and start commands for the chosen backup and system', () => {
    render(<RestoreGuideDialog backup={backup} directory="/var/lib/rctimingcontrol/backups" onClose={vi.fn()} />);
    fireEvent.click(screen.getByRole('button', { name: 'Linux' }));
    expect(screen.getByText('sudo systemctl stop rctimingcontrol-RCTimingControl')).toBeInTheDocument();
    expect(screen.getByText(`sudo /opt/rctimingcontrol/bin/RCTimingControl restore "/var/lib/rctimingcontrol/backups/${backup.name}"`)).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Windows' }));
    expect(screen.getByText('sc start RCTimingControl')).toBeInTheDocument();
  });

  it('shows nothing until a backup is chosen', () => {
    render(<RestoreGuideDialog backup={null} directory="/b" onClose={vi.fn()} />);
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });
});
