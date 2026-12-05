package lirihiwa.dev.service;

import lirihiwa.dev.employee.Employee;
import lirihiwa.dev.employee.EmployeeRepository;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.Set;

@Component
public class EmployeeMatcher {

    private static final Set<String> ENDINGS =
            Set.of("", "а", "я", "у", "ю", "е", "ы", "и", "ой", "ей", "ом", "ем", "ым", "им");

    private final EmployeeRepository employeeRepository;

    public EmployeeMatcher(EmployeeRepository employeeRepository) {
        this.employeeRepository = employeeRepository;
    }

    /**
     * Возвращает кандидатов на роль ответственного.
     * - имя не названо: пустой список (никого не угадываем);
     * - есть совпадения по имени: только они;
     * - совпадений нет (например, "Маша" вместо "Мария"): все активные сотрудники,
     * чтобы LLM могла разобрать краткие формы по контексту.
     */
    public List<Employee> findCandidates(String rawAssignee) {
        if (rawAssignee == null || rawAssignee.isBlank()) {
            return List.of();
        }
        List<Employee> active = employeeRepository.findByActiveTrue();

        List<Employee> byName = active.stream()
                .filter(employee -> matches(employee, rawAssignee))
                .toList();

        return byName.isEmpty() ? active : byName;
    }

    /**
     * Все слова из речи совпадают с именем, фамилией или отчеством сотрудника.
     */
    public boolean matches(Employee employee, String rawAssignee) {
        for (String word : rawAssignee.trim().split("\\s+")) {
            if (!sameWord(employee.getFirstName(), word)
                    && !sameWord(employee.getLastName(), word)
                    && !sameWord(employee.getPatronymic(), word)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Учитывает падежные окончания: "Ивану" ~ "Иван", "Маше" ~ "Маша".
     * При этом "Иванов" не совпадает с "Иван" и "Иванович".
     */
    private boolean sameWord(String name, String word) {
        if (name == null || word == null) {
            return false;
        }
        String a = name.toLowerCase(Locale.ROOT).replace('ё', 'е');
        String b = word.toLowerCase(Locale.ROOT).replace('ё', 'е');
        if (a.equals(b)) {
            return true;
        }
        String stem = a.matches(".*[аяйь]") ? a.substring(0, a.length() - 1) : a;
        return stem.length() >= 3
                && b.startsWith(stem)
                && ENDINGS.contains(b.substring(stem.length()));
    }
}