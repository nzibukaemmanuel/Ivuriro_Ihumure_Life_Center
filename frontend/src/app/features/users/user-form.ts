import { ChangeDetectionStrategy, Component, effect, inject, input, signal, untracked } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { describeError } from '../patients/patient.service';
import { Role } from './user.models';
import { UserService, generatePassword } from './user.service';

/** Add a staff member (`/users/new`) or change a member's name and roles (`/users/:id/edit`). */
@Component({
  selector: 'app-user-form',
  imports: [ReactiveFormsModule, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './user-form.html',
  styleUrls: ['../patients/patients.scss', './users.scss'],
})
export class UserForm {
  private readonly users = inject(UserService);
  private readonly router = inject(Router);

  readonly id = input<string>();

  protected readonly roles = signal<Role[]>([]);
  protected readonly selected = signal<string[]>([]);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly rolesTouched = signal(false);
  protected readonly created = signal<{ email: string; password: string } | null>(null);

  protected readonly form = new FormGroup({
    email: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.email, Validators.maxLength(254)] }),
    fullName: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(150)] }),
    temporaryPassword: new FormControl(generatePassword(), { nonNullable: true, validators: [Validators.required, Validators.minLength(12)] }),
  });

  constructor() {
    this.users.roles().subscribe({
      next: (r) => this.roles.set(r),
      error: (e: unknown) => this.error.set(describeError(e, 'Could not load the roles.')),
    });
    effect(() => {
      const id = this.id();
      if (id) {
        untracked(() => this.load(id));
      }
    });
  }

  protected get editing(): boolean {
    return this.id() !== undefined;
  }

  private load(id: string): void {
    this.form.controls.temporaryPassword.disable();
    this.form.controls.email.disable();
    this.users.get(id).subscribe({
      next: (u) => {
        this.form.patchValue({ email: u.email, fullName: u.fullName });
        this.selected.set(u.roles);
      },
      error: (e: unknown) => this.error.set(describeError(e, 'Could not load this account.')),
    });
  }

  protected has(code: string): boolean {
    return this.selected().includes(code);
  }

  protected toggle(code: string, on: boolean): void {
    this.rolesTouched.set(true);
    this.selected.update((s) => (on ? [...s.filter((c) => c !== code), code] : s.filter((c) => c !== code)));
  }

  protected newPassword(): void {
    this.form.controls.temporaryPassword.setValue(generatePassword());
  }

  protected problem(name: 'email' | 'fullName' | 'temporaryPassword', text: string): string | null {
    const c = this.form.controls[name];
    return c.invalid && (c.touched || c.dirty) ? text : null;
  }

  protected submit(): void {
    this.rolesTouched.set(true);
    if (this.form.invalid || this.selected().length === 0) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    this.busy.set(true);
    this.error.set(null);
    if (this.editing) {
      this.users.update(this.id()!, { fullName: v.fullName.trim(), roleCodes: this.selected() }).subscribe({
        next: () => void this.router.navigate(['/users']),
        error: (e: unknown) => this.fail(e),
      });
    } else {
      this.users
        .create({ email: v.email.trim(), fullName: v.fullName.trim(), temporaryPassword: v.temporaryPassword, roleCodes: this.selected() })
        .subscribe({
          next: () => {
            this.busy.set(false);
            this.created.set({ email: v.email.trim(), password: v.temporaryPassword });
          },
          error: (e: unknown) => this.fail(e),
        });
    }
  }

  private fail(e: unknown): void {
    this.busy.set(false);
    this.error.set(describeError(e));
  }
}
