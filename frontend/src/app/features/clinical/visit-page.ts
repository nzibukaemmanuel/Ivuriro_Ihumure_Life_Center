import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, effect, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { StatusPill, PillTone } from '../../shared/ui/status-pill';
import { VisitPrescriptions } from '../pharmacy/visit-prescriptions';
import { VisitLabOrders } from '../laboratory/visit-lab-orders';
import { PatientSafety } from '../patients/patient-safety';
import { describeError } from '../patients/patient.service';
import { PRIORITY_LABELS, STATUS_LABELS, Visit } from './clinical.models';
import { ClinicalService } from './clinical.service';
import { ConsultationPanel } from './consultation-panel';
import { VitalsPanel } from './vitals-panel';

/** One visit: who is here and why, the nurse's vitals, the patient's allergies and alerts, and the doctor's note. */
@Component({
  selector: 'app-visit-page',
  imports: [RouterLink, DatePipe, StatusPill, PatientSafety, VitalsPanel, ConsultationPanel, VisitLabOrders, VisitPrescriptions],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './visit-page.html',
  styleUrls: ['../patients/patients.scss', '../users/users.scss', './clinical.scss'],
})
export class VisitPage {
  private readonly clinical = inject(ClinicalService);
  protected readonly auth = inject(AuthService);

  /** The visit id from the route. */
  readonly id = input.required<string>();

  protected readonly visit = signal<Visit | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly statusLabel = (v: Visit) => STATUS_LABELS[v.status];
  protected readonly priorityLabel = (v: Visit) => PRIORITY_LABELS[v.priority];

  constructor() {
    effect(() => {
      this.id();
      this.load();
    });
  }

  protected load(): void {
    this.clinical.visit(this.id()).subscribe({
      next: (v) => this.visit.set(v),
      error: (e: unknown) => this.error.set(describeError(e, 'Could not load this visit.')),
    });
  }

  protected tone(v: Visit): PillTone {
    return v.status === 'WAITING' ? 'orange' : v.status === 'READY_FOR_DOCTOR' ? 'blue' : v.status === 'IN_CONSULTATION' ? 'green' : 'gray';
  }

  /** Only the visit's own doctor orders tests, and only until the visit is finished. */
  protected canOrder(v: Visit): boolean {
    return v.status !== 'COMPLETED' && this.auth.user()?.id === v.provider.id;
  }

  protected updated(v: Visit): void {
    this.visit.set(v);
  }
}
