import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, OnInit, computed, inject, input, signal } from '@angular/core';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { Observable } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { RowMenu, RowMenuItem } from '../../shared/ui/row-menu';
import { StatusPill } from '../../shared/ui/status-pill';
import { describeError } from '../patients/patient.service';
import {
  Drug, ITEM_STATUS_LABELS, ITEM_STATUS_TONES, ItemInput, Prescription, RX_STATUS_LABELS, RX_STATUS_TONES, directions, drugLabel,
} from './pharmacy.models';
import { PharmacyService } from './pharmacy.service';

/** The medicines prescribed on one visit. The visit's doctor builds a prescription and can cancel it until dispensing starts. */
@Component({
  selector: 'app-visit-prescriptions',
  imports: [ReactiveFormsModule, DatePipe, StatusPill, RowMenu],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './visit-prescriptions.html',
  styleUrls: ['../patients/patients.scss', '../users/users.scss', './pharmacy.scss'],
})
export class VisitPrescriptions implements OnInit {
  private readonly pharmacy = inject(PharmacyService);
  protected readonly auth = inject(AuthService);

  readonly visitId = input.required<string>();
  /** The visit is not finished and the signed-in person is its doctor: only then is the prescribing form offered. */
  readonly canPrescribe = input(false);

  protected readonly prescriptions = signal<Prescription[] | null>(null);
  protected readonly drugs = signal<Drug[]>([]);
  protected readonly draft = signal<(ItemInput & { label: string })[]>([]);
  protected readonly working = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly notice = signal<string | null>(null);
  protected readonly warnings = signal<string[]>([]);
  protected readonly cancelling = signal<string | null>(null);

  protected readonly drug = new FormControl('', { nonNullable: true, validators: [Validators.required] });
  protected readonly dose = new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(60)] });
  protected readonly frequency = new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(60)] });
  protected readonly days = new FormControl<number | null>(null, { validators: [Validators.required, Validators.min(1), Validators.max(365)] });
  protected readonly quantity = new FormControl<number | null>(null, { validators: [Validators.required, Validators.min(1), Validators.max(10000)] });
  protected readonly instructions = new FormControl('', { nonNullable: true, validators: [Validators.maxLength(200)] });
  protected readonly notes = new FormControl('', { nonNullable: true, validators: [Validators.maxLength(300)] });
  protected readonly reason = new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(300)] });

  protected readonly showForm = computed(() => this.canPrescribe() && this.auth.hasPermission('RX_WRITE'));
  protected readonly directions = directions;
  protected readonly label = drugLabel;
  protected readonly rxLabels = RX_STATUS_LABELS;
  protected readonly rxTones = RX_STATUS_TONES;
  protected readonly itemLabels = ITEM_STATUS_LABELS;
  protected readonly itemTones = ITEM_STATUS_TONES;

  ngOnInit(): void {
    this.load();
    if (this.auth.hasPermission('RX_WRITE')) {
      this.pharmacy.drugs().subscribe({ next: (d) => this.drugs.set(d), error: () => this.error.set('Could not load the list of medicines.') });
    }
  }

  protected load(): void {
    this.pharmacy.forVisit(this.visitId()).subscribe({
      next: (list) => this.prescriptions.set(list),
      error: (e: unknown) => this.error.set(describeError(e, 'Could not load the prescriptions.')),
    });
  }

  protected menu(rx: Prescription): RowMenuItem[] {
    const canCancel = rx.status === 'PENDING' && this.auth.hasPermission('RX_WRITE') && this.canPrescribe();
    return canCancel ? [{ label: 'Cancel prescription', action: () => this.startCancel(rx), danger: true, disabled: this.working() }] : [];
  }

  /** Adds the medicine being typed to the list that will be prescribed together. */
  protected addItem(): void {
    const controls = [this.drug, this.dose, this.frequency, this.days, this.quantity, this.instructions];
    if (controls.some((c) => c.invalid)) {
      controls.forEach((c) => c.markAsTouched());
      return;
    }
    const picked = this.drugs().find((d) => d.id === this.drug.value);
    if (!picked || this.draft().some((i) => i.drugId === picked.id)) {
      this.error.set('That medicine is already on this prescription.');
      return;
    }
    this.error.set(null);
    this.draft.update((list) => [...list, {
      drugId: picked.id, dose: this.dose.value.trim(), frequency: this.frequency.value.trim(), durationDays: this.days.value!,
      quantity: this.quantity.value!, instructions: this.instructions.value.trim() || null, label: drugLabel(picked),
    }]);
    [this.drug, this.dose, this.frequency, this.instructions].forEach((c) => c.reset(''));
    this.days.reset(null);
    this.quantity.reset(null);
  }

  protected removeItem(index: number): void {
    this.draft.update((list) => list.filter((_, i) => i !== index));
  }

  protected submit(): void {
    if (this.draft().length === 0) {
      this.error.set('Add at least one medicine first.');
      return;
    }
    const items: ItemInput[] = this.draft().map(({ label: _label, ...rest }) => rest);
    this.working.set(true);
    this.error.set(null);
    this.notice.set(null);
    this.pharmacy.prescribe(this.visitId(), this.notes.value.trim() || null, items).subscribe({
      next: (rx) => {
        this.working.set(false);
        this.warnings.set(rx.allergyWarnings);
        this.notice.set('Prescription sent to the pharmacy.');
        this.draft.set([]);
        this.notes.reset('');
        this.load();
      },
      error: (e: unknown) => {
        this.working.set(false);
        this.error.set(describeError(e, 'Could not save the prescription.'));
      },
    });
  }

  protected startCancel(rx: Prescription): void {
    this.reason.reset('');
    this.cancelling.set(rx.id);
  }

  protected confirmCancel(rx: Prescription): void {
    if (this.reason.invalid) {
      this.reason.markAsTouched();
      return;
    }
    this.run(this.pharmacy.cancel(rx.id, this.reason.value.trim()), 'Prescription cancelled.', () => this.cancelling.set(null));
  }

  private run(call: Observable<Prescription>, success: string, after: () => void): void {
    this.working.set(true);
    this.error.set(null);
    this.notice.set(null);
    call.subscribe({
      next: () => {
        this.working.set(false);
        this.notice.set(success);
        after();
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
