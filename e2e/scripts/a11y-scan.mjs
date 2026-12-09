// Scans real pages with axe in the light and the dark theme and prints every accessibility problem.
//   node scripts/a11y-scan.mjs [baseUrl] [role ...]
// Meant for a running copy of the app with sample data (the local dev setup: http://localhost:4200). Roles pick who signs in.
import { chromium } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';

const base = process.argv[2] ?? 'http://localhost:4200';
const only = process.argv.slice(3);
const PASSWORD = 'Seed-Staff-Passphrase-2026';
const ACCOUNTS = {
  admin: ['admin@clinic.example', 'Clinic-Admin-Passphrase-77'],
  accountant: ['amos.kiggundu@clinic.example', PASSWORD],
  doctor: ['fidele.nzayikorera@clinic.example', PASSWORD],
  lab: ['lydia.tendo@clinic.example', PASSWORD],
  pharmacist: ['patrick.mukasa@clinic.example', PASSWORD],
  nurse: ['agnes.nakato@clinic.example', PASSWORD],
  receptionist: ['rose.namukasa@clinic.example', PASSWORD],
};
const PAGES = {
  admin: ['/dashboard', '/patients', '/patients/new', '/appointments', '/appointments/new', '/appointments/walk-in', '/doctors', '/users', '/users/new',
    '/reports', '/audit', '/system', '/billing', '/billing/prices', '/billing/cash-up', '/messages', '/settings', '/privacy', '/terms', '/help'],
  accountant: ['/dashboard', '/billing', '/billing/prices', '/billing/cash-up'],
  doctor: ['/visits', '/dashboard'],
  lab: ['/laboratory'],
  pharmacist: ['/pharmacy', '/pharmacy/stock'],
  nurse: ['/visits'],
  receptionist: ['/appointments', '/patients'],
};
const VIEWPORTS = { desktop: { width: 1440, height: 900 }, phone: { width: 390, height: 844 } };

const browser = await chromium.launch();
const found = new Map();
let scanned = 0;

async function go(page, path) {
  await page.evaluate((p) => { history.pushState({}, '', p); dispatchEvent(new PopStateEvent('popstate')); }, path);
  await page.waitForLoadState('networkidle');
  await page.waitForTimeout(500);
}

async function scan(page, label, theme, size) {
  const results = await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa', 'best-practice']).analyze();
  scanned++;
  for (const v of results.violations) {
    for (const n of v.nodes) {
      const key = `${v.id}|${n.target.join(' ')}`;
      const entry = found.get(key) ?? { id: v.id, impact: v.impact, help: v.help, target: n.target.join(' '), where: new Set(), why: (n.any[0]?.message ?? n.failureSummary ?? '').split('\n')[0] };
      entry.where.add(`${label} ${theme}/${size}`);
      found.set(key, entry);
    }
  }
}

for (const [role, [email, password]] of Object.entries(ACCOUNTS)) {
  if (only.length && !only.includes(role)) continue;
  for (const [size, viewport] of Object.entries(VIEWPORTS)) {
    const context = await browser.newContext({ viewport });
    const page = await context.newPage();
    await page.goto(`${base}/login`);
    await page.getByLabel('Email').fill(email);
    await page.locator('#password').fill(password);
    await page.getByRole('button', { name: 'Sign in' }).click();
    await page.waitForURL(/dashboard|visits|appointments|billing|laboratory|pharmacy/, { timeout: 15000 }).catch(() => undefined);
    for (const theme of ['light', 'dark']) {
      await page.evaluate((t) => document.documentElement.setAttribute('data-theme', t), theme);
      for (const path of PAGES[role]) {
        await go(page, path);
        await scan(page, `${role}:${path}`, theme, size);
        // The patients list with a row menu open is where menus and focus colours show up.
        if (path === '/patients' || path === '/appointments' || path === '/billing') {
          const kebab = page.locator('button[aria-label^="Actions for"]').first();
          if (await kebab.count()) {
            await kebab.click();
            await page.waitForTimeout(200);
            await scan(page, `${role}:${path} (menu open)`, theme, size);
            await page.keyboard.press('Escape');
          }
        }
      }
    }
    // Sideways scrolling on a phone is a layout fault.
    if (size === 'phone') {
      for (const path of PAGES[role]) {
        await go(page, path);
        const overflow = await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
        if (overflow > 1) {
          const key = `overflow|${role}:${path}`;
          found.set(key, { id: 'horizontal-overflow', impact: 'serious', help: 'Page scrolls sideways on a phone', target: path, where: new Set([`${role} phone (+${overflow}px)`]), why: '' });
        }
      }
    }
    await context.close();
  }
}
await browser.close();

const list = [...found.values()].sort((a, b) => a.id.localeCompare(b.id));
console.log(`\nScanned ${scanned} page views. ${list.length} distinct problem${list.length === 1 ? '' : 's'}.\n`);
for (const e of list) {
  console.log(`[${e.impact}] ${e.id}: ${e.help}\n    ${e.target}\n    ${e.why}\n    on: ${[...e.where].slice(0, 4).join(' | ')}${e.where.size > 4 ? ` (+${e.where.size - 4} more)` : ''}`);
}
process.exitCode = list.length ? 1 : 0;
