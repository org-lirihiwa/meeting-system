package lirihiwa.dev.service;

import lirihiwa.dev.meeting.Meeting;
import lirihiwa.dev.task.Task;
import lirihiwa.dev.transcript.Transcript;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

import java.time.format.DateTimeFormatter;

@Service
public class NotificationService {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    private final JavaMailSender mailSender;
    private final String from;
    private final String baseUrl;

    public NotificationService(JavaMailSender mailSender,
                               @Value("${app.mail.from}") String from,
                               @Value("${app.base-url}") String baseUrl) {
        this.mailSender = mailSender;
        this.from = from;
        this.baseUrl = baseUrl;
    }

    /**
     * Отправляет письмо ответственному за поручение. Вызывать только для задач с назначенным сотрудником
     * и внутри транзакции (реплика и диктор загружаются лениво).
     */
    public void sendTaskAssigned(Task task) {
        var employee = task.getEmployee();
        if (employee == null) {
            throw new IllegalStateException("Task " + task.getId() + " has no assignee");
        }
        Meeting meeting = task.getMeeting();
        String date = meeting.getMeetingDate() != null
                ? meeting.getMeetingDate().format(DATE)
                : meeting.getCreatedAt().format(DATE);

        StringBuilder body = new StringBuilder();
        body.append("Здравствуйте, ").append(employee.getFirstName());
        if (hasText(employee.getPatronymic())) {
            body.append(' ').append(employee.getPatronymic());
        }
        body.append("!\n\n");
        body.append("По итогам совещания «").append(meeting.getTitle())
                .append("» от ").append(date)
                .append(" вам назначено поручение:\n\n");
        body.append(task.getText()).append("\n\n");

        appendLine(body, "Тема", task.getTopic());
        appendLine(body, "Срок", task.getDeadline());
        appendLine(body, "Территория/объект", task.getTerritory());

        Transcript source = task.getTranscript();
        if (source != null) {
            body.append("\nРеплика из расшифровки:\n«").append(source.getText()).append("»\n");
            appendLine(body, "Говорящий", source.getSpeaker().getDisplayName());
            appendLine(body, "Время от начала записи", formatOffset(source.getStartOffset()));
        }

        body.append("\nПолный протокол: ")
                .append(baseUrl).append("/api/meetings/").append(meeting.getId()).append("/protocol\n");

        String subject = hasText(task.getTopic())
                ? "Поручение: " + task.getTopic() + " (совещание от " + date + ")"
                : "Новое поручение (совещание от " + date + ")";

        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(employee.getEmail());
        message.setSubject(subject);
        message.setText(body.toString());
        mailSender.send(message);
    }

    private static void appendLine(StringBuilder body, String label, String value) {
        if (hasText(value)) {
            body.append(label).append(": ").append(value).append('\n');
        }
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static String formatOffset(double seconds) {
        int total = (int) seconds;
        return String.format("%02d:%02d:%02d", total / 3600, total % 3600 / 60, total % 60);
    }
}