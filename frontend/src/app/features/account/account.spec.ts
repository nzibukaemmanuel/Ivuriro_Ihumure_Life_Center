import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { Header } from '../../layout/header/header';
import { HelpPage, PrivacyPage, TermsPage } from '../info/info-pages';
import { configure } from '../patients/patients.testing';
import { AuthService } from '../../core/auth/auth.service';
import { AccountSettings } from './account-settings';

const ME = { id: 'u1', email: 'rose@clinic.example', fullName: 'Rose Namukasa', mustChangePassword: false, roles: ['RECEPTIONIST'], permissions: [] };

describe('AccountSettings', () => {
  function setup() {
    configure([]);
    TestBed.overrideProvider(AuthService, {
      useValue: { hasPermission: () => false, user: () => ME, changePassword: vi.fn() },
    });
    const fixture = TestBed.createComponent(AccountSettings);
    fixture.detectChanges();
    const auth = TestBed.inject(AuthService) as unknown as { changePassword: ReturnType<typeof vi.fn> };
    const el = fixture.nativeElement as HTMLElement;
    const fill = (id: string, v: string) => {
      const i = el.querySelector('#' + id) as HTMLInputElement;
      i.value = v;
      i.dispatchEvent(new Event('input'));
    };
    const submit = () => (el.querySelector('form') as HTMLFormElement).dispatchEvent(new Event('submit'));
    return { fixture, auth, el, fill, submit };
  }

  it('shows who the person is', () => {
    const { el } = setup();
    expect(el.textContent).toContain('Rose Namukasa');
    expect(el.textContent).toContain('rose@clinic.example');
    expect(el.textContent).toContain('Receptionist');
  });

  it('refuses a short password and a confirmation that differs, without calling the server', () => {
    const { fixture, auth, el, fill, submit } = setup();
    fill('acc-current', 'old password here');
    fill('acc-new', 'short');
    fill('acc-confirm', 'short');
    submit();
    fixture.detectChanges();
    expect(auth.changePassword).not.toHaveBeenCalled();
    expect(el.textContent).toContain('12 to 128');
    fill('acc-new', 'a brand new passphrase');
    fill('acc-confirm', 'something else entirely');
    submit();
    fixture.detectChanges();
    expect(el.querySelector('[role=alert]')?.textContent).toContain('not the same');
    expect(auth.changePassword).not.toHaveBeenCalled();
  });

  it('changes the password and confirms', async () => {
    const { fixture, auth, el, fill, submit } = setup();
    const { of } = await import('rxjs');
    auth.changePassword.mockReturnValue(of(ME));
    fill('acc-current', 'old password here');
    fill('acc-new', 'a brand new passphrase');
    fill('acc-confirm', 'a brand new passphrase');
    submit();
    fixture.detectChanges();
    expect(auth.changePassword).toHaveBeenCalledWith('old password here', 'a brand new passphrase');
    expect(el.querySelector('[role=status]')?.textContent).toContain('has been changed');
    expect((el.querySelector('#acc-new') as HTMLInputElement).value).toBe('');
  });

  it('shows the reason when the current password is wrong', async () => {
    const { fixture, auth, el, fill, submit } = setup();
    const { throwError } = await import('rxjs');
    auth.changePassword.mockReturnValue(throwError(() => ({ status: 400 })));
    fill('acc-current', 'wrong one here');
    fill('acc-new', 'a brand new passphrase');
    fill('acc-confirm', 'a brand new passphrase');
    submit();
    fixture.detectChanges();
    expect(el.querySelector('[role=alert]')?.textContent).toContain('Could not change the password');
  });
});

describe('Account menu in the header', () => {
  function setup() {
    configure([]);
    const fixture = TestBed.createComponent(Header);
    fixture.componentRef.setInput('user', { name: 'Rose Namukasa', role: 'Receptionist' });
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    return { fixture, el, button: () => el.querySelector('button.user') as HTMLButtonElement };
  }

  it('opens, offers the account choices, and goes where asked', () => {
    const { fixture, el, button } = setup();
    const seen: unknown[] = [];
    fixture.componentInstance.navigate.subscribe((t) => seen.push(t));
    button().click();
    fixture.detectChanges();
    const items = Array.from(el.querySelectorAll<HTMLElement>('.account [role=menuitem]'));
    expect(items.map((i) => i.textContent?.trim())).toEqual(['account_circleMy account', 'keyChange password', 'helpHelp', 'logoutSign out']);
    items[1].click();
    fixture.detectChanges();
    expect(seen).toEqual([{ url: '/settings', fragment: 'password' }]);
    expect(el.querySelector('.account .menu')).toBeNull();
  });

  it('signs out from the menu', () => {
    const { fixture, el, button } = setup();
    let out = 0;
    fixture.componentInstance.signOut.subscribe(() => out++);
    button().click();
    fixture.detectChanges();
    (el.querySelector('.account .out') as HTMLElement).click();
    expect(out).toBe(1);
  });
});

describe('Help, Privacy and Terms', () => {
  it('are real pages, and the legal ones say they are drafts', () => {
    configure([]);
    for (const [cmp, text, draft] of [[HelpPage, 'Reception', false], [PrivacyPage, 'Your rights', true], [TermsPage, 'Your responsibilities', true]] as const) {
      const f = TestBed.createComponent(cmp);
      f.detectChanges();
      const el = f.nativeElement as HTMLElement;
      expect(el.textContent).toContain(text);
      expect(!!el.querySelector('.draft')).toBe(draft);
    }
    expect(TestBed.inject(Router)).toBeTruthy();
    expect(TestBed.inject(HttpTestingController)).toBeTruthy();
  });
});
