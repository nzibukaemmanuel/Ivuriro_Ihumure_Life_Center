package com.clinic.cms.user.domain;

/**
 * Identifying details of a staff member beyond name and email. All optional. Phone is in +256 form and the
 * National ID upper-cased once they have passed {@code StaffDetailsRules}.
 */
public record StaffDetails(String phone, String nationalId, String jobTitle, String department,
                           String professionalLicenseNumber) {

    public static final StaffDetails NONE = new StaffDetails(null, null, null, null, null);
}
