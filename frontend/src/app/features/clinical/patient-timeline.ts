import { DatePipe } from '@angular/common';
import { Loading } from '../../shared/ui/loading';
import { ChangeDetectionStrategy, Component, OnInit, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { PillTone, StatusPill } from '../../shared/ui/status-pill';
import { describeError } from '../patients/patient.service';
import { PRIORITY_LABELS, STATUS_LABELS, Timeline, TimelineEntry } from './clinical.models';
import { ClinicalService } from './clinical.service';

/** A patient's visits, newest first, each opening the full visit. Shown only to people allowed to read clinical records. */
@Component({
  selector: 'app-patient-timeline',
  imports: [Loading, DatePipe, RouterLink, StatusPill],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './patient-timeline.html',
  styleUrls: ['../patients/patients.scss', './clinical.scss', './patient-timeline.scss'],
})
export class PatientTimeline implements OnInit {
  private readonly clinical = inject(ClinicalService);

  readonly patientId = input.required<string>();

  protected readonly timeline = signal<Timeline | null>(null);
  protected readonly error = signal<string | null>(null);

  ngOnInit(): void {
    this.clinical.timeline(this.patientId()).subscribe({
      next: (t) => this.timeline.set(t),
      error: (e: unknown) => this.error.set(describeError(e, 'Could not load the visit history.')),
    });
  }

  protected statusLabel(e: TimelineEntry): string {
    return STATUS_LABELS[e.status];
  }

  protected tone(e: TimelineEntry): PillTone {
    return e.status === 'COMPLETED' ? 'green' : e.status === 'WAITING' ? 'orange' : 'blue';
  }

  protected priorityLabel(e: TimelineEntry): string {
    return PRIORITY_LABELS[e.priority];
  }

  protected noteLabel(e: TimelineEntry): string {
    return e.noteStatus === 'COMPLETED' ? 'Note completed' : e.noteStatus === 'DRAFT' ? 'Note in progress' : 'No note yet';
  }

  protected addenda(e: TimelineEntry): string {
    return e.addendaCount === 0 ? '' : ` · ${e.addendaCount} ${e.addendaCount === 1 ? 'addendum' : 'addenda'}`;
  }

  protected vitals(e: TimelineEntry): string[] {
    const v = e.vitals;
    if (!v) return [];
    const parts: string[] = [];
    if (v.temperatureC !== null) parts.push(`${v.temperatureC} °C`);
    if (v.pulseBpm !== null) parts.push(`pulse ${v.pulseBpm}`);
    if (v.systolicMmhg !== null && v.diastolicMmhg !== null) parts.push(`BP ${v.systolicMmhg}/${v.diastolicMmhg}`);
    if (v.oxygenPercent !== null) parts.push(`SpO₂ ${v.oxygenPercent}%`);
    if (v.weightKg !== null) parts.push(`${v.weightKg} kg`);
    return parts;
  }
}
