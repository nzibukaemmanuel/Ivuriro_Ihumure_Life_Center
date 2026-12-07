export interface Report {
  from: string;
  to: string;
  activity: { newPatients: number; visits: number };
  appointments: { total: number; scheduled: number; checkedIn: number; completed: number; cancelled: number; noShow: number };
  lab: { ordered: number; verified: number; cancelled: number };
  pharmacy: { prescriptions: number; itemsDispensed: number };
  money: { chargedUgx: number; paidUgx: number; cashUgx: number; mobileMoneyUgx: number; bankUgx: number; outstandingUgx: number };
  stock: { lowStock: number; expiringWithin30Days: number; expired: number };
  doctors: ReportDoctor[];
}

export interface ReportDoctor { id: string; name: string; patientsSeen: number; consultationsCompleted: number; labTestsOrdered: number; prescriptionsWritten: number }
