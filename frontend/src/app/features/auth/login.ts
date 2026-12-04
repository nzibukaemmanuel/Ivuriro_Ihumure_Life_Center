import { PasswordInput } from '../../shared/ui/password-input';
import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';

@Component({
  selector: 'app-login',
  imports: [ReactiveFormsModule, PasswordInput],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './login.html',
  styleUrl: './auth.scss',
})
export class Login {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);

  protected readonly form = inject(FormBuilder).nonNullable.group({
    email: ['', [Validators.required, Validators.email]],
    password: ['', Validators.required],
  });
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  protected submit(): void {
    if (this.form.invalid || this.busy()) {
      this.form.markAllAsTouched();
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    const { email, password } = this.form.getRawValue();
    this.auth.login(email.trim(), password).subscribe({
      next: (user) => void this.router.navigate([user.mustChangePassword ? '/change-password' : '/dashboard']),
      error: (e: unknown) => {
        this.busy.set(false);
        this.error.set(messageFor(e));
      },
    });
  }
}

function messageFor(e: unknown): string {
  if (e instanceof HttpErrorResponse) {
    if (e.status === 401) return 'Incorrect email or password, or the account is locked or inactive.';
    if (e.status === 429) return 'Too many attempts. Please wait a minute and try again.';
    if (e.status === 0) return 'Cannot reach the server. Check your connection.';
    if (e.status >= 500) return 'The server is not responding. Make sure the system is running, then try again.';
  }
  return 'Something went wrong. Please try again.';
}
