import { DatePipe } from '@angular/common';
import { Loading } from '../../shared/ui/loading';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { describeError } from '../patients/patient.service';
import { SystemStatus } from './system.models';
import { SystemService, ago, fileSize } from './system.service';

/** Is the system healthy, and does anything need attention? For the people who run it. */
@Component({
  selector: 'app-system-page',
  imports: [Loading, DatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './system-page.html',
  styleUrls: ['../patients/patients.scss', './system.scss'],
})
export class SystemPage {
  private readonly system = inject(SystemService);

  protected readonly status = signal<SystemStatus | null>(null);
  protected readonly loading = signal(false);
  protected readonly error = signal<string | null>(null);

  protected readonly size = fileSize;
  protected readonly ago = ago;

  constructor() {
    this.load();
  }

  protected load(): void {
    this.loading.set(true);
    this.error.set(null);
    this.system.status().subscribe({
      next: (s) => {
        this.status.set(s);
        this.loading.set(false);
      },
      error: (e: unknown) => {
        this.loading.set(false);
        this.error.set(describeError(e, 'Could not load the system status.'));
      },
    });
  }
}
