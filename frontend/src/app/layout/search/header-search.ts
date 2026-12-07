import { ChangeDetectionStrategy, Component, DestroyRef, ElementRef, HostListener, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { EMPTY, Observable, catchError, debounceTime, distinctUntilChanged, map, of, switchMap } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { AppointmentService } from '../../features/appointments/appointment.service';
import { Provider } from '../../features/appointments/appointment.models';
import { PatientSummary } from '../../features/patients/patient.models';
import { PatientService } from '../../features/patients/patient.service';
import { NAV_ITEMS, NavItem } from '../nav-items';

interface Hits {
  patients: PatientSummary[];
  doctors: Provider[];
  pages: NavItem[];
}

const NONE: Hits = { patients: [], doctors: [], pages: [] };

/**
 * The search box in the header: patients by name, number, phone or National ID, doctors by name, and the
 * screens of the system. Each kind of result appears only for people who may open it.
 */
@Component({
  selector: 'app-header-search',
  imports: [ReactiveFormsModule, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './header-search.html',
  styleUrl: './header-search.scss',
})
export class HeaderSearch {
  private readonly auth = inject(AuthService);
  private readonly patients = inject(PatientService);
  private readonly appointments = inject(AppointmentService);
  private readonly router = inject(Router);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);

  protected readonly query = new FormControl('', { nonNullable: true });
  protected readonly hits = signal<Hits>(NONE);
  protected readonly open = signal(false);
  protected readonly searching = signal(false);
  protected readonly empty = computed(() => {
    const h = this.hits();
    return h.patients.length + h.doctors.length + h.pages.length === 0;
  });

  private providers: Provider[] | null = null;

  constructor() {
    this.query.valueChanges
      .pipe(
        debounceTime(250),
        distinctUntilChanged(),
        switchMap((q) => {
          const text = q.trim();
          if (text.length < 2) {
            this.searching.set(false);
            return of(NONE);
          }
          this.searching.set(true);
          return this.find(text).pipe(catchError(() => of(NONE)));
        }),
        takeUntilDestroyed(inject(DestroyRef)),
      )
      .subscribe((h) => {
        this.hits.set(h);
        this.searching.set(false);
        this.open.set(this.query.value.trim().length >= 2);
      });
  }

  private find(text: string): Observable<Hits> {
    const lower = text.toLowerCase();
    const pages = NAV_ITEMS.filter((i) => (!i.permission || this.auth.hasPermission(i.permission)) && i.label.toLowerCase().includes(lower));
    const patients$ = this.auth.hasPermission('PATIENT_READ')
      ? this.patients.search({ search: text, status: 'ACTIVE', page: 0, size: 5 }, true).pipe(map((p) => p.content))
      : of<PatientSummary[]>([]);
    const doctors$ = this.auth.hasPermission('APPOINTMENT_READ') ? this.doctors(lower) : of<Provider[]>([]);
    return patients$.pipe(
      switchMap((p) => doctors$.pipe(map((d) => ({ patients: p, doctors: d.slice(0, 5), pages })))),
    );
  }

  private doctors(lower: string): Observable<Provider[]> {
    if (this.providers) return of(this.providers.filter((p) => p.fullName.toLowerCase().includes(lower)));
    return this.appointments.providers().pipe(
      map((list) => {
        this.providers = list;
        return list.filter((p) => p.fullName.toLowerCase().includes(lower));
      }),
      catchError(() => of<Provider[]>([])),
    );
  }

  protected submit(): void {
    const h = this.hits();
    const text = this.query.value.trim();
    if (h.patients.length === 1) {
      this.go(['/patients', h.patients[0].id]);
    } else if (h.patients.length === 0 && h.pages.length === 1) {
      this.go([h.pages[0].path]);
    } else if (text.length >= 2 && this.auth.hasPermission('PATIENT_READ')) {
      void this.router.navigate(['/patients'], { queryParams: { search: text } });
      this.finish();
    }
  }

  protected go(link: string[]): void {
    void this.router.navigate(link);
    this.finish();
  }

  protected finish(): void {
    this.open.set(false);
    this.query.setValue('', { emitEvent: false });
    this.hits.set(NONE);
  }

  @HostListener('document:click', ['$event'])
  protected outside(e: Event): void {
    if (!this.host.nativeElement.contains(e.target as Node)) this.open.set(false);
  }

  @HostListener('keydown.escape')
  protected escape(): void {
    this.open.set(false);
  }
}
