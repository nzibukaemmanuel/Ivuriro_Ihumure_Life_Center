import { DatePipe, DecimalPipe } from '@angular/common';
import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AreaChart } from '../../shared/charts/area-chart';
import { Sparkline } from '../../shared/charts/sparkline';
import { Avatar } from '../../shared/ui/avatar';
import { StatusPill } from '../../shared/ui/status-pill';
import {
  ACTIVITY,
  DOCTORS,
  OVERVIEW,
  QUICK_ACTIONS,
  RECENT_PATIENTS,
  STATS,
  TODAYS_APPOINTMENTS,
} from './dashboard.data';
import { DOCTOR_TONE } from './dashboard.models';

@Component({
  selector: 'app-dashboard',
  imports: [DatePipe, DecimalPipe, RouterLink, AreaChart, Sparkline, Avatar, StatusPill],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './dashboard.html',
  styleUrl: './dashboard.scss',
})
export class Dashboard {
  protected readonly today = new Date();
  protected readonly welcomeName = 'Dr. Sarah Johnson'; // from the signed-in user once auth lands

  protected readonly stats = STATS;
  protected readonly appointments = TODAYS_APPOINTMENTS;
  protected readonly overview = OVERVIEW;
  protected readonly quickActions = QUICK_ACTIONS;
  protected readonly patients = RECENT_PATIENTS;
  protected readonly doctors = DOCTORS;
  protected readonly activity = ACTIVITY;
  protected readonly doctorTone = DOCTOR_TONE;

  /** Matches the design: rising figures are green, falling figures red. */
  protected changeClass(pct: number): string {
    return pct >= 0 ? 'good' : 'bad';
  }
}
