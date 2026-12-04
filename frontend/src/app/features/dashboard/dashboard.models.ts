export interface StatCardModel {
  label: string;
  value: string;
  hint: string;
  icon: string;
  color: string; // accent for the icon
  soft: string; // icon background
  link: string;
}

export interface QuickAction {
  title: string;
  hint: string;
  icon: string;
  color: string;
  soft: string;
  link: string;
  /** Shown only to people holding this permission. */
  permission: string;
}
