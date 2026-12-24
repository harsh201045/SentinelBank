package com.sentinelbank.ai.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PseudonymsTest {

    @Test
    void theSameNameKeepsItsPlaceholderAndComesBack() {
        Pseudonyms pseudonyms = new Pseudonyms();
        String hidden = pseudonyms.hide("ravi.teller opened C1003 from 10.0.0.7, then ravi.teller opened SB10010001");
        assertThat(hidden).isEqualTo("EMPLOYEE_1 opened RECORD_1 from IP_1, then EMPLOYEE_1 opened RECORD_2");
        assertThat(pseudonyms.restore("EMPLOYEE_1 used RECORD_1. EMPLOYEE_99?")).isEqualTo("ravi.teller used C1003. EMPLOYEE_99?");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Ravi.Teller", "c1003", "ABCDE1234F", "1234 5678 9012", "9876543210", "2001:db8:0:0:1:0:0:1",
            "someone@bank.example", "TRF-0b8c1a52-7c1e-4b43-9a0e-111122223333"})
    void hidesEveryKindOfIdentifier(String identifier) {
        assertThat(new Pseudonyms().hide("What about " + identifier + "?")).doesNotContain(identifier)
                .matches("What about [A-Z]+_1\\?");
    }

    @Test
    void leavesNormalWordsAndTimesAlone() {
        String text = "Who accessed VIP accounts after 22:00 on 2026-12-24 in MUMBAI? {\"action\":\"VIEW_ACCOUNT\",\"n\":200}";
        assertThat(new Pseudonyms().hide(text)).isEqualTo(text);
    }
}
