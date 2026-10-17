import { defineConfig } from '@playwright/test'
import config from './playwright.config.js'

export default defineConfig({
  ...config,
  testMatch: '**/*.live.js',
  outputDir: 'browser-results-live',
  reporter: [
    ['list'],
    ['html', { outputFolder: 'browser-report-live', open: 'never' }],
    ['json', { outputFile: 'browser-report-live/results.json' }],
  ],
})
