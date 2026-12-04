import { TestBed } from '@angular/core/testing';
import { FormControl } from '@angular/forms';
import { PasswordInput } from './password-input';

describe('PasswordInput', () => {
  function setup() {
    const control = new FormControl('', { nonNullable: true });
    const fixture = TestBed.createComponent(PasswordInput);
    fixture.componentRef.setInput('inputId', 'pw');
    fixture.componentRef.setInput('control', control);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    return { fixture, control, el, input: () => el.querySelector('input') as HTMLInputElement, toggle: () => el.querySelector('button.toggle') as HTMLButtonElement };
  }

  it('hides the password by default', () => {
    const { input, toggle } = setup();
    expect(input().type).toBe('password');
    expect(input().id).toBe('pw');
    expect(toggle().getAttribute('aria-label')).toBe('Show password');
    expect(toggle().getAttribute('aria-pressed')).toBe('false');
  });

  it('shows and hides it again with the button, without submitting a form', () => {
    const { fixture, input, toggle } = setup();
    expect(toggle().type).toBe('button');
    toggle().click();
    fixture.detectChanges();
    expect(input().type).toBe('text');
    expect(toggle().getAttribute('aria-label')).toBe('Hide password');
    toggle().click();
    fixture.detectChanges();
    expect(input().type).toBe('password');
  });

  it('keeps the typed value in the form control', () => {
    const { control, input } = setup();
    input().value = 'a long passphrase';
    input().dispatchEvent(new Event('input'));
    expect(control.value).toBe('a long passphrase');
  });
});
