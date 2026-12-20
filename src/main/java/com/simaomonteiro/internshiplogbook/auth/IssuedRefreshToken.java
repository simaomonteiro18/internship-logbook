package com.simaomonteiro.internshiplogbook.auth;

import java.time.Duration;

record IssuedRefreshToken(String value, Duration validity) {

    @Override
    public String toString() {
        return "IssuedRefreshToken[value=***, validity=" + validity + "]";
    }
}
