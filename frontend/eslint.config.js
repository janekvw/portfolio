import js from '@eslint/js'
import vue from 'eslint-plugin-vue'
import prettier from 'eslint-config-prettier/flat'
import globals from 'globals'

export default [
  { ignores: ['dist/**', 'node_modules/**', 'browser-results*/**', 'browser-report*/**'] },
  { ...js.configs.recommended, files: ['**/*.{js,vue}'] },
  ...vue.configs['flat/recommended'],
  {
    files: ['src/**/*.{js,vue}'],
    languageOptions: { globals: globals.browser },
  },
  {
    files: ['*.js', '**/*.test.js', 'browser/**/*.js'],
    languageOptions: { globals: globals.node },
  },
  {
    files: ['browser/**/*.js'],
    languageOptions: { globals: globals.browser },
  },
  prettier,
]
