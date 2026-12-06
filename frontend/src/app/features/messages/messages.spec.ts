import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MessageService } from '../../core/messages/message.service';
import { configure } from '../patients/patients.testing';
import { MessagesPage } from './messages-page';

const INBOX = [
  { id: 'm1', otherId: 'u1', otherName: 'Dr Sarah Atim', subject: 'Bed 4', body: 'Please review', createdAt: '2026-12-04T08:00:00Z', read: false },
  { id: 'm2', otherId: 'u2', otherName: 'Agnes Nakato', subject: 'Supplies', body: 'Gloves are low', createdAt: '2026-12-03T08:00:00Z', read: true },
];
const PEOPLE = [{ id: 'u1', name: 'Dr Sarah Atim', role: 'Doctor' }, { id: 'u2', name: 'Agnes Nakato', role: 'Nurse' }];

describe('MessagesPage', () => {
  function setup() {
    configure([]);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(MessagesPage);
    fixture.detectChanges();
    http.expectOne('/api/v1/messages/inbox').flush(INBOX);
    http.expectOne('/api/v1/messages/people').flush(PEOPLE);
    fixture.detectChanges();
    return { fixture, http, el: fixture.nativeElement as HTMLElement };
  }

  const rows = (el: HTMLElement) => Array.from(el.querySelectorAll<HTMLButtonElement>('.list button'));

  it('lists the inbox and marks unread ones', () => {
    const { el } = setup();
    expect(rows(el)).toHaveLength(2);
    expect(rows(el)[0].classList).toContain('unread');
    expect(rows(el)[1].classList).not.toContain('unread');
    expect(el.textContent).toContain('From Dr Sarah Atim');
  });

  it('opens a message, shows it and marks it read', () => {
    const { fixture, http, el } = setup();
    TestBed.inject(MessageService).unread.set(1);
    rows(el)[0].click();
    http.expectOne('/api/v1/messages/m1/read').flush(null);
    http.expectOne('/api/v1/messages/unread-count').flush({ unread: 0 });
    fixture.detectChanges();
    expect(el.querySelector('.reader')?.textContent).toContain('Please review');
    expect(rows(el)[0].classList).not.toContain('unread');
    expect(TestBed.inject(MessageService).unread()).toBe(0);
  });

  it('does not call the server to mark an already-read message', () => {
    const { fixture, http, el } = setup();
    rows(el)[1].click();
    fixture.detectChanges();
    http.expectNone('/api/v1/messages/m2/read');
    expect(el.querySelector('.reader')?.textContent).toContain('Gloves are low');
  });

  it('replying fills in the recipient and a Re: subject', () => {
    const { fixture, el } = setup();
    rows(el)[0].click();
    fixture.detectChanges();
    (Array.from(el.querySelectorAll<HTMLButtonElement>('.reader button')).find((b) => b.textContent?.trim() === 'Reply'))?.click();
    fixture.detectChanges();
    expect((el.querySelector('#m-subject') as HTMLInputElement).value).toBe('Re: Bed 4');
    expect((el.querySelector('#m-to') as HTMLSelectElement).value).toBe('u1');
  });

  it('will not send an empty message', () => {
    const { fixture, http, el } = setup();
    (el.querySelector('.page-head button') as HTMLButtonElement).click();
    fixture.detectChanges();
    (el.querySelector('form') as HTMLFormElement).dispatchEvent(new Event('submit'));
    fixture.detectChanges();
    http.expectNone('/api/v1/messages');
    expect(el.textContent).toContain('A subject is required');
  });

  it('sends a message and confirms it', () => {
    const { fixture, http, el } = setup();
    (el.querySelector('.page-head button') as HTMLButtonElement).click();
    fixture.detectChanges();
    const page = fixture.componentInstance as unknown as { form: { setValue: (v: object) => void } };
    page.form.setValue({ recipientId: 'u2', subject: 'Hello', body: 'Are you in today?' });
    (el.querySelector('form') as HTMLFormElement).dispatchEvent(new Event('submit'));
    const req = http.expectOne((r) => r.method === 'POST' && r.url === '/api/v1/messages');
    expect(req.request.body).toEqual({ recipientId: 'u2', subject: 'Hello', body: 'Are you in today?' });
    req.flush({ id: 'm9', otherId: 'u2', otherName: 'Agnes Nakato', subject: 'Hello', body: 'Are you in today?', createdAt: '2026-12-04T09:00:00Z', read: true });
    fixture.detectChanges();
    expect(el.querySelector('[role=status]')?.textContent).toContain('Message sent to Agnes Nakato');
    expect(el.querySelector('form')).toBeNull();
  });

  it('shows the reason when sending is refused', () => {
    const { fixture, http, el } = setup();
    (el.querySelector('.page-head button') as HTMLButtonElement).click();
    fixture.detectChanges();
    const page = fixture.componentInstance as unknown as { form: { setValue: (v: object) => void } };
    page.form.setValue({ recipientId: 'u2', subject: 'Hello', body: 'x' });
    (el.querySelector('form') as HTMLFormElement).dispatchEvent(new Event('submit'));
    http.expectOne((r) => r.method === 'POST').flush({ message: 'That person cannot receive messages' }, { status: 400, statusText: 'Bad Request' });
    fixture.detectChanges();
    expect(el.querySelector('[role=alert]')?.textContent).toContain('cannot receive');
  });

  it('switches to the Sent folder', () => {
    const { fixture, http, el } = setup();
    (el.querySelectorAll<HTMLButtonElement>('.tabs button')[1]).click();
    http.expectOne('/api/v1/messages/sent').flush([{ ...INBOX[1], read: true }]);
    fixture.detectChanges();
    expect(el.textContent).toContain('To Agnes Nakato');
  });
});

describe('MessagesPage delete', () => {
  it('removes a message from the list and tells the person', () => {
    configure([]);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(MessagesPage);
    fixture.detectChanges();
    http.expectOne('/api/v1/messages/inbox').flush(INBOX);
    http.expectOne('/api/v1/messages/people').flush(PEOPLE);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    (el.querySelectorAll<HTMLButtonElement>('.list button')[1]).click();
    fixture.detectChanges();
    (Array.from(el.querySelectorAll<HTMLButtonElement>('.reader button')).find((b) => b.textContent?.trim() === 'Delete'))?.click();
    http.expectOne((r) => r.method === 'DELETE' && r.url === '/api/v1/messages/m2').flush(null);
    http.expectOne('/api/v1/messages/unread-count').flush({ unread: 1 });
    fixture.detectChanges();
    expect(el.querySelectorAll('.list button')).toHaveLength(1);
    expect(el.querySelector('[role=status]')?.textContent).toContain('removed');
  });
});
