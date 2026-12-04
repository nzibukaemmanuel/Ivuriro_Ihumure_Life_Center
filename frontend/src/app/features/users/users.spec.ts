import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { configure, menuAction, page } from '../patients/patients.testing';
import { Role, UserAccount } from './user.models';
import { UserForm } from './user-form';
import { UserService, generatePassword } from './user.service';
import { UsersList } from './users-list';

const ROLES: Role[] = [
  { code: 'ADMINISTRATOR', name: 'Administrator', description: 'Manages users', permissions: [] },
  { code: 'RECEPTIONIST', name: 'Receptionist', description: 'Registers patients', permissions: [] },
  { code: 'DOCTOR', name: 'Doctor', description: 'Treats patients', permissions: [] },
];
const RITA: UserAccount = {
  id: 'u1', email: 'rita@clinic.example', fullName: 'Rita Reception', status: 'ACTIVE', mustChangePassword: true,
  locked: false, roles: ['RECEPTIONIST'], lastLoginAt: null, createdAt: '2026-12-01T08:00:00Z', version: 1,
  staffNumber: 'STF-000002', phone: '+256700123456', nationalId: 'CM12345678ABCD', jobTitle: 'Front Desk Officer',
  department: 'Reception', professionalLicenseNumber: null,
};

describe('generatePassword', () => {
  it('is long enough and mixes letters, digits and a symbol', () => {
    for (let i = 0; i < 20; i++) {
      const p = generatePassword();
      expect(p.length).toBeGreaterThanOrEqual(12);
      expect(p).toMatch(/[A-Z]/);
      expect(p).toMatch(/[a-z]/);
      expect(p).toMatch(/\d/);
      expect(p).toMatch(/[!@#$%*?]/);
    }
    expect(generatePassword()).not.toBe(generatePassword());
  });
});

describe('UserService', () => {
  it('lists by name with the chosen filters, and sends an empty status as nothing', () => {
    configure([]);
    const service = TestBed.inject(UserService);
    const http = TestBed.inject(HttpTestingController);
    service.list({ search: ' rita ', status: '', page: 1, size: 20 }).subscribe();
    const req = http.expectOne((r) => r.url === '/api/v1/users');
    expect(req.request.params.get('search')).toBe('rita');
    expect(req.request.params.has('status')).toBe(false);
    expect(req.request.params.get('page')).toBe('1');
    req.flush(page([]));
  });
});

describe('UsersList', () => {
  function setup(permissions: string[], rows: UserAccount[] = [RITA]) {
    configure(permissions);
    TestBed.overrideProvider(AuthService, { useValue: { hasPermission: (p: string) => permissions.includes(p), user: () => ({ id: 'me' }) } });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(UsersList);
    fixture.detectChanges();
    http.expectOne('/api/v1/roles').flush(ROLES);
    http.expectOne((r) => r.url === '/api/v1/users').flush(page(rows));
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    const button = (text: string) => ([...el.querySelectorAll('button, a.btn')].find((b) => b.textContent?.trim().endsWith(text)) as HTMLElement | undefined) ?? menuAction(fixture, text);
    return { fixture, http, el, button };
  }

  it('shows each account with role names and flags', () => {
    const { el } = setup(['USER_READ', 'USER_WRITE']);
    const row = el.querySelector('tbody tr') as HTMLElement;
    expect(row.textContent).toContain('Rita Reception');
    expect(row.textContent).toContain('rita@clinic.example');
    expect(row.textContent).toContain('Receptionist');
    expect(row.textContent).toContain('STF-000002');
    expect(row.textContent).toContain('Front Desk Officer · Reception');
    expect(row.textContent).toContain('+256700123456');
    expect(row.textContent).not.toContain('CM12345678ABCD'); // the National ID is not shown in the list
    expect(row.textContent).toContain('must change password');
    expect(row.textContent).toContain('Never');
  });

  it('gives read-only viewers no way to add or change anyone', () => {
    const { el, button } = setup(['USER_READ']);
    expect(button('Add staff member')).toBeUndefined();
    expect(button('Edit')).toBeUndefined();
    expect(button('Deactivate')).toBeUndefined();
    expect(el.querySelector('tbody tr')).toBeTruthy();
  });

  it('does not let an administrator deactivate or reset their own account', () => {
    const { button } = setup(['USER_READ', 'USER_WRITE'], [{ ...RITA, id: 'me' }]);
    expect(button('Edit')).toBeTruthy();
    expect(button('Deactivate')).toBeUndefined();
    expect(button('Reset password')).toBeUndefined();
  });

  it('deactivates an account and reloads', () => {
    const { fixture, http, el, button } = setup(['USER_READ', 'USER_WRITE']);
    button('Deactivate')!.click();
    http.expectOne('/api/v1/users/u1/deactivate').flush({ ...RITA, status: 'DISABLED' });
    http.expectOne((r) => r.url === '/api/v1/users').flush(page([{ ...RITA, status: 'DISABLED' }]));
    fixture.detectChanges();
    expect(el.textContent).toContain('Rita Reception is deactivated');
    expect(button('Activate')).toBeTruthy();
  });

  it('explains a refused action, such as removing the last administrator', () => {
    const { fixture, http, el, button } = setup(['USER_READ', 'USER_WRITE']);
    button('Deactivate')!.click();
    http.expectOne('/api/v1/users/u1/deactivate').flush(
      { code: 'LAST_ADMINISTRATOR', message: 'There must always be one active administrator.' },
      { status: 409, statusText: 'Conflict' },
    );
    fixture.detectChanges();
    expect(el.querySelector('.banner.error')?.textContent).toContain('one active administrator');
  });

  it('resets a password with a generated temporary one and shows it once', () => {
    const { fixture, http, el, button } = setup(['USER_READ', 'USER_WRITE']);
    button('Reset password')!.click();
    fixture.detectChanges();
    const typed = (el.querySelector('#pw-u1') as HTMLInputElement).value;
    expect(typed.length).toBeGreaterThanOrEqual(12);
    (el.querySelector('form.reset') as HTMLFormElement).dispatchEvent(new Event('submit'));
    const req = http.expectOne('/api/v1/users/u1/reset-password');
    expect(req.request.body).toEqual({ temporaryPassword: typed });
    req.flush(null);
    http.expectOne((r) => r.url === '/api/v1/users').flush(page([RITA]));
    fixture.detectChanges();
    expect(el.querySelector('.banner.info')?.textContent).toContain(typed);
  });
});

describe('UserForm', () => {
  function setup(id?: string) {
    configure(['USER_READ', 'USER_WRITE']);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(UserForm);
    if (id) {
      fixture.componentRef.setInput('id', id);
    }
    fixture.detectChanges();
    http.expectOne('/api/v1/roles').flush(ROLES);
    const el = fixture.nativeElement as HTMLElement;
    const type = (selector: string, value: string) => {
      const input = el.querySelector(selector) as HTMLInputElement;
      input.value = value;
      input.dispatchEvent(new Event('input'));
    };
    const choose = (selector: string, value: string) => {
      const select = el.querySelector(selector) as HTMLSelectElement;
      select.value = value;
      select.dispatchEvent(new Event('change'));
    };
    const submit = () => (el.querySelector('form') as HTMLFormElement).dispatchEvent(new Event('submit'));
    const fillRequired = () => {
      choose('#jobTitle', 'Registered Nurse');
      choose('#department', 'Nursing');
      type('#phone', '0700 123 456');
      type('#nationalId', 'CM12345678ABCD');
    };
    return { fixture, http, el, type, choose, fillRequired, submit };
  }

  it('will not create an account without a name, a valid email and a role', () => {
    const { fixture, http, el, type, submit } = setup();
    fixture.detectChanges();
    submit();
    fixture.detectChanges();
    http.expectNone('/api/v1/users');
    expect(el.textContent).toContain('Full name is required');
    expect(el.textContent).toContain('Choose at least one role.');
    expect(el.textContent).toContain('Choose a job title');
    expect(el.textContent).toContain('Choose a department');
    expect(el.textContent).toContain('Phone is required');
    expect(el.textContent).toContain('National ID is required');

    type('#fullName', 'Nora Nurse');
    type('#email', 'not-an-email');
    submit();
    fixture.detectChanges();
    http.expectNone('/api/v1/users');
    expect(el.textContent).toContain('Enter a valid email address');
  });

  it('creates the account and shows the temporary password once', () => {
    const { fixture, http, el, type, fillRequired, submit } = setup();
    fixture.detectChanges();
    type('#fullName', ' Nora Nurse ');
    type('#email', 'nora@clinic.example');
    fillRequired();
    (el.querySelectorAll('.role input')[1] as HTMLInputElement).click(); // Receptionist
    const password = (el.querySelector('#temporaryPassword') as HTMLInputElement).value;
    submit();
    const req = http.expectOne((r) => r.method === 'POST' && r.url === '/api/v1/users');
    expect(req.request.body).toEqual({
      email: 'nora@clinic.example', fullName: 'Nora Nurse', temporaryPassword: password, roleCodes: ['RECEPTIONIST'],
      phone: '0700 123 456', nationalId: 'CM12345678ABCD', jobTitle: 'Registered Nurse', department: 'Nursing', professionalLicenseNumber: null,
    });
    req.flush({ ...RITA, id: 'u2', staffNumber: 'STF-000009' });
    fixture.detectChanges();
    expect(el.textContent).toContain('Account created for nora@clinic.example');
    expect(el.textContent).toContain('Staff number: STF-000009');
    expect(el.textContent).toContain(password);
  });

  it('offers proposed departments and job titles, and sends the chosen ones', () => {
    const { fixture, http, el, type, choose, submit } = setup();
    fixture.detectChanges();
    type('#fullName', 'Dr Daniel');
    type('#email', 'daniel@clinic.example');
    choose('#jobTitle', 'Medical Officer');
    type('#phone', '0700 123 456');
    type('#nationalId', 'cm12345678abcd');
    type('#professionalLicenseNumber', 'UMDPC/1234');
    choose('#department', 'Outpatient (OPD)');
    expect([...el.querySelectorAll('#jobTitle option')].map((o) => o.textContent?.trim())).toContain('Registered Nurse');
    expect(el.querySelector('#department option')?.textContent).toContain('Choose a department');
    (el.querySelectorAll('.role input')[2] as HTMLInputElement).click(); // Doctor
    submit();
    const req = http.expectOne((r) => r.method === 'POST' && r.url === '/api/v1/users');
    expect(req.request.body).toMatchObject({
      jobTitle: 'Medical Officer', department: 'Outpatient (OPD)', phone: '0700 123 456', nationalId: 'cm12345678abcd',
      professionalLicenseNumber: 'UMDPC/1234',
    });
    req.flush({ ...RITA, id: 'u3' });
  });

  it('will not send a National ID that is not 14 letters and digits', () => {
    const { fixture, http, el, type, submit } = setup();
    fixture.detectChanges();
    type('#fullName', 'Dr Daniel');
    type('#email', 'daniel@clinic.example');
    type('#nationalId', 'SHORT');
    (el.querySelectorAll('.role input')[2] as HTMLInputElement).click();
    submit();
    fixture.detectChanges();
    http.expectNone('/api/v1/users');
    expect(el.textContent).toContain('14 letters and digits');
  });

  it('shows a taken National ID next to that field', () => {
    const { fixture, http, el, type, fillRequired, submit } = setup();
    fixture.detectChanges();
    type('#fullName', 'Dr Daniel');
    type('#email', 'daniel@clinic.example');
    fillRequired();
    (el.querySelectorAll('.role input')[2] as HTMLInputElement).click();
    submit();
    http.expectOne((r) => r.method === 'POST').flush(
      { code: 'STAFF_NATIONAL_ID_TAKEN', message: 'Another staff account already has this National ID' },
      { status: 409, statusText: 'Conflict' },
    );
    fixture.detectChanges();
    expect(el.querySelector('#nationalId')?.parentElement?.textContent).toContain('already has this National ID');
  });

  it('shows the server reason when the email is taken', () => {
    const { fixture, http, el, type, fillRequired, submit } = setup();
    fixture.detectChanges();
    type('#fullName', 'Nora Nurse');
    type('#email', 'rita@clinic.example');
    fillRequired();
    (el.querySelectorAll('.role input')[1] as HTMLInputElement).click();
    submit();
    http.expectOne((r) => r.method === 'POST').flush(
      { code: 'USER_EMAIL_TAKEN', message: 'An account with this email already exists.' },
      { status: 409, statusText: 'Conflict' },
    );
    fixture.detectChanges();
    expect(el.querySelector('.banner.error')?.textContent).toContain('already exists');
  });

  it('edits name and roles of an existing account without touching email or password', () => {
    const { fixture, http, el, type, submit } = setup('u1');
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    http.expectOne('/api/v1/users/u1').flush(RITA);
    fixture.detectChanges();
    expect(el.querySelector('#temporaryPassword')).toBeNull();
    expect((el.querySelector('#email') as HTMLInputElement).disabled).toBe(true);
    expect((el.querySelectorAll('.role input')[1] as HTMLInputElement).checked).toBe(true);
    expect((el.querySelector('#jobTitle') as HTMLInputElement).value).toBe('Front Desk Officer');
    expect((el.querySelector('#nationalId') as HTMLInputElement).value).toBe('CM12345678ABCD');
    expect(el.textContent).toContain('STF-000002');

    type('#fullName', 'Rita R. Reception');
    (el.querySelectorAll('.role input')[2] as HTMLInputElement).click(); // add Doctor
    submit();
    const req = http.expectOne('/api/v1/users/u1');
    expect(req.request.method).toBe('PUT');
    expect(req.request.body).toEqual({
      fullName: 'Rita R. Reception', roleCodes: ['RECEPTIONIST', 'DOCTOR'], phone: '+256700123456', nationalId: 'CM12345678ABCD',
      jobTitle: 'Front Desk Officer', department: 'Reception', professionalLicenseNumber: null,
    });
    req.flush(RITA);
    expect(navigate).toHaveBeenCalledWith(['/users']);
  });
});
