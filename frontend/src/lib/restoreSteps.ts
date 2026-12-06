/** The systems the app installs on. */
export type RestoreSystem = 'windows' | 'macos' | 'linux';

export interface RestoreSteps {
  stop: string;
  restore: string;
  start: string;
  /** Who runs them: an administrator command prompt, or sudo. */
  note: string;
}

const MAC_EXE = '/Applications/RCTimingControl.app/Contents/MacOS/RCTimingControl';

/** The path of a backup in its folder, with the separator the folder itself uses. */
function pathOf(directory: string, name: string): string {
  const sep = directory.includes('\\') ? '\\' : '/';
  return directory.endsWith(sep) ? directory + name : directory + sep + name;
}

/**
 * The three commands to restore one backup with the installed app (docs/installing.md): stop the service, run the
 * restore on the backup's real path, start the service again. Shown on the Backups page (experimental switch
 * restoreGuide); the screen never runs them, since a restore replaces every result and needs the app stopped.
 */
export function restoreSteps(system: RestoreSystem, directory: string, name: string): RestoreSteps {
  const file = pathOf(directory, name);
  switch (system) {
    case 'windows':
      return {
        note: 'Run each in a Command Prompt opened as administrator.',
        stop: 'sc stop RCTimingControl',
        restore: `"C:\\Program Files\\RCTimingControl\\RCTimingControl.exe" restore "${file}"`,
        start: 'sc start RCTimingControl',
      };
    case 'macos':
      return {
        note: 'Run each in Terminal.',
        stop: 'sudo launchctl bootout system/dev.monkeypatch.rctiming-RCTimingControl',
        restore: `sudo ${MAC_EXE} restore "${file}"`,
        start: 'sudo launchctl bootstrap system /Library/LaunchDaemons/dev.monkeypatch.rctiming-RCTimingControl.plist',
      };
    case 'linux':
      return {
        note: 'Run each in a terminal.',
        stop: 'sudo systemctl stop rctimingcontrol-RCTimingControl',
        restore: `sudo /opt/rctimingcontrol/bin/RCTimingControl restore "${file}"`,
        start: 'sudo systemctl start rctimingcontrol-RCTimingControl',
      };
  }
}
