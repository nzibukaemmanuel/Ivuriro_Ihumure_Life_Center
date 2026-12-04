package com.clinic.cms.auth.application;

import com.clinic.cms.user.application.UserSnapshot;

public record AuthSession(AccessToken accessToken, IssuedRefreshToken refreshToken, UserSnapshot user) {
}
