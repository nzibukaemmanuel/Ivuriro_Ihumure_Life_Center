import { DatePipe } from '@angular/common';
import { Loading } from '../../shared/ui/loading';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { Colleague, MAX_BODY, MAX_SUBJECT, Message, MessageService } from '../../core/messages/message.service';
import { describeError } from '../patients/patient.service';

type Folder = 'inbox' | 'sent';

/** Short messages between staff. Messages are for the team: patient details belong in the patient's chart. */
@Component({
  selector: 'app-messages-page',
  imports: [Loading, ReactiveFormsModule, DatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './messages-page.html',
  styleUrls: ['../patients/patients.scss', '../users/users.scss', './messages.scss'],
})
export class MessagesPage {
  private readonly service = inject(MessageService);

  protected readonly folder = signal<Folder>('inbox');
  protected readonly messages = signal<Message[]>([]);
  protected readonly people = signal<Colleague[]>([]);
  protected readonly selected = signal<Message | null>(null);
  protected readonly composing = signal(false);
  protected readonly loading = signal(false);
  protected readonly sending = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly notice = signal<string | null>(null);
  protected readonly maxSubject = MAX_SUBJECT;
  protected readonly maxBody = MAX_BODY;

  protected readonly form = new FormGroup({
    recipientId: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
    subject: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(MAX_SUBJECT)] }),
    body: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(MAX_BODY)] }),
  });

  constructor() {
    this.load();
    this.service.people().subscribe({ next: (p) => this.people.set(p), error: () => undefined });
  }

  protected show(folder: Folder): void {
    this.folder.set(folder);
    this.selected.set(null);
    this.load();
  }

  protected load(): void {
    this.loading.set(true);
    this.error.set(null);
    const request = this.folder() === 'inbox' ? this.service.inbox() : this.service.sent();
    request.subscribe({
      next: (m) => {
        this.messages.set(m);
        this.loading.set(false);
      },
      error: (e: unknown) => {
        this.loading.set(false);
        this.error.set(describeError(e, 'Could not load your messages.'));
      },
    });
  }

  protected open(message: Message): void {
    this.composing.set(false);
    this.selected.set(message);
    if (this.folder() === 'inbox' && !message.read) {
      this.service.markRead(message.id).subscribe({
        next: () => this.messages.update((list) => list.map((m) => (m.id === message.id ? { ...m, read: true } : m))),
        error: () => undefined,
      });
    }
  }

  protected remove(message: Message): void {
    this.service.remove(message.id).subscribe({
      next: () => {
        this.selected.set(null);
        this.messages.update((list) => list.filter((m) => m.id !== message.id));
        this.notice.set('Message removed from your list.');
      },
      error: (e: unknown) => this.error.set(describeError(e, 'Could not remove the message.')),
    });
  }

  protected compose(replyTo?: Message): void {
    this.notice.set(null);
    this.error.set(null);
    this.selected.set(null);
    this.form.reset({
      recipientId: replyTo?.otherId ?? '',
      subject: replyTo ? (replyTo.subject.startsWith('Re: ') ? replyTo.subject : `Re: ${replyTo.subject}`.slice(0, MAX_SUBJECT)) : '',
      body: '',
    });
    this.composing.set(true);
  }

  protected cancel(): void {
    this.composing.set(false);
  }

  protected send(): void {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    this.sending.set(true);
    this.error.set(null);
    this.service.send(this.form.getRawValue()).subscribe({
      next: (m) => {
        this.sending.set(false);
        this.composing.set(false);
        this.notice.set(`Message sent to ${m.otherName}.`);
        if (this.folder() === 'sent') {
          this.load();
        }
      },
      error: (e: unknown) => {
        this.sending.set(false);
        this.error.set(describeError(e, 'Could not send the message.'));
      },
    });
  }
}
