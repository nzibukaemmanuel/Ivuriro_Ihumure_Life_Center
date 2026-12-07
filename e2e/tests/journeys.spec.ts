import { Page, expect, test } from '@playwright/test';

const ADMIN = { email: 'admin@e2e.test', temp: 'Blue-Giraffe-Walks-Slowly-1', own: 'Green-Mango-Falls-Early-2' };
const RECEPTION = { email: 'reception@e2e.test', own: 'Quiet-River-Turns-Left-3', name: 'Rhoda Receptionist' };
const ACCOUNTS = { email: 'accounts@e2e.test', own: 'Brave-Lantern-Glows-Warm-4', name: 'Allan Accountant' };
const ADMIN_NAME = 'E2E Administrator';
const PATIENT ={ first: 'Winfred', last: 'Namatovu' };

async function signIn(page: Page, email: string, password: string): Promise<void> {
  await page.goto('/login');
  await page.getByLabel('Email').fill(email);
  await page.locator('#password').fill(password);
  await page.getByRole('button', { name: 'Sign in' }).click();
}

/** The first sign-in of every new account must replace the temporary password. */
async function chooseOwnPassword(page: Page, temp: string, own: string): Promise<void> {
  await expect(page.getByRole('heading', { name: 'Choose a new password' })).toBeVisible();
  await page.locator('#current').fill(temp);
  await page.locator('#new').fill(own);
  await page.getByRole('button', { name: 'Change password' }).click();
}

async function addStaff(page: Page, who: { email: string; name: string }, job: string, department: string, role: string, nin: string): Promise<string> {
  await page.goto('/users/new');
  await page.getByLabel('Full name').fill(who.name);
  await page.getByLabel('Email', { exact: false }).first().fill(who.email);
  await page.getByLabel('Job title').selectOption(job);
  await page.getByLabel('Department').selectOption(department);
  await page.getByLabel('Phone').fill('0700123456');
  await page.getByLabel('National ID').fill(nin);
  const temp = await page.locator('#temporaryPassword').inputValue();
  expect(temp.length).toBeGreaterThanOrEqual(12);
  await page.getByLabel(role, { exact: false }).check();
  await page.getByRole('button', { name: 'Create account' }).click();
  await expect(page.getByText(`Account created for ${who.email}.`)).toBeVisible();
  return temp;
}

test.describe.configure({ mode: 'serial' });

const temps: Record<string, string> = {};

test('the administrator signs in for the first time and must choose their own password', async ({ page }) => {
  await signIn(page, ADMIN.email, ADMIN.temp);
  await chooseOwnPassword(page, ADMIN.temp, ADMIN.own);
  await expect(page).toHaveURL(/\/dashboard/);
  await expect(page.getByRole('link', { name: 'Staff' })).toBeVisible();
  await expect(page.getByRole('link', { name: 'Audit log' })).toBeVisible();
});

test('a wrong password is refused and the old temporary one no longer works', async ({ page }) => {
  await signIn(page, ADMIN.email, ADMIN.temp);
  await expect(page.getByRole('alert')).toBeVisible();
  await expect(page).toHaveURL(/\/login/);
});

test('the administrator adds a receptionist and an accountant', async ({ page }) => {
  await signIn(page, ADMIN.email, ADMIN.own);
  await expect(page).toHaveURL(/\/dashboard/);
  temps.reception = await addStaff(page, RECEPTION, 'Receptionist', 'Records and Front Desk', 'Receptionist', 'CM1000000000AA');
  temps.accounts = await addStaff(page, ACCOUNTS, 'Accounts Officer', 'Finance and Billing', 'Accountant', 'CM2000000000BB');
  await page.goto('/users');
  await page.goto('/users');
  await expect(page.getByText(RECEPTION.name)).toBeVisible();
  await expect(page.getByText(ACCOUNTS.name)).toBeVisible();
});

test('the receptionist registers a patient and finds them again, but cannot see money or the audit log', async ({ page }) => {
  await signIn(page, RECEPTION.email, temps.reception);
  await chooseOwnPassword(page, temps.reception, RECEPTION.own);
  await expect(page).toHaveURL(/\/dashboard/);

  await page.goto('/patients/new');
  await page.getByLabel('First name').fill(PATIENT.first);
  await page.getByLabel('Last name').fill(PATIENT.last);
  await page.getByLabel('Sex').selectOption({ index: 1 });
  await page.getByLabel('Date of birth').fill('1990-05-17');
  await page.getByRole('button', { name: 'Register patient' }).click();
  await expect(page.getByRole('heading', { name: `${PATIENT.first} ${PATIENT.last}` })).toBeVisible();

  await page.goto('/patients');
  await page.locator('#q').fill('Namatovu');
  await expect(page.getByRole('row', { name: new RegExp(PATIENT.last) })).toBeVisible();

  for (const hidden of ['Billing', 'Audit log', 'Staff', 'Reports']) {
    await expect(page.getByRole('link', { name: hidden, exact: true })).toHaveCount(0);
  }
  for (const path of ['/billing', '/audit', '/users']) {
    await page.goto(path);
    await expect(page).toHaveURL(/\/dashboard/);
  }
});

test('the accountant charges the patient, takes a part payment and sees what is still owed', async ({ page }) => {
  await signIn(page, ACCOUNTS.email, temps.accounts);
  await chooseOwnPassword(page, temps.accounts, ACCOUNTS.own);
  await expect(page).toHaveURL(/\/dashboard/);

  await page.goto('/billing');
  await page.getByPlaceholder(/Search by name, patient number/).fill('Namatovu');
  await page.getByRole('button', { name: new RegExp(PATIENT.last) }).click();
  await expect(page.getByRole('heading', { name: `${PATIENT.first} ${PATIENT.last}` })).toBeVisible();

  await page.getByLabel('What is it for?').fill('Consultation');
  await page.getByLabel('Amount (UGX)').fill('30000');
  await page.getByRole('button', { name: 'Add charge' }).click();
  await expect(page.getByText('Charge of UGX 30,000 added.')).toBeVisible();

  await page.getByLabel('Amount received (UGX)').fill('10000');
  await page.getByRole('button', { name: 'Record payment' }).click();
  await expect(page.getByText('Payment of UGX 10,000 recorded.')).toBeVisible();
  await expect(page.getByText('Still owes').locator('xpath=..')).toContainText('UGX 20,000');
});

test('the administrator finds all of it in the audit log, and can narrow it down', async ({ page }) => {
  await signIn(page, ADMIN.email, ADMIN.own);
  await page.getByRole('link', { name: 'Audit log' }).click();
  await expect(page.getByRole('heading', { name: 'Audit log' })).toBeVisible();
  // The newest entries are the day's work, newest first.
  for (const what of ['Patient registered', 'Charge added', 'Payment recorded']) {
    await expect(page.getByRole('cell', { name: what, exact: true }).first()).toBeVisible();
  }
  await expect(page.getByRole('cell', { name: RECEPTION.name }).first()).toBeVisible();

  // Narrowing by action hides everything else, and each entry names the person who did it.
  await page.getByLabel('What').selectOption({ label: 'Payment recorded' });
  await expect(page.getByRole('cell', { name: 'Patient registered' })).toHaveCount(0);
  await expect(page.getByRole('cell', { name: 'Payment recorded', exact: true })).toHaveCount(1);
  await expect(page.getByRole('cell', { name: ACCOUNTS.name })).toHaveCount(1);

  // Older entries are still there: the two accounts the administrator created.
  await page.getByLabel('What').selectOption({ label: 'User created' });
  await expect(page.getByRole('cell', { name: 'User created', exact: true })).toHaveCount(2);
  await expect(page.getByRole('cell', { name: ADMIN_NAME })).toHaveCount(2);
});
