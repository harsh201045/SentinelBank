package com.sentinelbank.access.policy;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.sentinelbank.common.security.SeparationOfDuties;
import com.sentinelbank.common.web.Employee;

class SeparationOfDutiesTest {

    @Test
    void conflictsWorkInBothDirections() {
        assertThat(SeparationOfDuties.conflicts("LOAN_APPROVER", List.of("EMPLOYEE", "LOAN_OFFICER"))).containsExactly("LOAN_OFFICER");
        assertThat(SeparationOfDuties.conflicts("LOAN_OFFICER", List.of("EMPLOYEE", "LOAN_APPROVER"))).containsExactly("LOAN_APPROVER");
        assertThat(SeparationOfDuties.conflicts("LOAN_OFFICER", List.of("EMPLOYEE", "TELLER", "LOAN_OFFICER"))).isEmpty();
    }

    @Test
    void nobodyDecidesAboutThemselvesNotEvenAnAdmin() {
        Employee admin = new Employee("arjun.admin", Set.of("ADMIN"), Set.of());
        assertThat(ApprovalPolicy.mayDecide(admin, "arjun.admin", "TELLER", List.of())).isFalse();
        assertThat(ApprovalPolicy.mayDecide(admin, "ravi.teller", "TELLER", List.of())).isTrue();
    }
}
