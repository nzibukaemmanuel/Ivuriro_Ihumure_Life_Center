import { PAGE_SIZE } from '../../core/paging';
import { Loading } from '../../shared/ui/loading';
import { PageSizeSelect } from '../../shared/ui/page-size';
import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { Observable, debounceTime, distinctUntilChanged } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { RowMenu, RowMenuItem } from '../../shared/ui/row-menu';
import { StatusPill } from '../../shared/ui/status-pill';
import { Page } from '../patients/patient.models';
import { describeError } from '../patients/patient.service';
import { Role, UserAccount, UserStatus } from './user.models';
import { UserService, generatePassword } from './user.service';


/** Staff accounts: find, edit roles, deactivate or re-activate, and issue a new temporary password. */
@Component({
  selector: 'app-users-list',
  imports: [Loading, ReactiveFormsModule, DatePipe, StatusPill, RowMenu, RouterLink, PageSizeSelect],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './users-list.html',
  styleUrls: ['../patients/patients.scss', './users.scss'],
})
export class UsersList {
  private readonly users = inject(UserService);
  protected readonly auth = inject(AuthService);

  protected readonly search = new FormControl('', { nonNullable: true });
  protected readonly status = signal<UserStatus | ''>('');
  protected readonly from = signal('');
  protected readonly to = signal('');
  protected readonly page = signal(0);
  protected readonly size = signal(PAGE_SIZE);
  protected readonly result = signal<Page<UserAccount> | null>(null);
  protected readonly roles = signal<Role[]>([]);
  protected readonly loading = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly notice = signal<string | null>(null);
  protected readonly working = signal<string | null>(null);

  protected readonly resetting = signal<string | null>(null);
  protected readonly password = new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.minLength(12)] });
  private readonly roleNames = computed(() => new Map(this.roles().map((r) => [r.code, r.name])));

  constructor() {
    this.search.valueChanges
      .pipe(debounceTime(300), distinctUntilChanged(), takeUntilDestroyed(inject(DestroyRef)))
      .subscribe(() => {
        this.page.set(0);
        this.load();
      });
    this.users.roles().subscribe({ next: (r) => this.roles.set(r), error: () => this.roles.set([]) });
    this.load();
  }

  protected load(): void {
    this.loading.set(true);
    this.error.set(null);
    this.users.list({ search: this.search.value, status: this.status(), page: this.page(), size: this.size(), createdFrom: this.from() || undefined, createdTo: this.to() || undefined }).subscribe({
      next: (p) => {
        this.result.set(p);
        this.loading.set(false);
      },
      error: (e: unknown) => {
        this.loading.set(false);
        this.error.set(describeError(e, 'Could not load the staff list.'));
      },
    });
  }

  protected setStatus(value: string): void {
    this.status.set(value as UserStatus | '');
    this.page.set(0);
    this.load();
  }

  protected setRange(which: 'from' | 'to', value: string): void {
    (which === 'from' ? this.from : this.to).set(value);
    this.page.set(0);
    this.load();
  }

protected setSize(n: number): void {
    this.size.set(n);
    this.page.set(0);
    this.load();
  }

  protected go(delta: number): void {
    this.page.update((p) => p + delta);
    this.load();
  }

  protected roleLabel(code: string): string {
    return this.roleNames().get(code) ?? code;
  }

  /** What the signed-in person may do with this account: nothing without USER_WRITE, and never to themselves. */
  protected menu(u: UserAccount): RowMenuItem[] {
    if (!this.auth.hasPermission('USER_WRITE')) return [];
    const items: RowMenuItem[] = [{ label: 'Edit', link: ['/users', u.id, 'edit'] }];
    if (!this.isMe(u)) {
      items.push({ label: 'Reset password', action: () => this.startReset(u), disabled: this.working() === u.id });
      items.push({ label: u.status === 'ACTIVE' ? 'Deactivate' : 'Activate', action: () => this.toggle(u), danger: u.status === 'ACTIVE', disabled: this.working() === u.id });
    }
    return items;
  }

  protected isMe(u: UserAccount): boolean {
    return this.auth.user()?.id === u.id;
  }

  protected toggle(u: UserAccount): void {
    const disabling = u.status === 'ACTIVE';
    this.act(
      u,
      disabling ? this.users.deactivate(u.id) : this.users.activate(u.id),
      disabling ? `${u.fullName} is deactivated and signed out everywhere.` : `${u.fullName} is active again.`,
    );
  }

  protected startReset(u: UserAccount): void {
    this.password.reset(generatePassword());
    this.resetting.set(u.id);
  }

  protected newPassword(): void {
    this.password.setValue(generatePassword());
  }

  protected confirmReset(u: UserAccount): void {
    if (this.password.invalid) {
      this.password.markAsTouched();
      return;
    }
    const shown = this.password.value;
    this.working.set(u.id);
    this.error.set(null);
    this.notice.set(null);
    this.users.resetPassword(u.id, shown).subscribe({
      next: () => {
        this.working.set(null);
        this.resetting.set(null);
        this.notice.set(`Temporary password for ${u.fullName}: ${shown}. Give it to them in person; they must change it at first sign-in.`);
        this.load();
      },
      error: (e: unknown) => {
        this.working.set(null);
        this.error.set(describeError(e));
      },
    });
  }

  private act(u: UserAccount, call: Observable<UserAccount>, success: string): void {
    this.working.set(u.id);
    this.error.set(null);
    this.notice.set(null);
    call.subscribe({
      next: () => {
        this.working.set(null);
        this.notice.set(success);
        this.load();
      },
      error: (e: unknown) => {
        this.working.set(null);
        this.error.set(describeError(e));
      },
    });
  }
}
