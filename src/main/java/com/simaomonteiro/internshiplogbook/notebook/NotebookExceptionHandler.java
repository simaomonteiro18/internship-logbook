package com.simaomonteiro.internshiplogbook.notebook;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes = {WeeklyActivityController.class, NotebookFinalSectionController.class,
        NotebookPreviewController.class, NotebookDeliveryController.class, SupervisorNotebookController.class})
class NotebookExceptionHandler {

    private static final String RETRY_AFTER_SECONDS = "5";

    @ExceptionHandler({InternshipNotFoundException.class, NotebookDeliveryNotFoundException.class})
    @ResponseStatus(HttpStatus.NOT_FOUND)
    ProblemDetail notFound(RuntimeException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, exception.getMessage());
    }

    @ExceptionHandler(InvalidWeekException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    ProblemDetail invalidWeek(InvalidWeekException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, exception.getMessage());
    }

    @ExceptionHandler({NotebookLockedException.class, NotebookChangedException.class, NotebookNotDeliveredException.class})
    @ResponseStatus(HttpStatus.CONFLICT)
    ProblemDetail conflict(RuntimeException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
    }

    @ExceptionHandler(NotebookNotReadyException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    ProblemDetail notReady(NotebookNotReadyException exception) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
        problem.setProperty("missing", exception.getMissing());
        return problem;
    }

    @ExceptionHandler(NotebookUnavailableException.class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    ProblemDetail unavailable(NotebookUnavailableException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, exception.getMessage());
    }

    @ExceptionHandler(NotebookCorruptedException.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    ProblemDetail corrupted(NotebookCorruptedException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, exception.getMessage());
    }

    @ExceptionHandler(PdfCapacityException.class)
    ResponseEntity<ProblemDetail> noCapacity(PdfCapacityException exception) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .header(HttpHeaders.RETRY_AFTER, RETRY_AFTER_SECONDS)
                .body(ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, exception.getMessage()));
    }
}
