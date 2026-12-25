package io.removebackground.api.admin;

import org.springframework.http.HttpStatus;

/** An action the panel refuses, with a code the frontend turns into words. */
class Refused extends RuntimeException {

    final HttpStatus status;

    Refused(HttpStatus status, String code) {
        super(code);
        this.status = status;
    }
}
