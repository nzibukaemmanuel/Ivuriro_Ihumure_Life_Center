import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { configure } from '../patients/patients.testing';
import { SystemStatus } from './system.models';
import { SystemPage } from './system-page';
import { ago, fileSize } from './system.service';

const HEALTHY: SystemStatus = {
  checkedAt: '2026-12-07T10:00:00Z', schemaVersion: '22', activeStaff: 6, alerts: [],
  lastBackup: { at: '2026-12-07T01:00:00Z', ageHours: 9, sizeBytes: 5_242_880, offsite: true },
  last24Hours: { failedSignIns: 2, failedSignInsLastHour: 0, accountsLocked: 0, sessionReuse: 0, dataExports: 3 },
};

describe('system helpers', () => {
  it('writes sizes and ages in plain words', () => {
    expect(fileSize(500)).toBe('500 B');
    expect(fileSize(2048)).toBe('2.0 KB');
    expect(fileSize(5_242_880)).toBe('5.0 MB');
    expect(ago(0)).toBe('less than an hour ago');
    expect(ago(1)).toBe('1 hour ago');
    expect(ago(9)).toBe('9 hours ago');
    expect(ago(72)).toBe('3 days ago');
  });
});

describe('SystemPage', () => {
  function setup(status: SystemStatus) {
    configure(['AUDIT_READ']);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(SystemPage);
    fixture.detectChanges();
    http.expectOne('/api/v1/system/status').flush(status);
    fixture.detectChanges();
    return { el: fixture.nativeElement as HTMLElement, fixture, http };
  }

  it('says everything is fine when there are no alerts, and shows the backup', () => {
    const { el } = setup(HEALTHY);
    expect(el.textContent).toContain('Everything looks fine');
    expect(el.textContent).toContain('9 hours ago');
    expect(el.textContent).toContain('copied off-site');
    expect(el.textContent).toContain('5.0 MB');
    expect(el.querySelector('ul.alerts')).toBeNull();
  });

  it('lists each alert, urgent ones marked', () => {
    const { el } = setup({
      ...HEALTHY, lastBackup: null,
      alerts: [
        { level: 'CRITICAL', code: 'BACKUP_MISSING', message: 'No backup has ever been recorded.' },
        { level: 'WARN', code: 'SIGN_IN_FAILURES', message: '25 failed sign-ins in the last hour.' },
      ],
    });
    const items = el.querySelectorAll('ul.alerts li');
    expect(items.length).toBe(2);
    expect(items[0].textContent).toContain('Urgent');
    expect(items[0].classList).toContain('critical');
    expect(items[1].textContent).toContain('Attention');
    expect(el.textContent).toContain('None recorded');
    expect(el.textContent).not.toContain('Everything looks fine');
  });

  it('refreshes on request', () => {
    const { el, http, fixture } = setup(HEALTHY);
    (Array.from(el.querySelectorAll('button')).find((b) => b.textContent?.trim() === 'Refresh') as HTMLButtonElement).click();
    http.expectOne('/api/v1/system/status').flush({ ...HEALTHY, activeStaff: 7 });
    fixture.detectChanges();
    expect(el.textContent).toContain('7');
  });
});
