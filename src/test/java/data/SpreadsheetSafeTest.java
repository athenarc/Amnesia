package data;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SpreadsheetSafeTest {

    @ParameterizedTest
    @ValueSource(strings = {"=1+1", "+1+1", "-1+1", "@SUM(A1)", "=HYPERLINK(\"x\")", "  =1", "\t=1", "-10--5", "-", "+30 210", "\tx", "\rx", "-5-10", "--1"})
    void formulas(String value) {
        assertEquals("'" + value, SpreadsheetSafe.value(value));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "Athens", "5", "-5", "+5", "-5.25", "-.5", "1e5", "-1.5E-7", "0-50", "*****", "115**", "01/02/1960", "a=b", "'x", "Αθήνα", "(null)"})
    void otherValues(String value) {
        assertEquals(value, SpreadsheetSafe.value(value));
    }

    @Test
    void aFile() throws Exception {
        String n = System.lineSeparator();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        SpreadsheetSafe.copy(new ByteArrayInputStream("tag,=name\r\nT1,=1+1\r\nT2,-5,,@x,Πόλη\r\n\r\n,\r\n".getBytes(StandardCharsets.UTF_8)), out);
        assertEquals("tag,'=name" + n + "T1,'=1+1" + n + "T2,-5,,'@x,Πόλη" + n + n + "," + n, out.toString(StandardCharsets.UTF_8));
    }
}
