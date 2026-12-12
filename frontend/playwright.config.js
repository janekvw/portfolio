import { defineConfig } from '@playwright/test'

// Separate from the developer's port 5173; never reuse an unknown server.
const baseURL = 'http://127.0.0.1:4173'

export default defineConfig({
  testDir: './browser',
  testMatch: '**/*.spec.js',
  forbidOnly: true,
  retries: 0,
  workers: 1,
  timeout: 30000,
  expect: { timeout: 7000 },
  outputDir: 'browser-results',
  reporter: [
    ['list'],
    ['html', { outputFolder: 'browser-report', open: 'never' }],
    ['json', { outputFile: 'browser-report/results.json' }],
  ],
  use: {
    baseURL,
    browserName: 'chromium',
    locale: 'en-GB',
    colorScheme: 'light',
    reducedMotion: 'reduce',
    serviceWorkers: 'block',
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
  },
  projects: [
    { name: 'desktop', use: { viewport: { width: 1440, height: 1000 } } },
    {
      name: 'mobile',
      use: { viewport: { width: 390, height: 844 }, isMobile: true, hasTouch: true },
    },
  ],
  webServer: {
    // Vite refuses a second server for one project; this one may run beside the developer's.
    command: 'npm run dev -- --host 127.0.0.1 --port 4173 --strictPort --bypass-lock',
    url: baseURL,
    reuseExistingServer: false,
    timeout: 60000,
    env: { VITE_TURNSTILE_SITE_KEY: '1x00000000000000000000AA' },
  },
})
