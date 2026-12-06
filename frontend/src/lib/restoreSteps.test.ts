import { describe, expect, it } from 'vitest';
import { restoreSteps } from './restoreSteps';

describe('restoreSteps', () => {
  it('uses the backup folder the page reports, with that folder\'s separator', () => {
    expect(restoreSteps('windows', 'C:\\ProgramData\\RCTimingControl\\backups', 'rctiming-1.db').restore)
      .toBe('"C:\\Program Files\\RCTimingControl\\RCTimingControl.exe" restore "C:\\ProgramData\\RCTimingControl\\backups\\rctiming-1.db"');
    expect(restoreSteps('linux', '/media/usb/rctiming/', 'rctiming-1.db').restore)
      .toBe('sudo /opt/rctimingcontrol/bin/RCTimingControl restore "/media/usb/rctiming/rctiming-1.db"');
  });

  it('stops and starts the service in the right system', () => {
    expect(restoreSteps('windows', 'C:\\b', 'x.db')).toMatchObject({ stop: 'sc stop RCTimingControl', start: 'sc start RCTimingControl' });
    expect(restoreSteps('macos', '/b', 'x.db').stop).toContain('launchctl bootout');
  });
});
