import { DatePipe } from '@angular/common';
import { Loading } from '../../shared/ui/loading';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { Observable } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { ExportFormat, downloadTable, exportName } from '../../shared/export';
import { stamp } from '../../shared/csv';
import { EMPTY_FILTER, ListFilter, ListFilterValue, filterRows } from '../../shared/ui/list-filter';
import { RowMenu, RowMenuItem } from '../../shared/ui/row-menu';
import { StatusPill } from '../../shared/ui/status-pill';
import { describeError } from '../patients/patient.service';
import { LAB_STATUS_LABELS, LAB_STATUS_TONES, LabOrder, flagLabel, flagTone, resultText } from './lab.models';
import { LabService } from './lab.service';

/** The laboratory's work: open orders, urgent first, and what to do with each depends on what the user may do. */
@Component({
  selector: 'app-lab-worklist',
  imports: [Loading, ReactiveFormsModule, DatePipe, StatusPill, RowMenu, ListFilter],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './lab-worklist.html',
  styleUrls: ['../patients/patients.scss', '../users/users.scss', './lab.scss'],
})
export class LabWorklist {
  private readonly lab = inject(LabService);
  protected readonly auth = inject(AuthService);

  protected readonly view = signal<'open' | 'verified'>('open');
  protected readonly orders = signal<LabOrder[] | null>(null);
  protected readonly filter = signal<ListFilterValue>(EMPTY_FILTER);
  protected readonly shown = computed(() =>
    filterRows(this.orders() ?? [], this.filter(),
      (o) => `${o.patient.fullName} ${o.patient.patientNumber} ${o.test.name} ${o.test.code} ${LAB_STATUS_LABELS[o.status]} ${o.orderedBy ?? ''} ${o.clinicalNote ?? ''}`,
      (o) => o.orderedAt));
  protected readonly loading = signal(false);
  protected readonly working = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly notice = signal<string | null>(null);
  protected readonly entering = signal<string | null>(null);

  protected readonly value = new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(200)] });
  protected readonly abnormal = new FormControl(false, { nonNullable: true });
  protected readonly comment = new FormControl('', { nonNullable: true, validators: [Validators.maxLength(500)] });

  protected readonly statusLabels = LAB_STATUS_LABELS;
  protected readonly statusTones = LAB_STATUS_TONES;
  protected readonly flagLabel = flagLabel;
  protected readonly flagTone = flagTone;
  protected readonly resultText = resultText;

  constructor() {
    this.load();
  }

  /** Reloads the list; {@code keepError} leaves a message about a failed action on screen. */
  protected load(keepError = false): void {
    this.loading.set(true);
    if (!keepError) this.error.set(null);
    this.lab.worklist(this.view() === 'verified' ? 'VERIFIED' : null).subscribe({
      next: (list) => {
        this.orders.set(list);
        this.loading.set(false);
      },
      error: (e: unknown) => {
        this.loading.set(false);
        this.error.set(describeError(e, 'Could not load the lab work.'));
      },
    });
  }

  protected show(view: 'open' | 'verified'): void {
    this.view.set(view);
    this.entering.set(null);
    this.load();
  }

  protected menu(o: LabOrder): RowMenuItem[] {
    const busy = this.working();
    const items: RowMenuItem[] = [];
    if (o.status === 'ORDERED' && this.auth.hasPermission('LAB_COLLECT')) {
      items.push({ label: 'Specimen collected', action: () => this.collect(o), disabled: busy });
    }
    if ((o.status === 'COLLECTED' || o.status === 'RESULTED') && this.auth.hasPermission('LAB_RESULT')) {
      items.push({ label: o.status === 'RESULTED' ? 'Correct result' : 'Enter result', action: () => this.startResult(o), disabled: busy });
    }
    if (o.status === 'RESULTED' && this.auth.hasPermission('LAB_VERIFY')) {
      items.push({ label: 'Verify result', action: () => this.verify(o), disabled: busy });
    }
    return items;
  }

  protected startResult(o: LabOrder): void {
    this.value.reset(o.result?.value ?? '');
    this.abnormal.reset(o.result?.flag === 'ABNORMAL');
    this.comment.reset(o.result?.comment ?? '');
    this.entering.set(o.id);
  }

  protected saveResult(o: LabOrder): void {
    if (this.value.invalid || this.comment.invalid) {
      this.value.markAsTouched();
      return;
    }
    this.run(this.lab.result(o, this.value.value.trim(), this.abnormal.value, this.comment.value.trim() || null),
      `Result entered for ${o.test.name}. It still needs to be verified.`, () => this.entering.set(null));
  }

  protected collect(o: LabOrder): void {
    this.run(this.lab.collect(o), `Specimen recorded for ${o.test.name} (${o.patient.fullName}).`);
  }

  protected verify(o: LabOrder): void {
    this.run(this.lab.verify(o), `${o.test.name} for ${o.patient.fullName} is verified.`);
  }

  private run(call: Observable<LabOrder>, success: string, after?: () => void): void {
    this.working.set(true);
    this.error.set(null);
    this.notice.set(null);
    call.subscribe({
      next: () => {
        this.working.set(false);
        this.notice.set(success);
        after?.();
        this.load();
      },
      error: (e: unknown) => {
        this.working.set(false);
        this.error.set(describeError(e, 'That did not work.'));
        this.load(true);
      },
    });
  }
  /** Saves the rows now on screen (after any search or dates) as a spreadsheet. */
  protected exportRows(format: ExportFormat): void {
    void downloadTable(format, exportName('lab-orders'), ['Ordered', 'Patient number', 'Patient', 'Test', 'Priority', 'Status', 'Result', 'Ordered by'],
      this.shown().map((o) => [stamp(o.orderedAt), o.patient.patientNumber, o.patient.fullName, o.test.name, o.priority, LAB_STATUS_LABELS[o.status], resultText(o), o.orderedBy]));
  }
}
