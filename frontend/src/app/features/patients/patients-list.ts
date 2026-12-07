import { PAGE_SIZE } from '../../core/paging';
import { Loading } from '../../shared/ui/loading';
import { PageSizeSelect } from '../../shared/ui/page-size';
import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { debounceTime, distinctUntilChanged } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { Avatar } from '../../shared/ui/avatar';
import { RowMenu, RowMenuItem } from '../../shared/ui/row-menu';
import { StatusPill } from '../../shared/ui/status-pill';
import { Page, PatientQuery, PatientStatus, PatientSummary } from './patient.models';
import { PatientService, describeError } from './patient.service';


@Component({
  selector: 'app-patients-list',
  imports: [Loading, ReactiveFormsModule, DatePipe, RouterLink, Avatar, StatusPill, RowMenu, PageSizeSelect],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './patients-list.html',
  styleUrls: ['./patients.scss', './patients-list.scss'],
})
export class PatientsList {
  private readonly patients = inject(PatientService);
  protected readonly auth = inject(AuthService);

  protected readonly search = new FormControl('', { nonNullable: true });
  protected readonly status = signal<PatientStatus>('ACTIVE');
  protected readonly registeredFrom = signal('');
  protected readonly registeredTo = signal('');
  protected readonly page = signal(0);
  protected readonly size = signal(PAGE_SIZE);
  protected readonly result = signal<Page<PatientSummary> | null>(null);
  protected readonly loading = signal(false);
  protected readonly error = signal<string | null>(null);

  constructor() {
    const initial = inject(ActivatedRoute).snapshot.queryParamMap.get('search');
    if (initial) this.search.setValue(initial, { emitEvent: false });
    this.search.valueChanges
      .pipe(debounceTime(300), distinctUntilChanged(), takeUntilDestroyed(inject(DestroyRef)))
      .subscribe(() => {
        this.page.set(0);
        this.load();
      });
    this.load();
  }

  protected setStatus(value: string): void {
    this.status.set(value === 'ARCHIVED' ? 'ARCHIVED' : 'ACTIVE');
    this.page.set(0);
    this.load();
  }

  protected setRange(which: 'from' | 'to', value: string): void {
    (which === 'from' ? this.registeredFrom : this.registeredTo).set(value);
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

  protected from(): number {
    const r = this.result();
    return r && r.totalElements > 0 ? r.page * r.size + 1 : 0;
  }

  protected to(): number {
    const r = this.result();
    return r ? r.page * r.size + r.content.length : 0;
  }

  protected load(): void {
    const query: PatientQuery = {
      search: this.search.value,
      status: this.status(),
      page: this.page(),
      size: this.size(),
      registeredFrom: this.registeredFrom() || undefined,
      registeredTo: this.registeredTo() || undefined,
    };
    this.loading.set(true);
    this.error.set(null);
    this.patients.search(query).subscribe({
      next: (r) => {
        this.result.set(r);
        this.loading.set(false);
      },
      error: (e: unknown) => {
        this.loading.set(false);
        this.error.set(describeError(e, 'Could not load patients.'));
      },
    });
  }

  /** Open the record for anyone who can see this list; edit and billing only for those allowed. */
  protected menu(p: PatientSummary): RowMenuItem[] {
    const items: RowMenuItem[] = [{ label: 'Open record', link: ['/patients', p.id] }];
    if (p.status === 'ACTIVE' && this.auth.hasPermission('PATIENT_WRITE')) items.push({ label: 'Edit details', link: ['/patients', p.id, 'edit'] });
    if (this.auth.hasPermission('BILLING_READ')) items.push({ label: 'Billing account', link: ['/billing/patients', p.id] });
    return items;
  }

  protected fullName(p: PatientSummary): string {
    return `${p.firstName} ${p.lastName}`;
  }
}
