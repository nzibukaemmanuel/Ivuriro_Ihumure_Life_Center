import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, OnInit, computed, inject, input, signal } from '@angular/core';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { Observable } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { RowMenu, RowMenuItem } from '../../shared/ui/row-menu';
import { StatusPill } from '../../shared/ui/status-pill';
import { describeError } from '../patients/patient.service';
import { LAB_STATUS_LABELS, LAB_STATUS_TONES, LabOrder, LabPriority, LabTest, flagLabel, flagTone, resultText } from './lab.models';
import { LabService } from './lab.service';

/** The tests ordered for one visit and their results. The visit's doctor can order and cancel; nurses record collection. */
@Component({
  selector: 'app-visit-lab-orders',
  imports: [ReactiveFormsModule, DatePipe, StatusPill, RowMenu],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './visit-lab-orders.html',
  styleUrls: ['../patients/patients.scss', '../users/users.scss', './lab.scss'],
})
export class VisitLabOrders implements OnInit {
  private readonly lab = inject(LabService);
  protected readonly auth = inject(AuthService);

  readonly visitId = input.required<string>();
  /** The visit is not finished and the signed-in person is its doctor: only then is the order form offered. */
  readonly canOrder = input(false);

  protected readonly orders = signal<LabOrder[] | null>(null);
  protected readonly tests = signal<LabTest[]>([]);
  protected readonly working = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly notice = signal<string | null>(null);
  protected readonly cancelling = signal<string | null>(null);

  protected readonly test = new FormControl('', { nonNullable: true, validators: [Validators.required] });
  protected readonly priority = new FormControl<LabPriority>('ROUTINE', { nonNullable: true });
  protected readonly note = new FormControl('', { nonNullable: true, validators: [Validators.maxLength(300)] });
  protected readonly reason = new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(300)] });

  protected readonly showForm = computed(() => this.canOrder() && this.auth.hasPermission('LAB_ORDER'));
  protected readonly statusLabels = LAB_STATUS_LABELS;
  protected readonly statusTones = LAB_STATUS_TONES;
  protected readonly flagLabel = flagLabel;
  protected readonly flagTone = flagTone;
  protected readonly resultText = resultText;

  ngOnInit(): void {
    this.load();
    if (this.auth.hasPermission('LAB_ORDER')) {
      this.lab.tests().subscribe({ next: (t) => this.tests.set(t), error: () => this.error.set('Could not load the list of tests.') });
    }
  }

  protected load(): void {
    this.lab.forVisit(this.visitId()).subscribe({
      next: (list) => this.orders.set(list),
      error: (e: unknown) => this.error.set(describeError(e, 'Could not load the lab orders.')),
    });
  }

  protected menu(o: LabOrder): RowMenuItem[] {
    const items: RowMenuItem[] = [];
    if (o.status === 'ORDERED' && this.auth.hasPermission('LAB_COLLECT')) {
      items.push({ label: 'Specimen collected', action: () => this.run(this.lab.collect(o), `Specimen recorded for ${o.test.name}.`), disabled: this.working() });
    }
    if ((o.status === 'ORDERED' || o.status === 'COLLECTED') && this.auth.hasPermission('LAB_ORDER') && this.canOrder()) {
      items.push({ label: 'Cancel test', action: () => this.startCancel(o), danger: true, disabled: this.working() });
    }
    return items;
  }

  protected submit(): void {
    if (this.test.invalid || this.note.invalid) {
      this.test.markAsTouched();
      return;
    }
    const name = this.tests().find((t) => t.id === this.test.value)?.name ?? 'Test';
    this.run(this.lab.order(this.visitId(), this.test.value, this.priority.value, this.note.value.trim() || null), `${name} ordered.`, () => {
      this.test.reset('');
      this.note.reset('');
      this.priority.reset('ROUTINE');
    });
  }

  protected startCancel(o: LabOrder): void {
    this.reason.reset('');
    this.cancelling.set(o.id);
  }

  protected confirmCancel(o: LabOrder): void {
    if (this.reason.invalid) {
      this.reason.markAsTouched();
      return;
    }
    this.run(this.lab.cancel(o, this.reason.value.trim()), `${o.test.name} cancelled.`, () => this.cancelling.set(null));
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
        this.load();
      },
    });
  }
}
