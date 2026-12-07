import { Page, expect, test } from '@playwright/test';

const ADMIN = { email: 'admin@e2e.test', temp: 'Blue-Giraffe-Walks-Slowly-1', own: 'Green-Mango-Falls-Early-2' };
const RECEPTION = { email: 'reception@e2e.test', own: 'Quiet-River-Turns-Left-3', name: 'Rhoda Receptionist' };
const ACCOUNTS = { email: 'accounts@e2e.test', own: 'Brave-Lantern-Glows-Warm-4', name: 'Allan Accountant' };
const NURSE = { email: 'nurse@e2e.test', own: 'Calm-Orchard-Hums-Softly-5', name: 'Nina Nurse' };
const DOCTOR = { email: 'doctor@e2e.test', own: 'Silver-Harbor-Waits-Late-6', name: 'Daniel Doctor' };
const LAB = { email: 'lab@e2e.test', own: 'Warm-Meadow-Sings-Aloud-7', name: 'Leah Labtech' };
const PHARMACY = { email: 'pharmacy@e2e.test', own: 'Gentle-Canyon-Rests-Deep-8', name: 'Paul Pharmacist' };
const ADMIN_NAME = 'E2E Administrator';
const PATIENT = { first: 'Winfred', last: 'Namatovu' };
const COMPLAINT = 'Fever for three days';

const temps: Record<string, string> = {};
/** The day the follow-up was booked for (yyyy-mm-dd), handed from one journey to the next. */
let followUpDay = '';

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
  await page.locator('fieldset.roles').getByLabel(role).check();
  await page.getByRole('button', { name: 'Create account' }).click();
  await expect(page.getByText(`Account created for ${who.email}.`)).toBeVisible();
  return temp;
}

/** Opens a row's action menu and chooses an item. */
async function rowAction(page: Page, menuLabel: RegExp | string, item: string): Promise<void> {
  await page.getByRole('button', { name: menuLabel }).click();
  await page.getByRole('menuitem', { name: item }).click();
}

/** Chooses a medicine in a dropdown by the start of its name (the list's own wording can change). */
async function chooseMedicine(page: Page, select: string, name: string): Promise<void> {
  const value = await page.locator(`${select} option`, { hasText: name }).first().getAttribute('value');
  expect(value, `${name} should be in ${select}`).toBeTruthy();
  await page.locator(select).selectOption(value!);
}

/** The first sign-in of an account created in the browser: temporary password, then their own. */
async function firstSignIn(page: Page, who: { email: string; own: string }): Promise<void> {
  await signIn(page, who.email, temps[who.email]);
  await chooseOwnPassword(page, temps[who.email], who.own);
  await expect(page).toHaveURL(/\/dashboard/);
}

test.describe.configure({ mode: 'serial' });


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
  temps[RECEPTION.email] = await addStaff(page, RECEPTION, 'Receptionist', 'Records and Front Desk', 'Receptionist', 'CM1000000000AA');
  temps[ACCOUNTS.email] = await addStaff(page, ACCOUNTS, 'Accounts Officer', 'Finance and Billing', 'Accountant', 'CM2000000000BB');
  await page.goto('/users');
  await expect(page.getByText(RECEPTION.name)).toBeVisible();
  await expect(page.getByText(ACCOUNTS.name)).toBeVisible();
});

test('the receptionist registers a patient and finds them again, but cannot see money or the audit log', async ({ page }) => {
  await signIn(page, RECEPTION.email, temps[RECEPTION.email]);
  await chooseOwnPassword(page, temps[RECEPTION.email], RECEPTION.own);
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
  await signIn(page, ACCOUNTS.email, temps[ACCOUNTS.email]);
  await chooseOwnPassword(page, temps[ACCOUNTS.email], ACCOUNTS.own);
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

test('the administrator adds a nurse, a doctor and a lab technician, and gives the doctor working hours', async ({ page, request }) => {
  await signIn(page, ADMIN.email, ADMIN.own);
  await expect(page).toHaveURL(/\/dashboard/);
  temps[NURSE.email] = await addStaff(page, NURSE, 'Registered Nurse', 'Nursing', 'Nurse', 'CM3000000000CC');
  temps[DOCTOR.email] = await addStaff(page, DOCTOR, 'Medical Officer', 'Outpatient (OPD)', 'Doctor', 'CM4000000000DD');
  temps[LAB.email] = await addStaff(page, LAB, 'Laboratory Technician', 'Laboratory', 'Lab technician', 'CM5000000000EE');
  temps[PHARMACY.email] = await addStaff(page, PHARMACY, 'Pharmacist', 'Pharmacy', 'Pharmacist', 'CM6000000000FF');

  // Seeing a walk-in needs working hours; set them all day, every day, so the test never depends on the time it runs.
  const login = await request.post('/api/v1/auth/login', { data: { email: ADMIN.email, password: ADMIN.own } });
  const auth = { Authorization: `Bearer ${(await login.json()).accessToken}` };
  const found = await (await request.get('/api/v1/users?search=Daniel', { headers: auth })).json();
  const days = ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY'];
  const hours = await request.put(`/api/v1/providers/${found.content[0].id}/working-hours`, {
    headers: auth, data: { blocks: days.map((day) => ({ day, start: '00:00', end: '23:30', slotMinutes: 30 })) },
  });
  expect(hours.ok(), await hours.text()).toBeTruthy();
});

test('the receptionist adds the patient as a walk-in', async ({ page }) => {
  await signIn(page, RECEPTION.email, RECEPTION.own);
  await expect(page).toHaveURL(/\/dashboard/);
  await page.goto('/appointments/walk-in');
  await page.getByPlaceholder(/Search by name, patient number/).fill(PATIENT.last);
  await page.getByRole('button', { name: new RegExp(PATIENT.last) }).click();
  await page.locator('#provider').selectOption({ label: DOCTOR.name });
  await page.getByLabel(/Reason for the visit/).fill(COMPLAINT);
  await page.getByRole('button', { name: 'Add walk-in' }).click();
  await expect(page).toHaveURL(/\/appointments/);
  await expect(page.getByText(PATIENT.last).first()).toBeVisible();
});

test('the nurse takes the patient\'s vitals and sends them to the doctor', async ({ page }) => {
  await firstSignIn(page, NURSE);
  await page.goto('/visits');
  await rowAction(page, `Actions for ${PATIENT.first} ${PATIENT.last}`, 'Take vitals');
  await expect(page.getByRole('heading', { name: `${PATIENT.first} ${PATIENT.last}` })).toBeVisible();
  await page.getByLabel('Temperature').fill('38.6');
  await page.getByLabel('Pulse').fill('92');
  await page.getByLabel('Weight').fill('61');
  await page.getByLabel('Why has the patient come?').fill(COMPLAINT);
  await page.getByRole('button', { name: 'Save vitals' }).click();
  await expect(page.getByText('38.6').first()).toBeVisible();
  // A nurse cannot start the doctor's consultation.
  await expect(page.getByRole('button', { name: 'Start consultation' })).toHaveCount(0);
});

test('the doctor writes the consultation, orders a malaria test and completes the note', async ({ page }) => {
  await firstSignIn(page, DOCTOR);
  await page.goto('/visits');
  await rowAction(page, `Actions for ${PATIENT.first} ${PATIENT.last}`, 'See patient');
  await page.getByRole('button', { name: 'Start consultation' }).click();
  await page.getByLabel(/^History/).fill('Fever and headache for three days.');
  await page.getByLabel('Examination findings').fill('Temperature 38.6, no neck stiffness.');
  await page.getByLabel(/Search common diagnoses/).fill('malaria');
  await page.getByRole('list', { name: 'Matching diagnoses' }).getByRole('button').first().click();
  await page.getByLabel(/^Plan/).fill('Treat for malaria if the test is positive; review in two days.');

  await page.getByLabel('Test', { exact: true }).selectOption({ label: 'Malaria rapid test (blood)' });
  await page.getByRole('button', { name: 'Order test' }).click();
  await expect(page.getByText('Malaria rapid test').first()).toBeVisible();

  await chooseMedicine(page, '#rx-drug', 'Paracetamol');
  await page.locator('#rx-dose').fill('2 tablets');
  await page.locator('#rx-freq').fill('Three times a day');
  await page.locator('#rx-days').fill('3');
  await page.locator('#rx-qty').fill('18');
  await page.getByRole('button', { name: 'Add medicine' }).click();
  await page.getByRole('button', { name: 'Send prescription' }).click();
  await expect(page.getByText('Prescription sent to the pharmacy.')).toBeVisible();

  await page.getByRole('button', { name: 'Complete note' }).click();
  // No fixed price for this visit: the doctor decides what this patient is charged.
  await page.getByLabel('Fee for this patient (UGX)').fill('45000');
  await page.getByRole('button', { name: 'Yes, complete it' }).click();
  await expect(page.getByText(/The note is complete/)).toBeVisible();
});

test('the lab technician collects, results and verifies the test', async ({ page }) => {
  await firstSignIn(page, LAB);
  await page.goto('/laboratory');
  const menu = `Actions for Malaria rapid test, ${PATIENT.first} ${PATIENT.last}`;
  await rowAction(page, menu, 'Specimen collected');
  await rowAction(page, menu, 'Enter result');
  await page.getByLabel(/^Result/).fill('Negative');
  await page.getByRole('button', { name: 'Save result' }).click();
  await rowAction(page, menu, 'Verify result');
  await page.getByRole('button', { name: 'Recently verified' }).click();
  await expect(page.getByRole('row', { name: /Malaria rapid test/ })).toContainText('Negative');
});

test('the pharmacist receives stock and dispenses the prescription', async ({ page }) => {
  await firstSignIn(page, PHARMACY);

  // Nothing can be dispensed until stock is on the shelf.
  await page.goto('/pharmacy/stock');
  await page.getByRole('button', { name: 'Receive stock' }).click();
  await chooseMedicine(page, '#rc-drug', 'Paracetamol');
  await page.locator('#rc-batch').fill('PARA-E2E-001');
  await page.locator('#rc-expiry').fill('2030-01-31');
  await page.locator('#rc-qty').fill('500');
  await page.getByRole('button', { name: 'Receive', exact: true }).click();
  await expect(page.getByText(/received/i).first()).toBeVisible();

  await page.getByRole('link', { name: 'Prescriptions' }).click();
  await rowAction(page, new RegExp(`Actions for Paracetamol.*${PATIENT.last}`), 'Dispense');
  await expect(page.getByText(new RegExp(`dispensed to ${PATIENT.first} ${PATIENT.last}`))).toBeVisible();
  // A pharmacist cannot see money.
  await expect(page.getByRole('link', { name: 'Billing', exact: true })).toHaveCount(0);
});

test('the accountant issues the visit invoice and sees what the visit cost', async ({ page }) => {
  await signIn(page, ACCOUNTS.email, ACCOUNTS.own);
  await expect(page).toHaveURL(/\/dashboard/);
  await page.goto('/billing');
  await page.getByPlaceholder(/Search by name, patient number/).fill(PATIENT.last);
  await page.locator('app-patient-picker').getByRole('button', { name: new RegExp(PATIENT.last) }).click();
  await expect(page.getByRole('heading', { name: `${PATIENT.first} ${PATIENT.last}` })).toBeVisible();

  // The visit's own charges (consultation, test, medicine) carry the visit; find one and invoice the visit.
  const menus = page.getByRole('button', { name: 'Actions for this entry' });
  const total = await menus.count();
  expect(total).toBeGreaterThan(1);
  let issued = false;
  for (let i = 0; i < total && !issued; i++) {
    await menus.nth(i).click();
    const issue = page.getByRole('menuitem', { name: 'Issue invoice' });
    // Give the menu a moment to open before deciding this charge has no such item.
    await page.getByRole('menuitem').first().waitFor({ state: 'visible', timeout: 2000 }).catch(() => undefined);
    if (await issue.isVisible()) {
      await issue.click();
      issued = true;
    } else {
      await page.keyboard.press('Escape');
    }
  }
  expect(issued, 'a charge from the visit should offer Issue invoice').toBeTruthy();
  await expect(page).toHaveURL(/\/billing\/invoices\//);
  await expect(page.getByText('IHUMURE LIFE CENTER').first()).toBeVisible();
  await expect(page.getByText(`${PATIENT.first} ${PATIENT.last}`).first()).toBeVisible();
});

test('the receptionist books the patient a follow-up for a later day', async ({ page }) => {
  await signIn(page, RECEPTION.email, RECEPTION.own);
  await expect(page).toHaveURL(/\/dashboard/);
  await page.goto('/appointments/new');
  await page.getByPlaceholder(/Search by name, patient number/).fill(PATIENT.last);
  await page.getByRole('button', { name: new RegExp(PATIENT.last) }).click();
  await page.locator('#provider').selectOption({ label: DOCTOR.name });
  // The last day with free times in the week shown, so the booking never collides with today's visit.
  await page.locator('.days .chip:not([disabled])').last().click();
  await page.locator('.slots .slot').first().click();
  await page.getByLabel(/Reason for the visit/).fill('Review after treatment');
  await page.getByRole('button', { name: 'Book appointment' }).click();
  // The queue opens on the day that was booked, with the patient on it.
  await expect(page).toHaveURL(/\/appointments\?date=\d{4}-\d{2}-\d{2}/);
  await expect(page.getByText(PATIENT.last).first()).toBeVisible();
  followUpDay = new URL(page.url()).searchParams.get('date') ?? '';
});

test('the receptionist moves the follow-up to another time, then cancels it with a reason', async ({ page }) => {
  await signIn(page, RECEPTION.email, RECEPTION.own);
  await expect(page).toHaveURL(/\/dashboard/);
  await page.goto(`/appointments?date=${followUpDay}`);
  const menu = `Actions for ${PATIENT.first} ${PATIENT.last}`;
  await rowAction(page, menu, 'Reschedule');
  await expect(page.getByRole('heading', { name: 'Reschedule appointment' })).toBeVisible();
  await page.locator('.days .chip:not([disabled])').last().click();
  await page.locator('.slots .slot').nth(1).click();
  await page.getByRole('button', { name: 'Move appointment' }).click();
  await expect(page).toHaveURL(/\/appointments\?date=\d{4}-\d{2}-\d{2}/);
  followUpDay = new URL(page.url()).searchParams.get('date') ?? followUpDay;
  await expect(page.getByText(PATIENT.last).first()).toBeVisible();

  await rowAction(page, menu, 'Cancel appointment');
  await page.getByLabel(/Why is this appointment being cancelled/).fill('Patient travelled');
  await page.getByRole('button', { name: 'Cancel appointment' }).click();
  await expect(page.getByRole('row', { name: new RegExp(PATIENT.last) })).toContainText('Cancelled');
});

test('the accountant sees the doctor\'s fee on the account, takes another instalment and reverses a wrong one', async ({ page }) => {
  await signIn(page, ACCOUNTS.email, ACCOUNTS.own);
  await expect(page).toHaveURL(/\/dashboard/);
  await page.goto('/billing');
  await page.getByPlaceholder(/Search by name, patient number/).fill(PATIENT.last);
  await page.locator('app-patient-picker').getByRole('button', { name: new RegExp(PATIENT.last) }).click();
  await expect(page.getByRole('heading', { name: `${PATIENT.first} ${PATIENT.last}` })).toBeVisible();

  // The doctor's own fee for this patient is on the account, as set, and not the price-list amount.
  await expect(page.getByRole('row', { name: /Consultation fee/ })).toContainText('45,000');

  await page.getByLabel('Amount received (UGX)').fill('5000');
  await page.getByRole('button', { name: 'Record payment' }).click();
  await expect(page.getByText('Payment of UGX 5,000 recorded.')).toBeVisible();

  // That instalment was keyed in wrongly: reverse it, with a reason, and the account returns to what it was.
  const wrong = page.getByRole('row', { name: /Payment/ }).filter({ hasText: '5,000' }).first();
  const reverse = page.getByRole('menuitem', { name: 'Reverse entry' });
  // The account refreshes itself after a payment, which can close a menu opened a moment too soon: open it again.
  await expect(async () => {
    await page.keyboard.press('Escape');
    await wrong.getByRole('button', { name: 'Actions for this entry' }).click();
    await expect(reverse).toBeVisible({ timeout: 2000 });
  }).toPass();
  await reverse.click();
  await page.getByLabel('Why is this being reversed?').fill('Keyed in twice');
  await page.getByRole('button', { name: 'Reverse this entry' }).click();
  await expect(page.getByText('Payment of UGX 5,000 reversed.')).toBeVisible();
  await expect(page.getByRole('row', { name: /Payment reversed/ }).first()).toBeVisible();
});

test('the administrator opens the reports and sees the money and the cancelled appointment', async ({ page }) => {
  await signIn(page, ADMIN.email, ADMIN.own);
  await page.getByRole('link', { name: /^description Reports$/ }).click();
  await expect(page.getByRole('heading', { name: 'Reports', exact: true })).toBeVisible();
  // The follow-up was booked for a later day, so the period has to reach it.
  await page.locator('#r-to').fill(followUpDay);
  await page.getByRole('button', { name: 'Show report' }).click();
  const money = page.locator('.total').filter({ hasText: 'Collected' });
  await expect(money).toContainText('UGX 10,000');
  await expect(page.locator('.total').filter({ hasText: 'Cancelled' })).toContainText('1');
  await expect(page.locator('.total').filter({ hasText: 'New patients' })).toContainText('1');
});

test('the administrator finds all of it in the audit log, each entry by the right person', async ({ page }) => {
  await signIn(page, ADMIN.email, ADMIN.own);
  await page.getByRole('link', { name: 'Audit log' }).click();
  await expect(page.getByRole('heading', { name: 'Audit log' })).toBeVisible();

  const what = page.getByLabel('What they did');
  const entries: [string, string, number][] = [
    ['Registered a new patient', RECEPTION.name, 1],
    ["Added a charge to a patient's account", ACCOUNTS.name, 0] /* 0: also charged automatically from the price list */,
    ['Recorded a payment', ACCOUNTS.name, 2] /* the first part payment and the later instalment that was reversed */,
    ['Added a walk-in patient', RECEPTION.name, 1],
    ['Completed a consultation note', DOCTOR.name, 1],
    ['Ordered a lab test', DOCTOR.name, 1],
    ['Verified a lab result', LAB.name, 1],
    ['Wrote a prescription', DOCTOR.name, 1],
    ['Received stock into the pharmacy', PHARMACY.name, 1],
    ['Dispensed a medicine', PHARMACY.name, 1],
    ['Issued a visit invoice', ACCOUNTS.name, 1],
    ['Booked an appointment', RECEPTION.name, 1],
    ['Added a staff account', ADMIN_NAME, 6],
  ];
  for (const [action, person, count] of entries) {
    await what.selectOption({ label: action });
    const kind = page.getByRole('cell', { name: action, exact: true });
    const who = page.getByRole('cell', { name: person, exact: true });
    if (count === 0) {
      await expect(kind.first()).toBeVisible();
      await expect(who.first()).toBeVisible();
    } else {
      await expect(kind).toHaveCount(count);
      await expect(who).toHaveCount(count);
    }
  }

  // Cleared, the log is longer than one page and holds every kind of entry.
  await what.selectOption({ label: 'Any action' });
  await expect(page.getByText(/Page 1 of ([2-9]|\d{2,})/)).toBeVisible();
});

test('the administrator sees the system status, and nobody else is offered it', async ({ page }) => {
  await signIn(page, ADMIN.email, ADMIN.own);
  await page.getByRole('link', { name: 'System status' }).click();
  await expect(page.getByRole('heading', { name: 'System status' })).toBeVisible();
  await expect(page.getByText('Last backup')).toBeVisible();
  await expect(page.getByText('Database version')).toBeVisible();
  await expect(page.getByText('Failed sign-ins')).toBeVisible();
  // A brand new system has had no backup yet; the page says so rather than hiding it.
  await expect(page.getByText('None recorded')).toBeVisible();
});

test('a receptionist is not offered the system status and cannot open it', async ({ page }) => {
  await signIn(page, RECEPTION.email, RECEPTION.own);
  await expect(page).toHaveURL(/\/dashboard/);
  await expect(page.getByRole('link', { name: 'System status' })).toHaveCount(0);
  await page.goto('/system');
  await expect(page).toHaveURL(/\/dashboard/);
});
