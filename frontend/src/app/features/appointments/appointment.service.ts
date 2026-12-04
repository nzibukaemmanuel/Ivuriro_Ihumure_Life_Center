import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { Appointment, Availability, Provider, Queue, Schedule, TimeOff, WorkingBlock } from './appointment.models';

const APPOINTMENTS = '/api/v1/appointments';
const PROVIDERS = '/api/v1/providers';

/** Thin typed wrapper over the provider and appointment endpoints. No caching: the desk must always see the truth. */
@Injectable({ providedIn: 'root' })
export class AppointmentService {
  private readonly http = inject(HttpClient);

  providers(): Observable<Provider[]> {
    return this.http.get<Provider[]>(PROVIDERS);
  }

  schedule(providerId: string): Observable<Schedule> {
    return this.http.get<Schedule>(`${PROVIDERS}/${providerId}/schedule`);
  }

  availability(providerId: string, from: string, to: string): Observable<Availability> {
    const params = new HttpParams().set('from', from).set('to', to);
    return this.http.get<Availability>(`${PROVIDERS}/${providerId}/availability`, { params });
  }

  replaceWorkingHours(providerId: string, blocks: WorkingBlock[]): Observable<Schedule> {
    return this.http.put<Schedule>(`${PROVIDERS}/${providerId}/working-hours`, { blocks });
  }

  addTimeOff(providerId: string, t: { startsAt: string; endsAt: string; reason: string | null }): Observable<TimeOff> {
    return this.http.post<TimeOff>(`${PROVIDERS}/${providerId}/time-off`, t);
  }

  removeTimeOff(providerId: string, timeOffId: string): Observable<void> {
    return this.http.delete<void>(`${PROVIDERS}/${providerId}/time-off/${timeOffId}`);
  }

  queue(q: { date: string; providerId: string | null }): Observable<Queue> {
    let params = new HttpParams().set('date', q.date);
    if (q.providerId) {
      params = params.set('providerId', q.providerId);
    }
    return this.http.get<Queue>(APPOINTMENTS, { params });
  }

  get(id: string): Observable<Appointment> {
    return this.http.get<Appointment>(`${APPOINTMENTS}/${id}`);
  }

  book(b: { patientId: string; providerId: string; startsAt: string; reason: string | null }): Observable<Appointment> {
    return this.http.post<Appointment>(APPOINTMENTS, b);
  }

  /** @param providerId null keeps the current provider */
  reschedule(id: string, version: number, providerId: string | null, startsAt: string): Observable<Appointment> {
    return this.http.post<Appointment>(`${APPOINTMENTS}/${id}/reschedule`, { version, providerId, startsAt });
  }

  cancel(id: string, version: number, reason: string): Observable<Appointment> {
    return this.http.post<Appointment>(`${APPOINTMENTS}/${id}/cancel`, { version, reason });
  }

  checkIn(id: string, version: number): Observable<Appointment> {
    return this.http.post<Appointment>(`${APPOINTMENTS}/${id}/check-in`, { version });
  }

  noShow(id: string, version: number): Observable<Appointment> {
    return this.http.post<Appointment>(`${APPOINTMENTS}/${id}/no-show`, { version });
  }

  walkIn(w: { patientId: string; providerId: string; reason: string | null }): Observable<Appointment> {
    return this.http.post<Appointment>(`${APPOINTMENTS}/walk-in`, w);
  }
}
