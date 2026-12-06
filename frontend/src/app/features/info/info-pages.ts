import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';

const STYLES = `
  :host { display: block; max-width: 760px; }
  h1 { margin: 0 0 4px; font-size: 24px; }
  h2 { margin: 24px 0 6px; font-size: 16px; color: var(--c-primary); }
  p, li { line-height: 1.6; color: var(--c-text); }
  .lead { color: var(--c-text-2); margin: 0 0 16px; }
  .draft { padding: 10px 14px; border-radius: 8px; background: var(--c-warn-bg); color: var(--c-warn-text); font-size: 13px; }
  ul { padding-left: 20px; }
`;

/** Plain-language help for staff, by what they do. */
@Component({
  selector: 'app-help-page',
  imports: [RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styles: STYLES,
  template: `
    <h1>Help</h1>
    <p class="lead">Quick answers for the people who use IVURIRO IHUMURE LIFE CENTER every day.</p>

    <h2>Reception</h2>
    <ul>
      <li><strong>Register a new patient:</strong> open <a routerLink="/patients">Patients</a> and choose <em>Register patient</em>. Check the search first so nobody is registered twice.</li>
      <li><strong>Book or move an appointment:</strong> <a routerLink="/appointments">Appointments</a> → <em>Book appointment</em>, or open a row's menu to reschedule or cancel.</li>
      <li><strong>Patient has arrived:</strong> on the day's list, open the row's menu and choose <em>Check in</em>. The patient then appears in the clinic queue. Someone without an appointment is a <em>Walk-in</em>.</li>
    </ul>

    <h2>Nurses and doctors</h2>
    <ul>
      <li>The <a routerLink="/visits">Clinic queue</a> lists today's patients, most urgent first. Nurses record vitals; doctors write the consultation and complete it. A completed note cannot be changed: add a signed addendum instead.</li>
      <li>From a visit, doctors can order lab tests and prescribe medicines. Allergy warnings appear before a medicine is prescribed.</li>
    </ul>

    <h2>Laboratory and pharmacy</h2>
    <ul>
      <li><a routerLink="/laboratory">Laboratory</a>: record the specimen, enter the result, then verify it. A verified result cannot be altered.</li>
      <li><a routerLink="/pharmacy">Pharmacy</a>: dispense prescribed medicines; stock is taken from the batch that expires first. Receive new stock on the Stock page.</li>
    </ul>

    <h2>Billing</h2>
    <ul>
      <li>The accountant records charges and payments on a patient's account, prints receipts, and issues the invoice for a visit. Mistakes are reversed, never deleted, so the history stays complete.</li>
    </ul>

    <h2>Everyone</h2>
    <ul>
      <li><strong>Search</strong> at the top finds patients, doctors and screens. On any list, use the search box and date range above the table, and <em>Clear</em> to start again.</li>
      <li><strong>Messages</strong> are short notes between staff. Never put patient details in them: write those in the patient's record.</li>
      <li><strong>Change your password</strong> or switch to the dark theme on <a routerLink="/settings">My account</a> (click your name at the top right).</li>
      <li>Everything you open or change is recorded in an audit log. If you share a computer, always sign out.</li>
    </ul>

    <h2>Need help?</h2>
    <p>Use <em>Contact Support</em> at the bottom of the left menu (WhatsApp, (+250) 789813848).</p>
  `,
})
export class HelpPage {}

/** Draft privacy notice. The legal wording must be reviewed by counsel before real patient data is entered. */
@Component({
  selector: 'app-privacy-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  styles: STYLES,
  template: `
    <h1>Privacy Policy</h1>
    <p class="draft" role="note"><strong>Draft.</strong> This notice describes how the system behaves. Its legal wording must be reviewed by a lawyer under the Uganda Data Protection and Privacy Act, 2019 before real patient data is entered.</p>

    <h2>Who we are</h2>
    <p>IVURIRO IHUMURE LIFE CENTER (“the clinic”) is responsible for the personal information described here.</p>

    <h2>What we keep</h2>
    <ul>
      <li>Identity and contact details of patients, next of kin, and consent decisions.</li>
      <li>Health information: allergies, alerts, vitals, consultation notes, lab results and prescriptions.</li>
      <li>Appointments, visits, charges, payments, receipts and invoices.</li>
      <li>Staff accounts: name, email, role, and a record of sign-ins and of what each person opened or changed.</li>
    </ul>

    <h2>Why</h2>
    <p>To give care, schedule visits, bill for services and keep the records the law requires. Health information is special personal data and is used only for these purposes.</p>

    <h2>Who can see it</h2>
    <p>Only staff whose role needs it. Clinical notes are limited to the treating team. Every access and change is recorded in a log that cannot be edited. Messages between staff and notifications never contain patient names or clinical detail.</p>

    <h2>Where it is kept and how it is protected</h2>
    <p>Data is stored in an encrypted-in-transit hosted database with encrypted backups. Hosting is outside Uganda; the clinic records the legal basis for this and, where required, asks for the patient's consent at registration.</p>

    <h2>Your rights</h2>
    <p>Patients may ask to see, correct or (where the law allows) restrict the use of their information, and may withdraw consent. Ask at reception.</p>

    <h2>How long we keep it</h2>
    <p>Medical records are kept for the period set by the Ministry of Health and the clinic's retention schedule. Records are archived, not deleted, during that period.</p>
  `,
})
export class PrivacyPage {}

/** Draft terms of use for staff. */
@Component({
  selector: 'app-terms-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  styles: STYLES,
  template: `
    <h1>Terms of Service</h1>
    <p class="draft" role="note"><strong>Draft.</strong> To be reviewed and adopted by the clinic's management and legal adviser before use.</p>

    <h2>Who may use the system</h2>
    <p>Only staff and contractors given an account by the clinic's administrator, for their work at the clinic.</p>

    <h2>Your responsibilities</h2>
    <ul>
      <li>Keep your password private and never share your account. You are responsible for what is done with it.</li>
      <li>Open patient records only when you need them for your work. Every access is logged and can be reviewed.</li>
      <li>Do not copy patient information out of the system, or put it in messages, except where the clinic's procedures allow.</li>
      <li>Sign out when you leave a shared computer.</li>
      <li>Report a lost password, a suspected misuse of an account, or an error in a record to the administrator at once.</li>
    </ul>

    <h2>Records</h2>
    <p>Completed clinical notes, verified results, receipts and invoices cannot be edited. Corrections are made by adding a dated, signed entry so the history stays complete.</p>

    <h2>Misuse</h2>
    <p>Misuse of the system or of patient information may lead to account suspension, disciplinary action and, where the law requires, reporting to the authorities.</p>
  `,
})
export class TermsPage {}
