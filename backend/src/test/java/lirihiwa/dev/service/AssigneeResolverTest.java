package lirihiwa.dev.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import lirihiwa.dev.ai.llm.ExtractedTask;
import lirihiwa.dev.ai.llm.LlmClient;
import lirihiwa.dev.employee.Employee;
import lirihiwa.dev.employee.EmployeeRepository;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static lirihiwa.dev.TestData.employee;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class AssigneeResolverTest {

    private final EmployeeRepository repository = mock(EmployeeRepository.class);
    private final LlmClient llm = mock(LlmClient.class);
    private final AssigneeResolver resolver =
            new AssigneeResolver(llm, new ObjectMapper(), new EmployeeMatcher(repository));

    private final Employee maria = employee(2, "Петрова", "Мария", "Сергеевна");

    private static ExtractedTask taskFor(String assignee) {
        return new ExtractedTask(assignee, "подготовить отчёт", null, null, null, 0);
    }

    private void activeEmployees(Employee... employees) {
        when(repository.findByActiveTrue()).thenReturn(List.of(employees));
    }

    @Test
    void taskWithoutNameIsNotAssigned() {
        assertTrue(resolver.resolve(taskFor(null)).isEmpty());
        verifyNoInteractions(llm);
    }

    @Test
    void singleMatchIsAssignedWithoutLlm() {
        activeEmployees(maria);

        assertEquals(Optional.of(maria), resolver.resolve(taskFor("Марии")));
        verifyNoInteractions(llm);
    }

    @Test
    void singleEmployeeWithOtherNameIsNotAssignedAutomatically() {
        activeEmployees(maria);
        when(llm.generateJson(anyString(), anyString())).thenReturn("{\"employeeId\": null}");

        assertTrue(resolver.resolve(taskFor("Сидорову")).isEmpty());
        verify(llm).generateJson(anyString(), anyString());
    }

    @Test
    void llmResolvesShortName() {
        activeEmployees(maria);
        when(llm.generateJson(anyString(), anyString())).thenReturn("{\"employeeId\": 2}");

        assertEquals(Optional.of(maria), resolver.resolve(taskFor("Маша")));
    }

    @Test
    void idOutsideCandidatesIsIgnored() {
        activeEmployees(maria);
        when(llm.generateJson(anyString(), anyString())).thenReturn("{\"employeeId\": 99}");

        assertTrue(resolver.resolve(taskFor("Маша")).isEmpty());
    }

    @Test
    void llmFailureLeavesTaskUnassigned() {
        activeEmployees(maria);
        when(llm.generateJson(anyString(), anyString())).thenThrow(new IllegalStateException("unavailable"));

        assertTrue(resolver.resolve(taskFor("Маша")).isEmpty());
    }
}
