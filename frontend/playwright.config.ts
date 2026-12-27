import { defineConfig, devices } from '@playwright/test';

export default defineConfig({
  testDir: './e2e',
  fullyParallel: true,
  forbidOnly: !!process.env.CI,
  retries: process.env.CI ? 1 : 0,
  workers: process.env.CI ? 1 : undefined,
  reporter: process.env.CI ? [['html', { open: 'never' }], ['github']] : 'html',
  use: {
    baseURL: process.env.BASE_URL || 'http://localhost:8080',
    trace: 'on-first-retry',
    screenshot: 'only-on-failure',
  },
  projects: [
    // The quick page checks; these gate merges
    {
      name: 'chromium',
      testIgnore: /flows[\\/]/,
      use: { ...devices['Desktop Chrome'] },
    },
    // Whole meeting flows (e2e/flows): slower, and run as a separate CI step that blocks a merge like the page checks
    {
      name: 'flows',
      testMatch: /flows[\\/].*\.spec\.ts/,
      // One at a time: the flows run races on one app, and the simulator-free timing is exact only if they do not overlap
      fullyParallel: false,
      workers: 1,
      use: { ...devices['Desktop Chrome'], actionTimeout: 15_000 },
    },
  ],
});
