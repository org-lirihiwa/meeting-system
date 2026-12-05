package lirihiwa.dev;

import lirihiwa.dev.employee.Employee;

public final class TestData {

    private TestData() {
    }

    public static Employee employee(long id, String lastName, String firstName, String patronymic) {
        Employee employee = new Employee();
        employee.setId(id);
        employee.setLastName(lastName);
        employee.setFirstName(firstName);
        employee.setPatronymic(patronymic);
        employee.setEmail("user" + id + "@example.com");
        return employee;
    }
}
