package lirihiwa.dev.service;

import lirihiwa.dev.employee.EmployeeRepository;
import lirihiwa.dev.meeting.Meeting;
import lirihiwa.dev.task.Task;
import lirihiwa.dev.task.TaskRepository;
import lirihiwa.dev.task.TaskStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mail.MailSendException;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static lirihiwa.dev.TestData.employee;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TaskServiceTest {

    private final TaskRepository tasks = mock(TaskRepository.class);
    private final NotificationService notifications = mock(NotificationService.class);
    private final EmployeeRepository employees = mock(EmployeeRepository.class);
    private final TaskService service = new TaskService(tasks, notifications, employees);

    private Task task;

    @BeforeEach
    void setUp() {
        task = new Task(new Meeting("Планёрка", null, null), null, "Иван", "переписать модуль",
                null, null, null);
        when(tasks.findById(1L)).thenReturn(Optional.of(task));
    }

    private void assignIvan() {
        task.setEmployee(employee(1, "Дударов", "Иван", null));
    }

    @Test
    void confirmSendsEmailAndChangesStatus() {
        assignIvan();

        service.confirm(1L);

        verify(notifications).sendTaskAssigned(task);
        assertEquals(TaskStatus.CONFIRMED, task.getStatus());
        assertTrue(task.isEmailSent());
    }

    @Test
    void cannotConfirmWithoutAssignee() {
        var error = assertThrows(ResponseStatusException.class, () -> service.confirm(1L));

        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        verifyNoInteractions(notifications);
    }

    @Test
    void secondConfirmDoesNotSendSecondEmail() {
        assignIvan();
        service.confirm(1L);

        assertThrows(ResponseStatusException.class, () -> service.confirm(1L));
        verify(notifications, times(1)).sendTaskAssigned(task);
    }

    @Test
    void mailFailureKeepsTaskAsDraft() {
        assignIvan();
        doThrow(new MailSendException("no server")).when(notifications).sendTaskAssigned(task);

        var error = assertThrows(ResponseStatusException.class, () -> service.confirm(1L));

        assertEquals(HttpStatus.BAD_GATEWAY, error.getStatusCode());
        assertEquals(TaskStatus.DRAFT, task.getStatus());
        assertFalse(task.isEmailSent());
    }

    @Test
    void cannotAssignInactiveEmployee() {
        var inactive = employee(5, "Сидоров", "Олег", null);
        inactive.setActive(false);
        when(employees.findById(5L)).thenReturn(Optional.of(inactive));

        assertThrows(ResponseStatusException.class, () -> service.assign(1L, 5L));
        assertNull(task.getEmployee());
    }
}
