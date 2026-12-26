// Integration tests mutate records. Refuse non-test database names before loading suites.
require('dotenv').config();
if (!new URL(process.env.DATABASE_URL).pathname.endsWith('_test')) {
    throw new Error('Set DATABASE_URL to a dedicated disposable database ending in _test.');
}
