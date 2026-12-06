import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { AuthService } from '../../core/auth/auth.service';
import { ThemeService } from '../../core/theme/theme.service';
import { PasswordInput } from '../../shared/ui/password-input';
import { describeError } from '../patients/patient.service';

/** The signed-in person's own account: who they are, how the screen looks, and their password. */
@Component({
  selector: 'app-account-settings',
  imports: [ReactiveFormsModule, PasswordInput],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './account-settings.html',
  styleUrls: ['../patients/patients.scss', '../users/users.scss', './account-settings.scss'],
})
export class AccountSettings {
  protected readonly auth = inject(AuthService);
  protected readonly theme = inject(ThemeService);

  protected readonly busy = signal(false);
  protected readonly notice = signal<string | null>(null);
  protected readonly error = signal<string | null>(null);

  protected readonly form = new FormGroup({
    currentPassword: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
    newPassword: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.minLength(12), Validators.maxLength(128)] }),
    confirm: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
  });

  protected roleLabel(code: string): string {
    return code.charAt(0) + code.slice(1).toLowerCase().replaceAll('_', ' ');
  }

  protected submit(): void {
    this.notice.set(null);
    this.error.set(null);
    const { currentPassword, newPassword, confirm } = this.form.getRawValue();
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    if (newPassword !== confirm) {
      this.error.set('The new password and its confirmation are not the same.');
      return;
    }
    if (newPassword === currentPassword) {
      this.error.set('Choose a password different from the current one.');
      return;
    }
    this.busy.set(true);
    this.auth.changePassword(currentPassword, newPassword).subscribe({
      next: () => {
        this.busy.set(false);
        this.form.reset({ currentPassword: '', newPassword: '', confirm: '' });
        this.notice.set('Your password has been changed. Other devices have been signed out.');
      },
      error: (e: unknown) => {
        this.busy.set(false);
        this.error.set(describeError(e, 'Could not change the password. Check the current password and try again.'));
      },
    });
  }
}
