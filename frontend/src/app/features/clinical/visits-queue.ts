import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { Loading } from '../../shared/ui/loading';
import { RouterLink } from '@angular/router';
import { clinicTime } from '../../core/clinic-time';
import { AuthService } from '../../core/auth/auth.service';
import { ExportFormat, downloadTable, exportName } from '../../shared/export';
import { stamp } from '../../shared/csv';
import { EMPTY_FILTER, ListFilter, ListFilterValue, filterRows } from '../../shared/ui/list-filter';
import { RowMenu, RowMenuItem } from '../../shared/ui/row-menu';
import { StatusPill, PillTone } from '../../shared/ui/status-pill';
import { describeError } from '../patients/patient.service';
import { PRIORITY_LABELS, Priority, STATUS_LABELS, Visit, VisitStatus } from './clinical.models';
import { ClinicalService } from './clinical.service';

/** Today's patients at the clinic, most urgent first: the nurse takes vitals from here, the doctor picks who to see. */
@Component({
  selector: 'app-visits-queue',
  imports: [Loading, StatusPill, RowMenu, ListFilter],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './visits-queue.html',
  styleUrls: ['../patients/patients.scss', '../users/users.scss', './clinical.scss'],
})
export class VisitsQueue {
  private readonly clinical = inject(ClinicalService);
  protected readonly auth = inject(AuthService);

  protected readonly visits = signal<Visit[] | null>(null);
  protected readonly filter = signal<ListFilterValue>(EMPTY_FILTER);
  protected readonly shown = computed(() =>
    filterRows(this.visits() ?? [], this.filter(),
      (v) => `${v.patient.fullName} ${v.patient.patientNumber} ${v.provider.fullName} ${v.chiefComplaint ?? ''} ${v.priority} ${v.status}`));
  protected readonly loading = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly waiting = computed(() => (this.visits() ?? []).filter((v) => v.status === 'WAITING').length);
  protected readonly ready = computed(() => (this.visits() ?? []).filter((v) => v.status === 'READY_FOR_DOCTOR').length);
  protected readonly time = clinicTime;

  constructor() {
    this.load();
  }

  protected load(): void {
    this.loading.set(true);
    this.error.set(null);
    this.clinical.day(null).subscribe({
      next: (v) => {
        this.visits.set(v);
        this.loading.set(false);
      },
      error: (e: unknown) => {
        this.loading.set(false);
        this.error.set(describeError(e, 'Could not load the clinic queue.'));
      },
    });
  }

  protected statusLabel(s: VisitStatus): string {
    return STATUS_LABELS[s];
  }

  protected statusTone(s: VisitStatus): PillTone {
    return s === 'WAITING' ? 'orange' : s === 'READY_FOR_DOCTOR' ? 'blue' : s === 'IN_CONSULTATION' ? 'green' : 'gray';
  }

  protected priorityLabel(p: Priority): string {
    return PRIORITY_LABELS[p];
  }

  protected priorityTone(p: Priority): PillTone {
    return p === 'EMERGENCY' ? 'orange' : p === 'URGENT' ? 'orange' : 'gray';
  }

  protected menu(v: Visit): RowMenuItem[] {
    const items: RowMenuItem[] = [{ label: this.actionLabel(v), link: ['/visits', v.id] }];
    if (this.auth.hasPermission('PATIENT_READ')) items.push({ label: 'Patient record', link: ['/patients', v.patient.id] });
    return items;
  }

  protected actionLabel(v: Visit): string {
    if (v.status === 'COMPLETED') return 'View';
    if (this.auth.hasPermission('TRIAGE_WRITE')) return v.latest ? 'Update vitals' : 'Take vitals';
    return v.status === 'READY_FOR_DOCTOR' ? 'See patient' : 'Open';
  }
  /** Saves the rows now on screen (after any search) as a spreadsheet. */
  protected exportRows(format: ExportFormat): void {
    void downloadTable(format, exportName('clinic-queue'), ['Arrived', 'Patient number', 'Patient', 'Reason', 'Priority', 'Status', 'Doctor'],
      this.shown().map((v) => [stamp(v.arrivedAt), v.patient.patientNumber, v.patient.fullName, v.chiefComplaint, this.priorityLabel(v.priority), this.statusLabel(v.status), v.provider.fullName]));
  }
}
