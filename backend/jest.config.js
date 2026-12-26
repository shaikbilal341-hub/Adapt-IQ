module.exports = {
  preset: 'ts-jest',
  setupFiles: ['<rootDir>/tests/guard.cjs'],
  testEnvironment: 'node',
  testMatch: ['**/tests/**/*.test.ts'],
  moduleFileExtensions: ['ts', 'js', 'json', 'node']
};
