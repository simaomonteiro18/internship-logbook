package com.simaomonteiro.internshiplogbook.auth;

record IssuedSession(LoginResponse accessToken, IssuedRefreshToken refreshToken) {
}
