package com.simaomonteiro.internshiplogbook.notebook;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes = {WeeklyActivityController.class, NotebookFinalSectionController.class})
class NotebookExceptionHandler {

    @ExceptionHandler(InternshipNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    ProblemDetail notFound(InternshipNotFoundException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, exception.getMessage());
    }

    @ExceptionHandler(InvalidWeekException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    ProblemDetail invalidWeek(InvalidWeekException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, exception.getMessage());
    }
}
