package lirihiwa.dev.service;

import lirihiwa.dev.employee.Employee;
import lirihiwa.dev.employee.EmployeeRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static lirihiwa.dev.TestData.employee;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class EmployeeMatcherTest {

    private final EmployeeRepository repository = mock(EmployeeRepository.class);
    private final EmployeeMatcher matcher = new EmployeeMatcher(repository);

    private final Employee ivan = employee(1, "Дударов", "Иван", "Владимирович");
    private final Employee maria = employee(2, "Петрова", "Мария", "Сергеевна");

    @ParameterizedTest
    @ValueSource(strings = {"Иван", "иван", "Ивану", "Ивана", "Дударову", "Дударов Иван"})
    void matchesNameInDifferentForms(String spoken) {
        assertTrue(matcher.matches(ivan, spoken));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Иванов", "Иванович", "Сидоров", "Дударов Петр"})
    void doesNotMatchOtherNames(String spoken) {
        assertFalse(matcher.matches(ivan, spoken));
    }

    @Test
    void surnameIvanovDoesNotMatchFirstNameIvan() {
        Employee ivanov = employee(3, "Иванов", "Пётр", "Сергеевич");

        assertFalse(matcher.matches(ivanov, "Иван"));
        assertTrue(matcher.matches(ivanov, "Петр Иванов"));
    }

    @Test
    void noNameGivesNoCandidates() {
        assertTrue(matcher.findCandidates(null).isEmpty());
        assertTrue(matcher.findCandidates("  ").isEmpty());
        verifyNoInteractions(repository);
    }

    @Test
    void returnsOnlyEmployeesMatchingTheName() {
        when(repository.findByActiveTrue()).thenReturn(List.of(ivan, maria));

        assertEquals(List.of(maria), matcher.findCandidates("Марии"));
    }

    @Test
    void unknownNameReturnsAllActiveEmployees() {
        when(repository.findByActiveTrue()).thenReturn(List.of(ivan, maria));

        assertEquals(List.of(ivan, maria), matcher.findCandidates("Маша"));
    }
}
