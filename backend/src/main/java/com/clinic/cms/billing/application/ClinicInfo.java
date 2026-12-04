package com.clinic.cms.billing.application;

/** The clinic's name and contact details as they appear on receipts and invoices. */
public record ClinicInfo(String name, String address, String phone) { }
