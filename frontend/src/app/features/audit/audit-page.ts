import { DatePipe } from '@angular/common';
import { PAGE_SIZE } from '../../core/paging';
import { PageSizeSelect } from '../../shared/ui/page-size';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { addDays, clinicDate, clinicTime, todayInClinic } from '../../core/clinic-time';
import { ExportFormat, downloadTable, exportName } from '../../shared/export';
import { ExportMenu } from '../../shared/ui/export-menu';
import { Page } from '../patients/patient.models';
import { describeError } from '../patients/patient.service';
import { AuditEntry, AuditFilterOptions, AuditQuery } from './audit.models';
import { AuditService, actionLabel, detailPairs } from './audit.service';

const EXPORT_ROWS = 100;

/** The record of what happened in the system: who did what, to what, when and from where. Read-only. */
@Component({
  selector: 'app-audit-page',
  imports: [DatePipe, ExportMenu, PageSizeSelect],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './audit-page.html',
  styleUrls: ['../patients/patients.scss', '../users/users.scss', './audit.scss'],
})
export class AuditPage {
  private readonly audit = inject(AuditService);

  protected readonly actorId = signal('');
  protected readonly action = signal('');
  protected readonly entityType = signal('');
  /** The last seven days by default, so the first screen is recent activity rather than everything ever. */
  protected readonly from = signal(addDays(todayInClinic(), -6));
  protected readonly to = signal(todayInClinic());
  protected readonly page = signal(0);
  protected readonly size = signal(PAGE_SIZE);
  protected readonly result = signal<Page<AuditEntry> | null>(null);
  protected readonly options = signal<AuditFilterOptions>({ actions: [], entityTypes: [], actors: [] });
  protected readonly loading = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly open = signal<string | null>(null);

  protected readonly label = actionLabel;
  protected readonly pairs = detailPairs;

  constructor() {
    this.audit.options().subscribe({ next: (o) => this.options.set(o), error: () => undefined });
    this.load();
  }

  private query(page: number, size: number): AuditQuery {
    return {
      actorId: this.actorId() || undefined,
      action: this.action() || undefined,
      entityType: this.entityType() || undefined,
      from: this.from() || undefined,
      to: this.to() || undefined,
      page,
      size,
    };
  }

  protected load(): void {
    if (this.from() && this.to() && this.from() > this.to()) {
      this.error.set('"From" must not be after "To".');
      return;
    }
    this.loading.set(true);
    this.error.set(null);
    this.audit.list(this.query(this.page(), this.size())).subscribe({
      next: (p) => {
        this.result.set(p);
        this.loading.set(false);
      },
      error: (e: unknown) => {
        this.loading.set(false);
        this.error.set(describeError(e, 'Could not load the audit log.'));
      },
    });
  }

  protected set(which: 'actorId' | 'action' | 'entityType' | 'from' | 'to', value: string): void {
    this[which].set(value);
    this.page.set(0);
    this.load();
  }

  protected clear(): void {
    this.actorId.set('');
    this.action.set('');
    this.entityType.set('');
    this.from.set('');
    this.to.set('');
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

  protected toggle(id: string): void {
    this.open.update((o) => (o === id ? null : id));
  }

  protected who(e: AuditEntry): string {
    return e.actorName ?? (e.actorId ? 'Removed account' : 'System');
  }

  protected when(e: AuditEntry): string {
    return `${clinicDate(e.occurredAt)} ${clinicTime(e.occurredAt)}`;
  }

  /** Exports the newest matching entries (up to 100), not just the page on screen. */
  protected exportRows(format: ExportFormat): void {
    this.audit.list(this.query(0, EXPORT_ROWS)).subscribe({
      next: (p) => {
        const rows = p.content.map((e) => [
          this.when(e), this.who(e), actionLabel(e.action), e.entityType ?? '', e.entityId ?? '', e.ipAddress ?? '', detailPairs(e.details).join('; '),
        ]);
        void downloadTable(format, exportName('audit-log'), ['When', 'Who', 'What', 'Record type', 'Record', 'IP address', 'Details'], rows);
      },
      error: (e: unknown) => this.error.set(describeError(e, 'Could not export the audit log.')),
    });
  }
}
