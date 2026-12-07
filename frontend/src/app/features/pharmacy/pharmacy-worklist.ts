import { DatePipe } from '@angular/common';
import { Loading } from '../../shared/ui/loading';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { ExportFormat, downloadTable, exportName } from '../../shared/export';
import { stamp } from '../../shared/csv';
import { EMPTY_FILTER, ListFilter, ListFilterValue, filterRows } from '../../shared/ui/list-filter';
import { RowMenu, RowMenuItem } from '../../shared/ui/row-menu';
import { StatusPill } from '../../shared/ui/status-pill';
import { describeError } from '../patients/patient.service';
import {
  ITEM_STATUS_LABELS, ITEM_STATUS_TONES, Prescription, PrescriptionItem, directions, drugLabel,
} from './pharmacy.models';
import { PharmacyService } from './pharmacy.service';

interface Line {
  rx: Prescription;
  item: PrescriptionItem;
}

/** Medicines waiting to be dispensed, oldest first. Each line is one medicine for one patient. */
@Component({
  selector: 'app-pharmacy-worklist',
  imports: [Loading, ListFilter, DatePipe, RouterLink, StatusPill, RowMenu],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './pharmacy-worklist.html',
  styleUrls: ['../patients/patients.scss', '../users/users.scss', './pharmacy.scss'],
})
export class PharmacyWorklist {
  private readonly pharmacy = inject(PharmacyService);
  protected readonly auth = inject(AuthService);

  protected readonly finished = signal(false);
  protected readonly prescriptions = signal<Prescription[] | null>(null);
  protected readonly filter = signal<ListFilterValue>(EMPTY_FILTER);
  protected readonly shown = computed(() =>
    filterRows(this.lines() ?? [], this.filter(),
      (l) => `${l.rx.patient.fullName} ${l.rx.patient.patientNumber} ${drugLabel(l.item.drug)} ${l.rx.prescribedBy ?? ''} ${ITEM_STATUS_LABELS[l.item.status]}`,
      (l) => l.rx.createdAt));
  protected readonly loading = signal(false);
  protected readonly working = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly notice = signal<string | null>(null);

  /** Open view: only what still needs dispensing. Finished view: everything on those prescriptions. */
  protected readonly lines = computed<Line[] | null>(() => {
    const list = this.prescriptions();
    if (!list) return null;
    return list.flatMap((rx) => rx.items.filter((i) => this.finished() || i.status === 'PENDING').map((item) => ({ rx, item })));
  });

  protected readonly label = drugLabel;
  protected readonly directions = directions;
  protected readonly statusLabels = ITEM_STATUS_LABELS;
  protected readonly statusTones = ITEM_STATUS_TONES;

  constructor() {
    this.load();
  }

  protected load(keepMessages = false): void {
    this.loading.set(true);
    if (!keepMessages) {
      this.error.set(null);
    }
    this.pharmacy.prescriptions(this.finished()).subscribe({
      next: (list) => {
        this.prescriptions.set(list);
        this.loading.set(false);
      },
      error: (e: unknown) => {
        this.loading.set(false);
        this.error.set(describeError(e, 'Could not load the prescriptions.'));
      },
    });
  }

  protected show(finished: boolean): void {
    this.finished.set(finished);
    this.notice.set(null);
    this.load();
  }

  protected menu(line: Line): RowMenuItem[] {
    const items: RowMenuItem[] = [];
    if (line.item.status === 'PENDING' && this.auth.hasPermission('PHARMACY_DISPENSE')) {
      items.push({ label: 'Dispense', action: () => this.dispense(line), disabled: this.working() });
    }
    return items;
  }

  protected dispense(line: Line): void {
    this.working.set(true);
    this.error.set(null);
    this.notice.set(null);
    this.pharmacy.dispense(line.item.id).subscribe({
      next: (rx) => {
        this.working.set(false);
        const done = rx.items.find((i) => i.id === line.item.id);
        const from = done?.batches.map((b) => `batch ${b.batchNumber} (${b.quantity})`).join(', ');
        this.notice.set(`${drugLabel(line.item.drug)} dispensed to ${line.rx.patient.fullName}${from ? ' from ' + from : ''}.`);
        this.load(true);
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
    void downloadTable(format, exportName('pharmacy'), ['Prescribed', 'Patient number', 'Patient', 'Medicine', 'Quantity', 'Status', 'Prescribed by'],
      this.shown().map((l) => [stamp(l.rx.createdAt), l.rx.patient.patientNumber, l.rx.patient.fullName, drugLabel(l.item.drug), l.item.quantity, ITEM_STATUS_LABELS[l.item.status], l.rx.prescribedBy]));
  }
}
