package com.simaomonteiro.internshiplogbook;

import com.simaomonteiro.internshiplogbook.outbox.EmailSender;
import com.simaomonteiro.internshiplogbook.outbox.OutgoingEmail;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;
import org.springframework.mail.MailSendException;

// envio falso dos testes: guarda os emails em vez de os enviar, e pode falhar ou demorar quando o teste quer
public class RecordingEmailSender implements EmailSender {

    private final List<OutgoingEmail> attempted = new CopyOnWriteArrayList<>();
    private final List<OutgoingEmail> sent = new CopyOnWriteArrayList<>();
    private volatile Predicate<OutgoingEmail> failWhen = email -> false;
    private volatile Duration delay = Duration.ZERO;

    @Override
    public void send(OutgoingEmail email) {
        attempted.add(email);
        if (failWhen.test(email)) {
            throw new MailSendException("SMTP indisponivel (teste)");
        }
        sleep(delay);
        sent.add(email);
    }

    void failWhen(Predicate<OutgoingEmail> condition) {
        this.failWhen = condition;
    }

    void delay(Duration delay) {
        this.delay = delay;
    }

    List<OutgoingEmail> sent() {
        return List.copyOf(sent);
    }

    List<OutgoingEmail> sentTo(String address) {
        return sent.stream().filter(email -> email.to().equals(address)).toList();
    }

    List<OutgoingEmail> attempted() {
        return List.copyOf(attempted);
    }

    void clear() {
        attempted.clear();
        sent.clear();
        failWhen = email -> false;
        delay = Duration.ZERO;
    }

    private static void sleep(Duration duration) {
        if (duration.isZero()) {
            return;
        }
        try {
            Thread.sleep(duration);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
